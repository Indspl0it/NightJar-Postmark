package dev.nightjar.app.feature.health

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.feature.protection.RestartBlock
import dev.nightjar.app.feature.settings.restartBlockText
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType

/**
 * The last refresh could not read the protection state or the module state. The card says so, says that the values
 * are old ([hasValues]) or that there are none, and has the one action: Refresh. A screen reader gets the full
 * sentences.
 */
@Composable
internal fun HealthReadErrorCard(
    hasValues: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NoticeCard(
        icon = NjIcons.Warning,
        title = stringResource(R.string.v2stat_read_failed),
        line = stringResource(if (hasValues) R.string.v2stat_old_values else R.string.v2stat_no_values),
        spoken =
            stringResource(R.string.health_read_error_title) + ". " +
                stringResource(if (hasValues) R.string.health_read_error_body else R.string.health_read_error_first_body),
        modifier = modifier,
    ) {
        NjTonalButton(
            text = stringResource(R.string.health_refresh),
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth().padding(top = NjSpacing.sm),
        )
    }
}

/**
 * Safe mode is on: NightJar records messages and does not block them. The line names Settings, where safe mode turns
 * off. A screen reader gets the full sentences.
 */
@Composable
internal fun SafeModeCard(modifier: Modifier = Modifier) {
    NoticeCard(
        icon = NjLineIcons.SafeMode,
        title = stringResource(R.string.v2stat_safe_on),
        line = stringResource(R.string.v2stat_safe_line),
        spoken = stringResource(R.string.health_safe_mode_title) + ". " + stringResource(R.string.health_safe_mode_body),
        modifier = modifier,
    )
}

/**
 * The phone process runs without the module. The user restarts it here, and only here. The button is off during a
 * call and in safe mode, and the line says which. A screen reader gets the full sentences.
 */
@Composable
internal fun PhoneRestartCard(
    state: HealthUiState,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val block = state.restartBlock
    val reason =
        when (block) {
            RestartBlock.ACTIVE_CALL -> stringResource(R.string.v2stat_block_call)
            RestartBlock.SAFE_MODE -> stringResource(R.string.v2stat_block_safe)
            null -> null
        }
    val spoken =
        listOfNotNull(
            stringResource(R.string.watchdog_title) + ".",
            stringResource(R.string.health_x_phone_restart_body),
            block?.let { stringResource(restartBlockText(it)) },
        ).joinToString(" ")
    NoticeCard(
        icon = NjIcons.Warning,
        title = stringResource(R.string.v2stat_unhooked),
        line = listOfNotNull(stringResource(R.string.v2stat_unhooked_line), reason).joinToString(" · "),
        spoken = spoken,
        modifier = modifier,
    ) {
        NjTonalButton(
            text = stringResource(R.string.watchdog_restart),
            onClick = onRestart,
            enabled = block == null && !state.restarting,
            modifier = Modifier.fillMaxWidth().padding(top = NjSpacing.sm),
        )
    }
}

/**
 * A compact notice: a 22 dp icon, a title of three words or less, one data line and an optional action below. The
 * text sits on the card surface. A screen reader gets [spoken], the full sentences.
 */
@Composable
private fun NoticeCard(
    icon: ImageVector,
    title: String,
    line: String,
    spoken: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val roles = NjTheme.roles
    NjCard(modifier = modifier) {
        Row(
            modifier =
                Modifier.fillMaxWidth().clearAndSetSemantics {
                    contentDescription = spoken
                    heading()
                },
            horizontalArrangement = Arrangement.spacedBy(NjSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = roles.tx, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = NjType.cardTitle, color = roles.tx)
                Text(text = line, style = MaterialTheme.typography.bodyMedium, color = roles.mu)
            }
        }
        action?.invoke()
    }
}
