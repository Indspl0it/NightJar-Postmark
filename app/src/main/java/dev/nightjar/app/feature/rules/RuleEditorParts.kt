package dev.nightjar.app.feature.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.core.security.formatNumber
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.feature.settings.UiFormat
import dev.nightjar.app.ui.components.NjCaption
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.njGroupedItem
import dev.nightjar.app.ui.text.LocalStrings
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.contract.ClassId
import dev.nightjar.rules.StringMatch

// The parts of the rule editor form. The screen and its list sections are in RuleEditorScreen.kt.

private val StatusIconSize = 18.dp

/**
 * The surface of item [index] of [count] in a grouped list of the editor: its own filled surface, 2 dp from the next
 * item, with no divider line. The first item carries the gap above the group.
 */
@Composable
internal fun EditorGroupItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = NjSpacing.m,
                    end = NjSpacing.m,
                    top = if (index == 0) ToolCardGap else NjSpacing.groupGap,
                ).njGroupedItem(index, count),
        content = content,
    )
}

/** The name of a field, with an optional line that says what to enter. */
@Composable
internal fun EditorFieldLabel(
    title: String,
    hint: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = NjType.rowTitle, color = NjTheme.roles.tx)
        if (hint != null) NjCaption(hint)
    }
}

/**
 * Chips that wrap to more lines, for a choice with many values (the message types, the operators). Selection changes
 * the fill; there is no outline. Each chip draws 32 dp high inside a 48 dp touch target.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> EditorChips(
    options: List<NjOption<T>>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val roles = NjTheme.roles
    val colors =
        FilterChipDefaults.filterChipColors(
            containerColor = roles.s2,
            labelColor = roles.tx,
            selectedContainerColor = roles.accContainer,
            selectedLabelColor = roles.acc,
            disabledContainerColor = roles.s2,
            disabledLabelColor = roles.mu,
            disabledSelectedContainerColor = roles.s3,
        )
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        options.forEach { option ->
            key(option.value) {
                FilterChip(
                    selected = option.value in selected,
                    onClick = { onToggle(option.value) },
                    label = { Text(option.label, style = NjType.chip) },
                    enabled = enabled,
                    shape = NjShape.pill,
                    colors = colors,
                    border = null,
                )
            }
        }
    }
}

/** The four operators of a sender, SMSC or content type condition. A stored rule can carry any of them. */
@Composable
internal fun EditorOpChips(
    selected: StringMatch.Op,
    onChange: (StringMatch.Op) -> Unit,
) {
    EditorChips(
        options = StringMatch.Op.entries.map { NjOption(it, stringResource(matchOpLabelRes(it))) },
        selected = setOf(selected),
        onToggle = onChange,
    )
}

/** The head of an added condition: its name and the button that deletes it. */
@Composable
internal fun EditorConditionHeader(
    title: String,
    onRemove: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = NjType.rowTitle, color = NjTheme.roles.tx, modifier = Modifier.weight(1f))
        val removeDescription = stringResource(R.string.rule_edit_remove_condition, title)
        NjTextButton(
            text = stringResource(R.string.action_delete),
            onClick = onRemove,
            destructive = true,
            modifier = Modifier.semantics { contentDescription = removeDescription },
        )
    }
}

/** One line with an icon and plain text: a state or a problem. The icon and the words carry it, not a colour. */
@Composable
internal fun EditorStatusLine(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    strong: Boolean = false,
) {
    val roles = NjTheme.roles
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (strong) roles.tx else roles.mu,
            modifier = Modifier.padding(top = 1.dp).size(StatusIconSize),
        )
        Spacer(Modifier.width(NjSpacing.s))
        Text(text, style = NjType.sub, color = if (strong) roles.tx else roles.mu, modifier = Modifier.weight(1f))
    }
}

/**
 * The problems of one field, next to that field: a warning icon and plain text for each. The rule that stops a block of
 * all normal messages has a "Reason" button that opens its explanation ([onWhy]).
 */
@Composable
internal fun EditorIssueLines(
    issues: List<DraftIssue>,
    modifier: Modifier = Modifier,
    onWhy: (() -> Unit)? = null,
) {
    val shown = issues.distinctBy { it.code to it.field }
    if (shown.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
        shown.forEach { issue ->
            EditorStatusLine(text = editorIssueMessage(issue), icon = NjIcons.Warning, strong = true)
            if (issue.code == DraftIssueCode.BLOCKS_ALL_NORMAL && onWhy != null) {
                NjTextButton(text = stringResource(R.string.rule_edit_why), onClick = onWhy)
            }
        }
    }
}

/** The problems of one text field as one text for the line under the field. Null when the field has no problem. */
@Composable
internal fun editorIssueText(issues: List<DraftIssue>): String? {
    val shown = issues.distinctBy { it.code }
    if (shown.isEmpty()) return null
    return shown.map { editorIssueMessage(it) }.joinToString(" ")
}

@Composable
private fun editorIssueMessage(issue: DraftIssue): String =
    when (issue.code) {
        // EMPTY_VALUE also covers a sender or SMSC that is empty after normalisation ("+", "00").
        DraftIssueCode.EMPTY_VALUE -> stringResource(R.string.rule_edit_error_empty)

        DraftIssueCode.REGEX_INVALID -> stringResource(R.string.rule_edit_error_regex, issue.detail)

        DraftIssueCode.REGEX_TOO_LONG -> stringResource(R.string.rule_edit_error_regex_long)

        DraftIssueCode.PORT_INVALID -> stringResource(R.string.rule_edit_error_port)

        DraftIssueCode.ACTION_NOT_ALLOWED -> stringResource(R.string.rule_edit_error_action)

        DraftIssueCode.BLOCKS_ALL_NORMAL -> stringResource(R.string.rule_edit_error_g05)

        DraftIssueCode.TOO_LARGE -> stringResource(R.string.rule_edit_error_too_large)

        DraftIssueCode.CLASSES_REQUIRED -> stringResource(R.string.rule_edit_error_classes)

        DraftIssueCode.INVALID_VALUE -> stringResource(R.string.rule_edit_error_invalid_value)
    }

/**
 * The rule in one plain sentence, first on the screen: the result, then the messages it applies to. The sentence
 * changes with each edit. A rule that is off says so.
 */
@Composable
internal fun EditorSummary(
    draft: RuleDraft,
    display: NumberDisplay,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    NjCard(modifier) {
        Text(stringResource(R.string.rule_edit_summary), style = NjType.section, color = roles.mu)
        Text(
            text =
                if (draft.classes.isEmpty()) {
                    stringResource(R.string.rule_edit_summary_none)
                } else {
                    stringResource(ruleSentenceRes(draft.action), draftConditionsText(draft, display))
                },
            style = NjType.bodyLarge,
            color = roles.tx,
            modifier = Modifier.padding(top = NjSpacing.xs),
        )
        if (!draft.enabled) {
            EditorStatusLine(
                text = stringResource(R.string.rule_edit_summary_off),
                icon = NjIcons.Info,
                modifier = Modifier.padding(top = NjSpacing.s),
            )
        }
    }
}

/**
 * The conditions of the draft in one line, from the same condition block that a save writes. Each part is a format
 * string, so a translation can order its words. The sender follows `privacy.maskNumbers`; a regex is shown as written,
 * because a mask would hide what it matches.
 */
@Composable
private fun draftConditionsText(
    draft: RuleDraft,
    display: NumberDisplay,
): String {
    val conditions = draft.toConditions()
    val parts = ArrayList<String>(8)
    val classLabels = draft.classes.sortedBy { it.ordinal }.map { stringResource(classLabelRes(it)) }
    parts += joinWith(classLabels, R.string.rule_edit_name_join)
    conditions.originator()?.let { match ->
        val value = if (match.op() == StringMatch.Op.REGEX) match.value() else formatNumber(match.value(), display).orEmpty()
        parts += stringResource(R.string.rules_sum_from, stringResource(matchOpLabelRes(match.op())), value)
    }
    conditions.slot()?.let { parts += stringResource(R.string.rule_edit_sim_slot, it + 1) }
    conditions.port()?.let { port ->
        parts +=
            if (port.from() == port.to()) {
                stringResource(R.string.rule_edit_preview_port, port.from())
            } else {
                stringResource(R.string.rules_sum_port_range, port.from(), port.to())
            }
    }
    conditions.contentType()?.let { parts += stringResource(R.string.rules_sum_content_type, it.value()) }
    conditions.smsc()?.let { parts += stringResource(R.string.rules_sum_smsc, it.value()) }
    conditions.roaming()?.let {
        parts += stringResource(if (it) R.string.rule_edit_roaming_only else R.string.rule_edit_roaming_not)
    }
    conditions.textContains()?.let { parts += stringResource(R.string.rules_sum_text, it) }
    draft.subtypes?.takeIf { it.isNotEmpty() }?.let { subtypes ->
        val labels = subtypes.map { editorSubtypeLabel(draft.classes, it) }
        parts += stringResource(R.string.rules_sum_subtypes, joinWith(labels, R.string.list_join))
    }
    return joinWith(parts, R.string.sum_join)
}

/**
 * What the draft matches in the messages that NightJar recorded: "Matches n of m recorded messages", how many of them a
 * safety limit changes, and the limit of the sample. A draft that cannot be saved has no count, and the card says why.
 * While a new run is on its way, the last count stays with a line that says so.
 */
@Composable
internal fun EditorHistory(
    state: RuleEditorUiState,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val history = state.history
    NjCard(modifier) {
        Text(stringResource(R.string.rule_edit_history_title), style = NjType.section, color = roles.mu)
        Column(
            modifier = Modifier.padding(top = NjSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
        ) {
            when {
                !state.canPreviewHistory -> {
                    EditorStatusLine(stringResource(R.string.rule_edit_history_blocked), NjIcons.Info)
                }

                state.historyFailed -> {
                    EditorStatusLine(stringResource(R.string.rule_edit_history_failed), NjIcons.Warning, strong = true)
                }

                history == null -> {
                    EditorStatusLine(stringResource(R.string.rule_edit_history_pending), NjIcons.Info)
                }

                else -> {
                    Text(historyHeadline(history), style = NjType.cardTitle, color = roles.tx)
                    if (history.clamped > 0) {
                        val clamped = history.clamped
                        NjCaption(pluralStringResource(R.plurals.rule_edit_history_clamped, clamped, clamped))
                    }
                    if (state.historyPending) {
                        EditorStatusLine(stringResource(R.string.rule_edit_history_pending), NjIcons.Info)
                    }
                    // The honest limit of the count: it is a sample, not every message the rule can meet.
                    NjCaption(stringResource(R.string.rule_edit_history_limit, history.windowDays))
                }
            }
        }
    }
}

/** "Matches n of m recorded messages." With no recorded message of the selected types, the line says that. */
@Composable
private fun historyHeadline(history: PreviewResult): String =
    when {
        history.scanned == 0 -> {
            stringResource(R.string.rule_edit_history_no_sample, history.windowDays)
        }

        history.count == 0 -> {
            pluralStringResource(R.plurals.rule_edit_history_no_match, history.scanned, history.scanned)
        }

        else -> {
            pluralStringResource(R.plurals.rule_edit_history_of, history.scanned, history.count, history.scanned)
        }
    }

/** One recorded message that the draft matches: its type, the sender and the time, and the action after the limits. */
@Composable
internal fun EditorHistoryRow(
    match: PreviewMatch,
    display: NumberDisplay,
) {
    val sender =
        match.originator?.let { formatNumber(it, display) }?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.rule_edit_history_no_sender)
    NjListRow(
        title = stringResource(classLabelRes(match.classId)),
        supporting = stringResource(R.string.sum_join, sender, UiFormat.dateTime(match.receivedAtWall)),
        trailingValue = stringResource(verdictLabelRes(match.action)),
    )
}

/** Why a pasted PDU cannot be tested, for the line under the field. Null for an empty field or a decoded PDU. */
@Composable
internal fun editorPduError(preview: RulePreview): String? =
    if (preview is RulePreview.Invalid) {
        val reason =
            when (preview.reason) {
                RulePreview.InvalidReason.MALFORMED -> R.string.rule_edit_preview_malformed
                RulePreview.InvalidReason.NO_FIELDS -> R.string.rule_edit_preview_no_fields
            }
        stringResource(R.string.rule_edit_preview_error, stringResource(reason))
    } else {
        null
    }

/** The decoded PDU and the result of the draft for it: the fields the rule can test, match or no match, the action. */
@Composable
internal fun EditorPduResult(
    preview: RulePreview,
    display: NumberDisplay,
) {
    if (preview !is RulePreview.Decoded) return
    val roles = NjTheme.roles
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(roles.s2, NjShape.field)
                .padding(NjSpacing.m),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val facts = ArrayList<String>(4)
        preview.originator?.let { facts += stringResource(R.string.rule_edit_preview_sender, formatNumber(it, display).orEmpty()) }
        preview.smsc?.let { facts += stringResource(R.string.rule_edit_preview_smsc, it) }
        preview.matchedClass?.let { facts += stringResource(R.string.rule_edit_preview_type, stringResource(classLabelRes(it))) }
        preview.destinationPort?.let { facts += stringResource(R.string.rule_edit_preview_port, it) }
        facts.forEach { Text(it, style = NjType.sub, color = roles.mu) }
        EditorStatusLine(
            text =
                stringResource(
                    if (preview.matched) R.string.rule_edit_preview_match else R.string.rule_edit_preview_no_match,
                ),
            icon = if (preview.matched) NjIcons.Check else NjIcons.Info,
            strong = true,
            modifier = Modifier.padding(top = NjSpacing.xs),
        )
        preview.action?.let { action ->
            Text(
                stringResource(R.string.rule_edit_preview_outcome, stringResource(verdictLabelRes(action))),
                style = NjType.body,
                color = roles.tx,
            )
        }
        if (preview.clamped) NjCaption(stringResource(R.string.rule_edit_preview_clamped))
    }
}

/**
 * The sticky footer: the reason Save is off (when it is), with an icon, above the full-width Save button. A tonal
 * surface with no outline.
 */
@Composable
internal fun EditorSaveBar(
    block: SaveBlock,
    issueCount: Int,
    onSave: () -> Unit,
) {
    val reason =
        when (block) {
            SaveBlock.NONE -> null
            SaveBlock.SAVING -> stringResource(R.string.rule_edit_save_reason_saving)
            SaveBlock.NO_TYPE -> stringResource(R.string.rule_edit_save_reason_type)
            SaveBlock.ISSUES -> pluralStringResource(R.plurals.rule_edit_save_reason_errors, issueCount, issueCount)
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(NjTheme.roles.s1)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        if (reason != null) EditorStatusLine(text = reason, icon = NjIcons.Info, strong = true)
        NjPrimaryButton(
            text = stringResource(R.string.rule_edit_save),
            onClick = onSave,
            enabled = block == SaveBlock.NONE,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The name the editor offers while the user has not typed one. The sender follows the mask setting. */
@Composable
internal fun editorSuggestedName(
    draft: RuleDraft,
    display: NumberDisplay,
): String {
    val labels = draft.classes.sortedBy { it.ordinal }.map { stringResource(classLabelRes(it)) }
    if (labels.isEmpty()) return ""
    val from = formatNumber(draft.fromValue.trim(), display).orEmpty()
    if (from.isNotEmpty()) return stringResource(R.string.rule_edit_name_suggestion, labels.first(), from)
    return joinWith(labels, R.string.rule_edit_name_join)
}

/** The title of a subtype [code] of one of [classes]; the code itself when no row names it. */
@Composable
internal fun editorSubtypeLabel(
    classes: Set<ClassId>,
    code: String,
): String {
    val profile = classes.firstNotNullOfOrNull { ClassRegistry.subtype(it, code) } ?: return code
    return LocalStrings.current.get(profile.titleKey)
}
