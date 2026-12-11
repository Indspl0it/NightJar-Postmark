// The file is named for the screen it holds; HeaderCallbacks is only a helper type of it.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.messages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import dev.nightjar.app.R
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.feature.rules.showLatestSnackbar
import dev.nightjar.app.ui.components.LocalNjBottomInset
import dev.nightjar.app.ui.components.NjCaption
import dev.nightjar.app.ui.components.NjCollapsedTitle
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjMenuItem
import dev.nightjar.app.ui.components.NjOverflowMenu
import dev.nightjar.app.ui.components.NjSearchField
import dev.nightjar.app.ui.components.NjShimmerCard
import dev.nightjar.app.ui.components.NjSnackbarHost
import dev.nightjar.app.ui.components.currentNjMotion
import dev.nightjar.app.ui.theme.LocalNjMotionPrefs
import dev.nightjar.app.ui.theme.NjMotion
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.app.ui.time.LocalNjTime
import dev.nightjar.app.ui.time.NJ_PREVIEW_NOW_MS
import dev.nightjar.app.ui.time.NjPreviewTime
import dev.nightjar.app.ui.time.NjTimeSource
import dev.nightjar.app.ui.time.rememberNjToday
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import dev.nightjar.contract.Verdict
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Corner radius of a day group (redesign 7.2: list group 22 dp). */
internal val GroupRadius = 22.dp

/** The height of the Filter button, and the space between it and the floating bar or the edge of the screen. */
private val FabHeight = 56.dp
private val FabGap = 16.dp

/**
 * The filter sheet is presented here, over the feed, not as a navigation destination.
 *
 * Home opens this screen with a filter in two ways: `FeedFilterController.openEntry(family, epochDay)` before it
 * navigates, or the route argument `Route.Messages(filter = "family:blocked,day:20400")` (see [parseEntryArgument]).
 */
@Composable
fun MessagesScreen(
    onOpenMessage: (Long) -> Unit,
    onOpenRule: (Long) -> Unit,
    onExport: () -> Unit,
    focusSearch: Boolean = false,
    viewModel: MessagesViewModel = hiltViewModel(),
    /** The detail of a message in the two-pane layout. `onClose` closes the pane (its Back button). */
    detailPane: @Composable (messageId: Long, onClose: () -> Unit) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val items = viewModel.feed.collectAsLazyPagingItems()
    val heldItems = viewModel.held.collectAsLazyPagingItems()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    // Saved, so the sheet stays open across a rotation.
    var showFilter by rememberSaveable { mutableStateOf(false) }
    // The Home search button asks for the focus in the search field one time. It is not asked again after the
    // user comes back from a message.
    var searchFocusPending by rememberSaveable { mutableStateOf(focusSearch) }
    // The texts are read when an event comes, so a change of language while the screen is open shows the new text.
    val texts by rememberUpdatedState(
        mapOf(
            MessagesMessage.REVIEWED to stringResource(R.string.snk_01),
            MessagesMessage.UNREVIEWED to stringResource(R.string.snk_01_unreviewed),
            MessagesMessage.MUTED to stringResource(R.string.msgs_muted),
            MessagesMessage.SWIPE_DISABLED to stringResource(R.string.msgs_swipe_disabled),
            MessagesMessage.FAILED to stringResource(R.string.change_failed),
            MessagesMessage.RELEASED to stringResource(R.string.detail_released),
            MessagesMessage.HELD_BLOCKED to stringResource(R.string.msgs_held_blocked),
        ),
    )
    val undo by rememberUpdatedState(stringResource(R.string.action_undo))
    val openRule by rememberUpdatedState(onOpenRule)

    BackHandler(enabled = state.selecting) {
        viewModel.onAction(MessagesAction.ClearSelection)
    }
    // A relative date filter ("Today", "This week") counts local days. The ViewModel gets the date, the time zone
    // and the first day of the week of the screen, also after midnight and after a change of the time zone.
    val calendar = rememberFeedCalendar()
    LaunchedEffect(viewModel, calendar) { viewModel.onAction(MessagesAction.SetCalendar(calendar)) }
    // Snackbars run in their own coroutine: `showSnackbar` suspends until it is dismissed (4 s for Short), and the
    // collector used to wait for it, so a row tap behind a snackbar was queued for seconds.
    val scope = rememberCoroutineScope()
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is MessagesEvent.Snack -> {
                    val action = event.undo
                    scope.showLatestSnackbar(
                        snackbar = snackbar,
                        message = texts.getValue(event.message),
                        actionLabel = if (action != null) undo else null,
                        duration = SnackbarDuration.Short,
                    ) { action?.invoke() }
                }

                is MessagesEvent.Deleted -> {
                    scope.showLatestSnackbar(
                        snackbar,
                        resources.getQuantityString(R.plurals.snk_04, event.count, event.count),
                    )
                }

                is MessagesEvent.OpenRule -> {
                    openRule(event.messageId)
                }

                // The text is read when the event comes, so it has the language of this moment.
                is MessagesEvent.ReleaseFailed -> {
                    scope.showLatestSnackbar(snackbar, resources.getString(event.text))
                }
            }
        }
    }

    MessagesContent(
        state = state,
        // The loaded window of the pager (no placeholders, `maxSize` drops far pages), so grouping works on that window.
        rows = items.itemSnapshotList.items,
        // Reading an index tells the pager which part of the list is on screen, so it loads the next page in time.
        onShowIndex = { index -> if (index >= 0 && index < items.itemCount) items[index] },
        held = heldItems.itemSnapshotList.items,
        onShowHeldIndex = { index -> if (index >= 0 && index < heldItems.itemCount) heldItems[index] },
        onRelease = { row -> viewModel.onAction(MessagesAction.Release(row)) },
        onBlockHeld = { row -> viewModel.onAction(MessagesAction.BlockHeld(row)) },
        refreshState = items.loadState.refresh,
        appendLoading = items.loadState.append is LoadState.Loading,
        snackbar = snackbar,
        onQuick = { chip -> viewModel.onAction(MessagesAction.SelectQuick(chip)) },
        onRemoveFilter = { filter -> viewModel.onAction(MessagesAction.RemoveFilter(filter)) },
        onSearch = { query -> viewModel.onAction(MessagesAction.Search(query)) },
        onOpenFilters = { showFilter = true },
        // Navigation is not an event: going through the ViewModel's channel put the tap behind the snackbar queue
        // , and a second tap opened the detail twice.
        onClickRow = { row -> onOpenMessage(row.id) },
        onLongClickRow = { row -> viewModel.toggleSelection(row) },
        onPinRow = { row -> viewModel.onAction(MessagesAction.OpenInPane(row.id)) },
        onClosePane = { viewModel.onAction(MessagesAction.ClosePane) },
        onToggleReviewed = { row -> viewModel.onAction(MessagesAction.SwipeReviewed(row)) },
        onSwipeLeft = { row -> viewModel.onAction(MessagesAction.SwipeLeft(row)) },
        onClearFilters = { viewModel.onAction(MessagesAction.ClearFilters) },
        onRetry = { items.retry() },
        onClearSelection = { viewModel.onAction(MessagesAction.ClearSelection) },
        onSelectAll = { viewModel.onAction(MessagesAction.SelectAll) },
        onInvertSelection = { viewModel.onAction(MessagesAction.InvertSelection) },
        onMarkReviewed = { viewModel.onAction(MessagesAction.MarkSelectionReviewed(true)) },
        onMarkUnreviewed = { viewModel.onAction(MessagesAction.MarkSelectionReviewed(false)) },
        onStar = { viewModel.onAction(MessagesAction.StarSelection(true)) },
        onDelete = { viewModel.onAction(MessagesAction.AskDeleteSelection) },
        // Both slots of the request are reset first, so Export never opens on a previous export's scope.
        onExport = {
            viewModel.exportSelection()
            onExport()
        },
        onExportFilter = {
            viewModel.exportFilter()
            onExport()
        },
        onStartSelection = { viewModel.onAction(MessagesAction.StartSelection) },
        onMarkAllReviewed = { viewModel.onAction(MessagesAction.MarkAllReviewed) },
        detailPane = detailPane,
        focusSearch = searchFocusPending,
        onSearchFocused = { searchFocusPending = false },
    )

    if (showFilter) {
        FilterScreen(onDismiss = { showFilter = false })
    }

    state.deleteConfirm?.let { ids ->
        NjDialog(
            title = pluralStringResource(R.plurals.dlg_09_title, ids.size, ids.size),
            // "You cannot undo this." The hold warning shows only when a held message is selected.
            text = stringResource(if (state.deleteIncludesHeld) R.string.dlg_09_body else R.string.select_delete_body),
            confirmText = stringResource(R.string.dlg_09_confirm),
            dismissText = stringResource(R.string.dlg_09_cancel),
            destructive = true,
            onDismiss = { viewModel.onAction(MessagesAction.CancelDelete) },
            onConfirm = { viewModel.onAction(MessagesAction.ConfirmDelete) },
        )
    }
}

/** The actions of the part above the list: the search bar, its menu, the chips and the count line. */
internal class HeaderCallbacks(
    val onSearch: (String) -> Unit,
    val onQuick: (QuickChip) -> Unit,
    val onRemoveFilter: (ActiveFilter) -> Unit,
    val onClearFilters: () -> Unit,
    val onExportFilter: () -> Unit,
    val onStartSelection: () -> Unit,
    val onMarkAllReviewed: () -> Unit,
    val onSearchFocused: () -> Unit,
)

@Composable
fun MessagesContent(
    state: MessagesUiState,
    rows: List<MessageListItem>,
    onShowIndex: (Int) -> Unit,
    refreshState: LoadState,
    appendLoading: Boolean,
    snackbar: SnackbarHostState,
    onQuick: (QuickChip) -> Unit,
    onRemoveFilter: (ActiveFilter) -> Unit,
    onSearch: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onClickRow: (MessageListItem) -> Unit,
    onLongClickRow: (MessageListItem) -> Unit,
    onPinRow: (MessageListItem) -> Unit,
    onToggleReviewed: (MessageListItem) -> Unit,
    onSwipeLeft: (MessageListItem) -> Unit,
    onClearFilters: () -> Unit,
    onRetry: () -> Unit,
    onClearSelection: () -> Unit,
    onMarkReviewed: () -> Unit,
    onMarkUnreviewed: () -> Unit,
    onStar: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit,
    onExportFilter: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onInvertSelection: () -> Unit = {},
    /** "Select" of the menu. */
    onStartSelection: () -> Unit = {},
    /** "Mark all reviewed" of the menu. */
    onMarkAllReviewed: () -> Unit = {},
    focusSearch: Boolean = false,
    onSearchFocused: () -> Unit = {},
    onClosePane: () -> Unit = {},
    held: List<MessageListItem> = emptyList(),
    onShowHeldIndex: (Int) -> Unit = {},
    onRelease: (MessageListItem) -> Unit = {},
    onBlockHeld: (MessageListItem) -> Unit = {},
    detailPane: @Composable (messageId: Long, onClose: () -> Unit) -> Unit,
) {
    val selecting = state.selecting
    val heldRows = HeldRows(held, onShowHeldIndex, onRelease, onBlockHeld)
    val selection =
        SelectionCallbacks(
            onMarkReviewed = onMarkReviewed,
            onMarkUnreviewed = onMarkUnreviewed,
            onStar = onStar,
            onExport = onExport,
            onDelete = onDelete,
            onSelectAll = onSelectAll,
            onInvert = onInvertSelection,
            onClear = onClearSelection,
        )
    val header =
        HeaderCallbacks(
            onSearch = onSearch,
            onQuick = onQuick,
            onRemoveFilter = onRemoveFilter,
            onClearFilters = onClearFilters,
            onExportFilter = onExportFilter,
            onStartSelection = onStartSelection,
            onMarkAllReviewed = onMarkAllReviewed,
            onSearchFocused = onSearchFocused,
        )
    // The list of one pane or of the list side of two panes. Only the tap on a row and the marked row differ.
    val feed: @Composable (onClick: (MessageListItem) -> Unit, pinnedId: Long?) -> Unit = { onClick, pinnedId ->
        Feed(
            state = state,
            rows = rows,
            onShowIndex = onShowIndex,
            refreshState = refreshState,
            appendLoading = appendLoading,
            callbacks = RowCallbacks(onClick, onLongClickRow, onLongClickRow, onToggleReviewed, onSwipeLeft),
            header = header,
            onRetry = onRetry,
            onOpenFilters = onOpenFilters,
            selection = selection,
            pinnedId = pinnedId,
            focusSearch = focusSearch,
            heldRows = heldRows,
            // The button hides while a snackbar shows, so it never covers the Undo action of the snackbar.
            showFilterButton = snackbar.currentSnackbarData == null,
        )
    }
    Scaffold(
        containerColor = NjTheme.roles.bg,
        // Above the floating bar, like every other snackbar of the shell.
        snackbarHost = { NjSnackbarHost(snackbar, Modifier.padding(bottom = LocalNjBottomInset.current)) },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            // The branch is chosen on width alone: the old `selectedRowId != null` guard was never true because the
            // only row clicks that set it were inside the same branch.
            val twoPane = maxWidth >= 840.dp
            if (twoPane) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(0.38f)) { feed(onPinRow, state.selectedRowId) }
                    Box(Modifier.weight(0.62f)) {
                        val pinned = state.selectedRowId
                        if (pinned != null) {
                            // System Back closes the pane first; the selection mode has its own BackHandler.
                            BackHandler(enabled = !selecting) { onClosePane() }
                            detailPane(pinned, onClosePane)
                        } else {
                            NjEmptyState(
                                title = stringResource(R.string.msgs_detail_empty_title),
                                spoken = stringResource(R.string.msgs_detail_empty_body),
                            )
                        }
                    }
                }
            } else {
                feed(onClickRow, null)
            }
        }
    }
}

// ------------------------------------------------------------------ the part above the list

/**
 * The part above the list. It does not scroll, so the search, the chips and the count stay in view. While the user
 * selects, the selection bar and the select-all line replace it.
 */
@Composable
private fun FeedHeader(
    state: MessagesUiState,
    header: HeaderCallbacks,
    selection: SelectionCallbacks,
    focusSearch: Boolean,
) {
    Column(Modifier.fillMaxWidth().background(NjTheme.roles.bg)) {
        if (state.selecting) {
            NjCollapsedTitle(
                title = pluralStringResource(R.plurals.msgs_selected, state.selection.size, state.selection.size),
                collapsed = true,
                onBack = selection.onClear,
                // A close icon ends the selection. A back arrow means "go to the previous screen".
                backIcon = NjIcons.Close,
                backLabel = stringResource(R.string.trusted_clear),
                actions = { SelectionActions(selection) },
            )
            SelectAllRow(state.selection.size, state.total, selection)
        } else {
            SearchBar(state.query, header, focusSearch)
            when (val chips = remember(state.spec) { chipRowOf(state.spec) }) {
                is ChipRow.Quick -> QuickChips(chips.selected, state.counts, header.onQuick)
                is ChipRow.Active -> ActiveChips(chips.filters, state.spec, header.onRemoveFilter)
                ChipRow.None -> Unit
            }
            countSummaryOf(state.spec, state.total, state.counts.all)?.let { summary ->
                CountLineRow(summary, canClear = hasFilters(state.spec), onClearFilters = header.onClearFilters)
            }
        }
    }
}

/**
 * The search bar: the field, and the menu with the actions of the list at its end. While the field has the focus or
 * a text, a back arrow at its start closes the search. [focusSearch] asks for the focus one time (the search button
 * of Home).
 */
@Composable
private fun SearchBar(
    query: String,
    header: HeaderCallbacks,
    focusSearch: Boolean,
) {
    val focusManager = LocalFocusManager.current
    val searchFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val active = focused || query.isNotEmpty()
    val close = {
        header.onSearch("")
        focusManager.clearFocus()
    }
    // System Back closes the search before it leaves the screen.
    BackHandler(enabled = active, onBack = close)
    NjSearchField(
        value = query,
        onValueChange = header.onSearch,
        placeholder = stringResource(R.string.ml_search_bar),
        modifier =
            Modifier
                .padding(horizontal = NjSpacing.m)
                .padding(top = NjSpacing.s, bottom = NjSpacing.xs)
                .focusRequester(searchFocus)
                .onFocusChanged { focused = it.isFocused },
        leading =
            if (active) {
                {
                    IconButton(onClick = close) {
                        Icon(NjIcons.Back, contentDescription = stringResource(R.string.ml_search_close))
                    }
                }
            } else {
                null
            },
        trailing = { ListMenu(header) },
    )
    if (focusSearch) {
        // Opened from the Home search button. The field is on screen now, so it can take the focus.
        LaunchedEffect(Unit) {
            runCatching { searchFocus.requestFocus() }
            header.onSearchFocused()
        }
    }
}

/** The menu of the search bar: the actions on the whole list. Each item closes the menu, then runs. */
@Composable
private fun ListMenu(header: HeaderCallbacks) {
    NjOverflowMenu(contentDescription = stringResource(R.string.action_more)) { close -> ListMenuItems(header, close) }
}

/** The items of [ListMenu]. [close] closes the menu. */
@Composable
private fun ListMenuItems(
    header: HeaderCallbacks,
    close: () -> Unit,
) {
    NjMenuItem(
        text = stringResource(R.string.msgs_export),
        icon = NjLineIcons.Export,
        onClick = {
            close()
            header.onExportFilter()
        },
    )
    NjMenuItem(
        text = stringResource(R.string.ml_menu_select),
        icon = NjLineIcons.SelectAll,
        onClick = {
            close()
            header.onStartSelection()
        },
    )
    NjMenuItem(
        text = stringResource(R.string.ml_menu_mark_all),
        icon = NjLineIcons.Reviewed,
        onClick = {
            close()
            header.onMarkAllReviewed()
        },
    )
}

/** The quick chips with their counts. One is always selected; a tap replaces the filter with that chip. */
@Composable
private fun QuickChips(
    selected: QuickChip,
    counts: QuickCounts,
    onQuick: (QuickChip) -> Unit,
) {
    val group = stringResource(R.string.ml_quick_chips_cd)
    ChipScroller(Modifier.selectableGroup().semantics { contentDescription = group }) {
        QuickChip.entries.forEach { chip ->
            val label = stringResource(quickLabel(chip))
            val count = quickCount(chip, counts)
            FilterChipItem(
                label = label,
                selected = chip == selected,
                kind = ChipKind.CHOICE,
                onClick = { onQuick(chip) },
                count = count?.toString(),
                spoken =
                    if (count != null) {
                        stringResource(R.string.ml_quick_count_cd, label, pluralStringResource(R.plurals.msgs_count, count, count))
                    } else {
                        null
                    },
            )
        }
    }
}

private fun quickLabel(chip: QuickChip): Int =
    when (chip) {
        QuickChip.ALL -> R.string.msgs_chip_all
        QuickChip.THREATS -> R.string.ml_quick_threats
        QuickChip.ON_HOLD -> R.string.outcome_on_hold
        QuickChip.BLOCKED -> R.string.outcome_blocked
        QuickChip.REPORTS -> R.string.ml_quick_reports
    }

/** The count on [chip]; null for "Reports" (it has no count) and while a count is not known. */
private fun quickCount(
    chip: QuickChip,
    counts: QuickCounts,
): Int? =
    when (chip) {
        QuickChip.ALL -> counts.all
        QuickChip.THREATS -> counts.threats
        QuickChip.ON_HOLD -> counts.onHold
        QuickChip.BLOCKED -> counts.blocked
        QuickChip.REPORTS -> null
    }

/** One chip for each condition of the filter. A tap on a chip removes its condition. */
@Composable
private fun ActiveChips(
    filters: List<ActiveFilter>,
    spec: FilterSpec,
    onRemove: (ActiveFilter) -> Unit,
) {
    val calendar = rememberFeedCalendar()
    val group = stringResource(R.string.ml_chips_cd)
    val remove = stringResource(R.string.msgs_remove_filter)
    ChipScroller(Modifier.semantics { contentDescription = group }) {
        filters.forEach { filter ->
            key(filter.key) {
                FilterChipItem(
                    label = activeFilterLabel(filter, spec, calendar),
                    selected = true,
                    kind = ChipKind.REMOVE,
                    onClick = { onRemove(filter) },
                    actionLabel = remove,
                )
            }
        }
    }
}

/** One line of chips that scrolls sideways when the chips are wider than the screen. */
@Composable
private fun ChipScroller(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = NjSpacing.m),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

/** "2 of 7 messages · Clear", or "3 results" for a search. "Clear" shows only while the filter has a condition. */
@Composable
private fun CountLineRow(
    summary: CountSummary,
    canClear: Boolean,
    onClearFilters: () -> Unit,
) {
    val text =
        when (summary) {
            is CountSummary.Filtered -> pluralStringResource(R.plurals.ml_of_count, summary.all, summary.shown, summary.all)
            is CountSummary.Results -> pluralStringResource(R.plurals.ml_results, summary.shown, summary.shown)
        }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = NjSpacing.m + NjSpacing.xs, end = NjSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NjCaption(text = text, modifier = Modifier.weight(1f, fill = false).padding(vertical = NjSpacing.s))
        if (canClear) {
            Text(
                text = "·",
                style = MaterialTheme.typography.bodySmall,
                color = NjTheme.roles.mu,
                modifier = Modifier.padding(start = NjSpacing.s).clearAndSetSemantics {},
            )
            TextButton(onClick = onClearFilters) {
                Text(stringResource(R.string.msgs_filters_clear), color = NjTheme.roles.acc)
            }
        }
    }
}

/**
 * The Filter button above the floating bar, at the end side. The badge is the number of conditions of the filter,
 * and the spoken text says it.
 */
@Composable
private fun FilterButton(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val label = stringResource(R.string.ml_fab_filter)
    val description =
        if (count > 0) "$label, ${pluralStringResource(R.plurals.filter_active_count, count, count)}" else label
    Row(
        modifier =
            modifier
                .clip(NjShape.pill)
                .background(roles.acc)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description }
                .heightIn(min = FabHeight)
                .padding(horizontal = NjSpacing.m + NjSpacing.xs, vertical = NjSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        Icon(NjIcons.Tune, contentDescription = null, tint = roles.onAcc, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = roles.onAcc,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (count > 0) {
            Box(
                modifier = Modifier.sizeIn(minWidth = 22.dp, minHeight = 22.dp).clip(CircleShape).background(roles.onAcc),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = count.toString(),
                    style = NjType.mono,
                    color = roles.acc,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp).clearAndSetSemantics {},
                )
            }
        }
    }
}

// ------------------------------------------------------------------ the list

/**
 * The feed when it shows no rows, or when the load failed: shimmer while loading, the error with Retry, no match for
 * the filter, or the empty inbox. Out of [Feed] to keep its complexity under the detekt limit.
 */
private fun LazyListScope.feedStateItems(
    refreshState: LoadState,
    spec: FilterSpec,
    onRetry: () -> Unit,
    onClearFilters: () -> Unit,
    onClearSearch: () -> Unit,
) {
    when (refreshState) {
        is LoadState.Loading -> {
            repeat(SHIMMER_ROWS) { index ->
                item(key = "shimmer-$index", contentType = "shimmer") {
                    NjShimmerCard(Modifier.padding(horizontal = NjSpacing.m, vertical = NjSpacing.xs))
                }
            }
        }

        is LoadState.Error -> {
            item(key = "load-failed", contentType = "state") { FeedErrorState(onRetry) }
        }

        else -> {
            // One empty state per filter: it names what the filter shows and gives the next action.
            val kind = feedEmptyKindOf(spec)
            item(key = "empty-$kind", contentType = "state") {
                FeedEmptyState(kind, onClearFilters = onClearFilters, onClearSearch = onClearSearch)
            }
        }
    }
}

/** Shimmer cards while the first page loads. */
private const val SHIMMER_ROWS = 6

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Feed(
    state: MessagesUiState,
    rows: List<MessageListItem>,
    onShowIndex: (Int) -> Unit,
    refreshState: LoadState,
    appendLoading: Boolean,
    callbacks: RowCallbacks,
    header: HeaderCallbacks,
    onRetry: () -> Unit,
    onOpenFilters: () -> Unit,
    selection: SelectionCallbacks,
    pinnedId: Long?,
    focusSearch: Boolean,
    heldRows: HeldRows,
    showFilterButton: Boolean,
) {
    val listState = rememberLazyListState()
    val selecting = state.selecting
    val prefs = LocalNjMotionPrefs.current
    val motion = currentNjMotion()
    val animate = prefs.listAnimations && motion.enabled
    // Keys of the items that already ran their enter animation, so an item that scrolls back in does not run it again.
    val seen = remember { HashSet<String>() }
    // In the unfiltered view the held rows move to "Waiting for you"; the day groups leave them out.
    val waiting = showsWaitingSection(state.spec, state.quarantineCount) && heldRows.rows.isNotEmpty()
    // The time zone and "today" come from the composition, not from the device: a preview gives a fixed time. The
    // zone is a key of the day groups, and "today" is state that changes at midnight, so no header stays on an old day.
    val zone = LocalNjTime.current.zone
    val today = rememberNjToday()
    val entries = remember(rows, waiting, zone) { buildFeedEntries(rows, zone, skip = { row -> waiting && isHeld(row) }) }
    val display = NumberDisplay.forSetting(state.maskNumbers)
    val clickLabels =
        RowClickLabels(
            open = stringResource(R.string.msgs_open),
            select = stringResource(R.string.msgs_select),
            selectedState = stringResource(R.string.select_selected),
            notSelectedState = stringResource(R.string.select_not_selected),
        )
    // The space under the floating bar of the shell. It is 0 beside the navigation rail and above the keyboard.
    val barInset = LocalNjBottomInset.current
    // The Filter button is not there while the user selects: the selection has its own actions.
    val filterButton = !selecting && showFilterButton
    // The last row, the empty state and the load mark end above the floating bar and above the Filter button.
    val listEnd = NjSpacing.l + barInset + if (selecting) 0.dp else FabHeight + FabGap

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            FeedHeader(state, header, selection, focusSearch)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = listEnd),
            ) {
                if (waiting) {
                    waitingItems(
                        count = state.quarantineCount,
                        held = heldRows,
                        state = state,
                        display = display,
                        haptics = prefs.haptics,
                        clickLabels = clickLabels,
                        callbacks = callbacks,
                    )
                }
                when {
                    rows.isEmpty() || refreshState is LoadState.Error -> {
                        feedStateItems(
                            refreshState = refreshState,
                            spec = state.spec,
                            onRetry = onRetry,
                            onClearFilters = header.onClearFilters,
                            onClearSearch = { header.onSearch("") },
                        )
                    }

                    else -> {
                        entries.forEachIndexed { index, entry ->
                            when (entry) {
                                is FeedEntry.Day -> {
                                    stickyHeader(key = entry.key, contentType = "day") { DayHeader(entry.day, today) }
                                }

                                is FeedEntry.Message -> {
                                    item(key = entry.key, contentType = "message") {
                                        onShowIndex(entry.sourceIndex)
                                        val row = entry.row
                                        // Only the first items of the list stagger; later items enter with no delay.
                                        val enterIndex = if (index < NjMotion.STAGGER_MAX_ITEMS) index else 0
                                        val placement = Modifier.feedPlacement(this, animate)
                                        FeedRow(
                                            entry = entry,
                                            position = groupPosition(entries, index),
                                            query = state.spec.search,
                                            selecting = selecting,
                                            selected = row.id in state.selection,
                                            current = row.id == pinnedId,
                                            display = display,
                                            haptics = prefs.haptics,
                                            // No swipe in selection mode; a sent message or a delivery report has no
                                            // "Block" and no review action.
                                            swipeEnabled = canSwipe(row, selecting),
                                            clickLabels = clickLabels,
                                            onOpenReport = { report -> callbacks.openReport(report, selecting) },
                                            onClick = { callbacks.click(row, selecting) },
                                            onLongClick = { callbacks.longClick(row, selecting) },
                                            onToggleReviewed = { callbacks.onToggleReviewed(row) },
                                            onSwipeLeft = { callbacks.onSwipeLeft(row) },
                                            heldActions = heldActions(row, selecting, heldRows),
                                            modifier = placement.enterAnimation(entry.key, enterIndex, seen, animate, motion),
                                        )
                                    }
                                }
                            }
                        }
                        if (appendLoading) {
                            item(key = "append", contentType = "append") {
                                Box(Modifier.fillMaxWidth().padding(NjSpacing.m), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (filterButton) {
            FilterButton(
                count = state.activeFilterCount,
                onClick = onOpenFilters,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = NjSpacing.m, bottom = barInset + FabGap),
            )
        }
    }
}

/** The item placement animation of a feed row, or none when list animations are off. */
private fun Modifier.feedPlacement(
    scope: LazyItemScope,
    animate: Boolean,
): Modifier =
    with(scope) {
        if (animate) {
            this@feedPlacement.animateItem()
        } else {
            this@feedPlacement.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)
        }
    }

/**
 * Fade in and move up (redesign 7.4: [NjMotion.listEnterOffset], 450 ms, overshoot easing) with a stagger by [index].
 * It runs once for a [key] that is not in [seen]. With [enabled] false the item shows at once. Not `@Composable` (lint
 * ComposableModifierFactory): the state lives in [composed].
 */
private fun Modifier.enterAnimation(
    key: String,
    index: Int,
    seen: MutableSet<String>,
    enabled: Boolean,
    motion: NjMotion,
): Modifier =
    composed {
        val progress = remember(key) { Animatable(if (enabled && key !in seen) 0f else 1f) }
        LaunchedEffect(key) {
            seen.add(key)
            if (progress.value < 1f) progress.animateTo(1f, motion.listEnterSpec(index))
        }
        val offsetPx = with(LocalDensity.current) { motion.listEnterOffset.toPx() }
        Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * offsetPx
        }
    }

/**
 * The day header. It sticks to the top while the rows of its day scroll under it. [today] is the local date of this
 * moment from the caller ([rememberNjToday]): "Today" and "Yesterday" follow it, also across midnight.
 */
@Composable
private fun DayHeader(
    day: LocalDate,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val label =
        when (day) {
            today -> {
                stringResource(R.string.msg_group_today)
            }

            today.minusDays(1) -> {
                stringResource(R.string.msg_group_yesterday)
            }

            // "Thu 10 Dec". A day of another year shows its year.
            else -> {
                val pattern = if (day.year == today.year) "EEE d MMM" else "EEE d MMM yyyy"
                remember(day, pattern, locale) { DateTimeFormatter.ofPattern(pattern, locale).format(day) }
            }
        }
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = NjTheme.roles.tx,
        modifier =
            modifier
                .fillMaxWidth()
                .background(NjTheme.roles.bg)
                .padding(start = NjSpacing.m + NjSpacing.xs, end = NjSpacing.m, top = NjSpacing.m, bottom = NjSpacing.s)
                .semantics { heading() },
    )
}

// ------------------------------------------------------------------ previews

private const val PREVIEW_DAY_MINUTES = 24L * 60

/** Synthetic rows for the previews, [minutesAgo] before the fixed [nowMs]. The number is not real. */
private fun previewRow(
    id: Long,
    nowMs: Long,
    minutesAgo: Long,
    classId: ClassId,
    title: String,
    severity: Severity = Severity.INFO,
    quarantined: Boolean = false,
    fate: Fate = Fate.SYSTEM,
) = MessageListItem(
    id = id,
    eventId = "preview-$id",
    receivedAtWall = nowMs - minutesAgo * 60_000,
    classId = classId,
    severity = severity,
    title = title,
    originator = "+15550104821",
    textPreview = "",
    fate = fate,
    verdict = Verdict.ALLOW,
    isQuarantined = quarantined,
    isReviewed = false,
    isStarred = false,
    direction = Direction.IN,
    subId = 1,
    slot = 0,
    partsHave = 1,
    partsTotal = 1,
    consumerPackage = null,
    consumerPackageLabel = null,
    isReplay = false,
    deliveryStatus = null,
    relatedMessageId = null,
)

/**
 * The preview rows, counted back from [nowMs]. The default is the fixed time of the previews, so the rows, their
 * clock times and their day groups are the same in every render. Show them with the same "now"
 * (the `time` of [MessagesPreviewContent], by default [NjPreviewTime]).
 */
internal fun previewRows(nowMs: Long = NJ_PREVIEW_NOW_MS): List<MessageListItem> =
    listOf(
        // Messages from the network with the actions of the Recommended preset: it holds a phone unlock message,
        // notifies about a silent SMS and blocks a malformed WAP push, a silent location request and a settings push.
        previewRow(
            1,
            nowMs,
            5,
            ClassId.ME_DEPERSO,
            "Phone unlock message (de-personalization)",
            Severity.HIGH,
            quarantined = true,
            fate = Fate.QUARANTINED,
        ),
        previewRow(
            2,
            nowMs,
            12,
            ClassId.WAP_UNREADABLE,
            "Malformed WAP push: WSP header length is wrong",
            Severity.HIGH,
            fate = Fate.BLOCKED,
        ),
        previewRow(3, nowMs, 20, ClassId.SILENT, "Silent SMS (Type 0)", Severity.SUSPICIOUS),
        previewRow(4, nowMs, 40, ClassId.WAP_SUPL, "Silent location request", Severity.SUSPICIOUS, fate = Fate.BLOCKED),
        previewRow(5, nowMs, 50, ClassId.WAP_MMS, "MMS notification"),
        previewRow(
            6,
            nowMs,
            PREVIEW_DAY_MINUTES + 30,
            ClassId.WAP_CP,
            "Settings push (APN or proxy)",
            Severity.SUSPICIOUS,
            fate = Fate.BLOCKED,
        ),
    )

/** The counts of the quick chips for the fixed rows [rows], as the database counts them for the real screen. */
internal fun quickCountsOf(rows: List<MessageListItem>): QuickCounts =
    QuickCounts(
        all = rows.size,
        threats = rows.count { it.severity == Severity.SUSPICIOUS || it.severity == Severity.HIGH },
        onHold = rows.count(::isHeld),
        blocked = rows.count { it.fate in outcomeFates(RowFate.BLOCKED) },
    )

/**
 * The stateless Messages screen with fixed rows, for previews and screenshot tests. "Now" and the time zone are fixed
 * too ([time], a fixed instant and zone), so "Today", "Yesterday" and the clock times do not change from one render
 * to the next. The rows must be counted back from the "now" of [time] ([previewRows]).
 *
 * [rows] are the rows that [spec] shows, and [allRows] the rows of the list with no filter: the quick chips and the
 * count line count them. [selectionMode] is the state after "Select" of the menu. [bottomInset] is the height of the
 * floating bar of the shell; the default is the screen with no bar.
 */
@Composable
internal fun MessagesPreviewContent(
    rows: List<MessageListItem>,
    selection: Set<Long> = emptySet(),
    spec: FilterSpec = FilterSpec(),
    refreshState: LoadState = LoadState.NotLoading(false),
    time: NjTimeSource = NjPreviewTime,
    allRows: List<MessageListItem> = rows,
    selectionMode: Boolean = false,
    bottomInset: Dp = 0.dp,
) {
    CompositionLocalProvider(LocalNjTime provides time, LocalNjBottomInset provides bottomInset) {
        MessagesContent(
            state =
                MessagesUiState(
                    spec = spec,
                    query = spec.search.orEmpty(),
                    total = rows.size,
                    quarantineCount = allRows.count(::isHeld),
                    selection = selection,
                    selectionMode = selectionMode,
                    activeFilterCount = filterBadgeCount(spec),
                    // The counts are not known before the first load ends.
                    counts = if (refreshState is LoadState.NotLoading) quickCountsOf(allRows) else QuickCounts(),
                ),
            rows = rows,
            held = allRows.filter(::isHeld),
            onShowIndex = {},
            refreshState = refreshState,
            appendLoading = false,
            snackbar = SnackbarHostState(),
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
}

/**
 * The items of the menu of the search bar on the menu colour, for a preview and a screenshot test. The real menu is a
 * window at the menu button.
 */
@Composable
internal fun ListMenuPreviewContent() {
    val none = {}
    val header = HeaderCallbacks({}, {}, {}, none, none, none, none, none)
    Column(Modifier.widthIn(min = MenuPreviewWidth).clip(NjShape.listTile).background(NjTheme.roles.s3)) {
        ListMenuItems(header, close = none)
    }
}

private val MenuPreviewWidth = 224.dp

/** The calendar of a preview: the day and the zone of [time], with the week of the United States (Sunday first). */
internal fun previewCalendar(time: NjTimeSource = NjPreviewTime): FeedCalendar = FeedCalendar.of(time.clock.now(), time.zone, Locale.US)

@Preview(name = "messages dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MessagesDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { MessagesPreviewContent(previewRows()) }
}

@Preview(name = "messages light")
@Composable
private fun MessagesLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { MessagesPreviewContent(previewRows()) }
}

@Preview(name = "messages selecting dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MessagesSelectingPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { MessagesPreviewContent(previewRows(), selection = setOf(1L, 3L)) }
}

@Preview(name = "messages empty")
@Composable
private fun MessagesEmptyPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { MessagesPreviewContent(emptyList()) }
}
