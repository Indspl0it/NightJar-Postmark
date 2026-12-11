// The file is named for the group of functions it holds; LogsActions is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.logs

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.log.LogLevel
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.feature.rules.ToolScreen
import dev.nightjar.app.feature.rules.toolCard
import dev.nightjar.app.ui.components.LocalNjBottomInset
import dev.nightjar.app.ui.components.NjAccessState
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjErrorState
import dev.nightjar.app.ui.components.NjFilterChips
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjLoadingState
import dev.nightjar.app.ui.components.NjMenuItem
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjOverflowMenu
import dev.nightjar.app.ui.components.NjSearchField
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.components.njGroupedItem
import dev.nightjar.app.ui.nav.NavActions
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.PreviewTheme
import kotlinx.coroutines.launch
import java.io.File

/** What the user can do on the Logs screen. Each function does nothing by default, for previews and screenshot tests. */
internal interface LogsActions {
    fun onTab(tab: LogTab) = Unit

    fun onLevel(
        level: LogLevel,
        enabled: Boolean,
    ) = Unit

    fun onQuery(query: String) = Unit

    fun onResetFilters() = Unit

    fun onRefresh() = Unit

    fun onPaused(paused: Boolean) = Unit

    fun onFollow(follow: Boolean) = Unit

    /** Copies [lines], the lines that the filters show. */
    fun onCopy(lines: List<LogLine>) = Unit

    fun onShare() = Unit

    fun onExport() = Unit

    /** No action has an effect. */
    object None : LogsActions
}

/** Logs: the module log, the app log, the framework log and the audit list, selected with the source chips. */
@Composable
fun LogsScreen(actions: NavActions) {
    val viewModel: LogsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) viewModel.exportTo(uri)
        }

    LaunchedEffect(viewModel, context, resources) {
        viewModel.events.collect { event ->
            val message =
                when (event) {
                    LogsEvent.Exported -> {
                        R.string.log_exported
                    }

                    LogsEvent.Failed -> {
                        R.string.log_export_failed
                    }

                    LogsEvent.ShareFailed -> {
                        R.string.log_share_failed
                    }

                    is LogsEvent.ShareReady -> {
                        val shown = shareLogFile(context, event.file, resources.getString(R.string.log_share_title))
                        if (shown) null else R.string.log_share_failed
                    }
                }
            if (message != null) snackbar.showSnackbar(resources.getString(message))
        }
    }

    val logActions =
        remember(viewModel, context, resources, snackbar, scope, exportLauncher) {
            object : LogsActions {
                override fun onTab(tab: LogTab) = viewModel.selectTab(tab)

                override fun onLevel(
                    level: LogLevel,
                    enabled: Boolean,
                ) = viewModel.toggleLevel(level, enabled)

                override fun onQuery(query: String) = viewModel.setQuery(query)

                override fun onResetFilters() = viewModel.resetFilters()

                override fun onRefresh() = viewModel.reload()

                override fun onPaused(paused: Boolean) = viewModel.setPaused(paused)

                override fun onFollow(follow: Boolean) = viewModel.setFollow(follow)

                override fun onCopy(lines: List<LogLine>) {
                    if (lines.isEmpty()) return
                    val clip = logClip(lines)
                    val copied = copyLogText(context, resources.getString(R.string.log_clip_label), clip.text)
                    val message =
                        when {
                            !copied -> resources.getString(R.string.log_copy_failed)
                            clip.partial -> resources.getString(R.string.log_copied_partial, clip.lines, clip.total)
                            else -> resources.getString(R.string.log_copied)
                        }
                    scope.launch { snackbar.showSnackbar(message) }
                }

                override fun onShare() = viewModel.share()

                override fun onExport() = exportLauncher.launch(EXPORT_FILE_NAME)
            }
        }

    // The audit list loads only when its source is selected.
    val audit = if (state.tab == LogTab.AUDIT) auditBinding() else null

    LogsContent(
        state = state,
        audit = audit,
        logActions = logActions,
        onBack = { actions.back() },
        snackbar = snackbar,
    )
}

/**
 * The Logs screen for a fixed [state]. [audit] is the audit list for the Audit source, or null for a log source.
 * Screenshot tests call it with the states of [LogsSamples].
 */
@Composable
internal fun LogsContent(
    state: LogsUiState,
    audit: AuditBinding?,
    logActions: LogsActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val visible = state.visibleLines
    val body = logBody(state)
    val isLog = state.tab != LogTab.AUDIT
    val showsLines = isLog && body == LogBody.LINES
    val listState = rememberLazyListState()
    LogFollowEffect(
        listState = listState,
        enabled = showsLines && state.live,
        follow = state.follow,
        newestId = visible.firstOrNull()?.id,
        onFollow = logActions::onFollow,
    )
    val tabOptions = LogTab.entries.map { NjOption(it, tabLabel(it)) }
    val levelOptions = LogLevel.entries.map { NjOption(it, levelLabel(it)) }
    val companionLabel = tabLabel(LogTab.COMPANION)
    // The button hides while a snackbar shows, so it never covers the snackbar.
    val showsFollowButton = showsLines && state.live && !state.follow && snackbar.currentSnackbarData == null
    ToolScreen(
        title = stringResource(R.string.screen_s12),
        onBack = onBack,
        modifier = modifier,
        snackbar = snackbar,
        listState = listState,
        listEndGap = if (showsFollowButton) NjSpacing.l + NjSize.touchTarget + NjSpacing.m else NjSpacing.l,
        actions = {
            if (isLog) LogsMenu(visible = visible, logActions = logActions)
        },
        floating = {
            if (showsFollowButton) {
                NjTonalButton(
                    text = stringResource(R.string.log_follow),
                    onClick = { logActions.onFollow(true) },
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = LocalNjBottomInset.current + NjSpacing.m),
                )
            }
        },
    ) {
        item(key = "source", contentType = "chips") {
            // One source at a time: a tap on a chip selects its source.
            NjFilterChips(
                options = tabOptions,
                selected = setOf(state.tab),
                onToggle = logActions::onTab,
                modifier = Modifier.toolCard().njEnter(1),
            )
        }
        if (isLog) {
            logItems(
                state = state,
                body = body,
                levelOptions = levelOptions,
                companionLabel = companionLabel,
                logActions = logActions,
            )
        } else if (audit != null) {
            auditItems(state = audit.state, actions = audit.actions, firstIndex = 2)
        }
    }
}

/** What the list shows below the source chips for a log source. */
private enum class LogBody {
    NEEDS_ROOT,
    NO_MODULE_LOG,
    FAILED,
    LOADING,
    EMPTY,
    LINES,
}

private fun logBody(state: LogsUiState): LogBody =
    when {
        state.companionNeedsRoot -> LogBody.NEEDS_ROOT
        state.tab == LogTab.PAYLOAD && state.payloadUnavailable && !state.loading -> LogBody.NO_MODULE_LOG
        state.loadFailed -> LogBody.FAILED
        state.loading && state.lines.isEmpty() -> LogBody.LOADING
        state.emptyReason != null -> LogBody.EMPTY
        else -> LogBody.LINES
    }

/**
 * The list item index of the status row, the last item before the lines: title, source chips, level chips, search field,
 * status row. The list is "at the newest line" while its first visible item is this row or an item before it.
 */
private const val LOG_ANCHOR_INDEX = 4

/**
 * Keeps [follow] and the scroll position in agreement while lines arrive.
 *
 * The list is newest first, so new lines go in below the status row. While the first visible item is the status row or
 * an item before it, the list keeps that item in place and the new lines show without a scroll. When a scroll ends on
 * older lines, following stops; when a scroll ends at the top again, following starts. When following starts from older
 * lines (the "Show newest lines" button, or a new source), the list goes back to the status row.
 */
@Composable
private fun LogFollowEffect(
    listState: LazyListState,
    enabled: Boolean,
    follow: Boolean,
    newestId: Long?,
    onFollow: (Boolean) -> Unit,
) {
    if (!enabled) return
    val currentFollow by rememberUpdatedState(follow)
    val currentOnFollow by rememberUpdatedState(onFollow)
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) {
                val atNewest = listState.firstVisibleItemIndex <= LOG_ANCHOR_INDEX
                if (atNewest != currentFollow) currentOnFollow(atNewest)
            }
        }
    }
    LaunchedEffect(listState, follow, newestId) {
        // Never move the list under the finger: a scroll in progress decides for itself when it ends.
        if (follow && !listState.isScrollInProgress && listState.firstVisibleItemIndex > LOG_ANCHOR_INDEX) {
            listState.scrollToItem(LOG_ANCHOR_INDEX)
        }
    }
}

/** The top-right menu: copy, share and export of the lines that the filters show. Masked values stay masked. */
@Composable
private fun LogsMenu(
    visible: List<LogLine>,
    logActions: LogsActions,
) {
    val hasLines = visible.isNotEmpty()
    NjOverflowMenu(contentDescription = stringResource(R.string.action_more)) { close ->
        NjMenuItem(
            text = stringResource(R.string.log_copy_lines),
            icon = NjLineIcons.Copy,
            onClick = {
                close()
                logActions.onCopy(visible)
            },
            enabled = hasLines,
        )
        NjMenuItem(
            text = stringResource(R.string.log_share_lines),
            icon = NjIcons.Send,
            onClick = {
                close()
                logActions.onShare()
            },
            enabled = hasLines,
        )
        NjMenuItem(
            text = stringResource(R.string.log_export),
            icon = NjLineIcons.Export,
            onClick = {
                close()
                logActions.onExport()
            },
            enabled = hasLines,
        )
    }
}

/**
 * The items of a log source: the level chips, the search field and the status row, then the lines or the state that
 * replaces them. A state that no filter can change (no root, no module log, a failed read) shows without the filters.
 */
private fun LazyListScope.logItems(
    state: LogsUiState,
    body: LogBody,
    levelOptions: List<NjOption<LogLevel>>,
    companionLabel: String,
    logActions: LogsActions,
) {
    val visible = state.visibleLines
    if (body == LogBody.LOADING || body == LogBody.EMPTY || body == LogBody.LINES) {
        item(key = "levels", contentType = "chips") {
            NjFilterChips(
                options = levelOptions,
                selected = state.levels,
                onToggle = { level -> logActions.onLevel(level, level !in state.levels) },
                modifier = Modifier.toolCard().njEnter(2),
            )
        }
        item(key = "search", contentType = "search") {
            NjSearchField(
                value = state.query,
                onValueChange = logActions::onQuery,
                placeholder = stringResource(R.string.log_search),
                modifier = Modifier.toolCard().njEnter(3),
            )
        }
        item(key = "status", contentType = "status") {
            LogStatusRow(state = state, count = visible.size, logActions = logActions, modifier = Modifier.njEnter(4))
        }
    }
    when (body) {
        LogBody.NEEDS_ROOT -> {
            item(key = "companion-root", contentType = "state") {
                NjAccessState(
                    title = companionLabel,
                    body = stringResource(R.string.log_companion_root),
                    actionLabel = stringResource(R.string.log_refresh),
                    onAction = logActions::onRefresh,
                    modifier = Modifier.toolCard().njEnter(2),
                )
            }
        }

        LogBody.NO_MODULE_LOG -> {
            item(key = "payload-missing", contentType = "state") {
                NjEmptyState(
                    title = stringResource(R.string.log_payload_title),
                    body = stringResource(R.string.log_payload_missing),
                    icon = NjIcons.Database,
                    actionLabel = stringResource(R.string.log_refresh),
                    onAction = logActions::onRefresh,
                    modifier = Modifier.njEnter(2),
                )
            }
        }

        LogBody.FAILED -> {
            item(key = "log-error", contentType = "state") {
                NjErrorState(
                    title = stringResource(R.string.log_error_title),
                    body = stringResource(R.string.log_error_body),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = logActions::onRefresh,
                    modifier = Modifier.toolCard().njEnter(2),
                )
            }
        }

        LogBody.LOADING -> {
            item(key = "log-loading", contentType = "state") {
                NjLoadingState(modifier = Modifier.toolCard(), rows = LOADING_ROWS)
            }
        }

        LogBody.EMPTY -> {
            item(key = "log-empty", contentType = "state") {
                LogEmpty(
                    reason = state.emptyReason ?: LogEmptyReason.NO_LINES,
                    logActions = logActions,
                    modifier = Modifier.njEnter(5),
                )
            }
        }

        LogBody.LINES -> {
            // One list item for each line, so a long log stays lazy. The id of a line is its key, so new lines at the
            // top do not recompose the lines that are already on the screen.
            items(count = visible.size, key = { visible[it].id }, contentType = { "log-line" }) { index ->
                LogRow(
                    line = visible[index],
                    modifier =
                        Modifier
                            .padding(
                                start = NjSpacing.m,
                                end = NjSpacing.m,
                                top = if (index == 0) NjSpacing.s else NjSpacing.groupGap,
                            ).njGroupedItem(index, visible.size),
                )
            }
        }
    }
}

/** The line count, with "Paused" while the live reading is stopped, and the one control of the source. */
@Composable
private fun LogStatusRow(
    state: LogsUiState,
    count: Int,
    logActions: LogsActions,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val lines = pluralStringResource(R.plurals.log_lines, count, count)
    val paused = state.live && state.paused
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NjSize.touchTarget)
                .padding(start = NjSpacing.m + NjSpacing.xs, end = NjSpacing.xs, top = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (paused) stringResource(R.string.log_paused_lines, lines) else lines,
            style = NjType.sub,
            color = if (paused) roles.tx else roles.mu,
            modifier = Modifier.weight(1f),
        )
        when {
            // The framework log needs a root call for each read, so the user asks for it.
            !state.live -> NjTextButton(text = stringResource(R.string.log_refresh), onClick = logActions::onRefresh)

            state.paused -> NjTextButton(text = stringResource(R.string.log_resume), onClick = { logActions.onPaused(false) })

            else -> NjTextButton(text = stringResource(R.string.log_pause), onClick = { logActions.onPaused(true) })
        }
    }
}

/** The empty state for [reason]: what is empty, and the action that changes it. */
@Composable
private fun LogEmpty(
    reason: LogEmptyReason,
    logActions: LogsActions,
    modifier: Modifier = Modifier,
) {
    if (reason == LogEmptyReason.NO_LINES) {
        NjEmptyState(
            title = stringResource(R.string.screen_s12),
            body = stringResource(R.string.log_empty_file),
            actionLabel = stringResource(R.string.log_refresh),
            onAction = logActions::onRefresh,
            modifier = modifier,
        )
        return
    }
    NjEmptyState(
        title = stringResource(R.string.log_empty_title),
        body =
            stringResource(
                when (reason) {
                    LogEmptyReason.NO_LEVEL -> R.string.log_empty_no_level
                    LogEmptyReason.SEARCH -> R.string.log_empty_search
                    LogEmptyReason.LEVELS, LogEmptyReason.NO_LINES -> R.string.log_empty_levels
                },
            ),
        icon = NjIcons.Search,
        actionLabel = stringResource(R.string.action_clear_filters),
        onAction = logActions::onResetFilters,
        modifier = modifier,
    )
}

/**
 * One monospace line on its own surface: time, level letter, tag, message. The level shows as its letter; an error or
 * a warning has the letter in the main text colour and in bold. No level has a colour of its own.
 */
@Composable
private fun LogRow(
    line: LogLine,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val muted = roles.mu
    val strong = roles.tx
    val text =
        remember(line, muted, strong) {
            buildAnnotatedString {
                val time = line.at.substringAfter('T', line.at).take(TIME_CHARS)
                if (time.isNotEmpty()) {
                    withStyle(SpanStyle(color = muted)) {
                        append(time)
                        append(' ')
                    }
                }
                line.level?.let { level ->
                    val marked = level == LogLevel.E || level == LogLevel.W
                    // The monospace family has no medium weight, so the mark is bold.
                    val style =
                        if (marked) SpanStyle(color = strong, fontWeight = FontWeight.Bold) else SpanStyle(color = muted)
                    withStyle(style) {
                        append(level.letter)
                        append(' ')
                    }
                }
                if (line.tag.isNotEmpty()) {
                    withStyle(SpanStyle(color = muted)) {
                        append(line.tag)
                        append(' ')
                    }
                }
                append(line.message)
            }
        }
    Text(
        text = text,
        style = NjType.mono,
        color = strong,
        modifier = modifier.fillMaxWidth().padding(horizontal = LogRowPaddingHorizontal, vertical = LogRowPaddingVertical),
    )
}

private const val TIME_CHARS = 12
private const val LOADING_ROWS = 4
private const val EXPORT_FILE_NAME = "nightjar-logs.txt"
private val LogRowPaddingHorizontal = 14.dp
private val LogRowPaddingVertical = 8.dp

/** Puts [text] on the clipboard as sensitive text. False when the clipboard did not take it. */
private fun copyLogText(
    context: Context,
    label: String,
    text: String,
): Boolean =
    runCatching {
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return false
        // Masked, but still private: Android 13+ then hides the text in the clipboard preview.
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        manager.setPrimaryClip(clip)
    }.isSuccess

/** Opens the share sheet for [file] with a temporary read grant. False when no share sheet opened. */
private fun shareLogFile(
    context: Context,
    file: File,
    title: String,
): Boolean =
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = ClipData.newUri(context.contentResolver, title, uri) }
        context.startActivity(Intent.createChooser(send, title))
    }.isSuccess

@Composable
private fun tabLabel(tab: LogTab): String =
    stringResource(
        when (tab) {
            LogTab.PAYLOAD -> R.string.log_tab_payload
            LogTab.APP -> R.string.log_tab_app
            LogTab.COMPANION -> R.string.log_tab_companion
            LogTab.AUDIT -> R.string.log_tab_audit
        },
    )

/** The level chip text: the full level name, so TalkBack reads "Warnings", not "W". */
@Composable
private fun levelLabel(level: LogLevel): String =
    stringResource(
        when (level) {
            LogLevel.E -> R.string.log_level_errors
            LogLevel.W -> R.string.log_level_warnings
            LogLevel.I -> R.string.log_level_info
            LogLevel.D -> R.string.log_level_debug
        },
    )

// ------------------------------------------------------------------ previews

@Composable
private fun PreviewLogs(state: LogsUiState) {
    LogsContent(state = state, audit = null, logActions = LogsActions.None, onBack = {})
}

@Preview(name = "Logs dark", widthDp = 400, heightDp = 700)
@Composable
private fun LogsDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewLogs(LogsSamples.ready) }
}

@Preview(name = "Logs light", widthDp = 400, heightDp = 700)
@Composable
private fun LogsLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { PreviewLogs(LogsSamples.ready) }
}

@Preview(name = "Logs empty dark", widthDp = 400, heightDp = 640)
@Composable
private fun LogsEmptyDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewLogs(LogsSamples.empty) }
}
