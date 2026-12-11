package dev.nightjar.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.components.NjChoiceRow
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjSegmented
import dev.nightjar.app.ui.components.njSwitchColors
import dev.nightjar.app.ui.components.windowWidth
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType

// The rows of the Settings home: a line icon, a label of three words or less, the value at the end and a chevron or
// a switch. A row has no sentence under its label. The value says the state.

/** Above this font scale the value of a row goes under its label, so no text is cut. */
private const val STACK_FONT_SCALE = 1.3f

/** Below this width (dp) a label and a value do not fit side by side. */
private const val NARROW_WIDTH_DP = 360

/** True when the font is large or the phone is small: the value of a row then goes under its label. */
@Composable
internal fun settingsValuesStacked(): Boolean =
    LocalDensity.current.fontScale > STACK_FONT_SCALE || windowWidth() < NARROW_WIDTH_DP.dp

/** The text a screen reader says for a row: the label, the value and the [note], each when present. */
@Composable
private fun rowDescription(
    title: String,
    value: String?,
    note: String?,
): String {
    var text = title
    if (value != null) text = stringResource(R.string.v2set_a11y_two, text, value)
    if (note != null) text = stringResource(R.string.v2set_a11y_two, text, note)
    return text
}

/** The frame of a row: the icon, the label with the value under it when the font is large, then [content]. */
@Composable
private fun SettingsRowFrame(
    title: String,
    icon: ImageVector?,
    value: String?,
    mono: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val roles = NjTheme.roles
    val stacked = settingsValuesStacked()
    val valueStyle = if (mono) NjType.mono else MaterialTheme.typography.bodyMedium
    Row(
        modifier = modifier.heightIn(min = 56.dp).padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = roles.mu, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(NjSpacing.rowGap))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = roles.tx)
            if (stacked && value != null) Text(text = value, style = valueStyle, color = roles.mu)
        }
        if (!stacked && value != null) {
            Spacer(Modifier.width(NjSpacing.s))
            Text(
                text = value,
                style = valueStyle,
                color = roles.mu,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
        }
        content()
    }
}

/**
 * A row that opens a screen, a picker or a dialog: [icon], [title], [value] at the end and a chevron. With no
 * [onClick] the row only shows its value. [note] is a sentence for a screen reader only.
 */
@Composable
internal fun SettingsNavRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    value: String? = null,
    mono: Boolean = false,
    note: String? = null,
) {
    val description = rowDescription(title, value, note)
    val base = modifier.fillMaxWidth()
    val clickable = if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base
    SettingsRowFrame(
        title = title,
        icon = icon,
        value = value,
        mono = mono,
        modifier = if (note != null) clickable.clearAndSetSemantics { contentDescription = description } else clickable,
    ) {
        if (onClick != null) {
            Spacer(Modifier.width(NjSpacing.xs))
            Icon(NjIcons.Chevron, contentDescription = null, tint = NjTheme.roles.tx3, modifier = Modifier.size(20.dp))
        }
    }
}

/** A row with a switch: the whole row toggles. [note] is a sentence for a screen reader only. */
@Composable
internal fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    value: String? = null,
    enabled: Boolean = true,
    note: String? = null,
) {
    val description = rowDescription(title, value, note)
    val toggle =
        modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
    SettingsRowFrame(
        title = title,
        icon = icon,
        value = value,
        mono = false,
        modifier = if (note != null) toggle.clearAndSetSemantics { contentDescription = description } else toggle,
    ) {
        Spacer(Modifier.width(NjSpacing.sm))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = njSwitchColors())
    }
}

/**
 * The theme as a three-way choice in the row itself: Dark, Light or System. With a large font the three choices are
 * a list of radio rows, so no word is broken. The same on a small phone.
 */
@Composable
internal fun SettingsThemeRow(
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options =
        listOf(
            NjOption(ThemeMode.DARK, stringResource(R.string.theme_dark)),
            NjOption(ThemeMode.LIGHT, stringResource(R.string.theme_light)),
            NjOption(ThemeMode.SYSTEM, stringResource(R.string.theme_system)),
        )
    val selected = pickerThemeMode(theme)
    Column(modifier.fillMaxWidth()) {
        SettingsRowFrame(
            title = stringResource(R.string.v2set_row_theme),
            icon = NjIcons.Appearance,
            value = null,
            mono = false,
            modifier = Modifier.fillMaxWidth(),
        ) {}
        if (settingsValuesStacked()) {
            options.forEach { option ->
                NjChoiceRow(title = option.label, selected = option.value == selected, onSelect = { onTheme(option.value) })
            }
        } else {
            NjSegmented(
                options = options,
                selected = selected,
                onSelect = onTheme,
                modifier = Modifier.padding(start = NjSpacing.m, end = NjSpacing.m, bottom = NjSpacing.m),
            )
        }
    }
}
