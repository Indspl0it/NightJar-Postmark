package dev.nightjar.app.feature.messages

import dev.nightjar.app.data.model.FilterSpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** The date choices of the filter sheet: calendar week, calendar month, the month grid and the picked days. */
class MessagesDateLogicTest {
    private val utc = ZoneOffset.UTC

    /** Friday. */
    private val friday = LocalDate.parse("2026-11-13")

    private fun start(
        day: String,
        zone: ZoneId = utc,
    ): Long =
        LocalDate
            .parse(day)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

    private fun calendar(
        day: LocalDate,
        first: DayOfWeek = DayOfWeek.SUNDAY,
        zone: ZoneId = utc,
    ) = FeedCalendar(day, zone, first)

    // ------------------------------------------------------------------ week and month

    @Test
    fun `this week starts on the first day of the week of the locale`() {
        assertEquals(DayOfWeek.FRIDAY, friday.dayOfWeek)
        assertEquals(
            start("2026-11-08") to start("2026-11-15"),
            resolvePreset(DatePreset.THIS_WEEK, friday, utc, DayOfWeek.SUNDAY),
        )
        assertEquals(
            start("2026-11-09") to start("2026-11-16"),
            resolvePreset(DatePreset.THIS_WEEK, friday, utc, DayOfWeek.MONDAY),
        )
        assertEquals(
            start("2026-11-07") to start("2026-11-14"),
            resolvePreset(DatePreset.THIS_WEEK, friday, utc, DayOfWeek.SATURDAY),
        )
    }

    @Test
    fun `the first and the last day of a week are in that week`() {
        val sunday = LocalDate.parse("2026-11-08")
        val saturday = LocalDate.parse("2026-11-14")
        val week = start("2026-11-08") to start("2026-11-15")
        assertEquals(week, resolvePreset(DatePreset.THIS_WEEK, sunday, utc, DayOfWeek.SUNDAY))
        assertEquals(week, resolvePreset(DatePreset.THIS_WEEK, saturday, utc, DayOfWeek.SUNDAY))
        // The next day starts the next week.
        assertEquals(
            start("2026-11-15") to start("2026-11-22"),
            resolvePreset(DatePreset.THIS_WEEK, saturday.plusDays(1), utc, DayOfWeek.SUNDAY),
        )
    }

    @Test
    fun `a week can cross a month and a year`() {
        assertEquals(
            start("2026-12-27") to start("2027-01-03"),
            resolvePreset(DatePreset.THIS_WEEK, LocalDate.parse("2027-01-01"), utc, DayOfWeek.SUNDAY),
        )
    }

    @Test
    fun `this month starts on the 1st and ends with the month`() {
        assertEquals(start("2026-11-01") to start("2026-12-01"), resolvePreset(DatePreset.THIS_MONTH, friday, utc))
        assertEquals(
            start("2026-11-01") to start("2026-12-01"),
            resolvePreset(DatePreset.THIS_MONTH, LocalDate.parse("2026-11-01"), utc),
        )
        assertEquals(
            start("2026-12-01") to start("2027-01-01"),
            resolvePreset(DatePreset.THIS_MONTH, LocalDate.parse("2026-12-31"), utc),
        )
        // A leap day is in its month.
        assertEquals(
            start("2028-02-01") to start("2028-03-01"),
            resolvePreset(DatePreset.THIS_MONTH, LocalDate.parse("2028-02-29"), utc),
        )
    }

    @Test
    fun `the bounds are local midnights of the time zone`() {
        val kolkata = ZoneId.of("Asia/Kolkata")
        val (from, to) = resolvePreset(DatePreset.TODAY, friday, kolkata)
        assertEquals(start("2026-11-13", kolkata), from)
        assertEquals(start("2026-11-14", kolkata), to)
        assertEquals(start("2026-11-13") - 19_800_000L, from)
    }

    @Test
    fun `the first day of the week comes from the locale`() {
        assertEquals(DayOfWeek.SUNDAY, firstDayOfWeek(Locale.US))
        assertEquals(DayOfWeek.MONDAY, firstDayOfWeek(Locale.GERMANY))
        assertEquals(DayOfWeek.SUNDAY, FeedCalendar.of(start("2026-11-13"), utc, Locale.US).firstDayOfWeek)
    }

    // ------------------------------------------------------------------ midnight

    @Test
    fun `the day of the calendar changes at local midnight`() {
        val midnight = start("2026-11-14")
        assertEquals(friday, FeedCalendar.of(midnight - 1, utc, Locale.US).today)
        assertEquals(friday.plusDays(1), FeedCalendar.of(midnight, utc, Locale.US).today)
        // The same instant is already the next day east of UTC.
        assertEquals(friday.plusDays(1), FeedCalendar.of(midnight - 1, ZoneId.of("Asia/Kolkata"), Locale.US).today)
    }

    @Test
    fun `a filter for today shows the new day after midnight`() {
        val spec = withPreset(FilterSpec(starredOnly = true), DatePreset.TODAY, calendar(friday))
        assertEquals(DatePreset.TODAY.name, spec.rangePreset)
        assertEquals(start("2026-11-13"), spec.fromWall)
        // The same day: the same object, so the list does not load again.
        assertSame(spec, resolveLiveRange(spec, calendar(friday)))

        val next = resolveLiveRange(spec, calendar(friday.plusDays(1)))
        assertEquals(start("2026-11-14"), next.fromWall)
        assertEquals(start("2026-11-15"), next.toWall)
        assertEquals(DatePreset.TODAY.name, next.rangePreset)
        assertTrue(next.starredOnly)
    }

    @Test
    fun `this week and this month move when the week and the month end`() {
        val week = withPreset(FilterSpec(), DatePreset.THIS_WEEK, calendar(LocalDate.parse("2026-11-14")))
        assertSame(week, resolveLiveRange(week, calendar(LocalDate.parse("2026-11-14"))))
        assertEquals(start("2026-11-15"), resolveLiveRange(week, calendar(LocalDate.parse("2026-11-15"))).fromWall)

        val month = withPreset(FilterSpec(), DatePreset.THIS_MONTH, calendar(LocalDate.parse("2026-11-30")))
        assertSame(month, resolveLiveRange(month, calendar(LocalDate.parse("2026-11-30"))))
        val december = resolveLiveRange(month, calendar(LocalDate.parse("2026-12-01")))
        assertEquals(start("2026-12-01") to start("2027-01-01"), december.fromWall to december.toWall)
    }

    @Test
    fun `fixed dates and no dates do not move`() {
        val picked = withPick(FilterSpec(), DayPick(friday), utc)
        assertNull(picked.rangePreset)
        assertSame(picked, resolveLiveRange(picked, calendar(friday.plusDays(40))))
        val none = FilterSpec(starredOnly = true)
        assertSame(none, resolveLiveRange(none, calendar(friday)))
        // "Any time" removes the dates and the name.
        assertEquals(FilterSpec(), withPreset(picked, DatePreset.ANY, calendar(friday)))
    }

    @Test
    fun `the sheet selects the preset by its name, then by its dates`() {
        val today = calendar(friday)
        assertEquals(DatePreset.ANY, sheetPreset(FilterSpec(), today))
        assertEquals(DatePreset.THIS_WEEK, sheetPreset(withPreset(FilterSpec(), DatePreset.THIS_WEEK, today), today))
        // The dates of today without a name (a chart bar of Home) show as "Today".
        assertEquals(DatePreset.TODAY, sheetPreset(withPick(FilterSpec(), DayPick(friday), utc), today))
        // Another day is no preset: "Pick dates" shows it.
        assertNull(sheetPreset(withPick(FilterSpec(), DayPick(friday.minusDays(2)), utc), today))
        assertNull(presetOf(FilterSpec(rangePreset = "ANY")))
        assertNull(presetOf(FilterSpec(rangePreset = "nonsense")))
    }

    // ------------------------------------------------------------------ the chip text

    @Test
    fun `the date chip names a preset, a day, a month or a range`() {
        val today = calendar(friday)
        assertNull(dateLabelOf(FilterSpec(), today))
        assertEquals(DateLabel.Preset(DatePreset.TODAY), dateLabelOf(withPreset(FilterSpec(), DatePreset.TODAY, today), today))
        assertEquals(DateLabel.Preset(DatePreset.THIS_WEEK), dateLabelOf(withPreset(FilterSpec(), DatePreset.THIS_WEEK, today), today))
        assertEquals(
            DateLabel.Month(YearMonth.of(2026, 11)),
            dateLabelOf(withPreset(FilterSpec(), DatePreset.THIS_MONTH, today), today),
        )
        assertEquals(DateLabel.Day(friday.minusDays(3)), dateLabelOf(withPick(FilterSpec(), DayPick(friday.minusDays(3)), utc), today))
        assertEquals(
            DateLabel.Range(LocalDate.parse("2026-10-27"), LocalDate.parse("2026-10-30")),
            dateLabelOf(withPick(FilterSpec(), DayPick(LocalDate.parse("2026-10-27"), LocalDate.parse("2026-10-30")), utc), today),
        )
        assertEquals(
            DateLabel.Month(YearMonth.of(2026, 10)),
            dateLabelOf(FilterSpec(fromWall = start("2026-10-01"), toWall = start("2026-11-01")), today),
        )
    }

    @Test
    fun `a filter with one open end says from or until`() {
        val today = calendar(friday)
        assertEquals(DateLabel.From(LocalDate.parse("2026-11-02")), dateLabelOf(FilterSpec(fromWall = start("2026-11-02")), today))
        // The upper bound is exclusive: the last day is the day before it.
        assertEquals(DateLabel.Until(LocalDate.parse("2026-11-01")), dateLabelOf(FilterSpec(toWall = start("2026-11-02")), today))
    }

    @Test
    fun `dates are short, with the year only when it is another year`() {
        assertEquals("13 Nov", dayText(friday, friday, Locale.US))
        assertEquals("13 Nov 2025", dayText(friday.minusYears(1), friday, Locale.US))
        assertEquals("Nov 2026", monthText(YearMonth.of(2026, 11), Locale.US))
        assertEquals("November 2026", monthTitle(YearMonth.of(2026, 11), Locale.US))
        assertEquals("27" to "30 Oct", rangeTexts(LocalDate.parse("2026-10-27"), LocalDate.parse("2026-10-30"), friday, Locale.US))
        assertEquals("27 Oct" to "3 Nov", rangeTexts(LocalDate.parse("2026-10-27"), LocalDate.parse("2026-11-03"), friday, Locale.US))
        assertEquals(
            "30 Dec 2025" to "2 Jan 2026",
            rangeTexts(LocalDate.parse("2025-12-30"), LocalDate.parse("2026-01-02"), friday, Locale.US),
        )
    }

    // ------------------------------------------------------------------ the month grid

    @Test
    fun `the month starts on the 1st in the column of its weekday`() {
        // 1 November 2026 is a Sunday.
        val sundayFirst = monthGrid(YearMonth.of(2026, 11), DayOfWeek.SUNDAY)
        assertEquals(DayOfWeek.SUNDAY, sundayFirst.weekdays.first())
        assertEquals(DayOfWeek.SATURDAY, sundayFirst.weekdays.last())
        assertEquals(LocalDate.parse("2026-11-01"), sundayFirst.cells.first())
        assertEquals(35, sundayFirst.cells.size)
        assertEquals(5, sundayFirst.weeks.size)

        val mondayFirst = monthGrid(YearMonth.of(2026, 11), DayOfWeek.MONDAY)
        assertEquals(DayOfWeek.MONDAY, mondayFirst.weekdays.first())
        assertEquals(List(6) { null }, mondayFirst.cells.take(6))
        assertEquals(LocalDate.parse("2026-11-01"), mondayFirst.cells[6])
        assertEquals(42, mondayFirst.cells.size)
    }

    @Test
    fun `every day of the month is in the grid one time, under its weekday`() {
        listOf(DayOfWeek.MONDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY).forEach { first ->
            listOf(YearMonth.of(2026, 2), YearMonth.of(2028, 2), YearMonth.of(2026, 11), YearMonth.of(2026, 12)).forEach { month ->
                val grid = monthGrid(month, first)
                assertEquals((1..month.lengthOfMonth()).map { month.atDay(it) }, grid.cells.filterNotNull(), "$month $first")
                assertEquals(0, grid.cells.size % 7)
                grid.weeks.forEach { week ->
                    week.forEachIndexed { column, day -> if (day != null) assertEquals(grid.weekdays[column], day.dayOfWeek) }
                }
                // No row is empty.
                assertTrue(grid.weeks.all { week -> week.any { it != null } }, "$month $first")
            }
        }
        // February 2026 starts on a Sunday and has 28 days: four full rows.
        assertEquals(28, monthGrid(YearMonth.of(2026, 2), DayOfWeek.SUNDAY).cells.size)
    }

    // ------------------------------------------------------------------ picked days

    @Test
    fun `one tap picks a day and a second tap makes a range in date order`() {
        val one = pickDay(DayPick(), friday)
        assertEquals(DayPick(friday), one)
        assertFalse(one.isEmpty)
        assertEquals(friday, one.last)

        assertEquals(DayPick(friday, friday.plusDays(3)), pickDay(one, friday.plusDays(3)))
        assertEquals(DayPick(friday.minusDays(3), friday), pickDay(one, friday.minusDays(3)))
        // The same day again stays one day.
        assertEquals(DayPick(friday), pickDay(one, friday))
        // A tap after a range starts again.
        assertEquals(DayPick(friday.plusDays(9)), pickDay(DayPick(friday, friday.plusDays(3)), friday.plusDays(9)))
    }

    @Test
    fun `a pick contains its days and no other day`() {
        val range = DayPick(friday, friday.plusDays(2))
        assertTrue(friday in range)
        assertTrue(friday.plusDays(1) in range)
        assertTrue(friday.plusDays(2) in range)
        assertFalse(friday.minusDays(1) in range)
        assertFalse(friday.plusDays(3) in range)
        assertFalse(friday in DayPick())
        assertTrue(DayPick().isEmpty)
        assertTrue(friday in DayPick(friday))
    }

    @Test
    fun `picked days become whole local days of the filter and read back the same`() {
        val one = withPick(FilterSpec(rangePreset = "TODAY", starredOnly = true), DayPick(friday), utc)
        assertEquals(start("2026-11-13") to start("2026-11-14"), one.fromWall to one.toWall)
        assertNull(one.rangePreset)
        assertTrue(one.starredOnly)
        assertEquals(DayPick(friday), pickOf(one, utc))

        val range = DayPick(LocalDate.parse("2026-10-27"), LocalDate.parse("2026-11-03"))
        val spec = withPick(FilterSpec(), range, utc)
        assertEquals(start("2026-10-27") to start("2026-11-04"), spec.fromWall to spec.toWall)
        assertEquals(range, pickOf(spec, utc))

        // Nothing picked changes nothing. One open end is no pick.
        assertEquals(FilterSpec(starredOnly = true), withPick(FilterSpec(starredOnly = true), DayPick(), utc))
        assertEquals(DayPick(), pickOf(FilterSpec(), utc))
        assertEquals(DayPick(), pickOf(FilterSpec(fromWall = start("2026-11-02")), utc))
    }
}
