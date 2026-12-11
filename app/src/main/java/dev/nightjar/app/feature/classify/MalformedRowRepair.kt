package dev.nightjar.app.feature.classify

import android.content.Context
import androidx.room.withTransaction
import dev.nightjar.app.core.log.ALog
import dev.nightjar.app.data.db.DetectionDao
import dev.nightjar.app.data.db.MessageDao
import dev.nightjar.app.data.db.MessageEntity
import dev.nightjar.app.data.db.NightjarDatabase
import dev.nightjar.app.data.db.PduDao
import dev.nightjar.app.data.db.PduEntity
import dev.nightjar.app.data.db.StringListColumn
import dev.nightjar.app.data.db.TraceStepDao
import dev.nightjar.app.data.db.TraceStepEntity
import dev.nightjar.app.data.reconcile.ReconcileIngest
import dev.nightjar.app.data.repository.IncomingEvent
import dev.nightjar.app.data.repository.MessageStore
import dev.nightjar.app.data.repository.PduPayload
import dev.nightjar.app.data.repository.TracePayload
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.detect.DetectorId
import dev.nightjar.app.domain.detect.PatternDetectors
import dev.nightjar.app.domain.ingest.CounterSink
import dev.nightjar.app.domain.ingest.PayloadParseReconciler
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Wire
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import java.time.Instant
import java.time.ZoneId

/** Where the one-time repair of stored rows is, kept across process starts. */
interface RepairProgress {
    /** True after a run looked at every row without a failure. */
    fun done(): Boolean

    /** The id of the last row that a run finished; 0 at the start. */
    fun cursor(): Long

    fun save(cursor: Long)

    fun markDone()
}

/** [RepairProgress] in a private preferences file. Read and written on the worker thread only. */
class PrefsRepairProgress(
    context: Context,
) : RepairProgress {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun done(): Boolean = prefs.getBoolean(KEY_DONE, false)

    override fun cursor(): Long = prefs.getLong(KEY_CURSOR, 0L)

    override fun save(cursor: Long) {
        prefs.edit().putLong(KEY_CURSOR, cursor).apply()
    }

    override fun markDone() {
        prefs.edit().putBoolean(KEY_DONE, true).apply()
    }

    private companion object {
        const val FILE = "nightjar_repairs"
        const val KEY_DONE = "malformed_reparse_done"
        const val KEY_CURSOR = "malformed_reparse_cursor"
    }
}

/** What one repair run did. Logged as counts only. */
data class MalformedRepairReport(
    /** Stored "malformed SMS" rows that the run looked at. */
    val scanned: Int = 0,
    /** Rows that got the class of the app's read. */
    val repaired: Int = 0,
    /** Repaired rows that were parts of a set and went into the row of the set. */
    val merged: Int = 0,
    /** Malformed-burst findings that lost a message; a finding with fewer than 2 messages left was deleted. */
    val findingsChanged: Int = 0,
    val failed: Int = 0,
)

/**
 * One-time repair of the rows that an earlier app version stored with the "malformed SMS" class of the module
 * although the PDU is correct ([PayloadParseReconciler]). New events get the same correction at ingest
 * ([ReconcileIngest]); this run does it for the rows that are already stored, through the same code.
 *
 * For each stored "malformed SMS" row whose PDU reads clean:
 *  - the row gets the class, subtype, title, originator, SMSC, text and concatenation fields of the app's read, and
 *    its revision goes up by one. The verdict, the rule and the fate stay: they are what the module did;
 *  - the row leaves every malformed-burst finding. A finding with fewer than 2 messages left is deleted;
 *  - a part of a concatenated message goes into the row of its set (the row of the part that opened the set), and the
 *    row of the part is deleted. A star on the part moves to the set;
 *  - the pipeline runs again for the row (severity and detectors for the new class). The row was processed before,
 *    so it does not notify again.
 *
 * The run reads rows in pages by id, and each row is one transaction, so a stop at any point loses nothing. A row
 * that is repaired is no longer "malformed SMS", so a second run does not change it again. The position is saved
 * after each page, and the done flag stops later runs. A run with a failed row starts from the first row next time.
 *
 * The staging database needs no repair: it holds the raw events of the module, and they go through ingest after the
 * first unlock.
 *
 * One collaborator per table and step of the repair; a wrapper type would only move the list elsewhere.
 */
@Suppress("LongParameterList")
class MalformedRowRepair(
    private val db: NightjarDatabase,
    private val messages: MessageDao,
    private val pdus: PduDao,
    private val traces: TraceStepDao,
    private val detections: DetectionDao,
    private val store: MessageStore,
    private val reconcile: ReconcileIngest,
    private val counters: CounterSink,
    private val progress: RepairProgress,
    /** Runs the pipeline for the rows the repair changed (`IngestProcessor.process`). */
    private val postProcess: suspend (List<Long>) -> Unit,
    /** Recomputes the severity of the rows that stay malformed, after their burst findings changed. */
    private val reclassifyMalformed: suspend () -> Unit,
    private val log: ALog,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val batchSize: Int = BATCH,
) {
    private val mutex = Mutex()

    /** Runs the repair when it has not finished yet. Safe to call at every start and safe to cancel. */
    suspend fun run(): MalformedRepairReport =
        mutex.withLock {
            if (progress.done()) return@withLock MalformedRepairReport()
            var report = MalformedRepairReport()
            var cursor = progress.cursor()
            while (true) {
                currentCoroutineContext().ensureActive()
                val ids = messages.idsOfClassAfter(MALFORMED, cursor, batchSize)
                if (ids.isEmpty()) break
                val touched = LinkedHashSet<Long>()
                for (id in ids) {
                    report = report.copy(scanned = report.scanned + 1)
                    try {
                        val row = repairRow(id)
                        touched += row.touched
                        report =
                            report.copy(
                                repaired = report.repaired + if (row.repaired) 1 else 0,
                                merged = report.merged + if (row.merged) 1 else 0,
                                findingsChanged = report.findingsChanged + row.findingsChanged,
                            )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        report = report.copy(failed = report.failed + 1)
                        log.w(TAG, "stored row not repaired", e)
                    }
                }
                cursor = ids.last()
                progress.save(cursor)
                // A failure here leaves the rows flagged; the pending sweep finishes them.
                try {
                    if (touched.isNotEmpty()) postProcess(touched.toList())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.w(TAG, "repaired rows wait for the pipeline", e)
                }
                yield()
            }
            // Every run, also one that changed no finding: an earlier run can have stopped after it changed some.
            try {
                reclassifyMalformed()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                report = report.copy(failed = report.failed + 1)
                log.w(TAG, "severities not recomputed", e)
            }
            if (report.failed == 0) {
                progress.markDone()
            } else {
                progress.save(0L)
            }
            log.i(
                TAG,
                "stored rows repaired",
                listOf("scanned" to report.scanned, "repaired" to report.repaired, "merged" to report.merged, "failed" to report.failed),
            )
            report
        }

    private data class RowResult(
        val repaired: Boolean = false,
        val merged: Boolean = false,
        val findingsChanged: Int = 0,
        val touched: List<Long> = emptyList(),
    )

    /** One row, one transaction: either every change of the row is stored or none. */
    private suspend fun repairRow(id: Long): RowResult =
        db.withTransaction {
            // Read again inside the transaction: an earlier row of this page can have taken this one in.
            val row = messages.find(id) ?: return@withTransaction RowResult()
            if (row.classId != MALFORMED) return@withTransaction RowResult()
            val parts = pdus.forMessage(id)
            if (!PayloadParseReconciler.isCandidate(row.classId, parts.firstOrNull()?.format, parts.size)) {
                return@withTransaction RowResult()
            }
            val stored = row.toIncoming(parts, traces.forMessage(id))
            // The same code as ingest. A higher revision makes the store replace the content and flag the row.
            val fixed = reconcile.prepare(listOf(stored.copy(revision = row.revision + 1))).single()
            if (fixed.classId == row.classId) return@withTransaction RowResult()

            val findingsChanged = leaveMalformedBursts(id)
            val touched = store.upsertBatch(listOf(fixed)).messageIds
            val target = if (fixed.eventId == row.eventId) null else messages.findByEventId(fixed.eventId)
            if (target != null && target.id != id) {
                if (row.isStarred && !target.isStarred) messages.setStarred(listOf(target.id), true)
                messages.deleteByIds(listOf(id))
                return@withTransaction RowResult(repaired = true, merged = true, findingsChanged = findingsChanged, touched = touched)
            }
            countOnce(row, fixed)
            RowResult(repaired = true, findingsChanged = findingsChanged, touched = touched)
        }

    /**
     * Takes the row out of the malformed-burst findings: they counted a message that is not malformed. A burst needs
     * 2 messages, so a finding with fewer left is deleted; a larger one keeps its other messages and the new count.
     */
    private suspend fun leaveMalformedBursts(messageId: Long): Int {
        var changed = 0
        for (detection in detections.forMessage(messageId)) {
            if (detection.detectorId != DetectorId.PAT_MALFORMED_BURST.wire) continue
            detections.removeMember(detection.id, messageId)
            val left = detections.memberCount(detection.id)
            if (left < PatternDetectors.MALFORMED_COUNT) {
                detections.delete(detection.id)
            } else {
                detections.update(detection.copy(count = left))
            }
            changed++
        }
        return changed
    }

    /**
     * A class that is not in the feed (a normal SMS) is counted in the daily counter instead. The pipeline counts a
     * row on its first pass only, and a repaired row had that pass as a malformed message, so the count is added here,
     * in the transaction of the repair. A row that waits for its first pass is counted there.
     */
    private suspend fun countOnce(
        row: MessageEntity,
        fixed: IncomingEvent,
    ) {
        if (row.processedRevision == null || row.isSelfTest) return
        val classId = Wire.parse(ClassId::class.java, fixed.classId, null) ?: return
        if (!ClassRegistry.isCounterOnly(classId) || fixed.fate == Fate.BLOCKED.wire()) return
        val date = Instant.ofEpochMilli(fixed.receivedAtWall).atZone(zone).toLocalDate()
        val day = date.year * 10_000 + date.monthValue * 100 + date.dayOfMonth
        counters.add(day, fixed.subId, Wire.parse(Direction::class.java, fixed.direction, Direction.IN), classId, 1)
    }

    private fun MessageEntity.toIncoming(
        parts: List<PduEntity>,
        steps: List<TraceStepEntity>,
    ): IncomingEvent =
        IncomingEvent(
            eventId = eventId,
            revision = revision,
            sessionId = sessionId,
            direction = direction,
            transport = transport,
            source = source,
            subId = subId,
            slot = slot,
            carrierName = carrierName,
            classId = classId,
            severity = severity,
            detectorSeverity = detectorSeverity,
            severityOverridden = severityOverridden,
            title = title,
            originator = originator,
            smsc = smsc,
            destPort = destPort,
            contentType = contentType,
            textBody = textBody,
            textPreview = textPreview,
            receivedAtWall = receivedAtWall,
            receivedAtElapsedNs = receivedAtElapsedNs,
            modemTs = modemTs,
            ackResult = ackResult,
            verdict = verdict,
            ruleId = ruleId,
            fate = fate,
            fateDetail = fateDetail,
            consumerPackage = consumerPackage,
            callingPackage = callingPackage,
            persistFlag = persistFlag,
            concatRef = concatRef,
            partsTotal = partsTotal,
            partsHave = partsHave,
            partsJson = partsJson,
            purgeAt = purgeAt,
            isQuarantined = isQuarantined,
            isReviewed = isReviewed,
            isStarred = isStarred,
            isReplay = isReplay,
            isSelfTest = isSelfTest,
            releasedFromId = releasedFromId,
            buildFingerprint = buildFingerprint,
            payloadVersion = payloadVersion,
            pdus = parts.sortedBy { it.partNo }.map { PduPayload(it.partNo, it.bytes, it.format) },
            trace = steps.sortedBy { it.seq }.map { TracePayload(it.seq, it.stage, it.tNanos, it.detail) },
            tpMr = tpMr,
            destinationNorm = destinationNorm,
            subtype = subtype,
            extraSubtypes = StringListColumn.decode(extraSubtypes),
            anomalies = StringListColumn.decode(anomalies),
            destination = destination,
            roaming = roaming,
            userUnlocked = userUnlocked,
            cbMessageId = cbMessageId,
            cbSerial = cbSerial,
            releaseOf = releaseOf,
            clampedFrom = clampedFrom,
            clampReason = clampReason,
            simOtaHeader = simOtaHeader,
            emergencyCallActive = emergencyCallActive,
            debugInjected = debugInjected,
        )

    companion object {
        private const val TAG = "repair"
        private val MALFORMED: String = ClassId.MALFORMED_SMS.wire()

        /** Rows per page: small enough that one page holds the database for a short time only. */
        const val BATCH = 100
    }
}
