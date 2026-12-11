package dev.nightjar.app.feature.health

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.domain.protection.ModuleInstallState
import dev.nightjar.app.feature.settings.moduleFailureText
import dev.nightjar.app.ui.components.LocalNjBottomInset
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjSectionLabel
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.mode.LocalIsResearcher
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme
import kotlinx.coroutines.launch

@Composable
fun HealthScreen(
    onBack: () -> Unit,
    onOpenBlindSpots: () -> Unit,
    onOpenLogs: () -> Unit,
    viewModel: HealthViewModel = hiltViewModel(),
    selfTestViewModel: SelfTestViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val selfTest by selfTestViewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val copied = stringResource(R.string.snk_13)
    val restarted = stringResource(R.string.settings_restart_done)
    val scope = rememberCoroutineScope()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                HealthEvent.PhoneRestarted -> {
                    snackbar.showSnackbar(restarted)
                }

                is HealthEvent.RestartFailed -> {
                    snackbar.showSnackbar(resources.getString(R.string.settings_restart_failed, moduleFailureText(resources, event.reason)))
                }
            }
        }
    }
    HealthContent(
        state = state,
        researcher = LocalIsResearcher,
        snackbar = snackbar,
        selfTest = selfTest,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onCopyFingerprint = {
            copy(context, state.buildFull)
            scope.launch { snackbar.showSnackbar(copied) }
        },
        onOpenBlindSpots = onOpenBlindSpots,
        onOpenLogs = onOpenLogs,
        onOpenSelfTest = selfTestViewModel::open,
        onCancelSelfTest = selfTestViewModel::cancel,
        onRestartPhone = viewModel::requestRestart,
    )
    if (state.confirmRestart) {
        NjDialog(
            title = stringResource(R.string.dlg_14_title),
            text = stringResource(R.string.dlg_14_body),
            confirmText = stringResource(R.string.dlg_14_confirm),
            dismissText = stringResource(R.string.dlg_14_cancel),
            destructive = true,
            confirmEnabled = !state.restarting,
            onDismiss = viewModel::dismissRestart,
            onConfirm = viewModel::confirmRestart,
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

/**
 * Protection status: the top bar, the status card, the checks as chips, the count tiles and the facts as value rows
 * in groups (module, hooks, phone), then the optional self-test, "Seen on network" and the links. A chip opens the
 * detail of its check; an open check also has a row under "To fix". The list ends above the floating bar
 * ([LocalNjBottomInset]). The sections enter one after the other ([njEnter]).
 *
 * While the first read runs, the screen shows only the status card ("Starting", [HealthStatusLogic]): no skeleton and
 * no check, because no check has a result at that time.
 */
@Composable
fun HealthContent(
    state: HealthUiState,
    researcher: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCopyFingerprint: () -> Unit,
    onOpenBlindSpots: () -> Unit,
    onOpenLogs: () -> Unit,
    selfTest: SelfTestUiState = SelfTestUiState(),
    onOpenSelfTest: () -> Unit = {},
    onCancelSelfTest: () -> Unit = {},
    onRestartPhone: () -> Unit = {},
) {
    var showNeverInfo by remember { mutableStateOf(false) }
    var detailFor by remember { mutableStateOf<HealthCheckId?>(null) }
    val checks = remember(state, researcher) { HealthChecklist.evaluate(state, researcher) }
    val status = remember(state, checks) { HealthStatusLogic.of(state, checks) }
    Box(Modifier.fillMaxSize().background(NjTheme.roles.bg)) {
        Column(Modifier.fillMaxSize()) {
            // The shell already pads and consumes the status bar inset (NightjarShell), so this padding adds no
            // second gap there. It is the inset of the bar when the screen has no shell.
            StatusTopBar(title = stringResource(R.string.screen_s09), onBack = onBack, modifier = Modifier.statusBarsPadding()) {
                IconButton(onClick = onRefresh) {
                    Icon(HealthIcons.Refresh, contentDescription = stringResource(R.string.health_refresh), tint = NjTheme.roles.tx)
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(top = NjSpacing.xs, bottom = LocalNjBottomInset.current + NjSpacing.l),
                verticalArrangement = Arrangement.spacedBy(NjSpacing.s + 2.dp),
            ) {
                if (state.loading) {
                    // The first read runs. The card says "Starting", or shows the report when it is there already. The
                    // checks have no result at this time, so the screen shows none of them: no fault without proof.
                    item(key = "status") { StatusCard(state, status, Gutter.njEnter(0)) }
                } else {
                    noticeItems(state, status, onRefresh, onRestartPhone)
                    checkItems(checks, onOpen = { check -> detailFor = check.id })
                    factItems(state, researcher, onCopyFingerprint)
                    item(key = "selftest-header") {
                        NjSectionLabel(
                            title = stringResource(R.string.v2stat_group_selftest),
                            aside = selfTestAside(selfTest),
                            modifier = SectionGutter.njEnter(STAGGER_LAST),
                        )
                    }
                    item(key = "selftest") {
                        SelfTestGroup(selfTest, onOpenSelfTest, onCancelSelfTest, Gutter.njEnter(STAGGER_LAST))
                    }
                    if (state.coverage.isNotEmpty()) {
                        item(key = "coverage-header") {
                            NjSectionLabel(stringResource(R.string.v2stat_group_seen), SectionGutter.njEnter(STAGGER_LAST))
                        }
                        item(key = "coverage") {
                            CoverageGroup(state.coverage, onNeverInfo = { showNeverInfo = true }, modifier = Gutter.njEnter(STAGGER_LAST))
                        }
                    }
                    item(key = "links-header") {
                        NjSectionLabel(stringResource(R.string.v2stat_group_more), SectionGutter.njEnter(STAGGER_LAST))
                    }
                    item(key = "links") {
                        MoreGroup(researcher, onOpenBlindSpots, onOpenLogs, Gutter.njEnter(STAGGER_LAST))
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalNjBottomInset.current),
        )
    }

    // The dialog reads the check again from the current list, so it never shows the state of an old read.
    checks.firstOrNull { it.id == detailFor }?.let { check ->
        CheckDialog(
            check = check,
            state = state,
            onDismiss = { detailFor = null },
            onOpenLogs = {
                detailFor = null
                onOpenLogs()
            },
        )
    }

    if (showNeverInfo) {
        NjDialog(
            title = stringResource(R.string.bs_05_title),
            text = stringResource(R.string.msg_never),
            confirmText = stringResource(R.string.action_ok),
            dismissText = null,
            onDismiss = { showNeverInfo = false },
            onConfirm = { showNeverInfo = false },
        )
    }
}

/** The read error, the status card and the notices for safe mode and a phone service without the module. */
private fun LazyListScope.noticeItems(
    state: HealthUiState,
    status: HealthStatus,
    onRefresh: () -> Unit,
    onRestartPhone: () -> Unit,
) {
    if (state.refreshFailed) {
        item(key = "read-error") {
            HealthReadErrorCard(hasValues = state.report != null, onRefresh = onRefresh, modifier = Gutter.njEnter(0))
        }
    }
    if (status.kind != HealthStatusKind.NONE) {
        item(key = "status") { StatusCard(state, status, Gutter.njEnter(0)) }
    }
    if (state.safeMode) {
        item(key = "safe-mode") { SafeModeCard(Gutter.njEnter(1)) }
    }
    if (state.phoneProblem) {
        item(key = "phone-restart") { PhoneRestartCard(state, onRestartPhone, Gutter.njEnter(1)) }
    }
}

/** The checks as chips with the count of OK checks, and the open checks as rows under "To fix". */
private fun LazyListScope.checkItems(
    checks: List<HealthCheck>,
    onOpen: (HealthCheck) -> Unit,
) {
    val open = checks.filter { it.needsFix }
    item(key = "checks-header") {
        NjSectionLabel(
            title = stringResource(R.string.onb_step_2_title),
            aside = stringResource(R.string.v2stat_checks_aside, checks.count { it.state == HealthCheckState.OK }, checks.size),
            modifier = SectionGutter.njEnter(2),
        )
    }
    item(key = "checks") { CheckChips(checks, onOpen, Gutter.njEnter(2)) }
    if (open.isNotEmpty()) {
        item(key = "fix-header") {
            NjSectionLabel(
                title = stringResource(R.string.v2stat_group_fix),
                aside = open.size.toString(),
                modifier = SectionGutter.njEnter(STAGGER_FIX),
            )
        }
        item(key = "fix") { FixGroup(open, onOpen, Gutter.njEnter(STAGGER_FIX)) }
    }
}

/** The count tiles and the module, hooks and phone groups. The hooks group shows only when the module reported hooks. */
private fun LazyListScope.factItems(
    state: HealthUiState,
    researcher: Boolean,
    onCopyFingerprint: () -> Unit,
) {
    item(key = "tiles") { StatusTiles(statusTiles(state), Gutter.njEnter(STAGGER_TILES)) }
    item(key = "module-header") {
        NjSectionLabel(stringResource(R.string.v2stat_group_module), SectionGutter.njEnter(STAGGER_MODULE))
    }
    item(key = "module") { ModuleGroup(state, Gutter.njEnter(STAGGER_MODULE)) }
    if (state.hooksTotal > 0) {
        item(key = "hooks-header") {
            NjSectionLabel(
                title = stringResource(R.string.v2stat_group_hooks),
                aside = stringResource(R.string.v2stat_hooks_aside, state.hooksLive, state.hooksTotal),
                modifier = SectionGutter.njEnter(STAGGER_HOOKS),
            )
        }
        item(key = "hooks") { HooksGroup(state, researcher, Gutter.njEnter(STAGGER_HOOKS)) }
    }
    item(key = "phone-header") {
        NjSectionLabel(stringResource(R.string.v2stat_group_phone), SectionGutter.njEnter(STAGGER_LAST))
    }
    item(key = "phone") { PhoneGroup(state, onCopyFingerprint, Gutter.njEnter(STAGGER_LAST)) }
}

/**
 * The three count tiles: live hooks, failed hooks and module events that did not reach the app. Without a hook
 * report the two hook tiles show a dash, not a zero: a zero would be a count that nobody made.
 */
@Composable
private fun statusTiles(state: HealthUiState): List<StatusTile> {
    val none = stringResource(R.string.v2stat_tile_none)
    val reported = state.hooksTotal > 0
    return listOf(
        StatusTile(stringResource(R.string.v2stat_tile_hooks), if (reported) state.hooksLive.toString() else none),
        StatusTile(stringResource(R.string.v2stat_tile_faults), if (reported) state.hooksFailed.toString() else none),
        StatusTile(stringResource(R.string.v2stat_tile_lost), state.lostEvents.toString()),
    )
}

/** The screen gutter of a block. */
private val Gutter = Modifier.padding(horizontal = NjSpacing.m)

/** The gutter of a section label: the screen gutter and more space above than below. */
private val SectionGutter = Modifier.padding(start = NjSpacing.m, end = NjSpacing.m, top = NjSpacing.s)

// The sections share the stagger steps of the list enter motion, which counts 8 items at most.
private const val STAGGER_FIX = 3
private const val STAGGER_TILES = 4
private const val STAGGER_MODULE = 5
private const val STAGGER_HOOKS = 6
private const val STAGGER_LAST = 7

/**
 * The detail of one check: its full name, its current value and, for a check that is not OK, how to fix it. The hooks
 * check also offers the logs, the only fix action this screen has.
 */
@Composable
private fun CheckDialog(
    check: HealthCheck,
    state: HealthUiState,
    onDismiss: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val logs = check.needsFix && HealthChecklist.fix(check.id) == HealthFix.OPEN_LOGS
    val value =
        if (check.state == HealthCheckState.UNKNOWN) {
            stringResource(R.string.health_check_unknown_value)
        } else {
            checkValue(check.id, state)
        }
    val fix = if (check.needsFix) fixText(check.id, state) else ""
    NjDialog(
        title = checkTitle(check.id),
        text = listOf(value, fix).filter { it.isNotBlank() }.distinct().joinToString("\n\n"),
        confirmText = stringResource(if (logs) R.string.health_logs else R.string.action_ok),
        dismissText = if (logs) stringResource(R.string.action_close) else null,
        onDismiss = onDismiss,
        onConfirm = if (logs) onOpenLogs else onDismiss,
    )
}

@Composable
private fun checkTitle(id: HealthCheckId): String =
    stringResource(
        when (id) {
            HealthCheckId.MODULE -> R.string.health_module
            HealthCheckId.MODULE_VERSION -> R.string.health_x_check_module_version
            HealthCheckId.ROOT -> R.string.health_root
            HealthCheckId.FRAMEWORK -> R.string.onb_framework
            HealthCheckId.RULES -> R.string.health_x_check_rules
            HealthCheckId.HOOKS -> R.string.health_hooks
            HealthCheckId.EVENTS -> R.string.health_x_check_events
            HealthCheckId.STORAGE -> R.string.health_x_check_storage
        },
    )

@Composable
private fun checkValue(
    id: HealthCheckId,
    state: HealthUiState,
): String =
    when (id) {
        HealthCheckId.MODULE -> {
            moduleLabel(state.moduleState)
        }

        HealthCheckId.MODULE_VERSION -> {
            stringResource(
                if (state.payloadNewer == true) R.string.health_x_module_version_newer else R.string.health_x_module_version_ok,
            )
        }

        HealthCheckId.ROOT -> {
            listOfNotNull(state.rootManager.takeIf { it.isNotBlank() }, state.rootVersion)
                .joinToString(" · ")
                .ifBlank { stringResource(R.string.health_unknown) }
        }

        HealthCheckId.FRAMEWORK -> {
            stringResource(if (state.framework) R.string.health_x_framework_found else R.string.health_module_not_installed)
        }

        HealthCheckId.RULES -> {
            rulesValue(state.rules)
        }

        HealthCheckId.HOOKS -> {
            pluralStringResource(R.plurals.health_x_hooks_value, state.hooksLive, state.hooksLive, state.hooksTotal)
        }

        HealthCheckId.EVENTS -> {
            if (state.lostEvents > 0) {
                pluralStringResource(R.plurals.msg_lost_01, state.lostEvents, state.lostEvents)
            } else {
                stringResource(R.string.health_x_events_ok)
            }
        }

        HealthCheckId.STORAGE -> {
            humanBytes(LocalContext.current, state.databaseBytes)
        }
    }

@Composable
private fun fixText(
    id: HealthCheckId,
    state: HealthUiState,
): String =
    when (id) {
        // No Xposed framework is a framework problem; a framework without a handshake needs the module turned on.
        HealthCheckId.MODULE -> {
            stringResource(
                if (state.moduleState == ModuleInstallState.NOT_INSTALLED) R.string.onb_no_framework else R.string.onb_module_missing,
            )
        }

        HealthCheckId.ROOT -> {
            stringResource(if (state.rooted == false) R.string.onb_root_denied else R.string.health_x_fix_root_unknown)
        }

        HealthCheckId.FRAMEWORK -> {
            stringResource(R.string.onb_no_framework)
        }

        HealthCheckId.MODULE_VERSION -> {
            stringResource(R.string.msg_upd_01)
        }

        HealthCheckId.RULES -> {
            rulesFixText(state.rules)
        }

        HealthCheckId.HOOKS -> {
            stringResource(R.string.health_x_fix_hooks)
        }

        HealthCheckId.EVENTS -> {
            stringResource(R.string.health_x_fix_events)
        }

        HealthCheckId.STORAGE -> {
            val size = humanBytes(LocalContext.current, state.databaseBytes)
            stringResource(R.string.health_db_size, size) + " " + stringResource(R.string.health_db_hint)
        }
    }

/** The most serious rules problem: an error, then old rules, then skipped rules. */
@Composable
private fun rulesValue(rules: RulesHealth?): String =
    when {
        rules?.error != null -> stringResource(R.string.health_x_rules_error, rules.error)
        rules?.behind == true -> stringResource(R.string.health_x_rules_behind)
        rules != null && rules.skipped > 0 -> pluralStringResource(R.plurals.health_x_rules_skipped, rules.skipped, rules.skipped)
        else -> stringResource(R.string.health_x_rules_ok)
    }

/** One help paragraph for each rules problem that applies. */
@Composable
private fun rulesFixText(rules: RulesHealth?): String =
    listOfNotNull(
        rules?.error?.let { stringResource(R.string.health_x_fix_rules_error) },
        stringResource(R.string.health_x_fix_rules_behind).takeIf { rules?.behind == true },
        stringResource(R.string.health_x_fix_rules_skipped).takeIf { rules != null && rules.skipped > 0 },
    ).joinToString("\n\n")

@Composable
private fun moduleLabel(state: ModuleInstallState): String =
    stringResource(
        when (state) {
            ModuleInstallState.NOT_INSTALLED -> R.string.health_module_not_installed
            ModuleInstallState.INSTALLED -> R.string.health_module_installed
            ModuleInstallState.UPDATE_AVAILABLE -> R.string.health_module_update
            ModuleInstallState.PENDING_REBOOT -> R.string.health_module_pending
            ModuleInstallState.DISABLED -> R.string.health_module_disabled
            ModuleInstallState.REMOVAL_PENDING -> R.string.health_module_removing
        },
    )

/** The size in the units and the number format of the user's locale ("12 MB"). */
private fun humanBytes(
    context: Context,
    bytes: Long,
): String = Formatter.formatShortFileSize(context, bytes)

private fun copy(
    context: Context,
    text: String,
) {
    if (text.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("NightJar", text))
}

// ------------------------------------------------------------------ previews

@Composable
private fun PreviewHealth(
    state: HealthUiState,
    researcher: Boolean,
) {
    HealthContent(
        state = state,
        researcher = researcher,
        snackbar = SnackbarHostState(),
        onBack = {},
        onRefresh = {},
        onCopyFingerprint = {},
        onOpenBlindSpots = {},
        onOpenLogs = {},
    )
}

@Preview(name = "status light", heightDp = 1600)
@Composable
private fun HealthLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { PreviewHealth(HealthSamples.Ready, researcher = true) }
}

@Preview(name = "status dark", heightDp = 1600, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HealthDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewHealth(HealthSamples.Ready, researcher = false) }
}

@Preview(name = "status problems dark", heightDp = 1600, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HealthProblemsDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewHealth(HealthSamples.Problems, researcher = true) }
}
