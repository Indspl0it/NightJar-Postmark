package dev.nightjar.app.ui.components

import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.nightjar.app.ui.theme.NJ_DISABLED_ALPHA
import dev.nightjar.app.ui.theme.NjTheme

/**
 * True for content inside a bottom sheet. A sheet is `s1` itself, so cards, groups and banners in it use `s2`, one tonal
 * step up. [NjBottomSheet] provides it; a component reads it through [njCardColor].
 */
val LocalNjInSheet = staticCompositionLocalOf { false }

/** The fill of a card or a grouped-list item: `s1` on a screen, `s2` inside a sheet. */
@Composable
@ReadOnlyComposable
fun njCardColor(): Color = if (LocalNjInSheet.current) NjTheme.roles.s2 else NjTheme.roles.s1

/** The colour behind a card: the page on a screen, the sheet colour inside a sheet. */
@Composable
@ReadOnlyComposable
fun njPageColor(): Color = if (LocalNjInSheet.current) NjTheme.roles.s1 else NjTheme.roles.bg

/** Switch colours without an outline: the track is the accent when on and `s4` when off. */
@Composable
internal fun njSwitchColors(): SwitchColors {
    val roles = NjTheme.roles
    return SwitchDefaults.colors(
        checkedThumbColor = roles.onAcc,
        checkedTrackColor = roles.acc,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = roles.controlOff,
        uncheckedTrackColor = roles.s4,
        uncheckedBorderColor = Color.Transparent,
        disabledCheckedThumbColor = roles.onAcc.copy(alpha = NJ_DISABLED_ALPHA),
        disabledCheckedTrackColor = roles.acc.copy(alpha = NJ_DISABLED_ALPHA),
        disabledCheckedBorderColor = Color.Transparent,
        disabledUncheckedThumbColor = roles.controlOff.copy(alpha = NJ_DISABLED_ALPHA),
        disabledUncheckedTrackColor = roles.s4.copy(alpha = NJ_DISABLED_ALPHA),
        disabledUncheckedBorderColor = Color.Transparent,
    )
}

/** Where a severity colour is drawn. The colour budget allows only these places. */
enum class NjSeverityRole {
    /** The one top mark of a screen: the header badge or the glyph of a verdict tag. */
    TOP_MARK,

    /** The leading verdict glyph of a list row. Not limited. */
    ROW_LEAD,

    /** A mark in the one chart of a screen that may carry marks. */
    CHART_MARK,
}

/**
 * Receives every use of a severity colour by a kit component. Production provides no recorder and pays nothing. A
 * screenshot or unit test provides one in [LocalNjBudgetRecorder] and checks the counts: at most one [NjSeverityRole.TOP_MARK]
 * in amber or red and at most one chart with marks on a screen.
 */
fun interface NjBudgetRecorder {
    fun record(
        kind: NjVerdictKind,
        role: NjSeverityRole,
    )
}

/** The colour budget recorder of a test, or null. */
val LocalNjBudgetRecorder = staticCompositionLocalOf<NjBudgetRecorder?> { null }

/** Reports one use of the colour of [kind] in [role] to the recorder of a test. Does nothing in production. */
@Composable
internal fun RecordSeverityUse(
    kind: NjVerdictKind,
    role: NjSeverityRole,
) {
    val recorder = LocalNjBudgetRecorder.current ?: return
    SideEffect { recorder.record(kind, role) }
}
