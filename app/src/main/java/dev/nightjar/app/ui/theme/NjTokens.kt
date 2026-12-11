package dev.nightjar.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.nightjar.contract.Severity

/**
 * Nightjar design tokens. Everything a screen needs besides the Material colour scheme lives here: spacing, shapes,
 * sizes and the colour roles. Screens must not hard-code any of these values.
 *
 * The look is tonal: filled surfaces `bg` < `s1` < `s2` < `s3` < `s4`, no outlines and no shadows.
 */
object NjSpacing {
    /** 4 dp: icon-to-text gaps. */
    val xs = 4.dp

    /** 8 dp: gaps inside a component. */
    val s = 8.dp

    /** 12 dp: gap between an icon and its text block, and between small blocks. */
    val sm = 12.dp

    /** 16 dp: screen gutter and the gap between cards. */
    val m = 16.dp

    /** 24 dp: gap between sections. */
    val l = 24.dp

    /** 14 dp: gap between the parts of a row or a header card. */
    val rowGap = 14.dp

    /** 18 dp: inner padding of a card. */
    val cardPadding = 18.dp

    /** 20 dp: gap between the blocks of a screen. */
    val screenGap = 20.dp

    /** 16 dp: space at the start and end of a screen. */
    val screenSide = 16.dp

    /** 2 dp: gap between the items of a grouped list and between segments. */
    val groupGap = 2.dp
}

/**
 * Shape tokens. Cards 26 dp, sheets 28 dp at the top, grouped lists 26 dp outside and 6 dp inside, tiles 22 dp, small
 * containers 16 dp, fields 14 dp. Tags, chips, buttons and pills are fully round.
 */
object NjShape {
    val card = RoundedCornerShape(26.dp)
    val group = RoundedCornerShape(26.dp)
    val iconSquare = RoundedCornerShape(12.dp)

    /**
     * 16 dp: a chip up to 32 dp high is fully round with it, and a taller box (a banner, a segment) keeps a sane
     * corner. New chips and tags use [pill].
     */
    val chip = RoundedCornerShape(16.dp)
    val field = RoundedCornerShape(14.dp)
    val pill = RoundedCornerShape(percent = 50)

    val largeContainer = RoundedCornerShape(28.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val tile = RoundedCornerShape(22.dp)
    val listTile = RoundedCornerShape(16.dp)
    val codeBox = RoundedCornerShape(18.dp)
    val meterSegment = RoundedCornerShape(3.dp)

    val groupedSingle = RoundedCornerShape(26.dp)
    val groupedFirst = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomEnd = 6.dp, bottomStart = 6.dp)
    val groupedMiddle = RoundedCornerShape(6.dp)
    val groupedLast = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomEnd = 26.dp, bottomStart = 26.dp)

    val segmentSingle = RoundedCornerShape(20.dp)
    val segmentFirst = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    val segmentMiddle = RoundedCornerShape(8.dp)
    val segmentLast = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 20.dp, bottomEnd = 20.dp)

    /** The shape of item [index] of [count] in a grouped list. */
    fun grouped(
        index: Int,
        count: Int,
    ): Shape =
        when {
            count <= 1 -> groupedSingle
            index <= 0 -> groupedFirst
            index >= count - 1 -> groupedLast
            else -> groupedMiddle
        }

    /** The shape of segment [index] of [count] in a segmented control. A selected segment uses [pill]. */
    fun segment(
        index: Int,
        count: Int,
    ): Shape =
        when {
            count <= 1 -> segmentSingle
            index <= 0 -> segmentFirst
            index >= count - 1 -> segmentLast
            else -> segmentMiddle
        }
}

/** Component sizes. Every touch target is 48 dp or more. */
object NjSize {
    val topBar = 56.dp
    val navBar = 80.dp
    val listRowMin = 64.dp
    val leadIcon = 40.dp
    val iconButton = 48.dp
    val touchTarget = 48.dp
    val chip = 32.dp
    val headerBadge = 48.dp
    val headerBadgeIcon = 26.dp
    val sheetHandleWidth = 36.dp
    val sheetHandleHeight = 4.dp
}

/** Alpha of the fill of a header badge: the verdict hue at 16 percent. */
const val NJ_BADGE_TINT_ALPHA: Float = 0.16f

/** Alpha of disabled content (button, switch, field). */
const val NJ_DISABLED_ALPHA: Float = 0.38f

/** Protection state of the app (home hero, banners). */
enum class NjStatus {
    PROTECTED,
    DEGRADED,
    INACTIVE,
    ;

    companion object {
        /** Maps the severity token the protection copy already produces. */
        fun fromSeverity(severity: Severity): NjStatus =
            when (severity) {
                Severity.INFO -> PROTECTED
                Severity.NOTABLE -> DEGRADED
                Severity.SUSPICIOUS -> INACTIVE
                Severity.HIGH -> INACTIVE
            }
    }
}

/** What happened to a message; selects the glyph of chips and highlighted stat tiles. */
enum class NjVerdict {
    HIDDEN,
    SUSPICIOUS,
    QUARANTINED,
    INFO,
    ;

    companion object {
        fun fromSeverity(severity: Severity): NjVerdict =
            when (severity) {
                Severity.INFO -> INFO
                Severity.NOTABLE -> HIDDEN
                Severity.SUSPICIOUS -> SUSPICIOUS
                Severity.HIGH -> SUSPICIOUS
            }
    }
}

/**
 * A colour triple: a neutral tonal [container], the [content] drawn on it and an [accent] for the one glyph that may
 * carry the meaning. The container and the content never carry a severity colour.
 */
@Immutable
data class NjTone(
    val container: Color,
    val content: Color,
    val accent: Color,
)

/** Semantic tones, fixed across themes and independent of dynamic colour so meaning never changes with wallpaper. */
@Immutable
data class NjColors(
    val secure: NjTone,
    val degraded: NjTone,
    val inactive: NjTone,
    val hidden: NjTone,
    val suspicious: NjTone,
    val quarantined: NjTone,
    val info: NjTone,
) {
    fun of(status: NjStatus): NjTone =
        when (status) {
            NjStatus.PROTECTED -> secure
            NjStatus.DEGRADED -> degraded
            NjStatus.INACTIVE -> inactive
        }

    fun of(verdict: NjVerdict): NjTone =
        when (verdict) {
            NjVerdict.HIDDEN -> hidden
            NjVerdict.SUSPICIOUS -> suspicious
            NjVerdict.QUARANTINED -> quarantined
            NjVerdict.INFO -> info
        }
}

/** The colour themes. Each one has a dark and a light accent. Monet replaces the accent only. */
enum class NjAccent(
    val wire: String,
    val dark: Color,
    val light: Color,
) {
    NIGHT_BLUE("night_blue", Color(0xFFA6C8FF), Color(0xFF415F91)),
    MOSS("moss", Color(0xFF7ED6A7), Color(0xFF1F7A4D)),
    EMBER("ember", Color(0xFFFFB17A), Color(0xFFB4500A)),
    ORCHID("orchid", Color(0xFFD4A5FF), Color(0xFF7B3FC4)),
    MONO("mono", Color(0xFFC9CED6), Color(0xFF3B4250)),
    ;

    fun color(dark: Boolean): Color = if (dark) this.dark else light

    companion object {
        fun from(wire: String?): NjAccent = entries.firstOrNull { it.wire == wire } ?: NIGHT_BLUE
    }
}

/** How dark the surfaces are. [BLACK] is the true-black option: `bg` #000000 (AMOLED). */
enum class NjSurfaceMode { LIGHT, DARK, BLACK }

/**
 * The colour roles. Surfaces `bg` `s1` `s2` `s3` `s4`, the faint divider `line`, text `tx` (main), `mu` (secondary),
 * `tx3` (sub-lines, asides, chevrons) and `tx4` (chart ticks, handles), the accent `acc` with `onAcc` and
 * `accContainer`, and the severity colours. Screens read these through [NjTheme.roles].
 *
 * Colour budget: `amb`, `sus` and `hi` may colour only a header badge, the glyph of a verdict tag, the leading glyph of a
 * list row and the marks of one chart per screen. They never colour text, a fill, a button, a banner or a border. `ok`
 * appears only in the same verdict marks. The kit components in `ui/components` apply this rule; prefer them to a direct
 * read of these four roles.
 */
@Immutable
data class NjRoles(
    val mode: NjSurfaceMode,
    val bg: Color,
    val s1: Color,
    val s2: Color,
    val s3: Color,
    val line: Color,
    val tx: Color,
    val mu: Color,
    val acc: Color,
    val amb: Color,
    val sus: Color,
    val hi: Color,
    val ok: Color,
    val glass: Color,
    val s4: Color,
    val tx3: Color,
    val tx4: Color,
    val onAcc: Color,
    val accContainer: Color,
    val okContainer: Color,
    val scrim: Color,
) {
    val isDark: Boolean get() = mode != NjSurfaceMode.LIGHT

    /** Switch thumb when off, and the "none" glyph. */
    val controlOff: Color get() = if (isDark) tx3 else tx4

    /** Chart bars inside the usual range. */
    val chartNeutral: Color get() = if (isDark) tx3 else tx4

    /** Incident marks in the one chart of a screen that may carry them. */
    val chartMark: Color get() = hi
}

private const val LINE_ALPHA = 0.10f
private const val ACC_CONTAINER_MIX = 0.20f
private const val ACC_CONTAINER_MIX_LIGHT = 0.10f
private const val ON_ACC_MIX = 0.22f
private const val OK_CONTAINER_MIX = 0.16f
private const val DARK_SCRIM_ALPHA = 0.55f
private const val LIGHT_SCRIM_ALPHA = 0.40f

/** The fixed surface and text colours of one mode. */
private class NjSurfaces(
    val bg: Color,
    val s1: Color,
    val s2: Color,
    val s3: Color,
    val s4: Color,
    val tx: Color,
    val mu: Color,
    val tx3: Color,
    val tx4: Color,
)

private val DarkSurfaces =
    NjSurfaces(
        bg = Color(0xFF111318),
        s1 = Color(0xFF191C21),
        s2 = Color(0xFF1E2228),
        s3 = Color(0xFF272B32),
        s4 = Color(0xFF31363E),
        tx = Color(0xFFE2E6EE),
        mu = Color(0xFFAEB4BF),
        tx3 = Color(0xFF808794),
        tx4 = Color(0xFF59606B),
    )

// True black keeps the same tonal steps above a #000000 page, so cards still read as raised without an outline.
private val BlackSurfaces =
    NjSurfaces(
        bg = Color(0xFF000000),
        s1 = Color(0xFF101216),
        s2 = Color(0xFF171A1F),
        s3 = Color(0xFF20242A),
        s4 = Color(0xFF2A2F36),
        tx = Color(0xFFE2E6EE),
        mu = Color(0xFFAEB4BF),
        tx3 = Color(0xFF808794),
        tx4 = Color(0xFF59606B),
    )

private val LightSurfaces =
    NjSurfaces(
        bg = Color(0xFFF9F9FF),
        s1 = Color(0xFFF3F3F9),
        s2 = Color(0xFFECEDF4),
        s3 = Color(0xFFE2E4EC),
        s4 = Color(0xFFD8DBE4),
        tx = Color(0xFF191C21),
        mu = Color(0xFF44474E),
        tx3 = Color(0xFF585D69),
        tx4 = Color(0xFF757A86),
    )

/** Builds the roles for a surface mode and an accent colour. The status colours do not depend on the accent. */
fun njRoles(
    mode: NjSurfaceMode,
    acc: Color,
): NjRoles {
    val light = mode == NjSurfaceMode.LIGHT
    val status = if (light) NjStatusColors.Light else NjStatusColors.Dark
    val surfaces =
        when (mode) {
            NjSurfaceMode.LIGHT -> LightSurfaces
            NjSurfaceMode.DARK -> DarkSurfaces
            NjSurfaceMode.BLACK -> BlackSurfaces
        }
    return NjRoles(
        mode = mode,
        bg = surfaces.bg,
        s1 = surfaces.s1,
        s2 = surfaces.s2,
        s3 = surfaces.s3,
        // The divider is the text colour at 10 percent, mixed into the card colour. It is opaque, so a caller that
        // changes its alpha gets a fainter line and never a stronger one.
        line = lerp(surfaces.s1, surfaces.tx, LINE_ALPHA),
        tx = surfaces.tx,
        mu = surfaces.mu,
        acc = acc,
        amb = status.amb,
        sus = status.sus,
        hi = status.hi,
        ok = status.ok,
        // The floating bar is solid and one tonal step above a card, so it stays apart from cards that scroll under
        // it without a shadow or an outline.
        glass = surfaces.s3,
        s4 = surfaces.s4,
        tx3 = surfaces.tx3,
        tx4 = surfaces.tx4,
        onAcc = if (light) Color.White else lerp(Color.Black, acc, ON_ACC_MIX),
        // Less accent in the light container: the accent text on it keeps more contrast.
        accContainer = lerp(surfaces.s1, acc, if (light) ACC_CONTAINER_MIX_LIGHT else ACC_CONTAINER_MIX),
        okContainer = lerp(surfaces.s1, status.ok, OK_CONTAINER_MIX),
        scrim = Color.Black.copy(alpha = if (light) LIGHT_SCRIM_ALPHA else DARK_SCRIM_ALPHA),
    )
}

/** A tone with a neutral tag fill. Only [accent] may be a severity colour, and only a glyph uses it. */
private fun NjRoles.tone(accent: Color): NjTone = NjTone(container = s3, content = tx, accent = accent)

/**
 * The semantic tones, mapped to the roles: secure = `ok`, degraded = `amb`, suspicious = `sus`. Inactive, on hold
 * and info are neutral, and hidden uses the accent: an outcome of a message is an action state, not a severity.
 */
internal fun njColors(roles: NjRoles): NjColors =
    NjColors(
        secure = roles.tone(roles.ok),
        degraded = roles.tone(roles.amb),
        inactive = roles.tone(roles.tx),
        hidden = roles.tone(roles.acc),
        suspicious = roles.tone(roles.sus),
        quarantined = roles.tone(roles.tx),
        info = roles.tone(roles.mu),
    )

internal val NjLightRoles = njRoles(NjSurfaceMode.LIGHT, NjAccent.NIGHT_BLUE.light)
internal val NjLightColors = njColors(NjLightRoles)

/** The colour roles for the current theme. */
val LocalNjRoles = staticCompositionLocalOf { NjLightRoles }

/** The semantic colours for the current theme. Read through [NjTheme.colors]. */
val LocalNjColors = staticCompositionLocalOf { NjLightColors }

/** Entry point for reading tokens inside a composition: `NjTheme.colors.of(NjStatus.PROTECTED)`. */
object NjTheme {
    val colors: NjColors
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalNjColors.current

    val roles: NjRoles
        @androidx.compose.runtime.Composable
        @androidx.compose.runtime.ReadOnlyComposable
        get() = LocalNjRoles.current
}
