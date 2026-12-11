package dev.nightjar.app.feature.firewall

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.feature.rules.classLabelRes
import dev.nightjar.app.feature.rules.showLatestSnackbar
import dev.nightjar.app.ui.components.LocalNjBottomInset
import dev.nightjar.app.ui.components.NjChoiceSheet
import dev.nightjar.app.ui.components.NjCollapsedTitle
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLargeTitle
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSnackbarHost
import dev.nightjar.app.ui.components.SkeletonRow
import dev.nightjar.app.ui.components.familyLabel
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.components.njSwitchColors
import dev.nightjar.app.ui.components.rememberNjTitleCollapsed
import dev.nightjar.app.ui.nav.NavActions
import dev.nightjar.app.ui.nav.Route
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict

/**
 * Protection (formerly Firewall): large title, the Blocking switch with the preset, the counts of the active actions,
 * one row for each class in groups by family, the rows for Custom rules and Known senders, and what enforcement can do
 * on this phone. A class row opens the action sheet of the class.
 */
@Composable
fun FirewallScreen(actions: NavActions) {
    val viewModel: FirewallViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.onShown() }
    val snackbar = remember { SnackbarHostState() }

    val scope = rememberCoroutineScope()
    val texts by rememberUpdatedState(
        FirewallTexts(
            saved = stringResource(R.string.settings_saved),
            failed = stringResource(R.string.change_failed),
            notSent = stringResource(R.string.firewall_not_sent),
        ),
    )

    // Each event replaces the snackbar on screen, so a new result never waits behind an old one.
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FirewallEvent.ClassActionChanged, is FirewallEvent.PresetChanged -> {
                    scope.showLatestSnackbar(snackbar, texts.saved)
                }

                FirewallEvent.Failed -> {
                    scope.showLatestSnackbar(snackbar, texts.failed)
                }

                FirewallEvent.BlockingNotSent -> {
                    scope.showLatestSnackbar(snackbar, texts.notSent)
                }
            }
        }
    }

    ProtectionContent(
        state = state,
        snackbar = snackbar,
        onBlocking = viewModel::requestBlocking,
        onAction = { classId, chosen ->
            val row = state.rows.firstOrNull { it.classId == classId }
            val verdict = row?.let { verdictForChoice(it, chosen) }
            if (verdict != null) viewModel.requestClassAction(classId, verdict)
        },
        onPreset = viewModel::requestPreset,
        onEmergencyInfo = viewModel::showEmergencyInfo,
        onRules = { actions.open(Route.CustomRules) },
        onSenders = { actions.open(Route.KnownSenders()) },
        onDialogConfirm = viewModel::confirmDialog,
        onDialogDismiss = viewModel::dismissDialog,
    )
}

/** The snackbar texts, read in composition and used by the event collector. */
private data class FirewallTexts(
    val saved: String,
    val failed: String,
    val notSent: String,
)

/**
 * Protection without a view model: every state of the screen draws from [state] alone, so previews and screenshot
 * tests can show each state with fixed data. [onAction] gets the action that the user selected in the action sheet of
 * a class. [initialPresetSheet] and [initialClassSheet] open a sheet from the first frame, for previews and
 * screenshot tests.
 */
@Composable
internal fun ProtectionContent(
    state: FirewallUiState,
    snackbar: SnackbarHostState,
    onBlocking: (Boolean) -> Unit,
    onAction: (ClassId, Verdict) -> Unit,
    onPreset: (PresetId) -> Unit,
    onEmergencyInfo: () -> Unit,
    onRules: () -> Unit,
    onSenders: () -> Unit,
    onDialogConfirm: () -> Unit,
    onDialogDismiss: () -> Unit,
    initialPresetSheet: Boolean = false,
    initialClassSheet: ClassId? = null,
) {
    var presetSheet by rememberSaveable { mutableStateOf(initialPresetSheet) }
    var classSheet by rememberSaveable { mutableStateOf(initialClassSheet) }
    val listState = rememberLazyListState()
    val collapsed by rememberNjTitleCollapsed(listState)
    val gutter = Modifier.padding(horizontal = NjSpacing.m)
    val notices = remember(state.reasons) { noticeReasons(state.reasons) }
    // One group for each family, in the order of the registry. Each group is its own lazy item.
    val families = remember(state.rows) { state.rows.groupBy { ClassRegistry.of(it.classId).family }.toList() }
    val controlsOn = !state.readOnly && !state.saving
    val title = stringResource(R.string.prot_x_title)
    Box(Modifier.fillMaxSize().background(NjTheme.roles.bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding =
                PaddingValues(
                    // The shell already pads and consumes the status bar inset (NightjarShell). `WindowInsets.statusBars`
                    // ignores that consumption and gave a double top gap.
                    top = NjSpacing.s,
                    bottom = LocalNjBottomInset.current + NjSpacing.l,
                ),
            verticalArrangement = Arrangement.spacedBy(NjSpacing.s + 2.dp),
        ) {
            item(key = "title") {
                NjLargeTitle(title = title, modifier = Modifier.njEnter(0))
            }
            if (!state.loading && notices.isNotEmpty()) {
                item(key = "banner") { LimitNoticeGroup(reasons = notices, modifier = gutter) }
            }
            item(key = "master") {
                BlockingGroup(
                    blockingOn = state.blockingOn,
                    preset = state.preset,
                    enabled = controlsOn,
                    onBlocking = onBlocking,
                    onPreset = { presetSheet = true },
                    modifier = gutter.njEnter(2),
                )
            }
            if (state.loading) {
                item(key = "loading", contentType = "loading") { Column(gutter) { repeat(4) { SkeletonRow() } } }
            } else {
                item(key = "effects-header", contentType = "header") {
                    ProtectionSectionLabel(
                        title = stringResource(R.string.v2prot_applied_title),
                        aside = classCountText(state.rows.size),
                        modifier = gutter.njEnter(3),
                    )
                }
                item(key = "effects", contentType = "effects") {
                    ActiveActionsGroup(rows = state.rows, blockingOn = state.blockingOn, modifier = gutter.njEnter(3))
                }
                item(key = "classes-header", contentType = "header") {
                    ProtectionSectionLabel(
                        title = stringResource(R.string.v2prot_classes_title),
                        aside = state.rows.size.toString(),
                        modifier = gutter.njEnter(3),
                    )
                }
                families.forEach { (family, familyRows) ->
                    item(key = "family-" + family.name, contentType = "family") {
                        Column(modifier = gutter, verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
                            ProtectionGroupCaption(text = familyLabel(family))
                            NjGroup {
                                familyRows.forEachIndexed { index, row ->
                                    if (index > 0) NjRowDivider()
                                    ClassRow(row = row, onOpen = { classSheet = row.classId })
                                }
                            }
                        }
                    }
                }
                item(key = "emergency", contentType = "family") {
                    // The matrix leaves emergency alerts out, so the row shows Allow only. It opens information, so it
                    // stays enabled when the screen is read-only.
                    Column(modifier = gutter, verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
                        ProtectionGroupCaption(text = stringResource(R.string.v2prot_always_allowed))
                        NjGroup {
                            ProtectionRow(
                                title = stringResource(R.string.firewall_emergency),
                                value = stringResource(verdictWordRes(Verdict.ALLOW)),
                                onClick = onEmergencyInfo,
                            )
                        }
                    }
                }
            }
            item(key = "links-header", contentType = "header") {
                ProtectionSectionLabel(title = stringResource(R.string.v2prot_rules_title), modifier = gutter.njEnter(4))
            }
            item(key = "links") {
                NjGroup(modifier = gutter.njEnter(4)) {
                    ProtectionRow(
                        title = stringResource(R.string.prot_custom_rules),
                        icon = NjIcons.Tune,
                        value = state.userRuleCount.toString(),
                        onClick = onRules,
                    )
                    NjRowDivider()
                    ProtectionRow(
                        title = stringResource(R.string.prot_known_senders),
                        icon = NjIcons.Bell,
                        value = state.knownSenderCount.toString(),
                        onClick = onSenders,
                    )
                }
            }
            if (!state.loading) {
                item(key = "enforcement-header", contentType = "header") {
                    ProtectionSectionLabel(title = stringResource(R.string.hp_prot_avail_title), modifier = gutter.njEnter(4))
                }
                item(key = "enforcement", contentType = "enforcement") {
                    EnforcementGroup(state = state, modifier = gutter.njEnter(4))
                }
            }
        }
        NjCollapsedTitle(
            title = title,
            collapsed = collapsed,
            modifier = Modifier.align(Alignment.TopStart).statusBarsPadding(),
        )
        NjSnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalNjBottomInset.current),
        )
    }

    if (presetSheet) {
        PresetSheet(
            preset = state.preset,
            onSelect = { preset ->
                presetSheet = false
                onPreset(preset)
            },
            onDismiss = { presetSheet = false },
        )
    }

    // The sheet reads the row from the state, so it shows the action that is active now.
    val sheetRow = classSheet?.let { open -> state.rows.firstOrNull { it.classId == open } }
    if (sheetRow != null) {
        ClassActionSheet(
            row = sheetRow,
            controlsOn = controlsOn,
            saving = state.saving,
            onChoose = { verdict ->
                classSheet = null
                onAction(sheetRow.classId, verdict)
            },
            onDismiss = { classSheet = null },
        )
    }

    state.dialog?.let { dialog ->
        FirewallDialogHost(dialog = dialog, onConfirm = onDialogConfirm, onDismiss = onDialogDismiss)
    }
}

/**
 * The Blocking group: the row with the shield and the Blocking switch, and the Preset row with the active preset as
 * its value. The whole first row is the switch. The Preset row opens the preset choice ([PresetSheet]); it is not a
 * button while the screen is read-only or saving, because the view model then ignores a choice. Safe mode is a
 * separate switch in Settings. While it is on, the switch keeps its own state and a row above says that safe mode
 * paused blocking.
 */
@Composable
private fun BlockingGroup(
    blockingOn: Boolean,
    preset: PresetId,
    enabled: Boolean,
    onBlocking: (Boolean) -> Unit,
    onPreset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    NjGroup(modifier = modifier) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = blockingOn, enabled = enabled, role = Role.Switch, onValueChange = onBlocking)
                    .heightIn(min = 56.dp)
                    .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp),
            horizontalArrangement = Arrangement.spacedBy(NjSpacing.s + NjSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                NjIcons.Shield,
                contentDescription = null,
                tint = if (blockingOn) roles.ok else roles.mu,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.prot_blocking),
                style = MaterialTheme.typography.titleMedium,
                color = roles.tx,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = blockingOn, onCheckedChange = null, enabled = enabled, colors = njSwitchColors())
        }
        NjRowDivider()
        ProtectionRow(
            title = stringResource(R.string.preset),
            value = stringResource(presetNameRes(preset)),
            strong = true,
            onClick = if (enabled) onPreset else null,
        )
    }
}

/**
 * One class row: the class name and its active action as one word. Allow is calm; Notify, Hold and Block are strong.
 * A class that the module can only record says "Record only" in place of Allow. A tap opens the action sheet.
 */
@Composable
private fun ClassRow(
    row: FirewallRow,
    onOpen: () -> Unit,
) {
    ProtectionRow(
        title = stringResource(protectionLabelRes(row.classId)),
        value = stringResource(if (row.recordOnly()) R.string.hp_prot_record_only else verdictWordRes(row.action)),
        strong = row.action != Verdict.ALLOW,
        onClick = onOpen,
    )
}

/**
 * The presets as radio rows, the active one selected. Custom shows only when it is active: the user cannot select it,
 * because a change to one type makes it.
 */
@Composable
private fun PresetSheet(
    preset: PresetId,
    onSelect: (PresetId) -> Unit,
    onDismiss: () -> Unit,
) {
    val ids = PresetId.entries.filter { it != PresetId.CUSTOM || preset == PresetId.CUSTOM }
    NjChoiceSheet(
        title = stringResource(R.string.preset),
        options =
            ids.map { id ->
                NjOption(
                    value = id,
                    label = stringResource(presetNameRes(id)),
                    supporting = stringResource(presetDescriptionRes(id)),
                )
            },
        selected = preset,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

@StringRes
internal fun presetNameRes(preset: PresetId): Int =
    when (preset) {
        PresetId.MONITOR -> R.string.preset_monitor
        PresetId.RECOMMENDED -> R.string.preset_recommended
        PresetId.STRICT -> R.string.preset_strict
        PresetId.QUARANTINE -> R.string.preset_quarantine
        PresetId.CUSTOM -> R.string.preset_custom
    }

@StringRes
private fun presetDescriptionRes(preset: PresetId): Int =
    when (preset) {
        PresetId.MONITOR -> R.string.preset_desc_monitor
        PresetId.RECOMMENDED -> R.string.preset_desc_recommended
        PresetId.STRICT -> R.string.preset_desc_strict
        PresetId.QUARANTINE -> R.string.preset_desc_quarantine
        PresetId.CUSTOM -> R.string.preset_desc_custom
    }

/**
 * One line of text for each incoming type. The outgoing types never get a card, so they have no entry: a type that is
 * not in the map shows its family name.
 */
private val TypeDescriptions: Map<ClassId, Int> =
    mapOf(
        ClassId.NORMAL to R.string.prot_desc_normal,
        ClassId.SILENT to R.string.prot_x_desc_silent,
        ClassId.FLASH to R.string.prot_x_desc_flash,
        ClassId.REPLACE to R.string.prot_x_desc_replace,
        ClassId.MWI to R.string.prot_x_desc_mwi,
        ClassId.VVM to R.string.prot_x_desc_vvm,
        ClassId.MISSED_CALL to R.string.prot_x_desc_missed_call,
        ClassId.CARRIER to R.string.prot_x_desc_carrier,
        ClassId.RCS_PROV to R.string.prot_x_desc_rcs_prov,
        ClassId.APP_TOKEN to R.string.prot_x_desc_app_token,
        ClassId.DATA_PORT to R.string.prot_x_desc_data_port,
        ClassId.WAP_MMS to R.string.prot_x_desc_wap_mms,
        ClassId.WAP_SISL to R.string.prot_x_desc_wap_sisl,
        ClassId.WAP_CP to R.string.prot_x_desc_wap_cp,
        ClassId.WAP_DM to R.string.prot_x_desc_wap_dm,
        ClassId.WAP_SUPL to R.string.prot_x_desc_wap_supl,
        ClassId.WAP_OTHER to R.string.prot_x_desc_wap_other,
        ClassId.SIM_DD to R.string.prot_x_desc_sim_dd,
        ClassId.SIM_STORED to R.string.prot_desc_sim_stored,
        ClassId.STATUS to R.string.prot_desc_status,
        ClassId.CB to R.string.prot_x_desc_cb,
        ClassId.OEM to R.string.prot_x_desc_oem,
        ClassId.INJECTED to R.string.prot_x_desc_injected,
        ClassId.RETURN_CALL to R.string.prot_desc_return_call,
        ClassId.ME_DOWNLOAD to R.string.prot_desc_me_download,
        ClassId.ME_DEPERSO to R.string.prot_desc_me_deperso,
        ClassId.CLASS3 to R.string.prot_desc_class3,
        ClassId.TELEMATIC to R.string.prot_desc_telematic,
        ClassId.EMPTY to R.string.prot_desc_empty,
        ClassId.BINARY to R.string.prot_desc_binary,
        ClassId.COMPRESSED to R.string.prot_desc_compressed,
        ClassId.MULTIPART_INCOMPLETE to R.string.prot_desc_multipart_incomplete,
        ClassId.MALFORMED_SMS to R.string.prot_desc_malformed_sms,
        ClassId.SMART to R.string.prot_desc_smart,
        ClassId.LOC_SUPL to R.string.prot_desc_loc_supl,
        ClassId.WAP_CO to R.string.prot_desc_wap_co,
        ClassId.WAP_DS to R.string.prot_desc_wap_ds,
        ClassId.WAP_EMN to R.string.prot_desc_wap_emn,
        ClassId.WAP_DRM to R.string.prot_desc_wap_drm,
        ClassId.WAP_VCARD to R.string.prot_desc_wap_vcard,
        ClassId.WAP_IMPS to R.string.prot_desc_wap_imps,
        ClassId.WAP_UNREADABLE to R.string.prot_desc_wap_unreadable,
        ClassId.CB_SIM to R.string.prot_desc_cb_sim,
        ClassId.UNREADABLE_SMS to R.string.firewall_prot_desc_unreadable_sms,
    )

/** One line of text for a type, or null for a type that has no card (the card then shows its family name). */
@StringRes
internal fun typeDescriptionRes(classId: ClassId): Int? = TypeDescriptions[classId]

@Composable
private fun FirewallDialogHost(
    dialog: FirewallDialog,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (dialog) {
        FirewallDialog.BlockingOffConfirm -> {
            NjDialog(
                title = stringResource(R.string.firewall_off_title),
                text = stringResource(R.string.firewall_off_body),
                confirmText = stringResource(R.string.firewall_off_confirm),
                dismissText = stringResource(R.string.firewall_off_cancel),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }

        is FirewallDialog.PresetReplace -> {
            NjDialog(
                title = stringResource(R.string.dlg_18_title),
                text = stringResource(R.string.dlg_18_body),
                confirmText = stringResource(R.string.dlg_18_confirm),
                dismissText = stringResource(R.string.dlg_18_cancel),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }

        is FirewallDialog.GuardSimUpdate -> {
            NjDialog(
                title = stringResource(R.string.dlg_05_title),
                text = stringResource(R.string.dlg_05_body),
                confirmText = stringResource(R.string.dlg_05_confirm),
                dismissText = stringResource(R.string.dlg_05_cancel),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }

        is FirewallDialog.GuardConsumerClass -> {
            val label = stringResource(classLabelRes(dialog.classId))
            NjDialog(
                title = stringResource(R.string.guard_consumer_title, label),
                text = stringResource(R.string.guard_consumer_body, label),
                confirmText = stringResource(R.string.dlg_06_confirm),
                dismissText = stringResource(R.string.dlg_06_cancel),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }

        FirewallDialog.EmergencyInfo -> {
            NjDialog(
                title = stringResource(R.string.firewall_emergency),
                text = stringResource(R.string.firewall_emergency_explained),
                confirmText = stringResource(R.string.action_ok),
                dismissText = null,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }
    }
}

// ------------------------------------------------------------------ previews

// The other states are in ProtectionPreviews.kt. These two names stay in this file: the docs screenshots load them.

@Preview(name = "Protection dark", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { ProtectionStateContent(ProtectionPreviewStates.ready) }
}

@Preview(name = "Protection light", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { ProtectionStateContent(ProtectionPreviewStates.ready) }
}
