package dev.nightjar.app.feature.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import dev.nightjar.app.core.settings.DigestMode
import dev.nightjar.app.core.settings.LockTimeout
import dev.nightjar.app.core.settings.Retention
import dev.nightjar.app.core.settings.Settings
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.core.settings.UiMode
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.feature.diagnostics.DeviceStatusContent
import dev.nightjar.app.feature.diagnostics.DeviceStatusSamples
import dev.nightjar.app.ui.theme.NjAccent
import dev.nightjar.contract.Severity

// Fixed states of the Settings screens, for screenshot tests and previews. All values are synthetic. A test renders a
// state with [SettingsHomeSample] or [SettingsPageSample]; both use production composables and no ViewModel.

/** The fixed state of one settings screen: the settings, the mode, the search text and what the phone reports. */
@Immutable
internal data class SettingsSampleState(
    val settings: Settings = Settings(),
    val researcher: Boolean = false,
    val query: String = "",
    val device: SettingsDeviceState = READY_DEVICE,
)

/** A phone that has everything: the settings are read, notifications are allowed, a screen lock and a motor exist. */
private val READY_DEVICE =
    SettingsDeviceState(
        load = SettingsLoad.READY,
        notifications = NotificationAccess.GRANTED,
        capabilities = SettingsCapabilities(screenLock = true, vibrator = true),
    )

/** A phone with no screen lock: App lock cannot work on it. */
private val NO_SCREEN_LOCK = SettingsCapabilities(screenLock = false, vibrator = true)

private val LOADING = SettingsSampleState(device = READY_DEVICE.copy(load = SettingsLoad.LOADING))
private val FAILED = SettingsSampleState(device = READY_DEVICE.copy(load = SettingsLoad.FAILED))

/** The two states each settings screen has while the stored settings are not read. */
private val LOAD_STATES: List<Pair<String, SettingsSampleState>> = listOf("loading" to LOADING, "failed" to FAILED)

/** An env with fixed state and actions that do nothing. */
internal fun sampleSettingsEnv(state: SettingsSampleState): SettingsEnv =
    SettingsEnv(
        settings = state.settings,
        edit = NoSettingsEdits,
        open = {},
        researcher = state.researcher,
        navigate = {},
        show = {},
        device = state.device,
        system =
            SettingsSystemActions(
                onOpenChannel = {},
                onRequestNotifications = {},
                onOpenNotificationSettings = {},
                onOpenSecuritySettings = {},
                onRetryLoad = {},
                onSendDiagnostics = {},
            ),
    )

/** The Settings home with [state], in its frame. */
@Composable
internal fun SettingsHomeSample(state: SettingsSampleState) {
    val env = sampleSettingsEnv(state)
    val visible = visibleSettingsRows(state.researcher, state.settings.appLock)
    val searching = settingsSearchTerms(state.query).isNotEmpty()
    val results = if (searching) searchSettingsRows(visible, state.query) else emptyList()
    SettingsFrame(title = pageTitle(SettingsPage.HOME), snackbar = remember { SnackbarHostState() }, onBack = null) {
        if (state.device.load != SettingsLoad.READY) {
            settingsLoadItem(state.device.load, onRetry = {})
        } else {
            settingsHomeItems(query = state.query, onQuery = {}, visible = visible, results = results, env = env)
        }
    }
}

/**
 * The sub-screen [page] with [state], in its frame. For Device status use `DeviceStatusScreenContent` with
 * [DeviceStatusSamples]: that screen has its own states.
 */
@Composable
internal fun SettingsPageSample(
    page: SettingsPage,
    state: SettingsSampleState,
) {
    val env = sampleSettingsEnv(state)
    SettingsFrame(title = pageTitle(page), snackbar = remember { SnackbarHostState() }, onBack = {}) {
        if (state.device.load != SettingsLoad.READY) {
            settingsLoadItem(state.device.load, onRetry = {})
        } else {
            settingsSubPageItem(page, env) {
                DeviceStatusContent(DeviceStatusSamples.activeUntested, onRetry = {}, onOpenSetup = {})
            }
        }
    }
}

// ------------------------------------------------------------------ home

/** Settings home: Simple and Researcher mode, a search with results, a search with none, and the two load states. */
internal object SettingsHomeSamples {
    val simple = SettingsSampleState()
    val researcher =
        SettingsSampleState(
            settings = Settings(mode = UiMode.RESEARCHER, retention = Retention.DAYS_365, notifyNotable = true),
            researcher = true,
        )
    val safeMode = SettingsSampleState(settings = Settings(safeMode = true))
    val searchResults = SettingsSampleState(query = "lock")
    val searchEmpty = SettingsSampleState(query = "qqqq")
    val loading = LOADING
    val failed = FAILED

    /** Name and state, in a fixed order, for a test that renders every case. */
    val all: List<Pair<String, SettingsSampleState>> =
        listOf(
            "simple" to simple,
            "researcher" to researcher,
            "safe_mode" to safeMode,
            "search_results" to searchResults,
            "search_empty" to searchEmpty,
        ) + LOAD_STATES
}

// ------------------------------------------------------------------ sub-screens

/** Notifications: each state of the Android permission, the digest off, and the two load states. */
internal object NotificationsSamples {
    val page = SettingsPage.NOTIFICATIONS
    val granted = SettingsSampleState()
    val digestOff = SettingsSampleState(settings = Settings(notifyDigest = DigestMode.OFF, notifyRateLimitMin = 15))
    val permissionNotAsked = withNotifications(NotificationAccess.NOT_ASKED)
    val permissionRefused = withNotifications(NotificationAccess.REFUSED)
    val permissionBlocked = withNotifications(NotificationAccess.BLOCKED)

    val all: List<Pair<String, SettingsSampleState>> =
        listOf(
            "granted" to granted,
            "digest_off" to digestOff,
            "permission_not_asked" to permissionNotAsked,
            "permission_refused" to permissionRefused,
            "permission_blocked" to permissionBlocked,
        ) + LOAD_STATES

    private fun withNotifications(access: NotificationAccess) =
        SettingsSampleState(device = READY_DEVICE.copy(notifications = access))
}

/** Detection: the default values, changed values, and the two load states. */
internal object DetectionSamples {
    val page = SettingsPage.DETECTION
    val defaults = SettingsSampleState()
    val changed =
        SettingsSampleState(
            settings =
                Settings(
                    detectSilentCount = 20,
                    detectSilentWindowMin = 60,
                    detectSilentNewSender = false,
                    detectSilentRoaming = false,
                    detectSuplGraceMin = 60,
                ),
        )

    val all: List<Pair<String, SettingsSampleState>> = listOf("defaults" to defaults, "changed" to changed) + LOAD_STATES
}

/** Severity per type: no override, one override for each severity, and the two load states. */
internal object SeveritySamples {
    val page = SettingsPage.SEVERITY
    val defaults = SettingsSampleState()
    val overrides =
        SettingsSampleState(
            settings =
                Settings(
                    severityOverrides =
                        ClassRegistry
                            .all()
                            .map { it.classId }
                            .zip(listOf(Severity.INFO, Severity.NOTABLE, Severity.SUSPICIOUS, Severity.HIGH))
                            .toMap(),
                ),
        )

    val all: List<Pair<String, SettingsSampleState>> = listOf("defaults" to defaults, "overrides" to overrides) + LOAD_STATES
}

/** Cell broadcasts: Simple mode, Researcher mode with the second switch, recording off, and the two load states. */
internal object CellSamples {
    val page = SettingsPage.CELL
    val simple = SettingsSampleState()
    val researcher = SettingsSampleState(settings = Settings(mode = UiMode.RESEARCHER, cbAllChannels = true), researcher = true)
    val recordingOff = SettingsSampleState(settings = Settings(cbLog = false))

    val all: List<Pair<String, SettingsSampleState>> =
        listOf("simple" to simple, "researcher" to researcher, "recording_off" to recordingOff) + LOAD_STATES
}

/** Outgoing messages: the monitor on, the monitor off (the second switch does not move), and the two load states. */
internal object OutgoingSamples {
    val page = SettingsPage.OUTGOING
    val monitorOn = SettingsSampleState(settings = Settings(outgoingEnabled = true, outgoingLogVisible = true))
    val monitorOff = SettingsSampleState(settings = Settings(outgoingEnabled = false))

    val all: List<Pair<String, SettingsSampleState>> =
        listOf("monitor_on" to monitorOn, "monitor_off" to monitorOff) + LOAD_STATES
}

/**
 * Privacy and lock: the lock off, the lock on with its time row, a phone with no screen lock (App lock is not
 * available), a lock that is on while the screen lock is gone, and the two load states.
 */
internal object PrivacySamples {
    val page = SettingsPage.PRIVACY
    val lockOff = SettingsSampleState()
    val lockOn =
        SettingsSampleState(
            settings =
                Settings(
                    appLock = true,
                    lockTimeout = LockTimeout.ONE_MIN,
                    maskNumbers = true,
                    hideInNotifications = true,
                    blockScreenshots = true,
                ),
        )
    val noScreenLock = SettingsSampleState(device = READY_DEVICE.copy(capabilities = NO_SCREEN_LOCK))
    val lockOnNoScreenLock =
        SettingsSampleState(settings = Settings(appLock = true), device = READY_DEVICE.copy(capabilities = NO_SCREEN_LOCK))

    val all: List<Pair<String, SettingsSampleState>> =
        listOf(
            "lock_off" to lockOff,
            "lock_on" to lockOn,
            "no_screen_lock" to noScreenLock,
            "lock_on_no_screen_lock" to lockOnNoScreenLock,
        ) + LOAD_STATES
}

/**
 * Appearance: each theme, a second colour theme, wallpaper colours (the colour themes are dimmed), true black, reduced
 * motion (two switches do not move), a phone with no vibration motor, and the two load states.
 */
internal object AppearanceSamples {
    val page = SettingsPage.APPEARANCE
    val system = SettingsSampleState()
    val light = SettingsSampleState(settings = Settings(theme = ThemeMode.LIGHT, accent = NjAccent.ORCHID))
    val dark = SettingsSampleState(settings = Settings(theme = ThemeMode.DARK, accent = NjAccent.MOSS))
    val trueBlack = SettingsSampleState(settings = Settings(theme = ThemeMode.DARK, trueBlack = true))
    val wallpaperColours = SettingsSampleState(settings = Settings(dynamicColor = true))
    val reducedMotion = SettingsSampleState(settings = Settings(reduceMotion = true, floatingBar = false))
    val noVibrationMotor =
        SettingsSampleState(device = READY_DEVICE.copy(capabilities = SettingsCapabilities(screenLock = true, vibrator = false)))

    val all: List<Pair<String, SettingsSampleState>> =
        listOf(
            "system" to system,
            "light" to light,
            "dark" to dark,
            "true_black" to trueBlack,
            "wallpaper_colours" to wallpaperColours,
            "reduced_motion" to reducedMotion,
            "no_vibration_motor" to noVibrationMotor,
        ) + LOAD_STATES
}
