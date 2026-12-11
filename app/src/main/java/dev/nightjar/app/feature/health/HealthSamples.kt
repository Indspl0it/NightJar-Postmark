package dev.nightjar.app.feature.health

import dev.nightjar.app.domain.protection.ModuleInstallState
import dev.nightjar.app.domain.protection.ProfileStatus
import dev.nightjar.app.domain.protection.ProtectionReason
import dev.nightjar.app.domain.protection.ProtectionReport
import dev.nightjar.app.feature.protection.RestartBlock
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.HookState
import dev.nightjar.contract.ProtectionState
import dev.nightjar.contract.Severity

/**
 * Fixed states of Protection status, one per state that the screen can show. Screenshot tests and previews give them
 * to [HealthContent]; none reads the phone. All values are synthetic.
 */
internal object HealthSamples {
    private val Report =
        ProtectionReport(
            state = ProtectionState.PROTECTED,
            reason = ProtectionReason.NONE,
            blockingPaused = false,
            firewallAvailable = true,
            firewallEnabled = true,
        )

    /** The first read runs: no values yet. The status card says "Starting". */
    val Loading = HealthUiState()

    /** The first read runs and the protection report is there already: the status card shows it, with no check count. */
    val LoadingWithReport =
        HealthUiState(report = Report, heroTitle = "Protected", heroBody = "NightJar monitors SIM 1 and SIM 2.")

    /** Every check OK, all hooks live, a handshake this boot. */
    val Ready =
        HealthUiState(
            loading = false,
            report = Report,
            heroTitle = "Protected",
            heroBody = "NightJar monitors SIM 1 and SIM 2.",
            heroSeverity = Severity.INFO,
            moduleState = ModuleInstallState.INSTALLED,
            rootManager = "Magisk",
            rootVersion = "28.1",
            rooted = true,
            framework = true,
            buildFull = "google/akita/akita:17/CP3A/261005:user/release-keys",
            appVersion = "0.3.2",
            payloadVersion = "0.3.2",
            hooksLive = 6,
            hooksTotal = 6,
            lastHandshake = "7 Dec 2026, 14:02",
            coverage =
                listOf(
                    CoverageRow(ClassId.SILENT, "Silent SMS (Type 0)", "7 Dec 2026"),
                    CoverageRow(ClassId.FLASH, "Flash SMS (Class 0)", null),
                ),
            rules = RulesHealth(),
            payloadNewer = false,
            hooks = sampleHooks(live = 6),
            model = "Pixel 8a",
            androidRelease = "17",
            simsReady = 2,
            profile = ProfileStatus.KNOWN,
            captureLive = true,
            rulesRevision = 212,
        )

    /** Some hooks are not applicable on this phone. This is not a fault: every check stays OK. */
    val HooksNotApplicable =
        Ready.copy(hooksLive = 5, hooksTotal = 7, hooksNotApplicable = 2, hooks = sampleHooks(live = 5, notApplicable = 2))

    /** One hook failed: the hooks check (Researcher mode) is open and the card gives the next action. */
    val HookFailed =
        Ready.copy(
            hooksLive = 4,
            hooksTotal = 7,
            hooksNotApplicable = 2,
            hooksFailed = 1,
            hooks = sampleHooks(live = 4, notApplicable = 2, failed = 1),
        )

    /** Some hooks are off. */
    val HooksOff =
        Ready.copy(
            hooksLive = 3,
            hooksTotal = 7,
            hooksNotApplicable = 2,
            hooksOff = 2,
            hooks = sampleHooks(live = 3, notApplicable = 2, off = 2),
        )

    /** Framework found, no handshake this boot: the module is not active until the phone reboots. */
    val ModuleNotActive =
        Ready.copy(
            heroTitle = "Not active",
            heroBody = "The module is not loaded.",
            heroSeverity = Severity.SUSPICIOUS,
            moduleState = ModuleInstallState.PENDING_REBOOT,
            payloadVersion = null,
            hooksLive = 0,
            hooksTotal = 0,
            lastHandshake = null,
            rules = null,
            payloadNewer = null,
            hooks = emptyList(),
            profile = null,
            captureLive = null,
            rulesRevision = null,
        )

    /** No Vector or LSPosed framework, and NightJar cannot check root. */
    val FrameworkMissing =
        ModuleNotActive.copy(moduleState = ModuleInstallState.NOT_INSTALLED, framework = false, rooted = null, rootManager = "")

    /** Root refused. */
    val RootRefused = ModuleNotActive.copy(rooted = false, rootManager = "", rootVersion = null)

    /** The module is newer than the app. */
    val ModuleVersionNewer = Ready.copy(payloadVersion = "0.3.3", payloadNewer = true)

    /** Lost events, old rules and a large database: three open checks. */
    val Problems =
        Ready.copy(
            heroTitle = "Protected with limits",
            heroBody = "Some checks are open.",
            heroSeverity = Severity.NOTABLE,
            lostEvents = 3,
            rules = RulesHealth(behind = true, skipped = 2),
            databaseBytes = 320L * 1024 * 1024,
        )

    /** Safe mode is on: NightJar records messages and does not block them. */
    val SafeMode = Ready.copy(safeMode = true)

    /** The phone service runs without the module; the restart button is available. */
    val PhoneProblem = ModuleNotActive.copy(phoneProblem = true)

    /** The phone service runs without the module during a call: the restart button is off and the card says why. */
    val PhoneProblemInCall = PhoneProblem.copy(restartBlock = RestartBlock.ACTIVE_CALL)

    /** The restart dialog is open. */
    val RestartConfirm = PhoneProblem.copy(confirmRestart = true)

    /** The last refresh failed; the values of the refresh before it stay on screen. */
    val ReadError = Ready.copy(refreshFailed = true)

    /** The first refresh failed: there are no values. The module and framework checks are unknown, not failed. */
    val ReadErrorNoValues = HealthUiState(loading = false, refreshFailed = true, moduleKnown = false)

    /** The read finished and the protection monitor has no report: "Starting" above the checks. */
    val StartingNoReport = Ready.copy(report = null, heroTitle = "", heroBody = "")

    /** Every state, with a name for the golden file. */
    val All: List<Pair<String, HealthUiState>> =
        listOf(
            "loading" to Loading,
            "loading_with_report" to LoadingWithReport,
            "starting_no_report" to StartingNoReport,
            "ready" to Ready,
            "hooks_not_applicable" to HooksNotApplicable,
            "hook_failed" to HookFailed,
            "hooks_off" to HooksOff,
            "module_not_active" to ModuleNotActive,
            "framework_missing" to FrameworkMissing,
            "root_refused" to RootRefused,
            "module_version_newer" to ModuleVersionNewer,
            "problems" to Problems,
            "safe_mode" to SafeMode,
            "phone_problem" to PhoneProblem,
            "phone_problem_in_call" to PhoneProblemInCall,
            "restart_confirm" to RestartConfirm,
            "read_error" to ReadError,
            "read_error_no_values" to ReadErrorNoValues,
        )
}

/**
 * Synthetic hook lines for the samples: [live] live hooks, then the hooks that are not applicable, failed and off.
 * The names are placeholders, not names of real hooks. The failed hook has errors, so its row shows the count.
 */
private fun sampleHooks(
    live: Int,
    notApplicable: Int = 0,
    failed: Int = 0,
    off: Int = 0,
): List<HookLine> {
    val states =
        List(live) { HookState.LIVE } +
            List(notApplicable) { HookState.NOT_APPLICABLE } +
            List(failed) { HookState.FAILED } +
            List(off) { HookState.DISABLED }
    return states.mapIndexed { index, state ->
        HookLine(
            id = "hook-" + (index + 1).toString().padStart(2, '0'),
            state = state,
            errors = if (state == HookState.FAILED) SAMPLE_HOOK_ERRORS else 0,
        )
    }
}

private const val SAMPLE_HOOK_ERRORS = 3

/** The two states of the blind spots page: with and without the phone group (OnePlus and Oppo builds). */
internal object BlindSpotsSamples {
    /** A phone with no maker note: two groups. */
    const val STANDARD_PHONE: Boolean = false

    /** A OnePlus or Oppo build: the "This phone" group shows. */
    const val ONEPLUS_PHONE: Boolean = true

    /** Every state as the `onePlusNote` argument of [BlindSpotsContent], with a name for the golden file. */
    val All: List<Pair<String, Boolean>> =
        listOf(
            "standard_phone" to STANDARD_PHONE,
            "oneplus_phone" to ONEPLUS_PHONE,
        )
}
