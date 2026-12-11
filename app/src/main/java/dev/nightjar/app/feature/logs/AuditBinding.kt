package dev.nightjar.app.feature.logs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.data.audit.AuditAction

/** What the user can do on the audit list. Each function does nothing by default, for previews and screenshot tests. */
internal interface AuditActions {
    /** Shows the records of [action] only, or all records for null. */
    fun onSelect(action: AuditAction?) = Unit

    /** Loads the next page of older records. */
    fun onLoadMore() = Unit

    /** Reads the records again after a failure. */
    fun onRetry() = Unit

    /** No action has an effect. */
    object None : AuditActions
}

/** The audit list state and its actions, for Audit history and for the Audit source of Logs. */
internal class AuditBinding(
    val state: AuditUiState,
    val actions: AuditActions,
)

/** Reads the audit list from [viewModel]. Call it only while the list is on the screen, so the list loads on demand. */
@Composable
internal fun auditBinding(viewModel: AuditViewModel = hiltViewModel()): AuditBinding {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions =
        remember(viewModel) {
            object : AuditActions {
                override fun onSelect(action: AuditAction?) = viewModel.select(action)

                override fun onLoadMore() = viewModel.loadMore()

                override fun onRetry() = viewModel.retry()
            }
        }
    return AuditBinding(state, actions)
}
