package dev.nightjar.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme

/** Tonal 40 dp circle (`s3`) holding a row's leading [icon]. */
@Composable
private fun RowIcon(
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(NjShape.pill)
            .background(NjTheme.roles.s3),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun RowText(
    title: String,
    supporting: String?,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = color)
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The standard list row: optional leading icon (or custom [leading] slot), [title], optional [supporting] line, and on
 * the right a [trailingValue], a custom [trailing] slot and/or a chevron. Rows with [onClick] are clickable and show the
 * chevron by default. [destructive] does not change the colour: no row is red. Use inside [NjGroup] or [NjGroupedList].
 * A row with a leading mark or a supporting line is 64 dp high or more.
 */
@Composable
fun NjListRow(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leadingIcon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingValue: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = onClick != null,
    destructive: Boolean = false,
) {
    val titleColor = MaterialTheme.colorScheme.onSurface
    val tall = supporting != null || leading != null || leadingIcon != null
    val base = modifier.fillMaxWidth()
    Row(
        modifier =
            (if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base)
                .heightIn(min = if (tall) NjSize.listRowMin else 56.dp)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(NjSpacing.rowGap))
        } else if (leadingIcon != null) {
            RowIcon(leadingIcon, if (destructive) NjTheme.roles.tx else NjTheme.roles.mu)
            Spacer(Modifier.width(NjSpacing.rowGap))
        }
        RowText(title, supporting, titleColor, Modifier.weight(1f))
        if (trailingValue != null) {
            Spacer(Modifier.width(NjSpacing.s))
            Text(
                trailingValue,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 140.dp),
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(NjSpacing.s))
            trailing()
        }
        if (showChevron) {
            Spacer(Modifier.width(NjSpacing.xs))
            Icon(
                NjIcons.Chevron,
                contentDescription = null,
                tint = NjTheme.roles.tx3,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** A row with a [Switch]; the whole row toggles. */
@Composable
fun NjSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leadingIcon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .heightIn(min = 56.dp)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            RowIcon(leadingIcon, NjTheme.roles.mu)
            Spacer(Modifier.width(NjSpacing.rowGap))
        }
        RowText(title, supporting, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        Spacer(Modifier.width(NjSpacing.m))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = njSwitchColors())
    }
}

/** A single-choice row with a radio button, for pickers inside sheets and dialogs. */
@Composable
fun NjChoiceRow(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    // A disabled row cannot be selected, TalkBack reads it as disabled, and its title uses the disabled alpha.
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 52.dp)
                .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(NjSpacing.m))
        val titleColor = MaterialTheme.colorScheme.onSurface
        RowText(title, supporting, if (enabled) titleColor else titleColor.copy(alpha = DISABLED_CONTENT_ALPHA), Modifier.weight(1f))
    }
}

/** The Material 3 alpha for disabled content. */
private const val DISABLED_CONTENT_ALPHA = 0.38f
