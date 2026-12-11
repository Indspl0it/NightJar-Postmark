package dev.nightjar.app.feature.detail

import dev.nightjar.app.domain.TestEvents
import dev.nightjar.app.domain.model.EventFacts
import dev.nightjar.app.domain.text.PolicyAction
import dev.nightjar.app.ui.components.NjAction
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Fate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import dev.nightjar.app.domain.text.MessageOutcome as SharedOutcome

/**
 * The outcome tag of the detail screen. The shared outcome decides Shown, On hold and Blocked, so the list, the
 * notifications and this screen agree. All events are synthetic.
 */
class DetailOutcomeTest {
    private fun inbound(
        fate: Fate,
        classId: ClassId = ClassId.NORMAL,
    ): EventFacts = TestEvents.inbound(classId).copy(fate = fate)

    private fun outcome(
        event: EventFacts,
        quarantined: Boolean = false,
        report: Boolean = false,
    ): MessageOutcome = messageOutcomeOf(event, isQuarantined = quarantined, isReport = report)

    @Test
    fun `a message that the phone showed is Shown`() {
        for (fate in listOf(Fate.SHOWN, Fate.APP, Fate.SYSTEM, Fate.CARRIER, Fate.ACCEPTED, Fate.OEM_REDIRECTED)) {
            val result = outcome(inbound(fate))
            assertEquals(MessageOutcome.SHOWN, result, fate.name)
            assertEquals(NjAction.ALLOW, actionBadgeOf(result), fate.name)
            assertEquals(TimelineTone.INFO, outcomeTone(result), fate.name)
        }
    }

    @Test
    fun `a held message is On hold, from the fate and from the hold flag of the row`() {
        val byFate = outcome(inbound(Fate.QUARANTINED, ClassId.WAP_CP))
        assertEquals(MessageOutcome.ON_HOLD, byFate)
        assertEquals(NjAction.HOLD, actionBadgeOf(byFate))
        assertEquals(TimelineTone.HOLD, outcomeTone(byFate))
        // The row still has the hold flag: the message is on hold until the user releases or blocks it.
        assertEquals(MessageOutcome.ON_HOLD, outcome(inbound(Fate.QUARANTINED, ClassId.WAP_CP), quarantined = true))
        assertEquals(MessageOutcome.ON_HOLD, outcome(inbound(Fate.NOT_DISPATCHED, ClassId.WAP_CP), quarantined = true))
    }

    @Test
    fun `a blocked message is Blocked, also when the row has the hold flag`() {
        for (fate in listOf(Fate.BLOCKED, Fate.BLOCKLIST)) {
            val result = outcome(inbound(fate, ClassId.WAP_CP))
            assertEquals(MessageOutcome.BLOCKED, result, fate.name)
            assertEquals(NjAction.BLOCK, actionBadgeOf(result), fate.name)
            assertEquals(TimelineTone.BLOCK, outcomeTone(result), fate.name)
            assertEquals(MessageOutcome.BLOCKED, outcome(inbound(fate, ClassId.WAP_CP), quarantined = true), fate.name)
        }
    }

    @Test
    fun `a released message is Released and has the Allow badge`() {
        val result = outcome(inbound(Fate.RELEASED, ClassId.WAP_CP))
        assertEquals(MessageOutcome.RELEASED, result)
        assertEquals(NjAction.ALLOW, actionBadgeOf(result))
        assertEquals(TimelineTone.INFO, outcomeTone(result))
    }

    @Test
    fun `a message that Android dropped is Not shown and has no badge`() {
        val dropped =
            listOf(
                Fate.NO_RECEIVER,
                Fate.OEM_DROPPED,
                Fate.NACK_STORAGE,
                Fate.REJECTED,
                Fate.NOT_DISPATCHED,
                Fate.PHONE_STOPPED,
                Fate.UNLOCK_EXPIRED,
            )
        for (fate in dropped) {
            val result = outcome(inbound(fate))
            assertEquals(MessageOutcome.NOT_SHOWN, result, fate.name)
            assertNotEquals(MessageOutcome.SHOWN, result, fate.name)
            assertNull(actionBadgeOf(result), fate.name)
            assertEquals(TimelineTone.INFO, outcomeTone(result), fate.name)
        }
    }

    @Test
    fun `a message that waits is Waiting and has no badge`() {
        for (fate in listOf(Fate.INCOMPLETE, Fate.PENDING_UNLOCK)) {
            val result = outcome(inbound(fate))
            assertEquals(MessageOutcome.WAITING, result, fate.name)
            assertNull(actionBadgeOf(result), fate.name)
        }
    }

    @Test
    fun `a sent message is Sent or Not sent and has no badge`() {
        val sent = TestEvents.outbound(ClassId.MO_VISIBLE)
        for (fate in listOf(Fate.SENT, Fate.SEND_UNCONFIRMED)) {
            val result = outcome(sent.copy(fate = fate))
            assertEquals(MessageOutcome.SENT, result, fate.name)
            assertNull(actionBadgeOf(result), fate.name)
        }
        for (fate in listOf(Fate.SEND_FAILED, Fate.NOT_SENT)) {
            val result = outcome(sent.copy(fate = fate))
            assertEquals(MessageOutcome.NOT_SENT, result, fate.name)
            assertNull(actionBadgeOf(result), fate.name)
        }
    }

    @Test
    fun `a send that the user blocked for the app is Blocked`() {
        val blocked =
            TestEvents.outbound(ClassId.MO_DATA).copy(
                fate = Fate.BLOCKED,
                fateDetail = mapOf(EventFacts.FATE_DETAIL_REASON to EventFacts.REASON_OUTGOING_BLOCK),
            )
        assertEquals(SharedOutcome.BLOCKED, SharedOutcome.of(blocked))
        assertEquals(MessageOutcome.BLOCKED, outcome(blocked))
        assertEquals(NjAction.BLOCK, actionBadgeOf(outcome(blocked)))
    }

    @Test
    fun `a delivery report is a report whatever its fate, and has no badge`() {
        // The delivery links of the row say that it is a report.
        assertEquals(MessageOutcome.REPORT, outcome(inbound(Fate.SYSTEM), report = true))
        assertEquals(MessageOutcome.REPORT, outcome(inbound(Fate.BLOCKED), report = true))
        // The status report class alone is enough, also before the links exist.
        for (fate in listOf(Fate.SYSTEM, Fate.SHOWN, Fate.NO_RECEIVER, Fate.QUARANTINED)) {
            val result = outcome(inbound(fate, ClassId.STATUS))
            assertEquals(MessageOutcome.REPORT, result, fate.name)
            assertNull(actionBadgeOf(result), fate.name)
        }
        assertEquals(MessageOutcome.REPORT, outcome(inbound(Fate.SYSTEM, ClassId.STATUS), quarantined = true))
    }

    @Test
    fun `an unknown result is Result unknown, never Shown`() {
        val result = outcome(inbound(Fate.UNKNOWN))
        assertEquals(MessageOutcome.UNKNOWN, result)
        assertNull(actionBadgeOf(result))
        // An outgoing message with a fate of an incoming message has no shared outcome: it is not "Shown".
        assertEquals(MessageOutcome.UNKNOWN, outcome(TestEvents.outbound(ClassId.MO_VISIBLE).copy(fate = Fate.SHOWN)))
    }

    @Test
    fun `the tag agrees with the shared outcome for every fate of an incoming message`() {
        for (fate in Fate.entries) {
            val event = inbound(fate, ClassId.WAP_CP)
            val result = outcome(event)
            when (SharedOutcome.of(event)) {
                SharedOutcome.SHOWN -> {
                    assertTrue(result == MessageOutcome.SHOWN || result == MessageOutcome.RELEASED, fate.name)
                }

                SharedOutcome.ON_HOLD -> {
                    assertEquals(MessageOutcome.ON_HOLD, result, fate.name)
                }

                SharedOutcome.BLOCKED -> {
                    assertEquals(MessageOutcome.BLOCKED, result, fate.name)
                }

                null -> {
                    assertNotEquals(MessageOutcome.SHOWN, result, fate.name)
                    assertNotEquals(MessageOutcome.RELEASED, result, fate.name)
                    assertNull(actionBadgeOf(result), fate.name)
                }
            }
        }
    }

    @Test
    fun `the three shared words use the canonical strings`() {
        assertEquals(dev.nightjar.app.R.string.outcome_shown, MessageOutcome.SHOWN.word)
        assertEquals(dev.nightjar.app.R.string.outcome_on_hold, MessageOutcome.ON_HOLD.word)
        assertEquals(dev.nightjar.app.R.string.outcome_blocked, MessageOutcome.BLOCKED.word)
    }

    @Test
    fun `the policy differs only when a comparable outcome is not the action of the rules`() {
        assertFalse(policyDiffers(PolicyAction.ALLOW, MessageOutcome.SHOWN, null))
        assertFalse(policyDiffers(PolicyAction.HOLD, MessageOutcome.ON_HOLD, RuleAction.HOLD))
        assertFalse(policyDiffers(PolicyAction.BLOCK, MessageOutcome.BLOCKED, RuleAction.BLOCK))
        // The preset changed after the message arrived, or a rule for one sender applied.
        assertTrue(policyDiffers(PolicyAction.BLOCK, MessageOutcome.SHOWN, null))
        assertTrue(policyDiffers(PolicyAction.ALLOW, MessageOutcome.BLOCKED, RuleAction.BLOCK))
        assertTrue(policyDiffers(PolicyAction.HOLD, MessageOutcome.BLOCKED, RuleAction.BLOCK))
        assertTrue(policyDiffers(PolicyAction.ALLOW, MessageOutcome.ON_HOLD, RuleAction.HOLD))
    }

    @Test
    fun `the policy does not differ when another sentence gives the cause`() {
        // "The rule action had no effect" is on the card already.
        assertFalse(policyDiffers(PolicyAction.BLOCK, MessageOutcome.SHOWN, RuleAction.BLOCK))
        assertFalse(policyDiffers(PolicyAction.HOLD, MessageOutcome.SHOWN, RuleAction.HOLD))
        // The user released the message: the outcome sentence says so.
        assertFalse(policyDiffers(PolicyAction.HOLD, MessageOutcome.RELEASED, RuleAction.HOLD))
        // No policy, and outcomes that no action gives.
        assertFalse(policyDiffers(null, MessageOutcome.SHOWN, null))
        for (outcome in listOf(MessageOutcome.NOT_SHOWN, MessageOutcome.WAITING, MessageOutcome.UNKNOWN)) {
            for (action in PolicyAction.entries) assertFalse(policyDiffers(action, outcome, null), "$action $outcome")
        }
    }
}
