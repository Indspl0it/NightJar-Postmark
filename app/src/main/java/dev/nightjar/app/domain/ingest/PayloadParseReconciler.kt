package dev.nightjar.app.domain.ingest

import dev.nightjar.contract.ClassId
import dev.nightjar.payload.capture.PduFacts
import dev.nightjar.payload.capture.ProvisionalClassifier
import dev.nightjar.pduparse.TpduFacts
import dev.nightjar.pduparse.TpduParser

/**
 * Checks a "malformed SMS" class from the module against the app's own read of the stored PDU.
 *
 * A module version read an SMSC-prefixed PDU as a bare TPDU. The SMSC type-of-address octet was then taken for an
 * address length, so a correct message got the malformed class, a long made-up originator and no concatenation fields.
 * An older module can stay installed after an app update, so this check runs for every event, not only once.
 *
 * The app's read replaces the module's class only when all of these are true:
 *  - the module said "malformed SMS" and the event has exactly one 3GPP PDU (a malformed part is never grouped);
 *  - the PDU read as `<smsc-len><smsc><tpdu>` has an SMSC prefix, so the read differs from the read of the module;
 *  - that read is valid and has no anomaly at all. A TP-UDL shorter or longer than the data is an anomaly, so a clean
 *    read also means that the parser used every octet of the PDU.
 *
 * Any other PDU keeps the class of the module: a PDU with real damage stays malformed. The class comes from the same
 * rule list that the module uses ([ProvisionalClassifier]), so the result is the class a correct module gives.
 */
object PayloadParseReconciler {
    /**
     * Trace stage of the step that records the replacement. It is an app step, not a module stage, so it is not a
     * contract `TraceStage`. The detail names the class and the subtype that the module sent.
     */
    const val TRACE_STAGE = "app.reparse"

    /** Format name of a 3GPP PDU with the SMSC address in front, as the module stores it. */
    const val FORMAT_3GPP = "3gpp"

    /** The app's read of one PDU. */
    data class Reparse(
        val classId: ClassId,
        val subtype: String?,
        val extraSubtypes: List<String>,
        val originator: String?,
        val smsc: String?,
        val destPort: Int?,
        val contentType: String?,
        /** Concatenation reference, or null for a message that is not a part of a set. */
        val concatRef: Int?,
        /** Number of parts of the set; 1 for a message that is not a part of a set. */
        val concatTotal: Int,
        /** Sequence number of this part, 1 to [concatTotal]; 1 for a message that is not a part of a set. */
        val concatSeq: Int,
    ) {
        /** True for one part of a set of 2 or more parts. */
        val isConcatPart: Boolean get() = concatRef != null && concatTotal > 1
    }

    /** True when an event with this class, format and PDU count is a candidate. Costs no parse. */
    fun isCandidate(
        classWire: String,
        format: String?,
        pduCount: Int,
    ): Boolean = pduCount == 1 && classWire == ClassId.MALFORMED_SMS.wire() && FORMAT_3GPP.equals(format, ignoreCase = true)

    /**
     * The app's read of [pdu], or null when the class of the module must stay. Never throws.
     *
     * @param classWire the class the module sent
     * @param contentType the WAP content type the module sent, used when the PDU itself gives none
     */
    fun reparse(
        classWire: String,
        format: String?,
        pdu: ByteArray,
        contentType: String? = null,
    ): Reparse? {
        if (!isCandidate(classWire, format, 1)) return null
        return runCatching { read(pdu, contentType) }.getOrNull()
    }

    private fun read(
        pdu: ByteArray,
        eventContentType: String?,
    ): Reparse? {
        val facts = PduFacts.parseRadio(pdu) ?: return null
        val tpdu = facts.facts()?.takeIf { isNewCleanRead(it, pdu) } ?: return null
        val contentType = tpdu.wsp()?.takeIf { it.valid() }?.contentType() ?: eventContentType
        val result = ProvisionalClassifier.result(facts, false, false, contentType)
        // The rule list is the judge: a class of damage from it keeps the row as the module sent it.
        if (result.classId() in DAMAGE_CLASSES || !hasPlaceablePart(tpdu)) return null
        val total = tpdu.concatTotal()
        val seq = tpdu.concatSeq()
        val ref = tpdu.concatRef().takeIf { it >= 0 }
        return Reparse(
            classId = result.classId(),
            subtype = result.subtype(),
            extraSubtypes = result.extras().orEmpty().toList(),
            originator = facts.originator()?.takeIf { it.isNotEmpty() },
            smsc = facts.smsc()?.takeIf { it.isNotEmpty() },
            destPort = tpdu.destPort().takeIf { it >= 0 },
            contentType = contentType.takeIf { tpdu.destPort() == TpduParser.WAP_PUSH_PORT },
            concatRef = ref,
            concatTotal = if (ref == null) 1 else total,
            concatSeq = if (ref == null) 1 else seq,
        )
    }

    /** True when [tpdu] is a read without damage that the module did not make from [pdu] already. */
    private fun isNewCleanRead(
        tpdu: TpduFacts,
        pdu: ByteArray,
    ): Boolean {
        if (!tpdu.valid() || tpdu.anomalyMask() != 0) return false
        // No SMSC prefix was removed: this is the read the module already made, so the module's class stands.
        return tpdu.tpdu().size < pdu.size
    }

    /** True when [tpdu] is a single message, or a part with a place in its set. */
    private fun hasPlaceablePart(tpdu: TpduFacts): Boolean {
        // A clean read has a sequence number inside the set; anything else is not a part this code can place.
        return tpdu.concatRef() < 0 || tpdu.concatSeq() in 1..tpdu.concatTotal()
    }

    private val DAMAGE_CLASSES = setOf(ClassId.MALFORMED_SMS, ClassId.UNREADABLE_SMS, ClassId.WAP_UNREADABLE)
}
