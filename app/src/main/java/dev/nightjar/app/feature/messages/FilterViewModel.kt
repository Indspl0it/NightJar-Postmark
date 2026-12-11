package dev.nightjar.app.feature.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.nightjar.app.core.settings.SettingsStore
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.SavedView
import dev.nightjar.app.data.repository.Clock
import dev.nightjar.app.data.repository.MessageRepository
import dev.nightjar.app.data.repository.SavedViewRepository
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Severity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import javax.inject.Inject

/** The two pages of the filter sheet: the filter groups, and the month of "Pick dates". */
enum class FilterPage { FILTERS, DATES }

data class FilterUiState(
    val draft: FilterSpec = FilterSpec.DEFAULT,
    /** Today, the time zone and the first day of the week, from the screen. A fixed state gives fixed values. */
    val calendar: FeedCalendar = FeedCalendar(LocalDate.EPOCH, ZoneOffset.UTC, DayOfWeek.MONDAY),
    /** The number of messages that [draft] shows: the number on the "Show" button. Null while it is not known. */
    val matchCount: Int? = null,
    val page: FilterPage = FilterPage.FILTERS,
    /** The month that the date picker shows. */
    val month: YearMonth = YearMonth.from(calendar.today),
    /** The days picked in the date picker. They go into [draft] only with its confirm button. */
    val pick: DayPick = DayPick(),
    /** The days of [month] that have a message: the date picker marks them with a dot. */
    val activeDays: Set<LocalDate> = emptySet(),
    val savedViews: List<SavedView> = emptyList(),
    val saveDialogOpen: Boolean = false,
    val saveName: String = "",
    /** A saved view whose JSON could not be read; the sheet shows a note instead of crashing. */
    val savedViewUnreadable: Boolean = false,
    /** The last write (Apply, save or delete of a view) failed; the sheet shows a fixed text. */
    val writeFailed: Boolean = false,
) {
    val activeCount: Int get() = activeFilterCount(draft)

    /** The selected date chip, or null for a range that no preset covers (picked dates, a chart day). */
    val datePreset: DatePreset? get() = sheetPreset(draft, calendar)

    /** False for the month of today: the date picker shows no month after it. */
    val canShowNextMonth: Boolean get() = month.isBefore(YearMonth.from(calendar.today))
}

sealed interface FilterEvent {
    data object Applied : FilterEvent
}

sealed interface FilterAction {
    /** The sheet opens: the draft starts again from the filter of the feed. [calendar] is the day of the screen. */
    data class Open(
        val calendar: FeedCalendar,
    ) : FilterAction

    /** The day, the time zone or the locale of the screen changed while the sheet is open. */
    data class SetCalendar(
        val calendar: FeedCalendar,
    ) : FilterAction

    data class ToggleClass(
        val classId: ClassId,
    ) : FilterAction

    data class ToggleSeverity(
        val severity: Severity,
    ) : FilterAction

    /** A tap on an outcome chip ("Shown", "On hold", "Blocked"): it selects the outcome or removes it. */
    data class ToggleOutcome(
        val outcome: RowFate,
    ) : FilterAction

    data class SetDirection(
        val direction: Direction?,
    ) : FilterAction

    /**
     * A tap on a SIM chip. [slot] is the card slot (0 or 1), not the subscription id: `subId` is assigned by the
     * device and is commonly 1 and 2 or higher with an eSIM, so filtering on it named the wrong card. A tap on the
     * selected slot removes the condition.
     */
    data class ToggleSim(
        val slot: Int,
    ) : FilterAction

    /** Removes the subscription condition that a saved view of an earlier version has. */
    data object ClearSubscription : FilterAction

    data class SetDatePreset(
        val preset: DatePreset,
    ) : FilterAction

    /** "Pick dates": shows the month page. */
    data object OpenDates : FilterAction

    /** "Cancel" of the month page: back to the filter groups, the dates of the draft stay. */
    data object CloseDates : FilterAction

    /** The arrows of the month page: [delta] is -1 for the month before and 1 for the month after. */
    data class ShowMonth(
        val delta: Int,
    ) : FilterAction

    /** A tap on a day of the month page. */
    data class PickDay(
        val day: LocalDate,
    ) : FilterAction

    /** The confirm button of the month page: the picked days become the dates of the draft. */
    data object ConfirmDates : FilterAction

    data class SetUnreviewed(
        val enabled: Boolean,
    ) : FilterAction

    data class SetStarred(
        val enabled: Boolean,
    ) : FilterAction

    /** "Needs attention": on hold or suspicious, and not reviewed. */
    data class SetAttention(
        val enabled: Boolean,
    ) : FilterAction

    /** Digits of the destination port; anything else is dropped. */
    data class SetPort(
        val digits: String,
    ) : FilterAction

    data class SetOriginator(
        val query: String,
    ) : FilterAction

    data class SetContentType(
        val query: String,
    ) : FilterAction

    data class SetPackage(
        val query: String,
    ) : FilterAction

    data class SetDeliveryReports(
        val enabled: Boolean,
    ) : FilterAction

    /** "Clear": the draft loses every condition. The search text of the list stays. */
    data object Reset : FilterAction

    /** "Show N": the draft becomes the filter of the list. */
    data object Apply : FilterAction

    data object OpenSaveDialog : FilterAction

    data object CloseSaveDialog : FilterAction

    data class SaveName(
        val name: String,
    ) : FilterAction

    data object SaveView : FilterAction

    data class ApplySavedView(
        val view: SavedView,
    ) : FilterAction

    data class DeleteSavedView(
        val view: SavedView,
    ) : FilterAction
}

/**
 * Filter sheet (05).
 *
 * The draft is local until "Show", so closing the sheet leaves the feed untouched. The "Show" button counts the
 * messages of the draft while the user edits it. Saved views store the same [FilterSpec] JSON the repository persists,
 * so a view created here can be reopened from Messages directly.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class FilterViewModel
    @Inject
    constructor(
        private val feedFilter: FeedFilterController,
        private val savedViews: SavedViewRepository,
        private val settings: SettingsStore,
        private val messages: MessageRepository,
        clock: Clock,
    ) : ViewModel() {
        private val state =
            MutableStateFlow(
                stateFor(feedFilter.spec.value, FeedCalendar.of(clock.now(), ZoneId.systemDefault(), Locale.getDefault())),
            )
        val uiState: StateFlow<FilterUiState> = state.asStateFlow()

        /** One-shot events. A channel keeps an event sent while the sheet does not collect. */
        private val events = Channel<FilterEvent>(Channel.BUFFERED)
        val eventFlow: Flow<FilterEvent> = events.receiveAsFlow()

        init {
            viewModelScope.launch {
                savedViews.observeAll().collect { views -> state.update { it.copy(savedViews = views) } }
            }
            viewModelScope.launch {
                // The count follows the draft and the database. The short wait drops the steps of fast taps and of
                // typing. The old number stays on the button until the new one comes, so the label does not flash.
                state
                    .map { resolveLiveRange(it.draft, it.calendar) }
                    .distinctUntilChanged()
                    .debounce(COUNT_DEBOUNCE_MS)
                    .flatMapLatest { spec -> messages.observeCount(spec).map<Int, Int?> { it }.catch { emit(null) } }
                    .collect { count -> state.update { it.copy(matchCount = count) } }
            }
            viewModelScope.launch {
                // The dots of the month page. The query runs only while the page shows.
                state
                    .map { current -> if (current.page == FilterPage.DATES) current.month to current.calendar.zone else null }
                    .distinctUntilChanged()
                    .flatMapLatest { shown ->
                        if (shown == null) {
                            flowOf(emptySet())
                        } else {
                            val (month, zone) = shown
                            messages.observeActiveDays(month.atDay(1), month.atEndOfMonth(), zone).catch { emit(emptySet()) }
                        }
                    }.collect { days -> state.update { it.copy(activeDays = days) } }
            }
        }

        fun onAction(action: FilterAction) {
            // Three families: edits of the draft, the month page, and the saved-view list. One `when` over all of them
            // grew past the complexity limit and made it easy to add an action in the wrong part.
            if (onDraftAction(action) || onDateAction(action)) return
            onSavedViewAction(action)
        }

        /** Draft edits. Returns false when [action] belongs to another family. */
        @Suppress("CyclomaticComplexMethod") // One line per action; a split would hide which actions exist.
        private fun onDraftAction(action: FilterAction): Boolean {
            when (action) {
                is FilterAction.Open -> {
                    // The ViewModel lives on the host back-stack entry, so it outlives one opening of the sheet.
                    state.update { old ->
                        val next = stateFor(feedFilter.spec.value, action.calendar)
                        // The count query runs again only for another draft, so the same draft keeps its count.
                        val sameDraft = next.draft == resolveLiveRange(old.draft, old.calendar)
                        next.copy(savedViews = old.savedViews, matchCount = old.matchCount.takeIf { sameDraft })
                    }
                }

                is FilterAction.SetCalendar -> {
                    state.update { it.copy(calendar = action.calendar, draft = resolveLiveRange(it.draft, action.calendar)) }
                }

                is FilterAction.ToggleClass -> {
                    updateDraft { spec -> spec.copy(classIds = spec.classIds.toggle(action.classId)) }
                }

                is FilterAction.ToggleSeverity -> {
                    updateDraft { spec -> spec.copy(severities = spec.severities.toggle(action.severity)) }
                }

                is FilterAction.ToggleOutcome -> {
                    updateDraft { spec -> toggleOutcome(spec, action.outcome) }
                }

                is FilterAction.SetDirection -> {
                    updateDraft { it.copy(direction = action.direction) }
                }

                is FilterAction.ToggleSim -> {
                    updateDraft { spec -> spec.copy(slot = action.slot.takeIf { it != spec.slot }) }
                }

                FilterAction.ClearSubscription -> {
                    updateDraft { it.copy(subId = null) }
                }

                is FilterAction.SetUnreviewed -> {
                    updateDraft { it.copy(unreviewedOnly = action.enabled) }
                }

                is FilterAction.SetStarred -> {
                    updateDraft { it.copy(starredOnly = action.enabled) }
                }

                is FilterAction.SetAttention -> {
                    updateDraft { it.copy(attentionOnly = action.enabled) }
                }

                is FilterAction.SetPort -> {
                    updateDraft { it.copy(port = action.digits.filter(Char::isDigit).toIntOrNull()) }
                }

                is FilterAction.SetOriginator -> {
                    updateDraft { it.copy(originatorQuery = action.query.ifBlank { null }) }
                }

                is FilterAction.SetContentType -> {
                    updateDraft { it.copy(contentType = action.query.ifBlank { null }) }
                }

                is FilterAction.SetPackage -> {
                    updateDraft { it.copy(packageQuery = action.query.ifBlank { null }) }
                }

                is FilterAction.SetDeliveryReports -> {
                    updateDraft { it.copy(showDeliveryReports = action.enabled) }
                }

                FilterAction.Reset -> {
                    // "Delivery reports" is a saved setting, not a condition: Clear keeps its value.
                    updateDraft { clearedFilters(it) }
                }

                FilterAction.Apply -> {
                    apply()
                }

                else -> {
                    return false
                }
            }
            return true
        }

        private fun apply() {
            val draft = state.value.draft
            feedFilter.apply(draft)
            launchWrite {
                // "Delivery reports" is a setting, so the next start shows the same list.
                settings.setShowDeliveryReports(draft.showDeliveryReports)
                events.send(FilterEvent.Applied)
            }
        }

        /** The date chips and the month page. Returns false when [action] belongs to another family. */
        private fun onDateAction(action: FilterAction): Boolean {
            when (action) {
                is FilterAction.SetDatePreset -> {
                    state.update { it.copy(draft = withPreset(it.draft, action.preset, it.calendar)) }
                }

                FilterAction.OpenDates -> {
                    state.update { current ->
                        // Fixed dates of the draft show as picked. A relative preset starts with nothing picked.
                        val pick = if (presetOf(current.draft) == null) pickOf(current.draft, current.calendar.zone) else DayPick()
                        val shown = pick.last?.takeIf { !it.isAfter(current.calendar.today) } ?: current.calendar.today
                        current.copy(page = FilterPage.DATES, pick = pick, month = YearMonth.from(shown), activeDays = emptySet())
                    }
                }

                FilterAction.CloseDates -> {
                    state.update { it.copy(page = FilterPage.FILTERS) }
                }

                is FilterAction.ShowMonth -> {
                    state.update { current ->
                        val next = current.month.plusMonths(action.delta.toLong())
                        // No month after the month of today: its days cannot have messages.
                        if (next.isAfter(YearMonth.from(current.calendar.today))) current else current.copy(month = next)
                    }
                }

                is FilterAction.PickDay -> {
                    state.update { current ->
                        if (action.day.isAfter(current.calendar.today)) current else current.copy(pick = pickDay(current.pick, action.day))
                    }
                }

                FilterAction.ConfirmDates -> {
                    state.update { current ->
                        if (current.pick.isEmpty) {
                            current
                        } else {
                            current.copy(page = FilterPage.FILTERS, draft = withPick(current.draft, current.pick, current.calendar.zone))
                        }
                    }
                }

                else -> {
                    return false
                }
            }
            return true
        }

        /** Save/apply/delete of stored views. */
        private fun onSavedViewAction(action: FilterAction) {
            when (action) {
                FilterAction.OpenSaveDialog -> {
                    state.update { it.copy(saveDialogOpen = true) }
                }

                FilterAction.CloseSaveDialog -> {
                    state.update { it.copy(saveDialogOpen = false, saveName = "") }
                }

                is FilterAction.SaveName -> {
                    state.update { it.copy(saveName = action.name) }
                }

                FilterAction.SaveView -> {
                    val name = state.value.saveName.trim()
                    if (name.isEmpty()) return
                    // The view keeps the name of a relative preset, so it is applied as "this week from now" and not
                    // as the frozen bounds. Picked dates store no preset.
                    val current = state.value
                    val draft = current.draft.copy(rangePreset = current.datePreset?.takeIf { it != DatePreset.ANY }?.name)
                    launchWrite {
                        savedViews.save(name, draft)
                        state.update { it.copy(saveDialogOpen = false, saveName = "") }
                    }
                }

                is FilterAction.ApplySavedView -> {
                    // A saved row is user data that may predate a schema change or be corrupted; a decode failure
                    // must leave the draft untouched instead of crashing the action handler.
                    val saved = runCatching { FilterSpec.fromJson(action.view.filterJson) }.getOrNull()
                    if (saved == null) {
                        state.update { it.copy(savedViewUnreadable = true) }
                        return
                    }
                    state.update { current ->
                        val calendar = current.calendar
                        val (resolved, _) = resolveSavedRange(saved, calendar.today, calendar.zone, calendar.firstDayOfWeek)
                        // A chip value of an earlier version becomes the field with the same effect.
                        current.copy(draft = resolved.normalized(), savedViewUnreadable = false)
                    }
                }

                is FilterAction.DeleteSavedView -> {
                    launchWrite { savedViews.delete(action.view.id) }
                }

                else -> {
                    Unit
                }
            }
        }

        private fun updateDraft(transform: (FilterSpec) -> FilterSpec) {
            state.update { it.copy(draft = transform(it.draft)) }
        }

        /** The sheet state for the feed filter [spec] on the day of [calendar]. */
        private fun stateFor(
            spec: FilterSpec,
            calendar: FeedCalendar,
        ): FilterUiState = FilterUiState(draft = resolveLiveRange(spec.normalized(), calendar), calendar = calendar)

        /** Runs a settings or database write. A failure shows a fixed text in the sheet instead of crashing the app. */
        private fun launchWrite(block: suspend () -> Unit) {
            state.update { it.copy(writeFailed = false) }
            viewModelScope.launch {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    state.update { it.copy(writeFailed = true) }
                }
            }
        }

        private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

        private companion object {
            /** The wait before the count of a changed draft is asked from the database. */
            const val COUNT_DEBOUNCE_MS = 120L
        }
    }
