package dev.nightjar.app.feature.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.nightjar.app.BuildConfig
import dev.nightjar.app.data.model.HookStatus
import dev.nightjar.app.data.repository.HookStatusRepository
import dev.nightjar.app.domain.protection.HandshakeSnapshot
import dev.nightjar.app.feature.protection.ModuleInstaller
import dev.nightjar.app.feature.protection.SessionRegistry
import dev.nightjar.contract.HookState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/**
 * Reads the module session, the hook table and the root state, and gives them to the Device status block as one phase.
 *
 * All reads run off the main thread. A new handshake or a lost session gives a new phase without a manual refresh. A
 * read that throws gives [DeviceStatusPhase.Failed]; [retry] starts the read again.
 */
@HiltViewModel
class DeviceStatusViewModel
    @Inject
    constructor(
        private val sessions: SessionRegistry,
        private val hooks: HookStatusRepository,
        private val installer: ModuleInstaller,
    ) : ViewModel() {
        private val attempt = MutableStateFlow(0)

        @OptIn(ExperimentalCoroutinesApi::class)
        val phase: StateFlow<DeviceStatusPhase> =
            attempt
                .flatMapLatest {
                    flow {
                        emit(DeviceStatusPhase.Loading)
                        // The handshake of this boot can be on disk only, after the app process was killed.
                        sessions.restore()
                        emitAll(sessions.handshake.map<HandshakeSnapshot?, DeviceStatusPhase> { DeviceStatusPhase.Ready(read(it)) })
                    }.catch { emit(DeviceStatusPhase.Failed) }
                }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DeviceStatusPhase.Loading)

        /** Reads the state again, after a failure. */
        fun retry() = attempt.update { it + 1 }

        private suspend fun read(handshake: HandshakeSnapshot?): DeviceStatusUi {
            val counted = hookRows(handshake)
            return DeviceStatusUi(
                module = moduleState(handshake),
                moduleVersion = handshake?.payloadVersion,
                appVersion = BuildConfig.VERSION_NAME,
                hooksLive = counted.count { it.state == HookState.LIVE },
                hooksTotal = counted.size,
                profile = handshake?.profile,
            )
        }

        /**
         * The hooks that count for this phone: the rows of the build that handshook, without the hooks that do not apply
         * to it. Without a session there is no current build, so no row counts.
         */
        private suspend fun hookRows(handshake: HandshakeSnapshot?): List<HookStatus> {
            if (handshake == null) return emptyList()
            val all = hooks.all().filter { it.state != HookState.NOT_APPLICABLE }
            val fingerprint = handshake.buildFingerprint ?: return all
            return all.filter { it.buildFingerprint == fingerprint }
        }

        private suspend fun moduleState(handshake: HandshakeSnapshot?): DeviceModuleState {
            if (handshake != null) {
                val sameVersion = handshake.payloadVersion == BuildConfig.VERSION_NAME
                return if (sameVersion) DeviceModuleState.ACTIVE else DeviceModuleState.WRONG_VERSION
            }
            // Root and framework probes start a root shell; they run only when no session explains the state.
            if (!installer.detectRoot().isRooted) return DeviceModuleState.ROOT_MISSING
            val framework = installer.status(activeThisBoot = false).installed
            return if (framework == null) DeviceModuleState.NOT_INSTALLED else DeviceModuleState.NOT_ACTIVE
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
