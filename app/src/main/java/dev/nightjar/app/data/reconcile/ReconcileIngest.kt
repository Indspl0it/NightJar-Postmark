package dev.nightjar.app.data.reconcile

import dev.nightjar.app.core.ipc.EventJson
import dev.nightjar.app.core.ipc.PduText
import dev.nightjar.app.data.db.MessageDao
import dev.nightjar.app.data.db.MessageEntity
import dev.nightjar.app.data.db.PduDao
import dev.nightjar.app.data.repository.IncomingEvent
import dev.nightjar.app.data.repository.PduPayload
import dev.nightjar.app.data.repository.TracePayload
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.ingest.PayloadParseReconciler
import dev.nightjar.app.domain.known.KnownOriginatorMatcher
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Wire
import org.json.JSONArray
import org.json.JSONObject

/** One part of a set that the app put together: the event the module sent for it and its PDU. */
data class ConcatMember(
    val seq: Int,
    val tNs: Long,
    /** The event id the module gave this part. A retry of the part is found by it. */
    val eventId: String,
    /** The highest revision of [eventId] that was folded. */
    val revision: Int,
    val pdu: PduPayload,
)

/** A row that holds the parts of one set, as far as the fold needs it. */
data class ConcatGroup(
    val eventId: String,
    val receivedAtWall: Long,
    val receivedAtElapsedNs: Long,
    val modemTs: Long?,
    val members: List<ConcatMember>,
)

/** The identity of a set: the same fields as the group key of the module (radio, originator, reference, total). */
data class ConcatKey(
    val subId: Int,
    val slot: Int,
    val originatorNorm: String?,
    val concatRef: Int,
    val partsTotal: Int,
)

/** Finds the stored rows that can take a part with [key] that arrived at [atWallMs], newest first. */
fun interface ConcatGroupLookup {
    suspend fun candidates(
        key: ConcatKey,
        atWallMs: Long,
    ): List<ConcatGroup>

    companion object {
        /** No stored rows: parts fold only inside one batch. */
        val NONE = ConcatGroupLookup { _, _ -> emptyList() }
    }
}

/**
 * Corrects events that the module classified as malformed although the PDU is correct
 * ([PayloadParseReconciler]), and puts the corrected parts of a concatenated message into one row.
 *
 * It runs between [EventJson] parsing and `MessageStore.upsertBatch`, like `CbIngest`, so the store keeps its plain
 * upsert contract. Every other event passes through untouched and in order.
 *
 * A corrected event keeps what the module did with the message: verdict, rule, fate and fate detail are history.
 * The class, subtype, anomalies, title, originator, SMSC, port, text and concatenation fields come from the app's read.
 * A trace step with stage [PayloadParseReconciler.TRACE_STAGE] records the class and subtype that the module sent.
 *
 * Concatenated parts: the module sends a wrongly classified part as its own event, so the app groups the parts with
 * the group key of the module (subscription, slot, originator, reference, total). The row of a set has the event id of
 * the part that opened it. Its revision is the sum of the revisions of its member events, so a new part or a higher
 * revision of a member updates the row, and a retry of a part that the row already has is a duplicate. The row shows
 * the envelope (fate, verdict, trace) of the member event that arrived last and the receive time of the first one,
 * as a set that the module groups does.
 */
class ReconcileIngest(
    private val titles: Explainer,
    private val groups: ConcatGroupLookup = ConcatGroupLookup.NONE,
) {
    /** Rewrites the candidate events of one batch; returns the batch to persist, in the same order. */
    suspend fun prepare(events: List<IncomingEvent>): List<IncomingEvent> {
        if (events.none { isCandidate(it) }) return events
        // The groups that this batch already changed: the store has not seen them yet.
        val inBatch = HashMap<ConcatKey, MutableList<ConcatGroup>>()
        val out = ArrayList<IncomingEvent>(events.size)
        for (event in events) {
            out += if (isCandidate(event)) reconcile(event, inBatch) else event
        }
        return out
    }

    private fun isCandidate(event: IncomingEvent): Boolean =
        PayloadParseReconciler.isCandidate(event.classId, event.pdus.firstOrNull()?.format, event.pdus.size)

    private suspend fun reconcile(
        event: IncomingEvent,
        inBatch: MutableMap<ConcatKey, MutableList<ConcatGroup>>,
    ): IncomingEvent {
        val pdu = event.pdus.first()
        val read = PayloadParseReconciler.reparse(event.classId, pdu.format, pdu.bytes, event.contentType) ?: return event
        val corrected = corrected(event, read)
        return if (read.isConcatPart) fold(corrected, read, pdu, inBatch) else withText(corrected, listOf(pdu))
    }

    /** [event] with the fields of the app's read. The text and the part fields are set by the caller. */
    private fun corrected(
        event: IncomingEvent,
        read: PayloadParseReconciler.Reparse,
    ): IncomingEvent {
        val base =
            event.copy(
                classId = read.classId.wire(),
                subtype = read.subtype,
                extraSubtypes = read.extraSubtypes,
                anomalies = emptyList(),
                originator = read.originator,
                smsc = read.smsc,
                destPort = read.destPort,
                contentType = read.contentType,
                concatRef = read.concatRef,
                partsTotal = read.concatTotal,
                partsHave = 1,
                severity = ClassRegistry.defaultSeverity(read.classId, read.subtype, null).wire(),
                // The user's override, when there is one, is kept by the store; the pipeline decides the rest.
                detectorSeverity = null,
                trace = withReparseStep(event),
            )
        return base.copy(title = title(base, read.classId))
    }

    private fun title(
        event: IncomingEvent,
        classId: ClassId,
    ): String =
        runCatching {
            titles.title(
                EventJson.factsFor(
                    EventJson.EventJsonFields(
                        classId = classId,
                        originator = event.originator,
                        destination = event.destination,
                        destPort = event.destPort,
                        contentType = event.contentType,
                        callingPackage = event.callingPackage,
                        consumerPackage = event.consumerPackage,
                        direction = Wire.parse(Direction::class.java, event.direction, Direction.IN),
                        subtype = event.subtype,
                        extraSubtypes = event.extraSubtypes,
                    ),
                ),
            )
        }.getOrElse { classId.wire() }

    /** The trace of [event] plus the step that names the module's class; a trace that has the step stays as it is. */
    private fun withReparseStep(event: IncomingEvent): List<TracePayload> {
        if (event.trace.any { it.stage == PayloadParseReconciler.TRACE_STAGE }) return event.trace
        val last = event.trace.maxByOrNull { it.seq }
        val detail = "from=" + event.classId + (event.subtype?.let { "/$it" } ?: "")
        return event.trace +
            TracePayload(
                seq = (last?.seq ?: 0) + 1,
                stage = PayloadParseReconciler.TRACE_STAGE,
                tNs = last?.tNs ?: event.receivedAtElapsedNs,
                detail = detail,
            )
    }

    /**
     * The text of [pdus] on [event], with the rule of ingest: a normal SMS that the user's SMS app shows keeps no
     * text in this app.
     */
    private fun withText(
        event: IncomingEvent,
        pdus: List<PduPayload>,
    ): IncomingEvent {
        // The stored direction of the event tells the decoder the framing: a sent TPDU has no SMSC address in front.
        // A direction that this app does not know gives null, and the decoder chooses the framing from the bytes.
        val direction = Wire.parse(Direction::class.java, event.direction, null)
        val decoded = PduText.decode(pdus.map { it.bytes }, pdus.first().format, direction)
        val keep = !(event.classId == ClassId.NORMAL.wire() && event.fate == Fate.SHOWN.wire())
        val text = if (keep) decoded.text else null
        return event.copy(
            textBody = text,
            textPreview = EventJson.preview(text),
            modemTs = decoded.modemTs ?: event.modemTs,
            pdus = pdus,
        )
    }

    private suspend fun fold(
        event: IncomingEvent,
        read: PayloadParseReconciler.Reparse,
        pdu: PduPayload,
        inBatch: MutableMap<ConcatKey, MutableList<ConcatGroup>>,
    ): IncomingEvent {
        val key =
            ConcatKey(
                subId = event.subId,
                slot = event.slot,
                originatorNorm = KnownOriginatorMatcher.normalize(event.originator),
                concatRef = read.concatRef ?: return withText(event, listOf(pdu)),
                partsTotal = read.concatTotal,
            )
        val known = inBatch.getOrPut(key) { groups.candidates(key, event.receivedAtWall).toMutableList() }
        val member =
            ConcatMember(read.concatSeq, event.receivedAtElapsedNs, event.eventId, event.revision, pdu.copy(partNo = read.concatSeq))
        // A retry or a later revision of a part goes to the row that has the part. A new part goes to the newest row
        // that still waits for this sequence number. A sequence number that every row has opens a new set: the
        // sender used the reference again.
        val index =
            known
                .indexOfFirst { g -> g.members.any { it.eventId == event.eventId } }
                .takeIf { it >= 0 }
                ?: known.indexOfFirst { g -> g.members.none { it.seq == member.seq } }
        val joined =
            if (index < 0) {
                ConcatGroup(event.eventId, event.receivedAtWall, event.receivedAtElapsedNs, null, listOf(member))
            } else {
                val current = known[index]
                val earlier = current.members.firstOrNull { it.eventId == event.eventId }
                val merged =
                    if (earlier == null) {
                        current.members + member
                    } else {
                        // The first PDU of a part stays, as in the module's group; only the revision moves on.
                        current.members.map { if (it === earlier) it.copy(revision = maxOf(it.revision, member.revision)) else it }
                    }
                current.copy(members = merged.sortedBy { it.seq })
            }
        // The row has the receive time of the part that arrived first, also when a later batch brings an earlier part.
        val group =
            if (event.receivedAtWall < joined.receivedAtWall) {
                joined.copy(receivedAtWall = event.receivedAtWall, receivedAtElapsedNs = event.receivedAtElapsedNs)
            } else {
                joined
            }
        if (index < 0) known.add(0, group) else known[index] = group

        val folded =
            event.copy(
                eventId = group.eventId,
                revision = group.members.sumOf { it.revision.coerceAtLeast(1) },
                partsHave = group.members.size,
                partsJson = partsJson(group.members),
                receivedAtWall = group.receivedAtWall,
                receivedAtElapsedNs = group.receivedAtElapsedNs,
            )
        return withText(folded, group.members.map { it.pdu })
    }

    companion object {
        /**
         * A part joins a set only when it arrived within this time of the first part. The module drops an incomplete
         * set after the same time, and a sender can use a reference again after it.
         */
        const val GROUP_WINDOW_MS = 24L * 60 * 60 * 1000

        /** Stored rows read for one part. A sender does not have more open sets with one reference and total. */
        const val CANDIDATE_LIMIT = 8

        private const val KEY_SEQ = "seq"
        private const val KEY_T_NS = "tNs"
        private const val KEY_MEMBER_ID = "id"
        private const val KEY_MEMBER_REVISION = "rev"

        /** `[{seq,tNs,id,rev}]`: the `[{seq,tNs}]` of a set from the module plus the member event of each part. */
        fun partsJson(members: List<ConcatMember>): String {
            val array = JSONArray()
            for (m in members) {
                array.put(
                    JSONObject()
                        .put(KEY_SEQ, m.seq)
                        .put(KEY_T_NS, m.tNs)
                        .put(KEY_MEMBER_ID, m.eventId)
                        .put(KEY_MEMBER_REVISION, m.revision),
                )
            }
            return array.toString()
        }

        /**
         * The set that [row] holds, or null when the app did not put this row together: a row from the module has no
         * member events in its parts list, and the module alone adds parts to it.
         */
        fun groupOf(
            row: MessageEntity,
            pdus: List<PduPayload>,
        ): ConcatGroup? {
            val array = row.partsJson?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return null
            val byPart = pdus.associateBy { it.partNo }
            val members = ArrayList<ConcatMember>(array.length())
            for (i in 0 until array.length()) {
                members += memberOf(array.optJSONObject(i), byPart) ?: return null
            }
            if (members.isEmpty()) return null
            return ConcatGroup(row.eventId, row.receivedAtWall, row.receivedAtElapsedNs, row.modemTs, members)
        }

        /** The member that the parts list entry [o] names, or null when the entry or its stored PDU is absent. */
        private fun memberOf(
            o: JSONObject?,
            byPart: Map<Int, PduPayload>,
        ): ConcatMember? {
            if (o == null) return null
            val id = o.optString(KEY_MEMBER_ID, "").ifEmpty { return null }
            val seq = o.optInt(KEY_SEQ, -1)
            val pdu = byPart[seq] ?: return null
            return ConcatMember(seq, o.optLong(KEY_T_NS), id, o.optInt(KEY_MEMBER_REVISION, 1).coerceAtLeast(1), pdu)
        }
    }
}

/** [ConcatGroupLookup] over the message table. The originator index bounds the read. */
class RoomConcatGroupLookup(
    private val messages: MessageDao,
    private val pdus: PduDao,
) : ConcatGroupLookup {
    override suspend fun candidates(
        key: ConcatKey,
        atWallMs: Long,
    ): List<ConcatGroup> =
        messages
            .concatCandidates(
                originatorNorm = key.originatorNorm,
                concatRef = key.concatRef,
                partsTotal = key.partsTotal,
                subId = key.subId,
                slot = key.slot,
                fromWallMs = atWallMs - ReconcileIngest.GROUP_WINDOW_MS,
                toWallMs = atWallMs + ReconcileIngest.GROUP_WINDOW_MS,
                limit = ReconcileIngest.CANDIDATE_LIMIT,
            ).mapNotNull { row ->
                ReconcileIngest.groupOf(row, pdus.forMessage(row.id).map { PduPayload(it.partNo, it.bytes, it.format) })
            }
}
