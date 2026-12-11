package dev.nightjar.app.feature.firewall

import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.EnforcementMatrix
import dev.nightjar.rules.Preset
import dev.nightjar.rules.Presets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The action sheet of a class: its four actions, their limits, and the verdict that a choice writes. */
class ProtectionChoiceTest {
    private val rows = firewallRows(Presets.classActions(Preset.RECOMMENDED))

    @Test
    fun `every class lists the four actions in one order`() {
        val order = listOf(Verdict.ALLOW, Verdict.NOTIFY, Verdict.QUARANTINE, Verdict.BLOCK)

        rows.forEach { row -> assertEquals(order, actionChoices(row).map { it.verdict }, row.classId.name) }
    }

    @Test
    fun `an action is on only when the matrix allows it`() {
        rows.forEach { row ->
            val allowed = EnforcementMatrix.allowedClassActions(row.classId)
            actionChoices(row).forEach { choice ->
                assertEquals(choice.verdict in allowed, choice.enabled, row.classId.name + " " + choice.verdict.name)
            }
        }
    }

    @Test
    fun `exactly the active action is selected`() {
        rows.forEach { row ->
            val selected = actionChoices(row).filter { it.selected }.map { it.verdict }

            assertEquals(listOf(row.action), selected, row.classId.name)
        }
    }

    @Test
    fun `a class without a hook has Hold and Block off with the no hook limit`() {
        val noHook = rows.filter { EnforcementMatrix.noOwnEnforcementPoint(it.classId) }

        noHook.forEach { row ->
            val limits = actionChoices(row).associate { it.verdict to it.limit }

            assertEquals(ChoiceLimit.NO_HOOK, limits[Verdict.QUARANTINE], row.classId.name)
            assertEquals(ChoiceLimit.NO_HOOK, limits[Verdict.BLOCK], row.classId.name)
        }
    }

    @Test
    fun `a class with a hook never shows the no hook limit`() {
        rows.filterNot { EnforcementMatrix.noOwnEnforcementPoint(it.classId) }.forEach { row ->
            assertFalse(actionChoices(row).any { it.limit == ChoiceLimit.NO_HOOK }, row.classId.name)
        }
    }

    @Test
    fun `a choice writes its verdict from any active action`() {
        val row = FirewallRow(ClassId.SILENT, Verdict.BLOCK, Verdict.entries.toList())

        assertEquals(Verdict.NOTIFY, verdictForChoice(row, Verdict.NOTIFY))
        assertEquals(Verdict.ALLOW, verdictForChoice(row, Verdict.ALLOW))
        assertEquals(Verdict.QUARANTINE, verdictForChoice(row, Verdict.QUARANTINE))
    }

    @Test
    fun `the active action and an action that the matrix does not allow write nothing`() {
        val row = FirewallRow(ClassId.SILENT, Verdict.NOTIFY, listOf(Verdict.ALLOW, Verdict.NOTIFY))

        assertNull(verdictForChoice(row, Verdict.NOTIFY))
        assertNull(verdictForChoice(row, Verdict.BLOCK))
        assertNull(verdictForChoice(row, Verdict.QUARANTINE))
    }

    @Test
    fun `record only is a class without a hook that is on Allow`() {
        val noHook = ClassId.entries.first { EnforcementMatrix.noOwnEnforcementPoint(it) }
        val hooked = ClassId.entries.first { !EnforcementMatrix.noOwnEnforcementPoint(it) }
        val actions = listOf(Verdict.ALLOW, Verdict.NOTIFY)

        assertTrue(FirewallRow(noHook, Verdict.ALLOW, actions).recordOnly())
        assertFalse(FirewallRow(noHook, Verdict.NOTIFY, actions).recordOnly())
        assertFalse(FirewallRow(hooked, Verdict.ALLOW, actions).recordOnly())
    }

    @Test
    fun `each verdict has its own action word`() {
        assertEquals(
            Verdict.entries.size,
            Verdict.entries
                .map { verdictWordRes(it) }
                .toSet()
                .size,
        )
    }
}
