package dev.nightjar.app.feature.firewall

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.ui.components.NjBottomSheet
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.familyLabel
import dev.nightjar.app.ui.theme.NJ_DISABLED_ALPHA
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.contract.Verdict

/**
 * The action sheet of one class: the class name, its code and family, one line that says what the class is and why an
 * action is locked, and the four actions as radio rows. An action that this class cannot have stays in the list, off,
 * with the limit as a tag. With [controlsOn] false (read-only screen or a write in progress) every action is off and a
 * tag says why. A tap on an action calls [onChoose]; the caller closes the sheet.
 */
@Composable
internal fun ClassActionSheet(
    row: FirewallRow,
    controlsOn: Boolean,
    saving: Boolean,
    onChoose: (Verdict) -> Unit,
    onDismiss: () -> Unit,
) {
    val roles = NjTheme.roles
    val family = familyLabel(ClassRegistry.of(row.classId).family)
    val code = row.classId.name
    val codeSpoken = stringResource(R.string.v2prot_cd_class_code, code, family)
    val description = typeDescriptionRes(row.classId)?.let { stringResource(it) }
    val why = row.toCard().reason?.let { stringResource(whyRes(it)) }
    val info = listOfNotNull(description, why).joinToString(" ")
    val choices = actionChoices(row)
    NjBottomSheet(onDismiss = onDismiss, title = stringResource(protectionLabelRes(row.classId))) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = NjSpacing.m),
            verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
        ) {
            Text(
                text = "$code · $family",
                style = NjType.mono,
                color = roles.mu,
                modifier = Modifier.semantics { contentDescription = codeSpoken },
            )
            if (info.isNotEmpty()) Text(text = info, style = MaterialTheme.typography.bodyMedium, color = roles.mu)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = NjSpacing.s).heightIn(min = LabelMinHeight),
                horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.v2prot_sheet_action),
                    style = NjType.section,
                    color = roles.tx,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                if (!controlsOn) StateTag(stringResource(if (saving) R.string.v2prot_tag_saving else R.string.v2prot_tag_read_only))
            }
            NjGroup {
                choices.forEachIndexed { index, choice ->
                    if (index > 0) NjRowDivider()
                    ActionChoiceRow(
                        label = stringResource(verdictWordRes(choice.verdict)),
                        tag = choice.limit?.let { stringResource(limitTagRes(it)) },
                        selected = choice.selected,
                        enabled = controlsOn && choice.enabled,
                        onSelect = { onChoose(choice.verdict) },
                    )
                }
            }
        }
    }
}

/** One action as a radio row. [tag] names the limit of an action that is off. */
@Composable
private fun ActionChoiceRow(
    label: String,
    tag: String?,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val roles = NjTheme.roles
    val stack = stackRows()
    val labelColor = if (enabled || selected) roles.tx else roles.tx.copy(alpha = NJ_DISABLED_ALPHA)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = ChoiceMinHeight)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        if (stack) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
                Text(text = label, style = MaterialTheme.typography.titleMedium, color = labelColor)
                if (tag != null) StateTag(tag)
            }
        } else {
            Text(text = label, style = MaterialTheme.typography.titleMedium, color = labelColor, modifier = Modifier.weight(1f))
            if (tag != null) StateTag(tag)
        }
    }
}

/** A short state or limit as a small tag. */
@Composable
private fun StateTag(text: String) {
    val roles = NjTheme.roles
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = roles.mu,
        maxLines = 1,
        modifier = Modifier.clip(NjShape.pill).background(roles.s3).padding(horizontal = NjSpacing.s, vertical = TagPadding),
    )
}

@StringRes
private fun limitTagRes(limit: ChoiceLimit): Int =
    when (limit) {
        ChoiceLimit.NO_HOOK -> R.string.v2prot_tag_no_hook
        ChoiceLimit.NOT_SUPPORTED -> R.string.v2prot_tag_not_supported
    }

/** The "why" sentence of a class with a locked action. It follows the class description in the sheet. */
@StringRes
private fun whyRes(reason: ActionReason): Int =
    when (reason) {
        ActionReason.LOCKED -> R.string.prot_x_reason_locked
        ActionReason.ALLOW_OR_NOTIFY -> R.string.v2prot_why_allow_notify
        ActionReason.NO_HOLD -> R.string.prot_why_no_hold
        ActionReason.NO_BLOCK -> R.string.prot_x_reason_no_block
        ActionReason.NOT_ENFORCED -> R.string.prot_x_reason_not_enforced
    }

private val ChoiceMinHeight = 56.dp
private val LabelMinHeight = 24.dp
private val TagPadding = 3.dp
