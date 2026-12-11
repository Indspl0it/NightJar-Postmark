package dev.nightjar.app.feature.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.nightjar.app.core.ipc.PayloadConnection
import dev.nightjar.app.core.settings.SettingsStore
import dev.nightjar.app.core.telephony.SimSlots
import dev.nightjar.app.data.audit.AuditAction
import dev.nightjar.app.data.audit.AuditActor
import dev.nightjar.app.data.audit.AuditLog
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.repository.Clock
import dev.nightjar.app.data.repository.MessageRepository
import dev.nightjar.app.data.repository.WeekCounts
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.protection.ProtectionCopy
import dev.nightjar.app.domain.protection.ProtectionReport
import dev.nightjar.app.domain.text.Strings
import dev.nightjar.app.domain.text.Templates
import dev.nightjar.app.domain.text.genericTitle
import dev.nightjar.app.domain.text.simNames
import dev.nightjar.app.feature.classify.QuarantineReleaser
import dev.nightjar.app.feature.detail.ReleaseAttempt
import dev.nightjar.app.feature.detail.attemptRelease
import dev.nightjar.app.feature.messages.FeedFilterController
import dev.nightjar.app.feature.protection.ProtectionMonitor
import dev.nightjar.contract.ClassId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** One "By type" row (05). */
data class TypeRow(
    val classId: ClassId,
    val title: String,
    val count: Int,
)

/** Only what [HomeScreen] shows. */
data class HomeUiState(
    val loading: Boolean = true,
    val heroTitle: String = "",
    val heroBody: String = "",
    val status: HomeStatus = HomeStatus.PROTECTED,
    /** The four totals of the last 7 days. */
    val week: WeekCounts = WeekCounts.ZERO,
    val days: List<DayBar> = emptyList(),
    val byType: List<TypeRow> = emptyList(),
    val refreshing: Boolean = false,
    val safeModeOn: Boolean = false,
    /** `privacy.maskNumbers`, applied when the attention rows are drawn. */
    val maskNumbers: Boolean = false,
    /** The 0-based SIM slots with a ready SIM card, for "NightJar monitors SIM 1 and SIM 2". */
    val simSlots: List<Int> = emptyList(),
    /** True until the first protection report comes. The header then says "Starting", never a state without proof. */
    val statusPending: Boolean = false,
    /** False when the blocking hooks are absent on this phone. That is a limit of the phone, not a fault. */
    val firewallAvailable: Boolean = true,
    /** The technical name of the capture hook that failed, when the report names one. */
    val failedHook: String? = null,
    /** The message database gave an error. Home shows the error state with "Try again". */
    val loadError: Boolean = false,
    /** False when no counted message of any age is stored: Home shows its empty state. */
    val hasMessages: Boolean = true,
    /** The range of the charts. */
    val range: HomeRange = HomeRange.DAYS_7,
    /** The chart data of [range]. Null until the first result; the legacy week fields then feed the charts. */
    val stats: HomeStats? = null,
    /** "Needs attention", ranked. Null when the caller of the screen passes the rows itself. */
    val attention: AttentionSummary? = null,
    /** The last four weeks of each SIM slot that has a message in them. The SIM cards draw them as day cells. */
    val simActivity: List<SimActivity> = emptyList(),
)

/** What Home tells the user about an action it completed. */
sealed interface HomeEvent {
    /**
     * Safe mode changed. [undoable] is false for the write an Undo performs, so one Undo never offers another.
     */
    data class SafeModeChanged(
        val enabled: Boolean,
        val undoable: Boolean,
    ) : HomeEvent

    /** A message went back to the phone. */
    data object Released : HomeEvent

    /**
     * The release did not work. [text] gives the cause and the next action, the same text as Messages and the detail
     * screen show for this cause. It has no placeholders and no message content.
     */
    data class ReleaseFailed(
        @param:StringRes val text: Int,
    ) : HomeEvent
}

/** User intents of Home. */
sealed interface HomeAction {
    data object Refresh : HomeAction

    /** Sends the held message [messageId] to the messaging app. */
    data class Release(
        val messageId: Long,
    ) : HomeAction

    data class SetSafeMode(
        val enabled: Boolean,
    ) : HomeAction

    /** Undo: writes [enabled] back without offering a second Undo. */
    data class UndoSafeMode(
        val enabled: Boolean,
    ) : HomeAction

    /** Shows the charts for [range]. */
    data class SetRange(
        val range: HomeRange,
    ) : HomeAction

    /** Reads the message counts again after an error. */
    data object Retry : HomeAction
}

/**
 * Everything Home reads from, grouped for its constructor.
 *
 * Home is a dashboard, so it legitimately touches most repositories; listing eleven constructor parameters tripped the
 * detekt limit and made the dependency set hard to read. Grouping is mechanical — no behaviour lives here.
 */
data class HomeDependencies
    @Inject
    constructor(
        val messages: MessageRepository,
        val protection: ProtectionMonitor,
        val settings: SettingsStore,
        val strings: Strings,
        val feedFilter: FeedFilterController,
        val payload: PayloadConnection,
        val clock: Clock,
        val audit: AuditLog,
        val releasers: Set<@JvmSuppressWildcards QuarantineReleaser>,
        val sims: SimSlots,
        val stats: HomeStatsRepository,
    )

/**
 *
 * Hero copy comes from [ProtectionCopy] so Home and the global banner cannot drift; every count is a repository
 * aggregate, never a client-side sum.
 */
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val deps: HomeDependencies,
    ) : ViewModel() {
        private val state = MutableStateFlow(HomeUiState(statusPending = true))
        val uiState: StateFlow<HomeUiState> = state.asStateFlow()

        /** One-shot events. A channel keeps an event sent while the screen does not collect (configuration change). */
        private val events = Channel<HomeEvent>(Channel.BUFFERED)
        val eventFlow: Flow<HomeEvent> = events.receiveAsFlow()

        /** The range of the charts. A change restarts the count queries. */
        private val range = MutableStateFlow(HomeRange.DAYS_7)

        /** Counts the reads of the database. "Try again" adds one, which restarts every query. */
        private val reload = MutableStateFlow(0)

        private val zone: ZoneId = ZoneId.systemDefault()

        /** Wakes the day-boundary check immediately when Home becomes visible again. */
        private val windowTicks = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /**
         * "The last 7 days" is relative to the wall deps.clock. Home is the permanent bottom of the stack, so the
         * boundaries are recomputed every minute and on resume instead of once in `init`: after midnight the
         * counts must roll over without a process restart.
         */
        private val timeWindows: Flow<LocalDate> =
            merge(
                flow {
                    while (true) {
                        emit(Unit)
                        delay(WINDOW_TICK_MS)
                    }
                },
                windowTicks,
            ).map { today() }.distinctUntilChanged()

        init {
            viewModelScope.launch {
                // A new day, a new range or "Try again" restarts the queries. The counts come from SQL aggregates.
                combine(timeWindows, range, reload) { _, selected, _ -> selected }.collectLatest { selected ->
                    guarded {
                        deps.stats.stats(deps.clock.now(), zone, selected).collect { stats ->
                            val types =
                                stats.classes.map { row ->
                                    TypeRow(
                                        classId = row.classId,
                                        title = deps.strings.genericTitle(ClassRegistry.of(row.classId).titleKey),
                                        count = row.counts.total,
                                    )
                                }
                            state.update {
                                it.copy(
                                    loading = false,
                                    loadError = false,
                                    stats = stats,
                                    week = stats.totals.toWeekCounts(),
                                    days = stats.days.map { day -> DayBar(day.date.toString(), day.counts.total, day.filter) },
                                    byType = types,
                                )
                            }
                        }
                    }
                }
            }
            viewModelScope.launch {
                // The day cells of the SIM cards end with today, so a new day restarts the query.
                combine(timeWindows, reload) { _, _ -> }.collectLatest {
                    guarded {
                        deps.stats.simActivity(deps.clock.now(), zone, SIM_GRID_DAYS).collect { sims ->
                            state.update { it.copy(simActivity = sims) }
                        }
                    }
                }
            }
            viewModelScope.launch {
                reload.collectLatest {
                    guarded {
                        deps.stats.attention(ATTENTION_LIMIT).collect { summary -> state.update { it.copy(attention = summary) } }
                    }
                }
            }
            viewModelScope.launch {
                reload.collectLatest {
                    guarded { deps.stats.hasMessages().collect { any -> state.update { it.copy(hasMessages = any) } } }
                }
            }
            viewModelScope.launch {
                // The hero names the ready SIMs ("SIM 1 and SIM 2", or "your SIMs" while none is known). The
                // templates have no root manager any more, so Home does not detect it.
                val slots = state.map { it.simSlots }.distinctUntilChanged()
                combine(deps.protection.report, slots) { report, ready -> report to ready }
                    .collect { (report, ready) ->
                        if (report == null) return@collect
                        val hero = ProtectionCopy.hero(report = report, subNames = deps.strings.simNames(ready))
                        val title =
                            Templates.format(deps.strings.get(hero.titleKey), hero.titleArgs)
                        val body =
                            Templates.format(
                                deps.strings.get(hero.subtitleKey),
                                hero.subtitleArgs + mapOf("hook" to (report.failedHook ?: "")),
                            )
                        state.update {
                            it.copy(
                                statusPending = false,
                                heroTitle = title,
                                heroBody = body,
                                status = homeStatus(report),
                                firewallAvailable = report.firewallAvailable,
                                failedHook = report.failedHook,
                            )
                        }
                    }
            }
            viewModelScope.launch {
                deps.settings.settings.collect { snapshot ->
                    state.update { it.copy(safeModeOn = snapshot.safeMode, maskNumbers = snapshot.maskNumbers) }
                }
            }
            refresh()
        }

        fun onAction(action: HomeAction) {
            when (action) {
                HomeAction.Refresh -> {
                    refresh()
                }

                is HomeAction.Release -> {
                    release(action.messageId)
                }

                is HomeAction.SetSafeMode -> {
                    setSafeMode(action.enabled, undoable = true)
                }

                is HomeAction.UndoSafeMode -> {
                    setSafeMode(action.enabled, undoable = false)
                }

                is HomeAction.SetRange -> {
                    range.value = action.range
                    state.update { it.copy(range = action.range) }
                }

                HomeAction.Retry -> {
                    state.update { it.copy(loading = true, loadError = false) }
                    reload.update { it + 1 }
                }
            }
        }

        /** Home recomputes "today" as soon as it is visible again, not on the next minute tick. */
        fun onResume() {
            windowTicks.tryEmit(Unit)
            // A SIM card can go in or out while NightJar is in the background.
            readSims()
        }

        /** The ready SIM slots for the status card. Binder calls, so never on the main dispatcher. */
        private fun readSims() {
            viewModelScope.launch {
                val slots = catching { withContext(Dispatchers.IO) { deps.sims.readySlots() } } ?: return@launch
                state.update { it.copy(simSlots = slots) }
            }
        }

        /** Pull to refresh: ping the payload, then recompute protection and hook health. */
        fun refresh() {
            if (state.value.refreshing) return
            state.update { it.copy(refreshing = true) }
            readSims()
            viewModelScope.launch {
                // A binder transaction into the phone process: blocking, so never on the main dispatcher.
                catching { withContext(Dispatchers.IO) { deps.payload.ping() } }
                catching { deps.protection.refresh() }
                state.update { it.copy(refreshing = false) }
            }
        }

        /** Filters the feed to the "Needs attention" slice. The screen then opens Messages. */
        fun openAttention() {
            deps.feedFilter.openFiltered(ATTENTION_FILTER)
        }

        /** Opens the feed with [filter]. Used by the strip columns, the chart bars and the other drill-downs of Home. */
        fun openFilter(filter: FilterSpec) {
            deps.feedFilter.openFiltered(filter)
        }

        /**
         * Writes safe mode and audits it exactly as Protection/Settings do. [undoable] is false for the Undo
         * write itself, so the snackbar after an Undo never offers another Undo.
         */
        private fun setSafeMode(
            enabled: Boolean,
            undoable: Boolean,
        ) {
            viewModelScope.launch {
                deps.settings.setSafeMode(enabled)
                deps.audit.record(
                    action = if (enabled) AuditAction.SAFE_MODE_ON else AuditAction.SAFE_MODE_OFF,
                    actor = AuditActor.USER,
                    target = "advanced.safeMode",
                )
                catching { deps.protection.refresh() }
                events.send(HomeEvent.SafeModeChanged(enabled = enabled, undoable = undoable))
            }
        }

        private fun today(): LocalDate = Instant.ofEpochMilli(deps.clock.now()).atZone(zone).toLocalDate()

        /**
         * The Release quick action of a held message. Same call as the detail screen. A released message is
         * marked released at once, so it leaves "Needs attention" without waiting for the payload event (APPDATA-X03).
         * A release that did not work shows its cause and the next action, the same text as the detail screen.
         */
        private fun release(messageId: Long) {
            viewModelScope.launch {
                val attempt = attemptRelease(deps.releasers, messageId) { refreshedProtection() }
                events.send(
                    when (attempt) {
                        ReleaseAttempt.Released -> {
                            catching { deps.messages.setQuarantineState(messageId, quarantined = false) }
                            HomeEvent.Released
                        }

                        is ReleaseAttempt.NotReleased -> {
                            HomeEvent.ReleaseFailed(attempt.text)
                        }
                    },
                )
            }
        }

        /**
         * The protection report, read again after a failed release: it tells "module not active" from "this app process
         * has no connection". A failed refresh keeps the previous report.
         */
        private suspend fun refreshedProtection(): ProtectionReport? {
            catching { deps.protection.refresh() }
            return deps.protection.report.value
        }

        /**
         * Runs a database collection. A failure shows the error state of Home and ends this collection; "Try again"
         * starts it again. Cancellation is rethrown, so a cancelled job stops.
         */
        private suspend fun guarded(block: suspend () -> Unit) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                state.update { it.copy(loading = false, loadError = true) }
            }
        }

        /** Runs [block] and gives null when it fails. Cancellation is rethrown, so a cancelled job stops. */
        private inline fun <T> catching(block: () -> T): T? =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

        private companion object {
            /** The day boundary is checked every minute, so midnight costs at most one minute of staleness. */
            const val WINDOW_TICK_MS = 60_000L
        }
    }
