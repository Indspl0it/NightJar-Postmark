package dev.nightjar.app.feature.diagnostics

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.feature.settings.SettingsFrame
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.theme.NjSpacing

/**
 * Device status as its own screen: module state, hook count and device profile. [onOpenSetup] runs when the user taps
 * the module row while the module does not work.
 */
@Composable
fun DeviceStatusScreen(
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
    viewModel: DeviceStatusViewModel = hiltViewModel(),
) {
    val phase by viewModel.phase.collectAsStateWithLifecycle()
    DeviceStatusScreenContent(phase = phase, onBack = onBack, onRetry = viewModel::retry, onOpenSetup = onOpenSetup)
}

/** The screen without the ViewModel, so a screenshot test can show each state of [DeviceStatusSamples]. */
@Composable
internal fun DeviceStatusScreenContent(
    phase: DeviceStatusPhase,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenSetup: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    SettingsFrame(
        title = stringResource(R.string.nj_pages_device_status_row),
        snackbar = snackbar,
        onBack = onBack,
    ) {
        item(key = "device-status", contentType = "page") {
            DeviceStatusContent(
                phase = phase,
                onRetry = onRetry,
                onOpenSetup = onOpenSetup,
                modifier = Modifier.padding(horizontal = NjSpacing.m).njEnter(1),
            )
        }
    }
}
