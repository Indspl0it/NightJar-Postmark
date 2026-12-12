package dev.nightjar.app.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nightjar.app.R
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.core.security.formatNumber
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.feature.messages.rowTitle
import dev.nightjar.app.feature.messages.simLine
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjLogoMark
import dev.nightjar.app.ui.components.NjNavRow
import dev.nightjar.app.ui.components.NjOutcome
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.njCardColor
import dev.nightjar.app.ui.components.windowWidth
import dev.nightjar.app.ui.text.LocalStrings
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.SeverityTokens
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// The dashboard parts of Home, in the screen patterns of NightJar Mast: a title bar with the logo, a status card, one
// card for each SIM, check chips, "Needs attention", and the last 7 days as equal day cells. Hidden messages are
// rare, so every time view is a grid of equal cells: a quiet week is an even field, never a chart with lone bars.
// Every label is three words or less; a value is a number, a tag or a code.

/**
 * The tone of an outcome in the day cells and the tiles: shown is the accent, held is the middle grey and blocked is
 * the text colour. No outcome uses a severity colour.
 */
@Composable
internal fun outcomeTone(outcome: NjOutcome): Color {
    val roles = NjTheme.roles
    return when (outcome) {
        NjOutcome.SHOWN -> roles.acc
        NjOutcome.HELD -> roles.mu
        NjOutcome.BLOCKED -> roles.tx
    }
}

private fun OutcomeCounts.of(outcome: NjOutcome): Int =
    when (outcome) {
        NjOutcome.SHOWN -> shown
        NjOutcome.HELD -> held
        NjOutcome.BLOCKED -> blocked
    }

/** From this window width the SIM cards sit two in a line. */
private const val WIDE_WIDTH_DP = 600

/** True on a phone too narrow for four tiles or three check chips in one row. */
@Composable
private fun narrowScreen(): Boolean = windowWidth() < NARROW_WIDTH_DP.dp

// ------------------------------------------------------------------ title bar

/**
 * The title bar of Home: the logo of the app, the name in a small title size, the module state as a chip and the
 * actions. The logo is the launcher artwork, so the bar has the colours of the app icon.
 */
@Composable
internal fun HomeTitleBar(
    title: String,
    state: HomeUiState,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val roles = NjTheme.roles
    val live = !state.statusPending && statusProof(state.status, state.firewallAvailable).module == ProofState.LIVE
    val word =
        stringResource(
            when {
                state.statusPending -> R.string.hp_status_starting_title
                live -> R.string.hp_live
                else -> R.string.hp_inactive
            },
        )
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = NjSpacing.m, end = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (roles.bg.luminance() < DARK_LUMINANCE) {
            // The launcher artwork as it is. It fills about two thirds of its canvas, so it is drawn larger than its box.
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(LogoSize).scale(LOGO_SCALE),
            )
        } else {
            // The artwork has a white bird, which a light background hides. The mark in the accent shows there.
            NjLogoMark(modifier = Modifier.width(LogoSize))
        }
        Spacer(Modifier.width(NjSpacing.s + 2.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp),
            color = roles.tx,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        // At a large font or on a narrow phone the bar has no room for the chip. The status card and the checks say
        // the same.
        if (!stackControls() && !narrowScreen()) {
            Row(
                modifier =
                    Modifier
                        .clip(NjShape.pill)
                        .background(roles.s3)
                        .padding(horizontal = NjSpacing.s + 2.dp, vertical = NjSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(NjSpacing.xs + 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (live) roles.ok else roles.mu))
                Text(text = word, style = MaterialTheme.typography.labelLarge, color = roles.tx, maxLines = 1)
            }
        }
        actions()
    }
}

// ------------------------------------------------------------------ status card

/**
 * The status card: the mark in a tinted circle, the state in one or two words and the count of SIMs. The mark is the
 * top severity mark of Home: amber only for a proven fault, green when protected, neutral for every other state. The
 * card opens Protection status. A state with a fix has the fix button.
 */
@Composable
internal fun HomeStatusCard(
    state: HomeUiState,
    onViewStatus: () -> Unit,
    onAction: (HomeCardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val status = state.status
    val pending = state.statusPending
    val fault = !pending && isProvenFault(status)
    val tone: Color
    val icon: ImageVector
    when {
        pending -> {
            tone = roles.mu
            icon = NjLineIcons.Status
        }

        fault -> {
            tone = roles.amb
            icon = NjIcons.Warning
        }

        status == HomeStatus.PROTECTED -> {
            tone = roles.ok
            icon = NjIcons.Shield
        }

        else -> {
            tone = roles.mu
            icon = NjLineIcons.OnHold
        }
    }
    val title = if (pending) stringResource(R.string.hp_status_starting_title) else state.heroTitle
    val action = if (pending) null else statusCardAction(status)
    val sims = state.simSlots.size
    NjCard(
        modifier =
            modifier
                .clip(NjShape.card)
                .clickable(onClickLabel = stringResource(R.string.home_card_open_status), role = Role.Button, onClick = onViewStatus),
        padding = NjSpacing.m + 2.dp,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.m), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(52.dp).clip(CircleShape).background(lerp(roles.s1, tone, BADGE_TINT)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.size(28.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = roles.tx,
                    modifier =
                        Modifier.semantics {
                            heading()
                            if (!pending && state.heroBody.isNotBlank()) contentDescription = "$title. ${state.heroBody}"
                        },
                )
                if (sims > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.hp_sims, sims, sims),
                        style = MaterialTheme.typography.bodyMedium,
                        color = roles.mu,
                    )
                }
            }
        }
        if (action != null) {
            NjPrimaryButton(
                text = stringResource(cardActionLabel(action)),
                onClick = { onAction(action) },
                modifier = Modifier.fillMaxWidth().padding(top = NjSpacing.m),
            )
        }
    }
}

/** The label of the fix button: the label of the same action on the setup screen, where there is one. */
private fun cardActionLabel(action: HomeCardAction): Int =
    when (action) {
        HomeCardAction.OPEN_FRAMEWORK -> R.string.setup_open_lsposed
        HomeCardAction.TURN_OFF_SAFE_MODE -> R.string.home_turn_off_safe_mode
    }

// ------------------------------------------------------------------ SIM cards

/**
 * The SIM cards of Home: one for each ready SIM and one for each slot with a message in the last four weeks, lowest
 * slot first. A SIM with no message gets a card of empty days.
 */
internal fun HomeUiState.simCards(): List<SimActivity> {
    val known = simActivity.associateBy { it.slot }
    return (simSlots + known.keys).distinct().sorted().map { slot -> known[slot] ?: SimActivity(slot = slot, days = emptyList()) }
}

/**
 * One card for each SIM: the count of today, the last four weeks as a grid of day cells, the outcome counts of today
 * and a tag that says when the last message came. An empty day is a calm grey cell and a busy day is a stronger
 * accent, so a quiet month is an even field. Today has an outline; a day with a flagged message has a ring in the
 * threat colour.
 */
@Composable
internal fun HomeSimCards(
    cards: List<SimActivity>,
    today: LocalDate,
    locale: Locale,
    modifier: Modifier = Modifier,
) {
    if (cards.size > 1 && !stackControls() && windowWidth() >= WIDE_WIDTH_DP.dp) {
        // A wide window has room for two cards in one line, so a card does not stretch into an empty band.
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            cards.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
                    pair.forEach { card ->
                        key(card.slot) {
                            NjGroup(modifier = Modifier.weight(1f)) { SimCard(card = card, today = today, locale = locale) }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        return
    }
    NjGroup(modifier = modifier) {
        cards.forEachIndexed { index, card ->
            key(card.slot) {
                if (index > 0) NjRowDivider()
                SimCard(card = card, today = today, locale = locale)
            }
        }
    }
}

@Composable
private fun SimCard(
    card: SimActivity,
    today: LocalDate,
    locale: Locale,
) {
    val roles = NjTheme.roles
    val zone = remember { ZoneId.systemDefault() }
    val name = if (card.slot >= 0) stringResource(R.string.home_sim_slot, card.slot + 1) else stringResource(R.string.hp_sim_unknown)
    val days = remember(card.days) { gridDays(card.days) }
    val now = days.last()
    val lastDay = card.lastWall?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val quietDays = lastDay?.let { ChronoUnit.DAYS.between(it.toLocalDate(), today).coerceAtLeast(0) }
    val tag =
        when {
            lastDay == null -> stringResource(R.string.hp_sim_quiet)
            quietDays == 0L -> stringResource(R.string.hp_sim_last, DateTimeFormatter.ofPattern("HH:mm", locale).format(lastDay))
            else -> stringResource(R.string.hp_sim_quiet_days, quietDays ?: 0)
        }
    val counts = stringResource(R.string.hp_sim_counts, now.shown, now.held, now.blocked)
    val description = stringResource(R.string.hp_sim_cd, name, now.total, tag)
    val stack = stackControls()
    val count: @Composable () -> Unit = {
        Column {
            Text(text = now.total.toString(), style = MaterialTheme.typography.headlineLarge, color = roles.tx, maxLines = 1)
            Text(text = stringResource(R.string.hp_today), style = MaterialTheme.typography.labelMedium, color = roles.mu)
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = NjSpacing.m + 2.dp, vertical = NjSpacing.m)
                .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(NjSpacing.s + 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = roles.tx,
                modifier = Modifier.weight(1f),
            )
            WordTag(tag)
        }
        if (stack) {
            count()
            DayGrid(days = days)
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) { count() }
                DayGrid(days = days)
            }
        }
        Text(text = counts, style = NjType.mono, color = roles.mu)
    }
}

/** The last [SIM_GRID_DAYS] entries of [days], with empty days in front when [days] is shorter. */
private fun gridDays(days: List<OutcomeCounts>): List<OutcomeCounts> {
    val last = days.takeLast(SIM_GRID_DAYS)
    return List(SIM_GRID_DAYS - last.size) { OutcomeCounts.ZERO } + last
}

/** Four weeks as rows of seven cells, the oldest day first and today last, with "4 weeks" and "today" under them. */
@Composable
private fun DayGrid(days: List<OutcomeCounts>) {
    val roles = NjTheme.roles
    val top = days.maxOfOrNull { it.total }?.coerceAtLeast(1) ?: 1
    val empty = roles.s3
    val accent = roles.acc
    // The column is as wide as its widest child, so the caption never wraps at a large font.
    Column(modifier = Modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(NjSpacing.xs + 2.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(GridGap)) {
            days.chunked(WEEK_DAYS).forEachIndexed { week, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(GridGap)) {
                    row.forEachIndexed { index, day ->
                        val isToday = week * WEEK_DAYS + index == days.lastIndex
                        val fill =
                            if (day.total <= 0) {
                                empty
                            } else {
                                accent.copy(alpha = HEAT_MIN + (1f - HEAT_MIN) * (day.total.toFloat() / top).coerceIn(0f, 1f))
                            }
                        Box(
                            Modifier
                                .size(GridCell)
                                .then(if (isToday) Modifier.border(1.5.dp, roles.tx, GridCellShape).padding(2.5.dp) else Modifier)
                                .clip(GridCellShape)
                                .background(fill)
                                .then(if (day.flagged > 0) Modifier.border(2.dp, roles.hi, GridCellShape) else Modifier),
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            Text(
                text = stringResource(R.string.hp_four_weeks),
                style = MaterialTheme.typography.labelSmall,
                color = roles.mu,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.hp_today_lower),
                style = MaterialTheme.typography.labelSmall,
                color = roles.mu,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

// ------------------------------------------------------------------ protection row and checks

/** The word for the state of blocking, as the Protection row shows it. */
@Composable
private fun blockingWord(state: ProofState): String =
    stringResource(
        when (state) {
            ProofState.LIVE -> R.string.hp_word_on
            ProofState.OFF -> R.string.hp_word_off
            ProofState.PAUSED -> R.string.hp_word_paused
            ProofState.ABSENT -> R.string.hp_word_absent
            ProofState.FAULT, ProofState.UNKNOWN -> R.string.hp_word_unknown
        },
    )

/** One row that opens the Protection tab, with the state of blocking as its value. */
@Composable
internal fun HomeProtectionRow(
    state: HomeUiState,
    onOpenProtection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val proof = statusProof(state.status, state.firewallAvailable)
    NjGroup(modifier = modifier) {
        NjNavRow(
            title = stringResource(R.string.hp_protection),
            onClick = onOpenProtection,
            leadingIcon = NjIcons.Shield,
            // Before the first protection report the state of blocking is not known, so the row has no value.
            value = if (state.statusPending) null else blockingWord(proof.blocking),
        )
    }
}

@Composable
private fun moduleProofText(state: ProofState): String =
    stringResource(if (state == ProofState.FAULT) R.string.hp_proof_module_fault else R.string.hp_proof_module_live)

@Composable
private fun captureProofText(
    state: ProofState,
    failedHook: String?,
): String =
    when (state) {
        ProofState.LIVE -> {
            stringResource(R.string.hp_proof_capture_live)
        }

        ProofState.FAULT -> {
            if (failedHook.isNullOrBlank()) {
                stringResource(R.string.hp_proof_capture_fault)
            } else {
                stringResource(R.string.hp_proof_capture_fault_hook, failedHook)
            }
        }

        else -> {
            stringResource(R.string.hp_proof_capture_unknown)
        }
    }

@Composable
private fun blockingProofText(state: ProofState): String =
    stringResource(
        when (state) {
            ProofState.LIVE -> R.string.hp_proof_blocking_on
            ProofState.OFF -> R.string.hp_proof_blocking_off
            ProofState.PAUSED -> R.string.hp_proof_blocking_paused
            ProofState.ABSENT -> R.string.hp_proof_blocking_absent
            ProofState.FAULT, ProofState.UNKNOWN -> R.string.hp_proof_blocking_unknown
        },
    )

/** The word for the state of a check, as the Checks card shows it. A proven fault reads "Off". */
@StringRes
internal fun checkWord(
    state: ProofState,
    pending: Boolean,
): Int =
    when {
        pending -> R.string.hp_status_starting_title
        state == ProofState.LIVE -> R.string.hp_live
        state == ProofState.FAULT || state == ProofState.OFF -> R.string.hp_word_off
        state == ProofState.PAUSED -> R.string.hp_word_paused
        state == ProofState.ABSENT -> R.string.hp_word_absent
        else -> R.string.hp_word_unknown
    }

/** One check of the Checks card: its label, its state word, the tone of the word and the text for a screen reader. */
private class CheckColumn(
    val label: String,
    val word: String,
    val tone: CheckTone,
    val description: String,
)

/**
 * The parts of the protection chain in one card: the module, the capture hooks and blocking, each as a label and a
 * state word. A tap on the card opens Protection status. A screen reader hears one item for each part, with the name
 * of a capture hook that failed. With a large font the parts are rows, so no word is cut.
 */
@Composable
internal fun HomeChecks(
    state: HomeUiState,
    onOpenStatus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val proof = statusProof(state.status, state.firewallAvailable)
    val pending = state.statusPending

    @Composable
    fun column(
        label: Int,
        check: ProofState,
        proofText: String,
    ): CheckColumn {
        val name = stringResource(label)
        val word = stringResource(checkWord(check, pending))
        return CheckColumn(
            label = name,
            word = word,
            tone = checkTone(check, pending),
            // The proof text is the full state in words. Before the first report there is none.
            description = if (pending) stringResource(R.string.hp_check_cd, name, word) else proofText,
        )
    }
    val columns =
        listOf(
            column(R.string.hp_chip_module, proof.module, moduleProofText(proof.module)),
            column(R.string.hp_chip_capture, proof.capture, captureProofText(proof.capture, state.failedHook)),
            column(R.string.hp_chip_blocking, proof.blocking, blockingProofText(proof.blocking)),
        )
    NjGroup(modifier = modifier) {
        if (stackControls()) {
            columns.forEachIndexed { index, column ->
                if (index > 0) NjRowDivider()
                CheckCell(column, onOpenStatus, stacked = true, modifier = Modifier.fillMaxWidth())
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                columns.forEachIndexed { index, column ->
                    if (index > 0) {
                        // The gap of a group, upright: the colour behind the card shows between two columns.
                        Spacer(Modifier.width(NjSpacing.groupGap).fillMaxHeight().background(NjTheme.roles.bg))
                    }
                    CheckCell(column, onOpenStatus, stacked = false, modifier = Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

/** One check: the label and the state word below it, or beside it when [stacked]. No icon: the word is the state. */
@Composable
private fun CheckCell(
    column: CheckColumn,
    onClick: () -> Unit,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val wordColor =
        when (column.tone) {
            CheckTone.LIVE -> roles.tx
            CheckTone.FAULT -> roles.amb
            CheckTone.NEUTRAL -> roles.mu
        }
    val cell =
        modifier
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = NjSpacing.s + NjSpacing.xs, vertical = NjSpacing.s + 2.dp)
            .clearAndSetSemantics { contentDescription = column.description }
    val label: @Composable (Modifier) -> Unit = { labelModifier ->
        Text(
            text = column.label,
            style = MaterialTheme.typography.labelMedium,
            color = roles.mu,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = labelModifier,
        )
    }
    val word: @Composable () -> Unit = {
        Text(
            text = column.word,
            style = NjType.mono,
            fontWeight = if (column.tone == CheckTone.FAULT) FontWeight.SemiBold else null,
            color = wordColor,
            // Two whole words at most ("Not available"): a word goes to the next line, it is never cut.
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (stacked) {
        Row(modifier = cell, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            label(Modifier.weight(1f))
            word()
        }
    } else {
        Column(modifier = cell, verticalArrangement = Arrangement.spacedBy(NjSpacing.xs, Alignment.CenterVertically)) {
            label(Modifier)
            word()
        }
    }
}

/** A code, a hook name or another raw value in monospace. */
@Composable
internal fun CodeChip(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text = text, style = NjType.mono, color = NjTheme.roles.mu, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/** A state word as a small tag. */
@Composable
private fun WordTag(text: String) {
    val roles = NjTheme.roles
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = roles.tx,
        maxLines = 1,
        modifier = Modifier.clip(NjShape.pill).background(roles.s3).padding(horizontal = NjSpacing.s, vertical = 3.dp),
    )
}

// ------------------------------------------------------------------ last 7 days

/**
 * The last 7 days as seven equal cells: the weekday, the count and a thin split of shown, held and blocked. A day
 * with no message keeps its cell and shows a dash. Today has the accent fill. A cell opens the day in Messages.
 */
@Composable
internal fun HomeWeekCells(
    stats: HomeStats,
    locale: Locale,
    onOpenFilter: (FilterSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val days = stats.days.takeLast(WEEK_DAYS)
    // One letter for each day at a large font or on a narrow phone, so no weekday is cut.
    val pattern = if (stackControls() || narrowScreen()) "EEEEE" else "EEE"
    val weekday = remember(locale, pattern) { DateTimeFormatter.ofPattern(pattern, locale) }
    val full = remember(locale) { DateTimeFormatter.ofPattern("EEEE d MMM", locale) }
    val openLabel = stringResource(R.string.hp_chart_open_day)
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NjSpacing.xs + 1.dp)) {
        days.forEachIndexed { index, day ->
            val isToday = index == days.lastIndex
            val counts = day.counts
            val description =
                if (counts.total == 0) {
                    stringResource(R.string.hp_chart_day_empty, day.date.format(full))
                } else {
                    stringResource(R.string.hp_chart_day, day.date.format(full), counts.shown, counts.held, counts.blocked)
                }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(WeekCellShape)
                        .background(if (isToday) roles.accBg() else njCardColor())
                        .clickable(onClickLabel = openLabel, role = Role.Button) { onOpenFilter(day.filter) }
                        .heightIn(min = 76.dp)
                        .padding(horizontal = NjSpacing.xs + 2.dp, vertical = NjSpacing.s + 2.dp)
                        .clearAndSetSemantics { contentDescription = description },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
            ) {
                Text(
                    text = day.date.format(weekday),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isToday) roles.acc else roles.mu,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = if (counts.total > 0) counts.total.toString() else "–",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (counts.total > 0) roles.tx else roles.mu.copy(alpha = EMPTY_ALPHA),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Row(Modifier.fillMaxWidth().height(5.dp).padding(top = 0.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (counts.total <= 0) {
                        Box(
                            Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(NjShape.pill)
                                .background(roles.s3),
                        )
                    } else {
                        NjOutcome.entries.forEach { outcome ->
                            val value = counts.of(outcome)
                            if (value > 0) {
                                Box(
                                    Modifier
                                        .weight(value.toFloat())
                                        .height(5.dp)
                                        .clip(NjShape.pill)
                                        .background(outcomeTone(outcome)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The fill of a selected cell or control: the accent at a low share over the card colour. */
@Composable
private fun dev.nightjar.app.ui.theme.NjRoles.accBg(): Color = lerp(s1, acc, SELECTED_TINT)

// ------------------------------------------------------------------ count tiles

/**
 * The counts of the week as four tiles: the total and one tile for each outcome. The dot of a tile is the tone of the
 * outcome in the day cells, so the tiles are the legend. A tile opens Messages with the matching filter; null means
 * the whole range.
 */
@Composable
internal fun HomeStatTiles(
    totals: OutcomeCounts,
    onOpen: (NjOutcome?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tiles: List<Triple<NjOutcome?, String, Int>> =
        listOf(
            Triple(null, stringResource(R.string.hp_stat_total), totals.total),
            Triple(NjOutcome.SHOWN, stringResource(R.string.hp_outcome_shown), totals.shown),
            Triple(NjOutcome.HELD, stringResource(R.string.hp_outcome_held), totals.held),
            Triple(NjOutcome.BLOCKED, stringResource(R.string.hp_outcome_blocked), totals.blocked),
        )
    val openLabel = stringResource(R.string.hp_open_in_messages)
    val rows = if (stackControls() || narrowScreen()) tiles.chunked(2) else listOf(tiles)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
                row.forEach { (outcome, label, value) ->
                    StatTile(
                        label = label,
                        value = value,
                        dot = outcome?.let { outcomeTone(it) },
                        onClick = { onOpen(outcome) },
                        onClickLabel = openLabel,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: Int,
    dot: Color?,
    onClick: () -> Unit,
    onClickLabel: String,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val description = stringResource(R.string.nj_cmp_stat_cd, label, value)
    Column(
        modifier =
            modifier
                .clip(TileShape)
                .background(njCardColor())
                .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                .heightIn(min = 76.dp)
                .padding(horizontal = NjSpacing.s + NjSpacing.xs, vertical = NjSpacing.s + NjSpacing.xs)
                .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
    ) {
        Text(text = value.toString(), style = NjType.statValue, color = roles.tx, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.xs + 1.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = roles.mu,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ------------------------------------------------------------------ classes

/** The most frequent classes of the week as value rows. A row opens the class in Messages. */
@Composable
internal fun HomeClassRows(
    stats: HomeStats,
    titles: Map<ClassId, String>,
    onOpenFilter: (FilterSpec) -> Unit,
    modifier: Modifier = Modifier,
) {
    val all = remember(stats.classes) { stats.classes.filter { it.counts.total > 0 } }
    val top = all.take(CLASS_ROWS)
    val rest = all.size - top.size
    NjGroup(modifier = modifier) {
        top.forEachIndexed { index, row ->
            key(row.classId) {
                if (index > 0) NjRowDivider()
                NjNavRow(
                    title = titles[row.classId] ?: row.classId.name,
                    onClick = { onOpenFilter(rangeFilter(stats).copy(classIds = setOf(row.classId))) },
                    value = row.counts.total.toString(),
                )
            }
        }
        if (rest > 0) {
            NjRowDivider()
            NjNavRow(
                title = pluralStringResource(R.plurals.hp_classes_other, rest, rest),
                onClick = { onOpenFilter(rangeFilter(stats)) },
            )
        }
    }
}

// ------------------------------------------------------------------ needs attention

/**
 * One row of "Needs attention": the lead glyph, the title with the time at the end, the sender with the SIM and the
 * state, the class as a code, and the actions under the text. A held message has Release; "Block similar" opens a
 * rule for the class. The lead glyph is the only place of the row with a severity colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AttentionRow(
    row: MessageListItem,
    today: LocalDate?,
    maskNumbers: Boolean,
    onOpen: () -> Unit,
    onRelease: () -> Unit,
    onBlockSimilar: () -> Unit,
) {
    val roles = NjTheme.roles
    val strings = LocalStrings.current
    val actions = attentionActions(row)
    val locale = LocalConfiguration.current.locales[0]
    val zone = remember { ZoneId.systemDefault() }
    val tagSeverity = attentionTagSeverity(row)
    val leadIcon = if (row.isQuarantined) NjLineIcons.OnHold else SeverityTokens.icon(row.severity)
    val leadTint =
        when {
            row.isQuarantined -> roles.tx
            row.severity == Severity.HIGH -> roles.hi
            row.severity == Severity.SUSPICIOUS -> roles.sus
            else -> roles.mu
        }
    val time =
        remember(row.receivedAtWall, locale, today) {
            val instant = Instant.ofEpochMilli(row.receivedAtWall).atZone(zone)
            val pattern = if (isOnDay(row.receivedAtWall, today ?: LocalDate.now(zone), zone)) "HH:mm" else "d MMM"
            DateTimeFormatter.ofPattern(pattern, locale).format(instant)
        }
    // The sender is masked when the row is drawn, not when the message is stored.
    val sender = formatNumber(row.originator, NumberDisplay.forSetting(maskNumbers))
    val meta =
        listOfNotNull(
            sender?.takeIf { it.isNotBlank() },
            simLine(row, strings).takeIf { it.isNotBlank() },
            stringResource(R.string.hp_attention_held).takeIf { row.isQuarantined },
            stringResource(R.string.hp_outcome_blocked).takeIf { row.fate == Fate.BLOCKED },
            tagSeverity?.let { SeverityTokens.label(it) },
        ).joinToString(" · ")
    // Raw facts of the row as codes: the class, the parts of a multipart message and the repeat count.
    val codes =
        listOfNotNull(
            row.classId.name,
            "${row.partsHave}/${row.partsTotal}".takeIf { row.partsTotal > 1 },
            "×${row.repeatCount}".takeIf { row.repeatCount > 1 },
        ).joinToString(" · ")
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(R.string.hp_attention_open), role = Role.Button, onClick = onOpen)
                .heightIn(min = 64.dp)
                .padding(horizontal = NjSpacing.m + 2.dp, vertical = NjSpacing.s + NjSpacing.xs + 2.dp),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s + NjSpacing.xs + 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(leadIcon, contentDescription = null, tint = leadTint, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.s), verticalAlignment = Alignment.Top) {
                Text(
                    text = rowTitle(row, strings),
                    style = MaterialTheme.typography.titleSmall,
                    color = roles.tx,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(text = time, style = MaterialTheme.typography.bodySmall, color = roles.mu, maxLines = 1)
            }
            Text(text = meta, style = MaterialTheme.typography.bodySmall, color = roles.mu)
            Text(text = codes, style = NjType.mono, color = roles.mu, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (actions.any) {
                FlowRow(
                    modifier = Modifier.padding(top = NjSpacing.s),
                    horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
                    verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
                ) {
                    if (actions.release) NjTonalButton(text = stringResource(R.string.home_action_release), onClick = onRelease)
                    if (actions.blockSimilar) PlainPill(text = stringResource(R.string.home_action_block_similar), onClick = onBlockSimilar)
                }
            }
        }
        if (!actions.any) {
            Icon(NjIcons.Chevron, contentDescription = null, tint = roles.mu, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        }
    }
}

/** A neutral pill button for a second action. The touch target is 48 dp high. */
@Composable
private fun PlainPill(
    text: String,
    onClick: () -> Unit,
) {
    val roles = NjTheme.roles
    Box(
        modifier = Modifier.heightIn(min = 48.dp).clip(NjShape.pill).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = roles.tx,
            maxLines = 1,
            modifier = Modifier.clip(NjShape.pill).background(roles.s3).padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp),
        )
    }
}

private const val NARROW_WIDTH_DP = 360
private const val LOGO_SCALE = 1.55f
private const val DARK_LUMINANCE = 0.5f
private const val BADGE_TINT = 0.16f
private const val SELECTED_TINT = 0.22f
private const val HEAT_MIN = 0.4f
private const val EMPTY_ALPHA = 0.5f
private const val WEEK_DAYS = 7
private const val CLASS_ROWS = 5

/** The grid of a SIM card shows this number of days: four weeks. */
internal const val SIM_GRID_DAYS = 28
private val LogoSize = 34.dp
private val GridCell = 15.dp
private val GridGap = 4.dp
private val GridCellShape = RoundedCornerShape(5.dp)
private val WeekCellShape = RoundedCornerShape(16.dp)
private val TileShape = RoundedCornerShape(20.dp)
