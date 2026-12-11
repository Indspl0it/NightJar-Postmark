package dev.nightjar.app.screenshot

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.feature.export.ExportContent
import dev.nightjar.app.feature.export.ExportSamples
import dev.nightjar.app.feature.export.ExportUiState
import dev.nightjar.app.feature.known.AppPickerContent
import dev.nightjar.app.feature.known.AppPickerSamples
import dev.nightjar.app.feature.known.AppPickerUiState
import dev.nightjar.app.feature.known.KnownSendersContent
import dev.nightjar.app.feature.known.KnownSendersSamples
import dev.nightjar.app.feature.known.KnownSendersUiState
import dev.nightjar.app.feature.logs.AuditActions
import dev.nightjar.app.feature.logs.AuditBinding
import dev.nightjar.app.feature.logs.AuditHistoryContent
import dev.nightjar.app.feature.logs.AuditSamples
import dev.nightjar.app.feature.logs.AuditUiState
import dev.nightjar.app.feature.logs.LogsActions
import dev.nightjar.app.feature.logs.LogsContent
import dev.nightjar.app.feature.logs.LogsSamples
import dev.nightjar.app.feature.logs.LogsUiState
import dev.nightjar.app.feature.onboarding.OnboardingContent
import dev.nightjar.app.feature.onboarding.OnboardingSamples
import dev.nightjar.app.feature.rules.CustomRulesContent
import dev.nightjar.app.feature.rules.CustomRulesSamples
import dev.nightjar.app.feature.rules.CustomRulesUiState
import dev.nightjar.app.feature.rules.RuleEditorActions
import dev.nightjar.app.feature.rules.RuleEditorContent
import dev.nightjar.app.feature.rules.RuleEditorSamples
import dev.nightjar.app.feature.rules.RuleEditorUiState
import dev.nightjar.app.feature.settings.AppearanceSamples
import dev.nightjar.app.feature.settings.CellSamples
import dev.nightjar.app.feature.settings.DetectionSamples
import dev.nightjar.app.feature.settings.NotificationsSamples
import dev.nightjar.app.feature.settings.OutgoingSamples
import dev.nightjar.app.feature.settings.PrivacySamples
import dev.nightjar.app.feature.settings.SendingAppsContent
import dev.nightjar.app.feature.settings.SendingAppsSamples
import dev.nightjar.app.feature.settings.SettingsHomeSample
import dev.nightjar.app.feature.settings.SettingsHomeSamples
import dev.nightjar.app.feature.settings.SettingsPage
import dev.nightjar.app.feature.settings.SettingsPageSample
import dev.nightjar.app.feature.settings.SettingsSampleState
import dev.nightjar.app.feature.settings.SeveritySamples
import org.junit.Test

// Onboarding and the tool pages. The states are the fixed sample states of the app code.

/** Onboarding: every state of [OnboardingSamples]. The first-run pages are also drawn on a small phone. */
class OnboardingScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        for ((name, state) in OnboardingSamples.All) {
            // Welcome is the first page on every device, so it gets every window size.
            val variants = if (name == WELCOME) ShotVariant.ADAPTIVE else ShotVariant.CORE + ShotVariant.SMALL_PHONE
            // The reboot dialog is a separate window.
            capture("Onboarding", name, variants, windows = state.showRebootDialog) {
                OnboardingContent(state = state, onEvent = {}, onRequestNotifications = {})
            }
        }
    }

    private companion object {
        const val WELCOME = "welcome"
    }
}

/** Export: every state of [ExportSamples]. */
class ExportScreenshotTest : ScreenshotTestBase() {
    @Test
    fun options() {
        shoot("loading", ExportSamples.loading)
        shoot("ready", ExportSamples.ready)
        shoot("no_selection_no_filter", ExportSamples.noSelectionNoFilter)
        shoot("empty", ExportSamples.empty)
        shoot("text_on", ExportSamples.textOn)
        shoot("numbers_masked", ExportSamples.numbersMasked)
    }

    @Test
    fun progress() {
        shoot("preparing", ExportSamples.preparing)
        shoot("writing", ExportSamples.writing)
        shoot("finishing", ExportSamples.finishing)
    }

    @Test
    fun outcomes() {
        shoot("done_saved", ExportSamples.doneSaved)
        shoot("done_shared", ExportSamples.doneShared)
        shoot("failed_no_space", ExportSamples.failedNoSpace)
        shoot("failed_no_access", ExportSamples.failedNoAccess)
        shoot("failed_destination", ExportSamples.failedDestination)
        shoot("failed_other", ExportSamples.failedOther)
        shoot("cancelled", ExportSamples.cancelled)
    }

    private fun shoot(
        name: String,
        state: ExportUiState,
    ) = capture("Export", name) { Export(state) }
}

/** Custom rules: every state of [CustomRulesSamples]. */
class CustomRulesScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        shoot("ready", CustomRulesSamples.ready)
        shoot("empty", CustomRulesSamples.empty)
        shoot("loading", CustomRulesSamples.loading)
    }

    private fun shoot(
        name: String,
        state: CustomRulesUiState,
    ) = capture("CustomRules", name) { CustomRules(state) }
}

/** The rule editor: every state of [RuleEditorSamples]. */
class RuleEditorScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        shoot("new_rule", RuleEditorSamples.newRule)
        shoot("editing", RuleEditorSamples.editing)
        shoot("validation_errors", RuleEditorSamples.validationErrors)
        shoot("preview_matches", RuleEditorSamples.previewMatches)
        shoot("preview_none", RuleEditorSamples.previewNone)
        shoot("not_found", RuleEditorSamples.notFound)
        shoot("loading", RuleEditorSamples.loading)
    }

    private fun shoot(
        name: String,
        state: RuleEditorUiState,
    ) = capture("RuleEditor", name) { RuleEditor(state) }
}

/** Known senders: every state of [KnownSendersSamples]. */
class KnownSendersScreenshotTest : ScreenshotTestBase() {
    @Test
    fun tabs() {
        shoot("ready", KnownSendersSamples.ready)
        shoot("ready_apps", KnownSendersSamples.readyApps)
        shoot("ready_mutes", KnownSendersSamples.readyMutes)
    }

    @Test
    fun emptyLoadingSearch() {
        shoot("empty_senders", KnownSendersSamples.emptySenders)
        shoot("empty_apps", KnownSendersSamples.emptyApps)
        shoot("empty_mutes", KnownSendersSamples.emptyMutes)
        shoot("loading", KnownSendersSamples.loading)
        shoot("search_result", KnownSendersSamples.searchResult)
        shoot("search_no_result", KnownSendersSamples.searchNoResult)
    }

    private fun shoot(
        name: String,
        state: KnownSendersUiState,
    ) = capture("KnownSenders", name) { KnownSenders(state) }
}

/** The app picker of known senders: every state of [AppPickerSamples]. */
class AppPickerScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        shoot("ready", AppPickerSamples.ready)
        shoot("loading", AppPickerSamples.loading)
        shoot("error", AppPickerSamples.error)
        shoot("empty_search", AppPickerSamples.emptySearch)
        shoot("empty_filter", AppPickerSamples.emptyFilter)
        shoot("empty_all", AppPickerSamples.emptyAll)
        shoot("saving", AppPickerSamples.saving)
    }

    private fun shoot(
        name: String,
        state: AppPickerUiState,
    ) = capture("AppPicker", name) { AppPicker(state) }
}

/**
 * Settings: every state of the home ([SettingsHomeSamples]) and of each sub-screen that has a sample object. The
 * home changes with the window width, so it gets every window size. Device status has its own test class.
 */
class SettingsScreenshotTest : ScreenshotTestBase() {
    @Test
    fun home() {
        for ((name, state) in SettingsHomeSamples.all) {
            capture("Settings", name, ShotVariant.ADAPTIVE) { SettingsHomeSample(state) }
        }
    }

    @Test
    fun notifications() = shootPage("SettingsNotifications", NotificationsSamples.page, NotificationsSamples.all)

    @Test
    fun detection() = shootPage("SettingsDetection", DetectionSamples.page, DetectionSamples.all)

    @Test
    fun severity() = shootPage("SettingsSeverity", SeveritySamples.page, SeveritySamples.all)

    @Test
    fun cell() = shootPage("SettingsCell", CellSamples.page, CellSamples.all)

    @Test
    fun outgoing() = shootPage("SettingsOutgoing", OutgoingSamples.page, OutgoingSamples.all)

    @Test
    fun privacy() = shootPage("SettingsPrivacy", PrivacySamples.page, PrivacySamples.all)

    @Test
    fun appearance() = shootPage("SettingsAppearance", AppearanceSamples.page, AppearanceSamples.all)

    private fun shootPage(
        screen: String,
        page: SettingsPage,
        states: List<Pair<String, SettingsSampleState>>,
    ) {
        for ((name, state) in states) {
            capture(screen, name) { SettingsPageSample(page, state) }
        }
    }
}

/** Sending apps: every state of [SendingAppsSamples]. */
class SendingAppsScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        val states =
            listOf(
                "ready" to SendingAppsSamples.Ready,
                "empty" to SendingAppsSamples.Empty,
                "loading" to SendingAppsSamples.Loading,
            )
        for ((name, state) in states) {
            capture("SendingApps", name) {
                SendingAppsContent(state = state, snackbar = null, onBack = {}, onSwitch = { _, _ -> })
            }
        }
    }
}

/**
 * Logs: every state of [LogsSamples]. The Audit source shows the audit list, so it is drawn with every state of
 * [AuditSamples].
 */
class LogsScreenshotTest : ScreenshotTestBase() {
    @Test
    fun appLog() {
        shoot("ready", LogsSamples.ready)
        shoot("paused", LogsSamples.paused)
        shoot("not_following", LogsSamples.notFollowing)
        shoot("errors_and_warnings", LogsSamples.errorsAndWarnings)
        shoot("search", LogsSamples.search)
    }

    @Test
    fun emptyLoadingError() {
        shoot("empty", LogsSamples.empty)
        shoot("filtered_empty", LogsSamples.filteredEmpty)
        shoot("no_level", LogsSamples.noLevel)
        shoot("level_empty", LogsSamples.levelEmpty)
        shoot("loading", LogsSamples.loading)
        shoot("error", LogsSamples.error)
    }

    @Test
    fun moduleAndFramework() {
        shoot("module", LogsSamples.module)
        shoot("module_missing", LogsSamples.moduleMissing)
        shoot("framework", LogsSamples.framework)
        shoot("needs_root", LogsSamples.needsRoot)
    }

    @Test
    fun auditSource() {
        for ((name, state) in AUDIT_STATES) {
            // The state "ready" has the name of the source alone, as the other sources have.
            val shot = if (name == AUDIT_READY) "audit" else "audit_$name"
            shoot(shot, LogsSamples.audit, AuditBinding(state, AuditActions.None))
        }
    }

    private fun shoot(
        name: String,
        state: LogsUiState,
        audit: AuditBinding? = null,
    ) = capture("Logs", name) { Logs(state, audit) }
}

/** Audit history: every state of [AuditSamples]. */
class AuditScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        for ((name, state) in AUDIT_STATES) {
            capture("Audit", name) { AuditHistoryContent(state = state, actions = AuditActions.None, onBack = {}) }
        }
    }
}

private const val AUDIT_READY = "ready"

/** Every state of [AuditSamples], with the state name of its image. */
private val AUDIT_STATES: List<Pair<String, AuditUiState>> =
    listOf(
        AUDIT_READY to AuditSamples.ready,
        "empty" to AuditSamples.empty,
        "filtered" to AuditSamples.filtered,
        "filtered_empty" to AuditSamples.filteredEmpty,
        "loading" to AuditSamples.loading,
        "error" to AuditSamples.error,
        "more_to_load" to AuditSamples.moreToLoad,
        "window_limit" to AuditSamples.windowLimit,
        "single" to AuditSamples.single,
    )

@Composable
private fun Logs(
    state: LogsUiState,
    audit: AuditBinding?,
) {
    LogsContent(state = state, audit = audit, logActions = LogsActions.None, onBack = {})
}

@Composable
private fun Export(state: ExportUiState) {
    ExportContent(
        state = state,
        snackbar = remember { SnackbarHostState() },
        onBack = {},
        onScope = {},
        onFormat = {},
        onIncludeText = {},
        onIncludeTree = {},
        onMaskNumbers = {},
        onExport = {},
        onShare = {},
        onCancel = {},
    )
}

/** Editor actions that do nothing: every function of the interface has an empty default. */
private object NoRuleEditorActions : RuleEditorActions

@Composable
private fun RuleEditor(state: RuleEditorUiState) {
    RuleEditorContent(
        state = state,
        display = NumberDisplay.PLAIN,
        snackbar = remember { SnackbarHostState() },
        actions = NoRuleEditorActions,
    )
}

@Composable
private fun KnownSenders(state: KnownSendersUiState) {
    KnownSendersContent(
        state = state,
        snackbar = remember { SnackbarHostState() },
        onBack = {},
        onTab = {},
        onQuery = {},
        onAdd = {},
        onEdit = {},
        onDeleteSender = {},
        onAddApps = {},
        onRemoveApp = {},
        onUnmute = {},
        onOpenMessages = {},
    )
}

@Composable
private fun AppPicker(state: AppPickerUiState) {
    AppPickerContent(
        state = state,
        snackbar = remember { SnackbarHostState() },
        onClose = {},
        onQuery = {},
        onFilter = {},
        onToggle = {},
        onSelectAll = {},
        onInvert = {},
        onClear = {},
        onSave = {},
        onRetry = {},
    )
}

@Composable
private fun CustomRules(state: CustomRulesUiState) {
    CustomRulesContent(
        state = state,
        snackbar = remember { SnackbarHostState() },
        onBack = {},
        onEnabled = { _, _ -> },
        onDelete = {},
        onMove = { _, _ -> },
        onEdit = {},
        onNewRule = {},
    )
}
