package dev.nightjar.app.feature.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.nightjar.app.R
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.core.security.formatNumber
import dev.nightjar.app.core.settings.SettingsStore
import dev.nightjar.app.data.model.KnownOriginatorKind
import dev.nightjar.app.data.model.MessageDetail
import dev.nightjar.app.data.model.MessageLink
import dev.nightjar.app.data.model.PartArrival
import dev.nightjar.app.data.repository.DeliveryContext
import dev.nightjar.app.data.repository.KnownOriginatorRepository
import dev.nightjar.app.data.repository.MessageRepository
import dev.nightjar.app.data.repository.TrustedPackageRepository
import dev.nightjar.app.domain.ClassFamily
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.PrimaryAction
import dev.nightjar.app.domain.cb.CbPage
import dev.nightjar.app.domain.known.TrustedApps
import dev.nightjar.app.domain.model.CbInfo
import dev.nightjar.app.domain.model.ConcatInfo
import dev.nightjar.app.domain.model.EventFacts
import dev.nightjar.app.domain.model.EventFlags
import dev.nightjar.app.domain.model.ExtraSubtype
import dev.nightjar.app.domain.protection.ProtectionReport
import dev.nightjar.app.domain.text.DateFormatter
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.app.domain.text.TextKey
import dev.nightjar.app.feature.classify.QuarantineReleaser
import dev.nightjar.app.feature.firewall.FirewallPort
import dev.nightjar.app.feature.rules.verdictLabelRes
import dev.nightjar.app.ui.components.NjAction
import dev.nightjar.app.ui.components.TraceRow
import dev.nightjar.app.ui.components.traceRows
import dev.nightjar.contract.CbChannels
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Severity
import dev.nightjar.contract.Transport
import dev.nightjar.rules.EnforcementMatrix
import dev.nightjar.rules.RulesConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.jvm.JvmSuppressWildcards

/** Joins the values of one compact data line. */
internal const val DATA_SEPARATOR = " \u00b7 "

/** Parts still missing from a concatenated message; never negative when the payload over-reports (07). */
fun partsWaiting(
    total: Int,
    have: Int,
): Int = (total - have).coerceAtLeast(0)

/** One label/value row of the Detail facts card; [full] rows render their whole value instead of a capped preview. */
data class DetailFact(
    val label: String,
    val value: String,
    val mono: Boolean = false,
    val full: Boolean = false,
)

/** One arrived part of a multipart message (07). */
data class PartRow(
    val index: Int,
    val at: String,
)

/** A linked record shown at the bottom of Detail (08). */
data class LinkedRow(
    val id: Long,
    val title: String,
    val caption: String,
)

/** Everything Detail renders, already localised and formatted. */
data class DetailView(
    val id: Long,
    val eventId: String,
    val title: String,
    val classId: ClassId,
    val severity: Severity,
    val isQuarantined: Boolean,
    val isStarred: Boolean,
    val isReviewed: Boolean,
    val explanation: String,
    val detections: List<String>,
    val facts: List<DetailFact>,
    val fateText: String,
    val raw: ByteArray,
    val hex: String,
    val decoded: List<DecodedNode>,
    val trace: List<TraceRow>,
    val parts: List<PartRow>,
    /** Parts still missing (07); 0 when the message is complete. */
    val partsWaiting: Int,
    /** Localised purge date of an incomplete message, null when Android will keep it. */
    val purgeText: String?,
    val links: List<LinkedRow>,
    val siblings: List<LinkedRow>,
    val primary: PrimaryAction,
    val secondary: PrimaryAction,
    val canRelease: Boolean,
    val originator: String?,
    /** [originator] after the masking preference is applied, for labels. */
    val originatorText: String?,
    val packageName: String?,
    val text: String?,
    /** The family of the type: it picks the header icon. */
    val family: ClassFamily = ClassFamily.SYSTEM,
    /** "SIM 1", or null when the payload did not report a slot. */
    val simLabel: String? = null,
    /** What NightJar did with the message, for the header badge; null for a sent message and a delivery report. */
    val actionBadge: NjAction? = null,
    /** The header line: the masked sender and the time, or the time alone when there is no sender. */
    val senderLine: String = "",
    /** The Evidence card: PID, DCS, user data length, port and service centre. */
    val evidence: List<DetailFact> = emptyList(),
    /** Decoder fields with an error. The Evidence card shows one line for each. It shows no line when this is empty. */
    val formatErrors: List<String> = emptyList(),
    /** The anomaly rows of the Evidence card, in parser order. */
    val anomalies: List<AnomalyRow> = emptyList(),
    /** The other detection rules that matched, in rule order. */
    val extraMatches: List<ExtraMatchRow> = emptyList(),
    /** The "What happened" timeline, oldest step first. */
    val timeline: List<TimelineStep> = emptyList(),
    /** The action buttons, in screen order. */
    val buttons: List<DetailButton> = listOf(DetailButton.DELETE),
    /** Legacy debug flag (always false in current builds): the header shows a "Debug test" badge. */
    val debugTest: Boolean = false,
    /** What happened to this message. The header tag and the Result sentence both read it. */
    val outcome: MessageOutcome = MessageOutcome.UNKNOWN,
    /** The action a rule gave this message; null when no rule acted. */
    val ruleAction: RuleAction? = null,
    /** True when the app read the data again and changed the type that the module sent. */
    val typeCorrected: Boolean = false,
    /** True when the decoder found a format error in the message data. */
    val malformed: Boolean = false,
    /** The date and time of the message, for the header. */
    val timeText: String = "",
    /**
     * What the active preset or the user's rules do with this type of message now, as one or two sentences for the
     * Result section. Empty for a sent message and a delivery report, and when the rules cannot be read.
     */
    val policyText: String = "",
    /** True when [policyText] names Hold or Block, but the Blocking switch is off. */
    val policyNotEnforced: Boolean = false,
    /** The Addresses group after the sender: recipient, service centre, SIM with transport, and app. */
    val addresses: List<DetailFact> = emptyList(),
    /** The "UDH · WSP" group: port, content type, parts, the safety limit and the OTA command header. */
    val headers: List<DetailFact> = emptyList(),
    /** [policyText] as data: the action word and the preset name, for example "Block · Recommended". */
    val policyData: String = "",
    /** True when the sender is in the user's list of known senders. */
    val senderKnown: Boolean = false,
)

data class DetailUiState(
    val loading: Boolean = true,
    val deleted: Boolean = false,
    /** True when this screen deleted the message, so it confirms instead of popping for "deleted elsewhere". */
    val deletedHere: Boolean = false,
    val view: DetailView? = null,
    val showDeleteDialog: Boolean = false,
    val showReleaseDialog: Boolean = false,
    val showExpectedDialog: Boolean = false,
    val showTrustDialog: Boolean = false,
    val technicalExpanded: Boolean = false,
    val selectedField: DecodedNode? = null,
)

/**
 * What the detail flow combines for each emission: the message, the number masking, the delivery-report links and
 * the rules of the Protection screen.
 */
internal data class DetailInputs(
    val detail: MessageDetail?,
    val display: NumberDisplay,
    val delivery: DeliveryContext,
    val rules: ActiveRules?,
)

/** The rule snapshot and the Blocking switch, as the Protection screen reads them. */
internal data class ActiveRules(
    val config: RulesConfig,
    val blockingOn: Boolean,
)

/** One-off effects of Detail. */
sealed interface DetailEvent {
    data class Snack(
        val text: String,
    ) : DetailEvent

    /** A snackbar with an Undo action that removes the known originator it created. */
    data class SnackUndo(
        val text: String,
        val knownOriginatorId: Long,
    ) : DetailEvent

    data class Copy(
        val text: String,
    ) : DetailEvent

    data class OpenMessage(
        val messageId: Long,
    ) : DetailEvent

    data class OpenRule(
        val messageId: Long,
    ) : DetailEvent

    data object Deleted : DetailEvent
}

sealed interface DetailAction {
    data object ToggleStar : DetailAction

    data class MarkReviewed(
        val reviewed: Boolean,
    ) : DetailAction

    data object AutoReview : DetailAction

    data object CopyText : DetailAction

    data object CopyHex : DetailAction

    /** Copies the sender as the screen shows it, so the number display setting still applies. */
    data object CopySender : DetailAction

    data object AskDelete : DetailAction

    data object ConfirmDelete : DetailAction

    data object CancelDelete : DetailAction

    data object MarkExpected : DetailAction

    /** The chosen match mode; prefix marks the sender's number as the beginning of any originator. */
    data class ConfirmMarkExpected(
        val prefix: Boolean,
    ) : DetailAction

    data object CancelMarkExpected : DetailAction

    data class UndoMarkExpected(
        val id: Long,
    ) : DetailAction

    data object Release : DetailAction

    data object ConfirmRelease : DetailAction

    data object CancelRelease : DetailAction

    data object TrustApp : DetailAction

    data object ConfirmTrustApp : DetailAction

    data object CancelTrustApp : DetailAction

    data object OpenRule : DetailAction

    data class OpenMessage(
        val messageId: Long,
    ) : DetailAction

    data object ToggleTechnical : DetailAction

    data class SelectField(
        val node: DecodedNode?,
    ) : DetailAction
}

/** The two lists that an action of the detail screen adds to: known senders and trusted apps. */
class DetailLists
    @Inject
    constructor(
        val knownOriginators: KnownOriginatorRepository,
        val trustedPackages: TrustedPackageRepository,
    )

/**
 *
 * The stored [MessageDetail] is assembled once per emission; copy comes from [Explainer] with the same [EventFacts]
 * the notification used, so the detail screen cannot disagree with the alert the user tapped.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DetailViewModel
    @Inject
    constructor(
        savedState: SavedStateHandle,
        @ApplicationContext private val context: Context,
        private val messages: MessageRepository,
        private val lists: DetailLists,
        private val settings: SettingsStore,
        private val explainer: Explainer,
        private val viewBuilder: DetailViewBuilder,
        private val releasers: Set<@JvmSuppressWildcards QuarantineReleaser>,
        private val firewall: FirewallPort,
    ) : ViewModel() {
        private val target = MutableStateFlow<Long?>(savedState.get<Long>("messageId"))

        private val state = MutableStateFlow(DetailUiState())
        val uiState: StateFlow<DetailUiState> = state.asStateFlow()

        private val events = MutableSharedFlow<DetailEvent>(extraBufferCapacity = 8)
        val eventFlow: SharedFlow<DetailEvent> = events.asSharedFlow()

        /**
         * The active rules, from the port that the Protection screen reads, so both screens name the same action
         * and preset. The view is built again when the preset, a class action or the Blocking switch changes, so
         * the policy line of an open message stays true. The database and the preferences are read off the main
         * thread. Null when the rules cannot be read: the screen then shows the message without a policy line.
         */
        private val activeRules: Flow<ActiveRules?> =
            combine<RulesConfig, Boolean, ActiveRules?>(firewall.rules, firewall.blockingOn) { config, on -> ActiveRules(config, on) }
                .distinctUntilChanged()
                .catch { emit(null) }
                .flowOn(Dispatchers.IO)

        init {
            viewModelScope.launch {
                target
                    .filterNotNull()
                    .distinctUntilChanged()
                    .flatMapLatest { id ->
                        // Masking is a render-time decision: the view is rebuilt when `privacy.maskNumbers` changes, so
                        // turning it on also covers a message that is already open.
                        combine(
                            messages.observe(id),
                            settings.settings.map { it.maskNumbers }.distinctUntilChanged(),
                            messages.observeDeliveryContext(id),
                            activeRules,
                        ) { detail, mask, delivery, rules ->
                            DetailInputs(detail, NumberDisplay.forSetting(mask), delivery, rules)
                        }
                    }.collect { inputs ->
                        val detail = inputs.detail
                        if (detail == null) {
                            state.update { it.copy(loading = false, deleted = true, view = null) }
                        } else {
                            val known =
                                detail.originator?.let {
                                    runCatching { lists.knownOriginators.isKnown(it) }.getOrDefault(false)
                                } ?: false
                            // Decoding every PDU is CPU work that has no place on the main thread.
                            val view = withContext(Dispatchers.Default) { viewBuilder.build(detail, known, inputs, releasers.isNotEmpty()) }
                            state.update {
                                it.copy(
                                    loading = false,
                                    deleted = false,
                                    deletedHere = false,
                                    view = view,
                                    selectedField = null,
                                )
                            }
                        }
                    }
            }
        }

        /** Points the ViewModel at a message; the two-pane detail reuses one ViewModel per selection. */
        fun open(messageId: Long) {
            if (target.value != messageId) {
                state.value = DetailUiState()
                target.value = messageId
            }
        }

        fun onAction(action: DetailAction) {
            // Undo outlives the dialog and only needs the id it captured when the entry was created.
            if (action is DetailAction.UndoMarkExpected) {
                undoMarkExpected(action.id)
                return
            }
            val view = state.value.view ?: return
            // Three families, one `when` each: a single dispatch over every action grew past the complexity limit and
            // hid which actions touch the database, which only open a dialog, and which only leave the screen.
            if (onDialogAction(action, view)) return
            if (onMessageAction(action, view)) return
            onScreenAction(action, view)
        }

        /** Dialog open/confirm/cancel actions. Returns false when [action] belongs to another family. */
        private fun onDialogAction(
            action: DetailAction,
            view: DetailView,
        ): Boolean =
            when (action) {
                DetailAction.AskDelete -> {
                    state.update { it.copy(showDeleteDialog = true) }
                    true
                }

                DetailAction.CancelDelete -> {
                    state.update { it.copy(showDeleteDialog = false) }
                    true
                }

                DetailAction.MarkExpected -> {
                    if (view.originator != null) state.update { it.copy(showExpectedDialog = true) }
                    true
                }

                is DetailAction.ConfirmMarkExpected -> {
                    state.update { it.copy(showExpectedDialog = false) }
                    markExpected(view, action.prefix)
                    true
                }

                DetailAction.CancelMarkExpected -> {
                    state.update { it.copy(showExpectedDialog = false) }
                    true
                }

                DetailAction.Release -> {
                    if (view.canRelease) state.update { it.copy(showReleaseDialog = true) }
                    true
                }

                DetailAction.ConfirmRelease -> {
                    state.update { it.copy(showReleaseDialog = false) }
                    release(view)
                    true
                }

                DetailAction.CancelRelease -> {
                    state.update { it.copy(showReleaseDialog = false) }
                    true
                }

                DetailAction.TrustApp -> {
                    if (view.packageName != null) state.update { it.copy(showTrustDialog = true) }
                    true
                }

                DetailAction.ConfirmTrustApp -> {
                    state.update { it.copy(showTrustDialog = false) }
                    trustApp(view)
                    true
                }

                DetailAction.CancelTrustApp -> {
                    state.update { it.copy(showTrustDialog = false) }
                    true
                }

                else -> {
                    false
                }
            }

        /** Actions that write to the database. Returns false when [action] belongs to another family. */
        private fun onMessageAction(
            action: DetailAction,
            view: DetailView,
        ): Boolean =
            when (action) {
                DetailAction.ToggleStar -> {
                    viewModelScope.launch { messages.setStarred(listOf(view.id), !view.isStarred) }
                    true
                }

                is DetailAction.MarkReviewed -> {
                    viewModelScope.launch { messages.markReviewed(listOf(view.id), action.reviewed) }
                    true
                }

                DetailAction.AutoReview -> {
                    viewModelScope.launch {
                        if (settings.current().autoReview && !view.isReviewed) messages.markReviewed(listOf(view.id), true)
                    }
                    true
                }

                DetailAction.ConfirmDelete -> {
                    viewModelScope.launch {
                        // The flag keeps the screen from being popped twice by the "deleted elsewhere" path.
                        state.update { it.copy(showDeleteDialog = false, deletedHere = true) }
                        messages.delete(listOf(view.id))
                        events.emit(DetailEvent.Deleted)
                    }
                    true
                }

                else -> {
                    false
                }
            }

        /** Copy, navigation and disclosure actions: no database write, no dialog. */
        private fun onScreenAction(
            action: DetailAction,
            view: DetailView,
        ) {
            when (action) {
                DetailAction.CopyText -> {
                    view.text?.let { text -> viewModelScope.launch { events.emit(DetailEvent.Copy(text)) } }
                }

                DetailAction.CopyHex -> {
                    viewModelScope.launch { events.emit(DetailEvent.Copy(view.hex)) }
                }

                DetailAction.CopySender -> {
                    view.originatorText?.takeIf { it.isNotBlank() }?.let { sender ->
                        viewModelScope.launch { events.emit(DetailEvent.Copy(sender)) }
                    }
                }

                DetailAction.OpenRule -> {
                    viewModelScope.launch { events.emit(DetailEvent.OpenRule(view.id)) }
                }

                is DetailAction.OpenMessage -> {
                    viewModelScope.launch { events.emit(DetailEvent.OpenMessage(action.messageId)) }
                }

                DetailAction.ToggleTechnical -> {
                    state.update { it.copy(technicalExpanded = !it.technicalExpanded) }
                }

                is DetailAction.SelectField -> {
                    state.update { it.copy(selectedField = action.node) }
                }

                else -> {
                    Unit
                }
            }
        }

        /** Exact or prefix match, with a snackbar Undo that removes the entry again. */
        private fun markExpected(
            view: DetailView,
            prefix: Boolean,
        ) {
            val originator = view.originator ?: return
            viewModelScope.launch {
                val added =
                    runCatching {
                        lists.knownOriginators.add(
                            originator,
                            if (prefix) KnownOriginatorKind.PREFIX else KnownOriginatorKind.EXACT,
                        )
                    }.getOrNull()
                // A failed write must not say "marked as expected": the sender would keep alerting with no explanation.
                if (added == null) {
                    events.emit(DetailEvent.Snack(context.getString(R.string.detail_save_failed)))
                } else {
                    events.emit(DetailEvent.SnackUndo(context.getString(R.string.detail_marked_expected), added.id))
                }
            }
        }

        private fun undoMarkExpected(id: Long) {
            viewModelScope.launch {
                runCatching { lists.knownOriginators.remove(id) }
                events.emit(DetailEvent.Snack(context.getString(R.string.detail_mark_expected_undone)))
            }
        }

        private fun trustApp(view: DetailView) {
            val pkg = view.packageName ?: return
            // Store the app label too. appName gives the package name back when the app has no label.
            val label = explainer.appName(pkg).takeIf { it != pkg }
            viewModelScope.launch {
                val saved = runCatching { lists.trustedPackages.add(pkg, label) }.isSuccess
                events.emit(DetailEvent.Snack(context.getString(if (saved) R.string.detail_trusted else R.string.detail_save_failed)))
            }
        }

        /**
         * → re-injection through the payload (05); honest failure when nothing is bound. A released message
         * is marked released at once, so the screen leaves the held state without waiting for the payload event. A
         * failure shows the text of its code, never the code (APPDATA-X03). When the release cannot run at all, the
         * text gives the cause and the next action ([ReleaseBlocker]).
         */
        private fun release(view: DetailView) {
            viewModelScope.launch {
                when (val attempt = attemptRelease(releasers, view.id) { refreshedProtection() }) {
                    ReleaseAttempt.Released -> {
                        runCatching { messages.setQuarantineState(view.id, quarantined = false) }
                            .onFailure { if (it is CancellationException) throw it }
                        events.emit(DetailEvent.Snack(context.getString(R.string.detail_released)))
                    }

                    is ReleaseAttempt.NotReleased -> {
                        events.emit(DetailEvent.Snack(context.getString(attempt.text)))
                    }
                }
            }
        }

        /**
         * The protection report, read again after a failed release. It tells the two causes of "no connection" apart
         * ([attemptRelease]): the module is not active in this boot, or only this app process lost its connection. A
         * failed refresh keeps the previous report.
         */
        private suspend fun refreshedProtection(): ProtectionReport? {
            runCatching { firewall.refreshProtection() }.onFailure { if (it is CancellationException) throw it }
            return firewall.protection.value
        }
    }
