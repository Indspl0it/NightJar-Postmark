// The file is named for the group of functions it holds; NjMetric is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType

/**
 * The snackbar host of every screen: `s3` fill, 16 dp corners, the message in the main text colour and an optional
 * action in the accent colour. The action and the dismiss button are 48 dp high (the Material default is 40 dp).
 */
@Composable
fun NjSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val actionLabel = data.visuals.actionLabel
        Snackbar(
            modifier = Modifier.padding(NjSpacing.sm),
            shape = NjShape.listTile,
            containerColor = roles.s3,
            contentColor = roles.tx,
            action =
                if (actionLabel != null) {
                    {
                        TextButton(onClick = data::performAction, modifier = Modifier.heightIn(min = NjSize.touchTarget)) {
                            Text(actionLabel, style = NjType.button, color = roles.acc)
                        }
                    }
                } else {
                    null
                },
            dismissAction =
                if (data.visuals.withDismissAction) {
                    {
                        IconButton(onClick = data::dismiss, modifier = Modifier.size(NjSize.iconButton)) {
                            Icon(
                                NjIcons.Close,
                                contentDescription = stringResource(R.string.nj_kit_snackbar_dismiss),
                                tint = roles.mu,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                } else {
                    null
                },
        ) {
            Text(data.visuals.message, style = NjType.body)
        }
    }
}

/**
 * Section label above a block: [title] in 14 sp medium, sentence case, in the main text colour. At the far end it shows a
 * plain [aside] (for example a count) or, when [linkLabel] and [onLink] are given, a link in the accent colour. The link
 * wins over the aside. TalkBack reads the title as a heading.
 */
@Composable
fun NjSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
    aside: String? = null,
    linkLabel: String? = null,
    onLink: (() -> Unit)? = null,
) {
    if (title.isBlank()) return
    val roles = NjTheme.roles
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 24.dp).padding(horizontal = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = NjType.section, color = roles.tx, modifier = Modifier.weight(1f).semantics { heading() })
        if (!linkLabel.isNullOrBlank() && onLink != null) {
            Spacer(Modifier.width(NjSpacing.s))
            Box(
                modifier =
                    Modifier
                        .heightIn(min = NjSize.touchTarget)
                        .clip(NjShape.pill)
                        .clickable(role = Role.Button, onClick = onLink)
                        .padding(horizontal = NjSpacing.s),
                contentAlignment = Alignment.Center,
            ) {
                Text(linkLabel, style = NjType.button, color = roles.acc)
            }
        } else if (!aside.isNullOrBlank()) {
            Spacer(Modifier.width(NjSpacing.s))
            Text(aside, style = NjType.sectionAside, color = roles.tx3)
        }
    }
}

/**
 * One calm line for an empty block: a card with a 22 dp [icon] and [text] that names what is empty and the range, for
 * example "No held messages in 7 days". It has no artwork and no button. For a whole empty screen with a next step use
 * [NjEmptyState].
 */
@Composable
fun NjEmptyLine(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    if (text.isBlank()) return
    val roles = NjTheme.roles
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(NjShape.card)
                .background(njCardColor())
                .padding(NjSpacing.cardPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = roles.tx3, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(NjSpacing.sm))
        }
        Text(text, style = NjType.body, color = roles.mu, modifier = Modifier.weight(1f))
    }
}

/**
 * A header-style state card: a neutral 48 dp badge, a title, up to two short texts and at most one action. The base of
 * [NjErrorState], [NjLoadingState] and [NjAccessState]. It never uses a severity colour.
 */
@Composable
private fun StateCard(
    icon: ImageVector,
    title: String,
    modifier: Modifier,
    body: String?,
    limit: String?,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    secondaryLabel: String?,
    onSecondary: (() -> Unit)?,
    announce: Boolean,
    spoken: String? = null,
) {
    val roles = NjTheme.roles
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(NjShape.card)
                .background(njCardColor())
                .padding(horizontal = NjSpacing.cardPadding, vertical = NjSpacing.m),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.rowGap),
    ) {
        Row(
            modifier =
                Modifier.semantics(mergeDescendants = true) {
                    if (announce) liveRegion = LiveRegionMode.Polite
                    if (spoken != null) contentDescription = "$title. $spoken"
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NjSeverityBadge(kind = NjVerdictKind.NONE, icon = icon)
            Spacer(Modifier.width(NjSpacing.rowGap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
                Text(title, style = NjType.sheetTitle, color = roles.tx, modifier = Modifier.semantics { heading() })
                if (!body.isNullOrBlank()) Text(body, style = NjType.body, color = roles.mu)
                if (!limit.isNullOrBlank()) Text(limit, style = NjType.sub, color = roles.tx3)
            }
        }
        val hasPrimary = !actionLabel.isNullOrBlank() && onAction != null
        val hasSecondary = !secondaryLabel.isNullOrBlank() && onSecondary != null
        if (hasPrimary || hasSecondary) {
            // A column, so two long labels at a large font size never share one line.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
                if (hasPrimary) {
                    NjTonalButton(text = actionLabel.orEmpty(), onClick = onAction ?: {}, modifier = Modifier.fillMaxWidth())
                }
                if (hasSecondary) {
                    NjTextButton(text = secondaryLabel.orEmpty(), onClick = onSecondary ?: {}, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/**
 * An error or fault state. [title] says what did not work and [body] gives the cause and what stays safe, in plain
 * words. Give one action ([actionLabel] + [onAction]), for example "Try again". The icon is neutral: a fault is not a
 * threat, so it has no red. TalkBack announces the card when it appears. [spoken] is a longer cause that only the
 * screen reader gets, for screens that keep short labels.
 */
@Composable
fun NjErrorState(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector = NjIcons.Warning,
    spoken: String? = null,
) {
    StateCard(icon, title, modifier, body, null, actionLabel, onAction, null, null, announce = true, spoken = spoken)
}

/**
 * A state for access that the app does not have: a permission that is not granted yet or is refused, the module that is
 * not active, or a feature that this device does not have. [title] names what is missing, [body] says what it adds, and
 * [limit] states plainly what the app cannot do without it. [actionLabel] opens the fix (grant, open settings);
 * [secondaryLabel] is an optional second path (for example "Not now"). Leave both out for a feature that the device
 * does not have: that state is not a fault and has no action.
 */
@Composable
fun NjAccessState(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    limit: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    icon: ImageVector = NjIcons.Lock,
) {
    StateCard(icon, title, modifier, body, limit, actionLabel, onAction, secondaryLabel, onSecondary, announce = false)
}

/**
 * A loading state without a spinner and without a looping animation: a card with [label] and [rows] still placeholder
 * rows in the shape of the list that follows. TalkBack reads [label] once. With [showLabel] false the label is not
 * drawn and only the screen reader gets it.
 */
@Composable
fun NjLoadingState(
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.nj_kit_loading),
    rows: Int = 3,
    showLabel: Boolean = true,
) {
    val roles = NjTheme.roles
    val count = rows.coerceIn(1, MAX_LOADING_ROWS)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(NjShape.card)
                .background(njCardColor())
                .clearAndSetSemantics {
                    contentDescription = label
                    liveRegion = LiveRegionMode.Polite
                }.padding(NjSpacing.cardPadding),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.rowGap),
    ) {
        if (showLabel) Text(label, style = NjType.sub, color = roles.tx3)
        repeat(count) { index ->
            key(index) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(NjSize.leadIcon).clip(NjShape.pill).background(roles.s3))
                    Spacer(Modifier.width(NjSpacing.rowGap))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
                        Box(
                            Modifier
                                .fillMaxWidth(LOADING_TITLE_WIDTHS[index % LOADING_TITLE_WIDTHS.size])
                                .height(12.dp)
                                .clip(NjShape.pill)
                                .background(roles.s3),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(LOADING_SUB_WIDTH)
                                .height(10.dp)
                                .clip(NjShape.pill)
                                .background(roles.s3),
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_LOADING_ROWS = 8
private const val LOADING_SUB_WIDTH = 0.4f
private val LOADING_TITLE_WIDTHS = floatArrayOf(0.72f, 0.58f, 0.66f)

/** One tile of [NjMetricTiles]: a [label], a [value] (null when it was not measured) and an optional [unit] and [note]. */
@Immutable
data class NjMetric(
    val label: String,
    val value: String?,
    val unit: String? = null,
    val note: String? = null,
    val onClick: (() -> Unit)? = null,
)

/**
 * A stat tile: the value in 24 sp tabular numerals, the unit and the label under it. A null value shows a dash and the
 * [NjMetric.note] says why. With [NjMetric.onClick] the tile is a button of 48 dp or more. No tile has a severity colour.
 */
@Composable
fun NjMetricTile(
    metric: NjMetric,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val value = metric.value ?: stringResource(R.string.nj_kit_no_value)
    val description =
        if (metric.value == null) {
            stringResource(R.string.nj_kit_metric_missing_cd, metric.label)
        } else {
            stringResource(R.string.nj_kit_metric_cd, metric.label, value, metric.unit.orEmpty()).trim()
        }
    val onClick = metric.onClick
    Column(
        modifier =
            modifier
                .clip(NjShape.tile)
                .background(njCardColor())
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .semantics(mergeDescendants = true) { contentDescription = description }
                .heightIn(min = NjSize.listRowMin)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Column(Modifier.clearAndSetSemantics { }) {
            Text(value, style = NjType.statValue, color = if (metric.value == null) roles.tx3 else roles.tx)
            if (!metric.unit.isNullOrBlank() && metric.value != null) {
                Text(metric.unit, style = NjType.sub, color = roles.tx3)
            }
            Text(metric.label, style = NjType.sub, color = roles.mu)
            if (!metric.note.isNullOrBlank()) Text(metric.note, style = NjType.sub, color = roles.tx3)
        }
    }
}

/**
 * A row of equal stat tiles, 6 dp apart. Use 2 or 3 per row; at a large font size put fewer in a row, so no label
 * breaks inside a word. An empty list draws nothing.
 */
@Composable
fun NjMetricTiles(
    metrics: List<NjMetric>,
    modifier: Modifier = Modifier,
) {
    if (metrics.isEmpty()) return
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        metrics.forEach { metric ->
            key(metric.label) { NjMetricTile(metric, Modifier.weight(1f)) }
        }
    }
}
