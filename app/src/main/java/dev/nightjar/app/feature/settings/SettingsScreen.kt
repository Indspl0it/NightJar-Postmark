package dev.nightjar.app.feature.settings

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.permission.RuntimePermission
import dev.nightjar.app.core.permission.channelSettingsIntent
import dev.nightjar.app.core.permission.notificationSettingsIntent
import dev.nightjar.app.core.permission.permissionState
import dev.nightjar.app.core.permission.shouldShowRationale
import dev.nightjar.app.core.settings.DigestMode
import dev.nightjar.app.core.settings.LockTimeout
import dev.nightjar.app.core.settings.Retention
import dev.nightjar.app.core.settings.Settings
import dev.nightjar.app.domain.notify.ChannelId
import dev.nightjar.app.domain.protection.ModuleFailure
import dev.nightjar.app.feature.diagnostics.DeviceStatusContent
import dev.nightjar.app.feature.diagnostics.DeviceStatusViewModel
import dev.nightjar.app.feature.diagnostics.SendDiagnosticsDialog
import dev.nightjar.app.feature.protection.RestartBlock
import dev.nightjar.app.feature.rules.classLabelRes
import dev.nightjar.app.ui.components.NjChoiceSheet
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjTextField
import dev.nightjar.app.ui.mode.LocalIsResearcher
import dev.nightjar.app.ui.nav.NavActions
import dev.nightjar.app.ui.nav.Route
import dev.nightjar.app.ui.theme.findActivity
import dev.nightjar.contract.Severity
import android.provider.Settings as AndroidSettings

/** A sheet or dialog built at click time with its concrete type; `dismiss` closes the host. */
internal class DialogSpec(
    val content: @Composable (dismiss: () -> Unit) -> Unit,
)

/**
 * The state of the Android notification permission, as the Notifications page shows it.
 *
 * - [NOT_ASKED]: the app can show the Android request.
 * - [REFUSED]: the user refused one time, and Android can show the request again.
 * - [BLOCKED]: Android does not show the request again; only the system settings can allow notifications.
 */
internal enum class NotificationAccess { GRANTED, NOT_ASKED, REFUSED, BLOCKED }

/**
 * The permission state from the three facts Android gives. [canAskAgain] is the "show rationale" answer: true only
 * after one refusal. [blocked] is true after a request came back refused with no second chance.
 */
internal fun notificationAccess(
    granted: Boolean,
    canAskAgain: Boolean,
    blocked: Boolean,
): NotificationAccess =
    when {
        granted -> NotificationAccess.GRANTED
        canAskAgain -> NotificationAccess.REFUSED
        blocked -> NotificationAccess.BLOCKED
        else -> NotificationAccess.NOT_ASKED
    }

/** What a settings page reads from the phone and from the store read, apart from the settings. */
@Immutable
internal data class SettingsDeviceState(
    val load: SettingsLoad = SettingsLoad.READY,
    val notifications: NotificationAccess = NotificationAccess.GRANTED,
    val capabilities: SettingsCapabilities = SettingsCapabilities(),
)

/** The actions of a settings page that leave the app or start a system request. One lambda each. */
internal class SettingsSystemActions(
    val onOpenChannel: (ChannelId) -> Unit,
    val onRequestNotifications: () -> Unit,
    val onOpenNotificationSettings: () -> Unit,
    val onOpenSecuritySettings: () -> Unit,
    val onRetryLoad: () -> Unit,
    val onSendDiagnostics: () -> Unit,
)

/**
 * Everything a settings page needs, so page functions take one parameter. It has no ViewModel and no NavController
 * in it: a screenshot test builds one from fixed state ([sampleSettingsEnv]).
 */
internal class SettingsEnv(
    val settings: Settings,
    val edit: SettingsEdits,
    val open: (Route) -> Unit,
    val researcher: Boolean,
    val navigate: (SettingsPage) -> Unit,
    val show: (DialogSpec) -> Unit,
    val device: SettingsDeviceState,
    val system: SettingsSystemActions,
)

/** Opens a bottom-sheet picker for [options]; the sheet closes after a choice. */
internal fun <T> SettingsEnv.pick(
    @StringRes title: Int,
    options: List<NjOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    show(
        DialogSpec { dismiss ->
            NjChoiceSheet(
                title = stringResource(title),
                options = options,
                selected = selected,
                onSelect = {
                    onSelect(it)
                    dismiss()
                },
                onDismiss = dismiss,
            )
        },
    )
}

/** Opens a small number-entry dialog constrained to [range]. */
internal fun SettingsEnv.askNumber(
    @StringRes title: Int,
    initial: Int,
    range: IntRange,
    onConfirm: (Int) -> Unit,
) {
    show(
        DialogSpec { dismiss ->
            NumberDialog(
                title = stringResource(title),
                initial = initial,
                range = range,
                onConfirm = {
                    onConfirm(it)
                    dismiss()
                },
                onDismiss = dismiss,
            )
        },
    )
}

/**
 * Shows one snackbar per [SettingsEvent] from [viewModel]. A safe-mode change offers an undo; the undo itself does not
 * offer another one.
 */
@Composable
private fun SettingsEventEffects(
    viewModel: SettingsViewModel,
    snackbar: SnackbarHostState,
) {
    val resources = LocalResources.current
    val dataDeleted = stringResource(R.string.settings_delete_all_done)
    val deleteFailed = stringResource(R.string.settings_delete_all_failed)
    val restarted = stringResource(R.string.settings_restart_done)
    val saveFailed = stringResource(R.string.settings_save_failed)
    val safeOn = stringResource(R.string.snk_11)
    val safeOff = stringResource(R.string.snk_11_off)
    val undo = stringResource(R.string.action_undo)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SettingsEvent.DataDeleted -> {
                    snackbar.showSnackbar(dataDeleted)
                }

                SettingsEvent.DeleteAllFailed -> {
                    snackbar.showSnackbar(deleteFailed)
                }

                is SettingsEvent.RetentionDeleted -> {
                    if (event.count > 0) {
                        snackbar.showSnackbar(resources.getQuantityString(R.plurals.snk_04, event.count, event.count))
                    }
                }

                SettingsEvent.PhoneRestarted -> {
                    snackbar.showSnackbar(restarted)
                }

                is SettingsEvent.RestartFailed -> {
                    snackbar.showSnackbar(resources.getString(R.string.settings_restart_failed, moduleFailureText(resources, event.reason)))
                }

                is SettingsEvent.RestartBlocked -> {
                    snackbar.showSnackbar(resources.getString(restartBlockText(event.block)))
                }

                is SettingsEvent.SafeModeChanged -> {
                    val message = if (event.enabled) safeOn else safeOff
                    if (event.undoable) {
                        val result = snackbar.showSnackbar(message, undo, duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) viewModel.setSafeMode(!event.enabled, undoable = false)
                    } else {
                        snackbar.showSnackbar(message)
                    }
                }

                SettingsEvent.SaveFailed -> {
                    snackbar.showSnackbar(saveFailed)
                }
            }
        }
    }
}

/** The notification permission state now, and the action that shows the Android request. */
private class NotificationAccessHandle(
    val access: NotificationAccess,
    val request: () -> Unit,
)

private fun readNotificationAccess(
    context: Context,
    blocked: Boolean,
): NotificationAccess =
    notificationAccess(
        granted = permissionState(context).isGranted,
        canAskAgain = context.findActivity()?.let { shouldShowRationale(it) } ?: false,
        blocked = blocked,
    )

/**
 * Reads the notification permission on each resume, because the user can change it in the system settings and come
 * back. [onResume] runs at the same time, for the other reads that follow the same rule.
 *
 * Android does not say that the request is blocked. The app learns it when a request comes back refused and Android
 * gives no second chance; the page then shows the path to the system settings and not a button that does nothing.
 */
@Composable
private fun rememberNotificationAccess(onResume: () -> Unit): NotificationAccessHandle {
    val context = LocalContext.current
    var blocked by rememberSaveable { mutableStateOf(false) }
    var access by remember { mutableStateOf(readNotificationAccess(context, blocked)) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val canAskAgain = context.findActivity()?.let { shouldShowRationale(it) } ?: false
            blocked = !granted && !canAskAgain
            access = readNotificationAccess(context, blocked)
        }
    LifecycleResumeEffect(context) {
        access = readNotificationAccess(context, blocked)
        onResume()
        onPauseOrDispose { }
    }
    return NotificationAccessHandle(access) { launcher.launch(RuntimePermission.POST_NOTIFICATIONS.manifestName) }
}

/** Starts a system settings screen. A phone without that screen does nothing; the app does not stop. */
private fun Context.openSystemScreen(intent: Intent) {
    runCatching { startActivity(intent) }
}

/**
 * Settings: a home with a search field and one group for each [SettingsGroup]. Some rows open a sub-screen. The search
 * finds rows on the sub-screens too ([SettingsRow]). While the stored settings are not read, each page shows the
 * loading state, and then the failed state with one action.
 */
@Composable
fun SettingsScreen(actions: NavActions) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(SettingsPage.HOME) }
    var query by rememberSaveable { mutableStateOf("") }
    var openDialog by remember { mutableStateOf<DialogSpec?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }
    val notifications = rememberNotificationAccess(onResume = viewModel::refreshCapabilities)

    SettingsEventEffects(viewModel, snackbar)

    BackHandler(enabled = page != SettingsPage.HOME) { page = SettingsPage.HOME }

    val env =
        SettingsEnv(
            settings = state.settings,
            edit = viewModel,
            open = { route -> actions.open(route) },
            researcher = LocalIsResearcher,
            navigate = { page = it },
            show = { openDialog = it },
            device = SettingsDeviceState(state.load, notifications.access, state.capabilities),
            system =
                SettingsSystemActions(
                    onOpenChannel = { channel -> context.openSystemScreen(channelSettingsIntent(context, channel.channelId)) },
                    onRequestNotifications = notifications.request,
                    onOpenNotificationSettings = { context.openSystemScreen(notificationSettingsIntent(context)) },
                    onOpenSecuritySettings = { context.openSystemScreen(Intent(AndroidSettings.ACTION_SECURITY_SETTINGS)) },
                    onRetryLoad = viewModel::retryLoad,
                    onSendDiagnostics = { showDiagnostics = true },
                ),
        )

    val visible = visibleSettingsRows(env.researcher, state.settings.appLock)
    val searching = page == SettingsPage.HOME && settingsSearchTerms(query).isNotEmpty()
    val results = if (searching) searchSettingsRows(visible, query) else emptyList()

    // A new list for each page, so a sub-screen opens at its top and its blocks enter again.
    key(page) {
        SettingsFrame(
            title = pageTitle(page),
            snackbar = snackbar,
            onBack = if (page == SettingsPage.HOME) null else ({ page = SettingsPage.HOME }),
        ) {
            when {
                // Device status has its own read and its own states; it does not wait for the settings.
                state.load != SettingsLoad.READY && page != SettingsPage.DEVICE_STATUS -> {
                    settingsLoadItem(state.load, env.system.onRetryLoad)
                }

                page == SettingsPage.HOME -> {
                    settingsHomeItems(
                        query = query,
                        onQuery = { query = it },
                        visible = visible,
                        results = results,
                        env = env,
                    )
                }

                else -> {
                    settingsSubPageItem(page, env) { DeviceStatusPage(env) }
                }
            }
        }
    }

    openDialog?.let { spec -> spec.content { openDialog = null } }

    if (showDiagnostics) {
        SendDiagnosticsDialog(onDismiss = { showDiagnostics = false })
    }

    state.dialog?.let { dialog ->
        SettingsDialogHost(
            dialog = dialog,
            state = state,
            viewModel = viewModel,
            onOpenSecuritySettings = env.system.onOpenSecuritySettings,
        )
    }
}

@Composable
internal fun pageTitle(page: SettingsPage): String =
    stringResource(
        when (page) {
            SettingsPage.HOME -> R.string.screen_s10
            SettingsPage.NOTIFICATIONS -> R.string.nj_set_row_notify_more
            SettingsPage.DETECTION -> R.string.settings_cat_detection
            SettingsPage.SEVERITY -> R.string.settings_severity_per_type
            SettingsPage.CELL -> R.string.settings_group_cb
            SettingsPage.OUTGOING -> R.string.settings_cat_outgoing
            SettingsPage.PRIVACY -> R.string.settings_cat_privacy
            SettingsPage.APPEARANCE -> R.string.settings_group_appearance
            SettingsPage.DEVICE_STATUS -> R.string.nj_pages_device_status_row
        },
    )

// ------------------------------------------------------------------ labels

@Composable
internal fun digestLabel(mode: DigestMode): String =
    stringResource(
        when (mode) {
            DigestMode.OFF -> R.string.settings_digest_off
            DigestMode.WEEKLY -> R.string.settings_digest_weekly
        },
    )

@Composable
internal fun lockTimeoutLabel(timeout: LockTimeout): String =
    when (timeout) {
        LockTimeout.IMMEDIATELY -> stringResource(R.string.settings_lock_immediately)
        else -> stringResource(R.string.settings_minutes, (timeout.millis / 60_000L).toInt())
    }

@Composable
internal fun retentionLabel(retention: Retention): String =
    stringResource(
        when (retention) {
            Retention.DAYS_30 -> R.string.settings_retention_30
            Retention.DAYS_90 -> R.string.settings_retention_90
            Retention.DAYS_365 -> R.string.settings_retention_365
            Retention.FOREVER -> R.string.settings_retention_forever
        },
    )

internal fun moduleFailureText(
    resources: android.content.res.Resources,
    failure: ModuleFailure,
): String =
    resources.getString(
        when (failure) {
            ModuleFailure.ROOT_DENIED -> R.string.module_failure_root_denied
            ModuleFailure.CLI_FAILED -> R.string.module_failure_cli_failed
            ModuleFailure.CHECKSUM_MISMATCH -> R.string.module_failure_checksum
            ModuleFailure.FILE_UNREADABLE -> R.string.module_failure_unreadable
        },
    )

/** Why the phone service restart is off now. Settings and Health use the same text. */
@StringRes
internal fun restartBlockText(block: RestartBlock): Int =
    when (block) {
        RestartBlock.ACTIVE_CALL -> R.string.watchdog_blocked_call
        RestartBlock.SAFE_MODE -> R.string.watchdog_blocked_safe_mode
    }

// ------------------------------------------------------------------ dialogs

@Composable
private fun SettingsDialogHost(
    dialog: SettingsDialog,
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenSecuritySettings: () -> Unit,
) {
    when (dialog) {
        SettingsDialog.DeleteAll -> {
            var typed by remember { mutableStateOf("") }
            NjDialog(
                title = stringResource(R.string.dlg_10_title),
                text = stringResource(R.string.settings_delete_all_body),
                confirmText = stringResource(R.string.settings_delete_all_confirm),
                dismissText = stringResource(R.string.dlg_10_cancel),
                destructive = true,
                confirmEnabled = !state.busy,
                onDismiss = viewModel::dismissDialog,
                onConfirm = { viewModel.deleteAll(typed) },
            ) {
                NjTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = stringResource(R.string.settings_delete_all_hint),
                    isError = state.deleteAllError,
                    supporting = if (state.deleteAllError) stringResource(R.string.settings_delete_all_typing_error) else null,
                )
            }
        }

        is SettingsDialog.RetentionChange -> {
            NjDialog(
                title = pluralStringResource(R.plurals.dlg_16_title, dialog.count, dialog.count),
                text = stringResource(R.string.settings_retention_confirm, retentionLabel(dialog.target)),
                confirmText = stringResource(R.string.dlg_16_confirm),
                dismissText = stringResource(R.string.dlg_16_cancel),
                destructive = true,
                confirmEnabled = !state.busy,
                onDismiss = viewModel::dismissDialog,
                onConfirm = viewModel::confirmDialog,
            )
        }

        SettingsDialog.AppLockNoCredential -> {
            NjDialog(
                title = stringResource(R.string.dlg_23_title),
                text = stringResource(R.string.dlg_23_body),
                confirmText = stringResource(R.string.dlg_23_confirm),
                dismissText = stringResource(R.string.dlg_23_cancel),
                onDismiss = viewModel::dismissDialog,
                onConfirm = {
                    viewModel.dismissDialog()
                    onOpenSecuritySettings()
                },
            )
        }

        // Information only: the user turns off the module in Vector or LSPosed. OK closes it.
        SettingsDialog.RemoveModule -> {
            NjDialog(
                title = stringResource(R.string.dlg_29_title),
                text = stringResource(R.string.dlg_29_body),
                confirmText = stringResource(R.string.dlg_29_confirm),
                dismissText = null,
                onDismiss = viewModel::dismissDialog,
                onConfirm = viewModel::confirmDialog,
            )
        }

        SettingsDialog.RestartPhone -> {
            NjDialog(
                title = stringResource(R.string.dlg_14_title),
                text = stringResource(R.string.dlg_14_body),
                confirmText = stringResource(R.string.dlg_14_confirm),
                dismissText = stringResource(R.string.dlg_14_cancel),
                destructive = true,
                confirmEnabled = !state.busy,
                onDismiss = viewModel::dismissDialog,
                onConfirm = viewModel::confirmDialog,
            )
        }

        SettingsDialog.ResearcherIntro -> {
            NjDialog(
                title = stringResource(R.string.dlg_15_title),
                text = stringResource(R.string.dlg_15_body),
                confirmText = stringResource(R.string.dlg_15_confirm),
                dismissText = null,
                onDismiss = viewModel::dismissDialog,
                onConfirm = viewModel::confirmDialog,
            )
        }

        is SettingsDialog.Severity -> {
            NjChoiceSheet<Severity?>(
                title = stringResource(R.string.settings_severity_title, stringResource(classLabelRes(dialog.classId))),
                options =
                    listOf(
                        NjOption(null, stringResource(R.string.settings_severity_default)),
                        NjOption(Severity.INFO, stringResource(R.string.severity_info)),
                        NjOption(Severity.NOTABLE, stringResource(R.string.severity_notable)),
                        NjOption(Severity.SUSPICIOUS, stringResource(R.string.severity_suspicious)),
                        NjOption(Severity.HIGH, stringResource(R.string.severity_high)),
                    ),
                selected = state.settings.severityOverrides[dialog.classId],
                onSelect = { viewModel.setSeverity(dialog.classId, it) },
                onDismiss = viewModel::dismissDialog,
            )
        }
    }
}

@Composable
private fun NumberDialog(
    title: String,
    initial: Int,
    range: IntRange,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial.toString()) }
    val parsed = text.toIntOrNull()
    val valid = parsed != null && parsed in range
    NjDialog(
        title = title,
        confirmText = stringResource(R.string.action_done),
        confirmEnabled = valid,
        onDismiss = onDismiss,
        onConfirm = {
            val value = parsed
            if (value != null) onConfirm(value)
        },
    ) {
        NjTextField(
            value = text,
            onValueChange = { input -> text = input.filter { it.isDigit() }.take(3) },
            label = title,
            isError = !valid,
            supporting = stringResource(R.string.settings_number_range, range.first, range.last),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}

/**
 * Device status as a settings sub-screen: module state, hook count and device profile. The module row opens the
 * Health screen when the module does not work, because the steps to repair it are there.
 */
@Composable
private fun DeviceStatusPage(env: SettingsEnv) {
    val viewModel: DeviceStatusViewModel = hiltViewModel()
    val phase by viewModel.phase.collectAsStateWithLifecycle()
    DeviceStatusContent(
        phase = phase,
        onRetry = viewModel::retry,
        onOpenSetup = { env.open(Route.Health) },
    )
}
