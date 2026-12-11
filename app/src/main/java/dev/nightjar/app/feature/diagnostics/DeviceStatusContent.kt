package dev.nightjar.app.feature.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.domain.protection.ProfileStatus
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjInfoBanner
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.SkeletonRow
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.PreviewTheme

/**
 * What the module is doing on this phone, reduced to the states the Device status block can show.
 *
 * [NOT_INSTALLED] means only that the root shell found no Xposed framework (Vector or LSPosed). The app has no
 * other signal for it, so the row states that fact and not that the module is absent.
 */
enum class DeviceModuleState { ACTIVE, NOT_INSTALLED, NOT_ACTIVE, WRONG_VERSION, ROOT_MISSING }

/**
 * The fixed state of the Device status block.
 *
 * [profile] is null when no module session exists in this boot, so no profile was read. The shipped list of tested
 * builds is empty, so a live session reports [ProfileStatus.UNKNOWN] on every phone; the block shows that as a
 * plain fact, not as a fault.
 */
@Immutable
data class DeviceStatusUi(
    val module: DeviceModuleState,
    val moduleVersion: String?,
    val appVersion: String,
    val hooksLive: Int,
    val hooksTotal: Int,
    val profile: ProfileStatus?,
)

/** The block has three phases; an error keeps one action that reads the state again. */
@Immutable
sealed interface DeviceStatusPhase {
    data object Loading : DeviceStatusPhase

    data object Failed : DeviceStatusPhase

    data class Ready(
        val status: DeviceStatusUi,
    ) : DeviceStatusPhase
}

/**
 * Module state, hook count and device profile as one grouped list. Stateless: the caller gives the phase and the two
 * actions. The module row is the only row with an action, and only when the module does not work.
 */
@Composable
internal fun DeviceStatusContent(
    phase: DeviceStatusPhase,
    onRetry: () -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(title = stringResource(R.string.nj_more_device_title))
        when (phase) {
            DeviceStatusPhase.Loading -> {
                NjGroup {
                    NjListRow(
                        title = stringResource(R.string.nj_more_module_row),
                        supporting = stringResource(R.string.nj_more_device_loading),
                    )
                    NjRowDivider()
                    SkeletonRow()
                    NjRowDivider()
                    SkeletonRow(widthFraction = 0.4f)
                }
            }

            DeviceStatusPhase.Failed -> {
                NjInfoBanner(
                    text = stringResource(R.string.nj_more_device_error),
                    actionLabel = stringResource(R.string.nj_more_device_retry),
                    onAction = onRetry,
                )
            }

            is DeviceStatusPhase.Ready -> {
                ReadyGroup(phase.status, onOpenSetup)
            }
        }
    }
}

@Composable
private fun ReadyGroup(
    status: DeviceStatusUi,
    onOpenSetup: () -> Unit,
) {
    val working = status.module == DeviceModuleState.ACTIVE
    NjGroup {
        NjListRow(
            title = stringResource(R.string.nj_more_module_row),
            supporting = moduleLine(status),
            onClick = if (working) null else onOpenSetup,
        )
        NjRowDivider()
        NjListRow(
            title = stringResource(R.string.nj_more_hooks_row),
            supporting = hooksLine(status),
            trailingValue =
                if (status.hooksTotal > 0) {
                    stringResource(R.string.nj_more_hooks_value, status.hooksLive, status.hooksTotal)
                } else {
                    null
                },
        )
        NjRowDivider()
        NjListRow(
            title = stringResource(R.string.nj_more_profile_row),
            supporting = profileLine(status.profile),
        )
    }
    if (status.profile == ProfileStatus.UNKNOWN) {
        NjInfoBanner(text = stringResource(R.string.nj_more_profile_untested_body))
    }
}

@Composable
private fun moduleLine(status: DeviceStatusUi): String =
    when (status.module) {
        DeviceModuleState.ACTIVE -> {
            stringResource(R.string.nj_more_module_active, status.moduleVersion ?: status.appVersion)
        }

        DeviceModuleState.NOT_INSTALLED -> {
            stringResource(R.string.nj_pages_module_no_framework)
        }

        DeviceModuleState.NOT_ACTIVE -> {
            stringResource(R.string.nj_more_module_not_active)
        }

        DeviceModuleState.WRONG_VERSION -> {
            stringResource(R.string.nj_more_module_wrong_version, status.moduleVersion.orEmpty(), status.appVersion)
        }

        DeviceModuleState.ROOT_MISSING -> {
            stringResource(R.string.nj_more_module_root_missing)
        }
    }

@Composable
private fun hooksLine(status: DeviceStatusUi): String? =
    when {
        status.hooksTotal <= 0 -> stringResource(R.string.nj_more_hooks_none)
        status.hooksLive < status.hooksTotal -> stringResource(R.string.nj_more_hooks_partial)
        else -> null
    }

@Composable
private fun profileLine(profile: ProfileStatus?): String =
    stringResource(
        when (profile) {
            ProfileStatus.KNOWN -> R.string.nj_more_profile_known
            ProfileStatus.UNKNOWN -> R.string.nj_more_profile_untested
            ProfileStatus.MISMATCH -> R.string.nj_more_profile_mismatch
            null -> R.string.nj_more_profile_no_session
        },
    )

// ------------------------------------------------------------------ fixed states for previews and screenshot tests

/** One fixed state per case the block can show. All values are synthetic. */
object DeviceStatusSamples {
    private val active =
        DeviceStatusUi(
            module = DeviceModuleState.ACTIVE,
            moduleVersion = "1.0.0",
            appVersion = "1.0.0",
            hooksLive = 12,
            hooksTotal = 12,
            profile = ProfileStatus.UNKNOWN,
        )

    val loading: DeviceStatusPhase = DeviceStatusPhase.Loading
    val failed: DeviceStatusPhase = DeviceStatusPhase.Failed
    val activeUntested: DeviceStatusPhase = DeviceStatusPhase.Ready(active)
    val activeTested: DeviceStatusPhase = DeviceStatusPhase.Ready(active.copy(profile = ProfileStatus.KNOWN))
    val partialHooks: DeviceStatusPhase = DeviceStatusPhase.Ready(active.copy(hooksLive = 9))
    val buildChanged: DeviceStatusPhase = DeviceStatusPhase.Ready(active.copy(profile = ProfileStatus.MISMATCH))
    val notInstalled: DeviceStatusPhase = DeviceStatusPhase.Ready(inactive(DeviceModuleState.NOT_INSTALLED))
    val notActive: DeviceStatusPhase = DeviceStatusPhase.Ready(inactive(DeviceModuleState.NOT_ACTIVE))
    val rootMissing: DeviceStatusPhase = DeviceStatusPhase.Ready(inactive(DeviceModuleState.ROOT_MISSING))
    val wrongVersion: DeviceStatusPhase =
        DeviceStatusPhase.Ready(active.copy(module = DeviceModuleState.WRONG_VERSION, moduleVersion = "0.9.0"))

    /** Name and state, in a fixed order, for a test that renders every case. */
    val all: List<Pair<String, DeviceStatusPhase>> =
        listOf(
            "loading" to loading,
            "failed" to failed,
            "active_untested" to activeUntested,
            "active_tested" to activeTested,
            "partial_hooks" to partialHooks,
            "build_changed" to buildChanged,
            "not_installed" to notInstalled,
            "not_active" to notActive,
            "root_missing" to rootMissing,
            "wrong_version" to wrongVersion,
        )

    private fun inactive(module: DeviceModuleState) =
        DeviceStatusUi(
            module = module,
            moduleVersion = null,
            appVersion = "1.0.0",
            hooksLive = 0,
            hooksTotal = 0,
            profile = null,
        )
}

@Preview(name = "Device status, untested profile")
@Composable
private fun DeviceStatusUntestedPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        DeviceStatusContent(DeviceStatusSamples.activeUntested, onRetry = {}, onOpenSetup = {})
    }
}

@Preview(name = "Device status, module not active")
@Composable
private fun DeviceStatusNotActivePreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) {
        DeviceStatusContent(DeviceStatusSamples.notActive, onRetry = {}, onOpenSetup = {})
    }
}
