package dev.nightjar.app.feature.messages

import dev.nightjar.app.data.model.FeedChip
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Severity

// The pure logic of the Messages filter: the quick chips above the list, the conditions of a filter as removable
// chips, and the outcome choice of the filter sheet. The screen and the sheet draw what these functions give.

/** The quick chips above the list, in display order. One is selected at a time. */
enum class QuickChip { ALL, THREATS, ON_HOLD, BLOCKED, REPORTS }

/** The number of messages behind each quick chip; null while a count is not known. "Reports" shows no count. */
data class QuickCounts(
    val all: Int? = null,
    val threats: Int? = null,
    val onHold: Int? = null,
    val blocked: Int? = null,
) {
    fun of(chip: QuickChip): Int? =
        when (chip) {
            QuickChip.ALL -> all
            QuickChip.THREATS -> threats
            QuickChip.ON_HOLD -> onHold
            QuickChip.BLOCKED -> blocked
            QuickChip.REPORTS -> null
        }
}

/**
 * [spec] with no condition and no search text. "Delivery reports" is a saved setting and not a condition, so it
 * stays.
 */
fun baseSpec(spec: FilterSpec): FilterSpec = FilterSpec(showDeliveryReports = spec.showDeliveryReports)

/** The filter of the quick chip [chip] on the unfiltered list [base]. */
fun quickSpec(
    chip: QuickChip,
    base: FilterSpec,
): FilterSpec =
    when (chip) {
        QuickChip.ALL -> base
        QuickChip.THREATS -> base.copy(severities = FilterSpec.ATTENTION_SEVERITIES.toSet())
        QuickChip.ON_HOLD -> base.copy(chip = FeedChip.QUARANTINED)
        QuickChip.BLOCKED -> base.copy(fates = outcomeFates(RowFate.BLOCKED))
        QuickChip.REPORTS -> base.copy(classIds = setOf(ClassId.STATUS))
    }

/**
 * The quick chip that [spec] is, without its search text; null when [spec] has other conditions. The chip row then
 * shows each condition as a removable chip ([activeFilters]).
 */
fun quickChipOf(spec: FilterSpec): QuickChip? {
    val plain = spec.normalized().copy(search = null, rangePreset = null)
    val base = baseSpec(spec)
    return QuickChip.entries.firstOrNull { quickSpec(it, base) == plain }
}

/** [spec] after a tap on the quick chip [chip]: the chip replaces every condition. The search text stays. */
fun withQuickChip(
    spec: FilterSpec,
    chip: QuickChip,
): FilterSpec = quickSpec(chip, baseSpec(spec)).copy(search = spec.search)

/** [spec] without its conditions. The search text and the "Delivery reports" setting stay. */
fun clearedFilters(spec: FilterSpec): FilterSpec = baseSpec(spec).copy(search = spec.search)

/** True when [spec] has a condition. A search text is not a condition: it shows in the search bar. */
fun hasFilters(spec: FilterSpec): Boolean = !spec.copy(search = null).isDefault

// ------------------------------------------------------------------ outcome

/** The outcome choices of the filter sheet, in display order. Each one is the fate word of a list row. */
val FILTER_OUTCOMES: List<RowFate> =
    listOf(
        RowFate.DELIVERED,
        RowFate.ON_HOLD,
        RowFate.BLOCKED,
        RowFate.SENT,
        RowFate.RELEASED,
        RowFate.NOT_DELIVERED,
        RowFate.WAITING,
        RowFate.NOT_SENT,
    )

/**
 * The outcomes that [spec] keeps. "On hold" alone is the chip [FeedChip.QUARANTINED], the same rows as "Waiting for
 * you" and the tab badge. An outcome is in the set when [FilterSpec.fates] has one of its fates.
 */
fun outcomesOf(spec: FilterSpec): Set<RowFate> =
    buildSet {
        if (spec.chip == FeedChip.QUARANTINED) add(RowFate.ON_HOLD)
        FILTER_OUTCOMES.filterTo(this) { outcome -> outcomeFates(outcome).any { it in spec.fates } }
    }

/** [spec] with exactly the outcomes [outcomes]; an empty set removes the outcome condition. */
fun withOutcomes(
    spec: FilterSpec,
    outcomes: Set<RowFate>,
): FilterSpec {
    val plain = spec.normalized()
    return if (outcomes == setOf(RowFate.ON_HOLD)) {
        plain.copy(chip = FeedChip.QUARANTINED, fates = emptySet())
    } else {
        plain.copy(chip = FeedChip.ALL, fates = outcomes.flatMapTo(LinkedHashSet()) { outcomeFates(it) })
    }
}

/** [spec] after a tap on the outcome chip [outcome]: a selected outcome goes, another one is added. */
fun toggleOutcome(
    spec: FilterSpec,
    outcome: RowFate,
): FilterSpec {
    val current = outcomesOf(spec)
    return withOutcomes(spec, if (outcome in current) current - outcome else current + outcome)
}

/**
 * True when [spec] has a condition of the folded "More" group of the sheet. The sheet then opens the group, so no
 * active condition is out of sight.
 */
fun hasMoreConditions(spec: FilterSpec): Boolean =
    spec.unreviewedOnly || spec.attentionOnly || spec.direction != null || !spec.showDeliveryReports ||
        !spec.originatorQuery.isNullOrBlank() || spec.port != null || !spec.contentType.isNullOrBlank() ||
        !spec.packageQuery.isNullOrBlank()

// ------------------------------------------------------------------ type

/** The types that the sheet shows before "All": the types that most phones receive. */
private val COMMON_TYPES = listOf(ClassId.SILENT, ClassId.FLASH, ClassId.WAP_CP, ClassId.WAP_SISL, ClassId.SIM_DD)

/**
 * The type chips of the sheet. Folded, it shows the common types and every selected type, so a selected type is
 * always on screen. [expanded] shows every type of the list.
 */
fun shownTypes(
    selected: Set<ClassId>,
    expanded: Boolean,
    all: List<ClassId> = filterableClasses(),
): List<ClassId> = if (expanded) all else all.filter { it in COMMON_TYPES || it in selected }

// ------------------------------------------------------------------ the conditions of a filter

/** One condition of a filter. The chip row shows each one as a chip with a cross; a tap removes it. */
sealed interface ActiveFilter {
    /** Stable key of the chip in the row. */
    val key: String

    /** The dates of the filter ([dateLabelOf] gives the text). */
    data object Date : ActiveFilter {
        override val key: String get() = "date"
    }

    data class Type(
        val classId: ClassId,
    ) : ActiveFilter {
        override val key: String get() = "type-${classId.name}"
    }

    /** The SIM card slot, 0 or 1. */
    data class Sim(
        val slot: Int,
    ) : ActiveFilter {
        override val key: String get() = "sim-$slot"
    }

    /** A subscription id of Android, from a saved view of an earlier version. */
    data class Subscription(
        val subId: Int,
    ) : ActiveFilter {
        override val key: String get() = "sub-$subId"
    }

    data class Outcome(
        val outcome: RowFate,
    ) : ActiveFilter {
        override val key: String get() = "outcome-${outcome.name}"
    }

    data class SeverityIs(
        val severity: Severity,
    ) : ActiveFilter {
        override val key: String get() = "severity-${severity.name}"
    }

    data object Starred : ActiveFilter {
        override val key: String get() = "starred"
    }

    data object ToReview : ActiveFilter {
        override val key: String get() = "to-review"
    }

    /** "Needs attention": on hold or suspicious, and not reviewed. Home sets it. */
    data object Attention : ActiveFilter {
        override val key: String get() = "attention"
    }

    data class DirectionIs(
        val direction: Direction,
    ) : ActiveFilter {
        override val key: String get() = "direction-${direction.name}"
    }

    data class Sender(
        val query: String,
    ) : ActiveFilter {
        override val key: String get() = "sender"
    }

    data class Port(
        val port: Int,
    ) : ActiveFilter {
        override val key: String get() = "port"
    }

    data class ContentType(
        val query: String,
    ) : ActiveFilter {
        override val key: String get() = "content-type"
    }

    data class App(
        val query: String,
    ) : ActiveFilter {
        override val key: String get() = "app"
    }

    /** A condition that no other chip shows, for example a fate that has no outcome word. A tap clears the filter. */
    data object Other : ActiveFilter {
        override val key: String get() = "other"
    }
}

/**
 * The conditions of [spec], in the order of the chip row: date, type, SIM, outcome, severity, then the rest. The
 * search text is not in the list: the search bar shows it. "Delivery reports" is a setting and not in the list.
 */
fun activeFilters(spec: FilterSpec): List<ActiveFilter> {
    val s = spec.normalized()
    val filters = ArrayList<ActiveFilter>()
    if (s.fromWall != null || s.toWall != null) filters += ActiveFilter.Date
    // Registry order first, so the chips keep the order of the sheet.
    val known = filterableClasses().filter { it in s.classIds }
    (known + (s.classIds - known.toSet())).forEach { filters += ActiveFilter.Type(it) }
    s.slot?.let { filters += ActiveFilter.Sim(it) }
    s.subId?.let { filters += ActiveFilter.Subscription(it) }
    val outcomes = outcomesOf(s)
    FILTER_OUTCOMES.filter { it in outcomes }.forEach { filters += ActiveFilter.Outcome(it) }
    s.severities.sortedByDescending { it.ordinal }.forEach { filters += ActiveFilter.SeverityIs(it) }
    if (s.starredOnly) filters += ActiveFilter.Starred
    if (s.unreviewedOnly) filters += ActiveFilter.ToReview
    if (s.attentionOnly) filters += ActiveFilter.Attention
    s.direction?.let { filters += ActiveFilter.DirectionIs(it) }
    s.originatorQuery?.takeIf { it.isNotBlank() }?.let { filters += ActiveFilter.Sender(it.trim()) }
    s.port?.let { filters += ActiveFilter.Port(it) }
    s.contentType?.takeIf { it.isNotBlank() }?.let { filters += ActiveFilter.ContentType(it.trim()) }
    s.packageQuery?.takeIf { it.isNotBlank() }?.let { filters += ActiveFilter.App(it.trim()) }
    if (filters.isEmpty() && hasFilters(s)) filters += ActiveFilter.Other
    return filters
}

/** The number of conditions of [spec]: the badge of the Filter button. */
fun activeFilterCount(spec: FilterSpec): Int = activeFilters(spec).size

/** [this] without the condition [filter]. Every other condition and the search text stay. */
fun FilterSpec.without(filter: ActiveFilter): FilterSpec {
    val s = normalized()
    return when (filter) {
        ActiveFilter.Date -> s.copy(fromWall = null, toWall = null, rangePreset = null)
        is ActiveFilter.Type -> s.copy(classIds = s.classIds - filter.classId)
        is ActiveFilter.Sim -> s.copy(slot = null)
        is ActiveFilter.Subscription -> s.copy(subId = null)
        is ActiveFilter.Outcome -> withOutcomes(s, outcomesOf(s) - filter.outcome)
        is ActiveFilter.SeverityIs -> s.copy(severities = s.severities - filter.severity)
        ActiveFilter.Starred -> s.copy(starredOnly = false)
        ActiveFilter.ToReview -> s.copy(unreviewedOnly = false)
        ActiveFilter.Attention -> s.copy(attentionOnly = false)
        is ActiveFilter.DirectionIs -> s.copy(direction = null)
        is ActiveFilter.Sender -> s.copy(originatorQuery = null)
        is ActiveFilter.Port -> s.copy(port = null)
        is ActiveFilter.ContentType -> s.copy(contentType = null)
        is ActiveFilter.App -> s.copy(packageQuery = null)
        ActiveFilter.Other -> clearedFilters(s)
    }
}

// ------------------------------------------------------------------ what the chip row and the count line show

/** What the row under the search bar shows. */
sealed interface ChipRow {
    /** The quick chips, with [selected] in the accent. */
    data class Quick(
        val selected: QuickChip,
    ) : ChipRow

    /** One removable chip for each condition. */
    data class Active(
        val filters: List<ActiveFilter>,
    ) : ChipRow

    /** No row: a search with no condition. */
    data object None : ChipRow
}

/**
 * The chip row for [spec]. A search shows only the conditions that still apply to it. Without a search, a filter
 * that is one quick chip shows the quick chips, and any other filter shows its conditions.
 */
fun chipRowOf(spec: FilterSpec): ChipRow {
    val filters = activeFilters(spec)
    if (!spec.search.isNullOrBlank()) return if (filters.isEmpty()) ChipRow.None else ChipRow.Active(filters)
    val quick = quickChipOf(spec)
    return if (quick != null) ChipRow.Quick(quick) else ChipRow.Active(filters)
}

/**
 * The number on the Filter button: the conditions that show as removable chips. A quick chip is not counted: the
 * chip row shows it as selected.
 */
fun filterBadgeCount(spec: FilterSpec): Int =
    when (val row = chipRowOf(spec)) {
        is ChipRow.Active -> row.filters.size
        is ChipRow.Quick, ChipRow.None -> 0
    }

/** The line under the chip row. */
sealed interface CountSummary {
    /** "2 of 7 messages": [shown] rows match the filter, of [all] rows without it. */
    data class Filtered(
        val shown: Int,
        val all: Int,
    ) : CountSummary

    /** "1 result": [shown] rows match the search. */
    data class Results(
        val shown: Int,
    ) : CountSummary
}

/**
 * The count line for [spec]: the results of a search, or the rows of a filter that is not a quick chip. Null for the
 * quick chips (each chip has its own count) and while a count is not known. [total] is the number of rows in the
 * list and [all] the number without any filter.
 */
fun countSummaryOf(
    spec: FilterSpec,
    total: Int?,
    all: Int?,
): CountSummary? {
    if (total == null) return null
    if (!spec.search.isNullOrBlank()) return CountSummary.Results(total)
    if (quickChipOf(spec) != null || all == null) return null
    // A message can arrive between the two counts. The line never says "8 of 7".
    return CountSummary.Filtered(total, maxOf(all, total))
}

// ------------------------------------------------------------------ search highlight

/** Every range of [query] inside [text], ignoring case, in order and without overlap; empty for a blank query. */
fun highlightRanges(
    text: String,
    query: String?,
): List<IntRange> {
    val needle = query?.trim().orEmpty()
    if (needle.isEmpty()) return emptyList()
    val ranges = ArrayList<IntRange>()
    var from = 0
    while (from <= text.length - needle.length) {
        val index = text.indexOf(needle, from, ignoreCase = true)
        if (index < 0) break
        ranges += index until index + needle.length
        from = index + needle.length
    }
    return ranges
}

/**
 * Puts items of [widths] into rows of at most [maxWidth] with [gap] between two items, in order. The result has the
 * fewest rows that the items need. Among such results it has the narrowest widest row, so the rows have about the
 * same width and no row has one short item when a neighbour can share. An item wider than [maxWidth] gets a row of
 * its own. Each row is a list of indexes into [widths].
 */
fun balancedRows(
    widths: List<Int>,
    maxWidth: Int,
    gap: Int,
): List<List<Int>> {
    if (widths.isEmpty()) return emptyList()
    val greedy = wrapRows(widths, maxWidth, gap)
    // A smaller limit can only keep or raise the number of rows: search the smallest limit with the same number.
    var low = widths.max()
    var high = maxOf(low, greedy.maxOf { row -> row.sumOf { widths[it] } + gap * (row.size - 1) })
    var best = greedy
    while (low < high) {
        val middle = low + (high - low) / 2
        val rows = wrapRows(widths, middle, gap)
        if (rows.size <= greedy.size) {
            best = rows
            high = middle
        } else {
            low = middle + 1
        }
    }
    return best
}

/** Fills each row to [limit] before the next row starts. */
private fun wrapRows(
    widths: List<Int>,
    limit: Int,
    gap: Int,
): List<List<Int>> {
    val rows = mutableListOf<MutableList<Int>>()
    var used = 0
    widths.forEachIndexed { index, width ->
        val row = rows.lastOrNull()
        if (row == null || used + gap + width > limit) {
            rows += mutableListOf(index)
            used = width
        } else {
            row += index
            used += gap + width
        }
    }
    return rows
}
