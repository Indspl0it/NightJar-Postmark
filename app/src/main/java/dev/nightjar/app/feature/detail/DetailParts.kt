package dev.nightjar.app.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.domain.PrimaryAction
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.badgeContainer
import dev.nightjar.app.ui.components.severityColor
import dev.nightjar.app.ui.components.typeIconFor
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.SeverityTokens
import dev.nightjar.contract.Severity

// The parts of the Detail screen. The screen shows data, not sentences: a head card with one data line, a numbered
// timeline, rows of key and value, one size bar and the actions. A fact that needs a sentence is in the text for
// the screen reader. The head badge is the only severity colour.

private val BADGE_SIZE = 48.dp
private val BADGE_ICON = 26.dp
private val MIN_TOUCH = 48.dp
private val ROW_MIN = 56.dp
private val STEP_BADGE = 22.dp

/** Lines of the head title before it ends with an ellipsis. Enough for the longest type name at 200 % font. */
private const val HEAD_TITLE_LINES = 6
private val STEP_LINE = 1.5.dp
private val PIP_WIDTH = 14.dp
private val PIP_HEIGHT = 5.dp
private val SIZE_BAR_HEIGHT = 16.dp
private val SIZE_SEGMENT_SHAPE = RoundedCornerShape(5.dp)
private const val PIP_COUNT = 3

/** Rows and buttons go to one column above this font scale: two texts do not fit side by side. */
private const val STACK_FONT_SCALE = 1.3f

/** A value longer than this goes under its key. */
private const val VALUE_INLINE_MAX = 18

/** The smallest share of the size bar for one part, so a part of a few bytes is still visible. */
private const val MIN_SEGMENT_SHARE = 0.03f

/** How much of the accent the body part of the size bar has. */
private const val BODY_TINT = 0.45f

/** A section: a caption with an optional value at the end ([aside]), then the content. */
@Composable
internal fun DetailSection(
    title: String,
    modifier: Modifier = Modifier,
    aside: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val trailing: (@Composable () -> Unit)? =
        if (aside != null) {
            { Text(aside, style = NjType.sectionAside, color = NjTheme.roles.mu, maxLines = 1) }
        } else {
            null
        }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(title = title, trailing = trailing)
        content()
    }
}

/** Rows on one group surface, with the 2 dp gap between two rows. An empty list draws nothing. */
@Composable
internal fun DetailRowGroup(
    rows: List<@Composable () -> Unit>,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    NjGroup(modifier) {
        rows.forEachIndexed { index, row ->
            if (index > 0) NjRowDivider()
            row()
        }
    }
}

/** A captioned group of key and value rows, one for each fact. */
@Composable
internal fun DetailFactGroup(
    title: String,
    facts: List<DetailFact>,
    modifier: Modifier = Modifier,
) {
    if (facts.isEmpty()) return
    DetailSection(title = title, modifier = modifier) {
        NjGroup {
            facts.forEachIndexed { index, fact ->
                if (index > 0) NjRowDivider()
                DetailKvRow(label = fact.label, value = fact.value, mono = fact.mono)
            }
        }
    }
}

/**
 * The head card: the severity badge, the type name, one data line (sender, SIM, outcome, severity) and the time. A
 * screen reader also reads what happened to the message and what the type is.
 */
@Composable
internal fun DetailHeadCard(
    view: DetailView,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val line = headLine(view)
    val fact = if (view.outcome == MessageOutcome.ON_HOLD && !view.canRelease) R.string.md_fact_on_hold_fixed else view.outcome.sentence
    val spoken =
        listOf(line, view.timeText, stringResource(fact), view.explanation).filter { it.isNotBlank() }.joinToString("\n")
    NjCard(modifier = modifier, padding = NjSpacing.cardPadding) {
        Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.rowGap), verticalAlignment = Alignment.CenterVertically) {
            SeverityBadge(view)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    view.title,
                    style = NjType.heroTitle,
                    color = roles.tx,
                    maxLines = HEAD_TITLE_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Column(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
                    if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodyMedium, color = roles.mu)
                    if (view.timeText.isNotBlank()) {
                        Text(view.timeText, style = MaterialTheme.typography.bodyMedium, color = roles.mu)
                    }
                }
            }
        }
    }
}

/** "+1…821 · SIM 1 · Blocked · High": the sender in its short form, the SIM, the outcome and the severity word. */
@Composable
private fun headLine(view: DetailView): String {
    val sender = view.originatorText?.takeIf { it.isNotBlank() }?.let { shortSender(it) }
    val severity = if (view.severity == Severity.INFO) null else SeverityTokens.label(view.severity)
    val test = if (view.debugTest) stringResource(R.string.detail_debug_test) else null
    return listOfNotNull(sender, view.simLabel, stringResource(view.outcome.word), severity, test).joinToString(DATA_SEPARATOR)
}

/**
 * The 48 dp badge. A message above normal severity shows the severity glyph in the severity colour on a tonal
 * circle. A normal message shows its type icon on a neutral circle, so a calm message has no colour mark.
 */
@Composable
private fun SeverityBadge(view: DetailView) {
    val roles = NjTheme.roles
    val flagged = view.severity != Severity.INFO
    val tint = if (flagged) severityColor(roles, view.severity) else roles.mu
    val description = stringResource(R.string.ml_severity_cd, SeverityTokens.label(view.severity))
    Box(
        modifier =
            Modifier
                .size(BADGE_SIZE)
                .clip(CircleShape)
                .background(if (flagged) badgeContainer(roles, tint) else roles.s3)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (flagged) SeverityTokens.icon(view.severity) else typeIconFor(view.family),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(BADGE_ICON),
        )
    }
}

/**
 * The "What happened" timeline: a number, the short name of the step, its raw value and the time. A step with a
 * linked message (a delivery report, or the sent message of a report) opens that message when the user taps it.
 */
@Composable
internal fun DetailTimeline(
    steps: List<TimelineStep>,
    onOpenMessage: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = NjSpacing.xs)) {
        steps.forEachIndexed { index, step ->
            TimelineStepRow(number = index + 1, step = step, last = index == steps.lastIndex, onOpenMessage = onOpenMessage)
        }
    }
}

@Composable
private fun TimelineStepRow(
    number: Int,
    step: TimelineStep,
    last: Boolean,
    onOpenMessage: (Long) -> Unit,
) {
    val roles = NjTheme.roles
    val link = step.linkId
    val stacked = LocalDensity.current.fontScale > STACK_FONT_SCALE
    val spoken = stringResource(R.string.v2det_step_cd, number, step.text, step.time)
    // The step that stopped or failed the message has the filled number. No step has a severity colour.
    val strong = step.tone == TimelineTone.HOLD || step.tone == TimelineTone.BLOCK || step.tone == TimelineTone.FAIL
    val click =
        if (link != null) {
            Modifier.heightIn(min = MIN_TOUCH).clickable(role = Role.Button) { onOpenMessage(link) }
        } else {
            Modifier
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .then(click)
                .clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.sm),
    ) {
        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            val fill = if (strong) Modifier.background(roles.tx) else Modifier.border(STEP_LINE, roles.mu, CircleShape)
            Box(
                modifier =
                    Modifier
                        .sizeIn(minWidth = STEP_BADGE, minHeight = STEP_BADGE)
                        .clip(CircleShape)
                        .then(fill)
                        .padding(horizontal = NjSpacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (strong) roles.bg else roles.tx,
                    maxLines = 1,
                )
            }
            if (!last) Box(Modifier.width(STEP_LINE).weight(1f).background(roles.line))
        }
        Column(
            modifier = Modifier.weight(1f).padding(bottom = if (last) 0.dp else NjSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(step.label.ifBlank { step.text }, style = MaterialTheme.typography.titleSmall, color = roles.tx)
            // At a large font the time goes under the step, so the name keeps the full width.
            val data = if (stacked) listOf(step.data, step.time).filter { it.isNotBlank() }.joinToString(DATA_SEPARATOR) else step.data
            if (data.isNotBlank()) Text(data, style = NjType.mono, color = roles.mu)
        }
        if (!stacked) Text(step.time, style = NjType.mono, color = roles.mu, maxLines = 1)
        // A step that opens a linked message shows the chevron of a list row.
        if (link != null) {
            Icon(NjIcons.Chevron, contentDescription = null, tint = roles.mu, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * One anomaly: the wire code in monospace with the name under it, then the strength as three marks and the severity
 * word. An anomaly without a code shows its name alone.
 */
@Composable
internal fun DetailAnomalyRow(
    row: AnomalyRow,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val word = SeverityTokens.label(row.severity)
    val hasCode = row.code.isNotBlank() && row.code != row.text
    val spoken = if (hasCode) stringResource(R.string.v2det_anomaly_cd, row.text, row.code, word) else row.text + "\n" + word
    val stacked = LocalDensity.current.fontScale > STACK_FONT_SCALE
    val names: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (hasCode) {
                Text(row.code, style = NjType.mono.copy(fontWeight = FontWeight.Medium), color = roles.tx)
                Text(row.text, style = MaterialTheme.typography.bodySmall, color = roles.mu)
            } else {
                Text(row.text, style = MaterialTheme.typography.titleSmall, color = roles.tx)
            }
        }
    }
    val strength: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.s), verticalAlignment = Alignment.CenterVertically) {
            StrengthMarks(filled = strengthOf(row.severity))
            Text(word, style = MaterialTheme.typography.bodyMedium, color = roles.mu, maxLines = 1)
        }
    }
    val base =
        modifier
            .fillMaxWidth()
            .heightIn(min = ROW_MIN)
            .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp)
            .clearAndSetSemantics { contentDescription = spoken }
    if (stacked) {
        Column(base, verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
            names(Modifier.fillMaxWidth())
            strength()
        }
    } else {
        Row(base, horizontalArrangement = Arrangement.spacedBy(NjSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            names(Modifier.weight(1f))
            strength()
        }
    }
}

/** How many of the three strength marks an anomaly of [severity] fills. */
internal fun strengthOf(severity: Severity): Int =
    when (severity) {
        Severity.HIGH -> PIP_COUNT
        Severity.SUSPICIOUS -> 2
        Severity.NOTABLE, Severity.INFO -> 1
    }

/** Three small marks; [filled] of them are in the text colour. They never use a severity colour. */
@Composable
private fun StrengthMarks(filled: Int) {
    val roles = NjTheme.roles
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(PIP_COUNT) { index ->
            Box(
                Modifier
                    .size(width = PIP_WIDTH, height = PIP_HEIGHT)
                    .clip(NjShape.meterSegment)
                    .background(if (index < filled) roles.tx else roles.s4),
            )
        }
    }
}

/**
 * One key and value row. The value is monospace when [mono] is true. A long value, or any value at a large font,
 * goes under its key. [spoken] replaces the row for a screen reader with a full sentence. With [onClick] the whole
 * row is a button; a row without it has a value that the user can select.
 */
@Composable
internal fun DetailKvRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = true,
    spoken: String? = null,
    trailingIcon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
) {
    val roles = NjTheme.roles
    val stacked = LocalDensity.current.fontScale > STACK_FONT_SCALE || value.length > VALUE_INLINE_MAX
    val valueStyle = if (mono) NjType.mono else MaterialTheme.typography.bodyMedium
    val selectable = onClick == null && spoken == null
    val click =
        if (onClick != null) {
            Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
        } else {
            Modifier
        }
    val speech = if (spoken != null) Modifier.clearAndSetSemantics { contentDescription = spoken } else Modifier
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .then(click)
                .heightIn(min = ROW_MIN)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp)
                .then(speech),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (stacked) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = roles.mu)
                if (value.isNotBlank()) KvValue(value, valueStyle, TextAlign.Start, selectable)
            }
        } else {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = roles.mu, modifier = Modifier.weight(1f))
            if (value.isNotBlank()) KvValue(value, valueStyle, TextAlign.End, selectable)
        }
        if (trailingIcon != null) {
            Icon(trailingIcon, contentDescription = null, tint = roles.mu, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun KvValue(
    value: String,
    style: TextStyle,
    align: TextAlign,
    selectable: Boolean,
) {
    val text: @Composable () -> Unit = { Text(value, style = style, color = NjTheme.roles.tx, textAlign = align) }
    if (selectable) SelectionContainer { text() } else text()
}

/** One part of the size bar. */
private data class SizePart(
    val label: String,
    val bytes: Int,
    val color: Color,
)

/**
 * The size of the message as one thick bar, split into the parts that the message has, with the byte count of each
 * part under it. The bar uses greys and the accent only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailSizeBar(
    split: SizeSplit,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val parts =
        listOf(
            SizePart(stringResource(R.string.v2det_size_header), split.header, roles.s4),
            SizePart(stringResource(R.string.v2det_size_udh), split.udh, roles.tx3),
            SizePart(stringResource(R.string.v2det_size_wsp), split.wsp, roles.acc),
            SizePart(stringResource(R.string.v2det_size_body), split.body, lerp(roles.s1, roles.acc, BODY_TINT)),
        ).filter { it.bytes > 0 }
    if (parts.isEmpty()) return
    val total = stringResource(R.string.v2det_bytes, split.total)
    val spoken = stringResource(R.string.v2det_size_cd, total, parts.joinToString(", ") { "${it.label} ${it.bytes}" })
    val floor = split.total * MIN_SEGMENT_SHARE
    DetailSection(title = stringResource(R.string.v2det_group_size), modifier = modifier, aside = total) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = NjSpacing.xs).clearAndSetSemantics { contentDescription = spoken },
            verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
        ) {
            Row(Modifier.fillMaxWidth().height(SIZE_BAR_HEIGHT), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                parts.forEach { part ->
                    Box(
                        Modifier
                            .weight(maxOf(part.bytes.toFloat(), floor))
                            .fillMaxHeight()
                            .clip(SIZE_SEGMENT_SHAPE)
                            .background(part.color),
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NjSpacing.m),
                verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
            ) {
                parts.forEach { part ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(part.color))
                        Text(part.label, style = MaterialTheme.typography.bodySmall, color = roles.mu)
                        Text(part.bytes.toString(), style = NjType.mono, color = roles.tx)
                    }
                }
            }
        }
    }
}

/**
 * The message text behind a tap: the card shows the character count, and "Show text" shows the text. Each paragraph
 * takes its direction from its own first strong character, so right-to-left and left-to-right lines in one message
 * both start on the correct side. The text is selectable.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailTextCard(
    text: String,
    view: DetailView,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var shown by rememberSaveable(view.id) { mutableStateOf(false) }
    val paragraphs = remember(text) { textParagraphs(text) }
    val count = remember(text) { text.codePointCount(0, text.length) }
    val style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
    DetailSection(
        title = stringResource(R.string.md_section_text),
        modifier = modifier,
        aside = pluralStringResource(R.plurals.v2det_chars, count, count),
    ) {
        NjCard {
            if (shown) {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth()) {
                        paragraphs.forEach { paragraph ->
                            Text(paragraph, style = style, color = NjTheme.roles.tx, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
                Spacer(Modifier.height(NjSpacing.s))
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
                verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
            ) {
                NjTonalButton(
                    text = stringResource(if (shown) R.string.v2det_text_hide else R.string.v2det_text_show),
                    onClick = { shown = !shown },
                )
                NjTextButton(text = stringResource(R.string.detail_copy_text), onClick = onCopy)
            }
        }
    }
}

/**
 * The parts of a multipart message as rows: the time range (a tap shows the time of each part), the number of parts
 * that the message still waits for, and the date when Android removes the held parts.
 */
@Composable
internal fun DetailPartsGroup(
    view: DetailView,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(view.id) { mutableStateOf(false) }
    val count = view.parts.size
    val purge = view.purgeText
    val rows =
        buildList<@Composable () -> Unit> {
            if (count > 0) {
                val first = view.parts.first().at
                val last = view.parts.last().at
                add {
                    DetailKvRow(
                        label = stringResource(R.string.v2det_k_times),
                        value = if (first == last) first else stringResource(R.string.v2det_time_range, first, last),
                        onClick = { expanded = !expanded },
                        onClickLabel = stringResource(if (expanded) R.string.md_parts_hide else R.string.md_parts_show),
                    )
                }
                if (expanded) {
                    view.parts.forEach { part ->
                        add { DetailKvRow(label = stringResource(R.string.detail_part, part.index), value = part.at) }
                    }
                }
            }
            if (view.partsWaiting > 0) {
                add { DetailKvRow(label = stringResource(R.string.v2det_k_waiting), value = view.partsWaiting.toString()) }
            }
            if (purge != null) {
                add { DetailKvRow(label = stringResource(R.string.v2det_k_purge), value = purge, mono = false) }
            }
        }
    if (rows.isEmpty()) return
    DetailSection(
        title = stringResource(R.string.v2det_group_parts),
        modifier = modifier,
        aside = if (count > 0) count.toString() else null,
    ) {
        DetailRowGroup(rows)
    }
}

/**
 * The policy facts as rows: what the active rules do with this type now, a rule action that had no effect, a hold
 * that the user cannot release, a corrected type and a format error. Each row has its full sentence for a screen
 * reader. A message with none of these facts draws nothing.
 */
@Composable
internal fun DetailPolicyGroup(
    view: DetailView,
    modifier: Modifier = Modifier,
) {
    if (!hasPolicyRows(view)) return
    val rows =
        buildList<@Composable () -> Unit> {
            if (view.policyData.isNotBlank()) {
                add {
                    val off = if (view.policyNotEnforced) stringResource(R.string.md_policy_blocking_off) else ""
                    DetailKvRow(
                        label = stringResource(R.string.v2det_k_policy),
                        value = view.policyData,
                        mono = false,
                        spoken = listOf(view.policyText, off).filter { it.isNotBlank() }.joinToString("\n").ifBlank { null },
                    )
                }
            }
            if (ruleHadNoEffect(view.ruleAction, view.outcome)) {
                add {
                    DetailKvRow(
                        label = stringResource(R.string.v2det_k_rule_effect),
                        value = stringResource(R.string.v2det_v_none),
                        mono = false,
                        spoken = stringResource(R.string.md_rule_no_effect),
                    )
                }
            }
            if (view.outcome == MessageOutcome.ON_HOLD && !view.canRelease) {
                add {
                    DetailKvRow(
                        label = stringResource(R.string.v2det_k_release),
                        value = stringResource(R.string.v2det_v_not_possible),
                        mono = false,
                        spoken = stringResource(R.string.md_fact_on_hold_fixed),
                    )
                }
            }
            if (view.typeCorrected) {
                add {
                    DetailKvRow(
                        label = stringResource(R.string.v2det_k_type),
                        value = stringResource(R.string.v2det_v_corrected),
                        mono = false,
                        spoken = stringResource(R.string.md_type_corrected),
                    )
                }
            }
            if (view.malformed) {
                add {
                    DetailKvRow(
                        label = stringResource(R.string.v2det_k_format),
                        value = stringResource(R.string.v2det_v_malformed),
                        mono = false,
                        spoken = stringResource(R.string.md_malformed),
                    )
                }
            }
        }
    DetailSection(title = stringResource(R.string.v2det_group_policy), modifier = modifier) { DetailRowGroup(rows) }
}

/** True when [DetailPolicyGroup] has a row for [view]. */
internal fun hasPolicyRows(view: DetailView): Boolean {
    val fixedHold = view.outcome == MessageOutcome.ON_HOLD && !view.canRelease
    val noEffect = ruleHadNoEffect(view.ruleAction, view.outcome)
    return listOf(view.policyData.isNotBlank(), noEffect, fixedHold, view.typeCorrected, view.malformed).any { it }
}

/**
 * The actions. A message on hold has Release as the primary button. A message that was shown and is suspicious or
 * above has "Block similar" as the primary button; for a normal one it is a text button. Under the primary button
 * are the text buttons: allow the sender, trust the app, block similar messages and export. Delete, star and copy
 * are in the top bar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailActions(
    view: DetailView,
    onAction: (DetailAction) -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canRelease = DetailButton.RELEASE in view.buttons
    val canBlock = DetailButton.BLOCK_SIMILAR in view.buttons
    val blockPrimary = canBlock && !canRelease && view.severity.ordinal >= Severity.SUSPICIOUS.ordinal
    val offered = listOf(view.primary, view.secondary)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (canRelease) {
            NjPrimaryButton(
                text = stringResource(R.string.md_action_release),
                onClick = { onAction(DetailAction.Release) },
                modifier = Modifier.fillMaxWidth(),
                icon = DetailIcons.Release,
            )
        } else if (blockPrimary) {
            NjPrimaryButton(
                text = stringResource(R.string.v2det_block_similar),
                onClick = { onAction(DetailAction.OpenRule) },
                modifier = Modifier.fillMaxWidth(),
                icon = DetailIcons.Block,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(NjSpacing.xs, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
        ) {
            // The two sender actions need a sender or an app, so a message without one does not offer them.
            if (PrimaryAction.MARK_EXPECTED in offered && view.originator != null) {
                NjTextButton(text = stringResource(R.string.v2det_allow_sender), onClick = { onAction(DetailAction.MarkExpected) })
            }
            if (PrimaryAction.TRUST_APP in offered && view.packageName != null) {
                NjTextButton(text = stringResource(R.string.v2det_trust_app), onClick = { onAction(DetailAction.TrustApp) })
            }
            if (canBlock && !blockPrimary) {
                NjTextButton(text = stringResource(R.string.v2det_block_similar), onClick = { onAction(DetailAction.OpenRule) })
            }
            NjTextButton(text = stringResource(R.string.detail_export), onClick = onExport)
        }
    }
}
