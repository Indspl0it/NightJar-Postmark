package dev.nightjar.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.ui.theme.NjRoles
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType

/**
 * The tone of a chart part. None of them is amber. [MARK] is the red incident mark: only one chart on a screen may use
 * it. The others are neutral, so a legend label and the order of the parts carry the meaning, never the colour alone.
 */
enum class NjChartTone {
    /** The accent: the selected or current part. */
    PRIMARY,

    /** The main text colour: the part that matters most among neutral parts. */
    STRONG,

    /** Mid grey: the usual part. */
    NEUTRAL,

    /** `s4`: the quiet part, and an empty track. */
    FAINT,

    /** The incident mark. Rationed: one chart per screen. */
    MARK,
}

private fun NjRoles.chartColor(tone: NjChartTone): Color =
    when (tone) {
        NjChartTone.PRIMARY -> acc
        NjChartTone.STRONG -> tx
        NjChartTone.NEUTRAL -> chartNeutral
        NjChartTone.FAINT -> s4
        NjChartTone.MARK -> chartMark
    }

// ---------------------------------------------------------------- week bars

/** Tallest bar of [NjWeekBars]. */
private val WeekBarMaxHeight = 104.dp

/** Shortest bar, so a bar of 0 stays visible and its column stays a clear target. */
private val WeekBarMinHeight = 6.dp
private val WeekBarShape = RoundedCornerShape(8.dp)
private val WeekColumnShape = RoundedCornerShape(12.dp)

/**
 * Bars for a short range of days, without a card around them. The number is above each bar and the day name below. The
 * bar at [highlightIndex] (the last one by default: today) is in the accent colour and its label is in the main text
 * colour; the others are mid grey. A bar in [markIndices] is drawn as an incident mark: at most one chart with marks per
 * screen.
 *
 * With [onBarClick] each column is a button of 48 dp or more. TalkBack reads "day: number" for each bar. The bars follow
 * the layout direction, so the first day is at the right in a right-to-left layout. Bars draw once, with no animation.
 */
@Composable
fun NjWeekBars(
    bars: List<NjWeekBar>,
    modifier: Modifier = Modifier,
    highlightIndex: Int = bars.lastIndex,
    markIndices: Set<Int> = emptySet(),
    onBarClick: ((Int) -> Unit)? = null,
    barMaxHeight: Dp = WeekBarMaxHeight,
) {
    if (bars.isEmpty()) return
    val fractions = remember(bars, barMaxHeight) { barFractions(bars.map { it.value }, WeekBarMinHeight / barMaxHeight) }
    if (markIndices.isNotEmpty()) RecordSeverityUse(NjVerdictKind.BAD, NjSeverityRole.CHART_MARK)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEachIndexed { index, bar ->
            key(index) {
                WeekBarColumn(
                    bar = bar,
                    barHeight = barMaxHeight * fractions[index],
                    tone =
                        when {
                            index in markIndices -> NjChartTone.MARK
                            index == highlightIndex -> NjChartTone.PRIMARY
                            else -> NjChartTone.NEUTRAL
                        },
                    current = index == highlightIndex,
                    onClick = if (onBarClick != null) ({ onBarClick(index) }) else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun WeekBarColumn(
    bar: NjWeekBar,
    barHeight: Dp,
    tone: NjChartTone,
    current: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val description = stringResource(R.string.nj_cmp_week_bar_cd, bar.label, bar.value)
    val source = remember { MutableInteractionSource() }
    val interactive =
        if (onClick != null) {
            Modifier
                .njPressScale(source)
                .clip(WeekColumnShape)
                .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
        } else {
            Modifier
        }
    Column(
        modifier =
            modifier
                .then(interactive)
                .semantics { contentDescription = description }
                .heightIn(min = NjSize.touchTarget),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = bar.value.toString(), style = NjType.sub, color = roles.mu, maxLines = 1, softWrap = false)
            Box(
                Modifier
                    .padding(vertical = NjSpacing.xs)
                    .fillMaxWidth()
                    .height(barHeight)
                    .clip(WeekBarShape)
                    .background(roles.chartColor(tone)),
            )
            Text(
                text = bar.label,
                style = if (current) NjType.tag else NjType.sub,
                color = if (current) roles.tx else roles.mu,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

// ---------------------------------------------------------------- outcome bar

/** One part of [NjOutcomeBar]: what it is ([label]), how many ([value]) and its [tone]. */
@Immutable
data class NjOutcomeSegment(
    val label: String,
    val value: Int,
    val tone: NjChartTone,
)

private val OutcomeGap = 2.dp
private val OutcomeMinSegment = 6.dp
private val OutcomeCorner = 3.dp

/**
 * A stacked bar that shows how a total splits into outcomes, with a legend under it. Parts with a value of 0 are left
 * out of the bar and the legend. Every part with a value is at least 6 dp wide, so a small count stays visible. With no
 * value at all the bar is an empty track and the legend is [emptyText].
 *
 * The legend names each part and its number, in the order of the bar, so the meaning does not depend on colour. The bar
 * starts at the start edge: at the right in a right-to-left layout. TalkBack reads [contentDescription], or by default
 * the legend as one sentence. The legend wraps at a large font size.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NjOutcomeBar(
    segments: List<NjOutcomeSegment>,
    modifier: Modifier = Modifier,
    barHeight: Dp = 12.dp,
    showLegend: Boolean = true,
    emptyText: String = stringResource(R.string.nj_kit_chart_empty),
    contentDescription: String? = null,
) {
    val roles = NjTheme.roles
    val shown = remember(segments) { segments.filter { it.value > 0 } }
    val legend = shown.map { stringResource(R.string.nj_kit_legend_item, it.label, it.value) }
    val description = contentDescription ?: if (shown.isEmpty()) emptyText else legend.joinToString(separator = ", ")
    if (shown.any { it.tone == NjChartTone.MARK }) RecordSeverityUse(NjVerdictKind.BAD, NjSeverityRole.CHART_MARK)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = shown.map { roles.chartColor(it.tone) }
    val track = roles.s4
    Column(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { this.contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        Canvas(Modifier.fillMaxWidth().height(barHeight)) {
            val radius = CornerRadius(OutcomeCorner.toPx())
            if (shown.isEmpty()) {
                drawRoundRect(track, size = size, cornerRadius = radius)
                return@Canvas
            }
            val gap = OutcomeGap.toPx()
            val minWidth = OutcomeMinSegment.toPx()
            val free = (size.width - gap * (shown.size - 1)).coerceAtLeast(0f)
            val widths = outcomeWidths(shown.map { it.value }, free, minWidth)
            var x = 0f
            widths.forEachIndexed { index, w ->
                val left = if (rtl) size.width - x - w else x
                drawRoundRect(colors[index], topLeft = Offset(left, 0f), size = Size(w, size.height), cornerRadius = radius)
                x += w + gap
            }
        }
        if (showLegend) {
            if (shown.isEmpty()) {
                Text(emptyText, style = NjType.sub, color = roles.tx3)
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(NjSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
                ) {
                    shown.forEachIndexed { index, segment ->
                        key(segment.label) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(RoundedCornerShape(OutcomeCorner)).background(colors[index]))
                                Spacer(Modifier.width(NjSpacing.xs + 2.dp))
                                Text(legend[index], style = NjType.sub, color = roles.mu)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Widths for the parts of a stacked bar of [free] px: in proportion to [values], but none under [minWidth]. The extra
 * width that small parts get is taken from the parts above the minimum. When the minimums alone do not fit, all parts
 * get an equal share.
 */
internal fun outcomeWidths(
    values: List<Int>,
    free: Float,
    minWidth: Float,
): List<Float> {
    if (values.isEmpty()) return emptyList()
    if (free <= 0f) return List(values.size) { 0f }
    return proportionalWidths(values, free, minWidth) ?: List(values.size) { free / values.size }
}

/** The widths in proportion to [values] with the minimum kept, or null when the parts must share [free] equally. */
private fun proportionalWidths(
    values: List<Int>,
    free: Float,
    minWidth: Float,
): List<Float>? {
    if (minWidth * values.size >= free) return null
    val total = values.sumOf { it.toLong() }.toFloat().coerceAtLeast(1f)
    val raw = values.map { free * it / total }
    val small = raw.map { it < minWidth }
    val reserved = small.count { it } * minWidth
    val largeTotal = raw.filterIndexed { i, _ -> !small[i] }.sum()
    if (largeTotal <= 0f) return null
    val scale = (free - reserved) / largeTotal
    return raw.mapIndexed { i, w -> if (small[i]) minWidth else (w * scale).coerceAtLeast(minWidth) }
}

// ---------------------------------------------------------------- sparkline

private val SparkStroke = 2.dp
private val SparkDot = 3.dp

/**
 * A small trend line of [values] from oldest to newest, with a dot on the newest value in the accent colour. The line is
 * mid grey. Indices in [markIndices] get a red incident dot: at most one chart with marks per screen. Time runs from the
 * start edge, so the newest value is at the left in a right-to-left layout.
 *
 * The line has no axis and no numbers: put the value in text beside it. [contentDescription] says the trend in words for
 * TalkBack (for example "Held messages, 7 days, rising"); pass null only when the text beside the line says the same.
 * One value draws a flat line. An empty list draws nothing. The line draws once, with no animation.
 */
@Composable
fun NjSparkline(
    values: List<Float>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    markIndices: Set<Int> = emptySet(),
) {
    if (values.isEmpty()) return
    val roles = NjTheme.roles
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    if (markIndices.isNotEmpty()) RecordSeverityUse(NjVerdictKind.BAD, NjSeverityRole.CHART_MARK)
    val lineColor = roles.chartNeutral
    val dotColor = roles.acc
    val markColor = roles.chartMark
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .then(
                if (contentDescription != null) {
                    Modifier.clearAndSetSemantics { this.contentDescription = contentDescription }
                } else {
                    Modifier.clearAndSetSemantics { }
                },
            ).drawWithCache {
                val stroke = SparkStroke.toPx()
                val dot = SparkDot.toPx()
                val inset = dot + stroke / 2f
                val w = (size.width - inset * 2f).coerceAtLeast(0f)
                val h = (size.height - inset * 2f).coerceAtLeast(0f)
                val finite = values.map { if (it.isFinite()) it else 0f }
                val min = finite.min()
                val span = (finite.max() - min).takeIf { it > 0f } ?: 1f
                val flat = finite.max() == min
                val points =
                    finite.mapIndexed { i, v ->
                        val t = if (finite.size == 1) 1f else i / (finite.size - 1f)
                        val x = inset + w * (if (rtl) 1f - t else t)
                        val y = if (flat) inset + h / 2f else inset + h * (1f - (v - min) / span)
                        Offset(x, y)
                    }
                val path =
                    Path().apply {
                        if (points.size == 1) {
                            moveTo(inset, points[0].y)
                            lineTo(inset + w, points[0].y)
                        } else {
                            points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
                        }
                    }
                onDrawBehind {
                    drawPath(path, lineColor, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    markIndices.forEach { i -> points.getOrNull(i)?.let { drawCircle(markColor, dot, it) } }
                    drawCircle(dotColor, dot, points.last())
                }
            },
    )
}

/** Centred text for a chart that has nothing to show, for example "No messages in 7 days". */
@Composable
fun NjChartEmpty(
    modifier: Modifier = Modifier,
    text: String = stringResource(R.string.nj_kit_chart_empty),
) {
    Text(
        text,
        style = NjType.sub,
        color = NjTheme.roles.tx3,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().padding(vertical = NjSpacing.m),
    )
}
