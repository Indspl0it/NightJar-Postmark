package dev.nightjar.app.notifications

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import dev.nightjar.app.domain.notify.AlertKind
import dev.nightjar.app.domain.notify.AlertPlan
import dev.nightjar.app.domain.notify.ChannelId
import dev.nightjar.app.domain.notify.DeepLinks
import dev.nightjar.app.domain.notify.NotificationAction
import dev.nightjar.app.domain.notify.NotificationIds
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.app.domain.text.MapStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The built notification: lock-screen redaction, the group summary, the actions and the priority. All text is
 * synthetic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotifierTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val explainer = Explainer(MapStrings())
    private val channels = NotificationChannels(context, explainer)
    private val notifier = Notifier(context, explainer, channels)
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        channels.ensureCreated()
    }

    private fun plan(
        id: Long,
        channel: ChannelId = ChannelId.SUSPICIOUS,
        group: String? = "nightjar.group:sim0",
        alerting: Boolean = false,
        actions: List<NotificationAction> = listOf(NotificationAction.ALLOW, NotificationAction.BLOCK),
    ) = AlertPlan(
        kind = AlertKind.MESSAGE,
        channel = channel,
        notificationId = NotificationIds.message(id),
        title = "Suspicious · Flash SMS on hold",
        text = "From SENDER-EXAMPLE. Release it or block it.",
        bigText = "Synthetic body text\nFrom SENDER-EXAMPLE. Release it or block it.",
        publicTitle = "NightJar · Suspicious",
        publicText = "",
        groupKey = group,
        alerting = alerting,
        onlyAlertOnce = false,
        actions = actions,
        deepLink = DeepLinks.message(id),
        subText = "SIM 1",
        messageId = id,
        whenMs = 1_700_000_000_000L,
    )

    private fun allText(notification: Notification): String =
        notification.extras
            .keySet()
            .mapNotNull { notification.extras.get(it) as? CharSequence }
            .joinToString("\n")

    @Test
    fun `the lock screen version has no sender, type, SIM, text or action`() {
        val built = notifier.build(plan(1))
        assertEquals(Notification.VISIBILITY_PRIVATE, built.visibility)
        val public = built.publicVersion
        assertNotNull(public)
        assertEquals(Notification.VISIBILITY_PUBLIC, public.visibility)
        assertEquals("NightJar · Suspicious", public.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        val text = allText(public)
        for (secret in listOf("SENDER-EXAMPLE", "Flash SMS", "Synthetic body text", "SIM 1", "Release")) {
            assertFalse("$secret in: $text", text.contains(secret))
        }
        assertNull(public.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertTrue(public.actions.isNullOrEmpty())
    }

    @Test
    fun `a public text that repeats the title is left out`() {
        val built = notifier.build(plan(1).copy(publicTitle = "NightJar activity", publicText = "NightJar activity"))
        assertNull(built.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
    }

    @Test
    fun `actions are immutable pending intents with the labels Release and Block`() {
        val built = notifier.build(plan(1))
        assertEquals(listOf("Release", "Block"), built.actions.map { it.title.toString() })
        for (intent in built.actions.map { it.actionIntent } + built.contentIntent) {
            assertTrue(shadowOf(intent).flags and PendingIntent.FLAG_IMMUTABLE != 0)
        }
        // Release and Block work without the UI; the tap opens the message.
        assertTrue(built.actions.all { shadowOf(it.actionIntent).isBroadcastIntent })
        assertTrue(shadowOf(built.contentIntent).isActivityIntent)
    }

    @Test
    fun `only the threat channel has high priority and a silent plan is silent`() {
        assertEquals(NotificationCompat.PRIORITY_HIGH, notifier.build(plan(1, ChannelId.THREAT, alerting = true)).priority)
        for (channel in ChannelId.entries - ChannelId.THREAT) {
            assertTrue(channel.name, notifier.build(plan(1, channel)).priority < NotificationCompat.PRIORITY_DEFAULT)
        }
        val silent = notifier.build(plan(1))
        // NotificationCompat.setSilent gives a child GROUP_ALERT_SUMMARY: the child cannot alert, and the summary is
        // silent too. An alerting child keeps GROUP_ALERT_CHILDREN.
        assertEquals(Notification.GROUP_ALERT_SUMMARY, silent.groupAlertBehavior)
        assertEquals(
            Notification.GROUP_ALERT_CHILDREN,
            notifier.build(plan(1, ChannelId.THREAT, alerting = true)).groupAlertBehavior,
        )
        assertEquals(1_700_000_000_000L, silent.`when`)
    }

    @Test
    fun `each group gets one silent summary that counts its messages`() {
        assertTrue(notifier.post(plan(1)))
        assertTrue(notifier.post(plan(2)))
        assertTrue(notifier.post(plan(3, group = "nightjar.group:sim1")))

        val active = manager.activeNotifications
        val summaries = active.filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 }
        assertEquals(2, summaries.size)
        assertEquals(5, active.size)
        val sim0 = summaries.single { it.notification.group == "nightjar.group:sim0" }
        assertEquals(NotificationIds.groupSummary("nightjar.group:sim0"), sim0.id)
        assertEquals(
            "Messages: 2",
            sim0.notification.extras
                .getCharSequence(Notification.EXTRA_TITLE)
                .toString(),
        )
        assertEquals(Notification.GROUP_ALERT_CHILDREN, sim0.notification.groupAlertBehavior)
        assertTrue(sim0.notification.actions.isNullOrEmpty())
        assertFalse(allText(sim0.notification.publicVersion).contains("SIM 1"))
    }

    @Test
    fun `the summary leaves with the last message of its group`() {
        notifier.post(plan(1))
        notifier.post(plan(2))
        notifier.cancel(NotificationIds.message(1))
        assertEquals(2, manager.activeNotifications.size)
        notifier.cancel(NotificationIds.message(2))
        assertEquals(0, manager.activeNotifications.size)
    }

    @Test
    fun `a plan without a group posts no summary`() {
        notifier.post(plan(1, group = null))
        assertEquals(1, manager.activeNotifications.size)
    }
}
