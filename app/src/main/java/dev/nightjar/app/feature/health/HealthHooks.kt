// The file is named for the group of functions it holds; HookCountsSamples is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjNavRow
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.contract.HookState

/**
 * The hook counts as one bar and a legend: live, not applicable, failed and off, out of the total. The bar uses
 * neutral tones only (text colour, muted, surface): the legend words and numbers give the state, never a hue.
 * A note says that a hook that is not applicable is not a fault, and a second note gives the next action for a
 * failed hook. Shows nothing when the module has not reported its hooks.
 */
@Composable
internal fun HookCountsCard(
    counts: HookCounts,
    modifier: Modifier = Modifier,
) {
    if (counts.total <= 0) return
    val roles = NjTheme.roles
    val segments =
        listOf(
            HookSegment(R.string.health_hooks_live, counts.live, roles.tx),
            HookSegment(R.string.health_hooks_not_applicable, counts.notApplicable, roles.s3),
            HookSegment(R.string.health_hooks_failed, counts.failed, roles.mu),
            HookSegment(R.string.health_hooks_off, counts.off, roles.line),
        )
    val description =
        stringResource(
            R.string.health_hooks_cd,
            counts.live,
            counts.notApplicable,
            counts.failed,
            counts.off,
            counts.total,
        )
    NjCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            Text(
                stringResource(R.string.health_hooks_summary, counts.live, counts.total),
                style = NjType.cardTitle,
                color = roles.tx,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(roles.s2)
                    .clearAndSetSemantics { contentDescription = description },
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                segments.filter { it.count > 0 }.forEach { segment ->
                    Box(Modifier.weight(segment.count.toFloat()).fillMaxHeight().background(segment.color))
                }
            }
            segments.forEach { segment ->
                // "Off" shows only when a hook is off; the other three always show, with 0 when none.
                if (segment.count > 0 || segment.label != R.string.health_hooks_off) LegendRow(segment)
            }
            if (counts.notApplicable > 0) Note(stringResource(R.string.health_hooks_na_note))
            if (counts.failed > 0) Note(stringResource(R.string.health_hooks_failed_note), strong = true)
            if (counts.off > 0) Note(stringResource(R.string.health_hooks_off_note))
        }
    }
}

private data class HookSegment(
    val label: Int,
    val count: Int,
    val color: Color,
)

@Composable
private fun LegendRow(segment: HookSegment) {
    val roles = NjTheme.roles
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(segment.color, CircleShape))
        Spacer(Modifier.width(NjSpacing.s))
        Text(
            stringResource(segment.label),
            style = NjType.body,
            color = roles.tx,
            modifier = Modifier.weight(1f),
        )
        Text(
            segment.count.toString(),
            style = NjType.body.copy(fontWeight = FontWeight.Medium),
            color = roles.tx,
        )
    }
}

@Composable
private fun Note(
    text: String,
    strong: Boolean = false,
) {
    Text(
        text,
        style = NjType.sub,
        color = if (strong) NjTheme.roles.tx else NjTheme.roles.mu,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/** Fixed hook counts for screenshot tests: one per state of [HookCountsCard]. */
internal object HookCountsSamples {
    val AllLive = HookCounts(live = 6, total = 6)
    val SomeNotApplicable = HookCounts(live = 5, total = 7, notApplicable = 2)
    val OneFailed = HookCounts(live = 4, total = 7, notApplicable = 2, failed = 1)
    val SomeOff = HookCounts(live = 3, total = 7, notApplicable = 2, off = 2)
    val NotReported = HookCounts(live = 0, total = 0)
}

// ------------------------------------------------------------------ hooks group

/**
 * The hooks as value rows. In Researcher mode there is one row for each hook: the name in monospace and the state
 * word, a failed hook in the fault tone. Hooks that failed or are off come first and always show; the other rows
 * fill the list to [HOOK_PREVIEW_ROWS], and "All hooks" opens the rest. Outside Researcher mode, and when the
 * module sent counts but no rows, the group shows one row for each state with its count.
 */
@Composable
internal fun HooksGroup(
    state: HealthUiState,
    researcher: Boolean,
    modifier: Modifier = Modifier,
) {
    val lines = remember(state.hooks) { orderedHooks(state.hooks) }
    if (researcher && lines.isNotEmpty()) {
        HookLinesGroup(lines, modifier)
    } else {
        HookCountsGroup(state, modifier)
    }
}

@Composable
private fun HookLinesGroup(
    lines: List<HookLine>,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val preview = maxOf(HOOK_PREVIEW_ROWS, lines.count { hookRank(it.state) <= RANK_OFF })
    val shown = if (expanded) lines else lines.take(preview)
    NjGroup(modifier = modifier) {
        shown.forEachIndexed { index, line ->
            if (index > 0) NjRowDivider()
            val word = stringResource(hookStateWord(line.state))
            val errors = if (line.errors > 0) pluralStringResource(R.plurals.v2stat_hook_errors, line.errors, line.errors) else null
            StatusValueRow(
                label = line.id,
                value = listOfNotNull(word, errors).joinToString(" · "),
                labelMono = true,
                valueColor = hookStateColor(line.state),
            )
        }
        if (lines.size > preview) {
            NjRowDivider()
            NjNavRow(
                title = stringResource(if (expanded) R.string.v2stat_fewer_hooks else R.string.v2stat_all_hooks),
                value = lines.size.toString(),
                onClick = { expanded = !expanded },
            )
        }
    }
}

@Composable
private fun HookCountsGroup(
    state: HealthUiState,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    NjGroup(modifier = modifier) {
        StatusValueRow(label = stringResource(R.string.v2stat_value_live), value = state.hooksLive.toString(), mono = true)
        NjRowDivider()
        StatusValueRow(
            label = stringResource(R.string.v2stat_hook_not_applicable),
            value = state.hooksNotApplicable.toString(),
            mono = true,
            valueColor = roles.mu,
        )
        NjRowDivider()
        StatusValueRow(
            label = stringResource(R.string.v2stat_value_failed),
            value = state.hooksFailed.toString(),
            mono = true,
            valueColor = if (state.hooksFailed > 0) roles.amb else roles.mu,
        )
        // "Off" shows only when a hook is off; the other three always show, with 0 when none.
        if (state.hooksOff > 0) {
            NjRowDivider()
            StatusValueRow(label = stringResource(R.string.v2stat_value_off), value = state.hooksOff.toString(), mono = true)
        }
    }
}

/** Hooks that need attention first: failed and not found, then off, then live, then not applicable. Then by name. */
internal fun orderedHooks(hooks: List<HookLine>): List<HookLine> = hooks.sortedWith(compareBy({ hookRank(it.state) }, { it.id }))

private fun hookRank(state: HookState): Int =
    when (state) {
        HookState.FAILED, HookState.NOT_FOUND -> RANK_FAULT
        HookState.DISABLED -> RANK_OFF
        HookState.LIVE -> RANK_LIVE
        HookState.NOT_APPLICABLE -> RANK_NOT_APPLICABLE
    }

private fun hookStateWord(state: HookState): Int =
    when (state) {
        HookState.LIVE -> R.string.v2stat_value_live
        HookState.FAILED -> R.string.v2stat_value_failed
        HookState.NOT_FOUND -> R.string.v2stat_hook_not_found
        HookState.DISABLED -> R.string.v2stat_value_off
        HookState.NOT_APPLICABLE -> R.string.v2stat_hook_not_applicable
    }

/** A failed hook is in the fault tone. A hook that is off or not applicable is quiet: it is not a fault. */
@Composable
private fun hookStateColor(state: HookState): Color =
    when (state) {
        HookState.LIVE -> NjTheme.roles.tx
        HookState.FAILED, HookState.NOT_FOUND -> NjTheme.roles.amb
        HookState.DISABLED, HookState.NOT_APPLICABLE -> NjTheme.roles.mu
    }

private const val HOOK_PREVIEW_ROWS = 4
private const val RANK_FAULT = 0
private const val RANK_OFF = 1
private const val RANK_LIVE = 2
private const val RANK_NOT_APPLICABLE = 3
