package dev.nightjar.app.feature.messages

import dev.nightjar.app.data.model.FeedChip
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The quick chips, the removable chips, the count line and the search highlight of the Messages list. */
class MessagesFilterLogicTest {
    private val blocked = outcomeFates(RowFate.BLOCKED)

    // ------------------------------------------------------------------ quick chips

    @Test
    fun `each quick chip is one filter on the unfiltered list`() {
        val base = FilterSpec()
        assertEquals(base, quickSpec(QuickChip.ALL, base))
        assertEquals(FilterSpec(severities = setOf(Severity.SUSPICIOUS, Severity.HIGH)), quickSpec(QuickChip.THREATS, base))
        assertEquals(FilterSpec(chip = FeedChip.QUARANTINED), quickSpec(QuickChip.ON_HOLD, base))
        assertEquals(FilterSpec(fates = blocked), quickSpec(QuickChip.BLOCKED, base))
        assertEquals(FilterSpec(classIds = setOf(ClassId.STATUS)), quickSpec(QuickChip.REPORTS, base))
        assertTrue(Fate.BLOCKED in blocked)
    }

    @Test
    fun `a quick chip is recognised from its filter, with and without a search text`() {
        QuickChip.entries.forEach { chip ->
            val spec = quickSpec(chip, FilterSpec())
            assertEquals(chip, quickChipOf(spec), "$chip")
            assertEquals(chip, quickChipOf(spec.copy(search = "2948")), "$chip with a search")
            // The saved "Delivery reports" setting is not a condition.
            assertEquals(chip, quickChipOf(quickSpec(chip, FilterSpec(showDeliveryReports = false))), "$chip, reports hidden")
        }
    }

    @Test
    fun `the chip of an earlier version shows as the quick chip with the same rows`() {
        assertEquals(QuickChip.THREATS, quickChipOf(FilterSpec(chip = FeedChip.SUSPICIOUS)))
        assertEquals(QuickChip.ON_HOLD, quickChipOf(FilterSpec(chip = FeedChip.QUARANTINED)))
        assertEquals(QuickChip.ALL, quickChipOf(FilterSpec(chip = FeedChip.ALL)))
    }

    @Test
    fun `a filter with another condition is no quick chip`() {
        assertNull(quickChipOf(FilterSpec(starredOnly = true)))
        assertNull(quickChipOf(FilterSpec(chip = FeedChip.QUARANTINED, starredOnly = true)))
        // Home sets one fate. The quick chip "Blocked" has every blocked fate.
        if (blocked.size > 1) assertNull(quickChipOf(FilterSpec(fates = setOf(Fate.BLOCKED))))
        assertNull(quickChipOf(FilterSpec(severities = setOf(Severity.HIGH))))
        assertNull(quickChipOf(FilterSpec(chip = FeedChip.OUTGOING)))
    }

    @Test
    fun `a tap on a quick chip replaces every condition and keeps the search and the reports setting`() {
        val spec =
            FilterSpec(
                classIds = setOf(ClassId.SILENT),
                starredOnly = true,
                slot = 1,
                fromWall = 10,
                toWall = 20,
                rangePreset = "TODAY",
                search = "2948",
                showDeliveryReports = false,
            )
        assertEquals(
            FilterSpec(chip = FeedChip.QUARANTINED, search = "2948", showDeliveryReports = false),
            withQuickChip(spec, QuickChip.ON_HOLD),
        )
        assertEquals(FilterSpec(search = "2948", showDeliveryReports = false), withQuickChip(spec, QuickChip.ALL))
        assertEquals(FilterSpec(search = "2948", showDeliveryReports = false), clearedFilters(spec))
    }

    // ------------------------------------------------------------------ chips of an earlier version

    @Test
    fun `every old chip value keeps its rows when it moves into its field`() {
        FeedChip.entries.forEach { chip ->
            val old = FilterSpec(chip = chip, classIds = setOf(ClassId.SILENT), severities = setOf(Severity.NOTABLE))
            assertEquals(old.toArgs(), old.normalized().toArgs(), "$chip")
        }
        assertEquals(FilterSpec(direction = Direction.OUT), FilterSpec(chip = FeedChip.OUTGOING).normalized())
        assertEquals(FilterSpec(slot = 0), FilterSpec(chip = FeedChip.SIM1).normalized())
        assertEquals(FilterSpec(slot = 1), FilterSpec(chip = FeedChip.SIM2).normalized())
        assertEquals(FilterSpec(classIds = FilterSpec.BROADCAST_CLASSES.toSet()), FilterSpec(chip = FeedChip.BROADCASTS).normalized())
        assertEquals(FilterSpec(chip = FeedChip.QUARANTINED), FilterSpec(chip = FeedChip.QUARANTINED).normalized())
    }

    @Test
    fun `an old chip value shows as removable chips`() {
        assertEquals(listOf(ActiveFilter.DirectionIs(Direction.OUT)), activeFilters(FilterSpec(chip = FeedChip.OUTGOING)))
        assertEquals(listOf(ActiveFilter.Sim(0)), activeFilters(FilterSpec(chip = FeedChip.SIM1)))
        assertEquals(listOf(ActiveFilter.Sim(1)), activeFilters(FilterSpec(chip = FeedChip.SIM2)))
        assertEquals(
            FilterSpec.BROADCAST_CLASSES.map { ActiveFilter.Type(it) }.toSet(),
            activeFilters(FilterSpec(chip = FeedChip.BROADCASTS)).toSet(),
        )
        // A removed chip leaves the default filter.
        assertEquals(FilterSpec(), FilterSpec(chip = FeedChip.SIM2).without(ActiveFilter.Sim(1)))
        assertEquals(FilterSpec(), FilterSpec(chip = FeedChip.OUTGOING).without(ActiveFilter.DirectionIs(Direction.OUT)))
    }

    // ------------------------------------------------------------------ the conditions and their count

    @Test
    fun `the conditions come in the order of the chip row`() {
        val spec =
            FilterSpec(
                starredOnly = true,
                severities = setOf(Severity.SUSPICIOUS),
                slot = 1,
                classIds = setOf(ClassId.SILENT),
                fromWall = 10,
                toWall = 20,
                search = "2948",
            )
        assertEquals(
            listOf(
                ActiveFilter.Date,
                ActiveFilter.Type(ClassId.SILENT),
                ActiveFilter.Sim(1),
                ActiveFilter.SeverityIs(Severity.SUSPICIOUS),
                ActiveFilter.Starred,
            ),
            activeFilters(spec),
        )
        assertEquals(5, activeFilterCount(spec))
    }

    @Test
    fun `the count has no search text and no reports setting`() {
        assertEquals(0, activeFilterCount(FilterSpec()))
        assertEquals(0, activeFilterCount(FilterSpec(search = "2948")))
        assertEquals(0, activeFilterCount(FilterSpec(showDeliveryReports = false)))
        assertFalse(hasFilters(FilterSpec(search = "2948")))
        assertEquals(1, activeFilterCount(FilterSpec(chip = FeedChip.QUARANTINED)))
        assertEquals(listOf(ActiveFilter.Outcome(RowFate.ON_HOLD)), activeFilters(FilterSpec(chip = FeedChip.QUARANTINED)))
        assertEquals(
            3,
            activeFilterCount(FilterSpec(classIds = setOf(ClassId.SILENT), severities = setOf(Severity.SUSPICIOUS), unreviewedOnly = true)),
        )
    }

    @Test
    fun `the advanced conditions each have a chip`() {
        val spec =
            FilterSpec(
                attentionOnly = true,
                unreviewedOnly = true,
                direction = Direction.IN,
                originatorQuery = " +9190 ",
                port = 2948,
                contentType = "application/vnd.wap",
                packageQuery = "Messages",
                subId = 3,
            )
        assertEquals(
            listOf(
                ActiveFilter.Subscription(3),
                ActiveFilter.ToReview,
                ActiveFilter.Attention,
                ActiveFilter.DirectionIs(Direction.IN),
                ActiveFilter.Sender("+9190"),
                ActiveFilter.Port(2948),
                ActiveFilter.ContentType("application/vnd.wap"),
                ActiveFilter.App("Messages"),
            ),
            activeFilters(spec),
        )
        assertTrue(hasMoreConditions(spec))
        assertFalse(hasMoreConditions(FilterSpec(starredOnly = true, slot = 0)))
        // Each chip has its own key, so the row keeps the chips apart.
        assertEquals(activeFilters(spec).size, activeFilters(spec).map { it.key }.toSet().size)
    }

    @Test
    fun `a removed chip takes only its condition`() {
        val spec =
            FilterSpec(
                chip = FeedChip.QUARANTINED,
                classIds = setOf(ClassId.SILENT, ClassId.WAP_CP),
                severities = setOf(Severity.HIGH),
                slot = 0,
                starredOnly = true,
                fromWall = 10,
                toWall = 20,
                rangePreset = "TODAY",
                search = "2948",
                showDeliveryReports = false,
            )
        assertEquals(spec.copy(fromWall = null, toWall = null, rangePreset = null), spec.without(ActiveFilter.Date))
        assertEquals(spec.copy(classIds = setOf(ClassId.WAP_CP)), spec.without(ActiveFilter.Type(ClassId.SILENT)))
        assertEquals(spec.copy(slot = null), spec.without(ActiveFilter.Sim(0)))
        assertEquals(spec.copy(severities = emptySet()), spec.without(ActiveFilter.SeverityIs(Severity.HIGH)))
        assertEquals(spec.copy(starredOnly = false), spec.without(ActiveFilter.Starred))
        assertEquals(spec.copy(chip = FeedChip.ALL), spec.without(ActiveFilter.Outcome(RowFate.ON_HOLD)))
        // All chips removed, one after the other: only the search and the reports setting stay.
        val left = activeFilters(spec).fold(spec) { current, filter -> current.without(filter) }
        assertEquals(clearedFilters(spec), left)
        assertEquals(0, activeFilterCount(left))
    }

    // ------------------------------------------------------------------ outcome

    @Test
    fun `on hold alone is the on-hold chip, and with a second outcome it is a set of fates`() {
        val held = toggleOutcome(FilterSpec(), RowFate.ON_HOLD)
        assertEquals(FilterSpec(chip = FeedChip.QUARANTINED), held)
        assertEquals(setOf(RowFate.ON_HOLD), outcomesOf(held))

        val both = toggleOutcome(held, RowFate.BLOCKED)
        assertEquals(FeedChip.ALL, both.chip)
        assertTrue(both.fates.containsAll(blocked))
        assertTrue(outcomesOf(both).containsAll(setOf(RowFate.ON_HOLD, RowFate.BLOCKED)))

        // A second tap removes the outcome.
        assertEquals(FilterSpec(), toggleOutcome(held, RowFate.ON_HOLD))
        assertEquals(FilterSpec(fates = blocked), withOutcomes(FilterSpec(), setOf(RowFate.BLOCKED)))
        assertEquals(FilterSpec(), toggleOutcome(FilterSpec(fates = blocked), RowFate.BLOCKED))
    }

    @Test
    fun `every outcome of the sheet has a fate`() {
        assertEquals(RowFate.entries.toSet(), FILTER_OUTCOMES.toSet())
        FILTER_OUTCOMES.filter { it != RowFate.ON_HOLD }.forEach { outcome ->
            val spec = withOutcomes(FilterSpec(), setOf(outcome))
            assertTrue(spec.fates.isNotEmpty(), "$outcome")
            assertTrue(outcome in outcomesOf(spec), "$outcome")
        }
    }

    // ------------------------------------------------------------------ the type chips of the sheet

    @Test
    fun `the folded type group shows the common types and every selected type`() {
        val all = filterableClasses()
        val rare = all.first { it !in shownTypes(emptySet(), expanded = false) }
        val folded = shownTypes(setOf(rare), expanded = false)
        assertTrue(rare in folded)
        assertTrue(ClassId.SILENT in folded)
        assertTrue(folded.size < all.size)
        assertEquals(all, shownTypes(setOf(rare), expanded = true))
    }

    // ------------------------------------------------------------------ chip row and count line

    @Test
    fun `the chip row shows quick chips, conditions, or nothing`() {
        assertEquals(ChipRow.Quick(QuickChip.ALL), chipRowOf(FilterSpec()))
        assertEquals(ChipRow.Quick(QuickChip.BLOCKED), chipRowOf(FilterSpec(fates = blocked)))
        assertEquals(ChipRow.Active(listOf(ActiveFilter.Starred)), chipRowOf(FilterSpec(starredOnly = true)))
        // A search has no quick chips: only the conditions that still apply to it.
        assertEquals(ChipRow.None, chipRowOf(FilterSpec(search = "2948")))
        assertEquals(ChipRow.Active(listOf(ActiveFilter.Starred)), chipRowOf(FilterSpec(starredOnly = true, search = "2948")))
        assertEquals(
            ChipRow.Active(listOf(ActiveFilter.Outcome(RowFate.ON_HOLD))),
            chipRowOf(FilterSpec(chip = FeedChip.QUARANTINED, search = "2948")),
        )
    }

    @Test
    fun `the Filter button counts the removable chips and not a quick chip`() {
        assertEquals(0, filterBadgeCount(FilterSpec()))
        assertEquals(0, filterBadgeCount(quickSpec(QuickChip.THREATS, FilterSpec())))
        assertEquals(0, filterBadgeCount(FilterSpec(chip = FeedChip.QUARANTINED)))
        assertEquals(0, filterBadgeCount(FilterSpec(search = "2948")))
        assertEquals(2, filterBadgeCount(FilterSpec(starredOnly = true, slot = 1)))
        // In a search the quick chips do not show, so the condition is a removable chip.
        assertEquals(1, filterBadgeCount(FilterSpec(chip = FeedChip.QUARANTINED, search = "2948")))
        assertEquals(1, filterBadgeCount(FilterSpec(fates = setOf(Fate.BLOCKED), attentionOnly = false)))
    }

    @Test
    fun `the count line shows only for a filter from the sheet and for a search`() {
        assertNull(countSummaryOf(FilterSpec(), total = 7, all = 7))
        assertNull(countSummaryOf(FilterSpec(chip = FeedChip.QUARANTINED), total = 1, all = 7))
        assertEquals(CountSummary.Filtered(2, 7), countSummaryOf(FilterSpec(starredOnly = true), total = 2, all = 7))
        assertEquals(CountSummary.Filtered(0, 7), countSummaryOf(FilterSpec(starredOnly = true), total = 0, all = 7))
        assertEquals(CountSummary.Results(3), countSummaryOf(FilterSpec(search = "2948"), total = 3, all = 7))
        assertEquals(CountSummary.Results(1), countSummaryOf(FilterSpec(search = "2948", starredOnly = true), total = 1, all = null))
    }

    @Test
    fun `the count line waits for its counts and never shows more rows than the list has`() {
        assertNull(countSummaryOf(FilterSpec(starredOnly = true), total = null, all = 7))
        assertNull(countSummaryOf(FilterSpec(starredOnly = true), total = 2, all = null))
        assertEquals(CountSummary.Filtered(8, 8), countSummaryOf(FilterSpec(starredOnly = true), total = 8, all = 7))
    }

    // ------------------------------------------------------------------ search highlight

    @Test
    fun `every match of the search text is marked, ignoring case`() {
        assertEquals(listOf(0..5, 11..16), highlightRanges("Silent SMS silent", "SILENT"))
        assertEquals(listOf(2..4), highlightRanges("123456", "345"))
        assertEquals(listOf(0..2), highlightRanges("Abcdef", " abc "))
    }

    @Test
    fun `matches do not overlap, and no text or no match marks nothing`() {
        assertEquals(listOf(0..1, 2..3), highlightRanges("aaaaa", "aa"))
        assertEquals(emptyList<IntRange>(), highlightRanges("abc", "zzz"))
        assertEquals(emptyList<IntRange>(), highlightRanges("abc", " "))
        assertEquals(emptyList<IntRange>(), highlightRanges("abc", null))
        assertEquals(emptyList<IntRange>(), highlightRanges("ab", "abc"))
        assertEquals(emptyList<IntRange>(), highlightRanges("", "a"))
    }

    @Test
    fun `chips wrap into rows of about the same width`() {
        // Greedy rows are 4 + 1; the balanced rows keep two rows and move an item down.
        assertEquals(listOf(listOf(0, 1, 2), listOf(3, 4)), balancedRows(listOf(60, 50, 70, 80, 75), 300, 8))
        // All items fit one row: one row.
        assertEquals(listOf(listOf(0, 1, 2)), balancedRows(listOf(60, 50, 70), 300, 8))
        // An item wider than the limit has a row of its own.
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), balancedRows(listOf(40, 400, 40), 300, 8))
        assertEquals(emptyList<List<Int>>(), balancedRows(emptyList(), 300, 8))
    }

    @Test
    fun `balanced rows keep the order, the row count and the width limit`() {
        val widths = listOf(90, 72, 78, 48, 86, 95, 73, 82)
        val rows = balancedRows(widths, 360, 8)
        assertEquals(widths.indices.toList(), rows.flatten())
        assertEquals(2, rows.size)
        assertTrue(rows.all { row -> row.sumOf { widths[it] } + 8 * (row.size - 1) <= 360 })
        assertEquals(listOf(4, 4), rows.map { it.size })
    }
}
