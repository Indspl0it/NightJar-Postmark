package dev.nightjar.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import kotlin.math.roundToInt

/**
 * The outcome of a counted message. Each outcome has its own fill pattern, so the chart reads without colour:
 * [SHOWN] is a soft solid fill, [HELD] is a diagonal hatch and [BLOCKED] is a strong solid fill. No outcome uses a
 * severity colour.
 */
enum class NjOutcome { SHOWN, HELD, BLOCKED }

/** One bar of [NjOutcomeChart]: the counts of one day. */
@Immutable
data class NjOutcomeBar(
    val shown: Int,
    val held: Int,
    val blocked: Int,
) {
    val total: Int get() = shown + held + blocked
}

/** One entry of [NjOutcomeLegend]: the pattern, its word and its count as text. */
@Immutable
data class NjOutcomeLegendItem(
    val outcome: NjOutcome,
    val label: String,
    val value: String,
)

/** The colours of the three outcome fills, all neutral or accent roles. */
@Immutable
private data class OutcomeColors(
    val shown: Color,
    val held: Color,
    val heldTrack: Color,
    val blocked: Color,
)

@Composable
private fun outcomeColors(): OutcomeColors {
    val roles = NjTheme.roles
    return OutcomeColors(
        shown = roles.mu.copy(alpha = SHOWN_ALPHA),
        held = roles.acc,
        heldTrack = roles.acc.copy(alpha = HELD_TRACK_ALPHA),
        blocked = roles.tx,
    )
}

/** Draws the fill of [outcome] into [rect]. The hatch lines of [NjOutcome.HELD] run at 45 degrees. */
private fun DrawScope.drawOutcomeFill(
    outcome: NjOutcome,
    rect: Rect,
    colors: OutcomeColors,
) {
    if (rect.width <= 0f || rect.height <= 0f) return
    when (outcome) {
        NjOutcome.SHOWN -> {
            drawRect(colors.shown, rect.topLeft, rect.size)
        }

        NjOutcome.BLOCKED -> {
            drawRect(colors.blocked, rect.topLeft, rect.size)
        }

        NjOutcome.HELD -> {
            drawRect(colors.heldTrack, rect.topLeft, rect.size)
            val step = HatchStep.toPx()
            val stroke = HatchStroke.toPx()
            clipRect(rect.left, rect.top, rect.right, rect.bottom) {
                var x = rect.left - rect.height
                while (x < rect.right) {
                    drawLine(colors.held, Offset(x, rect.bottom), Offset(x + rect.height, rect.top), strokeWidth = stroke)
                    x += step
                }
            }
        }
    }
}

/**
 * A stacked bar chart: one bar for each day, split into shown, held and blocked. The oldest day is at the start edge,
 * also in a right-to-left layout. A tap selects a day; the caller shows the values of the selected day in words next
 * to the chart. The chart draws once and does not animate.
 *
 * Accessibility: the chart is one adjustable node. [description] names the chart and [selectedDescription] reads the
 * selected day; the adjust actions of the screen reader move the selection.
 *
 * @param maxLabel the scale of the chart in words, for example "Highest day: 12 messages"
 * @param startLabel the date of the first bar
 * @param endLabel the date of the last bar
 */
@Composable
fun NjOutcomeChart(
    bars: List<NjOutcomeBar>,
    selected: Int,
    onSelect: (Int) -> Unit,
    description: String,
    selectedDescription: String,
    maxLabel: String,
    startLabel: String,
    endLabel: String,
    modifier: Modifier = Modifier,
    height: Dp = 132.dp,
) {
    val roles = NjTheme.roles
    val colors = outcomeColors()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val count = bars.size
    val max = bars.maxOfOrNull { it.total } ?: 0
    val select by rememberUpdatedState(onSelect)
    val selectedBar = selected.coerceIn(0, (count - 1).coerceAtLeast(0))
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
        Text(text = maxLabel, style = MaterialTheme.typography.bodySmall, color = roles.mu)
        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(height)
                    .semantics {
                        contentDescription = description
                        stateDescription = selectedDescription
                        if (count > 1) {
                            progressBarRangeInfo = ProgressBarRangeInfo(selectedBar.toFloat(), 0f..(count - 1).toFloat(), count - 2)
                            setProgress { value ->
                                val target = value.roundToInt().coerceIn(0, count - 1)
                                if (target == selectedBar) {
                                    false
                                } else {
                                    select(target)
                                    true
                                }
                            }
                        }
                    }.pointerInput(count, rtl) {
                        detectTapGestures { offset ->
                            if (count > 0) {
                                val slot = (offset.x / (size.width.toFloat() / count)).toInt().coerceIn(0, count - 1)
                                select(if (rtl) count - 1 - slot else slot)
                            }
                        }
                    },
        ) {
            if (count == 0) return@Canvas
            val slotWidth = size.width / count
            val gap = (slotWidth * BAR_GAP_FRACTION).coerceAtMost(BarGapMax.toPx())
            val barWidth = (slotWidth - gap).coerceAtLeast(1f)
            val markHeight = SelectMark.toPx()
            val plotBottom = size.height - markHeight - SelectMarkGap.toPx()
            val minSegment = MinSegment.toPx()
            // The scale lines: the base line and the line of the highest day.
            drawLine(roles.line, Offset(0f, plotBottom), Offset(size.width, plotBottom), strokeWidth = 1.dp.toPx())
            drawLine(roles.line, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx())
            bars.forEachIndexed { index, bar ->
                val slot = if (rtl) count - 1 - index else index
                val left = slot * slotWidth + gap / 2f
                if (index == selectedBar) {
                    drawRoundRect(
                        color = roles.acc,
                        topLeft = Offset(left, size.height - markHeight),
                        size = Size(barWidth, markHeight),
                        cornerRadius = CornerRadius(markHeight / 2f),
                    )
                }
                if (max <= 0 || bar.total <= 0) return@forEachIndexed
                var bottom = plotBottom
                // From the base line up: shown, held, blocked. A count above zero always gets a visible segment.
                listOf(
                    NjOutcome.SHOWN to bar.shown,
                    NjOutcome.HELD to bar.held,
                    NjOutcome.BLOCKED to bar.blocked,
                ).forEach { (outcome, value) ->
                    if (value > 0) {
                        val segment = (plotBottom * value / max).coerceAtLeast(minSegment)
                        val top = (bottom - segment).coerceAtLeast(0f)
                        drawOutcomeFill(outcome, Rect(left, top, left + barWidth, bottom), colors)
                        bottom = top
                    }
                }
            }
        }
        // The two dates are plain text under the chart, so a large font wraps them and never clips them.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            Text(text = startLabel, style = MaterialTheme.typography.bodySmall, color = roles.mu, modifier = Modifier.weight(1f))
            Text(
                text = endLabel,
                style = MaterialTheme.typography.bodySmall,
                color = roles.mu,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The legend of [NjOutcomeChart]: one cell for each outcome with the pattern, the count and the word. */
@Composable
fun NjOutcomeLegend(
    items: List<NjOutcomeLegendItem>,
    modifier: Modifier = Modifier,
    onClick: ((NjOutcome) -> Unit)? = null,
    onClickLabel: String? = null,
) {
    val roles = NjTheme.roles
    val colors = outcomeColors()
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        items.forEach { item ->
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .then(
                            if (onClick != null) {
                                Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button) { onClick(item.outcome) }
                            } else {
                                Modifier.semantics(mergeDescendants = true) { }
                            },
                        ).heightIn(min = 48.dp)
                        .padding(vertical = NjSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
            ) {
                Canvas(Modifier.padding(top = NjSpacing.xs).size(SwatchSize).clip(RoundedCornerShape(3.dp))) {
                    drawOutcomeFill(item.outcome, Rect(Offset.Zero, size), colors)
                }
                Column {
                    Text(text = item.value, style = MaterialTheme.typography.titleMedium, color = roles.tx)
                    Text(text = item.label, style = MaterialTheme.typography.bodySmall, color = roles.mu)
                }
            }
        }
    }
}

/**
 * One row of a share list: a title, a value at the end, an optional sub-line and a thin bar that shows [fraction] of
 * the biggest row. The bar is neutral; the number carries the value. The row is a button when [onClick] is set.
 */
@Composable
fun NjShareRow(
    title: String,
    value: String,
    fraction: Float,
    modifier: Modifier = Modifier,
    sub: String? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
) {
    val roles = NjTheme.roles
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                    } else {
                        Modifier
                    },
                ).heightIn(min = 56.dp)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.xs + 2.dp),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = roles.tx, modifier = Modifier.weight(1f))
            Text(text = value, style = MaterialTheme.typography.titleSmall, color = roles.tx)
        }
        if (sub != null) Text(text = sub, style = MaterialTheme.typography.bodySmall, color = roles.mu)
        Box(
            Modifier
                .fillMaxWidth()
                .height(ShareBarHeight)
                .clip(RoundedCornerShape(3.dp))
                .background(roles.s2),
        ) {
            // fillMaxWidth follows the layout direction, so the bar grows from the start edge in RTL too.
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(roles.mu),
            )
        }
    }
}

private const val SHOWN_ALPHA = 0.55f
private const val HELD_TRACK_ALPHA = 0.22f
private const val BAR_GAP_FRACTION = 0.3f
private val BarGapMax = 10.dp
private val HatchStep = 5.dp
private val HatchStroke = 1.5.dp
private val MinSegment = 3.dp
private val SelectMark = 3.dp
private val SelectMarkGap = 4.dp
private val SwatchSize = 14.dp
private val ShareBarHeight = 6.dp
