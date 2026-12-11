package dev.nightjar.app.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.Settings
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.NjSegmented
import dev.nightjar.app.ui.components.NjSwitchRow
import dev.nightjar.app.ui.theme.NjAccent
import dev.nightjar.app.ui.theme.NjRoles
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjSurfaceMode
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.app.ui.theme.njRoles

/**
 * What the groups Theme and Colour of the Appearance screen can change. One lambda per setting, so the screen has no
 * ViewModel type in it.
 */
internal class AppearanceColourActions(
    val onTheme: (ThemeMode) -> Unit,
    val onAccent: (NjAccent) -> Unit,
    val onDynamicColor: (Boolean) -> Unit,
    val onTrueBlack: (Boolean) -> Unit,
)

/** What the groups Surfaces and Motion of the Appearance screen can change. One lambda per setting. */
internal class AppearanceMotionActions(
    val onFloatingBar: (Boolean) -> Unit,
    val onListAnimations: (Boolean) -> Unit,
    val onListBounce: (Boolean) -> Unit,
    val onReduceMotion: (Boolean) -> Unit,
    val onHaptics: (Boolean) -> Unit,
)

/** The theme mode the picker shows. An old [ThemeMode.BLACK] shows as Dark: true black is its own switch. */
internal fun pickerThemeMode(theme: ThemeMode): ThemeMode = if (theme == ThemeMode.BLACK) ThemeMode.DARK else theme

/** True when the surfaces in the preview are dark, for the chosen [theme] and the system setting [systemDark]. */
internal fun previewDark(
    theme: ThemeMode,
    systemDark: Boolean,
): Boolean =
    when (theme) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.BLACK -> true
    }

/** The surface mode of the preview: black only in a dark theme. */
internal fun previewSurfaceMode(
    settings: Settings,
    systemDark: Boolean,
): NjSurfaceMode =
    when {
        !previewDark(settings.theme, systemDark) -> NjSurfaceMode.LIGHT
        settings.effectiveTrueBlack -> NjSurfaceMode.BLACK
        else -> NjSurfaceMode.DARK
    }

/**
 * Appearance: the live preview card, then the groups Theme, Colour, Surfaces and Motion as grouped rows. Each row has
 * its value or one line that says what it does. Each change goes to the settings store. `MainActivity` collects the
 * store, so the whole app follows at once.
 *
 * [hapticsAvailable] is false on a phone with no vibration motor: the Haptic feedback row then says so and its switch
 * does not move. That state is a fact of the phone, not a fault, so it has no action.
 */
@Composable
internal fun AppearanceContent(
    settings: Settings,
    colour: AppearanceColourActions,
    motion: AppearanceMotionActions,
    hapticsAvailable: Boolean = true,
) {
    AppearancePreview(settings)
    ThemeSection(settings, colour)
    ColourSection(settings, colour)
    SurfacesSection(settings, motion)
    MotionSection(settings, motion, hapticsAvailable)
}

/** A noun header and one group of rows under it. */
@Composable
private fun AppearanceSection(
    @StringRes title: Int,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(stringResource(title))
        NjGroup(content = content)
    }
}

@StringRes
private fun themeName(theme: ThemeMode): Int =
    when (pickerThemeMode(theme)) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK, ThemeMode.BLACK -> R.string.theme_dark
    }

/** Theme: the row with the current mode, the three-way picker under it, then True black. */
@Composable
private fun ThemeSection(
    settings: Settings,
    colour: AppearanceColourActions,
) {
    AppearanceSection(R.string.nj_set_appearance_section_theme) {
        NjListRow(
            title = stringResource(R.string.settings_ui_theme),
            supporting = stringResource(R.string.nj_pages_theme_sub),
            trailingValue = stringResource(themeName(settings.theme)),
        )
        NjSegmented(
            options =
                listOf(
                    NjOption(ThemeMode.SYSTEM, stringResource(R.string.theme_system)),
                    NjOption(ThemeMode.LIGHT, stringResource(R.string.theme_light)),
                    NjOption(ThemeMode.DARK, stringResource(R.string.theme_dark)),
                ),
            selected = pickerThemeMode(settings.theme),
            onSelect = colour.onTheme,
            modifier = Modifier.padding(start = NjSpacing.m, end = NjSpacing.m, bottom = NjSpacing.m),
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.nj_set_appearance_true_black),
            supporting = stringResource(R.string.nj_set_appearance_true_black_sub),
            checked = settings.effectiveTrueBlack,
            onCheckedChange = colour.onTrueBlack,
        )
    }
}

/**
 * Colour: the row with the colour in use as a live swatch, the five colour themes under it, then Wallpaper colours.
 * With wallpaper colours on, the colour themes are dimmed and the row says that the wallpaper gives the colour.
 */
@Composable
private fun ColourSection(
    settings: Settings,
    colour: AppearanceColourActions,
) {
    val dark = previewDark(settings.theme, isSystemInDarkTheme())
    // With wallpaper colours on, the real accent is the accent of the live theme.
    val liveAccent = if (settings.dynamicColor) NjTheme.roles.acc else settings.accent.color(dark)
    AppearanceSection(R.string.nj_set_appearance_section_colour) {
        NjListRow(
            title = stringResource(R.string.nj_set_appearance_colour),
            supporting =
                stringResource(
                    if (settings.dynamicColor) R.string.nj_pages_accent_sub_wallpaper else R.string.nj_pages_accent_sub,
                ),
            leading = { Box(Modifier.size(NjSize.leadIcon).clip(CircleShape).background(liveAccent)) },
            trailingValue =
                stringResource(
                    if (settings.dynamicColor) R.string.nj_set_appearance_wallpaper else accentName(settings.accent),
                ),
        )
        AccentPicker(
            selected = settings.accent,
            enabled = !settings.dynamicColor,
            dark = dark,
            onSelect = colour.onAccent,
            modifier = Modifier.padding(start = NjSpacing.m, end = NjSpacing.m, bottom = NjSpacing.m),
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.nj_set_appearance_wallpaper),
            supporting = stringResource(R.string.nj_set_appearance_wallpaper_sub),
            checked = settings.dynamicColor,
            onCheckedChange = colour.onDynamicColor,
        )
    }
}

@Composable
private fun SurfacesSection(
    settings: Settings,
    motion: AppearanceMotionActions,
) {
    AppearanceSection(R.string.nj_set_appearance_section_surfaces) {
        NjSwitchRow(
            title = stringResource(R.string.nj_set_appearance_floating_bar),
            supporting = stringResource(R.string.nj_set_appearance_floating_bar_sub),
            checked = settings.floatingBar,
            onCheckedChange = motion.onFloatingBar,
        )
    }
}

/** Motion: Reduce motion turns the two list switches off-limits; a phone with no vibration motor does the same for haptics. */
@Composable
private fun MotionSection(
    settings: Settings,
    motion: AppearanceMotionActions,
    hapticsAvailable: Boolean,
) {
    AppearanceSection(R.string.nj_set_appearance_section_motion) {
        NjSwitchRow(
            title = stringResource(R.string.nj_set_appearance_list_animations),
            supporting = stringResource(R.string.nj_set_appearance_list_animations_sub),
            checked = settings.listAnimations,
            onCheckedChange = motion.onListAnimations,
            enabled = !settings.reduceMotion,
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.nj_set_appearance_bounce),
            supporting = stringResource(R.string.nj_set_appearance_bounce_sub),
            checked = settings.listBounce,
            onCheckedChange = motion.onListBounce,
            enabled = !settings.reduceMotion,
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.nj_set_appearance_reduce_motion),
            supporting = stringResource(R.string.nj_set_appearance_reduce_motion_sub),
            checked = settings.reduceMotion,
            onCheckedChange = motion.onReduceMotion,
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.nj_set_appearance_haptics),
            supporting =
                stringResource(
                    if (hapticsAvailable) R.string.nj_set_appearance_haptics_sub else R.string.nj_pages_haptics_unavailable,
                ),
            checked = settings.haptics && hapticsAvailable,
            onCheckedChange = motion.onHaptics,
            enabled = hapticsAvailable,
        )
    }
}

@StringRes
internal fun accentName(accent: NjAccent): Int =
    when (accent) {
        NjAccent.NIGHT_BLUE -> R.string.nj_set_accent_night_blue
        NjAccent.MOSS -> R.string.nj_set_accent_moss
        NjAccent.EMBER -> R.string.nj_set_accent_ember
        NjAccent.ORCHID -> R.string.nj_set_accent_orchid
        NjAccent.MONO -> R.string.nj_set_accent_mono
    }

/** One swatch per colour theme. The selected swatch has a ring in its own colour and a label. */
@Composable
private fun AccentPicker(
    selected: NjAccent,
    enabled: Boolean,
    dark: Boolean,
    onSelect: (NjAccent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup().alpha(if (enabled) 1f else DISABLED_ALPHA),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        NjAccent.entries.forEach { accent ->
            val isSelected = accent == selected
            val name = stringResource(accentName(accent))
            val swatch = accent.color(dark)
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(NjShape.chip)
                        .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton) { onSelect(accent) }
                        .padding(vertical = NjSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
            ) {
                AccentSwatch(swatch, isSelected)
                Text(
                    name,
                    style = NjType.sub,
                    color = if (isSelected) NjTheme.roles.tx else NjTheme.roles.mu,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The ring marks the selected colour theme; it is the only border on the screen. */
@Composable
private fun AccentSwatch(
    color: Color,
    selected: Boolean,
) {
    Box(
        modifier = Modifier.size(SWATCH_OUTER).then(if (selected) Modifier.border(2.dp, color, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(if (selected) SWATCH_INNER_SELECTED else SWATCH_OUTER).clip(CircleShape).background(color))
    }
}

/**
 * The live preview card: a status row with the surfaces and the accent of the current settings, so a
 * change shows here before the user leaves the screen.
 */
@Composable
private fun AppearancePreview(settings: Settings) {
    val systemDark = isSystemInDarkTheme()
    val mode = previewSurfaceMode(settings, systemDark)
    val dark = mode != NjSurfaceMode.LIGHT
    // With wallpaper colours on, the real accent is `primary` of the live theme.
    val liveAccent = NjTheme.roles.acc
    val accent = if (settings.dynamicColor) liveAccent else settings.accent.color(dark)
    val roles: NjRoles = remember(mode, accent) { njRoles(mode, accent) }
    // Text on the accent: the dark background in dark modes, white (s1) in the light mode.
    val onAccent = if (dark) roles.bg else roles.s1
    val description = stringResource(R.string.nj_set_appearance_preview_cd)
    NjCard(
        modifier = Modifier.semantics { contentDescription = description },
        container = roles.s1,
    ) {
        Text(
            stringResource(R.string.nj_set_appearance_preview_title),
            style = NjType.sub,
            color = roles.mu,
        )
        Spacer(Modifier.height(NjSpacing.s))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(NjShape.group)
                .background(roles.bg)
                .padding(NjSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
        ) {
            Box(Modifier.size(44.dp).clip(NjShape.iconSquare).background(roles.s2), contentAlignment = Alignment.Center) {
                Icon(NjIcons.Shield, contentDescription = null, tint = roles.acc, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.nj_set_appearance_preview_headline),
                    style = NjType.cardTitle,
                    color = roles.tx,
                )
                Text(
                    stringResource(R.string.nj_set_appearance_preview_sub),
                    style = NjType.sub,
                    color = roles.mu,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                stringResource(R.string.nj_set_appearance_preview_action),
                style = NjType.button,
                color = onAccent,
                modifier = Modifier.clip(NjShape.pill).background(roles.acc).padding(horizontal = NjSpacing.m, vertical = NjSpacing.s),
            )
        }
    }
}

private val SWATCH_OUTER = 50.dp
private val SWATCH_INNER_SELECTED = 40.dp
private const val DISABLED_ALPHA = 0.4f

// ------------------------------------------------------------------ previews

@Composable
private fun AppearancePreviewContent(settings: Settings) {
    Column(
        Modifier.background(NjTheme.roles.bg).padding(NjSpacing.m),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.m),
    ) {
        AppearanceContent(
            settings = settings,
            colour = AppearanceColourActions({}, {}, {}, {}),
            motion = AppearanceMotionActions({}, {}, {}, {}, {}),
        )
    }
}

@Preview(name = "Appearance dark", widthDp = 400)
@Composable
private fun AppearanceDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { AppearancePreviewContent(Settings(theme = ThemeMode.DARK)) }
}

@Preview(name = "Appearance light, wallpaper colours", widthDp = 400)
@Composable
private fun AppearanceLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) {
        AppearancePreviewContent(Settings(theme = ThemeMode.LIGHT, dynamicColor = true))
    }
}
