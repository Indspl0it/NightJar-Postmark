package dev.nightjar.app.screenshot

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.nightjar.app.feature.diagnostics.DeviceStatusContent
import dev.nightjar.app.feature.diagnostics.DeviceStatusSamples
import dev.nightjar.app.feature.diagnostics.DeviceStatusScreenContent
import dev.nightjar.app.feature.diagnostics.DiagnosticsDialogContent
import dev.nightjar.app.feature.diagnostics.DiagnosticsSamples
import dev.nightjar.app.feature.health.BlindSpotsContent
import dev.nightjar.app.feature.health.BlindSpotsSamples
import dev.nightjar.app.feature.health.HealthContent
import dev.nightjar.app.feature.health.HealthSamples
import dev.nightjar.app.feature.health.HealthUiState
import dev.nightjar.app.feature.health.HookCountsCard
import dev.nightjar.app.feature.health.HookCountsSamples
import org.junit.Test

// Protection status and the pages and blocks below it. The states are the fixed sample states of the app code.

/** Protection status: every state of [HealthSamples], and the hook states again in Researcher mode. */
class HealthScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        for ((name, state) in HealthSamples.All) {
            // The restart confirmation is a dialog: a separate window.
            capture("Health", name, windows = state.confirmRestart) { Health(state) }
        }
    }

    /** Researcher mode adds the hooks check, so the hook states look different there. */
    @Test
    fun researcher() {
        val hookStates =
            listOf(
                "ready" to HealthSamples.Ready,
                "hooks_not_applicable" to HealthSamples.HooksNotApplicable,
                "hook_failed" to HealthSamples.HookFailed,
                "hooks_off" to HealthSamples.HooksOff,
            )
        for ((name, state) in hookStates) {
            capture("Health", "${name}_researcher") { Health(state, researcher = true) }
        }
    }
}

/** The blind spots page: every state of [BlindSpotsSamples]. */
class BlindSpotsScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        for ((name, onePlusNote) in BlindSpotsSamples.All) {
            capture("BlindSpots", name) { BlindSpotsContent(onePlusNote = onePlusNote, onBack = {}) }
        }
    }
}

/** The hook counts card: every state of [HookCountsSamples]. With no hook report the card draws nothing. */
class HookCountsScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        val states =
            listOf(
                "all_live" to HookCountsSamples.AllLive,
                "some_not_applicable" to HookCountsSamples.SomeNotApplicable,
                "one_failed" to HookCountsSamples.OneFailed,
                "some_off" to HookCountsSamples.SomeOff,
                "not_reported" to HookCountsSamples.NotReported,
            )
        for ((name, counts) in states) {
            capture("HookCounts", name) { ComponentFrame { HookCountsCard(counts) } }
        }
    }
}

/** Device status: every state of [DeviceStatusSamples], as the block alone and as the full page. */
class DeviceStatusScreenshotTest : ScreenshotTestBase() {
    @Test
    fun block() {
        for ((name, phase) in DeviceStatusSamples.all) {
            capture("DeviceStatus", name) {
                ComponentFrame { DeviceStatusContent(phase = phase, onRetry = {}, onOpenSetup = {}) }
            }
        }
    }

    @Test
    fun page() {
        for ((name, phase) in DeviceStatusSamples.all) {
            capture("DeviceStatusPage", name) {
                DeviceStatusScreenContent(phase = phase, onBack = {}, onRetry = {}, onOpenSetup = {})
            }
        }
    }
}

/** The diagnostics dialog: every state of [DiagnosticsSamples]. A dialog is a separate window. */
class DiagnosticsScreenshotTest : ScreenshotTestBase() {
    @Test
    fun states() {
        for ((name, state) in DiagnosticsSamples.all) {
            capture("Diagnostics", name, windows = true) {
                DiagnosticsDialogContent(state = state, onDismiss = {}, onCreate = {}, onIncludeMessages = {})
            }
        }
    }
}

@Composable
private fun Health(
    state: HealthUiState,
    researcher: Boolean = false,
) {
    HealthContent(
        state = state,
        researcher = researcher,
        snackbar = remember { SnackbarHostState() },
        onBack = {},
        onRefresh = {},
        onCopyFingerprint = {},
        onOpenBlindSpots = {},
        onOpenLogs = {},
    )
}
