package dev.nightjar.app.feature.firewall

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.windowWidth
import dev.nightjar.app.ui.theme.NJ_DISABLED_ALPHA
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.EnforcementMatrix

/** A section title of Protection with heading semantics and an optional plain text at the end. */
@Composable
internal fun ProtectionSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
    aside: String? = null,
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
        if (aside != null) Text(text = aside, style = MaterialTheme.typography.bodySmall, color = roles.mu, maxLines = 1)
    }
}

/** The small caption above one group of rows, for example the name of a class family. */
@Composable
internal fun ProtectionGroupCaption(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = NjTheme.roles.mu,
        modifier = modifier.padding(start = NjSpacing.s + NjSpacing.xs, top = NjSpacing.xs).semantics { heading() },
    )
}

/** "3 classes": the count of classes as the aside of a section title. */
@Composable
internal fun classCountText(count: Int): String = pluralStringResource(R.plurals.v2prot_class_count, count, count)

/** True when a row must put its value under its title: a large font or a narrow screen leaves no room for both. */
@Composable
internal fun stackRows(): Boolean =
    LocalDensity.current.fontScale > STACK_FONT_SCALE || windowWidth() < NARROW_WIDTH_DP.dp

/**
 * One row of a Protection group: an optional glyph, a short [title], its [value] at the end and, when the row opens
 * something ([onClick]), a chevron. [strong] makes the value as strong as the title; a calm value is muted. With a large
 * font or on a narrow screen the value moves under the title, so no word breaks. A screen reader gets [description]
 * when it is given, else the title and the value.
 */
@Composable
internal fun ProtectionRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = NjTheme.roles.mu,
    strong: Boolean = false,
    description: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val roles = NjTheme.roles
    val stack = stackRows()
    val base = modifier.fillMaxWidth()
    val tappable = if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base
    val spoken =
        if (description != null) {
            Modifier.clearAndSetSemantics { contentDescription = description }
        } else {
            Modifier.semantics(mergeDescendants = true) { }
        }
    Row(
        modifier =
            tappable
                .heightIn(min = RowMinHeight)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp)
                .then(spoken),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s + NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        if (stack) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, color = roles.tx)
                if (value != null) RowValue(value, strong)
            }
        } else {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = roles.tx, modifier = Modifier.weight(1f))
            if (value != null) RowValue(value, strong, maxLines = 1)
        }
        if (onClick != null) Icon(NjIcons.Chevron, contentDescription = null, tint = roles.tx3, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun RowValue(
    value: String,
    strong: Boolean,
    maxLines: Int = Int.MAX_VALUE,
) {
    val roles = NjTheme.roles
    Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (strong) FontWeight.SemiBold else null,
        color = if (strong) roles.tx else roles.mu,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The limits that the top of the screen states as rows. The Blocking switch itself shows that blocking is off. */
internal fun noticeReasons(reasons: List<FirewallReason>): List<FirewallReason> = reasons.filter { it != FirewallReason.NOT_ENABLED }

/**
 * Why blocking does not work now, one row for each limit: a short name and its state. A screen reader gets the full
 * sentence of the limit, and hears it when the limit appears.
 */
@Composable
internal fun LimitNoticeGroup(
    reasons: List<FirewallReason>,
    modifier: Modifier = Modifier,
) {
    val shown = noticeReasons(reasons)
    if (shown.isEmpty()) return
    val tint = NjTheme.roles.tx
    NjGroup(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        shown.forEachIndexed { index, reason ->
            if (index > 0) NjRowDivider()
            when (reason) {
                FirewallReason.HOOKS_FAILED -> {
                    ProtectionRow(
                        title = stringResource(R.string.v2prot_notice_hooks),
                        value = stringResource(R.string.v2prot_notice_hooks_value),
                        icon = NjIcons.Warning,
                        iconTint = tint,
                        strong = true,
                        description = stringResource(R.string.firewall_reason_hooks),
                    )
                }

                FirewallReason.NOT_ACTIVE -> {
                    ProtectionRow(
                        title = stringResource(R.string.v2prot_notice_module),
                        value = stringResource(R.string.v2prot_notice_module_value),
                        icon = NjLineIcons.Info,
                        iconTint = tint,
                        strong = true,
                        description = stringResource(R.string.firewall_reason_not_active),
                    )
                }

                FirewallReason.SAFE_MODE_FLAG -> {
                    ProtectionRow(
                        title = stringResource(R.string.v2prot_notice_safe_mode),
                        value = stringResource(R.string.v2prot_notice_safe_mode_value),
                        icon = NjLineIcons.SafeMode,
                        iconTint = tint,
                        strong = true,
                        description = stringResource(R.string.firewall_reason_safe_mode),
                    )
                }

                FirewallReason.NOT_ENABLED -> {
                    Unit
                }
            }
        }
    }
}

/** The classes of the rows by the action that the module applies to them. */
internal data class ActionEffects(
    val blocks: List<ClassId>,
    val holds: List<ClassId>,
    val notifies: List<ClassId>,
    val allows: Int,
) {
    val blocksMalformedSms: Boolean get() = ClassId.MALFORMED_SMS in blocks
}

/**
 * Sorts [rows] by their action. The rows hold the actions that the engine applies, so the counts made from this are
 * true for a preset and for Custom, and they change with every change of a row.
 */
internal fun actionEffects(rows: List<FirewallRow>): ActionEffects =
    ActionEffects(
        blocks = rows.filter { it.action == Verdict.BLOCK }.map { it.classId },
        holds = rows.filter { it.action == Verdict.QUARANTINE }.map { it.classId },
        notifies = rows.filter { it.action == Verdict.NOTIFY }.map { it.classId },
        allows = rows.count { it.action == Verdict.ALLOW },
    )

/** One action of the summary: its word, the count of classes and its tone in the split bar. */
private data class ActionCount(
    val label: String,
    val count: Int,
    val tone: Color,
)

/**
 * The active actions as numbers: one split bar and four counts, for Block, Hold, Notify and Allow. The class rows
 * below name each class with its action, so the summary names none. Block, Hold and Allow are steps of grey, the
 * strongest for Block, and Notify has the accent. With Blocking off the card is dimmed, because no hold or block
 * applies.
 */
@Composable
internal fun ActiveActionsGroup(
    rows: List<FirewallRow>,
    blockingOn: Boolean,
    modifier: Modifier = Modifier,
) {
    val effects = remember(rows) { actionEffects(rows) }
    val roles = NjTheme.roles
    val counts =
        listOf(
            ActionCount(stringResource(R.string.hp_prot_count_block), effects.blocks.size, roles.tx),
            ActionCount(stringResource(R.string.hp_prot_count_hold), effects.holds.size, roles.mu),
            ActionCount(stringResource(R.string.hp_prot_count_notify), effects.notifies.size, roles.acc),
            ActionCount(stringResource(R.string.hp_prot_count_allow), effects.allows, roles.s4),
        )
    val stack = LocalDensity.current.fontScale > STACK_FONT_SCALE
    NjCard(modifier = modifier.alpha(if (blockingOn) 1f else NJ_DISABLED_ALPHA)) {
        Column(verticalArrangement = Arrangement.spacedBy(NjSpacing.m)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(SplitBarHeight),
                horizontalArrangement = Arrangement.spacedBy(SplitBarGap),
            ) {
                if (counts.all { it.count == 0 }) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(NjShape.pill)
                            .background(roles.s2),
                    )
                }
                counts.forEach { item ->
                    if (item.count > 0) {
                        Box(
                            Modifier
                                .weight(item.count.toFloat())
                                .fillMaxHeight()
                                .clip(NjShape.pill)
                                .background(item.tone),
                        )
                    }
                }
            }
            val groups = if (stack) counts.chunked(2) else listOf(counts)
            groups.forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
                    group.forEach { item -> ActionCountCell(item, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ActionCountCell(
    item: ActionCount,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val description = stringResource(R.string.hp_prot_count_cd, item.label, item.count)
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
    ) {
        Text(text = item.count.toString(), style = NjType.statValue, color = roles.tx, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.xs + 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(item.tone))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                color = roles.mu,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The state of the blocking hooks as Protection can prove it. */
internal enum class HookAvailability { LIVE, ABSENT, UNKNOWN }

/**
 * LIVE when the report says that blocking can work. UNKNOWN while the module is not active, because the app then has
 * no hook state to read. ABSENT only when a live module reports that the blocking hooks do not work on this phone.
 */
internal fun hookAvailability(state: FirewallUiState): HookAvailability =
    when {
        state.firewallAvailable -> HookAvailability.LIVE
        FirewallReason.NOT_ACTIVE in state.reasons -> HookAvailability.UNKNOWN
        else -> HookAvailability.ABSENT
    }

/** The incoming classes that no hook can hold or block, in the order of the registry. */
internal fun classesWithoutHook(): List<ClassId> =
    ClassRegistry
        .all()
        .filter { it.direction == Direction.IN && EnforcementMatrix.noOwnEnforcementPoint(it.classId) }
        .map { it.classId }

/**
 * What enforcement can do on this phone, as three values: the state of the blocking hooks, what applies before the
 * first unlock, and the count of classes that the module can only record. Those classes have Hold and Block off
 * in their action sheet. Absent and unknown are limits, so they have no fault mark.
 */
@Composable
internal fun EnforcementGroup(
    state: FirewallUiState,
    modifier: Modifier = Modifier,
) {
    val noHook = remember { classesWithoutHook() }
    val availability = hookAvailability(state)
    NjGroup(modifier = modifier) {
        ProtectionRow(
            icon = if (availability == HookAvailability.LIVE) NjLineIcons.Check else NjLineIcons.Info,
            iconTint = if (availability == HookAvailability.ABSENT) NjTheme.roles.tx else NjTheme.roles.mu,
            title = stringResource(R.string.hp_prot_hooks),
            value =
                stringResource(
                    when (availability) {
                        HookAvailability.LIVE -> R.string.hp_prot_state_live
                        HookAvailability.ABSENT -> R.string.hp_prot_state_absent
                        HookAvailability.UNKNOWN -> R.string.hp_prot_state_unknown
                    },
                ),
            strong = availability == HookAvailability.ABSENT,
        )
        NjRowDivider()
        ProtectionRow(
            icon = NjIcons.Lock,
            title = stringResource(R.string.hp_prot_boot),
            value = stringResource(R.string.hp_prot_boot_value),
        )
        if (noHook.isNotEmpty()) {
            NjRowDivider()
            ProtectionRow(icon = NjLineIcons.Info, title = stringResource(R.string.hp_prot_record_only), value = noHook.size.toString())
        }
    }
}

/** Above this font scale the four counts stand in two rows and a row puts its value under its title. */
private const val STACK_FONT_SCALE = 1.3f

/** Below this screen width a row puts its value under its title. */
private const val NARROW_WIDTH_DP = 340
private val SplitBarHeight = 12.dp
private val SplitBarGap = 3.dp
private val RowMinHeight = 56.dp
