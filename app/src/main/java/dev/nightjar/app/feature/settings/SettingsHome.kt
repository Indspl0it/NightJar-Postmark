package dev.nightjar.app.feature.settings

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nightjar.app.BuildConfig
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.Retention
import dev.nightjar.app.core.settings.Settings
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.core.settings.UiMode
import dev.nightjar.app.ui.components.LocalNjBottomInset
import dev.nightjar.app.ui.components.NjCollapsedTitle
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLargeTitle
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSearchField
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.NjTopBarHeight
import dev.nightjar.app.ui.components.currentNjMotion
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.components.rememberNjTitleCollapsed
import dev.nightjar.app.ui.nav.Route
import dev.nightjar.app.ui.theme.LocalNjMotionPrefs
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme

/**
 * The frame of every settings screen: the large title as the first list item, [NjCollapsedTitle] on top when
 * the list scrolls, and the end of the list above the floating bar ([LocalNjBottomInset]). A sub-screen gives
 * [onBack], and its back bar always shows. The list bounces at its end only when "Bounce at list end" is on.
 */
@Composable
internal fun SettingsFrame(
    title: String,
    snackbar: SnackbarHostState,
    onBack: (() -> Unit)?,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    val collapsed by rememberNjTitleCollapsed(listState)
    val bounce = currentNjMotion().bounceAllowed(LocalNjMotionPrefs.current.bounce)
    Box(Modifier.fillMaxSize().background(NjTheme.roles.bg)) {
        // "Bounce at list end" off, or animations off: no overscroll effect at all (redesign 7.4).
        CompositionLocalProvider(LocalOverscrollFactory provides (if (bounce) LocalOverscrollFactory.current else null)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        top = if (onBack != null) NjTopBarHeight else NjSpacing.s,
                        bottom = LocalNjBottomInset.current + NjSpacing.l,
                    ),
                verticalArrangement = Arrangement.spacedBy(NjSpacing.s + 2.dp),
            ) {
                item(key = "title", contentType = "title") {
                    NjLargeTitle(title = title, modifier = Modifier.njEnter(0))
                }
                content()
            }
        }
        if (onBack != null || collapsed) {
            NjCollapsedTitle(
                title = title,
                collapsed = collapsed,
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopStart).background(NjTheme.roles.bg),
            )
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalNjBottomInset.current),
        )
    }
}

/**
 * The items of the Settings home: the search field, then one card for each [SettingsGroup] under its caption. A row
 * is an icon, a label, the value at the end and a chevron or a switch. The Display group starts with the theme as a
 * three-way choice. When [query] has a word, the cards hold the matching [results] instead, and a row from a
 * sub-screen opens that sub-screen.
 */
internal fun LazyListScope.settingsHomeItems(
    query: String,
    onQuery: (String) -> Unit,
    visible: List<SettingsRow>,
    results: List<SettingsRow>,
    env: SettingsEnv,
) {
    item(key = "search", contentType = "search") {
        NjSearchField(
            value = query,
            onValueChange = onQuery,
            placeholder = stringResource(R.string.nj_set_search_hint),
            modifier = Modifier.padding(horizontal = NjSpacing.m).njEnter(1),
        )
    }
    val searching = settingsSearchTerms(query).isNotEmpty()
    val rows = if (searching) results else visible.filter { it.page == SettingsPage.HOME }
    if (searching && rows.isEmpty()) {
        item(key = "no-results", contentType = "state") {
            NjEmptyState(
                title = stringResource(R.string.nj_set_search_empty_title),
                spoken = stringResource(R.string.nj_set_search_empty_body),
                icon = NjIcons.Search,
            )
        }
    }
    SettingsGroup.entries.forEachIndexed { index, group ->
        val groupRows = rows.filter { it.group == group }
        if (groupRows.isNotEmpty()) {
            item(key = "group-${group.name}", contentType = "group") {
                SettingsGroupCard(
                    group = group,
                    rows = groupRows,
                    env = env,
                    themeRow = !searching && group == SettingsGroup.APPEARANCE,
                    modifier = Modifier.padding(horizontal = NjSpacing.m).njEnter(index + 2),
                )
            }
        }
    }
}

/** The [rows] that match [query], by the title the user sees and the sentence about the row. */
@Composable
internal fun searchSettingsRows(
    rows: List<SettingsRow>,
    query: String,
): List<SettingsRow> {
    val titles = rows.map { rowTitle(it) }
    val descriptions = rows.map { row -> row.supporting?.let { stringResource(it) } }
    return filterSettingsRows(rows.indices.toList(), query, { titles[it] }, { descriptions[it] }).map { rows[it] }
}

@Composable
private fun SettingsGroupCard(
    group: SettingsGroup,
    rows: List<SettingsRow>,
    env: SettingsEnv,
    themeRow: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(stringResource(group.title))
        NjGroup {
            if (themeRow) {
                SettingsThemeRow(theme = env.settings.theme, onTheme = env.edit::setTheme)
                NjRowDivider()
            }
            rows.forEachIndexed { index, row ->
                if (index > 0) NjRowDivider()
                if (row.page == SettingsPage.HOME) HomeRow(row, env) else FoundRow(row, env)
            }
        }
    }
}

/** A search result from a sub-screen: the row title, the sub-screen name at the end, and a tap opens the sub-screen. */
@Composable
private fun FoundRow(
    row: SettingsRow,
    env: SettingsEnv,
) {
    SettingsNavRow(
        title = rowTitle(row),
        value = pageTitle(row.page),
        onClick = { env.navigate(row.page) },
    )
}

/** One row of the home. Switches change the setting at once; other rows open a picker, a dialog or a screen. */
@Composable
private fun HomeRow(
    row: SettingsRow,
    env: SettingsEnv,
) {
    val s = env.settings
    val vm = env.edit
    val title = rowTitle(row)
    val note = row.supporting?.let { stringResource(it) }
    val icon = rowIcon(row)
    when (row) {
        SettingsRow.NOTIFY_SUSPICIOUS -> {
            SettingsSwitchRow(title, s.notifySuspicious, vm::setNotifySuspicious, icon = icon, note = note)
        }

        SettingsRow.NOTIFY_NOTABLE -> {
            SettingsSwitchRow(title, s.notifyNotable, vm::setNotifyNotable, icon = icon, note = note)
        }

        SettingsRow.NOTIFY_CB -> {
            SettingsSwitchRow(title, s.notifyCb, vm::setNotifyCb, icon = icon, note = note)
        }

        SettingsRow.SAFE_MODE -> {
            SettingsSwitchRow(title, s.safeMode, { vm.setSafeMode(it) }, icon = icon, note = note)
        }

        SettingsRow.DEBUG_LOGGING -> {
            SettingsSwitchRow(title, s.debugLogging, vm::setDebugLogging, icon = icon, note = note)
        }

        SettingsRow.MODE -> {
            ModeRow(title, note, icon, env)
        }

        SettingsRow.RETENTION -> {
            RetentionRow(title, icon, env)
        }

        SettingsRow.VERSION -> {
            SettingsNavRow(title = title, onClick = null, icon = icon, value = BuildConfig.VERSION_NAME, mono = true)
        }

        SettingsRow.DELETE_ALL -> {
            SettingsNavRow(title = title, onClick = vm::requestDeleteAll, icon = icon, note = note)
        }

        else -> {
            SettingsNavRow(title = title, onClick = homeRowClick(row, env), icon = icon, value = rowValue(row, s), note = note)
        }
    }
}

/** The value at the end of a home row that opens a sub-screen: the main state of that sub-screen as a word or a number. */
@Composable
private fun rowValue(
    row: SettingsRow,
    settings: Settings,
): String? =
    when (row) {
        SettingsRow.NOTIFY_MORE -> {
            digestLabel(settings.notifyDigest)
        }

        SettingsRow.DETECTION -> {
            stringResource(R.string.v2set_value_detection, settings.detectSilentCount, settings.detectSilentWindowMin)
        }

        SettingsRow.SEVERITY -> {
            val changed = settings.severityOverrides.size
            if (changed == 0) stringResource(R.string.v2set_value_default) else stringResource(R.string.v2set_value_changed, changed)
        }

        SettingsRow.CELL -> {
            onOffLabel(settings.cbLog)
        }

        SettingsRow.OUTGOING -> {
            onOffLabel(settings.outgoingEnabled)
        }

        SettingsRow.PRIVACY -> {
            if (settings.appLock) {
                stringResource(R.string.v2set_value_lock_on, lockTimeoutLabel(settings.lockTimeout))
            } else {
                stringResource(R.string.v2set_value_lock_off)
            }
        }

        SettingsRow.APPEARANCE -> {
            stringResource(if (settings.dynamicColor) R.string.v2set_value_wallpaper else accentName(settings.accent))
        }

        else -> {
            null
        }
    }

@Composable
private fun onOffLabel(on: Boolean): String = stringResource(if (on) R.string.v2set_value_on else R.string.v2set_value_off)

/** What a tap on a home row that opens something does. */
private fun homeRowClick(
    row: SettingsRow,
    env: SettingsEnv,
): () -> Unit {
    val open: (Route) -> () -> Unit = { route -> { env.open(route) } }
    return when (row) {
        SettingsRow.EXPORT -> open(Route.Export)
        SettingsRow.VIEW_LOGS -> open(Route.Logs)
        SettingsRow.AUDIT_HISTORY -> open(Route.AuditHistory)
        SettingsRow.BLIND_SPOTS -> open(Route.BlindSpots)
        SettingsRow.REMOVE_MODULE -> env.edit::requestRemoveModule
        SettingsRow.RESTART_PHONE -> env.edit::requestRestartPhone
        SettingsRow.SHARE_DIAGNOSTICS -> env.system.onSendDiagnostics
        else -> ({ env.navigate(row.opens ?: row.page) })
    }
}

@Composable
private fun ModeRow(
    title: String,
    note: String?,
    icon: ImageVector?,
    env: SettingsEnv,
) {
    val modeOptions =
        listOf(
            NjOption(UiMode.SIMPLE, stringResource(R.string.mode_simple)),
            NjOption(UiMode.RESEARCHER, stringResource(R.string.mode_researcher)),
        )
    SettingsNavRow(
        title = title,
        icon = icon,
        value = modeOptions.first { it.value == env.settings.mode }.label,
        note = note,
        onClick = {
            env.pick(
                title = R.string.settings_group_mode,
                options = modeOptions,
                selected = env.settings.mode,
                onSelect = env.edit::requestMode,
            )
        },
    )
}

@Composable
private fun RetentionRow(
    title: String,
    icon: ImageVector?,
    env: SettingsEnv,
) {
    val retentionOptions =
        listOf(
            NjOption(Retention.DAYS_30, stringResource(R.string.settings_retention_30)),
            NjOption(Retention.DAYS_90, stringResource(R.string.settings_retention_90)),
            NjOption(Retention.DAYS_365, stringResource(R.string.settings_retention_365)),
            NjOption(Retention.FOREVER, stringResource(R.string.settings_retention_forever)),
        )
    SettingsNavRow(
        title = title,
        icon = icon,
        value = retentionLabel(env.settings.retention),
        onClick = {
            env.pick(
                title = R.string.settings_data_retentiondays,
                options = retentionOptions,
                selected = env.settings.retention,
                onSelect = env.edit::requestRetention,
            )
        },
    )
}

/** The title of [row] as the user sees it. */
@Composable
private fun rowTitle(row: SettingsRow): String = stringResource(row.title)

/** The icon of a home row. Rows on a sub-screen have no icon. */
private fun rowIcon(row: SettingsRow): ImageVector? =
    when (row) {
        SettingsRow.APPEARANCE -> NjIcons.Appearance
        SettingsRow.MODE -> NjIcons.Gear
        SettingsRow.NOTIFY_SUSPICIOUS -> NjLineIcons.Suspicious
        SettingsRow.SEVERITY -> NjIcons.Warning
        SettingsRow.NOTIFY_NOTABLE -> NjIcons.Diamond
        SettingsRow.SAFE_MODE -> NjLineIcons.SafeMode
        SettingsRow.BLIND_SPOTS -> NjLineIcons.Hidden
        SettingsRow.NOTIFY_CB, SettingsRow.CELL -> NjIcons.Broadcast
        SettingsRow.NOTIFY_MORE -> NjIcons.Bell
        SettingsRow.DETECTION -> NjIcons.Tune
        SettingsRow.OUTGOING, SettingsRow.SHARE_DIAGNOSTICS -> NjIcons.Send
        SettingsRow.EXPORT -> NjLineIcons.Export
        SettingsRow.PRIVACY -> NjLineIcons.Lock
        SettingsRow.RETENTION -> NjIcons.Database
        SettingsRow.DELETE_ALL -> NjLineIcons.Delete
        SettingsRow.REMOVE_MODULE, SettingsRow.RESTART_PHONE -> NjIcons.Tools
        SettingsRow.DEBUG_LOGGING -> NjLineIcons.Code
        SettingsRow.VIEW_LOGS -> NjIcons.Inbox
        SettingsRow.AUDIT_HISTORY -> NjLineIcons.Reviewed
        SettingsRow.DEVICE_STATUS -> NjLineIcons.Status
        SettingsRow.VERSION -> NjLineIcons.Info
        else -> null
    }

// ------------------------------------------------------------------ previews

@Composable
private fun SettingsHomePreviewContent() {
    Column(
        Modifier.background(NjTheme.roles.bg).padding(vertical = NjSpacing.m),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.s + 2.dp),
    ) {
        NjLargeTitle(title = stringResource(R.string.screen_s10))
        NjSearchField(
            value = "",
            onValueChange = {},
            placeholder = stringResource(R.string.nj_set_search_hint),
            modifier = Modifier.padding(horizontal = NjSpacing.m),
        )
        Column(Modifier.padding(horizontal = NjSpacing.m), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            NjSectionHeader(stringResource(R.string.v2set_group_alerts))
            NjGroup {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_notify_suspicious),
                    checked = true,
                    onCheckedChange = {},
                    icon = NjLineIcons.Suspicious,
                )
                NjRowDivider()
                SettingsNavRow(
                    title = stringResource(R.string.nj_set_row_notify_more),
                    icon = NjIcons.Bell,
                    value = stringResource(R.string.settings_digest_weekly),
                    onClick = {},
                )
            }
            NjSectionHeader(stringResource(R.string.v2set_group_data))
            NjGroup {
                SettingsNavRow(
                    title = stringResource(R.string.v2set_row_keep_history),
                    icon = NjIcons.Database,
                    value = stringResource(R.string.settings_retention_90),
                    onClick = {},
                )
                NjRowDivider()
                SettingsNavRow(title = stringResource(R.string.settings_export), icon = NjLineIcons.Export, onClick = {})
            }
            NjSectionHeader(stringResource(R.string.v2set_group_display))
            NjGroup {
                SettingsThemeRow(theme = ThemeMode.SYSTEM, onTheme = {})
                NjRowDivider()
                SettingsNavRow(
                    title = stringResource(R.string.settings_group_mode),
                    icon = NjIcons.Gear,
                    value = stringResource(R.string.mode_simple),
                    onClick = {},
                )
            }
        }
    }
}

@Preview(name = "Settings home dark", widthDp = 400)
@Composable
private fun SettingsHomeDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { SettingsHomePreviewContent() }
}

@Preview(name = "Settings home light", widthDp = 400)
@Composable
private fun SettingsHomeLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { SettingsHomePreviewContent() }
}
