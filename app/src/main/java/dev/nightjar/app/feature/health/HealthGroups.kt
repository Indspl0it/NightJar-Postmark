package dev.nightjar.app.feature.health

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.nightjar.app.R
import dev.nightjar.app.domain.protection.ProfileStatus
import dev.nightjar.app.domain.selftest.CanaryClass
import dev.nightjar.app.domain.selftest.SelfTestOutcome
import dev.nightjar.app.domain.selftest.SelfTestStatus
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjNavRow
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme

/** One key and value row of a group. [fault] puts the value in the fault tone. */
private data class Fact(
    val label: String,
    val value: String,
    val mono: Boolean = false,
    val fault: Boolean = false,
)

/** [facts] as value rows in one group, with the group gap between the rows. */
@Composable
private fun FactRows(facts: List<Fact>) {
    facts.forEachIndexed { index, fact ->
        if (index > 0) NjRowDivider()
        StatusValueRow(
            label = fact.label,
            value = fact.value,
            mono = fact.mono,
            valueColor = if (fact.fault) NjTheme.roles.amb else NjTheme.roles.tx,
        )
    }
}

// ------------------------------------------------------------------ open checks

/** The open checks as rows: the word of the check, its state and a chevron. A row opens the help for the check. */
@Composable
internal fun FixGroup(
    checks: List<HealthCheck>,
    onOpen: (HealthCheck) -> Unit,
    modifier: Modifier = Modifier,
) {
    NjGroup(modifier = modifier) {
        checks.forEachIndexed { index, check ->
            if (index > 0) NjRowDivider()
            NjNavRow(
                title = stringResource(chipLabel(check.id)),
                value = stringResource(chipTone(check.state).word),
                onClick = { onOpen(check) },
            )
        }
    }
}

// ------------------------------------------------------------------ module

/**
 * The module facts: the versions, the framework, root, the capture and blocking state, the rules snapshot, the last
 * handshake and the database size. A value that NightJar could not read says "Unknown"; a row with no source this
 * boot is left out.
 */
@Composable
internal fun ModuleGroup(
    state: HealthUiState,
    modifier: Modifier = Modifier,
) {
    val unknown = stringResource(R.string.v2stat_value_unknown)
    val facts =
        listOfNotNull(
            Fact(stringResource(R.string.v2stat_row_app), state.appVersion.ifBlank { unknown }, mono = state.appVersion.isNotBlank()),
            Fact(
                stringResource(R.string.v2stat_row_module),
                state.payloadVersion ?: stringResource(R.string.v2stat_value_none),
                mono = state.payloadVersion != null,
            ),
            frameworkFact(state),
            rootFact(state),
            state.captureLive?.let { live ->
                Fact(
                    stringResource(R.string.v2stat_row_capture),
                    stringResource(if (live) R.string.v2stat_value_live else R.string.v2stat_value_off),
                    fault = !live,
                )
            },
            blockingFact(state),
            rulesFact(state),
            Fact(
                stringResource(R.string.v2stat_row_handshake),
                state.lastHandshake ?: stringResource(R.string.v2stat_value_none),
            ),
            Fact(
                stringResource(R.string.v2stat_row_database),
                Formatter.formatShortFileSize(LocalContext.current, state.databaseBytes),
                fault = state.showDatabaseRow,
            ),
        )
    NjGroup(modifier = modifier) { FactRows(facts) }
}

@Composable
private fun frameworkFact(state: HealthUiState): Fact {
    val label = stringResource(R.string.v2stat_row_framework)
    return when {
        !state.moduleKnown -> Fact(label, stringResource(R.string.v2stat_value_unknown))
        state.framework -> Fact(label, stringResource(R.string.v2stat_value_found))
        else -> Fact(label, stringResource(R.string.v2stat_value_missing), fault = true)
    }
}

@Composable
private fun rootFact(state: HealthUiState): Fact {
    val label = stringResource(R.string.v2stat_row_root)
    val manager = listOfNotNull(state.rootManager.takeIf { it.isNotBlank() }, state.rootVersion).joinToString(" · ")
    return when {
        state.rooted == false -> Fact(label, stringResource(R.string.v2stat_value_denied), fault = true)
        manager.isNotBlank() -> Fact(label, manager)
        else -> Fact(label, stringResource(R.string.v2stat_value_unknown))
    }
}

/** Blocking as the protection report gives it. Null before the first report. */
@Composable
private fun blockingFact(state: HealthUiState): Fact? {
    val report = state.report ?: return null
    val label = stringResource(R.string.v2stat_row_blocking)
    return when {
        !report.firewallAvailable -> Fact(label, stringResource(R.string.v2stat_value_unavailable), fault = true)
        report.blockingPaused || state.safeMode -> Fact(label, stringResource(R.string.v2stat_value_paused))
        report.firewallEnabled -> Fact(label, stringResource(R.string.v2stat_value_on))
        else -> Fact(label, stringResource(R.string.v2stat_value_off))
    }
}

/**
 * The rules snapshot in the module: the revision as a code, then each problem as one word. Null without a payload
 * session or a health document.
 */
@Composable
private fun rulesFact(state: HealthUiState): Fact? {
    val rules = state.rules ?: return null
    val problems =
        listOfNotNull(
            rules.error,
            stringResource(R.string.v2stat_value_behind).takeIf { rules.behind },
            stringResource(R.string.v2stat_value_skipped, rules.skipped).takeIf { rules.skipped > 0 },
        )
    val parts =
        listOfNotNull(state.rulesRevision?.let { revision -> stringResource(R.string.v2stat_value_revision, revision) }) +
            problems.ifEmpty { listOf(stringResource(R.string.v2stat_value_ok)) }
    return Fact(stringResource(R.string.v2stat_row_rules), parts.joinToString(" · "), mono = true, fault = problems.isNotEmpty())
}

// ------------------------------------------------------------------ phone

/**
 * The phone facts: the model, the Android version, the build, the ready SIMs and how the module knows this build.
 * The build row copies the full fingerprint.
 */
@Composable
internal fun PhoneGroup(
    state: HealthUiState,
    onCopyFingerprint: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unknown = stringResource(R.string.v2stat_value_unknown)
    val build = shortFingerprint(state.buildFull)
    NjGroup(modifier = modifier) {
        StatusValueRow(
            label = stringResource(R.string.v2stat_row_model),
            value = state.model.ifBlank { unknown },
            mono = state.model.isNotBlank(),
        )
        NjRowDivider()
        StatusValueRow(label = stringResource(R.string.v2stat_row_android), value = state.androidRelease.ifBlank { unknown })
        NjRowDivider()
        if (build.isBlank()) {
            StatusValueRow(label = stringResource(R.string.v2stat_row_build), value = unknown)
        } else {
            StatusValueRow(
                label = stringResource(R.string.v2stat_row_build),
                value = build,
                mono = true,
                onClick = onCopyFingerprint,
                onClickLabel = stringResource(R.string.v2stat_copy_build_cd),
                trailingIcon = NjLineIcons.Copy,
            )
        }
        NjRowDivider()
        StatusValueRow(
            label = stringResource(R.string.v2stat_row_sims),
            value = state.simsReady?.toString() ?: unknown,
            mono = state.simsReady != null,
        )
        state.profile?.let { profile ->
            NjRowDivider()
            StatusValueRow(
                label = stringResource(R.string.v2stat_row_profile),
                value = stringResource(profileWord(profile)),
                valueColor = if (profile == ProfileStatus.MISMATCH) NjTheme.roles.amb else NjTheme.roles.tx,
            )
        }
    }
}

private fun profileWord(profile: ProfileStatus): Int =
    when (profile) {
        ProfileStatus.KNOWN -> R.string.v2stat_value_known
        ProfileStatus.UNKNOWN -> R.string.v2stat_value_unknown
        ProfileStatus.MISMATCH -> R.string.v2stat_value_mismatch
    }

// ------------------------------------------------------------------ self-test

/** The date of the last self-test for the section label, or null when there is none. */
internal fun selfTestAside(state: SelfTestUiState): String? = state.lastRun?.let { run -> formatMediumDate(run.startedAt) }

/**
 * The self-test block: the last result as a value row that opens the result of each test, then the button. While a
 * run is in progress the block shows the progress and "Cancel" in place of the button. The self-test is optional:
 * nothing on this screen waits for its result.
 */
@Composable
internal fun SelfTestGroup(
    state: SelfTestUiState,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.sm)) {
        NjGroup { LastRunRows(state) }
        if (state.phase == SelfTestPhase.RUNNING) {
            NjGroup {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(start = NjSpacing.m, end = NjSpacing.m, top = NjSpacing.m),
                    progress = { if (state.total <= 0) 0f else state.completed.toFloat() / state.total },
                    color = NjTheme.roles.acc,
                    trackColor = NjTheme.roles.s3,
                )
                StatusValueRow(
                    label = state.current?.let { canary -> stringResource(canaryLabel(canary)) }.orEmpty(),
                    value = stringResource(R.string.selftest_progress, state.completed, state.total),
                    mono = true,
                )
            }
            NjTextButton(text = stringResource(R.string.dlg_28_cancel), onClick = onCancel, modifier = Modifier.fillMaxWidth())
        } else {
            NjPrimaryButton(
                text = stringResource(R.string.action_run_self_test),
                onClick = onOpen,
                icon = NjLineIcons.Status,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** "Last run" with the passed count, and below it the result of each test when the row is open. */
@Composable
private fun LastRunRows(state: SelfTestUiState) {
    var open by rememberSaveable { mutableStateOf(false) }
    val run = state.lastRun
    val title = stringResource(R.string.v2stat_last_run)
    if (run == null) {
        // Before the stored run is read, the row has no value: "Never" is a statement that needs the read.
        StatusValueRow(label = title, value = if (state.lastRunLoaded) stringResource(R.string.v2stat_never) else "")
        return
    }
    NjListRow(
        title = title,
        leadingIcon = if (run.failed > 0) NjIcons.Diamond else NjLineIcons.Check,
        trailingValue = stringResource(R.string.v2stat_last_run_value, run.passed, CanaryClass.order.size),
        onClick = { open = !open },
    )
    if (open) LastRunResults(run)
}

@Composable
private fun LastRunResults(run: SelfTestOutcome) {
    CanaryClass.order.forEach { canary ->
        val status = run.resultFor(canary)?.status
        NjRowDivider()
        StatusValueRow(
            label = stringResource(canaryLabel(canary)),
            value = stringResource(statusLabel(status)),
            valueColor =
                when (status) {
                    SelfTestStatus.PASS -> NjTheme.roles.tx
                    SelfTestStatus.FAIL, SelfTestStatus.TIMEOUT -> NjTheme.roles.amb
                    else -> NjTheme.roles.mu
                },
        )
    }
}

// ------------------------------------------------------------------ coverage and links

/** When each message type was last seen from the network. A type never seen says "Never" and opens the help. */
@Composable
internal fun CoverageGroup(
    rows: List<CoverageRow>,
    onNeverInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NjGroup(modifier = modifier) {
        rows.forEachIndexed { index, row ->
            if (index > 0) NjRowDivider()
            NjListRow(
                title = row.title,
                trailingValue = row.lastSeen ?: stringResource(R.string.v2stat_never),
                onClick = if (row.lastSeen == null) onNeverInfo else null,
                showChevron = false,
            )
        }
    }
}

/** The links of the screen: the blind spots page and, in Researcher mode, the logs. */
@Composable
internal fun MoreGroup(
    researcher: Boolean,
    onOpenBlindSpots: () -> Unit,
    onOpenLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NjGroup(modifier = modifier) {
        NjNavRow(title = stringResource(R.string.v2stat_blind_spots), leadingIcon = NjIcons.Info, onClick = onOpenBlindSpots)
        if (researcher) {
            NjRowDivider()
            NjNavRow(title = stringResource(R.string.v2stat_logs), leadingIcon = NjIcons.Tools, onClick = onOpenLogs)
        }
    }
}
