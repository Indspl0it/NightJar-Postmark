package dev.nightjar.app.feature.onboarding

import dev.nightjar.app.core.settings.UiMode
import dev.nightjar.app.domain.protection.InstallCheck
import dev.nightjar.app.domain.protection.InstallCheckId
import dev.nightjar.app.domain.protection.ModuleFailure
import dev.nightjar.app.feature.protection.InstallUiState

/**
 * Fixed states of the onboarding flow, one per state that the screens can show. Screenshot tests and previews give
 * them to [OnboardingContent]; none reads the phone. All values are synthetic.
 */
internal object OnboardingSamples {
    private const val SIMS = "SIM 1 and SIM 2"
    private const val ROOT_LABEL = "Magisk 30700"

    private fun checks(
        root: InstallCheck.State,
        framework: InstallCheck.State,
        module: InstallCheck.State,
    ): List<InstallCheck> =
        listOf(
            InstallCheck(InstallCheckId.ROOT, root, if (root == InstallCheck.State.OK) "30700" else null),
            InstallCheck(InstallCheckId.FRAMEWORK, framework, if (framework == InstallCheck.State.OK) "VECTOR" else null),
            InstallCheck(InstallCheckId.ANDROID_VERSION, InstallCheck.State.OK, "36"),
            InstallCheck(InstallCheckId.BUILD_PROFILE, InstallCheck.State.OK, "KNOWN"),
            InstallCheck(InstallCheckId.MODULE, module, null),
        )

    private fun setup(
        root: InstallCheck.State,
        framework: InstallCheck.State,
        module: InstallCheck.State,
    ): OnboardingUiState =
        OnboardingUiState(
            step = OnboardingStep.CHECKS,
            checks = checks(root, framework, module),
            checksRan = true,
            rootLabel = ROOT_LABEL.takeIf { root == InstallCheck.State.OK },
        )

    /** Welcome: what NightJar does, the requirements and the limits. */
    val Welcome = OnboardingUiState()

    /** Setup before the first check: the root card says why NightJar needs root. */
    val SetupRootAsked = OnboardingUiState(step = OnboardingStep.CHECKS)

    /** Setup while the first check runs: the root node shows the still "checking" mark. */
    val SetupChecking = OnboardingUiState(step = OnboardingStep.CHECKS, checking = true)

    /**
     * Root is missing or the user refused the root request. Without a root shell NightJar cannot tell the two apart,
     * so one state covers both.
     */
    val SetupRootNoAccess = setup(InstallCheck.State.FAILED, InstallCheck.State.FAILED, InstallCheck.State.FAILED)

    /** Root is there, no Vector or LSPosed framework. */
    val SetupFrameworkMissing = setup(InstallCheck.State.OK, InstallCheck.State.FAILED, InstallCheck.State.FAILED)

    /** Framework found, the module is not turned on: the card shows the three steps and "Open LSPosed". */
    val SetupModuleOff = setup(InstallCheck.State.OK, InstallCheck.State.OK, InstallCheck.State.WARNING)

    /** The user turned on the module in this session: the module is not active until the phone reboots. */
    val SetupRebootNeeded = SetupModuleOff.copy(install = InstallUiState.Success(needsReboot = true))

    /** The reboot dialog. */
    val SetupRebootDialog = SetupRebootNeeded.copy(showRebootDialog = true)

    /** The reboot dialog after a reboot that NightJar could not start. */
    val SetupRebootFailed = SetupRebootDialog.copy(rebootFailure = ModuleFailure.ROOT_DENIED)

    /** The check run stopped with an error: no row has a result, the banner says "Check again". */
    val SetupCheckError = OnboardingUiState(step = OnboardingStep.CHECKS, checksRan = true, error = true)

    /** All four steps done: the module is active this boot. */
    val SetupAllDone = setup(InstallCheck.State.OK, InstallCheck.State.OK, InstallCheck.State.OK)

    /** Ready, module active, NightJar did not ask for notifications yet. */
    val ReadyNotAsked =
        SetupAllDone.copy(step = OnboardingStep.DONE, simNames = SIMS, recommendedPreset = true)

    /** Ready, notifications allowed. */
    val ReadyNotificationsAllowed = ReadyNotAsked.copy(notificationsAllowed = true)

    /** Ready, the user refused the notification request one time. */
    val ReadyNotificationsRefused = ReadyNotAsked.copy(notificationPrompt = NotificationPrompt.REFUSED)

    /** Ready, Android does not show the notification request again. */
    val ReadyNotificationsBlocked = ReadyNotAsked.copy(notificationPrompt = NotificationPrompt.BLOCKED)

    /** Ready in Researcher mode. */
    val ReadyResearcher = ReadyNotificationsAllowed.copy(mode = UiMode.RESEARCHER)

    /** Ready after "Continue" while the module is not active: the screen says so and gives the steps. */
    val ReadyModuleInactive = SetupModuleOff.copy(step = OnboardingStep.DONE, simNames = SIMS)

    /** Every state, with a name for the golden file. */
    val All: List<Pair<String, OnboardingUiState>> =
        listOf(
            "welcome" to Welcome,
            "setup_root_asked" to SetupRootAsked,
            "setup_checking" to SetupChecking,
            "setup_root_no_access" to SetupRootNoAccess,
            "setup_framework_missing" to SetupFrameworkMissing,
            "setup_module_off" to SetupModuleOff,
            "setup_reboot_needed" to SetupRebootNeeded,
            "setup_reboot_dialog" to SetupRebootDialog,
            "setup_reboot_failed" to SetupRebootFailed,
            "setup_check_error" to SetupCheckError,
            "setup_all_done" to SetupAllDone,
            "ready_not_asked" to ReadyNotAsked,
            "ready_notifications_allowed" to ReadyNotificationsAllowed,
            "ready_notifications_refused" to ReadyNotificationsRefused,
            "ready_notifications_blocked" to ReadyNotificationsBlocked,
            "ready_researcher" to ReadyResearcher,
            "ready_module_inactive" to ReadyModuleInactive,
        )
}
