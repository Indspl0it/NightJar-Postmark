package dev.nightjar.app.feature.messages

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.text.genericTitle
import dev.nightjar.app.domain.text.simDisplay
import dev.nightjar.app.ui.components.LocalNjInSheet
import dev.nightjar.app.ui.components.NjBottomSheet
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.NjSwitchRow
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.NjTextField
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.text.LocalStrings
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.app.ui.theme.SeverityTokens
import dev.nightjar.app.ui.time.LocalNjTime
import dev.nightjar.app.ui.time.rememberNjToday
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Severity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * The calendar of the composition: today and the time zone from [LocalNjTime], and the first day of the week of the
 * locale of the screen. It changes at midnight and with the time zone, so a relative date filter follows the day.
 */
@Composable
internal fun rememberFeedCalendar(): FeedCalendar {
    val today = rememberNjToday()
    val zone = LocalNjTime.current.zone
    val locale = LocalConfiguration.current.locales[0]
    return remember(today, zone, locale) { FeedCalendar(today, zone, firstDayOfWeek(locale)) }
}

/**
 * The filter of Messages, presented over the list as an [NjBottomSheet]. Home also opens it: [onApplied] runs after
 * "Show", so Home can open Messages. [onDismiss] runs when the user closes the sheet.
 */
@Composable
fun FilterScreen(
    onDismiss: () -> Unit,
    onApplied: () -> Unit = onDismiss,
    viewModel: FilterViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val applied by rememberUpdatedState(onApplied)
    val calendar = rememberFeedCalendar()
    // The sheet leaves the composition when it closes, so this flag is new for each opening and kept on rotation.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(calendar) {
        if (!opened) {
            viewModel.onAction(FilterAction.Open(calendar))
            opened = true
        } else {
            // A new day or a new time zone while the sheet is open: the draft keeps its relative dates current.
            viewModel.onAction(FilterAction.SetCalendar(calendar))
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                FilterEvent.Applied -> applied()
            }
        }
    }
    FilterSheet(state = state, onAction = viewModel::onAction, onDismiss = onDismiss)
    if (state.saveDialogOpen) {
        NjDialog(
            title = stringResource(R.string.filter_save_view),
            confirmText = stringResource(R.string.action_save),
            onConfirm = { viewModel.onAction(FilterAction.SaveView) },
            onDismiss = { viewModel.onAction(FilterAction.CloseSaveDialog) },
        ) {
            NjTextField(
                value = state.saveName,
                onValueChange = { viewModel.onAction(FilterAction.SaveName(it)) },
                label = stringResource(R.string.filter_view_name),
            )
        }
    }
}

/**
 * The stateless filter sheet: the filter groups, or the month of "Pick dates", above the two buttons that stay at
 * the bottom. [moreOpen] and [typesExpanded] are the folds at the first draw, and [scrollState] the scroll position
 * of the groups; a preview or a screenshot test sets them.
 */
@Composable
fun FilterSheet(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
    onDismiss: () -> Unit,
    moreOpen: Boolean = false,
    typesExpanded: Boolean = false,
    scrollState: ScrollState = rememberScrollState(),
) {
    NjBottomSheet(
        onDismiss = onDismiss,
        scrollState = scrollState,
        footer = { FilterFooter(state, onAction) },
    ) {
        FilterBody(state, onAction, moreOpen, typesExpanded)
    }
}

/**
 * The content of the filter sheet without the sheet, on the sheet colour: for a preview and a screenshot test that
 * draw it as a page.
 */
@Composable
fun FilterContent(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
    moreOpen: Boolean = false,
    typesExpanded: Boolean = false,
) {
    CompositionLocalProvider(LocalNjInSheet provides true) {
        Column(Modifier.fillMaxWidth().background(NjTheme.roles.s1).padding(top = NjSpacing.s)) {
            FilterBody(state, onAction, moreOpen, typesExpanded)
            FilterFooter(state, onAction)
        }
    }
}

@Composable
private fun FilterBody(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
    moreOpen: Boolean,
    typesExpanded: Boolean,
) {
    when (state.page) {
        FilterPage.FILTERS -> FilterGroups(state, onAction, moreOpen, typesExpanded)
        FilterPage.DATES -> DatePickerPage(state, onAction)
    }
}

/** The two buttons at the bottom of the sheet: "Clear" and "Show N", or "Cancel" and the picked dates. */
@Composable
private fun ColumnScope.FilterFooter(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
) {
    if (state.writeFailed) {
        Text(
            stringResource(R.string.change_failed),
            style = MaterialTheme.typography.bodySmall,
            color = NjTheme.roles.tx,
            modifier = Modifier.padding(horizontal = NjSpacing.m).padding(top = NjSpacing.s),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = NjSpacing.m).padding(top = NjSpacing.s, bottom = NjSpacing.m),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        when (state.page) {
            FilterPage.FILTERS -> {
                val count = state.matchCount
                val spoken = if (count != null) pluralStringResource(R.plurals.ml_sheet_show_cd, count, count) else null
                NjTonalButton(
                    text = stringResource(R.string.msgs_filters_clear),
                    onClick = { onAction(FilterAction.Reset) },
                    modifier = Modifier.weight(1f),
                )
                NjPrimaryButton(
                    text =
                        if (count != null) {
                            stringResource(R.string.ml_sheet_show, count)
                        } else {
                            stringResource(R.string.ml_sheet_show_plain)
                        },
                    onClick = { onAction(FilterAction.Apply) },
                    modifier =
                        Modifier
                            .weight(1f)
                            .then(if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier),
                )
            }

            FilterPage.DATES -> {
                NjTonalButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { onAction(FilterAction.CloseDates) },
                    modifier = Modifier.weight(1f),
                )
                NjPrimaryButton(
                    text = pickText(state.pick, state.calendar.today) ?: stringResource(R.string.ml_dates_none),
                    onClick = { onAction(FilterAction.ConfirmDates) },
                    enabled = !state.pick.isEmpty,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** The picked days as the text of the confirm button: "27 Nov" or "27 – 30 Nov"; null when nothing is picked. */
@Composable
private fun pickText(
    pick: DayPick,
    today: LocalDate,
): String? {
    val start = pick.start ?: return null
    val end = pick.end
    return dateLabelText(if (end == null) DateLabel.Day(start) else DateLabel.Range(start, end), today)
}

@Composable
private fun FilterGroups(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
    initialMoreOpen: Boolean,
    initialTypesExpanded: Boolean,
) {
    val draft = state.draft
    val pane = stringResource(R.string.msgs_filters)
    // A condition inside "More" opens the group, so no active condition is hidden.
    var moreOpen by rememberSaveable { mutableStateOf(initialMoreOpen || hasMoreConditions(draft)) }
    var typesExpanded by rememberSaveable { mutableStateOf(initialTypesExpanded) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = NjSpacing.m).semantics { paneTitle = pane }) {
        DateGroup(state, onAction)

        NjSectionHeader(stringResource(R.string.ml_sheet_outcome))
        val outcomes = outcomesOf(draft)
        ChipFlow {
            FILTER_OUTCOMES.forEach { outcome ->
                FilterChipItem(
                    label = stringResource(fateLabel(outcome)),
                    selected = outcome in outcomes,
                    kind = ChipKind.TOGGLE,
                    onClick = { onAction(FilterAction.ToggleOutcome(outcome)) },
                )
            }
        }

        TypeGroup(draft, typesExpanded, onExpand = { typesExpanded = it }, onAction = onAction)

        NjSectionHeader(stringResource(R.string.filter_sim))
        val strings = LocalStrings.current
        ChipFlow {
            SIM_SLOTS.forEach { slot ->
                FilterChipItem(
                    label = strings.simDisplay(slot, carrierName = null),
                    selected = draft.slot == slot,
                    kind = ChipKind.TOGGLE,
                    onClick = { onAction(FilterAction.ToggleSim(slot)) },
                )
            }
            // A saved view of an earlier version can filter on a subscription. It shows here, and a tap removes it.
            draft.subId?.let { subId ->
                FilterChipItem(
                    label = stringResource(R.string.ml_chip_subscription, subId),
                    selected = true,
                    kind = ChipKind.REMOVE,
                    onClick = { onAction(FilterAction.ClearSubscription) },
                    actionLabel = stringResource(R.string.msgs_remove_filter),
                )
            }
        }

        NjSectionHeader(stringResource(R.string.filter_severity))
        ChipFlow {
            SHEET_SEVERITIES.forEach { severity ->
                FilterChipItem(
                    label = SeverityTokens.label(severity),
                    selected = severity in draft.severities,
                    kind = ChipKind.TOGGLE,
                    onClick = { onAction(FilterAction.ToggleSeverity(severity)) },
                )
            }
            FilterChipItem(
                label = stringResource(R.string.ml_chip_starred),
                selected = draft.starredOnly,
                kind = ChipKind.TOGGLE,
                onClick = { onAction(FilterAction.SetStarred(!draft.starredOnly)) },
            )
        }

        MoreGroup(state, moreOpen, onToggle = { moreOpen = !moreOpen }, onAction = onAction)
    }
}

/** The SIM card slots of the sheet. */
private val SIM_SLOTS = listOf(0, 1)

/** The severities of the sheet, the highest first. */
private val SHEET_SEVERITIES = listOf(Severity.HIGH, Severity.SUSPICIOUS, Severity.NOTABLE, Severity.INFO)

/** A group of chips that wrap to the next line. */
@Composable
private fun ChipFlow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val gap = NjSpacing.s
    Layout(content = content, modifier = modifier.fillMaxWidth()) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val rows = balancedRows(placeables.map { it.width }, maxWidth, gapPx)
        val heights = rows.map { row -> row.maxOf { placeables[it].height } }
        val width = if (constraints.hasBoundedWidth) maxWidth else rows.maxOfOrNull { rowWidth(it, placeables, gapPx) } ?: 0
        layout(width, heights.sum().coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var y = 0
            rows.forEachIndexed { index, row ->
                var x = 0
                for (item in row) {
                    val placeable = placeables[item]
                    placeable.placeRelative(x, y + (heights[index] - placeable.height) / 2)
                    x += placeable.width + gapPx
                }
                y += heights[index]
            }
        }
    }
}

private fun rowWidth(
    row: List<Int>,
    placeables: List<Placeable>,
    gap: Int,
): Int = row.sumOf { placeables[it].width } + gap * (row.size - 1).coerceAtLeast(0)

/** "Any time", the relative presets and "Pick dates". Fixed dates show on the last chip. */
@Composable
private fun DateGroup(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
) {
    val selected = state.datePreset
    NjSectionHeader(stringResource(R.string.filter_date))
    ChipFlow(Modifier.selectableGroup()) {
        // A preset of an earlier version shows only while a saved view has it on.
        val presets = SHEET_PRESETS + listOfNotNull(selected?.takeIf { it !in SHEET_PRESETS })
        presets.forEach { preset ->
            FilterChipItem(
                label = presetLabel(preset),
                selected = selected == preset,
                kind = ChipKind.CHOICE,
                onClick = { onAction(FilterAction.SetDatePreset(preset)) },
            )
        }
        val fixed = if (selected == null) dateLabelOf(state.draft, state.calendar) else null
        FilterChipItem(
            label = if (fixed != null) dateLabelText(fixed, state.calendar.today) else stringResource(R.string.ml_sheet_date_pick),
            selected = fixed != null,
            kind = ChipKind.ACTION,
            onClick = { onAction(FilterAction.OpenDates) },
            spoken =
                if (fixed != null) {
                    "${stringResource(R.string.ml_sheet_date_pick)}, ${dateLabelText(fixed, state.calendar.today)}"
                } else {
                    null
                },
        )
    }
}

/** The date presets that the sheet always offers. */
private val SHEET_PRESETS = listOf(DatePreset.ANY, DatePreset.TODAY, DatePreset.THIS_WEEK, DatePreset.THIS_MONTH)

/** The common types, every selected type, and the chip that shows all types or folds them again. */
@Composable
private fun TypeGroup(
    draft: FilterSpec,
    expanded: Boolean,
    onExpand: (Boolean) -> Unit,
    onAction: (FilterAction) -> Unit,
) {
    val strings = LocalStrings.current
    val all = remember { filterableClasses() }
    NjSectionHeader(stringResource(R.string.filter_classes))
    ChipFlow {
        shownTypes(draft.classIds, expanded, all).forEach { classId ->
            FilterChipItem(
                label = strings.genericTitle(ClassRegistry.of(classId).titleKey),
                selected = classId in draft.classIds,
                kind = ChipKind.TOGGLE,
                onClick = { onAction(FilterAction.ToggleClass(classId)) },
            )
        }
        FilterChipItem(
            label =
                if (expanded) {
                    stringResource(R.string.ml_sheet_types_fewer)
                } else {
                    stringResource(R.string.ml_sheet_types_all, all.size)
                },
            selected = false,
            kind = ChipKind.ACTION,
            onClick = { onExpand(!expanded) },
        )
    }
}

/**
 * The folded group of the conditions that are used less: review state, direction, delivery reports, sender, port,
 * content type, app, and the saved views.
 */
@Composable
private fun MoreGroup(
    state: FilterUiState,
    open: Boolean,
    onToggle: () -> Unit,
    onAction: (FilterAction) -> Unit,
) {
    val draft = state.draft
    val foldState = stringResource(if (open) R.string.ml_sheet_more_open else R.string.ml_sheet_more_closed)
    NjGroup(Modifier.padding(top = NjSpacing.m)) {
        NjListRow(
            title = stringResource(R.string.ml_sheet_more),
            onClick = onToggle,
            showChevron = false,
            modifier = Modifier.semantics { stateDescription = foldState },
            trailing = {
                // The chevron points down on the folded group and up on the open one. It is not a link to a screen.
                Icon(
                    NjIcons.Chevron,
                    contentDescription = null,
                    tint = NjTheme.roles.tx3,
                    modifier = Modifier.size(20.dp).rotate(if (open) CHEVRON_UP else CHEVRON_DOWN),
                )
            },
        )
        if (open) {
            NjRowDivider()
            NjSwitchRow(
                title = stringResource(R.string.ml_chip_to_review),
                checked = draft.unreviewedOnly,
                onCheckedChange = { onAction(FilterAction.SetUnreviewed(it)) },
            )
            NjRowDivider()
            NjSwitchRow(
                title = stringResource(R.string.home_needs_attention),
                checked = draft.attentionOnly,
                onCheckedChange = { onAction(FilterAction.SetAttention(it)) },
            )
            NjRowDivider()
            NjSwitchRow(
                title = stringResource(R.string.nj_data_chip_delivery_reports),
                checked = draft.showDeliveryReports,
                onCheckedChange = { onAction(FilterAction.SetDeliveryReports(it)) },
            )
        }
    }
    if (open) {
        NjSectionHeader(stringResource(R.string.filter_direction))
        ChipFlow(Modifier.selectableGroup()) {
            DIRECTIONS.forEach { (direction, label) ->
                FilterChipItem(
                    label = stringResource(label),
                    selected = draft.direction == direction,
                    kind = ChipKind.CHOICE,
                    onClick = { onAction(FilterAction.SetDirection(direction)) },
                )
            }
        }
        Column(
            modifier = Modifier.padding(top = NjSpacing.s),
            verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
        ) {
            NjTextField(
                label = stringResource(R.string.filter_originator),
                value = draft.originatorQuery.orEmpty(),
                onValueChange = { onAction(FilterAction.SetOriginator(it)) },
            )
            NjTextField(
                label = stringResource(R.string.filter_port),
                value = draft.port?.toString().orEmpty(),
                onValueChange = { onAction(FilterAction.SetPort(it)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            NjTextField(
                label = stringResource(R.string.filter_content_type),
                value = draft.contentType.orEmpty(),
                onValueChange = { onAction(FilterAction.SetContentType(it)) },
            )
            NjTextField(
                label = stringResource(R.string.filter_package),
                value = draft.packageQuery.orEmpty(),
                onValueChange = { onAction(FilterAction.SetPackage(it)) },
            )
        }
        SavedViews(state, onAction)
    }
}

private const val CHEVRON_DOWN = 90f
private const val CHEVRON_UP = -90f

/** "Any", "Incoming" and "Outgoing". */
private val DIRECTIONS: List<Pair<Direction?, Int>> =
    listOf(
        null to R.string.filter_any,
        Direction.IN to R.string.filter_inbound,
        Direction.OUT to R.string.filter_outbound,
    )

/** The saved views: a tap puts a view into the draft, "Delete" removes it, and "Save as view" keeps the draft. */
@Composable
private fun SavedViews(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
) {
    NjSectionHeader(stringResource(R.string.filter_saved_views))
    if (state.savedViewUnreadable) {
        Text(
            stringResource(R.string.filter_view_unreadable),
            style = MaterialTheme.typography.bodySmall,
            color = NjTheme.roles.tx,
            modifier = Modifier.padding(vertical = NjSpacing.xs),
        )
    }
    NjGroup(Modifier.padding(top = NjSpacing.s)) {
        if (state.savedViews.isEmpty()) {
            NjListRow(title = stringResource(R.string.filter_no_saved))
        } else {
            state.savedViews.forEachIndexed { index, view ->
                if (index > 0) NjRowDivider()
                NjListRow(
                    title = view.name,
                    onClick = { onAction(FilterAction.ApplySavedView(view)) },
                    showChevron = false,
                    trailing = {
                        NjTextButton(
                            text = stringResource(R.string.action_delete),
                            onClick = { onAction(FilterAction.DeleteSavedView(view)) },
                            destructive = true,
                        )
                    },
                )
            }
        }
    }
    NjTextButton(text = stringResource(R.string.filter_save_view), onClick = { onAction(FilterAction.OpenSaveDialog) })
}

// ------------------------------------------------------------------ previews

/** A fixed calendar for the previews: Friday 13 November 2026, UTC, the week starts on Sunday. */
internal val PreviewFeedCalendar = FeedCalendar(LocalDate.of(2026, 11, 13), ZoneOffset.UTC, DayOfWeek.SUNDAY)

@Preview(name = "filter light")
@Composable
private fun FilterLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) {
        FilterContent(
            state =
                FilterUiState(
                    draft =
                        withPreset(
                            FilterSpec(
                                classIds = setOf(ClassId.WAP_CP, ClassId.SILENT),
                                severities = setOf(Severity.SUSPICIOUS),
                                slot = 1,
                            ),
                            DatePreset.THIS_MONTH,
                            PreviewFeedCalendar,
                        ),
                    calendar = PreviewFeedCalendar,
                    matchCount = 2,
                ),
            onAction = {},
        )
    }
}

@Preview(name = "filter dark", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FilterDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        FilterContent(state = FilterUiState(calendar = PreviewFeedCalendar, matchCount = 7), onAction = {})
    }
}
