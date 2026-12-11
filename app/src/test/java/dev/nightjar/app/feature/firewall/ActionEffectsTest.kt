package dev.nightjar.app.feature.firewall

import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** "What the active actions do" on Protection: the text comes from the actions of the rows, not from the preset name. */
class ActionEffectsTest {
    private val allActions = Verdict.entries.toList()

    private fun row(
        classId: ClassId,
        action: Verdict,
    ) = FirewallRow(classId, action, allActions)

    @Test
    fun `no rows give empty lists and no allowed class`() {
        val effects = actionEffects(emptyList())

        assertEquals(ActionEffects(blocks = emptyList(), holds = emptyList(), notifies = emptyList(), allows = 0), effects)
        assertFalse(effects.blocksMalformedSms)
    }

    @Test
    fun `each row is in the list of its action and the allowed rows are a count`() {
        val effects =
            actionEffects(
                listOf(
                    row(ClassId.WAP_UNREADABLE, Verdict.BLOCK),
                    row(ClassId.NORMAL, Verdict.ALLOW),
                    row(ClassId.WAP_CP, Verdict.QUARANTINE),
                    row(ClassId.SILENT, Verdict.NOTIFY),
                    row(ClassId.MWI, Verdict.ALLOW),
                    row(ClassId.MALFORMED_SMS, Verdict.BLOCK),
                    row(ClassId.FLASH, Verdict.NOTIFY),
                ),
            )

        assertEquals(listOf(ClassId.WAP_UNREADABLE, ClassId.MALFORMED_SMS), effects.blocks)
        assertEquals(listOf(ClassId.WAP_CP), effects.holds)
        assertEquals(listOf(ClassId.SILENT, ClassId.FLASH), effects.notifies)
        assertEquals(2, effects.allows)
    }

    @Test
    fun `every row is counted one time`() {
        val rows = ClassId.entries.mapIndexed { index, classId -> row(classId, allActions[index % allActions.size]) }

        val effects = actionEffects(rows)

        assertEquals(rows.size, effects.blocks.size + effects.holds.size + effects.notifies.size + effects.allows)
        assertEquals(rows.filter { it.action == Verdict.BLOCK }.map { it.classId }, effects.blocks)
        assertEquals(rows.filter { it.action == Verdict.QUARANTINE }.map { it.classId }, effects.holds)
        assertEquals(rows.filter { it.action == Verdict.NOTIFY }.map { it.classId }, effects.notifies)
    }

    @Test
    fun `the lists keep the order of the rows`() {
        val forward = listOf(row(ClassId.WAP_CP, Verdict.BLOCK), row(ClassId.SILENT, Verdict.BLOCK), row(ClassId.MWI, Verdict.BLOCK))

        assertEquals(listOf(ClassId.WAP_CP, ClassId.SILENT, ClassId.MWI), actionEffects(forward).blocks)
        assertEquals(listOf(ClassId.MWI, ClassId.SILENT, ClassId.WAP_CP), actionEffects(forward.reversed()).blocks)
    }

    @Test
    fun `the malformed SMS line shows only when that class is blocked`() {
        for (action in allActions) {
            val effects = actionEffects(listOf(row(ClassId.MALFORMED_SMS, action), row(ClassId.WAP_UNREADABLE, Verdict.BLOCK)))

            assertEquals(action == Verdict.BLOCK, effects.blocksMalformedSms, action.name)
        }
        assertFalse(actionEffects(listOf(row(ClassId.WAP_UNREADABLE, Verdict.BLOCK))).blocksMalformedSms)
        assertTrue(actionEffects(listOf(row(ClassId.MALFORMED_SMS, Verdict.BLOCK))).blocksMalformedSms)
    }

    @Test
    fun `a change of one row moves the class to the list of the new action`() {
        val before = listOf(row(ClassId.WAP_CP, Verdict.QUARANTINE), row(ClassId.SILENT, Verdict.ALLOW))
        val after = before.map { if (it.classId == ClassId.WAP_CP) it.copy(action = Verdict.BLOCK) else it }

        assertEquals(listOf(ClassId.WAP_CP), actionEffects(before).holds)
        assertEquals(emptyList<ClassId>(), actionEffects(before).blocks)
        assertEquals(emptyList<ClassId>(), actionEffects(after).holds)
        assertEquals(listOf(ClassId.WAP_CP), actionEffects(after).blocks)
        assertEquals(1, actionEffects(after).allows)
    }
}
