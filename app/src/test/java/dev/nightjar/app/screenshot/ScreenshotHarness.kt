package dev.nightjar.app.screenshot

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.currentComposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.app.ui.time.LocalNjTime
import dev.nightjar.app.ui.time.NJ_PREVIEW_NOW_MS
import dev.nightjar.app.ui.time.NjTimeSource
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone

/**
 * The fixed "now" of every screenshot: Friday 13 November 2026, 21:14 UTC. [Fixtures] count back from it, and the
 * fake Detail states of the app show the same minute as fixed text. It is the same instant as the fixed time of the
 * app's previews ([NJ_PREVIEW_NOW_MS]); [ScreenshotTestBase] checks that.
 */
val FIXED_NOW: Long = Instant.parse("2026-11-13T21:14:00Z").toEpochMilli()

/**
 * The time that every screenshot composition reads through [LocalNjTime]: [FIXED_NOW] in UTC, and it does not move.
 * A screen that takes "today" and the time zone from [LocalNjTime] draws the same day headers and clock times at any
 * real time and in any time zone of the machine.
 */
val FIXED_TIME: NjTimeSource = NjTimeSource.fixed(FIXED_NOW, ZoneOffset.UTC)

/** The system property that the build sets from the Gradle property of the same name (`-Pnj.shots.all=true`). */
const val SHOTS_ALL_PROPERTY = "nj.shots.all"

/**
 * True when the run draws every variant that a test asks for. False, the default, draws only the four core variants
 * of each state. The build passes `-Pnj.shots.all=true` to the test JVM as the system property
 * [SHOTS_ALL_PROPERTY]; any other value, or no value, is false.
 */
val SHOTS_ALL: Boolean = System.getProperty(SHOTS_ALL_PROPERTY).toBoolean()

/** The folder of the screen images, below the module folder. The contact-sheet script reads it. */
const val SCREENS_DIR = "build/outputs/roborazzi/screens"

private const val PHONE = "w412dp-h915dp-port"
private const val DPI = "xhdpi"

/**
 * One way to draw a state. [size] is the Robolectric width, height and orientation qualifier. The image name ends
 * with [suffix]. [theme] is the theme setting of the app: the test gives it to the app theme, it does not follow the
 * night qualifier. The accent is always the default one and never comes from the wallpaper.
 */
enum class ShotVariant(
    val suffix: String,
    val size: String = PHONE,
    val dpi: String = DPI,
    val theme: ThemeMode = ThemeMode.DARK,
    val fontScale: Float = 1f,
    val rtl: Boolean = false,
) {
    DARK("dark"),
    LIGHT("light", theme = ThemeMode.LIGHT),
    FONT_200("font200", fontScale = 2f),
    RTL("rtl", rtl = true),

    /** A small phone: 320 x 568 dp. */
    SMALL_PHONE("small", size = "w320dp-h568dp-port"),

    /** An unfolded foldable in portrait: 673 x 841 dp (medium width). */
    FOLDABLE("foldable", size = "w673dp-h841dp-port"),

    /** A tablet in landscape: 1280 x 800 dp (expanded width). */
    TABLET("tablet", size = "w1280dp-h800dp-land", dpi = "mdpi"),

    /** The dark theme with true-black surfaces. */
    BLACK("black", theme = ThemeMode.BLACK),
    ;

    /** True for the two dark themes. */
    val dark: Boolean get() = theme != ThemeMode.LIGHT

    /** Robolectric qualifiers in the order that Android requires: locale, size, orientation, night mode, density. */
    val qualifiers: String
        get() = "en-rUS-$size-${if (dark) "night" else "notnight"}-$dpi"

    companion object {
        /** The four variants of every state. */
        val CORE: List<ShotVariant> = listOf(DARK, LIGHT, FONT_200, RTL)

        /** [CORE] and the three other window sizes, for a screen whose layout changes with the width. */
        val ADAPTIVE: List<ShotVariant> = CORE + listOf(SMALL_PHONE, FOLDABLE, TABLET)

        /** Every variant, for the component gallery. */
        val ALL: List<ShotVariant> = ADAPTIVE + BLACK

        /**
         * The variants that this run draws of the [requested] ones.
         *
         * A default run draws the [CORE] variants only: dark, light, font scale 200 % and RTL. With [all]
         * (`-Pnj.shots.all=true`) the run also draws the other variants that the test asks for: the small phone, the
         * foldable, the tablet and the true-black theme. A request that has no core variant is drawn as it is, so no
         * state is ever left without an image.
         */
        fun selected(
            requested: List<ShotVariant>,
            all: Boolean = SHOTS_ALL,
        ): List<ShotVariant> {
            if (all) return requested
            return requested.filter { it in CORE }.ifEmpty { requested }
        }
    }
}

/**
 * The shared base of the screenshot tests. It fixes the SDK, the locale, the time zone and the clock, turns the
 * animations off, and draws one state of one screen in each [ShotVariant]. The image name is
 * `<Screen>_<state>_<variant>.png` in [SCREENS_DIR].
 *
 * The plain `test` task runs these classes without writing images. `./gradlew :app:recordRoborazziDebug` writes them.
 * A default run draws the four core variants of each state. `-Pnj.shots.all=true` adds the small phone, the foldable,
 * the tablet and the true-black theme where a test asks for them ([ShotVariant.selected]).
 *
 * Limits of the fixed clock:
 * - Robolectric sets the Android clock (`SystemClock`, and the time that framework classes read) to [FIXED_NOW]. App
 *   code that calls `System.currentTimeMillis()`, `LocalDate.now()` or another `java.time` call without a `Clock`
 *   argument can read the real time. A fake state must therefore carry its own dates and its own "today".
 * - A composable gets "now", "today" and the time zone from [LocalNjTime]. Every image is drawn below [FIXED_TIME],
 *   so such a composable does not read the real time.
 * - The Android clock cannot go back. Each image with [capture] `windows = true` moves it forward by
 *   [WINDOW_SETTLE_MS], so keep one test function below 70 such images, or it leaves the fixed minute.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "en-rUS-w412dp-h915dp-port-night-xhdpi")
abstract class ScreenshotTestBase {
    private var savedLocale: Locale = Locale.getDefault()
    private var savedZone: TimeZone = TimeZone.getDefault()

    @Before
    fun fixEnvironment() {
        savedLocale = Locale.getDefault()
        savedZone = TimeZone.getDefault()
        // The fake states of the app count back from their own constant. It must be the "now" of the images.
        check(FIXED_NOW == NJ_PREVIEW_NOW_MS) { "FIXED_NOW ($FIXED_NOW) is not NJ_PREVIEW_NOW_MS ($NJ_PREVIEW_NOW_MS)" }
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        SystemClock.setCurrentTimeMillis(FIXED_NOW)
        // "Remove animations": the app then draws the end state of every entrance and loading animation at once.
        // Without it an image can show a list that is still transparent.
        Settings.Global.putFloat(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
    }

    @After
    fun restoreEnvironment() {
        Locale.setDefault(savedLocale)
        TimeZone.setDefault(savedZone)
    }

    /**
     * Draws [content] inside the app theme, one image for each of [variants] that this run draws
     * ([ShotVariant.selected]).
     *
     * Set [windows] for a state that opens a dialog, a sheet or a menu. These are separate windows, so the image is
     * then made from all windows of the screen and not only from the composition.
     */
    protected fun capture(
        screen: String,
        state: String,
        variants: List<ShotVariant> = ShotVariant.CORE,
        windows: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        for (variant in ShotVariant.selected(variants)) {
            shoot(screen, state, variant, windows) {
                PreviewTheme(themeMode = variant.theme, content = content)
            }
        }
    }

    /**
     * Draws a private `@Preview` function of production code. A preview sets its own theme, so [dark] gives the dark,
     * font scale, RTL and size variants, and [light] gives the light variant. When one of them is null, the other one
     * gives all variants of [variants] except the theme that is missing. A preview has no true-black theme, so
     * [ShotVariant.BLACK] is never drawn. Of [variants], only those that this run draws are used
     * ([ShotVariant.selected]).
     *
     * [fileClass] is the file class below `dev.nightjar.app`, for example `feature.home.HomePreviewsKt`.
     */
    protected fun capturePreview(
        screen: String,
        state: String,
        fileClass: String,
        dark: String?,
        light: String?,
        variants: List<ShotVariant> = ShotVariant.CORE,
    ) {
        require(dark != null || light != null) { "$screen $state: no preview function" }
        for (variant in ShotVariant.selected(variants)) {
            val function =
                when {
                    variant == ShotVariant.BLACK -> continue
                    variant == ShotVariant.LIGHT -> light ?: continue
                    dark != null -> dark
                    variant == ShotVariant.DARK -> continue
                    else -> light!!
                }
            val preview = previewOf("dev.nightjar.app.$fileClass", function)
            shoot(screen, state, variant, windows = false, content = preview)
        }
    }

    private fun shoot(
        screen: String,
        state: String,
        variant: ShotVariant,
        windows: Boolean,
        content: @Composable () -> Unit,
    ) {
        // The contact-sheet script takes the screen from the text before the first underscore.
        require(screen.isNotEmpty() && '_' !in screen) { "Screen name '$screen' must not be empty or have an underscore" }
        require(state.isNotEmpty()) { "$screen: empty state name" }
        RuntimeEnvironment.setQualifiers(variant.qualifiers)
        SystemClock.setCurrentTimeMillis(FIXED_NOW)
        val path = "$SCREENS_DIR/${screen}_${state}_${variant.suffix}.png"
        val framed: @Composable () -> Unit = { VariantFrame(variant, content) }
        if (windows) captureWindows(path, framed) else captureRoboImage(filePath = path, content = framed)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun captureWindows(
        path: String,
        content: @Composable () -> Unit,
    ) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            controller.get().setContent(content = content)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(WINDOW_SETTLE_MS))
            captureScreenRoboImage(filePath = path)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun previewOf(
        fileClass: String,
        function: String,
    ): @Composable () -> Unit {
        val method = Class.forName(fileClass).declaredMethods.single { it.name == function }
        method.isAccessible = true
        // A @Composable function without parameters compiles to a static method with a Composer and a change mask.
        return { method.invoke(null, currentComposer, 0) }
    }
}

/**
 * The frame of a component that is not a full screen: the screen background, the screen side margin and a gap between
 * the parts. It always has a size, so a component that draws nothing gives an image of the empty frame.
 */
@Composable
fun ComponentFrame(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(NjTheme.roles.bg)
                .padding(NjSpacing.screenSide),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.m),
        content = content,
    )
}

/** Applies the font scale, the layout direction of [variant] and the fixed time ([FIXED_TIME]) around [content]. */
@Composable
private fun VariantFrame(
    variant: ShotVariant,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density = density.density, fontScale = variant.fontScale),
        LocalLayoutDirection provides if (variant.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalNjTime provides FIXED_TIME,
        content = content,
    )
}

/** Time for a dialog or a sheet to open and finish its enter animation. */
private const val WINDOW_SETTLE_MS = 800L
