package dev.nightjar.app.feature.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjTopBarIconButton
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/**
 * The month page of the filter sheet ("Pick dates"): one calendar month that starts on the 1st, with the weekday
 * columns of the locale. A tap picks one day; a tap on a second day makes a range. A day with messages has a dot.
 * A day after today cannot be picked. The arrows show the month before and the month after, up to the month of today.
 */
@Composable
internal fun DatePickerPage(
    state: FilterUiState,
    onAction: (FilterAction) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val roles = NjTheme.roles
    val grid = remember(state.month, state.calendar.firstDayOfWeek) { monthGrid(state.month, state.calendar.firstDayOfWeek) }
    val pane = stringResource(R.string.ml_dates_title)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = NjSpacing.s).semantics { paneTitle = pane }) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The chevron glyph points to the end side. "Previous" points to the start side, also in RTL.
            NjTopBarIconButton(
                icon = NjIcons.Chevron,
                contentDescription = stringResource(R.string.ml_dates_prev),
                onClick = { onAction(FilterAction.ShowMonth(-1)) },
                modifier = Modifier.rotate(if (rtl) 0f else HALF_TURN),
            )
            Text(
                text = remember(state.month, locale) { monthTitle(state.month, locale) },
                style = MaterialTheme.typography.titleMedium,
                color = roles.tx,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier.weight(1f).semantics {
                        heading()
                        // A screen reader says the new month after a tap on an arrow.
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            NjTopBarIconButton(
                icon = NjIcons.Chevron,
                contentDescription = stringResource(R.string.ml_dates_next),
                onClick = { onAction(FilterAction.ShowMonth(1)) },
                enabled = state.canShowNextMonth,
                tint = if (state.canShowNextMonth) roles.tx else roles.tx4,
                modifier = Modifier.rotate(if (rtl) HALF_TURN else 0f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = NjSpacing.xs)) {
            grid.weekdays.forEach { weekday ->
                // The spoken text of each day has its weekday, so the column heading is not read again.
                Text(
                    text = weekday.getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelMedium,
                    color = roles.mu,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).clearAndSetSemantics {},
                )
            }
        }
        grid.weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day -> DayCell(day, state, onPick = { onAction(FilterAction.PickDay(it)) }) }
            }
        }
    }
}

private const val HALF_TURN = 180f

/** One day of the month, or an empty place of the same size. */
@Composable
private fun RowScope.DayCell(
    day: LocalDate?,
    state: FilterUiState,
    onPick: (LocalDate) -> Unit,
) {
    if (day == null) {
        Spacer(Modifier.weight(1f).height(NjSize.touchTarget))
        return
    }
    val roles = NjTheme.roles
    val locale = LocalConfiguration.current.locales[0]
    val pick = state.pick
    val picked = day in pick
    val edge = day == pick.start || day == pick.last
    val enabled = !day.isAfter(state.calendar.today)
    val hasMessages = day in state.activeDays
    val content =
        when {
            edge -> roles.onAcc
            !enabled -> roles.tx4
            picked -> roles.tx
            day == state.calendar.today -> roles.acc
            else -> roles.tx
        }
    val fullDate = remember(day, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(day) }
    val spoken = if (hasMessages) stringResource(R.string.ml_dates_has_messages, fullDate) else fullDate
    Box(
        modifier =
            Modifier
                .weight(1f)
                .heightIn(min = NjSize.touchTarget)
                .clickable(enabled = enabled, role = Role.Button, onClick = { onPick(day) })
                .semantics(mergeDescendants = true) {
                    contentDescription = spoken
                    selected = picked
                },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .then(if (pick.end == null) Modifier.widthIn(min = DayBand) else Modifier.fillMaxWidth())
                    .heightIn(min = DayBand)
                    .clip(bandShape(day, pick))
                    .background(
                        when {
                            edge -> roles.acc
                            picked -> roles.accContainer
                            else -> Color.Transparent
                        },
                    ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = day.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (edge || day == state.calendar.today) FontWeight.Medium else FontWeight.Normal,
                color = content,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics {},
            )
            // The place of the dot is always there, so every number has the same height in its cell.
            Box(
                Modifier
                    .padding(top = DayDotGap)
                    .size(DayDot)
                    .clip(CircleShape)
                    .background(
                        when {
                            !hasMessages -> Color.Transparent
                            edge -> roles.onAcc
                            else -> roles.mu
                        },
                    ),
            )
        }
    }
}

/**
 * The shape of the fill behind [day]: a circle for one day, a band with a round start at the first day of a range and
 * a round end at its last day, and a plain band between them.
 */
private fun bandShape(
    day: LocalDate,
    pick: DayPick,
): Shape =
    when {
        pick.end == null -> CircleShape
        day == pick.start -> RoundedCornerShape(topStartPercent = ROUND, bottomStartPercent = ROUND)
        day == pick.end -> RoundedCornerShape(topEndPercent = ROUND, bottomEndPercent = ROUND)
        else -> RoundedCornerShape(0.dp)
    }

private const val ROUND = 50
private val DayBand = 40.dp
private val DayDot = 4.dp
private val DayDotGap = 1.dp
