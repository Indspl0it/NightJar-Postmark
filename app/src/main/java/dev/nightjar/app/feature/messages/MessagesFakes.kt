// The file is named for the group of functions it holds; MessagesFakeState is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.messages

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import dev.nightjar.app.data.model.FeedChip
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.ui.time.NjPreviewTime
import dev.nightjar.app.ui.time.NjTimeSource
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity

// Fixed states of the Messages list for previews and screenshot tests. The rows are the synthetic preview rows,
// counted back from the fixed time of the previews, and the screen shows them with that same time.

/** Every state of the Messages list that a screenshot test renders. */
enum class MessagesFakeState {
    LOADING,
    ERROR,
    READY,

    /** [READY] above the floating bar of the shell: the last row and the Filter button stay clear of the bar. */
    READY_ABOVE_BAR,

    /** The quick chip "Threats" is selected. */
    QUICK_THREATS,

    /** A filter from the sheet: one chip for each condition, the count line and the badge on the Filter button. */
    FILTERED,

    /** A search that finds rows: the search text shows in the accent. */
    SEARCH_RESULTS,

    SELECTING,

    /** After "Select" of the menu: the selection mode with no row selected. */
    SELECT_START,
    EMPTY_ALL,

    /** [EMPTY_ALL] above the floating bar of the shell. */
    EMPTY_ABOVE_BAR,
    EMPTY_SEARCH,
    EMPTY_HELD,
    EMPTY_BLOCKED,
    EMPTY_ATTENTION,
    EMPTY_STARRED,
    EMPTY_FILTER,
}

/** The height of the floating bar of the shell in the states that draw the list above it. */
private val FakeBarInset = 96.dp

/**
 * The stateless Messages screen in [state]. It reads no data source and no device clock: [time] is a fixed instant and
 * zone, the rows are counted back from that instant, and the screen shows them with that same time. So each render is
 * the same, also across midnight and in every time zone of the machine that draws it.
 */
@Composable
fun MessagesStateContent(
    state: MessagesFakeState,
    time: NjTimeSource = NjPreviewTime,
) {
    val all = previewRows(time.clock.now())
    when (state) {
        MessagesFakeState.LOADING -> {
            MessagesPreviewContent(emptyList(), refreshState = LoadState.Loading, time = time)
        }

        MessagesFakeState.ERROR -> {
            MessagesPreviewContent(
                emptyList(),
                refreshState = LoadState.Error(IllegalStateException("fake load error")),
                time = time,
            )
        }

        MessagesFakeState.READY -> {
            MessagesPreviewContent(all, time = time)
        }

        MessagesFakeState.READY_ABOVE_BAR -> {
            MessagesPreviewContent(all, time = time, bottomInset = FakeBarInset)
        }

        MessagesFakeState.QUICK_THREATS -> {
            MessagesPreviewContent(
                rows = all.filter(::isThreat),
                spec = withQuickChip(FilterSpec(), QuickChip.THREATS),
                time = time,
                allRows = all,
            )
        }

        MessagesFakeState.FILTERED -> {
            MessagesPreviewContent(
                rows = all.filter { it.classId in FILTERED_TYPES },
                spec = withPreset(FilterSpec(classIds = FILTERED_TYPES, slot = 0), DatePreset.TODAY, previewCalendar(time)),
                time = time,
                allRows = all,
            )
        }

        MessagesFakeState.SEARCH_RESULTS -> {
            MessagesPreviewContent(
                rows = all.filter { it.title.contains(SEARCH_TEXT, ignoreCase = true) },
                spec = FilterSpec(search = SEARCH_TEXT),
                time = time,
                allRows = all,
            )
        }

        MessagesFakeState.SELECTING -> {
            MessagesPreviewContent(all, selection = setOf(1L, 3L), time = time)
        }

        MessagesFakeState.SELECT_START -> {
            MessagesPreviewContent(all, time = time, selectionMode = true)
        }

        MessagesFakeState.EMPTY_ABOVE_BAR -> {
            MessagesPreviewContent(emptyList(), time = time, bottomInset = FakeBarInset)
        }

        else -> {
            // The filter hides every row of the list. The list has the rows that no filter of these states shows:
            // not held, not blocked, not suspicious. So the chips and the count line agree with the empty list.
            val spec = emptySpecOf(state)
            MessagesPreviewContent(
                emptyList(),
                spec = spec,
                time = time,
                allRows = if (spec.isDefault) emptyList() else all.filter(::isPlain),
            )
        }
    }
}

/** The two types of the state [MessagesFakeState.FILTERED]. */
private val FILTERED_TYPES = setOf(ClassId.SILENT, ClassId.WAP_SUPL)

/** The search text of the state [MessagesFakeState.SEARCH_RESULTS]: two titles of the preview rows have it. */
private const val SEARCH_TEXT = "silent"

private fun isThreat(row: MessageListItem): Boolean = row.severity == Severity.SUSPICIOUS || row.severity == Severity.HIGH

private fun isPlain(row: MessageListItem): Boolean = !isHeld(row) && !isThreat(row) && row.fate == Fate.SYSTEM

private fun emptySpecOf(state: MessagesFakeState): FilterSpec =
    when (state) {
        MessagesFakeState.EMPTY_SEARCH -> FilterSpec(search = "query")
        MessagesFakeState.EMPTY_HELD -> FilterSpec(chip = FeedChip.QUARANTINED)
        MessagesFakeState.EMPTY_BLOCKED -> FilterSpec(fates = setOf(Fate.BLOCKED))
        MessagesFakeState.EMPTY_ATTENTION -> FilterSpec(attentionOnly = true)
        MessagesFakeState.EMPTY_STARRED -> FilterSpec(starredOnly = true)
        MessagesFakeState.EMPTY_FILTER -> FilterSpec(starredOnly = true, unreviewedOnly = true)
        else -> FilterSpec()
    }
