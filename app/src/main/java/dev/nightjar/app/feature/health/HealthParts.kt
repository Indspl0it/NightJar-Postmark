package dev.nightjar.app.feature.health

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.njCardColor
import dev.nightjar.app.ui.components.windowWidth
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.contract.Severity

/** Section title of Health: the kit section label style (14 sp medium, sentence case), more space above than below. */
@Composable
internal fun StatusSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = NjType.section,
        color = NjTheme.roles.tx,
        modifier = modifier.fillMaxWidth().padding(start = NjSpacing.xs, top = NjSpacing.m).semantics { heading() },
    )
}

/** A 40 dp `s2` square with a 22 dp [icon] in [tint], the leading part of a check card. */
@Composable
internal fun StatusIconSquare(
    icon: ImageVector,
    tint: Color,
) {
    Box(
        Modifier.size(40.dp).clip(NjShape.iconSquare).background(NjTheme.roles.s2),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** True above the font scale where a label and its value no longer fit in one row. They stack then. */
@Composable
internal fun statusStacked(): Boolean = LocalDensity.current.fontScale > STACK_FONT_SCALE

/** True on a phone too narrow for three chips or three tiles in one row. */
@Composable
internal fun statusNarrow(): Boolean = windowWidth() < NARROW_WIDTH_DP.dp

// ------------------------------------------------------------------ top bar

/** The fixed bar of the screen: the back arrow, the title and the actions. The list scrolls below it. */
@Composable
internal fun StatusTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val roles = NjTheme.roles
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(roles.bg)
                .heightIn(min = NjSize.topBar)
                .padding(horizontal = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(NjIcons.Back, contentDescription = stringResource(R.string.action_back), tint = roles.tx)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = roles.tx,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = NjSpacing.s).semantics { heading() },
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

// ------------------------------------------------------------------ status card

/**
 * The status card: the mark in a tinted circle, the state in one or two words and one data line.
 *
 * Before the first report the card says "Starting" and shows no fault. With a report it shows the title of the report,
 * the time of the last module handshake and the count of open checks. The mark is green only when the report is calm,
 * no check is open and safe mode is off; amber for a report with a fault; neutral for every other state. A screen
 * reader also gets the full sentence of the report.
 */
@Composable
internal fun StatusCard(
    state: HealthUiState,
    status: HealthStatus,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val starting = status.kind == HealthStatusKind.STARTING
    val calm = state.heroSeverity == Severity.INFO
    val tone: Color
    val icon: ImageVector
    when {
        starting -> {
            tone = roles.mu
            icon = HealthIcons.Hourglass
        }

        !calm -> {
            tone = roles.amb
            icon = NjIcons.Warning
        }

        state.safeMode -> {
            tone = roles.mu
            icon = NjLineIcons.OnHold
        }

        status.openChecks > 0 -> {
            tone = roles.mu
            icon = NjLineIcons.Info
        }

        else -> {
            tone = roles.ok
            icon = NjLineIcons.Status
        }
    }
    val title = if (starting) stringResource(R.string.health_starting_title) else state.heroTitle
    val line = statusLine(state, status)
    val sentence = if (starting) stringResource(R.string.health_starting_body) else state.heroBody
    val spoken = listOf(title, sentence, line).filter { it.isNotBlank() }.distinct().joinToString(". ")
    NjCard(modifier = modifier, padding = NjSpacing.m + 2.dp) {
        Row(
            modifier =
                Modifier.fillMaxWidth().clearAndSetSemantics {
                    contentDescription = spoken
                    heading()
                },
            horizontalArrangement = Arrangement.spacedBy(NjSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(52.dp).clip(CircleShape).background(lerp(roles.s1, tone, MARK_TINT)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.size(28.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleLarge, color = roles.tx)
                if (line.isNotBlank()) {
                    Text(text = line, style = MaterialTheme.typography.bodyMedium, color = roles.mu)
                }
            }
        }
    }
}

/** The data line of the status card: the handshake time and the open checks, joined with " · ". */
@Composable
private fun statusLine(
    state: HealthUiState,
    status: HealthStatus,
): String {
    if (status.kind == HealthStatusKind.STARTING) return stringResource(R.string.v2stat_reading)
    val handshake =
        when {
            state.lastHandshake != null -> stringResource(R.string.v2stat_since, state.lastHandshake)
            state.loading -> null
            else -> stringResource(R.string.v2stat_no_handshake)
        }
    val checks =
        when {
            status.openChecks > 0 -> pluralStringResource(R.plurals.v2stat_open_checks, status.openChecks, status.openChecks)
            status.checksKnown -> stringResource(R.string.v2stat_all_ok)
            else -> null
        }
    return listOfNotNull(handshake, checks).joinToString(" · ")
}

// ------------------------------------------------------------------ check chips

/** The glyph, the tone and the state word of a check chip. The glyph and the weight give the state, not only a colour. */
internal data class ChipTone(
    val icon: ImageVector,
    val iconTint: Color,
    val text: Color,
    val strong: Boolean,
    val word: Int,
)

@Composable
internal fun chipTone(state: HealthCheckState): ChipTone {
    val roles = NjTheme.roles
    return when (state) {
        HealthCheckState.OK -> ChipTone(NjLineIcons.Check, roles.tx, roles.tx, false, R.string.v2stat_value_ok)
        HealthCheckState.WARNING -> ChipTone(NjIcons.Diamond, roles.amb, roles.tx, true, R.string.v2stat_value_warning)
        HealthCheckState.FAILED -> ChipTone(NjIcons.Close, roles.amb, roles.tx, true, R.string.v2stat_value_failed)
        HealthCheckState.UNKNOWN -> ChipTone(NjLineIcons.Info, roles.mu, roles.mu, false, R.string.v2stat_value_unknown)
    }
}

/** The one word of a check on its chip and on its "To fix" row. */
internal fun chipLabel(id: HealthCheckId): Int =
    when (id) {
        HealthCheckId.MODULE -> R.string.v2stat_chip_module
        HealthCheckId.MODULE_VERSION -> R.string.v2stat_chip_version
        HealthCheckId.ROOT -> R.string.v2stat_chip_root
        HealthCheckId.FRAMEWORK -> R.string.v2stat_chip_framework
        HealthCheckId.RULES -> R.string.v2stat_chip_rules
        HealthCheckId.HOOKS -> R.string.v2stat_chip_hooks
        HealthCheckId.EVENTS -> R.string.v2stat_chip_events
        HealthCheckId.STORAGE -> R.string.v2stat_chip_storage
    }

/**
 * The checks as chips in a grid: three in a row, two on a narrow phone and one at a large font. A chip is a state
 * glyph and one word, and opens the detail of its check.
 */
@Composable
internal fun CheckChips(
    checks: List<HealthCheck>,
    onOpen: (HealthCheck) -> Unit,
    modifier: Modifier = Modifier,
) {
    val columns =
        when {
            statusStacked() -> 1
            statusNarrow() -> 2
            else -> CHIP_COLUMNS
        }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ChipGap)) {
        checks.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                row.forEach { check -> CheckChip(check, onClick = { onOpen(check) }, modifier = Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CheckChip(
    check: HealthCheck,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tone = chipTone(check.state)
    val label = stringResource(chipLabel(check.id))
    val description = stringResource(R.string.v2stat_pair_cd, label, stringResource(tone.word))
    Row(
        modifier =
            modifier
                .clip(ChipShape)
                .background(njCardColor())
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 52.dp)
                .padding(horizontal = NjSpacing.s + 2.dp, vertical = NjSpacing.s)
                .clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(ChipGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(tone.icon, contentDescription = null, tint = tone.iconTint, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = NjType.tag,
            fontWeight = if (tone.strong) FontWeight.SemiBold else null,
            color = tone.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------------------ count tiles

/** One count tile: the value and its label. */
internal data class StatusTile(
    val label: String,
    val value: String,
)

/** The count tiles in one row, or one below the other at a large font. They are facts, not buttons. */
@Composable
internal fun StatusTiles(
    tiles: List<StatusTile>,
    modifier: Modifier = Modifier,
) {
    if (statusStacked()) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            tiles.forEach { tile -> StatusTileCell(tile, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
            tiles.forEach { tile -> StatusTileCell(tile, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun StatusTileCell(
    tile: StatusTile,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val description = stringResource(R.string.v2stat_pair_cd, tile.label, tile.value)
    Column(
        modifier =
            modifier
                .clip(TileShape)
                .background(njCardColor())
                .heightIn(min = 76.dp)
                .padding(NjSpacing.s + NjSpacing.xs)
                .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
    ) {
        Text(text = tile.value, style = NjType.statValue, color = roles.tx, maxLines = 1)
        Text(
            text = tile.label,
            style = MaterialTheme.typography.labelMedium,
            color = roles.mu,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ------------------------------------------------------------------ value rows

/**
 * A key and value row of a group: the [label] at the start and the [value] at the end. At a large font the value goes
 * below the label, so a long value never collides with it. [mono] sets the value in monospace (versions, builds,
 * codes) and [labelMono] the label (a hook name). A row with [onClick] is a button and shows [trailingIcon].
 */
@Composable
internal fun StatusValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    labelMono: Boolean = false,
    valueColor: Color = NjTheme.roles.tx,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    trailingIcon: ImageVector? = null,
) {
    val roles = NjTheme.roles
    val labelStyle = if (labelMono) NjType.mono else MaterialTheme.typography.bodyMedium
    val valueStyle = if (mono) NjType.mono else MaterialTheme.typography.bodyMedium
    val base = modifier.fillMaxWidth()
    val row = if (onClick != null) base.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else base
    Row(
        modifier =
            row
                .heightIn(min = ValueRowMin)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.sm)
                .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (statusStacked()) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = label, style = labelStyle, color = roles.mu)
                Text(text = value, style = valueStyle, color = valueColor)
            }
        } else {
            Text(text = label, style = labelStyle, color = if (labelMono) roles.tx else roles.mu)
            Spacer(Modifier.width(NjSpacing.m))
            Text(text = value, style = valueStyle, color = valueColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(NjSpacing.s))
            Icon(trailingIcon, contentDescription = null, tint = roles.tx3, modifier = Modifier.size(20.dp))
        }
    }
}

private const val STACK_FONT_SCALE = 1.3f
private const val NARROW_WIDTH_DP = 360
private const val MARK_TINT = 0.16f
private const val CHIP_COLUMNS = 3
private val ChipGap = 6.dp
private val ValueRowMin = 52.dp
private val ChipShape = RoundedCornerShape(18.dp)
private val TileShape = RoundedCornerShape(20.dp)
