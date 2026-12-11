package dev.nightjar.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjStatus
import dev.nightjar.app.ui.theme.NjTheme

/**
 * Section label above a [NjGroup] or [NjCard]: 14 sp medium, sentence case, in the main text colour. [trailing] is an
 * optional action such as "See all". [NjSectionLabel] has a plain aside or an accent link at the end.
 */
@Suppress("ComposableLambdaParameterNaming") // An optional trailing slot, not the main content. Callers pass it by name.
@Composable
fun NjSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 24.dp).padding(start = NjSpacing.xs, top = NjSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = NjTheme.roles.tx,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing?.invoke()
    }
}

/**
 * Rounded tonal surface: 26 dp corners, `s1` on a screen and `s2` inside a sheet, no outline and no shadow. Content is
 * padded by [padding] (16 dp by default); pass 0.dp when the card holds [NjListRow]s (see [NjGroup]). With [onClick] the
 * whole card is clickable. A card colour never carries a severity. Do not put a card inside a card.
 */
@Composable
fun NjCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: androidx.compose.ui.graphics.Color = njCardColor(),
    padding: Dp = NjSpacing.m,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inner: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(padding), content = content)
    }
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = NjShape.card, color = container, content = inner)
    } else {
        Surface(modifier = modifier, shape = NjShape.card, color = container, content = inner)
    }
}

/**
 * A group of rows on one surface with 26 dp corners. Put [NjListRow]/[NjSwitchRow]/[NjChoiceRow] children inside, with a
 * [NjRowDivider] between two rows: it is the 2 dp gap of a grouped list. For a list of items use [NjGroupedList], which
 * also gives each item its 6 dp inner corners.
 */
@Composable
fun NjGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    NjCard(modifier = modifier, padding = 0.dp, content = content)
}

/**
 * The gap between two rows inside a [NjGroup]: 2 dp across the full width in the colour behind the group, so the rows
 * read as separate filled items. It is not a line.
 */
@Composable
fun NjRowDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier, thickness = NjSpacing.groupGap, color = njPageColor())
}

/**
 * Slim inline message on `s2` (`s3` inside a sheet) with 16 dp corners: a neutral icon, the text and an optional text
 * action in the accent. It never has a severity colour: [kind] changes the icon shape and the weight of the text only.
 * Use it for the global protection banner and for in-screen notes. Text should say something once: pass either [text] alone or a short
 * [title] plus a [text] that does not repeat it.
 */
@Composable
fun NjInfoBanner(
    text: String,
    modifier: Modifier = Modifier,
    kind: NjBannerKind = NjBannerKind.INFO,
    title: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val roles = NjTheme.roles
    val calm = kind == NjBannerKind.INFO
    val icon =
        when (kind) {
            NjBannerKind.INFO -> NjIcons.Info
            NjBannerKind.WARN -> NjIcons.Diamond
            NjBannerKind.ERROR -> NjIcons.Warning
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(NjShape.listTile)
                .background(if (LocalNjInSheet.current) roles.s3 else roles.s2)
                .heightIn(min = 48.dp)
                .padding(start = NjSpacing.rowGap, end = NjSpacing.s, top = NjSpacing.xs, bottom = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = if (calm) roles.mu else roles.tx, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(NjSpacing.sm))
            Column(Modifier.padding(vertical = NjSpacing.s)) {
                if (title != null) {
                    Text(title, style = MaterialTheme.typography.labelLarge, color = roles.tx)
                }
                Text(
                    text,
                    style =
                        if (title == null && !calm) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                    color = if (title == null) roles.tx else roles.mu,
                    maxLines = BANNER_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(actionLabel, color = roles.acc, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** A banner is a short note: it shows up to this many lines of its text. */
private const val BANNER_MAX_LINES = 4

/**
 * The header card of a screen that has a state: a 48 dp badge, [title] in 22 sp medium, a short [body] and, when
 * something needs fixing, a single action button ([actionLabel] + [onAction]) in the accent. The card is always `s1`.
 * Only the badge shows [status]: green for protected, amber for degraded, neutral for inactive. It is the one severity
 * mark of its screen. [body] is dropped when it repeats [title]. The card does not animate.
 */
@Suppress("ComposableLambdaParameterNaming") // An optional extra slot, not the main content. Callers pass it by name.
@Composable
fun NjStatusHero(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    status: NjStatus = NjStatus.PROTECTED,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val roles = NjTheme.roles
    val kind =
        when (status) {
            NjStatus.PROTECTED -> NjVerdictKind.OK
            NjStatus.DEGRADED -> NjVerdictKind.WARN
            NjStatus.INACTIVE -> NjVerdictKind.NONE
        }
    val icon =
        if (status == NjStatus.PROTECTED) {
            NjIcons.Shield
        } else if (status == NjStatus.DEGRADED) {
            NjIcons.Diamond
        } else {
            NjIcons.Warning
        }
    val secondary = body?.takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) }
    NjCard(modifier = modifier, onClick = onClick, padding = NjSpacing.cardPadding) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NjSeverityBadge(kind = kind, icon = icon)
            Spacer(Modifier.width(NjSpacing.rowGap))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NjSpacing.xs)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = roles.tx,
                    modifier = Modifier.semantics { heading() },
                )
                if (secondary != null) {
                    Text(
                        secondary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = roles.mu,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(NjSpacing.rowGap))
            NjPrimaryButton(text = actionLabel, onClick = onAction, modifier = Modifier.fillMaxWidth())
        }
        extra?.invoke(this)
    }
}

/**
 * Empty or "nothing here" state for a whole screen: the bird artwork (or a custom [icon]), [title], [body] and one
 * button. For an empty block inside a screen use the one-line [NjEmptyLine]. Give the button
 * with [actionLabel] and [onAction], or pass a custom [action] composable. Always give the user a next step in the
 * button or in [body]. [spoken] is a longer explanation that only the screen reader gets: it is not drawn, so the
 * screen keeps short labels.
 */
@Suppress("ComposableLambdaParameterNaming") // An optional action slot, not the main content. Callers pass it by name.
@Composable
fun NjEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    spoken: String? = null,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(NjSpacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        if (icon == null) {
            NjBird(modifier = Modifier.width(NjBirdWidth))
        } else {
            Icon(
                icon,
                contentDescription = null,
                tint = NjTheme.roles.tx3,
                modifier = Modifier.size(40.dp),
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = NjTheme.roles.tx,
            textAlign = TextAlign.Center,
            modifier =
                Modifier.semantics {
                    heading()
                    if (spoken != null) contentDescription = "$title. $spoken"
                },
        )
        if (body != null) {
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = NjTheme.roles.mu,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            action()
        } else if (actionLabel != null && onAction != null) {
            NjTonalButton(text = actionLabel, onClick = onAction)
        }
    }
}

/**
 * The width of the app window. In split screen this is the width of the part that the app has, so a layout that
 * compares it with a limit also adapts there.
 */
@Composable
fun windowWidth(): Dp =
    with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width
            .toDp()
    }
