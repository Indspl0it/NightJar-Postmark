package dev.nightjar.app.feature.onboarding

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.domain.protection.InstallCheck
import dev.nightjar.app.domain.protection.InstallCheckId
import dev.nightjar.app.ui.components.NjBannerKind
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjInfoBanner
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.njCardColor
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType

/** Size of the mark of a step (28 dp). */
private val StepMarkSize = 28.dp

/** Width of the ring of a step that is not done (2 dp). */
private val StepRing = 2.dp

/** Height of the progress bar (6 dp). */
private val ProgressHeight = 6.dp

/** Size of the mark of a check chip (18 dp). */
private val ChipMark = 18.dp

/** Gap between two check chips (6 dp). */
private val ChipGap = 6.dp

/** Corner radius of a check chip (16 dp). */
private val ChipShape = RoundedCornerShape(16.dp)

/** The ring of a chip mark has the radius of the ring in the line icons: 8.5 of 24 units. */
private const val CHIP_RING_RATIO = 8.5f / 24f

/** An hourglass (24 dp grid): the still mark of a step whose check runs. */
private val SetupHourglass: ImageVector by lazy {
    ImageVector
        .Builder(name = "SetupHourglass", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 2f)
                horizontalLineTo(18f)
                verticalLineTo(8f)
                lineTo(14f, 12f)
                lineTo(18f, 16f)
                verticalLineTo(22f)
                horizontalLineTo(6f)
                verticalLineTo(16f)
                lineTo(10f, 12f)
                lineTo(6f, 8f)
                close()
            }
        }.build()
}

/**
 * 2 Setup: the title with "n of m" and a progress bar, the steps as numbered rows in one group (root, Vector or
 * LSPosed, module, reboot), the checks as chips, the facts of this phone, the dots and the footer buttons. The current
 * step has its own button in its row ([OnboardingUiState.cardAction]). "Continue" is always there and is on only when
 * the flow may go to Ready. The other footer buttons follow [OnboardingUiState.footer]. [onManualSteps] opens the
 * manual steps for the module.
 */
@Composable
internal fun ColumnScope.SetupStep(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
    onOpenFramework: () -> Unit,
    onManualSteps: () -> Unit = {},
) {
    val items = state.items
    OnboardingBody(centred = false, spacing = 0.dp) {
        SetupHeader(
            done = items.count { it.state == SetupRowState.OK },
            total = items.size,
            modifier = Modifier.padding(top = NjSpacing.m - 2.dp).njEnter(0),
        )
        if (state.error) {
            // After a check error no step is current, so the banner says that the checks did not finish.
            NjInfoBanner(
                text = stringResource(R.string.v2setup_check_failed),
                kind = NjBannerKind.ERROR,
                modifier = Modifier.padding(top = NjSpacing.sm),
            )
        }
        Column(Modifier.padding(top = NjSpacing.s).njEnter(1), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            NjSectionHeader(stringResource(R.string.v2setup_steps))
            NjGroup {
                items.forEachIndexed { index, item ->
                    if (index > 0) NjRowDivider()
                    StepRow(item = item, number = index + 1, state = state, onEvent = onEvent, onOpenFramework = onOpenFramework)
                }
            }
        }
        SetupChecks(state.checks, Modifier.padding(top = NjSpacing.s).njEnter(2))
        SetupPhone(state, Modifier.padding(top = NjSpacing.s, bottom = NjSpacing.m).njEnter(2))
    }
    OnboardingFooter(OnboardingPhase.SETUP) {
        SetupFooter(state, onEvent, onManualSteps)
    }
}

/** The title, "n of m" as a small tag, and the progress bar: one equal part for each step that is done. */
@Composable
private fun SetupHeader(
    done: Int,
    total: Int,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val spoken = stringResource(R.string.v2setup_progress_a11y, done, total)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.v2setup_title),
                style = titleStyle(24),
                color = roles.tx,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Text(
                stringResource(R.string.v2setup_progress, done, total),
                style = NjType.tag,
                color = roles.tx,
                maxLines = 1,
                modifier =
                    Modifier
                        .clip(NjShape.pill)
                        .background(roles.s2)
                        .padding(horizontal = NjSpacing.s + 2.dp, vertical = 3.dp)
                        .clearAndSetSemantics { contentDescription = spoken },
            )
        }
        // The tag gives the numbers, so the bar has no text for a screen reader.
        Box(
            Modifier
                .fillMaxWidth()
                .height(ProgressHeight)
                .clip(NjShape.pill)
                .background(roles.s3)
                .clearAndSetSemantics { },
        ) {
            val fraction = if (total > 0) done.toFloat() / total else 0f
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(NjShape.pill)
                    .background(roles.ok),
            )
        }
    }
}

/** The value at the end of a step row. [mono] is true for a raw name from the phone. */
private class StepValue(
    val text: String,
    val mono: Boolean = false,
)

/**
 * One step: the mark, the title, and at the end the value of a done step or the button of the current step. The
 * current step has one short data line under its title; the full reason goes to the screen reader. On a small phone
 * or with a large font the button is under the title.
 */
@Composable
private fun StepRow(
    item: SetupItem,
    number: Int,
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
    onOpenFramework: () -> Unit,
) {
    val roles = NjTheme.roles
    val current = item.row == state.currentRow
    // While a check runs, the step says so in words at the end of its row. The mark does not move.
    val checkingNow = current && state.checking
    val title = stringResource(stepTitle(item))
    val value = stepValue(item, state, current, checkingNow)
    val facts = if (current && !checkingNow) stringResource(stepFacts(item.row, state.action)) else null
    val action = if (current && !checkingNow) state.cardAction else null
    val stateText = stringResource(if (checkingNow) R.string.onb_checking else stateLabel(item.state))
    val note = if (current && !checkingNow) stepNote(item.row, state.action) else null
    val description = listOfNotNull(stateText, title, value?.text.takeIf { !checkingNow }, note).joinToString(", ")
    val stacked = onboardingLargeFont() || onboardingNarrow()
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.s, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepMark(item.state, number, checkingNow)
                Spacer(Modifier.width(NjSpacing.sm))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = NjType.rowTitle, color = if (item.state == SetupRowState.WAITING) roles.mu else roles.tx)
                    if (facts != null) Text(facts, style = NjType.sub, color = roles.mu)
                    if (stacked && value != null) StepValueText(value)
                }
                if (!stacked && value != null) {
                    Spacer(Modifier.width(NjSpacing.s))
                    StepValueText(value, Modifier.widthIn(max = 150.dp))
                }
            }
            if (!stacked && action != null) {
                Spacer(Modifier.width(NjSpacing.s))
                StepActionButton(action, state, onEvent, onOpenFramework)
            }
        }
        if (stacked && action != null) {
            StepActionButton(action, state, onEvent, onOpenFramework, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StepValueText(
    value: StepValue,
    modifier: Modifier = Modifier,
) {
    Text(
        value.text,
        style = if (value.mono) NjType.mono else NjType.body,
        color = NjTheme.roles.mu,
        textAlign = TextAlign.End,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** The button of the current step, in its row. It waits while a check or the reboot runs. */
@Composable
private fun StepActionButton(
    action: SetupAction,
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
    onOpenFramework: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NjTonalButton(
        text = stringResource(actionLabel(action)),
        onClick = {
            when (action) {
                SetupAction.GRANT_ROOT -> onEvent(OnboardingEvent.GrantRoot)
                SetupAction.OPEN_FRAMEWORK -> onOpenFramework()
                SetupAction.REBOOT -> onEvent(OnboardingEvent.Reboot)
                SetupAction.CHECK_AGAIN -> onEvent(OnboardingEvent.Retry)
                SetupAction.CONTINUE -> onEvent(OnboardingEvent.Next)
            }
        },
        enabled = !state.checking && !state.rebooting,
        modifier = modifier,
    )
}

/**
 * Done: a check on the green container. Current: an accent ring with the number. While a check runs, the current mark
 * is a filled `s3` circle with an hourglass and no motion. Not reached: a ring in the line colour with a muted number.
 * The number keeps its size at every font scale, so it stays inside the ring.
 */
@Composable
private fun StepMark(
    rowState: SetupRowState,
    number: Int,
    checking: Boolean,
) {
    val roles = NjTheme.roles
    when {
        rowState == SetupRowState.OK -> {
            Box(Modifier.size(StepMarkSize).background(roles.okContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(NjLineIcons.Check, contentDescription = null, tint = roles.ok, modifier = Modifier.size(16.dp))
            }
        }

        checking -> {
            Box(Modifier.size(StepMarkSize).background(roles.s3, CircleShape), contentAlignment = Alignment.Center) {
                Icon(SetupHourglass, contentDescription = null, tint = roles.tx, modifier = Modifier.size(16.dp))
            }
        }

        else -> {
            val current = rowState == SetupRowState.NEEDS_YOU || rowState == SetupRowState.NEXT
            val numberStyle =
                with(LocalDensity.current) { NjType.tag.copy(fontSize = 13.dp.toSp(), lineHeight = 16.dp.toSp()) }
            Box(
                Modifier.size(StepMarkSize).border(StepRing, if (current) roles.acc else roles.line, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("$number", style = numberStyle, color = if (current) roles.acc else roles.mu, maxLines = 1)
            }
        }
    }
}

// ------------------------------------------------------------------ checks

/** The checks of the last run, in screen order, with the one-word label of each chip. */
private val CheckChips =
    listOf(
        InstallCheckId.ROOT to R.string.v2setup_chip_root,
        InstallCheckId.FRAMEWORK to R.string.v2setup_chip_framework,
        InstallCheckId.ANDROID_VERSION to R.string.v2setup_chip_android,
        InstallCheckId.BUILD_PROFILE to R.string.v2setup_chip_build,
        InstallCheckId.MODULE to R.string.v2setup_chip_module,
    )

/**
 * The checks as chips in a grid, with "n of m live" at the end of the caption. A check that passed has a ring with a
 * tick. A check that failed has a ring with a cross. A check that is not live, or did not run, has a dashed ring.
 */
@Composable
private fun SetupChecks(
    checks: List<InstallCheck>,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val states = CheckChips.map { (id, label) -> label to checks.firstOrNull { it.id == id }?.state }
    val live = states.count { it.second == InstallCheck.State.OK }
    val columns =
        when {
            onboardingLargeFont() -> 1
            onboardingNarrow() -> 2
            else -> CHIP_COLUMNS
        }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(
            title = stringResource(R.string.v2setup_checks),
            trailing = {
                Text(stringResource(R.string.v2setup_checks_live, live, states.size), style = NjType.sub, color = roles.mu)
            },
        )
        Column(verticalArrangement = Arrangement.spacedBy(ChipGap)) {
            states.chunked(columns).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                    line.forEach { (label, state) -> CheckChip(stringResource(label), state, Modifier.weight(1f)) }
                    // An empty cell keeps the chips of a short last line at the width of the others.
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** One check: a state mark and one word. A screen reader gets the word and the state. */
@Composable
private fun CheckChip(
    label: String,
    state: InstallCheck.State?,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val live = state == InstallCheck.State.OK
    val failed = state == InstallCheck.State.FAILED
    val stateWord =
        stringResource(
            when {
                live -> R.string.v2setup_state_live
                failed -> R.string.v2setup_state_failed
                else -> R.string.v2setup_state_not_live
            },
        )
    val description = stringResource(R.string.v2setup_chip_a11y, label, stateWord)
    Row(
        modifier
            .clip(ChipShape)
            .background(njCardColor())
            .heightIn(min = 48.dp)
            .padding(horizontal = NjSpacing.sm, vertical = NjSpacing.s)
            .clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            live -> {
                Icon(NjLineIcons.Reviewed, contentDescription = null, tint = roles.tx, modifier = Modifier.size(ChipMark))
            }

            failed -> {
                Icon(NjLineIcons.ClearAll, contentDescription = null, tint = roles.tx, modifier = Modifier.size(ChipMark))
            }

            else -> {
                val ring = roles.tx3
                Box(
                    Modifier.size(ChipMark).drawBehind {
                        val dash = 2.5.dp.toPx()
                        drawCircle(
                            color = ring,
                            radius = size.minDimension * CHIP_RING_RATIO,
                            style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                        )
                    },
                )
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (live || failed) roles.tx else roles.mu,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Chips in one line on a phone of usual width. */
private const val CHIP_COLUMNS = 3

// ------------------------------------------------------------------ this phone

/**
 * The facts of this phone as key and value rows: the model, the Android version with its API level, and what the last
 * check run found for root, the framework and the module.
 */
@Composable
private fun SetupPhone(
    state: OnboardingUiState,
    modifier: Modifier = Modifier,
) {
    val notChecked = stringResource(R.string.v2setup_value_not_checked)
    val root = state.checks.firstOrNull { it.id == InstallCheckId.ROOT }
    val framework = state.checks.firstOrNull { it.id == InstallCheckId.FRAMEWORK }
    val module = state.checks.firstOrNull { it.id == InstallCheckId.MODULE }
    val api = state.checks.firstOrNull { it.id == InstallCheckId.ANDROID_VERSION }?.detail ?: Build.VERSION.SDK_INT.toString()
    val rootValue =
        when (root?.state) {
            null -> notChecked
            InstallCheck.State.OK -> state.rootLabel ?: stringResource(R.string.v2setup_value_granted)
            else -> stringResource(R.string.v2setup_value_no_access)
        }
    val frameworkName = framework?.detail.takeIf { framework?.state == InstallCheck.State.OK }
    val frameworkValue =
        when (framework?.state) {
            null -> notChecked
            InstallCheck.State.OK -> frameworkName ?: stringResource(R.string.v2setup_value_found)
            else -> stringResource(R.string.v2setup_value_not_found)
        }
    val moduleValue =
        when {
            module == null -> notChecked
            module.state == InstallCheck.State.OK -> stringResource(R.string.v2setup_value_active)
            state.rebootPending -> stringResource(R.string.v2setup_value_after_reboot)
            else -> stringResource(R.string.v2setup_value_off)
        }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(stringResource(R.string.v2setup_phone))
        NjGroup {
            OnboardingKeyValueRow(stringResource(R.string.v2setup_phone_model), Build.MODEL.orEmpty().ifBlank { notChecked }, mono = true)
            NjRowDivider()
            OnboardingKeyValueRow(
                stringResource(R.string.v2setup_phone_android),
                stringResource(R.string.v2setup_phone_android_value, Build.VERSION.RELEASE.orEmpty(), api),
                mono = true,
            )
            NjRowDivider()
            OnboardingKeyValueRow(stringResource(R.string.v2setup_phone_root), rootValue)
            NjRowDivider()
            OnboardingKeyValueRow(stringResource(R.string.v2setup_phone_framework), frameworkValue, mono = frameworkName != null)
            NjRowDivider()
            OnboardingKeyValueRow(stringResource(R.string.v2setup_phone_module), moduleValue)
        }
    }
}

// ------------------------------------------------------------------ footer

/**
 * The buttons below the dots. "Continue" is the one filled button; it is on only when [OnboardingUiState.footer] has
 * "Continue", the same rule as before. The other buttons are text buttons: "Check again", "Later", and "Manual steps"
 * while the module is off. Every button waits while a check or the reboot runs.
 */
@Composable
private fun SetupFooter(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
    onManualSteps: () -> Unit,
) {
    val idle = !state.checking && !state.rebooting
    NjPrimaryButton(
        text = stringResource(R.string.onb_continue),
        onClick = { onEvent(OnboardingEvent.Next) },
        enabled = idle && SetupFooterButton.CONTINUE in state.footer,
        modifier = Modifier.fillMaxWidth().njEnter(2),
    )
    val links = state.footer.filter { it != SetupFooterButton.CONTINUE }
    val manual = state.action == SetupAction.OPEN_FRAMEWORK
    if (links.isEmpty() && !manual) return
    val buttons: @Composable (Modifier) -> Unit = { each ->
        links.forEach { button ->
            NjTextButton(
                text = stringResource(footerLabel(button)),
                onClick = {
                    when (button) {
                        SetupFooterButton.CHECK_AGAIN -> onEvent(OnboardingEvent.Retry)
                        SetupFooterButton.CONTINUE -> onEvent(OnboardingEvent.Next)
                        SetupFooterButton.LATER -> onEvent(OnboardingEvent.RebootLater)
                    }
                },
                enabled = idle,
                modifier = each,
            )
        }
        if (manual) {
            NjTextButton(text = stringResource(R.string.v2setup_manual_steps), onClick = onManualSteps, enabled = idle, modifier = each)
        }
    }
    if (onboardingLargeFont()) {
        Column(Modifier.fillMaxWidth().njEnter(2)) { buttons(Modifier.fillMaxWidth()) }
    } else {
        Row(Modifier.fillMaxWidth().njEnter(2), horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            val each = Modifier.weight(1f)
            buttons(each)
        }
    }
}

// ------------------------------------------------------------------ labels

@StringRes
private fun actionLabel(action: SetupAction): Int =
    when (action) {
        SetupAction.GRANT_ROOT -> R.string.onb_grant_root
        SetupAction.CHECK_AGAIN -> R.string.setup_check_again
        SetupAction.OPEN_FRAMEWORK -> R.string.setup_open_lsposed
        SetupAction.REBOOT -> R.string.v2setup_action_reboot
        SetupAction.CONTINUE -> R.string.onb_continue
    }

@StringRes
private fun footerLabel(button: SetupFooterButton): Int =
    when (button) {
        SetupFooterButton.CHECK_AGAIN -> R.string.setup_check_again
        SetupFooterButton.CONTINUE -> R.string.onb_continue
        SetupFooterButton.LATER -> R.string.setup_later
    }

@StringRes
private fun stepTitle(item: SetupItem): Int =
    when (item.row) {
        SetupRow.ROOT -> R.string.onb_root
        SetupRow.FRAMEWORK -> R.string.v2setup_step_framework
        SetupRow.MODULE -> if (item.state == SetupRowState.OK) R.string.v2setup_step_module_on else R.string.v2setup_step_module_off
        SetupRow.REBOOT -> R.string.v2setup_step_reboot
    }

@StringRes
private fun stateLabel(state: SetupRowState): Int =
    when (state) {
        SetupRowState.OK -> R.string.setup_state_ok
        SetupRowState.NEEDS_YOU -> R.string.setup_state_needs_you
        SetupRowState.NEXT -> R.string.setup_state_next
        SetupRowState.WAITING -> R.string.setup_state_waiting
    }

/**
 * The value at the end of a step row, or null. A done step shows what the check found ("Magisk 30700", the framework
 * name). The current step shows "Checking" while a check runs, and the result when its only action is "Check again".
 */
@Composable
private fun stepValue(
    item: SetupItem,
    state: OnboardingUiState,
    current: Boolean,
    checkingNow: Boolean,
): StepValue? =
    when {
        checkingNow -> {
            StepValue(stringResource(R.string.onb_checking))
        }

        item.state == SetupRowState.OK -> {
            when (item.row) {
                SetupRow.ROOT -> {
                    StepValue(state.rootLabel ?: stringResource(R.string.v2setup_value_granted))
                }

                SetupRow.FRAMEWORK -> {
                    val name = state.checks.firstOrNull { it.id == InstallCheckId.FRAMEWORK }?.detail
                    if (name != null) StepValue(name, mono = true) else StepValue(stringResource(R.string.v2setup_value_found))
                }

                SetupRow.MODULE -> {
                    StepValue(stringResource(R.string.v2setup_value_on))
                }

                SetupRow.REBOOT -> {
                    StepValue(stringResource(R.string.v2setup_value_done))
                }
            }
        }

        current && state.cardAction == null && item.row == SetupRow.ROOT -> {
            StepValue(stringResource(R.string.v2setup_value_no_access))
        }

        current && state.cardAction == null && item.row == SetupRow.FRAMEWORK -> {
            StepValue(stringResource(R.string.v2setup_value_not_found))
        }

        else -> {
            null
        }
    }

/** The one short data line under the title of the current step. */
@StringRes
private fun stepFacts(
    row: SetupRow,
    action: SetupAction,
): Int =
    when (row) {
        SetupRow.ROOT -> if (action == SetupAction.GRANT_ROOT) R.string.v2setup_fact_root else R.string.v2setup_fact_root_denied
        SetupRow.FRAMEWORK -> R.string.v2setup_fact_framework
        SetupRow.MODULE -> R.string.v2setup_fact_module
        SetupRow.REBOOT -> R.string.v2setup_fact_reboot
    }

/**
 * The full text of the current step for a screen reader: why NightJar needs root, what to do when a check failed, the
 * three module steps, and why the phone must reboot. The screen shows the same facts as one data line.
 */
@Composable
private fun stepNote(
    row: SetupRow,
    action: SetupAction,
): String {
    val parts =
        when (row) {
            SetupRow.ROOT -> {
                if (action == SetupAction.GRANT_ROOT) {
                    listOf(R.string.onb_root_reason, R.string.onb_root_more)
                } else {
                    // Without a root shell NightJar cannot tell a denied prompt from a missing root manager (the manager
                    // is probed only as root), so one neutral text covers both.
                    listOf(R.string.setup_root_no_access)
                }
            }

            SetupRow.FRAMEWORK -> {
                listOf(R.string.onb_no_framework)
            }

            SetupRow.MODULE -> {
                listOf(
                    R.string.setup_module_step_1,
                    R.string.setup_module_step_2,
                    R.string.setup_module_step_3,
                    R.string.onb_module_scope_reason,
                )
            }

            SetupRow.REBOOT -> {
                listOf(R.string.onb_reboot_reason, R.string.setup_reboot_keeps)
            }
        }
    return parts.map { stringResource(it) }.joinToString(" ")
}
