// The file is named for the group of functions it holds; ProtectionPreviewStates is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.firewall

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.EnforcementMatrix
import dev.nightjar.rules.Preset
import dev.nightjar.rules.Presets

/**
 * Fixed fake states of Protection, one for each state of the screen. The class actions come from the real preset
 * tables of the rules module, so a preview shows what the preset does.
 */
internal object ProtectionPreviewStates {
    private fun rows(preset: Preset): List<FirewallRow> = firewallRows(Presets.classActions(preset))

    /** The Recommended preset on a phone where blocking works. */
    val ready: FirewallUiState =
        FirewallUiState(
            loading = false,
            preset = PresetId.RECOMMENDED,
            rows = rows(Preset.RECOMMENDED),
            userRuleCount = 2,
            knownSenderCount = 5,
            firewallAvailable = true,
        )

    /** The first frame: no protection report. */
    val loading: FirewallUiState = FirewallUiState()

    /** The Monitor preset: every class is allowed. */
    val monitor: FirewallUiState = ready.copy(preset = PresetId.MONITOR, rows = rows(Preset.MONITOR))

    /** The Strict preset: the long lists of held and blocked classes. */
    val strict: FirewallUiState = ready.copy(preset = PresetId.STRICT, rows = rows(Preset.STRICT))

    /** One class changed by the user: the preset shows as Custom. */
    val custom: FirewallUiState =
        ready.copy(
            preset = PresetId.CUSTOM,
            rows =
                rows(Preset.RECOMMENDED).map {
                    if (it.classId == ClassId.FLASH &&
                        Verdict.QUARANTINE in it.allowedActions
                    ) {
                        it.copy(action = Verdict.QUARANTINE)
                    } else {
                        it
                    }
                },
        )

    /** The user turned Blocking off. */
    val blockingOff: FirewallUiState = ready.copy(blockingOn = false, reasons = listOf(FirewallReason.NOT_ENABLED))

    /** Safe mode paused blocking. */
    val safeMode: FirewallUiState = ready.copy(reasons = listOf(FirewallReason.SAFE_MODE_FLAG))

    /** The module is not active: the controls are read-only and the hook state is unknown. */
    val notActive: FirewallUiState = ready.copy(firewallAvailable = false, readOnly = true, reasons = listOf(FirewallReason.NOT_ACTIVE))

    /** The blocking hooks failed on this phone: read-only, the limit is stated. */
    val hooksAbsent: FirewallUiState = ready.copy(firewallAvailable = false, readOnly = true, reasons = listOf(FirewallReason.HOOKS_FAILED))

    /** A write is in progress: the controls are off. */
    val saving: FirewallUiState = ready.copy(saving = true)

    /** The confirmation before Blocking turns off. */
    val blockingOffConfirm: FirewallUiState = ready.copy(dialog = FirewallDialog.BlockingOffConfirm)

    /** The confirmation before a preset replaces the user's actions. */
    val presetReplace: FirewallUiState = custom.copy(dialog = FirewallDialog.PresetReplace(PresetId.STRICT))

    /** The explanation of the emergency alert row. */
    val emergencyInfo: FirewallUiState = ready.copy(dialog = FirewallDialog.EmergencyInfo)

    /** A class with all four actions, for the action sheet: the first row that the matrix gives every action. */
    val sheetClassAll: ClassId? = ready.rows.firstOrNull { it.allowedActions.size == Verdict.entries.size }?.classId

    /** A class with a limit, for the action sheet: the first row that the matrix does not give every action. */
    val sheetClassLimited: ClassId? = ready.rows.firstOrNull { it.allowedActions.size < Verdict.entries.size }?.classId

    /** A class that the module can only record, for the action sheet. Null when every listed class has a hook. */
    val sheetClassRecordOnly: ClassId? = ready.rows.firstOrNull { EnforcementMatrix.noOwnEnforcementPoint(it.classId) }?.classId
}

/**
 * Protection with a fixed [state] and no behaviour: the entry point for previews and screenshot tests. [presetSheet]
 * opens the preset choice and [classSheet] opens the action sheet of that class.
 */
@Composable
internal fun ProtectionStateContent(
    state: FirewallUiState,
    presetSheet: Boolean = false,
    classSheet: ClassId? = null,
) {
    ProtectionContent(
        state = state,
        snackbar = remember { SnackbarHostState() },
        onBlocking = {},
        onAction = { _, _ -> },
        onPreset = {},
        onEmergencyInfo = {},
        onRules = {},
        onSenders = {},
        onDialogConfirm = {},
        onDialogDismiss = {},
        initialPresetSheet = presetSheet,
        initialClassSheet = classSheet,
    )
}

@Composable
private fun StatePreview(
    state: FirewallUiState,
    theme: ThemeMode = ThemeMode.DARK,
) {
    PreviewTheme(themeMode = theme) { ProtectionStateContent(state) }
}

@Preview(name = "Protection loading", widthDp = 400, heightDp = 700)
@Composable
private fun ProtectionLoadingPreview() = StatePreview(ProtectionPreviewStates.loading)

@Preview(name = "Protection Monitor preset", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionMonitorPreview() = StatePreview(ProtectionPreviewStates.monitor)

@Preview(name = "Protection Strict preset", widthDp = 400, heightDp = 2600)
@Composable
private fun ProtectionStrictPreview() = StatePreview(ProtectionPreviewStates.strict)

@Preview(name = "Protection Custom", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionCustomPreview() = StatePreview(ProtectionPreviewStates.custom)

@Preview(name = "Protection blocking off", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionBlockingOffPreview() = StatePreview(ProtectionPreviewStates.blockingOff)

@Preview(name = "Protection safe mode", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionSafeModePreview() = StatePreview(ProtectionPreviewStates.safeMode)

@Preview(name = "Protection module not active", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionNotActivePreview() = StatePreview(ProtectionPreviewStates.notActive)

@Preview(name = "Protection blocking hooks absent", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionHooksAbsentPreview() = StatePreview(ProtectionPreviewStates.hooksAbsent)

@Preview(name = "Protection saving", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionSavingPreview() = StatePreview(ProtectionPreviewStates.saving)

@Preview(name = "Protection font 200%", widthDp = 400, heightDp = 4200, fontScale = 2f)
@Composable
private fun ProtectionLargeFontPreview() = StatePreview(ProtectionPreviewStates.ready)

@Preview(name = "Protection RTL", widthDp = 400, heightDp = 2400, locale = "ar")
@Composable
private fun ProtectionRtlPreview() = StatePreview(ProtectionPreviewStates.ready)

@Preview(name = "Protection light", widthDp = 400, heightDp = 2400)
@Composable
private fun ProtectionReadyLightPreview() = StatePreview(ProtectionPreviewStates.ready, ThemeMode.LIGHT)

@Preview(name = "Protection blocking off dialog", widthDp = 400, heightDp = 900)
@Composable
private fun ProtectionBlockingOffDialogPreview() = StatePreview(ProtectionPreviewStates.blockingOffConfirm)

@Preview(name = "Protection preset replace dialog", widthDp = 400, heightDp = 900)
@Composable
private fun ProtectionPresetReplaceDialogPreview() = StatePreview(ProtectionPreviewStates.presetReplace)

@Preview(name = "Protection emergency info dialog", widthDp = 400, heightDp = 900)
@Composable
private fun ProtectionEmergencyInfoDialogPreview() = StatePreview(ProtectionPreviewStates.emergencyInfo)

@Preview(name = "Protection preset sheet", widthDp = 400, heightDp = 900)
@Composable
private fun ProtectionPresetSheetPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { ProtectionStateContent(ProtectionPreviewStates.ready, presetSheet = true) }
}

@Preview(name = "Protection class sheet", widthDp = 400, heightDp = 900)
@Composable
private fun ProtectionClassSheetPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        ProtectionStateContent(ProtectionPreviewStates.ready, classSheet = ProtectionPreviewStates.sheetClassAll)
    }
}

@Preview(name = "Protection class sheet with a limit", widthDp = 400, heightDp = 900)
@Composable
private fun ProtectionClassSheetLimitedPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        ProtectionStateContent(ProtectionPreviewStates.ready, classSheet = ProtectionPreviewStates.sheetClassLimited)
    }
}

@Preview(name = "Protection class sheet read-only", widthDp = 400, heightDp = 900)
@Composable
private fun ProtectionClassSheetReadOnlyPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        ProtectionStateContent(ProtectionPreviewStates.notActive, classSheet = ProtectionPreviewStates.sheetClassAll)
    }
}
