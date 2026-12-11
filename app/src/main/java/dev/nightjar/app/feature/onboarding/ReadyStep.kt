package dev.nightjar.app.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.UiMode
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.NjSwitchRow
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme

/** The rounded square behind the shield (72 dp, 24 dp radius). */
private val BadgeShape = RoundedCornerShape(24.dp)

/**
 * 3 Ready: a neutral badge with a shield, the title, the status as key and value rows, the notification and Researcher
 * mode switches in one group, the dots and "Open NightJar". The status has the row "Preset: Recommended" only when
 * [OnboardingUiState.recommendedPreset] is true. When the module is not active ([OnboardingUiState.moduleActive] is
 * false), the title and the rows say so and give the steps; they never say "active". The notification row states the
 * result of the request: not asked, allowed, refused, or blocked by Android.
 */
@Composable
internal fun ColumnScope.ReadyStep(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
) {
    val roles = NjTheme.roles
    // The module check of the Setup screen is the proof. Without it the screen does not say that NightJar is active.
    val active = state.moduleActive
    OnboardingBody(centred = true, spacing = 0.dp) {
        // A neutral badge: a filled text-colour square when the module is active, a quiet surface when it is not.
        Box(
            Modifier.size(72.dp).background(if (active) roles.tx else roles.s3, BadgeShape).njEnter(0),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                NjLineIcons.SafeMode,
                contentDescription = null,
                tint = if (active) roles.bg else roles.mu,
                modifier = Modifier.size(34.dp),
            )
        }
        Text(
            stringResource(if (active) R.string.setup_ready_title else R.string.v2setup_ready_inactive_title),
            style = titleStyle(26),
            color = roles.tx,
            modifier = Modifier.padding(top = NjSpacing.m - 6.dp).semantics { heading() }.njEnter(1),
        )
        ReadyStatus(state, active, Modifier.padding(top = NjSpacing.s).njEnter(1))
        ReadyOptions(state, onEvent, onRequestNotifications, onOpenNotificationSettings, Modifier.padding(top = NjSpacing.s).njEnter(2))
    }
    OnboardingFooter(OnboardingPhase.FINISH) {
        NjPrimaryButton(
            text = stringResource(R.string.onb_open_nightjar),
            onClick = { onEvent(OnboardingEvent.Next) },
            modifier = Modifier.fillMaxWidth().njEnter(3),
        )
    }
}

/**
 * The status rows. Module active: the SIMs that NightJar monitors, and the preset when the Recommended preset is on.
 * Module not active: the module, recording and blocking are off, and the two steps that correct it.
 */
@Composable
private fun ReadyStatus(
    state: OnboardingUiState,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(stringResource(R.string.v2setup_ready_status))
        NjGroup {
            if (active) {
                OnboardingKeyValueRow(
                    key = stringResource(R.string.v2setup_ready_monitors),
                    value = state.simNames,
                    description =
                        if (state.recommendedPreset) {
                            stringResource(R.string.onb_ready_body_recommended, state.simNames)
                        } else {
                            stringResource(R.string.setup_ready_body, state.simNames)
                        },
                )
                if (state.recommendedPreset) {
                    NjRowDivider()
                    OnboardingKeyValueRow(
                        key = stringResource(R.string.v2setup_ready_preset),
                        value = stringResource(R.string.v2setup_ready_preset_recommended),
                    )
                }
            } else {
                val off = stringResource(R.string.v2setup_value_off)
                OnboardingKeyValueRow(
                    key = stringResource(R.string.v2setup_ready_module),
                    value = stringResource(R.string.v2setup_ready_not_active),
                    description = stringResource(R.string.onb_ready_inactive_body),
                )
                NjRowDivider()
                OnboardingKeyValueRow(key = stringResource(R.string.v2setup_ready_recording), value = off)
                NjRowDivider()
                OnboardingKeyValueRow(key = stringResource(R.string.v2setup_ready_blocking), value = off)
                NjRowDivider()
                OnboardingKeyValueRow(
                    key = stringResource(R.string.v2setup_ready_fix),
                    value = stringResource(R.string.v2setup_ready_fix_value),
                )
            }
        }
    }
}

/** The two switches: notifications with the result of the request as its data line, and Researcher mode. */
@Composable
private fun ReadyOptions(
    state: OnboardingUiState,
    onEvent: (OnboardingEvent) -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val blocked = !state.notificationsAllowed && state.notificationPrompt == NotificationPrompt.BLOCKED
    val refused = !state.notificationsAllowed && state.notificationPrompt == NotificationPrompt.REFUSED
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(stringResource(R.string.v2setup_ready_options))
        NjGroup {
            NjSwitchRow(
                title = stringResource(R.string.setup_notifications),
                supporting =
                    stringResource(
                        when {
                            state.notificationsAllowed -> R.string.v2setup_notif_on
                            blocked -> R.string.v2setup_notif_blocked
                            refused -> R.string.v2setup_notif_refused
                            else -> R.string.v2setup_notif_not_asked
                        },
                    ),
                checked = state.notificationsAllowed,
                // Android has no "revoke" for an app: turning the switch off opens the system notification settings.
                // When Android blocks the request, turning the switch on opens the same settings.
                onCheckedChange = { on -> if (on && !blocked) onRequestNotifications() else onOpenNotificationSettings() },
            )
            NjRowDivider()
            NjSwitchRow(
                title = stringResource(R.string.setup_researcher),
                supporting = stringResource(R.string.v2setup_researcher_data),
                checked = state.mode == UiMode.RESEARCHER,
                onCheckedChange = { on -> onEvent(OnboardingEvent.SelectMode(if (on) UiMode.RESEARCHER else UiMode.SIMPLE)) },
            )
        }
    }
}
