package dev.nightjar.app.feature.messages

import dev.nightjar.app.data.model.FilterSpec
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

// The pure date logic of the Messages filter: the relative presets, the dates that a filter shows, and the month
// grid of the date picker. Nothing here reads a clock, a time zone or a locale of the device.

/**
 * Date presets of the filter. The sheet offers [TODAY], [THIS_WEEK] and [THIS_MONTH]. [LAST_7_DAYS] and
 * [LAST_30_DAYS] are presets of an earlier sheet: a saved view can still carry them, and they still work.
 */
enum class DatePreset { ANY, TODAY, LAST_7_DAYS, LAST_30_DAYS, THIS_WEEK, THIS_MONTH }

/**
 * The calendar facts that the date logic needs: the local date of this moment, the time zone, and the first day of
 * the week of the locale of the user.
 */
data class FeedCalendar(
    val today: LocalDate,
    val zone: ZoneId,
    val firstDayOfWeek: DayOfWeek,
) {
    companion object {
        fun of(
            nowMs: Long,
            zone: ZoneId,
            locale: Locale,
        ): FeedCalendar = FeedCalendar(feedDay(nowMs, zone), zone, firstDayOfWeek(locale))
    }
}

/** The first day of the week in [locale]: Sunday in the United States, Monday in most of Europe, Saturday in Egypt. */
fun firstDayOfWeek(locale: Locale): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

private fun startOf(
    day: LocalDate,
    zone: ZoneId,
): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()

/**
 * Absolute bounds of a relative [preset] for [today] in [zone]: the start is inclusive and the end is exclusive.
 * [DatePreset.ANY] clears both bounds. "This week" is the calendar week that starts on [firstDayOfWeek], and "This
 * month" starts on the 1st. Both run to the end of the week or the month: no message has a time after now.
 */
internal fun resolvePreset(
    preset: DatePreset,
    today: LocalDate,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): Pair<Long?, Long?> =
    when (preset) {
        DatePreset.ANY -> {
            null to null
        }

        DatePreset.TODAY -> {
            startOf(today, zone) to startOf(today.plusDays(1), zone)
        }

        DatePreset.LAST_7_DAYS -> {
            startOf(today.minusDays(LAST_7_BACK), zone) to startOf(today.plusDays(1), zone)
        }

        DatePreset.LAST_30_DAYS -> {
            startOf(today.minusDays(LAST_30_BACK), zone) to startOf(today.plusDays(1), zone)
        }

        DatePreset.THIS_WEEK -> {
            val first = today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
            startOf(first, zone) to startOf(first.plusWeeks(1), zone)
        }

        DatePreset.THIS_MONTH -> {
            val first = today.withDayOfMonth(1)
            startOf(first, zone) to startOf(first.plusMonths(1), zone)
        }
    }

private const val LAST_7_BACK = 6L
private const val LAST_30_BACK = 29L

/** The presets that bounds are compared with, the presets of the sheet first. */
private val SHOWN_ORDER =
    listOf(DatePreset.TODAY, DatePreset.THIS_WEEK, DatePreset.THIS_MONTH, DatePreset.LAST_7_DAYS, DatePreset.LAST_30_DAYS)

/**
 * The date chip to show for the bounds [fromWall] and [toWall] on [today]: [DatePreset.ANY] without bounds, the preset
 * whose range on [today] is exactly these bounds, or null for any other range (no preset chip is selected).
 */
internal fun shownPreset(
    fromWall: Long?,
    toWall: Long?,
    today: LocalDate,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): DatePreset? {
    if (fromWall == null && toWall == null) return DatePreset.ANY
    return SHOWN_ORDER.firstOrNull { resolvePreset(it, today, zone, firstDayOfWeek) == (fromWall to toWall) }
}

/** The relative preset that [spec] names (`rangePreset`); null for no dates and for a fixed range. */
fun presetOf(spec: FilterSpec): DatePreset? = DatePreset.entries.firstOrNull { it != DatePreset.ANY && it.name == spec.rangePreset }

/** The date choice that the sheet shows for [spec]: its named preset first, then the preset that its bounds are. */
internal fun sheetPreset(
    spec: FilterSpec,
    calendar: FeedCalendar,
): DatePreset? = presetOf(spec) ?: shownPreset(spec.fromWall, spec.toWall, calendar.today, calendar.zone, calendar.firstDayOfWeek)

/** [spec] with the dates of [preset] on the day of [calendar], and with the name of the preset. */
internal fun withPreset(
    spec: FilterSpec,
    preset: DatePreset,
    calendar: FeedCalendar,
): FilterSpec {
    val (from, to) = resolvePreset(preset, calendar.today, calendar.zone, calendar.firstDayOfWeek)
    return spec.copy(fromWall = from, toWall = to, rangePreset = preset.name.takeIf { preset != DatePreset.ANY })
}

/**
 * [spec] with the dates of its relative preset computed for the day of [calendar]. The list uses it each time the
 * filter or the day changes, so a filter "Today" shows the new day after midnight and "This week" the new week. A
 * filter with fixed dates or no dates comes back as it is.
 */
fun resolveLiveRange(
    spec: FilterSpec,
    calendar: FeedCalendar,
): FilterSpec {
    val preset = presetOf(spec) ?: return spec
    val (from, to) = resolvePreset(preset, calendar.today, calendar.zone, calendar.firstDayOfWeek)
    return if (spec.fromWall == from && spec.toWall == to) spec else spec.copy(fromWall = from, toWall = to)
}

/**
 * The preset that the absolute bounds of a saved view came from, for a view saved before `rangePreset` existed.
 *
 * Such a view has only its bounds, so a relative preset is recognised by the whole-day span it covers: 1, 7 or 30
 * days. A daylight-saving transition inside the window shifts the span by an hour, hence [DST_SLOP]; anything further
 * from a whole number of days is a custom range and returns [DatePreset.ANY]. Rounding alone is not enough: a 28-hour
 * custom range rounds to one day and would silently become "Today" when the view is applied.
 */
internal fun detectDatePreset(
    fromWall: Long?,
    toWall: Long?,
): DatePreset {
    if (fromWall == null || toWall == null) return DatePreset.ANY
    val span = toWall - fromWall
    if (span <= 0) return DatePreset.ANY
    val days = (span / MILLIS_PER_DAY).roundToLong()
    if (abs(span - (days * MILLIS_PER_DAY).toLong()) > DST_SLOP) return DatePreset.ANY
    return when (days) {
        1L -> DatePreset.TODAY
        LAST_7_BACK + 1 -> DatePreset.LAST_7_DAYS
        LAST_30_BACK + 1 -> DatePreset.LAST_30_DAYS
        else -> DatePreset.ANY
    }
}

/**
 * Re-resolves the relative dates of a saved view against [today].
 *
 * A view saved on 5 Nov as "Last 7 days" stores 30 Oct to 5 Nov; applying it later must mean the last seven days from
 * now, not that frozen window. The stored preset name (`rangePreset`) decides first; a view saved before that field
 * existed falls back to [detectDatePreset]. Bounds that match no preset are left alone. The returned spec names its
 * preset, so the list keeps the dates current while the filter is on ([resolveLiveRange]).
 */
internal fun resolveSavedRange(
    spec: FilterSpec,
    today: LocalDate,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
): Pair<FilterSpec, DatePreset> {
    val preset = presetOf(spec) ?: detectDatePreset(spec.fromWall, spec.toWall)
    if (preset == DatePreset.ANY) return spec.copy(rangePreset = null) to DatePreset.ANY
    val (from, to) = resolvePreset(preset, today, zone, firstDayOfWeek)
    return spec.copy(fromWall = from, toWall = to, rangePreset = preset.name) to preset
}

/** One hour of slack for a daylight-saving transition, well below the error a real custom range produces. */
private const val DST_SLOP = 3_600_000L

private const val MILLIS_PER_DAY = 86_400_000.0

// ------------------------------------------------------------------ the dates of a filter, as a label

/** The dates of a filter in the form that its chip shows. */
sealed interface DateLabel {
    /** A relative preset with a name: "Today", "This week", "Last 7 days". */
    data class Preset(
        val preset: DatePreset,
    ) : DateLabel

    /** One local day. */
    data class Day(
        val day: LocalDate,
    ) : DateLabel

    /** One whole calendar month, also "This month". */
    data class Month(
        val month: YearMonth,
    ) : DateLabel

    /** The days from [start] up to and including [end]. */
    data class Range(
        val start: LocalDate,
        val end: LocalDate,
    ) : DateLabel

    /** Every day from [day] on. */
    data class From(
        val day: LocalDate,
    ) : DateLabel

    /** Every day up to and including [day]. */
    data class Until(
        val day: LocalDate,
    ) : DateLabel
}

/** The last local day that the exclusive upper bound [toWall] includes. */
private fun lastDayOf(
    toWall: Long,
    zone: ZoneId,
): LocalDate = feedDay(toWall - 1, zone)

/**
 * The dates of [spec] for its chip; null when [spec] has no dates. "This month" shows as the month of
 * [calendar] ("Nov 2026"), every other preset by its name.
 */
fun dateLabelOf(
    spec: FilterSpec,
    calendar: FeedCalendar,
): DateLabel? {
    val from = spec.fromWall
    val to = spec.toWall
    if (from == null && to == null) return null
    val preset = presetOf(spec)
    if (preset != null) {
        return if (preset == DatePreset.THIS_MONTH) DateLabel.Month(YearMonth.from(calendar.today)) else DateLabel.Preset(preset)
    }
    val start = from?.let { feedDay(it, calendar.zone) }
    val end = to?.let { lastDayOf(it, calendar.zone) }
    return when {
        start == null -> DateLabel.Until(checkNotNull(end))
        end == null -> DateLabel.From(start)
        !end.isAfter(start) -> DateLabel.Day(start)
        start.dayOfMonth == 1 && end == YearMonth.from(start).atEndOfMonth() -> DateLabel.Month(YearMonth.from(start))
        else -> DateLabel.Range(start, end)
    }
}

private const val DAY_PATTERN = "d MMM"
private const val DAY_YEAR_PATTERN = "d MMM yyyy"

/** "13 Nov". A day of another year than [today] shows its year: "13 Nov 2025". */
fun dayText(
    day: LocalDate,
    today: LocalDate,
    locale: Locale,
): String = DateTimeFormatter.ofPattern(if (day.year == today.year) DAY_PATTERN else DAY_YEAR_PATTERN, locale).format(day)

/** "Nov 2026". */
fun monthText(
    month: YearMonth,
    locale: Locale,
): String = DateTimeFormatter.ofPattern("MMM yyyy", locale).format(month)

/** "November 2026", the heading of the date picker. */
fun monthTitle(
    month: YearMonth,
    locale: Locale,
): String = DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(month)

/**
 * The two ends of a range as text: "27" and "30 Nov" in one month, "27 Nov" and "3 Dec" across months, and with the
 * years when the range crosses a year. A range of another year than [today] shows the year at its end.
 */
fun rangeTexts(
    start: LocalDate,
    end: LocalDate,
    today: LocalDate,
    locale: Locale,
): Pair<String, String> {
    if (start.year != end.year) {
        val full = DateTimeFormatter.ofPattern(DAY_YEAR_PATTERN, locale)
        return full.format(start) to full.format(end)
    }
    val first = DateTimeFormatter.ofPattern(if (start.month == end.month) "d" else DAY_PATTERN, locale).format(start)
    return first to dayText(end, today, locale)
}

// ------------------------------------------------------------------ the date picker

private const val DAYS_PER_WEEK = 7

/**
 * One calendar month for the date picker. [weekdays] are the seven column headings, the first day of the week first.
 * [cells] are the grid in reading order: null for an empty place before the 1st or after the last day.
 */
data class MonthGrid(
    val month: YearMonth,
    val weekdays: List<DayOfWeek>,
    val cells: List<LocalDate?>,
) {
    /** The grid in rows of seven. */
    val weeks: List<List<LocalDate?>> get() = cells.chunked(DAYS_PER_WEEK)
}

/** The grid of [month]: it starts on the 1st, in the column of its weekday when the week starts on [firstDayOfWeek]. */
fun monthGrid(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
): MonthGrid {
    val weekdays = (0 until DAYS_PER_WEEK).map { firstDayOfWeek.plus(it.toLong()) }
    val blanks = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + DAYS_PER_WEEK) % DAYS_PER_WEEK
    val cells = ArrayList<LocalDate?>(blanks + month.lengthOfMonth() + DAYS_PER_WEEK)
    repeat(blanks) { cells += null }
    for (day in 1..month.lengthOfMonth()) cells += month.atDay(day)
    while (cells.size % DAYS_PER_WEEK != 0) cells += null
    return MonthGrid(month, weekdays, cells)
}

/**
 * The days that the user picked: nothing, one day ([start] only), or the range from [start] up to and including
 * [end].
 */
data class DayPick(
    val start: LocalDate? = null,
    val end: LocalDate? = null,
) {
    val isEmpty: Boolean get() = start == null

    /** The last picked day: [end], or [start] for one day. */
    val last: LocalDate? get() = end ?: start

    operator fun contains(day: LocalDate): Boolean {
        val first = start ?: return false
        return !day.isBefore(first) && !day.isAfter(end ?: first)
    }
}

/**
 * The pick after a tap on [day]. The first tap picks one day. A tap on another day makes a range with the first day,
 * in date order. A tap when a range is picked starts again with one day.
 */
fun pickDay(
    pick: DayPick,
    day: LocalDate,
): DayPick {
    val start = pick.start
    return when {
        start == null || pick.end != null || day == start -> DayPick(day)
        day.isBefore(start) -> DayPick(day, start)
        else -> DayPick(start, day)
    }
}

/** The fixed dates of [spec] as a pick, so the date picker opens on them; empty for no dates or one open end. */
fun pickOf(
    spec: FilterSpec,
    zone: ZoneId,
): DayPick {
    val from = spec.fromWall ?: return DayPick()
    val to = spec.toWall ?: return DayPick()
    val start = feedDay(from, zone)
    val end = lastDayOf(to, zone)
    return if (end.isAfter(start)) DayPick(start, end) else DayPick(start)
}

/** [spec] with the days of [pick] as fixed dates; [spec] as it is when nothing is picked. */
fun withPick(
    spec: FilterSpec,
    pick: DayPick,
    zone: ZoneId,
): FilterSpec {
    val start = pick.start ?: return spec
    val last = pick.end ?: start
    return spec.copy(fromWall = startOf(start, zone), toWall = startOf(last.plusDays(1), zone), rangePreset = null)
}
