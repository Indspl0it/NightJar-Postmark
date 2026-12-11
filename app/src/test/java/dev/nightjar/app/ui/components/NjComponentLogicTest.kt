package dev.nightjar.app.ui.components

import androidx.compose.ui.graphics.Color
import dev.nightjar.app.domain.ClassFamily
import dev.nightjar.app.ui.theme.NjAccent
import dev.nightjar.app.ui.theme.NjSurfaceMode
import dev.nightjar.app.ui.theme.njRoles
import dev.nightjar.contract.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pure parts of the component library (colours, bar heights, collapse threshold, type icons). */
class NjComponentLogicTest {
    private val dark = njRoles(NjSurfaceMode.DARK, NjAccent.NIGHT_BLUE.dark)
    private val light = njRoles(NjSurfaceMode.LIGHT, NjAccent.NIGHT_BLUE.light)

    @Test
    fun `allow hold and block use the main text colour in both themes`() {
        // Colour budget: an action label is never coloured. Severity colour stays on the badge, tag and row glyph.
        listOf(dark, light).forEach { roles ->
            NjAction.entries.forEach { assertEquals(roles.tx, njActionColor(roles, it)) }
        }
    }

    @Test
    fun `each action has its own label resource`() {
        val labels = NjAction.entries.map { njActionLabelRes(it) }
        assertEquals(labels.size, labels.toSet().size)
    }

    @Test
    fun `severity colours follow info mu notable tx suspicious sus high hi`() {
        assertEquals(dark.mu, severityColor(dark, Severity.INFO))
        assertEquals(dark.tx, severityColor(dark, Severity.NOTABLE))
        assertEquals(dark.sus, severityColor(dark, Severity.SUSPICIOUS))
        assertEquals(dark.hi, severityColor(dark, Severity.HIGH))
    }

    @Test
    fun `badge fill is the neutral s3 for every colour`() {
        assertEquals(dark.s3, badgeContainer(dark, dark.hi))
        assertEquals(light.s3, badgeContainer(light, light.ok))
        assertNotEquals(Color.Unspecified, badgeContainer(light, light.ok))
    }

    @Test
    fun `tallest bar has fraction 1 and others scale`() {
        val f = barFractions(listOf(4, 6, 3, 9, 7, 12, 6), 0.1f)
        assertEquals(7, f.size)
        assertEquals(1f, f[5])
        assertEquals(0.5f, f[1])
    }

    @Test
    fun `a bar of 0 keeps the minimum height`() {
        val f = barFractions(listOf(0, 10), 0.12f)
        assertEquals(0.12f, f[0])
        assertEquals(1f, f[1])
    }

    @Test
    fun `no data gives minimum bars and no crash`() {
        assertEquals(listOf(0.12f, 0.12f), barFractions(listOf(0, 0), 0.12f))
        assertTrue(barFractions(emptyList(), 0.12f).isEmpty())
    }

    @Test
    fun `a negative value counts as 0`() {
        assertEquals(0.1f, barFractions(listOf(-3, 5), 0.1f)[0])
    }

    @Test
    fun `title collapses after the first item or after the threshold`() {
        assertFalse(titleCollapsed(0, 0, 100f))
        assertFalse(titleCollapsed(0, 100, 100f))
        assertTrue(titleCollapsed(0, 101, 100f))
        assertTrue(titleCollapsed(1, 0, 100f))
    }

    @Test
    fun `every class family has a type icon`() {
        ClassFamily.entries.forEach { assertNotEquals(null, typeIconFor(it)) }
    }
}
