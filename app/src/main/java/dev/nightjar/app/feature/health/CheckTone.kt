package dev.nightjar.app.feature.health

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.nightjar.app.R
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.theme.NjRoles

/** The colour, icon and badge label of a check state. The label and icon differ per state, so colour is never the only cue. */
internal data class CheckTone(
    val color: Color,
    val icon: ImageVector,
    val label: Int,
)

internal fun checkTone(
    roles: NjRoles,
    state: HealthCheckState,
): CheckTone =
    when (state) {
        // No severity hue on a check: the icon and the label give the state. A check that is not OK uses the full
        // text colour, an OK check uses the muted colour, so the open checks stand out by weight.
        HealthCheckState.OK -> CheckTone(roles.mu, NjIcons.Check, R.string.health_x_state_ok)

        HealthCheckState.WARNING -> CheckTone(roles.tx, NjIcons.Diamond, R.string.onb_check_warning)

        HealthCheckState.FAILED -> CheckTone(roles.tx, NjIcons.Warning, R.string.onb_check_failed)

        // No result is not a fault: the quietest text colour, the info glyph and the word "Unknown".
        HealthCheckState.UNKNOWN -> CheckTone(roles.tx3, NjIcons.Info, R.string.health_check_unknown)
    }
