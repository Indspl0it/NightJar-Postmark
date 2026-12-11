package dev.nightjar.app.feature.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.nightjar.app.core.log.ALog
import dev.nightjar.app.data.audit.AuditAction
import dev.nightjar.app.data.audit.AuditLog
import dev.nightjar.app.data.model.AuditEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** One audit record in the list: its identity, its time and its sentence. */
internal data class AuditItem(
    val id: Long,
    val at: Long,
    val sentence: AuditSentence,
)

/** The records of one calendar day in the zone of the phone, newest first. [at] is the time of the newest record. */
internal data class AuditDay(
    val epochDay: Long,
    val at: Long,
    val items: List<AuditItem>,
)

data class AuditUiState(
    val loading: Boolean = true,
    /** True when the read of the audit table did not complete. */
    val failed: Boolean = false,
    /** The loaded window: the newest records, newest first. */
    val entries: List<AuditEntry> = emptyList(),
    /** Action types present in the loaded window, in enum order. */
    val actions: List<AuditAction> = emptyList(),
    val selected: AuditAction? = null,
    /** True when the table has older records than the window and the window can grow. */
    val canLoadMore: Boolean = false,
    /** True when the table has older records but the window is at its largest size. */
    val atWindowLimit: Boolean = false,
) {
    val filtered: List<AuditEntry>
        get() = if (selected == null) entries else entries.filter { it.action == selected.name }

    /**
     * The filtered records as sentences, in groups of one day. Computed one time for each state and then kept; the view
     * model computes it off the main thread before it publishes the state.
     */
    internal val days: List<AuditDay> by lazy(LazyThreadSafetyMode.PUBLICATION) { auditDays(filtered, ZoneId.systemDefault()) }
}

/** The action types that [entries] contain, in enum order. */
internal fun auditActionsIn(entries: List<AuditEntry>): List<AuditAction> {
    val names = entries.mapTo(HashSet()) { it.action }
    return AuditAction.entries.filter { it.name in names }
}

/** Groups [entries] (newest first) by calendar day in [zone] and builds the sentence of each record. */
internal fun auditDays(
    entries: List<AuditEntry>,
    zone: ZoneId,
): List<AuditDay> {
    val byDay = LinkedHashMap<Long, MutableList<AuditItem>>()
    for (entry in entries) {
        val day =
            Instant
                .ofEpochMilli(entry.at)
                .atZone(zone)
                .toLocalDate()
                .toEpochDay()
        byDay.getOrPut(day) { ArrayList() } += AuditItem(id = entry.id, at = entry.at, sentence = auditSentence(entry))
    }
    return byDay.map { (day, items) -> AuditDay(epochDay = day, at = items.first().at, items = items) }
}

/** What one read of the audit table gave. */
private sealed interface AuditWindow {
    data object Failed : AuditWindow

    data class Loaded(
        val entries: List<AuditEntry>,
        val size: Int,
        val more: Boolean,
    ) : AuditWindow
}

/**
 * The audit trail, filterable by action type.
 *
 * The table gives the newest records up to a limit. The list starts with one page ([PAGE_SIZE]) and [loadMore] makes the
 * window one page larger, up to [MAX_WINDOW] records in memory. Each read asks for one record more than the window, so
 * the state knows whether older records exist without a count query. Grouping and sentences are built on the default
 * dispatcher.
 */
@HiltViewModel
class AuditViewModel
    @Inject
    constructor(
        private val audit: AuditLog,
        private val log: ALog,
    ) : ViewModel() {
        private val selected = MutableStateFlow<AuditAction?>(null)
        private val limit = MutableStateFlow(PAGE_SIZE)

        /** Changes with each [retry], so the read starts again after a failure. */
        private val attempt = MutableStateFlow(0)

        @OptIn(ExperimentalCoroutinesApi::class)
        private val window: Flow<AuditWindow> =
            combine(limit, attempt) { size, _ -> size }
                .flatMapLatest { size ->
                    audit
                        .observe(size + 1)
                        .map<List<AuditEntry>, AuditWindow> { rows ->
                            AuditWindow.Loaded(entries = rows.take(size), size = size, more = rows.size > size)
                        }.catch { cause ->
                            log.w(TAG, "audit read failed", cause)
                            emit(AuditWindow.Failed)
                        }
                }

        val state: StateFlow<AuditUiState> =
            combine(window, selected) { loaded, filter -> toState(loaded, filter) }
                .flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuditUiState())

        fun select(action: AuditAction?) {
            selected.value = action
        }

        /** Makes the window one page larger. Does nothing at the largest size. */
        fun loadMore() {
            limit.update { minOf(it + PAGE_SIZE, MAX_WINDOW) }
        }

        /** Reads the audit table again after a failure. */
        fun retry() {
            attempt.update { it + 1 }
        }

        private fun toState(
            loaded: AuditWindow,
            filter: AuditAction?,
        ): AuditUiState =
            when (loaded) {
                AuditWindow.Failed -> {
                    AuditUiState(loading = false, failed = true, selected = filter)
                }

                is AuditWindow.Loaded -> {
                    AuditUiState(
                        loading = false,
                        entries = loaded.entries,
                        actions = auditActionsIn(loaded.entries),
                        selected = filter,
                        canLoadMore = loaded.more && loaded.size < MAX_WINDOW,
                        atWindowLimit = loaded.more && loaded.size >= MAX_WINDOW,
                    ).also { built ->
                        // Build the sentences here, on the default dispatcher, not at the first read on the main thread.
                        built.days
                    }
                }
            }

        private companion object {
            const val PAGE_SIZE = 200
            const val MAX_WINDOW = 5_000
            const val TAG = "audit"
        }
    }
