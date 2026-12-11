package dev.nightjar.app.domain.text

import dev.nightjar.app.domain.TestEvents
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Fate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The policy paragraph states what the rules do now and what happened, and the two never contradict each other. */
class PolicyTextTest {
    private val explainer = Explainer(MapStrings())

    private val policyWord = mapOf(PolicyAction.ALLOW to "allows", PolicyAction.HOLD to "holds", PolicyAction.BLOCK to "blocks")
    private val rulesWord = mapOf(PolicyAction.ALLOW to "allow", PolicyAction.HOLD to "hold", PolicyAction.BLOCK to "block")
    private val outcomeSentence =
        mapOf(
            MessageOutcome.SHOWN to "NightJar allowed this message.",
            MessageOutcome.ON_HOLD to "NightJar holds this message.",
            MessageOutcome.BLOCKED to "NightJar blocked this message.",
        )
    private val differs = "A different rule or an earlier setting applied to this message."

    @Test
    fun `every outcome and preset action gives a text that agrees with both`() {
        for (outcome in MessageOutcome.entries) {
            for (action in PolicyAction.entries) {
                val text = explainer.policyText(outcome, ClassPolicy(action, "Balanced"))
                val expected =
                    listOfNotNull(
                        "The Balanced preset ${policyWord.getValue(action)} this type of message.",
                        outcomeSentence.getValue(outcome),
                        differs.takeIf { action.outcome != outcome },
                    ).joinToString(" ")
                assertEquals(expected, text, "$outcome x $action")
                assertFalse(text.contains('{'), text)
                assertFalse(text.contains("By default"), text)
            }
        }
    }

    @Test
    fun `custom rules have no preset name`() {
        for (outcome in MessageOutcome.entries) {
            for (action in PolicyAction.entries) {
                for (name in listOf(null, "", " ")) {
                    val text = explainer.policyText(outcome, ClassPolicy(action, name))
                    assertTrue(text.startsWith("Your rules ${rulesWord.getValue(action)} this type of message. "), text)
                    assertEquals(action.outcome != outcome, text.endsWith(differs), "$outcome x $action: $text")
                }
            }
        }
    }

    @Test
    fun `a missing part is left out`() {
        assertEquals("", explainer.policyText(null, null))
        assertEquals("NightJar blocked this message.", explainer.policyText(MessageOutcome.BLOCKED, null))
        assertEquals(
            "The Strict preset blocks this type of message.",
            explainer.policyText(null, ClassPolicy(PolicyAction.BLOCK, "Strict")),
        )
    }

    @Test
    fun `the outcome comes from what happened to the message`() {
        fun outcome(fate: Fate) = MessageOutcome.of(TestEvents.inbound(ClassId.WAP_CP).copy(fate = fate))
        assertEquals(MessageOutcome.ON_HOLD, outcome(Fate.QUARANTINED))
        assertEquals(MessageOutcome.BLOCKED, outcome(Fate.BLOCKED))
        assertEquals(MessageOutcome.BLOCKED, outcome(Fate.BLOCKLIST))
        for (fate in listOf(Fate.SHOWN, Fate.APP, Fate.SYSTEM, Fate.RELEASED, Fate.ACCEPTED)) {
            assertEquals(MessageOutcome.SHOWN, outcome(fate), fate.name)
        }
        // No claim for a message that Android dropped or whose result NightJar did not see.
        for (fate in listOf(Fate.NO_RECEIVER, Fate.OEM_DROPPED, Fate.NACK_STORAGE, Fate.UNKNOWN, Fate.PENDING_UNLOCK)) {
            assertNull(outcome(fate), fate.name)
        }
        assertNull(MessageOutcome.of(TestEvents.outbound(ClassId.MO_DATA, callingPackage = "com.example.app")))
    }

    @Test
    fun `the explanation of a malformed message states no default action and ends with the policy`() {
        for (classId in listOf(ClassId.MALFORMED_SMS, ClassId.WAP_UNREADABLE)) {
            for (fate in listOf(Fate.SYSTEM, Fate.QUARANTINED, Fate.BLOCKED)) {
                val event = TestEvents.inbound(classId).copy(fate = fate)
                for (action in PolicyAction.entries) {
                    val text = explainer.explanation(event, null, ClassPolicy(action, "Balanced"))
                    assertFalse(text.contains("By default"), text)
                    assertFalse(text.contains("crash"), text)
                    assertTrue(text.endsWith(explainer.policyText(MessageOutcome.of(event), ClassPolicy(action, "Balanced"))), text)
                    if (fate != Fate.BLOCKED) assertFalse(text.contains("NightJar blocked this message"), text)
                }
                assertEquals(explainer.explanation(event), explainer.explanation(event, null, null).substringBefore("\n\nNightJar "))
            }
        }
    }
}
