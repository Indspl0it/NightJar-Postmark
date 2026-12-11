package dev.nightjar.app.screenshot

import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.paging.LoadState
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.data.model.SavedView
import dev.nightjar.app.feature.detail.DetailContent
import dev.nightjar.app.feature.detail.DetailFakeState
import dev.nightjar.app.feature.detail.DetailStateContent
import dev.nightjar.app.feature.detail.DetailUiState
import dev.nightjar.app.feature.detail.DetailView
import dev.nightjar.app.feature.detail.detailFakeUiState
import dev.nightjar.app.feature.firewall.FirewallUiState
import dev.nightjar.app.feature.firewall.ProtectionPreviewStates
import dev.nightjar.app.feature.firewall.ProtectionStateContent
import dev.nightjar.app.feature.home.HomePreviewStates
import dev.nightjar.app.feature.home.HomeRange
import dev.nightjar.app.feature.home.HomeStateContent
import dev.nightjar.app.feature.home.HomeStatus
import dev.nightjar.app.feature.home.HomeUiState
import dev.nightjar.app.feature.messages.DatePreset
import dev.nightjar.app.feature.messages.DayPick
import dev.nightjar.app.feature.messages.FilterContent
import dev.nightjar.app.feature.messages.FilterPage
import dev.nightjar.app.feature.messages.FilterSheet
import dev.nightjar.app.feature.messages.FilterUiState
import dev.nightjar.app.feature.messages.ListMenuPreviewContent
import dev.nightjar.app.feature.messages.MessagesContent
import dev.nightjar.app.feature.messages.MessagesFakeState
import dev.nightjar.app.feature.messages.MessagesStateContent
import dev.nightjar.app.feature.messages.MessagesUiState
import dev.nightjar.app.feature.messages.previewCalendar
import dev.nightjar.app.feature.messages.quickCountsOf
import dev.nightjar.app.feature.messages.withPick
import dev.nightjar.app.feature.messages.withPreset
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import org.junit.Test
import java.time.YearMonth

// The four main screens. Their layout changes with the window width, so every state is drawn in the four core
// variants and in the three other window sizes. The states are the fixed fake states of the app code.

/** Home: every state of [HomePreviewStates]. */
class HomeScreenshotTest : ScreenshotTestBase() {
    @Test
    fun ready() {
        shoot("ready", HomePreviewStates.ready(), ShotVariant.ALL)
        for (range in HomeRange.entries.filter { it != HomeRange.DAYS_7 }) {
            shoot("ready_${range.name.lowercase()}", HomePreviewStates.ready(range = range))
        }
        shoot("ready_no_attention", HomePreviewStates.ready(withAttention = false))
    }

    @Test
    fun statuses() {
        // PROTECTED is the "ready" state.
        for (status in HomeStatus.entries.filter { it != HomeStatus.PROTECTED }) {
            shoot("status_${status.name.lowercase()}", HomePreviewStates.ready(status = status))
        }
    }

    @Test
    fun startingLoadingEmptyError() {
        shoot("starting", HomePreviewStates.starting)
        shoot("loading", HomePreviewStates.loading)
        shoot("empty_live", HomePreviewStates.emptyLive)
        shoot("empty_not_active", HomePreviewStates.emptyNotActive)
        shoot("range_empty", HomePreviewStates.rangeEmpty)
        shoot("error", HomePreviewStates.error)
        shoot("blocking_absent", HomePreviewStates.blockingAbsent)
    }

    private fun shoot(
        name: String,
        state: HomeUiState,
        variants: List<ShotVariant> = ShotVariant.ADAPTIVE,
    ) = capture("Home", name, variants) { HomeStateContent(state) }
}

/** Messages: every [MessagesFakeState], and the rows and the dialog that only [Fixtures] has. */
class MessagesScreenshotTest : ScreenshotTestBase() {
    @Test
    fun fakeStates() {
        for (state in MessagesFakeState.entries) {
            capture("Messages", state.name.lowercase(), ShotVariant.ADAPTIVE) { MessagesStateContent(state) }
        }
    }

    /** A long sender, text that is not Latin, a multipart message with missing parts, a sent message and its report. */
    @Test
    fun fixtureRows() {
        capture("Messages", "rows_mixed", ShotVariant.ADAPTIVE) { Messages(Fixtures.rows) }
        capture("Messages", "rows_held_only") { Messages(Fixtures.heldRows) }
        capture("Messages", "rows_appending") { Messages(Fixtures.rows, appendLoading = true) }
    }

    @Test
    fun deleteDialog() {
        capture("Messages", "dialog_delete_held", windows = true) {
            Messages(Fixtures.rows, selection = setOf(1L, 2L), deleteConfirm = listOf(1L, 2L), deleteIncludesHeld = true)
        }
    }
}

/**
 * The filter of Messages: the filter groups, the folded groups open, and the month of "Pick dates" with no day, one
 * day and a range. The day is the fixed day of the previews.
 *
 * [pages] draws the content of the sheet as a page, with no window: every state, also at the 200 % font size (a
 * window does not get the font size of a variant). [windows] draws the sheet and the menu over the list.
 */
class MessagesFilterScreenshotTest : ScreenshotTestBase() {
    private val calendar = previewCalendar()
    private val today = calendar.today
    private val month = YearMonth.from(today)
    private val plain = FilterUiState(calendar = calendar, matchCount = 6)
    private val filtered =
        FilterUiState(
            draft =
                withPreset(
                    FilterSpec(
                        classIds = setOf(ClassId.SILENT, ClassId.WAP_SUPL),
                        severities = setOf(Severity.SUSPICIOUS),
                        slot = 0,
                    ),
                    DatePreset.THIS_WEEK,
                    calendar,
                ),
            calendar = calendar,
            matchCount = 2,
        )
    private val views =
        listOf(
            SavedView(1, "Silent this week", filtered.draft.toJson()),
            SavedView(2, "Blocked", FilterSpec(fates = setOf(Fate.BLOCKED)).toJson()),
        )
    private val more =
        plain.copy(
            draft = FilterSpec(unreviewedOnly = true, direction = Direction.IN, port = 2948, subId = 3),
            matchCount = 1,
            savedViews = views,
        )
    private val dates =
        plain.copy(
            page = FilterPage.DATES,
            month = month,
            activeDays = setOf(1, 4, 5, 9, 12, 13).map { month.atDay(it) }.toSet(),
        )
    private val oneDay = dates.copy(pick = DayPick(today.minusDays(4)))
    private val range = dates.copy(pick = DayPick(today.minusDays(8), today.minusDays(1)))

    @Test
    fun pages() {
        capture("Messages", "menu_items") { ListMenuPreviewContent() }
        page("filter", plain)
        page("filter_on", filtered)
        page("filter_types_all", filtered, typesExpanded = true)
        page("filter_counting", plain.copy(matchCount = null))
        page("filter_no_match", filtered.copy(matchCount = 0))
        page(
            "filter_fixed_dates",
            plain.copy(draft = withPick(FilterSpec(), DayPick(today.minusDays(17), today.minusDays(14)), calendar.zone), matchCount = 1),
        )
        page("filter_more", more, moreOpen = true)
        page("filter_more_no_views", plain, moreOpen = true)
        page("filter_more_failed", more.copy(savedViewUnreadable = true, writeFailed = true), moreOpen = true)
        page("filter_dates_none", dates)
        page("filter_dates_day", oneDay)
        page("filter_dates_range", range)
        page("filter_dates_today", dates.copy(pick = DayPick(today)))
        // A month before the month of today: every day can be picked.
        val before = month.minusMonths(1)
        page(
            "filter_dates_month_before",
            dates.copy(
                month = before,
                activeDays = setOf(before.atDay(27), before.atDay(30)),
                pick = DayPick(before.atDay(27), before.atDay(30)),
            ),
        )
    }

    /**
     * One test for every sheet over the list. Only the first test of a run that draws windows gets the frames that
     * a sheet needs to open, so record this class in a run of its own. The open menu of the search bar is not drawn
     * as a window: its window never comes to rest in this test runtime. [pages] draws its items.
     */
    @Test
    fun windows() {
        sheet("sheet", plain, ShotVariant.ADAPTIVE)
        sheet("sheet_filters_on", filtered)
        sheet("sheet_more_end", more, moreOpen = true, scrolled = true)
        sheet("sheet_dates_day", oneDay)
        sheet("sheet_dates_range", range, ShotVariant.ADAPTIVE)
    }

    private fun page(
        name: String,
        state: FilterUiState,
        moreOpen: Boolean = false,
        typesExpanded: Boolean = false,
    ) = capture("Messages", name, ShotVariant.CORE + ShotVariant.SMALL_PHONE) {
        FilterContent(state = state, onAction = {}, moreOpen = moreOpen, typesExpanded = typesExpanded)
    }

    private fun sheet(
        name: String,
        state: FilterUiState,
        variants: List<ShotVariant> = ShotVariant.CORE,
        moreOpen: Boolean = false,
        scrolled: Boolean = false,
    ) = capture("Messages", name, variants, windows = true) {
        MessagesStateContent(MessagesFakeState.READY)
        FilterSheet(
            state = state,
            onAction = {},
            onDismiss = {},
            moreOpen = moreOpen,
            // A position after the end shows the end of the groups.
            scrollState = rememberScrollState(if (scrolled) Int.MAX_VALUE else 0),
        )
    }
}

/** Detail: every [DetailFakeState], Researcher mode, the dialogs and two messages that only [Fixtures] has. */
class DetailScreenshotTest : ScreenshotTestBase() {
    @Test
    fun fakeStates() {
        for (state in DetailFakeState.entries) {
            capture("Detail", state.name.lowercase(), ShotVariant.ADAPTIVE) { DetailStateContent(state) }
        }
    }

    @Test
    fun researcher() {
        for (state in DetailFakeState.entries.filter { detailFakeUiState(it).view != null }) {
            capture("Detail", "${state.name.lowercase()}_researcher") { DetailStateContent(state, researcher = true) }
        }
        capture("Detail", "malformed_researcher_expanded") {
            Detail(detailFakeUiState(DetailFakeState.MALFORMED).copy(technicalExpanded = true), researcher = true)
        }
    }

    @Test
    fun fixtureMessages() {
        val incomplete = Fixtures.detailMultipartIncomplete
        capture("Detail", "multipart_incomplete") {
            Detail(
                ready(
                    shown().copy(
                        title = incomplete.title,
                        classId = incomplete.classId,
                        severity = incomplete.severity,
                        parts = incomplete.parts,
                        partsWaiting = incomplete.partsWaiting,
                        purgeText = incomplete.purgeText,
                        actionBadge = null,
                    ),
                ),
            )
        }
        capture("Detail", "text_devanagari") { Detail(ready(shown().copy(text = Fixtures.TEXT_DEVANAGARI))) }
    }

    @Test
    fun dialogs() {
        val held = detailFakeUiState(DetailFakeState.ON_HOLD)
        val longSender = detailFakeUiState(DetailFakeState.LONG_SENDER)
        val withApp = ready(shown().copy(packageName = "com.example.synthetic"))
        capture("Detail", "dialog_delete", windows = true) { Detail(held.copy(showDeleteDialog = true)) }
        capture("Detail", "dialog_release", windows = true) { Detail(held.copy(showReleaseDialog = true)) }
        capture("Detail", "dialog_expected_long_sender", windows = true) { Detail(longSender.copy(showExpectedDialog = true)) }
        capture("Detail", "dialog_trust", windows = true) { Detail(withApp.copy(showTrustDialog = true)) }
    }

    private fun shown(): DetailView = checkNotNull(detailFakeUiState(DetailFakeState.SHOWN).view)

    private fun ready(view: DetailView) = DetailUiState(loading = false, view = view)
}

/** Protection: every state of [ProtectionPreviewStates]. A state with a dialog is drawn with all its windows. */
class ProtectionScreenshotTest : ScreenshotTestBase() {
    @Test
    fun presets() {
        shoot("ready", ProtectionPreviewStates.ready, ShotVariant.ALL)
        shoot("loading", ProtectionPreviewStates.loading)
        shoot("monitor", ProtectionPreviewStates.monitor)
        shoot("strict", ProtectionPreviewStates.strict)
        shoot("custom", ProtectionPreviewStates.custom)
    }

    @Test
    fun limits() {
        shoot("blocking_off", ProtectionPreviewStates.blockingOff)
        shoot("safe_mode", ProtectionPreviewStates.safeMode)
        shoot("not_active", ProtectionPreviewStates.notActive)
        shoot("hooks_absent", ProtectionPreviewStates.hooksAbsent)
        shoot("saving", ProtectionPreviewStates.saving)
    }

    @Test
    fun dialogs() {
        shoot("dialog_blocking_off", ProtectionPreviewStates.blockingOffConfirm)
        shoot("dialog_preset_replace", ProtectionPreviewStates.presetReplace)
        shoot("dialog_emergency_info", ProtectionPreviewStates.emergencyInfo)
    }

    @Test
    fun sheets() {
        val ready = ProtectionPreviewStates.ready
        capture("Protection", "sheet_preset", ShotVariant.ADAPTIVE, windows = true) { ProtectionStateContent(ready, presetSheet = true) }
        sheet("sheet_class", ready, ProtectionPreviewStates.sheetClassAll)
        sheet("sheet_class_limited", ready, ProtectionPreviewStates.sheetClassLimited)
        sheet("sheet_class_record_only", ready, ProtectionPreviewStates.sheetClassRecordOnly)
        sheet("sheet_class_read_only", ProtectionPreviewStates.notActive, ProtectionPreviewStates.sheetClassAll)
        sheet("sheet_class_saving", ProtectionPreviewStates.saving, ProtectionPreviewStates.sheetClassAll)
    }

    private fun shoot(
        name: String,
        state: FirewallUiState,
        variants: List<ShotVariant> = ShotVariant.ADAPTIVE,
    ) = capture("Protection", name, variants, windows = state.dialog != null) { ProtectionStateContent(state) }

    /** The action sheet of [classId] over [state]. A null class has no row in the fixture, so it has no sheet to draw. */
    private fun sheet(
        name: String,
        state: FirewallUiState,
        classId: ClassId?,
    ) {
        if (classId == null) return
        capture("Protection", name, ShotVariant.ADAPTIVE, windows = true) { ProtectionStateContent(state, classSheet = classId) }
    }
}

/** Messages with [rows] from [Fixtures]. The held rows also fill the "on hold" strip, as in the app. */
@Composable
private fun Messages(
    rows: List<MessageListItem>,
    selection: Set<Long> = emptySet(),
    appendLoading: Boolean = false,
    deleteConfirm: List<Long>? = null,
    deleteIncludesHeld: Boolean = false,
) {
    val held = rows.filter { it in Fixtures.heldRows }
    MessagesContent(
        state =
            MessagesUiState(
                total = rows.size,
                quarantineCount = held.size,
                selection = selection,
                deleteConfirm = deleteConfirm,
                deleteIncludesHeld = deleteIncludesHeld,
                counts = quickCountsOf(rows),
            ),
        rows = rows,
        held = held,
        onShowIndex = {},
        refreshState = LoadState.NotLoading(false),
        appendLoading = appendLoading,
        snackbar = remember { SnackbarHostState() },
        onQuick = {},
        onRemoveFilter = {},
        onSearch = {},
        onOpenFilters = {},
        onClickRow = {},
        onLongClickRow = {},
        onPinRow = {},
        onToggleReviewed = {},
        onSwipeLeft = {},
        onClearFilters = {},
        onRetry = {},
        onClearSelection = {},
        onMarkReviewed = {},
        onMarkUnreviewed = {},
        onStar = {},
        onDelete = {},
        onExport = {},
        detailPane = { _, _ -> },
    )
}

/** Detail with a [state] that no [DetailFakeState] has: an open dialog or an open section. */
@Composable
private fun Detail(
    state: DetailUiState,
    researcher: Boolean = false,
) {
    DetailContent(
        state = state,
        researcher = researcher,
        snackbar = remember { SnackbarHostState() },
        onBack = {},
        onAction = {},
        onOpenMessage = {},
        onExport = {},
    )
}
