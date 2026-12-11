package dev.nightjar.app.feature.home

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.feature.health.SelfTestSheet
import dev.nightjar.app.feature.health.SelfTestViewModel
import dev.nightjar.app.feature.messages.FilterScreen
import dev.nightjar.app.feature.rules.showLatestSnackbar
import dev.nightjar.app.ui.components.LocalNjBottomInset
import dev.nightjar.app.ui.components.NjCollapsedTitle
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjMenuDivider
import dev.nightjar.app.ui.components.NjMenuItem
import dev.nightjar.app.ui.components.NjMenuSwitchItem
import dev.nightjar.app.ui.components.NjOverflowMenu
import dev.nightjar.app.ui.components.NjSnackbarHost
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.NjTopBarIconButton
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.components.rememberNjTitleCollapsed
import dev.nightjar.app.ui.theme.LocalNjMotionPrefs
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import java.time.LocalDate

@Composable
fun HomeScreen(
    onOpenMessage: (Long) -> Unit,
    onOpenHealth: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenBlindSpots: () -> Unit,
    onOpenRule: (Long) -> Unit = onOpenMessage,
    onSearchMessages: () -> Unit = onOpenMessages,
    onOpenProtection: () -> Unit = onOpenHealth,
    viewModel: HomeViewModel = hiltViewModel(),
    selfTestViewModel: SelfTestViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selfTest by selfTestViewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    // The filter button opens the filter sheet of Messages over Home. "Apply" then opens Messages.
    var showFilter by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    // The texts are read when an event comes, so a change of language while Home is open shows the new text.
    val texts by rememberUpdatedState(
        HomeTexts(
            safeOn = stringResource(R.string.snk_11),
            safeOff = stringResource(R.string.snk_11_off),
            undo = stringResource(R.string.action_undo),
            released = stringResource(R.string.detail_released),
        ),
    )
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        // A self-test run on Protection status changes the self-test line of the card.
        selfTestViewModel.reloadLastRun()
        onPauseOrDispose { }
    }
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                HomeEvent.Released -> {
                    scope.showLatestSnackbar(snackbar, texts.released)
                }

                // The text is read when the event comes, so it has the language of this moment.
                is HomeEvent.ReleaseFailed -> {
                    scope.showLatestSnackbar(snackbar, resources.getString(event.text))
                }

                is HomeEvent.SafeModeChanged -> {
                    scope.showLatestSnackbar(
                        snackbar = snackbar,
                        message = if (event.enabled) texts.safeOn else texts.safeOff,
                        actionLabel = if (event.undoable) texts.undo else null,
                        duration = SnackbarDuration.Long,
                    ) { viewModel.onAction(HomeAction.UndoSafeMode(!event.enabled)) }
                }
            }
        }
    }
    HomeContent(
        state = state,
        // The rows are ranked by the query: on hold first, then by severity, then the newest.
        attentionCount = state.attention?.rows?.size ?: 0,
        attentionAt = { index -> state.attention?.rows?.getOrNull(index) },
        snackbar = snackbar,
        onRefresh = { viewModel.onAction(HomeAction.Refresh) },
        onOpenHealth = onOpenHealth,
        onOpenProtection = onOpenProtection,
        onRunSelfTest = selfTestViewModel::open,
        // The setup screen shows the manual steps when no manager app opens. Protection status has them as "How to fix".
        onOpenFramework = { if (!openFrameworkManager(context)) onOpenHealth() },
        onSeeAll = {
            viewModel.openAttention()
            onOpenMessages()
        },
        onOpenMessage = onOpenMessage,
        // One path for every drill-down of the charts: a day, an outcome and a class row each open Messages with
        // a filter that keeps the chart range.
        onOpenFilter = { filter ->
            viewModel.openFilter(filter)
            onOpenMessages()
        },
        onRelease = { row -> viewModel.onAction(HomeAction.Release(row.id)) },
        onBlockSimilar = { row -> onOpenRule(row.id) },
        onSetSafeMode = { enabled -> viewModel.onAction(HomeAction.SetSafeMode(enabled)) },
        onHelp = onOpenBlindSpots,
        onSearch = onSearchMessages,
        onOpenFilters = { showFilter = true },
        onRetry = { viewModel.onAction(HomeAction.Retry) },
    )
    if (showFilter) {
        FilterScreen(
            onDismiss = { showFilter = false },
            onApplied = {
                showFilter = false
                onOpenMessages()
            },
        )
    }
    SelfTestSheet(
        state = selfTest,
        onDismiss = selfTestViewModel::close,
        onToggle = selfTestViewModel::toggle,
        onSetAll = selfTestViewModel::setAllSelected,
        onStart = selfTestViewModel::start,
        onConfirm = selfTestViewModel::confirmStart,
        onDismissConfirm = selfTestViewModel::dismissConfirm,
        onCancel = selfTestViewModel::cancel,
        onRunAgain = selfTestViewModel::open,
        onCloseReport = selfTestViewModel::dismissReport,
        onDismissError = selfTestViewModel::dismissError,
    )
}

/** The snackbar texts of Home, read through `rememberUpdatedState` when an event comes. */
private data class HomeTexts(
    val safeOn: String,
    val safeOff: String,
    val undo: String,
    val released: String,
)

/**
 * Home, from the top: the title bar, the status header with its proof lines, "Needs attention" (ranked, held first),
 * then the message charts of the last 7 or 30 days: the outcome chart, the classes and the SIM cards, and one limit
 * line. Loading, a database error and "no message stored" each have their own block with a next action.
 *
 * Each section is one lazy item with a stable key and a content type. The list ends above the floating bar
 * ([LocalNjBottomInset]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(
    state: HomeUiState,
    attentionCount: Int,
    attentionAt: (Int) -> MessageListItem?,
    snackbar: SnackbarHostState,
    onRefresh: () -> Unit,
    onOpenHealth: () -> Unit,
    onRunSelfTest: () -> Unit,
    onSeeAll: () -> Unit,
    onOpenMessage: (Long) -> Unit,
    /** Opens Messages with a filter: a chart day, an outcome, or a class row within the chart range. */
    onOpenFilter: (FilterSpec) -> Unit,
    onRelease: (MessageListItem) -> Unit,
    onBlockSimilar: (MessageListItem) -> Unit,
    onSetSafeMode: (Boolean) -> Unit,
    onHelp: () -> Unit,
    onSearch: () -> Unit = {},
    onOpenFilters: () -> Unit = {},
    /** Opens the Protection tab (the Blocking switch). */
    onOpenProtection: () -> Unit = onOpenHealth,
    /** The fix button of the state NOT_ACTIVE: opens the Vector or LSPosed manager app. */
    onOpenFramework: () -> Unit = {},
    /** Kept for callers that pass their own keys. The attention rows are keyed by the row id. */
    @Suppress("UNUSED_PARAMETER") attentionKey: (Int) -> Any = { index -> "attention-slot-$index" },
    /** "Try again" of the error state. */
    onRetry: () -> Unit = onRefresh,
) {
    var confirmSafeModeOn by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val collapsed by rememberNjTitleCollapsed(listState)
    val locale = LocalConfiguration.current.locales[0]
    val gutter = Modifier.padding(horizontal = NjSpacing.m)
    val title = stringResource(R.string.app_name)
    val prefs = LocalNjMotionPrefs.current
    val haptic = LocalHapticFeedback.current
    // A short tick when a quick action runs, only when "Haptic feedback" is on.
    val tick = { if (prefs.haptics) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    // "Today" of the ViewModel window: date texts move to the new day at midnight with the counts.
    val today = windowToday(state.days)
    // At most three rows, already ranked by the caller.
    val attentionRows = (0 until minOf(attentionCount, ATTENTION_LIMIT)).mapNotNull(attentionAt)
    val attentionTotal = maxOf(state.attention?.total ?: attentionCount, attentionRows.size)
    val stats = remember(state.stats, state.days, state.week, state.byType, state.range) { state.effectiveStats() }
    val classTitles = remember(state.byType) { state.byType.associate { it.classId to it.title } }
    // Both ranges end with today, so the last day of the range is today.
    val simCards = remember(state.simSlots, state.simActivity) { state.simCards() }
    val proof = statusProof(state.status, state.firewallAvailable)
    val menu: @Composable () -> Unit = {
        // Search and menu, each drawn once and the same size. The menu keeps the message filter, protection
        // status, safe mode and help.
        NjTopBarIconButton(icon = NjIcons.Search, contentDescription = stringResource(R.string.home_search_messages), onClick = onSearch)
        HomeMenu(
            safeModeOn = state.safeModeOn,
            onOpenFilters = onOpenFilters,
            onRunSelfTest = onRunSelfTest,
            onOpenHealth = onOpenHealth,
            onHelp = onHelp,
            onToggleSafeMode = {
                // Before turning on; turning off is immediate and offers Undo.
                if (state.safeModeOn) onSetSafeMode(false) else confirmSafeModeOn = true
            },
        )
    }
    // "Needs attention" as lazy items. With counts on screen it stands below the tiles; in the loading and error
    // states it stands above the state block.
    val attentionItems: LazyListScope.() -> Unit = {
        if (attentionRows.isNotEmpty()) {
            item(key = "attention-header", contentType = "header") {
                HomeSectionLabel(
                    title = stringResource(R.string.home_needs_attention),
                    modifier = gutter.njEnter(4),
                    trailing = { NjTextButton(text = stringResource(R.string.hp_attention_all, attentionTotal), onClick = onSeeAll) },
                )
            }
            item(key = "attention", contentType = "attention") {
                AttentionGroup(
                    rows = attentionRows,
                    today = today,
                    maskNumbers = state.maskNumbers,
                    onOpen = { row -> onOpenMessage(row.id) },
                    onRelease = { row ->
                        tick()
                        onRelease(row)
                    },
                    onBlockSimilar = { row ->
                        tick()
                        onBlockSimilar(row)
                    },
                    modifier = gutter.njEnter(3),
                )
            }
        }
    }
    Box(Modifier.fillMaxSize().background(NjTheme.roles.bg)) {
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                // No status bar inset here: the shell Scaffold already pads its content below the status bar.
                // `WindowInsets.statusBars.asPaddingValues()` does not see that consumption and doubled the top space.
                contentPadding =
                    PaddingValues(
                        top = NjSpacing.s,
                        bottom = LocalNjBottomInset.current + NjSpacing.l,
                    ),
                verticalArrangement = Arrangement.spacedBy(NjSpacing.s + NjSpacing.xs),
            ) {
                item(key = "title", contentType = "title") {
                    HomeTitleBar(title = title, state = state, modifier = Modifier.njEnter(0), actions = { menu() })
                }
                item(key = "status", contentType = "status") {
                    HomeStatusCard(
                        state = state,
                        // With the Blocking switch off, the card opens the Protection tab, where the switch is.
                        onViewStatus = if (state.status == HomeStatus.MONITOR_ONLY) onOpenProtection else onOpenHealth,
                        onAction = { action ->
                            when (action) {
                                HomeCardAction.OPEN_FRAMEWORK -> onOpenFramework()

                                // Off is immediate and offers Undo, as the switch in the menu.
                                HomeCardAction.TURN_OFF_SAFE_MODE -> onSetSafeMode(false)
                            }
                        },
                        modifier = gutter.njEnter(1),
                    )
                }
                if (simCards.isNotEmpty()) {
                    item(key = "sims", contentType = "sims") {
                        HomeSimCards(cards = simCards, today = today ?: LocalDate.now(), locale = locale, modifier = gutter.njEnter(2))
                    }
                }
                item(key = "protection", contentType = "row") {
                    HomeProtectionRow(state = state, onOpenProtection = onOpenProtection, modifier = gutter.njEnter(2))
                }
                if (!state.statusPending) {
                    item(key = "checks-header", contentType = "header") {
                        HomeSectionLabel(
                            title = stringResource(R.string.hp_checks),
                            aside = stringResource(R.string.hp_checks_live, liveChecks(proof), CHECK_COUNT),
                            modifier = gutter.njEnter(3),
                        )
                    }
                    item(key = "checks", contentType = "checks") {
                        HomeChecks(state = state, onOpenStatus = onOpenHealth, modifier = gutter.njEnter(3))
                    }
                }
                when {
                    state.loadError -> {
                        attentionItems()
                        item(key = "load_error", contentType = "state") { HomeErrorState(onRetry = onRetry, modifier = gutter) }
                    }

                    state.loading -> {
                        attentionItems()
                        item(key = "loading", contentType = "state") { HomeLoading(gutter) }
                    }

                    else -> {
                        attentionItems()
                        // The week always shows, also with zero messages: a zero is a value.
                        if (stats != null) {
                            item(key = "week-header", contentType = "header") {
                                HomeSectionLabel(
                                    title = stringResource(R.string.hp_week_title),
                                    modifier = gutter.njEnter(5),
                                    trailing = {
                                        NjTextButton(
                                            text = stringResource(R.string.hp_week_link),
                                            onClick = { onOpenFilter(rangeFilter(stats)) },
                                        )
                                    },
                                )
                            }
                            item(key = "week", contentType = "week") {
                                HomeWeekCells(stats = stats, locale = locale, onOpenFilter = onOpenFilter, modifier = gutter.njEnter(5))
                            }
                        }
                        item(key = "tiles", contentType = "tiles") {
                            HomeStatTiles(
                                totals = stats?.totals ?: OutcomeCounts.ZERO,
                                onOpen = { outcome ->
                                    if (stats != null) {
                                        onOpenFilter(if (outcome == null) rangeFilter(stats) else outcomeFilter(stats, outcome))
                                    }
                                },
                                modifier = gutter.njEnter(5),
                            )
                        }
                        if (stats != null) {
                            if (stats.classes.any { it.counts.total > 0 }) {
                                item(key = "classes-header", contentType = "header") {
                                    HomeSectionLabel(
                                        title = stringResource(R.string.hp_classes_title),
                                        aside = rangeLabel(stats.range),
                                        modifier = gutter.njEnter(6),
                                    )
                                }
                                item(key = "classes", contentType = "classes") {
                                    HomeClassRows(
                                        stats = stats,
                                        titles = classTitles,
                                        onOpenFilter = onOpenFilter,
                                        modifier = gutter.njEnter(6),
                                    )
                                }
                            }
                        }
                        // No message is stored and the module is live: a self-test is the next action.
                        if (!state.hasMessages && !state.statusPending && !isProvenFault(state.status)) {
                            item(key = "self-test", contentType = "action") {
                                NjTonalButton(
                                    text = stringResource(R.string.action_run_self_test),
                                    onClick = onRunSelfTest,
                                    modifier = gutter.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
        NjCollapsedTitle(
            title = title,
            collapsed = collapsed,
            // No status bar padding: the shell consumes safeDrawing, so the inset here is zero.
            modifier = Modifier.align(Alignment.TopStart),
            // The large title draws the buttons while it is in view. The small bar draws them only when the large
            // title has scrolled away, so the buttons never show twice.
            actions = { if (collapsed) menu() },
        )
        NjSnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalNjBottomInset.current),
        )
    }
    if (confirmSafeModeOn) {
        NjDialog(
            title = stringResource(R.string.dlg_12_title),
            text = stringResource(R.string.dlg_12_body),
            confirmText = stringResource(R.string.dlg_12_confirm),
            dismissText = stringResource(R.string.dlg_12_cancel),
            onDismiss = { confirmSafeModeOn = false },
            onConfirm = {
                confirmSafeModeOn = false
                onSetSafeMode(true)
            },
        )
    }
}

/**
 * The "more" button of the title bar with the menu (option A): run self-test, protection status, safe
 * mode as a switch row, a divider and help. [NjOverflowMenu] gives it the same look as every other top-right menu.
 */
@Composable
private fun HomeMenu(
    safeModeOn: Boolean,
    onRunSelfTest: () -> Unit,
    onOpenHealth: () -> Unit,
    onHelp: () -> Unit,
    onToggleSafeMode: () -> Unit,
    onOpenFilters: () -> Unit,
) {
    NjOverflowMenu(contentDescription = stringResource(R.string.home_more)) { close ->
        NjMenuItem(
            text = stringResource(R.string.hp_filter_messages),
            icon = NjIcons.Tune,
            onClick = {
                close()
                onOpenFilters()
            },
        )
        NjMenuItem(
            text = stringResource(R.string.action_run_self_test),
            icon = NjLineIcons.SelfTest,
            onClick = {
                close()
                onRunSelfTest()
            },
        )
        NjMenuItem(
            text = stringResource(R.string.home_open_health),
            icon = NjLineIcons.Status,
            onClick = {
                close()
                onOpenHealth()
            },
        )
        NjMenuSwitchItem(
            text = stringResource(R.string.home_safe_mode_toggle),
            supporting = stringResource(R.string.shell_safe_mode_supporting),
            icon = NjLineIcons.SafeMode,
            checked = safeModeOn,
            onClick = {
                close()
                onToggleSafeMode()
            },
        )
        NjMenuDivider()
        NjMenuItem(
            text = stringResource(R.string.home_help),
            icon = NjLineIcons.Info,
            onClick = {
                close()
                onHelp()
            },
        )
    }
}

/** Opens the first installed Vector or LSPosed manager app, as the setup screen does. False when none opens. */
private fun openFrameworkManager(context: Context): Boolean {
    val intent =
        FrameworkManagerPackages.firstNotNullOfOrNull { runCatching { context.packageManager.getLaunchIntentForPackage(it) }.getOrNull() }
            ?: return false
    return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}

/** The checks of Home: the module, the capture hooks and blocking. */
private const val CHECK_COUNT = 3

/** The manager apps of Vector and LSPosed: the same list as the setup screen (OnboardingScreen). */
private val FrameworkManagerPackages = listOf("org.lsposed.manager", "org.matrix.vector")
