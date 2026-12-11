package dev.nightjar.app.feature.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjLogoMark
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme

/** A message type that NightJar shows: the icon, the name, the codes on screen and the sentence for a screen reader. */
private class WelcomePoint(
    val icon: ImageVector,
    @param:StringRes val name: Int,
    @param:StringRes val data: Int,
    @param:StringRes val spoken: Int,
)

/** A requirement or a limit: the key, the value on screen and the sentence for a screen reader. */
private class WelcomeFact(
    @param:StringRes val key: Int,
    @param:StringRes val value: Int,
    @param:StringRes val spoken: Int,
)

private val WelcomePoints =
    listOf(
        WelcomePoint(NjLineIcons.Ping, R.string.onb_point_silent, R.string.v2setup_welcome_silent_data, R.string.onb_point_silent_body),
        WelcomePoint(
            NjLineIcons.SettingsPush,
            R.string.onb_point_settings,
            R.string.v2setup_welcome_settings_data,
            R.string.onb_point_settings_body,
        ),
        WelcomePoint(
            NjLineIcons.Location,
            R.string.onb_point_location,
            R.string.v2setup_welcome_location_data,
            R.string.onb_point_location_body,
        ),
    )

/** What NightJar needs: root, Android 15 or later, Vector or LSPosed, and the module in the phone service. */
private val WelcomeNeeds =
    listOf(
        WelcomeFact(R.string.v2setup_need_root, R.string.v2setup_need_root_value, R.string.onb_limit_root_body),
        WelcomeFact(R.string.v2setup_need_android, R.string.v2setup_need_android_value, R.string.onb_limit_root_body),
        WelcomeFact(R.string.v2setup_need_framework, R.string.v2setup_need_framework_value, R.string.onb_limit_module_body),
        WelcomeFact(R.string.v2setup_need_scope, R.string.v2setup_need_scope_value, R.string.onb_limit_module_body),
    )

/** What NightJar cannot do, and where the data goes: first unlock, the modem, no internet permission. */
private val WelcomeLimits =
    listOf(
        WelcomeFact(R.string.v2setup_limit_unlock, R.string.v2setup_limit_unlock_value, R.string.onb_limit_unlock_body),
        WelcomeFact(R.string.v2setup_limit_modem, R.string.v2setup_limit_modem_value, R.string.onb_limit_modem_body),
        WelcomeFact(R.string.v2setup_limit_internet, R.string.v2setup_limit_internet_value, R.string.onb_privacy),
        WelcomeFact(R.string.v2setup_limit_data, R.string.v2setup_limit_data_value, R.string.onb_privacy),
    )

/**
 * 1 Welcome: the whole logo, the title, then three groups of rows: what NightJar shows (each type with its codes), what
 * it needs, and its limits. Then the dots and "Start". Each fact is a key and a value; the full sentence of a fact
 * goes to the screen reader.
 */
@Composable
internal fun ColumnScope.WelcomeStep(onEvent: (OnboardingEvent) -> Unit) {
    val roles = NjTheme.roles
    OnboardingBody(centred = true, spacing = 0.dp) {
        NjLogoMark(Modifier.width(96.dp).njEnter(0))
        Text(
            stringResource(R.string.v2setup_welcome_title),
            style = titleStyle(24),
            color = roles.tx,
            modifier = Modifier.padding(top = NjSpacing.m - 6.dp).semantics { heading() }.njEnter(1),
        )
        WelcomeSection(R.string.v2setup_welcome_shows, Modifier.padding(top = NjSpacing.s).njEnter(2)) {
            WelcomePoints.forEachIndexed { index, point ->
                if (index > 0) NjRowDivider()
                OnboardingFactRow(
                    icon = point.icon,
                    title = stringResource(point.name),
                    data = stringResource(point.data),
                    description = stringResource(R.string.v2setup_row_a11y, stringResource(point.name), stringResource(point.spoken)),
                )
            }
        }
        WelcomeSection(R.string.v2setup_welcome_needs, Modifier.padding(top = NjSpacing.s).njEnter(2)) {
            WelcomeFactRows(WelcomeNeeds)
        }
        WelcomeSection(R.string.v2setup_welcome_limits, Modifier.padding(top = NjSpacing.s, bottom = NjSpacing.m).njEnter(3)) {
            WelcomeFactRows(WelcomeLimits)
        }
    }
    OnboardingFooter(OnboardingPhase.WELCOME) {
        NjPrimaryButton(
            text = stringResource(R.string.onb_get_started),
            onClick = { onEvent(OnboardingEvent.Start) },
            modifier = Modifier.fillMaxWidth().njEnter(3),
        )
    }
}

/** A one-word caption and one group of rows under it. */
@Composable
private fun WelcomeSection(
    @StringRes title: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(stringResource(title))
        NjGroup(content = content)
    }
}

/** The [facts] as key and value rows. A screen reader says the key, the value and the full sentence. */
@Composable
private fun WelcomeFactRows(facts: List<WelcomeFact>) {
    facts.forEachIndexed { index, fact ->
        if (index > 0) NjRowDivider()
        val key = stringResource(fact.key)
        val value = stringResource(fact.value)
        OnboardingKeyValueRow(
            key = key,
            value = value,
            description =
                stringResource(
                    R.string.v2setup_row_a11y,
                    stringResource(R.string.v2setup_row_a11y, key, value),
                    stringResource(fact.spoken),
                ),
        )
    }
}
