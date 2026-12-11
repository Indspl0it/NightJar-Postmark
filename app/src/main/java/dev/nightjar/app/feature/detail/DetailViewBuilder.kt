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

/**
 * Builds the [DetailView] of a stored message: the decoded fields, the facts, the timeline and the copy.
 *
 * The copy comes from [Explainer] with the same [EventFacts] the notification used, so the detail screen cannot
 * disagree with the alert the user tapped. The class holds no state of the screen, so the ViewModel can call it off the
 * main thread.
 */
class DetailViewBuilder
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val explainer: Explainer,
        private val dates: DateFormatter,
    ) {
        private val timeFormat: DateTimeFormatter =
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())

        /** The time of a timeline step, with seconds. */
        private val clockFormat: DateTimeFormatter =
            DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())

        /**
         * The view of [detail] for [inputs]. [known] says that the sender is in the known senders list.
         * [releaserBound] says that a release can reach the phone service.
         */
        internal fun build(
            detail: MessageDetail,
            known: Boolean,
            inputs: DetailInputs,
            releaserBound: Boolean,
        ): DetailView = detail.toView(known, inputs, releaserBound)

        private fun MessageDetail.toView(
            known: Boolean,
            inputs: DetailInputs,
            releaserBound: Boolean,
        ): DetailView {
            val display = inputs.display
            val delivery = inputs.delivery
            val rules = inputs.rules
            val event = toEventFacts()
            val profile = ClassRegistry.of(classId)
            // Release shows only with a bound releaser and a releasable class.
            val releasable = canRelease(isQuarantined, ClassRegistry.isReleasable(classId), releaserBound)
            val raw = rawBytes(pdus)
            val decoded =
                buildList {
                    var base = 0
                    pdus.forEachIndexed { index, pdu ->
                        val nodes = flattenFields(decodePdu(pdu, direction))
                        if (pdus.size > 1) {
                            add(
                                DecodedNode(
                                    context.getString(R.string.detail_part, index + 1),
                                    null,
                                    base,
                                    pdu.bytes.size,
                                    0,
                                    null,
                                ),
                            )
                            addAll(nodes.map { it.copy(offset = it.offset + base, depth = it.depth + 1) })
                        } else {
                            addAll(nodes)
                        }
                        base += pdu.bytes.size
                    }
                }
            val evidence = evidenceOf(decoded)
            val storedTrace = trace
            val isReport = delivery.status != null || delivery.reportOf != null
            // One outcome for the header tag, the badge, the timeline dot and the Result section.
            val outcome = messageOutcomeOf(event, isQuarantined, isReport)
            val ruleAction = ruleActionOf(verdict, ruleId != null, direction, outcome == MessageOutcome.REPORT)
            val policy =
                rules
                    ?.takeIf { hasClassPolicy(direction, outcome) }
                    ?.let { detailPolicyOf(it.config, classId, it.blockingOn) }
            val pipeline = traceRows(storedTrace.map { Triple(it.stage, it.tNanos, it.detail) })
            val traceRowsList = traceWithResult(context, pipeline, ackResult, explainer.fateText(event))
            return DetailView(
                id = id,
                eventId = eventId,
                // Re-worded from the event, so a row stored under the old title reads like a new one.
                title = explainer.title(event),
                classId = classId,
                severity = severity,
                isQuarantined = isQuarantined,
                isStarred = isStarred,
                isReviewed = isReviewed,
                explanation = explainer.explanation(event),
                detections = detections.map { it.summary },
                facts = facts(event, known, display),
                fateText = explainer.fateText(event),
                raw = raw,
                hex = raw.joinToString("") { "%02X".format(it) },
                decoded = decoded,
                trace = traceRowsList,
                parts = arriveRows(parts, receivedAtWall),
                partsWaiting = partsWaiting(partsTotal, partsHave),
                purgeText = purgeAt?.let { dates.date(it) },
                links = listOfNotNull(releasedFrom).map { it.toLinked() } + releasedTo.map { it.toLinked() },
                siblings = siblings.map { it.toLinked() },
                primary =
                    if (isQuarantined) {
                        if (releasable) PrimaryAction.RELEASE else PrimaryAction.NONE
                    } else {
                        profile.primary
                    },
                secondary = profile.secondary,
                canRelease = releasable,
                originator = originator,
                originatorText = formatNumber(originator, display),
                // The app that trust covers, chosen like the classifier chooses it (null hides "Trust app").
                packageName = TrustedApps.target(direction, classId, callingPackage, consumerPackage),
                text = textBody,
                family = profile.family,
                simLabel = if (slot >= 0) context.getString(R.string.detail_sim_slot, slot + 1) else null,
                actionBadge = actionBadgeOf(outcome),
                senderLine = senderLine(formatNumber(originator, display), receivedAtWall),
                evidence = evidenceRows(evidence),
                formatErrors =
                    evidence.formatErrors.map { context.getString(R.string.detail_x_format_error, it.field, it.message) },
                anomalies = anomalyRows(anomalies, severity) { context.getString(it) },
                extraMatches = extraMatchRows(event),
                timeline = timelineOf(this, event, delivery, outcome, ruleAction),
                buttons = detailButtonsFor(isQuarantined, releasable, direction, fate, !EnforcementMatrix.noOwnEnforcementPoint(classId)),
                debugTest = debugInjected,
                outcome = outcome,
                ruleAction = ruleAction,
                typeCorrected =
                    storedTrace.any { it.stage == dev.nightjar.app.domain.ingest.PayloadParseReconciler.TRACE_STAGE },
                malformed = evidence.formatErrors.isNotEmpty(),
                timeText = formatDateTime(receivedAtWall),
                policyText = policy?.let { policyLine(it, outcome, ruleAction) }.orEmpty(),
                policyNotEnforced = policy?.notEnforced == true,
                addresses = addressRowsOf(context, this, simText(event), display),
                headers = headerRowsOf(context, this) + otaHeaderRows(simOtaHeader),
                policyData = policy?.let { policyDataOf(context, it) }.orEmpty(),
                senderKnown = known,
            )
        }

        /**
         * The policy line of the Result section: what the active preset or the user's rules do with this type now.
         * A second sentence follows when that action is not what happened to this message ([policyDiffers]). Both
         * sentences come from [Explainer], so the wording is the same on every screen that states a policy.
         */
        private fun policyLine(
            policy: DetailPolicy,
            outcome: MessageOutcome,
            ruleAction: RuleAction?,
        ): String {
            val presetName = presetNameRes(policy.preset)?.let { context.getString(it) }
            val sentence = explainer.policyText(null, policy.toClassPolicy(presetName))
            return if (policyDiffers(policy.action, outcome, ruleAction)) {
                sentence + " " + explainer.render(TextKey.EXP_POLICY_DIFFERS)
            } else {
                sentence
            }
        }

        /**
         * "Other matching types": each entry gets the title that its class and subtype would give. An entry for a
         * class that this app does not know, or a title that fails, shows the entry as it came.
         */
        private fun extraMatchRows(event: EventFacts): List<ExtraMatchRow> =
            event.extraSubtypes.distinct().map { entry ->
                val match = ExtraSubtype.parse(entry, event.classId)
                val title =
                    match.classId?.let { classId ->
                        runCatching {
                            explainer.title(
                                event.copy(
                                    classId = classId,
                                    subtype = match.subtype,
                                    extraSubtypes = emptyList(),
                                    anomalies = emptyList(),
                                ),
                            )
                        }.getOrNull()
                    }
                ExtraMatchRow(text = title?.takeIf { it.isNotBlank() } ?: entry, code = entry)
            }

        private fun senderLine(
            sender: String?,
            wallMs: Long,
        ): String {
            val time = formatDateTime(wallMs)
            return if (sender.isNullOrBlank()) time else context.getString(R.string.detail_from_line, sender, time)
        }

        /** The TPDU rows: PID, DCS and the user data length. The port and the service centre have their own groups. */
        private fun evidenceRows(evidence: Evidence): List<DetailFact> {
            // A field without a real value has no row. There is no "None" row.
            return factsWithValue(
                listOfNotNull(
                    evidence.pid?.let { DetailFact(context.getString(R.string.v2det_k_pid), it, mono = true) },
                    evidence.dcs?.let { DetailFact(context.getString(R.string.v2det_k_dcs), it, mono = true) },
                    evidence.udl?.let { DetailFact(context.getString(R.string.v2det_k_udl), it, mono = true) },
                ),
            )
        }

        /**
         * The OTA command header of a SIM data download, one row per field in payload order. The
         * field names (CPL, CHL, SPI, KIC, KID, TAR, CNTR, in upper case) are the 3GPP TS 31.115 names, so they are not
         * translated.
         */
        private fun otaHeaderRows(header: Map<String, String>): List<DetailFact> =
            header.filterValues { isRealValue(it) }.map { (field, value) ->
                DetailFact(
                    label = context.getString(R.string.detail_ota_field, field.uppercase(Locale.ROOT)),
                    value = value,
                    mono = true,
                )
            }

        /**
         * The "What happened" timeline: what the phone service did, the class, the outcome and the delivery reports. A sent message
         * lists its reports. A delivery report has its status and a link back to its sent message.
         */
        private fun timelineOf(
            detail: MessageDetail,
            event: EventFacts,
            delivery: DeliveryContext,
            outcome: MessageOutcome,
            ruleAction: RuleAction?,
        ): List<TimelineStep> {
            val at = clockFormat.format(Instant.ofEpochMilli(detail.receivedAtWall))
            val out = detail.direction == Direction.OUT
            val reportLabel = context.getString(R.string.v2det_tl_report)
            return buildList {
                add(
                    TimelineStep(
                        text = context.getString(if (out) R.string.detail_x_tl_sent else R.string.detail_x_tl_received),
                        time = at,
                        tone = TimelineTone.INFO,
                        label = context.getString(if (out) R.string.v2det_tl_sent else R.string.v2det_tl_received),
                        data = transportText(detail.transport),
                    ),
                )
                add(
                    TimelineStep(
                        text = context.getString(R.string.detail_x_tl_classified, explainer.title(event)),
                        time = at,
                        tone = TimelineTone.INFO,
                        label = context.getString(R.string.v2det_tl_classified),
                        data = detail.classId.name,
                    ),
                )
                // A rule step only when a rule acted. "No effect" marks a Block or Hold that the phone did not obey.
                ruleAction?.let { action ->
                    val word = context.getString(action.word)
                    add(
                        TimelineStep(
                            text = context.getString(R.string.md_rule_action, word),
                            time = at,
                            tone = TimelineTone.INFO,
                            label = context.getString(R.string.v2det_tl_rule),
                            data =
                                listOfNotNull(
                                    word,
                                    context.getString(R.string.v2det_no_effect).takeIf { ruleHadNoEffect(action, outcome) },
                                ).joinToString(DATA_SEPARATOR),
                        ),
                    )
                }
                add(
                    TimelineStep(
                        text = explainer.fateText(event),
                        time = at,
                        tone = outcomeTone(outcome),
                        label = context.getString(outcome.word),
                        data = detail.fate.name,
                    ),
                )
                delivery.status?.let {
                    add(TimelineStep(reportText(it), at, reportTone(it), label = reportLabel, data = context.getString(reportWordRes(it))))
                }
                delivery.reportOf?.let {
                    add(
                        TimelineStep(
                            text = context.getString(R.string.detail_x_tl_report_of),
                            time = at,
                            tone = TimelineTone.INFO,
                            linkId = it,
                            label = context.getString(R.string.v2det_tl_report_of),
                        ),
                    )
                }
                delivery.reports.forEach { report ->
                    val time = clockFormat.format(Instant.ofEpochMilli(report.receivedAtWall))
                    add(
                        TimelineStep(
                            text = reportText(report.status),
                            time = time,
                            tone = reportTone(report.status),
                            linkId = report.id,
                            label = reportLabel,
                            data = context.getString(reportWordRes(report.status)),
                        ),
                    )
                }
            }
        }

        private fun reportText(status: String?): String =
            context.getString(
                when (status) {
                    STATUS_DELIVERED -> R.string.detail_x_tl_report_delivered
                    STATUS_PENDING -> R.string.detail_x_tl_report_pending
                    STATUS_FAILED -> R.string.detail_x_tl_report_failed
                    else -> R.string.detail_x_tl_report_unknown
                },
            )

        private fun MessageDetail.facts(
            event: EventFacts,
            known: Boolean,
            display: NumberDisplay,
        ): List<DetailFact> {
            val out = ArrayList<DetailFact>(10)

            fun add(
                labelRes: Int,
                value: String?,
                full: Boolean = false,
            ) {
                if (!value.isNullOrBlank()) out += DetailFact(context.getString(labelRes), value, full = full)
            }
            debugTestFact(
                debugInjected,
                context.getString(R.string.detail_debug_label),
                context.getString(R.string.detail_debug_text),
            )?.let { out += it }
            add(
                R.string.detail_from,
                formatNumber(originator, display)?.let {
                    if (known) "$it (${context.getString(R.string.detail_known)})" else it
                },
            )
            // A sent message: its raw recipient, masked like every other number.
            add(R.string.detail_to, formatNumber(destination, display))
            add(R.string.detail_smsc, formatNumber(smsc, display))
            add(R.string.detail_sim, simText(event))
            add(R.string.detail_received, formatDateTime(receivedAtWall))
            add(R.string.detail_sent_by, consumerPackage)
            add(R.string.detail_port, destPort?.toString())
            add(R.string.detail_content_type, contentType)
            add(R.string.detail_message_text, textBody, full = true)
            // The fate detail keys reach the text through Explainer (EventFacts.fateDetail); raw JSON is never shown.
            add(R.string.detail_what_happened, explainer.fateText(event), full = true)
            // A guard changed the rule action; show both actions and the payload's reason.
            clampedFrom?.let { from ->
                add(
                    R.string.detail_clamp_label,
                    context.getString(
                        R.string.detail_clamp,
                        context.getString(verdictLabelRes(from)),
                        context.getString(verdictLabelRes(verdict)),
                    ),
                    full = true,
                )
                clampReason?.takeIf { it.isNotBlank() }?.let { reason ->
                    out += DetailFact(context.getString(R.string.detail_clamp_reason), reason, mono = true)
                }
            }
            return out
        }

        /** The SIM of the message and its transport on one line. */
        private fun MessageDetail.simText(event: EventFacts): String =
            listOfNotNull(explainer.sim(event).ifEmpty { null }, transportText(transport)).joinToString(DATA_SEPARATOR)

        /** The wire enum is never rendered; every transport has a localised name. */
        private fun transportText(transport: Transport): String =
            context.getString(
                when (transport) {
                    Transport.CS -> R.string.detail_transport_cs
                    Transport.IMS -> R.string.detail_transport_ims
                    Transport.CB -> R.string.detail_transport_cb
                    Transport.INJECTED -> R.string.detail_transport_injected
                    Transport.MO_CS -> R.string.detail_transport_mo_cs
                    Transport.MO_IMS -> R.string.detail_transport_mo_ims
                },
            )

        private fun MessageDetail.toEventFacts(): EventFacts =
            EventFacts(
                eventId = eventId,
                direction = direction,
                transport = transport,
                source = source,
                classId = classId,
                fate = fate,
                receivedAtWallMs = receivedAtWall,
                revision = revision,
                subId = subId,
                slot = slot,
                carrierName = carrierName,
                originator = originator,
                destination = destination,
                smsc = smsc,
                destPort = destPort,
                contentType = contentType,
                text = textBody,
                callingPackage = callingPackage,
                persistFlag = persistFlag,
                fateDetail =
                    fateDetailMap(fateDetail) +
                        listOfNotNull(consumerPackage?.let { EventFacts.FATE_DETAIL_PACKAGE to it }),
                verdict = verdict,
                ruleId = ruleId,
                buildFingerprint = buildFingerprint,
                payloadVersion = payloadVersion,
                concat = if (partsTotal > 1) ConcatInfo(ref = concatRef ?: 0, total = partsTotal, have = partsHave) else null,
                cb = cbInfoOf(this),
                // Null means the payload did not report it: the EventFacts defaults (not roaming, unlocked) apply.
                roaming = roaming ?: false,
                userUnlocked = userUnlocked ?: true,
                flags = EventFlags(selfTest = isSelfTest, replay = isReplay, debug = debugInjected),
                subtype = subtype,
                extraSubtypes = extraSubtypes,
                anomalies = anomalies,
            )

        /**
         * The stored `fateDetail` JSON object as text values, the form [EventFacts.fateDetail] has at ingest. Bad JSON
         * gives no keys.
         */
        private fun fateDetailMap(json: String?): Map<String, String> {
            if (json.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(json)
                obj.keys().asSequence().associateWith { key -> obj.opt(key)?.toString().orEmpty() }
            }.getOrDefault(emptyMap())
        }

        /**
         * The CB header of a cell broadcast, so the explanation can name the channel. The stored message id and
         * serial come first; the page numbers come from the first stored page. Null for any other message, or
         * when neither the row nor the page gives a message id.
         */
        private fun cbInfoOf(detail: MessageDetail): CbInfo? {
            if (detail.transport != Transport.CB) return null
            val page = detail.pdus.minByOrNull { it.partNo }?.let { CbPage.of(it.bytes, it.format) } ?: CbPage.UNKNOWN
            val messageId = detail.cbMessageId ?: page.messageId.takeIf { it >= 0 } ?: return null
            return CbInfo(
                serial = detail.cbSerial ?: page.serial,
                messageId = messageId,
                page = page.page,
                pages = page.pages,
                emergency = page.emergency || CbChannels.isEmergency(messageId),
            )
        }

        private fun formatDateTime(wallMs: Long): String =
            DateTimeFormatter
                .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(wallMs))

        private fun arriveRows(
            parts: List<PartArrival>,
            receivedAtWall: Long,
        ): List<PartRow> =
            parts.mapIndexed { index, part ->
                PartRow(index + 1, timeFormat.format(Instant.ofEpochMilli(receivedAtOf(part, parts, receivedAtWall))))
            }

        /** Part timestamps are elapsed nanos; the UI shows them relative to the first part. */
        private fun receivedAtOf(
            part: PartArrival,
            parts: List<PartArrival>,
            receivedAtWall: Long,
        ): Long {
            val base = parts.minOfOrNull { it.tNs } ?: part.tNs
            return receivedAtWall + (part.tNs - base) / 1_000_000
        }

        private fun MessageLink.toLinked(): LinkedRow =
            LinkedRow(
                id = id,
                title = title,
                caption = dates.date(receivedAtWall),
            )
    }
