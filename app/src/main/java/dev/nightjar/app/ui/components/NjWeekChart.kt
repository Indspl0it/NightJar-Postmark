package dev.nightjar.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme

/** Bar height as a fraction of the tallest bar: 0 for no data, never less than [minFraction] for a bar with a value. */
internal fun barFractions(
    values: List<Int>,
    minFraction: Float,
): List<Float> {
    val max = values.maxOrNull()?.coerceAtLeast(0) ?: 0
    return values.map { v ->
        if (max == 0) minFraction else (v.coerceAtLeast(0).toFloat() / max).coerceAtLeast(minFraction)
    }
}

/**
 * A card with bars for 7 days ([NjWeekBars]). The last bar is in the accent colour, the others are mid grey. The number
 * is above each bar and the day name below. Each bar is a button: a tap calls [onDayClick] with the index in [bars].
 * TalkBack reads "day: number".
 */
@Composable
fun NjWeekChart(
    bars: List<NjWeekBar>,
    onDayClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    hint: String? = null,
) {
    NjCard(modifier = modifier, padding = NjSpacing.cardPadding) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = NjTheme.roles.tx,
                modifier = Modifier.fillMaxWidth().semantics { heading() },
            )
        }
        if (hint != null) {
            // Under the title, not beside it: the two texts never fight for one line at a large font size.
            Text(hint, style = MaterialTheme.typography.bodySmall, color = NjTheme.roles.tx3, modifier = Modifier.fillMaxWidth())
        }
        NjWeekBars(bars = bars, onBarClick = onDayClick, modifier = Modifier.padding(top = NjSpacing.s))
    }
}

@Composable
private fun PreviewChart() {
    val labels = stringResource(R.string.nj_cmp_preview_days).split(",")
    val values = listOf(4, 6, 3, 9, 7, 12, 6)
    NjWeekChart(
        bars = labels.zip(values) { l, v -> NjWeekBar(l, v) },
        onDayClick = {},
        title = stringResource(R.string.nj_cmp_preview_chart_title),
        hint = stringResource(R.string.nj_cmp_preview_chart_hint),
        modifier = Modifier.padding(NjSpacing.m),
    )
}

@Preview(name = "Week chart dark", widthDp = 400)
@Composable
private fun NjWeekChartDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewChart() }
}

@Preview(name = "Week chart light", widthDp = 400)
@Composable
private fun NjWeekChartLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { PreviewChart() }
}
