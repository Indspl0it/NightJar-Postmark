package dev.nightjar.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.core.security.formatNumber
import dev.nightjar.app.core.telephony.simNames
import dev.nightjar.app.data.model.FeedChip
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.feature.messages.rowReason
import dev.nightjar.app.feature.messages.rowTitle
import dev.nightjar.app.feature.messages.simLine
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjOutcome
import dev.nightjar.app.ui.components.NjOutcomeBar
import dev.nightjar.app.ui.components.NjOutcomeChart
import dev.nightjar.app.ui.components.NjOutcomeLegend
import dev.nightjar.app.ui.components.NjOutcomeLegendItem
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSegmented
import dev.nightjar.app.ui.components.NjShareRow
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.SkeletonRow
import dev.nightjar.app.ui.text.LocalStrings
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.SeverityTokens
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// The sections of Home, each a stateless composable. HomeContent puts them into lazy items.

/** Above this font scale a row of two controls becomes a column, so no label breaks inside a word. */
private const val STACK_FONT_SCALE = 1.3f

@Composable
internal fun stackControls(): Boolean = LocalDensity.current.fontScale > STACK_FONT_SCALE

/** A section title with heading semantics and an optional control at the end. */
@Composable
internal fun HomeSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
    aside: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val roles = NjTheme.roles
    Row(
        modifier = modifier.fillMaxWidth().padding(start = NjSpacing.xs, top = NjSpacing.s).heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = roles.tx,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (aside != null) Text(text = aside, style = MaterialTheme.typography.bodySmall, color = roles.mu)
        trailing?.invoke()
    }
}

// ------------------------------------------------------------------ status header

/** What one proof line says about a part of the protection chain. */
internal enum class ProofState { LIVE, FAULT, OFF, PAUSED, ABSENT, UNKNOWN }

/** The proof behind the status: the module, the capture hooks and blocking. */
internal data class StatusProof(
    val module: ProofState,
    val capture: ProofState,
    val blocking: ProofState,
)

/** How a check of Home shows its state word. */
internal enum class CheckTone {
    /** The part works: the normal text colour. */
    LIVE,

    /** The report proves a fault: the warning colour. */
    FAULT,

    /** Off by choice, absent on this phone, not known or not read yet: the muted colour. */
    NEUTRAL,
}

/**
 * The tone of the state word of a check. Only a proven fault has the warning colour. While the first protection
 * report has not arrived ([pending]) every check is neutral.
 */
internal fun checkTone(
    state: ProofState,
    pending: Boolean,
): CheckTone =
    when {
        pending -> CheckTone.NEUTRAL
        state == ProofState.LIVE -> CheckTone.LIVE
        state == ProofState.FAULT -> CheckTone.FAULT
        else -> CheckTone.NEUTRAL
    }

/**
 * The proof lines for [status]. A line is FAULT only when the report proves the fault. A part that the app cannot read
 * is UNKNOWN, and blocking hooks that the phone does not have are ABSENT: both are neutral.
 */
internal fun statusProof(
    status: HomeStatus,
    firewallAvailable: Boolean,
): StatusProof =
    when (status) {
        HomeStatus.NOT_ACTIVE -> {
            StatusProof(ProofState.FAULT, ProofState.UNKNOWN, ProofState.UNKNOWN)
        }

        HomeStatus.UNSUPPORTED -> {
            StatusProof(ProofState.LIVE, ProofState.FAULT, ProofState.UNKNOWN)
        }

        HomeStatus.BLOCKING_PAUSED, HomeStatus.SAFE_MODE -> {
            StatusProof(ProofState.LIVE, ProofState.LIVE, ProofState.PAUSED)
        }

        HomeStatus.MONITOR_ONLY -> {
            StatusProof(
                ProofState.LIVE,
                ProofState.LIVE,
                if (firewallAvailable) ProofState.OFF else ProofState.ABSENT,
            )
        }

        HomeStatus.PROTECTED -> {
            StatusProof(ProofState.LIVE, ProofState.LIVE, if (firewallAvailable) ProofState.LIVE else ProofState.ABSENT)
        }
    }

/** True when the report proves a fault in a part that must run. Only then the header shows the severity mark. */
internal fun isProvenFault(status: HomeStatus): Boolean = status == HomeStatus.NOT_ACTIVE || status == HomeStatus.UNSUPPORTED

// ------------------------------------------------------------------ needs attention

/**
 * The ranked rows of "Needs attention" as one grouped list. Each row opens the message. A held message has Release as
 * its next action; Block similar is the second action where a rule can block the class.
 */
@Composable
internal fun AttentionGroup(
    rows: List<MessageListItem>,
    today: LocalDate?,
    maskNumbers: Boolean,
    onOpen: (MessageListItem) -> Unit,
    onRelease: (MessageListItem) -> Unit,
    onBlockSimilar: (MessageListItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    NjGroup(modifier = modifier) {
        rows.forEachIndexed { index, row ->
            key(row.id) {
                if (index > 0) NjRowDivider()
                AttentionRow(
                    row = row,
                    today = today,
                    maskNumbers = maskNumbers,
                    onOpen = { onOpen(row) },
                    onRelease = { onRelease(row) },
                    onBlockSimilar = { onBlockSimilar(row) },
                )
            }
        }
    }
}

// ------------------------------------------------------------------ messages: range, chart, classes, SIMs

@Composable
internal fun rangeLabel(range: HomeRange): String =
    stringResource(
        when (range) {
            HomeRange.DAYS_7 -> R.string.hp_range_7
            HomeRange.DAYS_30 -> R.string.hp_range_30
        },
    )

/** The filter that a tap on a legend cell opens: the range, narrowed to the held or the blocked messages. */
internal fun outcomeFilter(
    stats: HomeStats,
    outcome: NjOutcome,
): FilterSpec {
    val all = rangeFilter(stats)
    return when (outcome) {
        NjOutcome.SHOWN -> all
        NjOutcome.HELD -> all.copy(chip = FeedChip.QUARANTINED)
        NjOutcome.BLOCKED -> all.copy(fates = setOf(Fate.BLOCKED))
    }
}

/** "2 held · 1 blocked", only the parts above zero; null when both are zero. */
@Composable
private fun outcomeParts(counts: OutcomeCounts): String? {
    val parts =
        listOfNotNull(
            if (counts.held > 0) stringResource(R.string.hp_part_held, counts.held) else null,
            if (counts.blocked > 0) stringResource(R.string.hp_part_blocked, counts.blocked) else null,
        )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** The most frequent classes of the range as share rows. The rest folds into one "n more classes" row. */
@Composable
internal fun HomeClassList(
    stats: HomeStats,
    titles: Map<ClassId, String>,
    onOpenFilter: (FilterSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val top = remember(stats.classes) { stats.classes.filter { it.counts.total > 0 }.take(CLASS_ROWS) }
    val rest = stats.classes.count { it.counts.total > 0 } - top.size
    val max = top.maxOfOrNull { it.counts.total } ?: 0
    val openLabel = stringResource(R.string.hp_open_in_messages)
    NjGroup(modifier = modifier) {
        top.forEachIndexed { index, row ->
            key(row.classId) {
                if (index > 0) NjRowDivider()
                NjShareRow(
                    title = titles[row.classId] ?: row.classId.name,
                    value = row.counts.total.toString(),
                    fraction = shareFraction(row.counts.total, max),
                    sub = outcomeParts(row.counts),
                    onClick = { onOpenFilter(rangeFilter(stats).copy(classIds = setOf(row.classId))) },
                    onClickLabel = openLabel,
                )
            }
        }
        if (rest > 0) {
            NjRowDivider()
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = openLabel, role = Role.Button) { onOpenFilter(rangeFilter(stats)) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = pluralStringResource(R.plurals.hp_classes_other, rest, rest),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NjTheme.roles.mu,
                )
            }
        }
    }
}

/** At most this number of class rows shows; the rest is one count. */
private const val CLASS_ROWS = 5

/** One share row for each SIM slot with messages in the range. The rows are a readout and open nothing. */
@Composable
internal fun HomeSimList(
    sims: List<SimOutcome>,
    modifier: Modifier = Modifier,
) {
    val max = sims.maxOfOrNull { it.counts.total } ?: 0
    NjGroup(modifier = modifier) {
        sims.forEachIndexed { index, sim ->
            key(sim.slot) {
                if (index > 0) NjRowDivider()
                NjShareRow(
                    title =
                        if (sim.slot >=
                            0
                        ) {
                            stringResource(R.string.home_sim_slot, sim.slot + 1)
                        } else {
                            stringResource(R.string.hp_sim_unknown)
                        },
                    value = sim.counts.total.toString(),
                    fraction = shareFraction(sim.counts.total, max),
                    sub = outcomeParts(sim.counts),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ loading, empty, error

/** Loading: placeholder rows. The status header above them already says the state. */
@Composable
internal fun HomeLoading(modifier: Modifier = Modifier) {
    Column(modifier) { repeat(4) { SkeletonRow() } }
}

/** The message database gave an error: the cause in words and "Try again". */
@Composable
internal fun HomeErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cause = stringResource(R.string.hp_error_title) + ". " + stringResource(R.string.hp_error_body)
    NjEmptyState(
        title = stringResource(R.string.hp_error_title),
        icon = NjIcons.Database,
        actionLabel = stringResource(R.string.state_retry),
        onAction = onRetry,
        // The cause is one sentence. It shows as no text; a screen reader says it with the title.
        modifier = modifier.semantics { contentDescription = cause },
    )
}

/**
 * The chart data of the state. Before the first result of the repository, and for callers that fill only the legacy
 * week fields, the data comes from those fields: every message of a day then counts as shown.
 */
internal fun HomeUiState.effectiveStats(): HomeStats? {
    stats?.let { return it }
    if (days.isEmpty()) return null
    val outcomeDays =
        days.mapNotNull { bar ->
            val date = runCatching { LocalDate.parse(bar.label) }.getOrNull() ?: return@mapNotNull null
            OutcomeDay(date, OutcomeCounts(total = bar.count), bar.filter)
        }
    if (outcomeDays.isEmpty()) return null
    val window = weekWindow(days)
    val dayTotal = outcomeDays.sumOf { it.counts.total }
    return HomeStats(
        range = range,
        days = outcomeDays,
        totals =
            OutcomeCounts(
                total = maxOf(week.hidden, dayTotal),
                held = week.onHold,
                blocked = week.blocked,
                flagged = maxOf(week.suspicious, week.onHold),
            ),
        classes = byType.map { ClassOutcome(it.classId, OutcomeCounts(total = it.count)) },
        sims = emptyList(),
        fromWall = window?.first ?: 0L,
        toWall = window?.second ?: 0L,
    )
}
