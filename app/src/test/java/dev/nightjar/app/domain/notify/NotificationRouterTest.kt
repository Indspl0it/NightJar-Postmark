package dev.nightjar.app.domain.notify

import dev.nightjar.app.domain.TestEvents
import dev.nightjar.app.domain.detect.DetectionDraft
import dev.nightjar.app.domain.detect.DetectorId
import dev.nightjar.app.domain.model.CbInfo
import dev.nightjar.app.domain.model.EventFlags
import dev.nightjar.app.domain.settings.ClassifierSettings
import dev.nightjar.app.domain.text.DateFormatter
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.app.domain.text.MapStrings
import dev.nightjar.app.domain.text.PackageLabels
import dev.nightjar.app.domain.text.TextKey
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import dev.nightjar.contract.Verdict
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Routing, grouping, bursts and the rate limit. */
class NotificationRouterTest {
    private val explainer = Explainer(MapStrings(), PackageLabels { "Example" }, DateFormatter { "5 Nov 2026" })

    private fun router(settings: ClassifierSettings = ClassifierSettings()): NotificationRouter =
        NotificationRouter(settings, explainer, RateLimiter())

    private fun input(
        classId: ClassId = ClassId.WAP_CP,
        severity: Severity = Severity.SUSPICIOUS,
        verdict: Verdict = Verdict.ALLOW,
        fate: Fate = Fate.SYSTEM,
        muted: Boolean = false,
        beforeFirstUnlock: Boolean = false,
        detection: DetectionDraft? = null,
        at: Long = 1_000_000L,
        messageId: Long = 1L,
        slot: Int = 0,
    ): NotificationInput {
        val event =
            TestEvents.inbound(classId, at = at, eventId = "e-$messageId").copy(
                verdict = verdict,
                fate = fate,
                subId = 1,
                slot = slot,
            )
        return NotificationInput(event, messageId, severity, detection, muted, beforeFirstUnlock)
    }

    @Test
    fun `suspicious messages post silently on the suspicious channel`() {
        val plan = router().route(input())!!
        assertEquals(ChannelId.SUSPICIOUS, plan.channel)
        assertEquals(AlertLayer.ALERT, plan.layer)
        assertFalse(plan.alerting)
        assertTrue(plan.title.isNotBlank())
        assertTrue(plan.text.isNotBlank())
    }

    @Test
    fun `only a threat goes to the high importance channel and alerts`() {
        val plan = router().route(input(severity = Severity.HIGH))!!
        assertEquals(ChannelId.THREAT, plan.channel)
        assertTrue(plan.alerting)
        assertEquals(explainer.render(TextKey.NOTIF_PUBLIC_THREAT), plan.publicTitle)
        assertEquals(ChannelId.THREAT, router().route(input(severity = Severity.HIGH, verdict = Verdict.NOTIFY))!!.channel)
        assertNull(router(ClassifierSettings(notifySuspicious = false)).route(input(severity = Severity.HIGH)))
    }

    @Test
    fun `a burst that alerted in an earlier pass does not alert again`() {
        val limiter = RateLimiter()
        val burst =
            DetectionDraft(
                DetectorId.SILENT_PING,
                Severity.SUSPICIOUS,
                TextKey.DET_SILENT_BURST,
                emptyMap(),
                listOf("a"),
                1L,
                1L,
                3,
                mergeKey = "burst-a",
            )
        val first =
            NotificationRouter(ClassifierSettings(), explainer, limiter)
                .route(input(severity = Severity.HIGH, detection = burst, messageId = 1))!!
        val next = NotificationRouter(ClassifierSettings(), explainer, limiter)
        val second = next.route(input(severity = Severity.HIGH, detection = burst, at = 1_000_000L + 3_600_000L, messageId = 2))!!
        assertTrue(first.alerting)
        assertFalse(second.alerting)
    }

    @Test
    fun `notable messages need the notable switch`() {
        assertNull(router().route(input(severity = Severity.NOTABLE)))
        val plan = router(ClassifierSettings(notifyNotable = true)).route(input(severity = Severity.NOTABLE))!!
        assertEquals(ChannelId.HIDDEN, plan.channel)
    }

    @Test
    fun `the NOTIFY verdict posts even with the severity switch off`() {
        val plan = router().route(input(severity = Severity.NOTABLE, verdict = Verdict.NOTIFY))!!
        assertEquals(ChannelId.HIDDEN, plan.channel)
        assertEquals(AlertLayer.INFO, plan.layer)
        assertFalse(plan.alerting, "the Info layer never makes a sound")
        val suspicious = router().route(input(severity = Severity.SUSPICIOUS, verdict = Verdict.NOTIFY))!!
        assertEquals(ChannelId.SUSPICIOUS, suspicious.channel)
    }

    @Test
    fun `info messages do not notify`() {
        assertNull(router(ClassifierSettings(notifyNotable = true)).route(input(severity = Severity.INFO)))
    }

    @Test
    fun `a muted sender or class is not notified`() {
        assertNull(router().route(input(muted = true)))
    }

    @Test
    fun `self test records never notify`() {
        val event =
            TestEvents.inbound(ClassId.WAP_CP).copy(
                flags =
                    dev.nightjar.app.domain.model
                        .EventFlags(selfTest = true),
            )
        val plan = router().route(NotificationInput(event, 1, Severity.SUSPICIOUS))
        assertNull(plan)
    }

    @Test
    fun `debug injections notify like real traffic`() {
        // Debug injections are used to test notifications, so the router does not filter them.
        val event = TestEvents.inbound(ClassId.WAP_CP).copy(flags = EventFlags(debug = true))
        assertNotNull(router().route(NotificationInput(event, 1, Severity.HIGH)))
    }

    @Test
    fun `broadcast copies need the switch and never alert loudly`() {
        val event =
            TestEvents.inbound(ClassId.CB).copy(
                cb =
                    dev.nightjar.app.domain.model
                        .CbInfo(1, 4370, 1, 1, true),
            )
        assertNull(router().route(NotificationInput(event, 2, Severity.INFO)))
        val plan = router(ClassifierSettings(notifyBroadcasts = true)).route(NotificationInput(event, 2, Severity.INFO))!!
        assertEquals(ChannelId.BROADCAST, plan.channel)
        assertFalse(plan.alerting)
        assertTrue(plan.onlyAlertOnce)
        // A broadcast copy is not held, so it opens the broadcast row, not the quarantine list.
        assertEquals(DeepLinks.message(2), plan.deepLink)
    }

    @Test
    fun `a growing burst keeps one notification id and alerts once`() {
        val router = router()
        val first =
            DetectionDraft(
                detectorId = DetectorId.SILENT_PING,
                severity = Severity.SUSPICIOUS,
                summaryKey = TextKey.DET_SILENT_BURST,
                summaryArgs = mapOf("count" to "3", "minutes" to "2", "senders" to "1"),
                eventIds = listOf("e-1"),
                firstAtWallMs = 1_000_000L,
                lastAtWallMs = 1_000_000L,
                count = 3,
                mergeKey = "silent-burst:1000000",
            )
        val second = first.copy(summaryArgs = mapOf("count" to "6", "minutes" to "10", "senders" to "2"), count = 6)

        val planA = router.route(input(severity = Severity.HIGH, detection = first, at = 1_000_000L, messageId = 1))!!
        val planB = router.route(input(severity = Severity.HIGH, detection = second, at = 1_060_000L, messageId = 2))!!
        assertEquals(planA.notificationId, planB.notificationId)
        assertTrue(planA.alerting)
        assertTrue(planB.onlyAlertOnce)
        assertFalse(planB.alerting, "a burst update must not ring twice")
        assertTrue(planB.title.contains("6"))
    }

    @Test
    fun `two different bursts get different notification ids`() {
        val one =
            DetectionDraft(
                DetectorId.SILENT_PING,
                Severity.SUSPICIOUS,
                TextKey.DET_SILENT_BURST,
                emptyMap(),
                listOf("a"),
                1L,
                1L,
                3,
                mergeKey = "burst-a",
            )
        val two = one.copy(mergeKey = "burst-b")
        val planA = router().route(input(detection = one, messageId = 1))!!
        val planB = router().route(input(detection = two, messageId = 2))!!
        assertNotEquals(planA.notificationId, planB.notificationId)
    }

    @Test
    fun `at most one heads-up per SIM per rate limit window`() {
        val router = router(ClassifierSettings(notifyRateLimitMin = 5))
        val first = router.route(input(severity = Severity.HIGH, at = 1_000_000L, messageId = 1))!!
        // Another type on the same SIM is inside the same window.
        val second = router.route(input(classId = ClassId.WAP_SUPL, severity = Severity.HIGH, at = 1_000_000L + 60_000L, messageId = 2))!!
        assertTrue(first.alerting)
        assertEquals(ChannelId.THREAT, first.channel)
        assertFalse(second.alerting)
        assertEquals(ChannelId.SUSPICIOUS, second.channel, "inside the window a Threat posts on the silent channel")
        assertNotEquals(first.notificationId, second.notificationId)

        val later = router.route(input(severity = Severity.HIGH, at = 1_000_000L + 6 * 60_000L, messageId = 3))!!
        assertTrue(later.alerting)
    }

    @Test
    fun `each SIM has its own heads-up window and the edge is inclusive`() {
        val router = router(ClassifierSettings(notifyRateLimitMin = 15))
        assertTrue(router.route(input(severity = Severity.HIGH, at = 1_000_000L, messageId = 1))!!.alerting)
        assertFalse(router.route(input(severity = Severity.HIGH, at = 1_000_000L + 14 * 60_000L, messageId = 2))!!.alerting)
        assertTrue(router.route(input(severity = Severity.HIGH, at = 1_000_000L + 60_000L, messageId = 3, slot = 1))!!.alerting)
        assertTrue(router.route(input(severity = Severity.HIGH, at = 1_000_000L + 15 * 60_000L, messageId = 4))!!.alerting)
    }

    @Test
    fun `silent posts do not spend the heads-up window`() {
        val router = router(ClassifierSettings(notifyRateLimitMin = 15))
        assertFalse(router.route(input(severity = Severity.SUSPICIOUS, at = 1_000_000L, messageId = 1))!!.alerting)
        assertTrue(router.route(input(severity = Severity.HIGH, at = 1_000_000L + 1_000L, messageId = 2))!!.alerting)
    }

    @Test
    fun `a clock that went back never keeps a threat silent`() {
        val limiter = RateLimiter()
        assertTrue(limiter.allowHeadsUp(0, 10_000_000L, 30))
        assertTrue(limiter.allowHeadsUp(0, 1_000L, 30), "the wall clock jumped back: a new window starts")
        assertFalse(limiter.allowHeadsUp(0, 2_000L, 30))
        // Unknown slots share one window.
        assertTrue(limiter.allowHeadsUp(-1, 1_000L, 30))
        assertFalse(limiter.allowHeadsUp(-7, 2_000L, 30))
    }

    @Test
    fun `exactly one channel has high importance and it is in the alert layer`() {
        val high = ChannelId.entries.filter { it.importance == Importance.HIGH }
        assertEquals(listOf(ChannelId.THREAT), high)
        assertTrue(ChannelId.entries.none { it.importance == Importance.DEFAULT }, "every other channel is silent")
        assertEquals(AlertLayer.ALERT, ChannelId.THREAT.layer)
        assertEquals(AlertLayer.ALERT, ChannelId.SUSPICIOUS.layer)
        assertEquals(AlertLayer.INFO, ChannelId.HIDDEN.layer)
        for (channel in listOf(ChannelId.FIREWALL, ChannelId.BROADCAST, ChannelId.STATUS, ChannelId.DIGEST)) {
            assertEquals(AlertLayer.RECORD, channel.layer, channel.name)
        }
        assertEquals(
            ChannelId.entries.size,
            ChannelId.entries
                .map { it.channelId }
                .toSet()
                .size,
        )
        // The Threat channel keeps the id of the old high-importance channel, so the user's settings stay.
        assertEquals("nc01_suspicious_v2", ChannelId.THREAT.channelId)
    }

    @Test
    fun `severity ranks the channel and only the top rank alerts`() {
        val all = ClassifierSettings(notifyNotable = true)
        val plans =
            listOf(Severity.HIGH, Severity.SUSPICIOUS, Severity.NOTABLE).associateWith { severity ->
                router(all).route(input(severity = severity))!!
            }
        assertEquals(ChannelId.THREAT, plans.getValue(Severity.HIGH).channel)
        assertEquals(ChannelId.SUSPICIOUS, plans.getValue(Severity.SUSPICIOUS).channel)
        assertEquals(ChannelId.HIDDEN, plans.getValue(Severity.NOTABLE).channel)
        assertEquals(listOf(true, false, false), plans.values.map { it.alerting })
        assertTrue(plans.getValue(Severity.HIGH).title.startsWith("Threat · "), plans.getValue(Severity.HIGH).title)
        assertTrue(plans.getValue(Severity.SUSPICIOUS).title.startsWith("Suspicious · "))
        assertNull(router(all).route(input(severity = Severity.INFO)), "Info never notifies")
    }

    @Test
    fun `the lock screen shows the app name and the verdict word only`() {
        val allowed =
            setOf(TextKey.NOTIF_PUBLIC_THREAT, TextKey.NOTIF_PUBLIC_SUSPICIOUS, TextKey.NOTIF_PUBLIC_ACTIVITY).map { explainer.render(it) }
        val settings = ClassifierSettings(notifyNotable = true, notifyBroadcasts = true)
        for (classId in ClassId.entries) {
            for (severity in listOf(Severity.HIGH, Severity.SUSPICIOUS, Severity.NOTABLE)) {
                for (fate in listOf(Fate.SYSTEM, Fate.QUARANTINED, Fate.BLOCKED)) {
                    val plan = router(settings).route(input(classId = classId, severity = severity, fate = fate)) ?: continue
                    assertTrue(plan.publicTitle in allowed, "$classId $severity: ${plan.publicTitle}")
                    assertTrue(plan.publicText.isEmpty() || plan.publicText in allowed, "$classId: ${plan.publicText}")
                    val sender =
                        plan.bigText
                            .orEmpty()
                            .substringAfter("From ", "")
                            .substringBefore('.')
                    if (sender.isNotEmpty()) assertFalse(plan.publicTitle.contains(sender))
                }
            }
        }
        // Before the first unlock the visible content is the lock-screen content.
        val locked = router().route(input(severity = Severity.HIGH, beforeFirstUnlock = true))!!
        assertEquals("NightJar · Threat", locked.title)
        assertNull(locked.bigText)
    }

    @Test
    fun `one group per SIM and a silent summary per group`() {
        val wap = router().route(input(classId = ClassId.WAP_CP, severity = Severity.HIGH))!!
        val sim = router().route(input(classId = ClassId.SIM_DD, messageId = 2))!!
        val other = router().route(input(classId = ClassId.WAP_CP, messageId = 3, slot = 1))!!
        assertEquals(wap.groupKey, sim.groupKey, "the same SIM is one group")
        assertNotEquals(wap.groupKey, other.groupKey)

        val summary = GroupSummary.plan(explainer, wap, childCount = 3)!!
        assertTrue(summary.isGroupSummary)
        assertEquals(AlertKind.SUMMARY, summary.kind)
        assertEquals(wap.groupKey, summary.groupKey)
        assertEquals("Messages: 3", summary.title)
        assertFalse(summary.alerting)
        assertEquals(ChannelId.SUSPICIOUS, summary.channel, "a summary is never on the Threat channel")
        assertTrue(summary.actions.isEmpty())
        assertEquals(explainer.render(TextKey.NOTIF_PUBLIC_ACTIVITY), summary.publicTitle)
        assertEquals("", summary.publicText)
        assertEquals(NotificationIds.groupSummary(wap.groupKey!!), summary.notificationId)
        assertEquals(summary.notificationId, GroupSummary.plan(explainer, sim, childCount = 4)!!.notificationId)
        assertNotEquals(summary.notificationId, GroupSummary.plan(explainer, other, childCount = 1)!!.notificationId)
        assertNotEquals(summary.notificationId, wap.notificationId)

        // No summary of a summary, of a plan without a group, or of a notification that is not about a message.
        assertNull(GroupSummary.plan(explainer, summary, childCount = 3))
        assertNull(GroupSummary.plan(explainer, wap.copy(groupKey = null), childCount = 1))
        assertNull(GroupSummary.plan(explainer, wap.copy(kind = AlertKind.PROTECTION_STATUS), childCount = 1))
        assertNull(GroupSummary.plan(explainer, wap, childCount = 0))
    }

    @Test
    fun `the public version carries no sender or content`() {
        val plan = router().route(input())!!
        assertEquals(explainer.render(TextKey.NOTIF_PUBLIC_SUSPICIOUS), plan.publicTitle)
        assertEquals("", plan.publicText)
        assertFalse(plan.publicTitle.contains("Settings push"))
    }

    @Test
    fun `hide in notifications keeps the sender out of the text`() {
        val plan = router(ClassifierSettings(hideNumbersInNotifications = true)).route(input())!!
        assertFalse(plan.text.contains("9876"), plan.text)
        assertFalse(plan.bigText.orEmpty().contains("9876"), plan.bigText)
    }

    @Test
    fun `before the first unlock only the public text is visible`() {
        val plan = router().route(input(beforeFirstUnlock = true))!!
        assertEquals(plan.publicTitle, plan.title)
        assertEquals(explainer.render(TextKey.NOTIF_BEFORE_UNLOCK), plan.text)
        assertNull(plan.bigText)
    }

    @Test
    fun `actions fit the state of the message`() {
        // U8: Notify -> Open.
        val seen = router().route(input(classId = ClassId.WAP_CP))!!
        assertEquals(listOf(NotificationAction.OPEN), seen.actions)

        // U8: Blocked -> Open. A blocked message never offers "Block similar" or Block.
        val blocked = router().route(input(classId = ClassId.WAP_CP, verdict = Verdict.BLOCK, fate = Fate.BLOCKED))!!
        assertEquals(listOf(NotificationAction.OPEN), blocked.actions)

        // U8: On hold -> Allow, Block.
        val held = router().route(input(classId = ClassId.WAP_CP, verdict = Verdict.QUARANTINE, fate = Fate.QUARANTINED))!!
        assertEquals(listOf(NotificationAction.ALLOW, NotificationAction.BLOCK), held.actions)

        // A malformed SMS is never released, so a held one offers Open and Block, not Allow.
        val malformed = router().route(input(classId = ClassId.MALFORMED_SMS, fate = Fate.QUARANTINED))!!
        assertEquals(listOf(NotificationAction.OPEN, NotificationAction.BLOCK), malformed.actions)

        val outbound =
            router().route(
                NotificationInput(TestEvents.outbound(ClassId.MO_DATA, callingPackage = "com.example.app"), 5, Severity.SUSPICIOUS),
            )!!
        assertEquals(listOf(NotificationAction.OPEN), outbound.actions)
    }

    @Test
    fun `a blocked settings push says what happened in plain words`() {
        // Expected: "Settings push blocked" / "It tried to change your network settings." / Open.
        val plan = router().route(input(classId = ClassId.WAP_CP, verdict = Verdict.BLOCK, fate = Fate.BLOCKED))!!
        assertEquals("Suspicious · Settings push blocked", plan.title)
        assertEquals("It tried to change your network settings.", plan.text)
        assertTrue(plan.bigText!!.startsWith(plan.text), plan.bigText)
        assertFalse(plan.title.contains("APN"), plan.title)
    }

    @Test
    fun `a held message names the masked sender and the choice`() {
        // Expected: "Flash SMS on hold" / "From +1•••••142. Allow it or block it." / Allow, Block.
        val masked = Explainer(MapStrings(), PackageLabels { "Example" }, DateFormatter { "5 Nov 2026" }, maskNumbers = { true })
        val router = NotificationRouter(ClassifierSettings(), masked, RateLimiter())
        val held = router.route(input(classId = ClassId.FLASH, verdict = Verdict.QUARANTINE, fate = Fate.QUARANTINED))!!
        assertEquals("Suspicious · Flash SMS on hold", held.title)
        assertTrue(held.text.startsWith("From "), held.text)
        assertTrue(held.text.endsWith(". Release it or block it."), held.text)
        assertFalse(held.text.contains("9876"), "a masked sender only: ${held.text}")
        // The expanded text keeps what the message did, then the sender and the choice.
        assertEquals("Android showed it on your screen but did not save it.\n" + held.text, held.bigText)
    }

    @Test
    fun `a held message without a shown sender has the choice only`() {
        val hidden = router(ClassifierSettings(hideNumbersInNotifications = true))
        val held = hidden.route(input(classId = ClassId.WAP_MMS, verdict = Verdict.QUARANTINE, fate = Fate.QUARANTINED))!!
        assertEquals("Suspicious · MMS notification on hold", held.title)
        assertEquals("Release it or block it.", held.text)

        // A malformed SMS is never released. Its actions are Open and Block, and the text says so.
        val malformed = hidden.route(input(classId = ClassId.MALFORMED_SMS, fate = Fate.QUARANTINED))!!
        assertEquals("Open it or block it.", malformed.text)
        assertEquals(listOf(NotificationAction.OPEN, NotificationAction.BLOCK), malformed.actions)
    }

    @Test
    fun `a seen message has its own title and text`() {
        val seen = router().route(input(classId = ClassId.SILENT))!!
        assertEquals("Suspicious · Silent SMS received", seen.title)
        assertEquals("It reached your phone and showed you nothing.", seen.text)
    }

    @Test
    fun `an outgoing message names the app and the recipient`() {
        val plan =
            router().route(
                NotificationInput(TestEvents.outbound(ClassId.MO_DATA, callingPackage = "com.example.app"), 5, Severity.SUSPICIOUS),
            )!!
        assertEquals("Suspicious · Data message sent", plan.title)
        assertEquals("Example sends this data message in the background.", plan.text)
        assertTrue(plan.bigText!!.contains("To "), plan.bigText)

        val noApp =
            router().route(NotificationInput(TestEvents.outbound(ClassId.MO_UNPERSISTED, callingPackage = null), 6, Severity.SUSPICIOUS))!!
        assertEquals("An app sends this message in the background.", noApp.text)
    }

    @Test
    fun `self test canaries never notify`() {
        // B3: a canary that reaches the app is never a real alert, whichever self-test field the payload set.
        val canary =
            TestEvents.inbound(ClassId.WAP_CP).copy(
                verdict = Verdict.BLOCK,
                fate = Fate.BLOCKED,
                flags = EventFlags(canaryClass = ClassId.WAP_CP),
            )
        assertNull(router().route(NotificationInput(canary, 1, Severity.HIGH)))
        val withRun = canary.copy(flags = EventFlags(runId = "run-1"))
        assertNull(router().route(NotificationInput(withRun, 2, Severity.HIGH)))
        val cbCanary =
            TestEvents.inbound(ClassId.CB).copy(
                cb = CbInfo(1, 4370, 1, 1, true),
                flags = EventFlags(selfTest = true, canaryClass = ClassId.CB),
            )
        assertNull(router(ClassifierSettings(notifyBroadcasts = true)).route(NotificationInput(cbCanary, 3, Severity.INFO)))
    }

    @Test
    fun `the notification deep links to the message`() {
        val plan = router().route(input(messageId = 42))!!
        assertEquals(DeepLinks.message(42), plan.deepLink)
    }

    @Test
    fun `the weekly digest counts the week and never alerts`() {
        val plan = router().weeklyDigest(DigestCounts(hidden = 9, suspicious = 2, held = 3, blocked = 1))!!
        assertEquals(ChannelId.DIGEST, plan.channel)
        assertEquals(AlertKind.DIGEST, plan.kind)
        assertFalse(plan.alerting)
        assertEquals("Hidden messages: 9. Suspicious: 2. On hold: 3. Blocked: 1.", plan.text)
        assertEquals(DigestSchedule.TIMEOUT_MS, plan.timeoutMs, "the digest must not stay in the shade")
        assertNull(plan.groupKey, "no group, so no group summary can stay behind")
        assertEquals(listOf(NotificationAction.OPEN), plan.actions)
        assertNull(router().weeklyDigest(DigestCounts(0, 0, 0, 0)))
    }

    @Test
    fun `message notifications have no timeout and no summary kind`() {
        val plan = router().route(input())!!
        assertNull(plan.timeoutMs)
        assertEquals(AlertKind.MESSAGE, plan.kind)
    }

    @Test
    fun `notification ids are stable and non negative`() {
        assertEquals(NotificationIds.message(7), NotificationIds.message(7))
        assertTrue(NotificationIds.message(Long.MAX_VALUE) >= 0)
        assertNotEquals(NotificationIds.message(7), NotificationIds.message(8))
        assertNotEquals(
            NotificationIds.status(NotificationIds.StatusKind.SAFE_MODE),
            NotificationIds.status(NotificationIds.StatusKind.NOT_ACTIVE),
        )
    }
}
