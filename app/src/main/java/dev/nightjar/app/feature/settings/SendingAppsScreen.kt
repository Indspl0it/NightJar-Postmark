// The file is named for the group of functions it holds; SendingAppsSamples is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.settings

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.SendingApp
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.feature.known.AppIcon
import dev.nightjar.app.feature.known.rememberAppVisual
import dev.nightjar.app.feature.rules.ToolGroupRow
import dev.nightjar.app.feature.rules.ToolRowPosition
import dev.nightjar.app.feature.rules.ToolScreen
import dev.nightjar.app.feature.rules.toolCard
import dev.nightjar.app.feature.rules.toolLoading
import dev.nightjar.app.ui.components.NjCaption
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.nav.NavActions
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme

/** "Apps that send SMS": the apps that sent SMS, each with a "Block sending" switch. */
@Composable
fun SendingAppsScreen(
    actions: NavActions,
    viewModel: SendingAppsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val saveFailed = stringResource(R.string.settings_save_failed)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                SendingAppsEvent.SaveFailed -> snackbar.showSnackbar(saveFailed)
            }
        }
    }
    SendingAppsContent(
        state = state,
        snackbar = snackbar,
        onBack = { actions.back() },
        onSwitch = viewModel::onSwitch,
    )
    state.confirmBlock?.let { packageName ->
        val label = rememberAppInfo(packageName).label
        NjDialog(
            title = stringResource(R.string.settings_sending_apps_block_title, label),
            text =
                listOfNotNull(
                    stringResource(R.string.settings_sending_apps_block_body),
                    stringResource(R.string.settings_sending_apps_block_default).takeIf { state.confirmDefaultSmsApp },
                ).joinToString("\n\n"),
            confirmText = stringResource(R.string.settings_sending_apps_block_confirm),
            destructive = true,
            onDismiss = viewModel::dismissBlock,
            onConfirm = viewModel::confirmBlock,
        )
    }
}

/** The stateless screen. Screenshot tests render it with a state from [SendingAppsSamples]. */
@Composable
internal fun SendingAppsContent(
    state: SendingAppsUiState,
    snackbar: SnackbarHostState?,
    onBack: () -> Unit,
    onSwitch: (packageName: String, block: Boolean) -> Unit,
) {
    val title = stringResource(R.string.settings_sending_apps)
    ToolScreen(title = title, onBack = onBack, snackbar = snackbar) {
        item(key = "intro") {
            NjCaption(stringResource(R.string.settings_sending_apps_intro), Modifier.toolCard().njEnter(1))
        }
        when {
            state.loading -> {
                toolLoading(3)
            }

            state.apps.isEmpty() -> {
                item(key = "empty") {
                    NjEmptyState(
                        title = title,
                        body = stringResource(R.string.settings_sending_apps_empty),
                        modifier = Modifier.njEnter(2),
                    )
                }
            }

            else -> {
                itemsIndexed(state.apps, key = { _, app -> "app-" + app.packageName }) { index, app ->
                    ToolGroupRow(position = ToolRowPosition.of(index, state.apps.size), modifier = Modifier.njEnter(2 + index)) {
                        SendingAppRow(app = app, onSwitch = onSwitch)
                    }
                }
            }
        }
    }
}

/** One app: icon, label, how many SMS it sent and when it sent the last one, and the "Block sending" switch. */
@Composable
private fun SendingAppRow(
    app: SendingApp,
    onSwitch: (packageName: String, block: Boolean) -> Unit,
) {
    val info = rememberAppInfo(app.packageName)
    val last = app.lastSentWall
    val sent =
        if (last != null) {
            pluralStringResource(R.plurals.settings_sending_apps_sent, app.count, app.count, UiFormat.dateTime(last))
        } else {
            stringResource(R.string.settings_sending_apps_none_stored)
        }
    val blocked = stringResource(R.string.settings_sending_apps_blocked).takeIf { app.blocked }
    NjListRow(
        title = info.label,
        supporting = listOfNotNull(sent, blocked).joinToString("\n"),
        leading = {
            AppIcon(info.icon) {
                Icon(NjIcons.Send, contentDescription = null, tint = NjTheme.roles.mu, modifier = Modifier.size(FALLBACK_GLYPH))
            }
        },
        trailing = { Switch(checked = app.blocked, onCheckedChange = null) },
        modifier =
            Modifier.toggleable(
                value = app.blocked,
                role = Role.Switch,
                onValueChange = { block -> onSwitch(app.packageName, block) },
            ),
    )
}

/** The label and the icon of an app. An app that is not installed any more shows its package name and no icon. */
private class AppInfo(
    val label: String,
    val icon: ImageBitmap?,
)

/**
 * The label and icon come from the shared, bounded cache, which decodes each icon one time on the IO dispatcher.
 * The package name shows until the label is read. A recomposition does not read the app again.
 */
@Composable
private fun rememberAppInfo(packageName: String): AppInfo {
    val visual = rememberAppVisual(packageName)
    return AppInfo(label = visual.label ?: packageName, icon = visual.icon)
}

/** The glyph that stands in for an app with no icon. It is smaller than the icon box, as a launcher icon's art is. */
private val FALLBACK_GLYPH = 24.dp

// ------------------------------------------------------------------ previews

/** Fixed states for previews and screenshot tests. The package names are synthetic. */
internal object SendingAppsSamples {
    val Loading = SendingAppsUiState(loading = true)
    val Empty = SendingAppsUiState(loading = false)
    val Ready =
        SendingAppsUiState(
            loading = false,
            apps =
                listOf(
                    SendingApp("com.example.messages", lastSentWall = 1_762_300_000_000L, count = 12, blocked = false),
                    SendingApp("com.example.tracker", lastSentWall = 1_762_200_000_000L, count = 1, blocked = true),
                    SendingApp("com.example.removed", lastSentWall = null, count = 0, blocked = true),
                ),
        )
}

@Preview(name = "sending apps dark")
@Composable
private fun SendingAppsDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        SendingAppsContent(state = SendingAppsSamples.Ready, snackbar = null, onBack = {}, onSwitch = { _, _ -> })
    }
}

@Preview(name = "sending apps empty light")
@Composable
private fun SendingAppsEmptyPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) {
        SendingAppsContent(state = SendingAppsSamples.Empty, snackbar = null, onBack = {}, onSwitch = { _, _ -> })
    }
}

@Preview(name = "sending apps loading dark")
@Composable
private fun SendingAppsLoadingPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        SendingAppsContent(state = SendingAppsSamples.Loading, snackbar = null, onBack = {}, onSwitch = { _, _ -> })
    }
}
