package dev.nightjar.app.feature.classify

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.nightjar.app.core.log.NoopALog
import dev.nightjar.app.data.db.DetectionEntity
import dev.nightjar.app.data.db.DetectionMemberEntity
import dev.nightjar.app.data.db.MessageEntity
import dev.nightjar.app.data.db.NightjarDatabase
import dev.nightjar.app.data.db.StringListColumn
import dev.nightjar.app.data.reconcile.ReconcileIngest
import dev.nightjar.app.data.reconcile.RoomConcatGroupLookup
import dev.nightjar.app.data.repository.IncomingEvent
import dev.nightjar.app.data.repository.PduPayload
import dev.nightjar.app.data.repository.RoomMessageStore
import dev.nightjar.app.data.repository.TracePayload
import dev.nightjar.app.domain.detect.DetectorId
import dev.nightjar.app.domain.ingest.CounterSink
import dev.nightjar.app.domain.ingest.PayloadParseReconciler
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.app.domain.text.MapStrings
import dev.nightjar.contract.AnomalyCode
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import dev.nightjar.contract.TraceStage
import dev.nightjar.contract.Transport
import dev.nightjar.contract.Verdict
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A "malformed SMS" class from the module that the app's read of the PDU does not confirm: the correction at ingest
 * and the one-time repair of stored rows.
 *
 * Every PDU is built here from synthetic values: the numbers are from the range that Ofcom reserves for drama, and
 * the text is a few letters.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalformedReconcileTest {
    private lateinit var db: NightjarDatabase
    private lateinit var store: RoomMessageStore
    private lateinit var reconcile: ReconcileIngest
    private val progress = FakeProgress()
    private val processed = ArrayList<Long>()
    private val counted = ArrayList<ClassId>()
    private var reclassified = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NightjarDatabase::class.java).allowMainThreadQueries().build()
        store = RoomMessageStore(db, db.messageDao(), db.pduDao(), db.traceStepDao())
        reconcile = ReconcileIngest(Explainer(MapStrings()), RoomConcatGroupLookup(db.messageDao(), db.pduDao()))
    }

    @After
    fun tearDown() {
        db.close()
    }

    // ------------------------------------------------------------------ the read

    @Test
    fun `a clean SMSC-prefixed GSM 7-bit PDU gets the class of the app's read`() {
        val read = PayloadParseReconciler.reparse(MALFORMED, FORMAT, gsm7Single())
        assertNotNull(read)
        assertEquals(ClassId.NORMAL, read!!.classId)
        assertEquals("+$SENDER", read.originator)
        assertEquals("+$SMSC", read.smsc)
        assertNull(read.concatRef)
        assertFalse(read.isConcatPart)
    }

    @Test
    fun `a PDU with real damage keeps the class of the module`() {
        assertNull(PayloadParseReconciler.reparse(MALFORMED, FORMAT, damaged()))
        // Trailing octets after the user data are an anomaly too: the PDU was not used up.
        assertNull(PayloadParseReconciler.reparse(MALFORMED, FORMAT, gsm7Single() + byteArrayOf(0x55, 0x55)))
        // No octets at all, and a PDU that is only an SMSC address.
        assertNull(PayloadParseReconciler.reparse(MALFORMED, FORMAT, ByteArray(0)))
        assertNull(PayloadParseReconciler.reparse(MALFORMED, FORMAT, smscPrefix()))
    }

    @Test
    fun `another class, another format and a grouped event are not candidates`() {
        assertNull(PayloadParseReconciler.reparse(ClassId.FLASH.wire(), FORMAT, gsm7Single()))
        assertNull(PayloadParseReconciler.reparse(MALFORMED, "3gpp2", gsm7Single()))
        assertFalse(PayloadParseReconciler.isCandidate(MALFORMED, FORMAT, 2))
    }

    // ------------------------------------------------------------------ ingest

    @Test
    fun `ingest corrects a single part and keeps the verdict and the fate`() =
        runBlocking {
            val sent = malformedEvent("e-single", gsm7Single(), fate = Fate.SHOWN, verdict = Verdict.NOTIFY)
            val out = reconcile.prepare(listOf(sent)).single()

            assertEquals(ClassId.NORMAL.wire(), out.classId)
            assertNull(out.subtype)
            assertTrue(out.anomalies.isEmpty())
            assertEquals("+$SENDER", out.originator)
            assertEquals("+$SMSC", out.smsc)
            assertEquals(1, out.partsTotal)
            // History: what the module did with the message.
            assertEquals(Verdict.NOTIFY.wire(), out.verdict)
            assertEquals(Fate.SHOWN.wire(), out.fate)
            assertEquals(sent.eventId, out.eventId)
            assertEquals(sent.revision, out.revision)
            // A normal SMS that the SMS app shows keeps no text here; the made-up text of the wrong read goes.
            assertNull(out.textBody)
            assertEquals("", out.textPreview)
            // The replacement is on record, with the class and subtype of the module.
            val step = out.trace.single { it.stage == PayloadParseReconciler.TRACE_STAGE }
            assertEquals("from=$MALFORMED/$ADDR_LEN", step.detail)
            assertEquals(2, step.seq)
        }

    @Test
    fun `ingest leaves a damaged PDU as the module sent it`() =
        runBlocking {
            val sent = malformedEvent("e-bad", damaged())
            val out = reconcile.prepare(listOf(sent))
            assertTrue(out.single() === sent)
        }

    @Test
    fun `ingest puts three UCS-2 parts into one row, in one batch and across batches`() =
        runBlocking {
            val parts = (1..3).map { malformedEvent("e-part-$it", ucs2Part(it), wallMs = 1_000L + it, fate = Fate.BLOCKED) }

            // One batch, parts out of order.
            val batch = reconcile.prepare(listOf(parts[1], parts[0], parts[2]))
            assertEquals(listOf("e-part-2", "e-part-2", "e-part-2"), batch.map { it.eventId })
            assertEquals(listOf(1, 2, 3), batch.map { it.revision })
            assertEquals(listOf(1, 2, 3), batch.map { it.partsHave })
            assertEquals("ABCDEF", batch.last().textBody)
            assertEquals(listOf(1, 2, 3), batch.last().pdus.map { it.partNo })
            assertEquals(1_001L, batch.last().receivedAtWall)

            // One part for each batch: the stored row is the open set.
            for (part in parts) store.upsertBatch(reconcile.prepare(listOf(part)))
            val row = db.messageDao().findByEventId("e-part-1")!!
            assertEquals(1, db.messageDao().countAll())
            assertEquals(ClassId.NORMAL.wire(), row.classId)
            assertEquals(CONCAT_REF, row.concatRef)
            assertEquals(3, row.partsTotal)
            assertEquals(3, row.partsHave)
            assertEquals(3, row.revision)
            assertEquals("ABCDEF", row.textBody)
            assertEquals(3, db.pduDao().forMessage(row.id).size)

            // A retry of a part that the row has is a duplicate: same revision, no write.
            val retry = reconcile.prepare(listOf(parts[1])).single()
            assertEquals(3, retry.revision)
            assertEquals(0, store.upsertBatch(listOf(retry)).updated)

            // The same reference again with every sequence number taken opens a new set.
            val again = reconcile.prepare(listOf(malformedEvent("e-next-1", ucs2Part(1), wallMs = 9_000L))).single()
            assertEquals("e-next-1", again.eventId)
        }

    // ------------------------------------------------------------------ repair of stored rows

    @Test
    fun `the repair corrects stored rows, merges the parts and removes the stale burst finding`() =
        runBlocking {
            val single = storeAsOldVersion(malformedEvent("s-single", gsm7Single(), wallMs = 500L))
            val partIds = (1..3).map { storeAsOldVersion(malformedEvent("s-part-$it", ucs2Part(it), wallMs = 1_000L + it)) }
            val bad = storeAsOldVersion(malformedEvent("s-bad", damaged(), wallMs = 2_000L))
            db.messageDao().setStarred(listOf(partIds[2]), true)
            // The burst that the wrong class raised: parts 2 and 3 and the damaged message.
            val burst = burst(listOf(partIds[1], partIds[2], bad))
            // A second burst of two messages that really are malformed must stay.
            val bad2 = storeAsOldVersion(malformedEvent("s-bad-2", damaged(), wallMs = 2_100L))
            val realBurst = burst(listOf(bad, bad2))

            val report = repair().run()

            assertEquals(6, report.scanned)
            assertEquals(4, report.repaired)
            assertEquals(2, report.merged)
            assertEquals(0, report.failed)
            assertTrue(progress.done)

            // The single part: the app's read, one revision up, the verdict and the fate of the module.
            val fixed = db.messageDao().find(single)!!
            assertEquals(ClassId.NORMAL.wire(), fixed.classId)
            assertEquals(2, fixed.revision)
            assertEquals("+$SENDER", fixed.originator)
            assertNull(fixed.subtype)
            assertNull(fixed.anomalies)
            assertEquals(Verdict.NOTIFY.wire(), fixed.verdict)
            assertEquals(Fate.SHOWN.wire(), fixed.fate)
            assertTrue(fixed.needsProcessing)
            assertTrue(db.traceStepDao().forMessage(single).any { it.stage == PayloadParseReconciler.TRACE_STAGE })

            // The three parts are one row: the row of the first part, with the star of part 3.
            val set = db.messageDao().find(partIds[0])!!
            assertNull(db.messageDao().find(partIds[1]))
            assertNull(db.messageDao().find(partIds[2]))
            assertEquals(CONCAT_REF, set.concatRef)
            assertEquals(3, set.partsTotal)
            assertEquals(3, set.partsHave)
            assertEquals(listOf(1, 2, 3), db.pduDao().forMessage(set.id).map { it.partNo })
            assertEquals(1_001L, set.receivedAtWall)
            assertTrue(set.isStarred)

            // The damaged rows are as they were.
            val kept = db.messageDao().find(bad)!!
            assertEquals(MALFORMED, kept.classId)
            assertEquals(1, kept.revision)
            assertEquals(ADDR_LEN, kept.subtype)

            // The stale burst has one message left, so it is gone; the real one is untouched.
            assertNull(db.detectionDao().find(burst))
            assertEquals(2, db.detectionDao().memberCount(realBurst))
            assertEquals(1, reclassified)

            // The pipeline ran for the changed rows, and each new normal message is counted once.
            assertEquals(setOf(single, partIds[0]), processed.toSet())
            assertEquals(listOf(ClassId.NORMAL, ClassId.NORMAL), counted)
        }

    @Test
    fun `a second run changes nothing, with the done flag and without it`() =
        runBlocking {
            val single = storeAsOldVersion(malformedEvent("s-single", gsm7Single()))
            val bad = storeAsOldVersion(malformedEvent("s-bad", damaged()))
            repair().run()
            val afterFirst = snapshot()

            // Done: the run does not read the table.
            assertEquals(MalformedRepairReport(), repair().run())
            assertEquals(afterFirst, snapshot())

            // The flag lost (cleared app data keeps the database in no case, but a run must still be safe).
            progress.done = false
            progress.cursor = 0L
            counted.clear()
            val again = repair().run()
            assertEquals(0, again.repaired)
            assertEquals(1, again.scanned)
            assertEquals(afterFirst, snapshot())
            assertEquals(2, db.messageDao().find(single)!!.revision)
            assertEquals(1, db.messageDao().find(bad)!!.revision)
            assertTrue(counted.isEmpty())
        }

    @Test
    fun `a run that stops after a page goes on from the saved position`() =
        runBlocking {
            val ids = (1..5).map { storeAsOldVersion(malformedEvent("s-$it", gsm7Single(), wallMs = 100L * it)) }
            // The pipeline fails on the second page: the page is stored and its position saved before that.
            var pages = 0
            val stopping =
                repair(batchSize = 2, postProcess = {
                    pages++
                    if (pages == 2) throw kotlinx.coroutines.CancellationException("stopped")
                })
            runCatching { stopping.run() }
            assertFalse(progress.done)
            assertEquals(ids[3], progress.cursor)
            assertEquals(MALFORMED, db.messageDao().find(ids[4])!!.classId)

            val report = repair(batchSize = 2).run()
            assertEquals(1, report.repaired)
            assertTrue(progress.done)
            assertTrue(ids.all { db.messageDao().find(it)!!.classId == ClassId.NORMAL.wire() })
            assertTrue(ids.all { db.messageDao().find(it)!!.revision == 2 })
        }

    // ------------------------------------------------------------------ fixtures

    private fun repair(
        batchSize: Int = MalformedRowRepair.BATCH,
        postProcess: suspend (List<Long>) -> Unit = { processed += it },
    ): MalformedRowRepair =
        MalformedRowRepair(
            db = db,
            messages = db.messageDao(),
            pdus = db.pduDao(),
            traces = db.traceStepDao(),
            detections = db.detectionDao(),
            store = store,
            reconcile = reconcile,
            counters = CounterSink { _, _, _, classId, _ -> counted += classId },
            progress = progress,
            postProcess = postProcess,
            reclassifyMalformed = { reclassified++ },
            log = NoopALog,
            batchSize = batchSize,
        )

    /** Stores [event] as the earlier app version did (the class of the module as it came) and marks it processed. */
    private suspend fun storeAsOldVersion(event: IncomingEvent): Long {
        val id = store.upsertBatch(listOf(event)).messageIds.single()
        store.markProcessed(listOf(id))
        return id
    }

    private suspend fun burst(members: List<Long>): Long {
        val id =
            db.detectionDao().insert(
                DetectionEntity(
                    detectorId = DetectorId.PAT_MALFORMED_BURST.wire,
                    mergeKey = "burst-${members.first()}",
                    severity = Severity.HIGH.wire(),
                    summary = "burst",
                    firstAt = 1_000L,
                    lastAt = 2_000L,
                    count = members.size,
                    isReviewed = false,
                    isOpen = true,
                ),
            )
        db.detectionDao().insertMembers(members.map { DetectionMemberEntity(id, it) })
        return id
    }

    private suspend fun snapshot(): List<MessageEntity> = db.messageDao().newest(100).sortedBy { it.id }

    private class FakeProgress : RepairProgress {
        var done = false
        var cursor = 0L

        override fun done(): Boolean = done

        override fun cursor(): Long = cursor

        override fun save(cursor: Long) {
            this.cursor = cursor
        }

        override fun markDone() {
            done = true
        }
    }

    /** An event as the module with the wrong read sent it: malformed, a made-up originator, no concatenation. */
    private fun malformedEvent(
        eventId: String,
        pdu: ByteArray,
        wallMs: Long = 1_000L,
        fate: Fate = Fate.SHOWN,
        verdict: Verdict = Verdict.NOTIFY,
    ): IncomingEvent =
        IncomingEvent(
            eventId = eventId,
            revision = 1,
            sessionId = "s",
            direction = Direction.IN.wire(),
            transport = Transport.IMS.wire(),
            source = 0,
            subId = 1,
            slot = 0,
            carrierName = null,
            classId = MALFORMED,
            severity = Severity.HIGH.wire(),
            detectorSeverity = null,
            severityOverridden = false,
            title = "Malformed SMS",
            originator = "0".repeat(140),
            smsc = null,
            destPort = null,
            contentType = null,
            textBody = "??",
            textPreview = "??",
            receivedAtWall = wallMs,
            receivedAtElapsedNs = wallMs * 1_000_000,
            modemTs = null,
            ackResult = 1,
            verdict = verdict.wire(),
            ruleId = null,
            fate = fate.wire(),
            fateDetail = null,
            consumerPackage = null,
            callingPackage = null,
            persistFlag = null,
            concatRef = null,
            partsTotal = 1,
            partsHave = 1,
            partsJson = null,
            purgeAt = null,
            isQuarantined = false,
            isReviewed = false,
            isStarred = false,
            isReplay = false,
            isSelfTest = false,
            releasedFromId = null,
            buildFingerprint = null,
            payloadVersion = null,
            pdus = listOf(PduPayload(1, pdu, FORMAT)),
            trace = listOf(TracePayload(1, TraceStage.RADIO_IMS_ON_SMS_RECEIVED.wire(), wallMs * 1_000_000, null)),
            subtype = ADDR_LEN,
            anomalies = listOf(ADDR_LEN),
        )

    // ------------------------------------------------------------------ PDUs

    /** `<len><TOA international><BCD digits>`: the SMSC address in front of a radio PDU. */
    private fun smscPrefix(): ByteArray = byteArrayOf((1 + SMSC.length / 2).toByte(), TOA_INTERNATIONAL) + bcd(SMSC)

    /** SMS-DELIVER up to TP-UDL: first octet, TP-OA, PID 0, the DCS and a fixed TP-SCTS. */
    private fun deliverHeader(
        firstOctet: Int,
        dcs: Int,
    ): ByteArray =
        byteArrayOf(firstOctet.toByte(), SENDER.length.toByte(), TOA_INTERNATIONAL) + bcd(SENDER) +
            byteArrayOf(0x00, dcs.toByte()) + hex("62217001020300")

    /** One part, GSM 7-bit default alphabet, the 5 letters "hello" packed in 5 octets. */
    private fun gsm7Single(): ByteArray = smscPrefix() + deliverHeader(0x04, 0x00) + byteArrayOf(0x05) + hex("E8329BFD06")

    /** Part [seq] of 3, UCS-2, with an 8-bit concatenation header and two letters of text. */
    private fun ucs2Part(seq: Int): ByteArray {
        val text = "ABCDEF".substring((seq - 1) * 2, seq * 2).toByteArray(Charsets.UTF_16BE)
        val udh = byteArrayOf(0x05, 0x00, 0x03, CONCAT_REF.toByte(), 0x03, seq.toByte())
        return smscPrefix() + deliverHeader(0x44, 0x08) + byteArrayOf((udh.size + text.size).toByte()) + udh + text
    }

    /** A correct header with a TP-UDL of 32 septets and only 5 octets of user data: real damage. */
    private fun damaged(): ByteArray = smscPrefix() + deliverHeader(0x04, 0x00) + byteArrayOf(0x20) + hex("E8329BFD06")

    private fun bcd(digits: String): ByteArray =
        digits.chunked(2).map { ((it[1] - '0') shl 4 or (it[0] - '0')).toByte() }.toByteArray()

    private fun hex(text: String): ByteArray = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        val MALFORMED: String = ClassId.MALFORMED_SMS.wire()
        val ADDR_LEN: String = AnomalyCode.ADDR_LEN.wire()
        const val FORMAT = "3gpp"
        const val TOA_INTERNATIONAL: Byte = 0x91.toByte()

        /** Numbers from the Ofcom drama range: never a real subscriber. */
        const val SMSC = "447700900001"
        const val SENDER = "447700900123"
        const val CONCAT_REF = 0x2A
    }
}
