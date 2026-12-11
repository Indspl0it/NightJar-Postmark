package dev.nightjar.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.core.view.WindowCompat
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.domain.text.MapStrings
import dev.nightjar.app.ui.text.LocalStrings

/**
 * The Material colour scheme for a set of roles. The Material surface roles map to the Nightjar roles: `surface` = `bg`,
 * the containers = `s1` `s2` `s3`, `onSurface` = `tx`, `onSurfaceVariant` = `mu` and `primary` = `acc`. The accent may
 * come from the wallpaper (Monet); everything else is fixed.
 *
 * The error roles are neutral on purpose (`error` = `tx`, `errorContainer` = `s3`): a Material error state cannot paint
 * red, because red is kept for the few severity marks of the colour budget. No role adds an elevation tint
 * (`surfaceTint` = `bg`). The fixed roles are set too, or they would keep the Material baseline purple.
 */
internal fun njColorScheme(roles: NjRoles): ColorScheme {
    val base = if (roles.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = roles.acc,
        onPrimary = roles.onAcc,
        primaryContainer = roles.accContainer,
        onPrimaryContainer = roles.acc,
        inversePrimary = roles.accContainer,
        secondary = roles.acc,
        onSecondary = roles.onAcc,
        secondaryContainer = roles.accContainer,
        onSecondaryContainer = roles.acc,
        tertiary = roles.mu,
        onTertiary = roles.bg,
        tertiaryContainer = roles.s3,
        onTertiaryContainer = roles.tx,
        background = roles.bg,
        onBackground = roles.tx,
        surface = roles.bg,
        onSurface = roles.tx,
        surfaceVariant = roles.s3,
        onSurfaceVariant = roles.mu,
        surfaceTint = roles.bg,
        inverseSurface = roles.tx,
        inverseOnSurface = roles.bg,
        error = roles.tx,
        onError = roles.bg,
        errorContainer = roles.s3,
        onErrorContainer = roles.tx,
        outline = roles.tx4,
        outlineVariant = roles.line,
        scrim = roles.scrim,
        surfaceBright = if (roles.isDark) roles.s4 else roles.bg,
        surfaceDim = if (roles.isDark) roles.bg else roles.s3,
        surfaceContainerLowest = roles.bg,
        surfaceContainerLow = roles.s1,
        surfaceContainer = roles.s1,
        surfaceContainerHigh = roles.s2,
        surfaceContainerHighest = roles.s3,
        primaryFixed = roles.acc,
        primaryFixedDim = roles.accContainer,
        onPrimaryFixed = roles.onAcc,
        onPrimaryFixedVariant = roles.tx,
        secondaryFixed = roles.acc,
        secondaryFixedDim = roles.accContainer,
        onSecondaryFixed = roles.onAcc,
        onSecondaryFixedVariant = roles.tx,
        tertiaryFixed = roles.mu,
        tertiaryFixedDim = roles.s3,
        onTertiaryFixed = roles.bg,
        onTertiaryFixedVariant = roles.tx,
    )
}

/**
 * The Material shape scale, mapped to [NjShape]: extra small = field (14 dp), small = list tile (16 dp), medium = code
 * box (18 dp), large = tile (22 dp), extra large = large container (28 dp; sheets and dialogs).
 */
val NightjarShapes: Shapes =
    Shapes(
        extraSmall = NjShape.field,
        small = NjShape.listTile,
        medium = NjShape.codeBox,
        large = NjShape.tile,
        extraLarge = NjShape.largeContainer,
    )

/**
 * The Material type scale, built from [NjType]. Weights are 400 and 500 only, every style has tabular numerals and no
 * label is smaller than 13 sp. Large title = `displaySmall`, large number = `displayMedium` and `headlineMedium`, header
 * card title = `headlineSmall`, sheet and state title = `titleLarge`, card and row title = `titleMedium`, section label =
 * `titleSmall`, body = `bodyMedium`, sub-line = `bodySmall`, button = `labelLarge`, tag = `labelMedium`. `labelSmall` is
 * monospace, for hex, codes and raw data.
 */
val NightjarTypography: Typography =
    Typography().let { base ->
        base.copy(
            displayLarge = NjType.bigNumber,
            displayMedium = NjType.bigNumber,
            // The glyphs are centred in the line box (no extra top or bottom space), so the title centre matches the
            // icon centre in the title row.
            displaySmall =
                NjType.headline.copy(
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                ),
            headlineLarge = NjType.headline,
            headlineMedium = NjType.headline,
            headlineSmall = NjType.heroTitle,
            titleLarge = NjType.sheetTitle,
            titleMedium = NjType.cardTitle,
            titleSmall = NjType.section,
            bodyLarge = NjType.bodyLarge,
            bodyMedium = NjType.body,
            bodySmall = NjType.sub,
            labelLarge = NjType.button,
            labelMedium = NjType.tag,
            labelSmall = NjType.mono,
        )
    }

/**
 * True when animations may run, that is when the system animator duration scale is not 0 ("Remove animations").
 * [rememberNjMotion] has the full motion values and follows a change of the setting.
 */
@Composable
fun rememberAnimationsEnabled(): Boolean = rememberNjMotion().enabled

/**
 * The app theme.
 *
 * [themeMode] and [dynamicColor] come from the settings store, so switching a theme recomposes without a restart.
 * [accent] is the colour theme. With [dynamicColor] on (Monet) the accent comes from the wallpaper. The severity colours
 * are the same in every theme and never follow the accent or the wallpaper. [ThemeMode.BLACK] and [trueBlack] (dark
 * theme only) give the true-black surfaces. [motionPrefs] are the motion settings of the user.
 */
@Composable
fun NightjarTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    accent: NjAccent = NjAccent.NIGHT_BLUE,
    trueBlack: Boolean = false,
    motionPrefs: NjMotionPrefs = NjMotionPrefs(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark =
        when (themeMode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.LIGHT -> false
            ThemeMode.DARK, ThemeMode.BLACK -> true
        }
    val mode =
        when {
            themeMode == ThemeMode.BLACK || (trueBlack && dark) -> NjSurfaceMode.BLACK
            dark -> NjSurfaceMode.DARK
            else -> NjSurfaceMode.LIGHT
        }
    // The wallpaper scheme reads system resources, so it is built again only when one of its inputs changes.
    val accentColor =
        remember(context, dark, dynamicColor, accent) {
            if (dynamicColor) {
                (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
            } else {
                accent.color(dark)
            }
        }
    val roles = remember(mode, accentColor) { njRoles(mode, accentColor) }
    val scheme = remember(roles) { njColorScheme(roles) }
    val view = LocalView.current
    if (!view.isInEditMode) {
        // `uiMode` is in the activity's configChanges, so a system theme flip does not recreate the activity and
        // enableEdgeToEdge() never re-evaluates. The bars follow the in-app theme, not the system one.
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(
        LocalNjRoles provides roles,
        LocalNjMotionPrefs provides motionPrefs,
        LocalNjColors provides remember(roles) { njColors(roles) },
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = NightjarShapes,
            typography = NightjarTypography,
        ) {
            NjOverscrollGate(motionPrefs, content)
        }
    }
}

/**
 * "Bounce at list end" for every list of the app (note, redesign 7.4). When the setting is off, "Reduce motion" is
 * on or the system animations are off, no list shows an overscroll effect ([NjMotion.bounceAllowed]; [rememberNjMotion]
 * reads "Reduce motion" from [LocalNjMotionPrefs], which the caller provides). A preview always shows the effect. A
 * screen needs no gate of its own.
 */
@Composable
private fun NjOverscrollGate(
    motionPrefs: NjMotionPrefs,
    content: @Composable () -> Unit,
) {
    val motion = if (LocalInspectionMode.current) NjMotion.Full else rememberNjMotion()
    val bounce = motion.bounceAllowed(motionPrefs.bounce)
    CompositionLocalProvider(
        LocalOverscrollFactory provides (if (bounce) LocalOverscrollFactory.current else null),
        content = content,
    )
}

/**
 * [NightjarTheme] plus the English template strings, for `@Preview`s and screenshot tests.
 *
 * [LocalStrings] deliberately has no default — a release build must never fall back to the English templates instead of
 * `res/values-<qualifier>/strings.xml` — and a preview has no activity behind it, so previews wrap their content in this instead
 * of calling [NightjarTheme] directly.
 */
@Composable
fun PreviewTheme(
    themeMode: ThemeMode,
    dynamicColor: Boolean = false,
    accent: NjAccent = NjAccent.NIGHT_BLUE,
    content: @Composable () -> Unit,
) {
    NightjarTheme(themeMode = themeMode, dynamicColor = dynamicColor, accent = accent) {
        CompositionLocalProvider(LocalStrings provides MapStrings(), content = content)
    }
}

/** The activity behind a composition's view context, or null in a preview/embedded context. */
internal tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
