// The file is named for the group of functions it holds; DiagnosticsSamples is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.diagnostics

import android.content.ClipData
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.components.NjChoiceRow
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjInfoBanner
import dev.nightjar.app.ui.theme.PreviewTheme
import java.io.File

/**
 * Build the diagnostics ZIP and hand it to the share sheet (03).
 *
 * The option is off by default and says what it adds. The dialog stays open while the bundle is built, then opens the
 * chooser; a failure is reported in the dialog instead of a silent no-op, because an unsupported-build user has no other
 * way to produce the profile data they were asked for.
 */
@Composable
fun SendDiagnosticsDialog(
    onDismiss: () -> Unit,
    viewModel: DiagnosticsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val close = {
        viewModel.reset()
        onDismiss()
    }

    LaunchedEffect(state.file) {
        val file = state.file ?: return@LaunchedEffect
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType(MIME)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = ClipData.newUri(context.contentResolver, "diagnostics", uri) }
        runCatching {
            context.startActivity(
                Intent
                    .createChooser(send, resources.getString(R.string.action_send_diagnostics))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        viewModel.consumeFile()
        close()
    }

    DiagnosticsDialogContent(
        state = state,
        onDismiss = close,
        onCreate = viewModel::create,
        onIncludeMessages = viewModel::onIncludeMessages,
    )
}

/**
 * The dialog itself, without the ViewModel and the share sheet, so a preview or a screenshot test can show each state
 * of [DiagnosticsSamples].
 *
 * A failure is a neutral note with one next action: the confirm button reads "Retry" and builds the file again.
 */
@Composable
fun DiagnosticsDialogContent(
    state: DiagnosticsUiState,
    onDismiss: () -> Unit,
    onCreate: () -> Unit,
    onIncludeMessages: (Boolean) -> Unit,
) {
    val retry = state.failed && !state.busy
    NjDialog(
        title = stringResource(R.string.dlg_19_title),
        text = stringResource(R.string.dlg_19_body),
        confirmText = stringResource(if (retry) R.string.action_retry else R.string.dlg_19_confirm),
        dismissText = stringResource(R.string.dlg_19_cancel),
        confirmEnabled = !state.busy && state.file == null,
        onDismiss = { if (!state.busy) onDismiss() },
        onConfirm = onCreate,
    ) {
        NjChoiceRow(
            title = stringResource(R.string.dlg_19_include_messages),
            selected = state.includeMessages,
            onSelect = { onIncludeMessages(!state.includeMessages) },
            supporting = stringResource(R.string.nj_pages_diag_include_sub),
            enabled = !state.busy && state.file == null,
        )
        when {
            state.busy -> {
                NjInfoBanner(text = stringResource(R.string.nj_pages_diag_progress))
            }

            state.file != null -> {
                NjInfoBanner(text = stringResource(R.string.nj_pages_diag_done))
            }

            state.failed -> {
                NjInfoBanner(
                    title = stringResource(R.string.nj_pages_diag_failed_title),
                    text = stringResource(R.string.diagnostics_failed),
                )
            }
        }
    }
}

/** One fixed state per case the dialog can show. The file of [done] is never opened. */
object DiagnosticsSamples {
    val idle = DiagnosticsUiState()
    val withMessages = DiagnosticsUiState(includeMessages = true)
    val progress = DiagnosticsUiState(includeMessages = true, busy = true)
    val done = DiagnosticsUiState(file = File("diagnostics.zip"))
    val failed = DiagnosticsUiState(includeMessages = true, failed = true)

    /** Name and state, in a fixed order, for a test that renders every case. */
    val all: List<Pair<String, DiagnosticsUiState>> =
        listOf(
            "idle" to idle,
            "with_messages" to withMessages,
            "progress" to progress,
            "done" to done,
            "failed" to failed,
        )
}

private const val MIME = "application/zip"

// ------------------------------------------------------------------ previews

@Preview(name = "Diagnostics dark")
@Composable
private fun DiagnosticsDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        DiagnosticsDialogContent(state = DiagnosticsUiState(), onDismiss = {}, onCreate = {}, onIncludeMessages = {})
    }
}

@Preview(name = "Diagnostics light, failed")
@Composable
private fun DiagnosticsLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) {
        DiagnosticsDialogContent(
            state = DiagnosticsSamples.failed,
            onDismiss = {},
            onCreate = {},
            onIncludeMessages = {},
        )
    }
}
