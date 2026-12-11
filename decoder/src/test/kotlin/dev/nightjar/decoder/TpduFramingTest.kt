package dev.nightjar.decoder

import dev.nightjar.pduparse.TpduParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The decoder reads a TPDU in either framing (with the SMSC prefix, or bare) with the shared framing rule of
 * `:pduparse`. All PDUs are synthetic.
 */
class TpduFramingTest {
    private fun hex(s: String): ByteArray =
        s
            .filter { !it.isWhitespace() }
            .chunked(2)
            .map { it.toInt(16).toByte() }
            .toByteArray()

    private val smsc = "07 91 19 09 00 00 00 F0"
    private val emptySmsc = "00"

    /** SMS-DELIVER, GSM 7-bit, three septets. */
    private val deliver = "04 0C 91 19 09 00 00 00 00 00 00 62 11 50 00 00 00 00 03 41 42 43"

    /** SMS-DELIVER, UCS-2, part 2 of 3 (reference 0x2A). */
    private val concat = "44 0C 91 19 09 00 00 00 00 00 08 62 11 50 00 00 00 00 0A 05 00 03 2A 03 02 04 10 04 11"

    /** SMS-SUBMIT, no validity period: the first octet (0x01) is in the range of an SMSC length. */
    private val submit = "01 00 0C 91 19 09 00 00 00 00 00 00 03 41 42 43"

    /** SMS-DELIVER whose TP-UDL is far longer than the user data. */
    private val malformed = "04 0C 91 19 09 00 00 00 00 00 00 62 11 50 00 00 00 00 50 41 42 43"

    private fun errors(f: Field): List<String> =
        listOfNotNull(f.error?.let { "${f.name}: $it" }) + f.children.flatMap { errors(it) }

    private fun find(
        f: Field,
        name: String,
    ): Field? = if (f.name == name) f else f.children.firstNotNullOfOrNull { find(it, name) }

    @Test
    fun `deliver decodes without error in both framings and with either direction`() {
        for (tpdu in listOf(deliver, concat)) {
            for (direction in listOf(null, TpduDirection.SC_TO_MS)) {
                val prefixed = Tpdu.decode(hex(smsc + tpdu), direction)
                val bare = Tpdu.decode(hex(tpdu), direction)
                assertEquals(emptyList<String>(), errors(prefixed), "with SMSC, $direction")
                assertEquals(emptyList<String>(), errors(bare), "bare, $direction")
                assertEquals(hex(smsc + tpdu).size, prefixed.length)
                assertEquals(hex(tpdu).size, bare.length)
                assertEquals(prefixed.textValue("content/text"), bare.textValue("content/text"))
            }
        }
    }

    @Test
    fun `bare deliver from IMS with a first octet of 11 or less is not read as an SMSC length`() {
        val bytes = hex(deliver)
        assertTrue((bytes[0].toInt() and 0xFF) <= 11)
        val tree = Tpdu.decode(bytes)
        assertEquals(emptyList<String>(), errors(tree))
        assertEquals(bytes.size, tree.length)
        assertEquals(Tpdu.decode(hex(smsc + deliver)).textValue("content/text"), tree.textValue("content/text"))
    }

    @Test
    fun `prefixed submit with a real SMSC decodes under MS_TO_SC`() {
        val tree = Tpdu.decode(hex(smsc + submit), TpduDirection.MS_TO_SC)
        assertEquals(emptyList<String>(), errors(tree))
        assertEquals(hex(smsc + submit).size, tree.length)
    }

    @Test
    fun `bare submit does not show a false SMSC`() {
        val bare = Tpdu.decode(hex(submit), TpduDirection.MS_TO_SC)
        assertEquals(emptyList<String>(), errors(bare))
        assertEquals(hex(submit).size, bare.length)
        // The first octet 0x01 is the TP-MTI octet, not an SMSC length of one octet. The read that takes it as an
        // SMSC length gives another tree, and the direction must keep the decoder away from it.
        val forcedSmsc = Tpdu.decode(ByteReader(hex(submit)), TpduDirection.MS_TO_SC)
        assertNotEquals(forcedSmsc, bare)
        // The same TPDU behind an empty SMSC address also decodes without error.
        val withEmpty = Tpdu.decode(hex(emptySmsc + submit), TpduDirection.MS_TO_SC)
        assertEquals(emptyList<String>(), errors(withEmpty))
        assertEquals(Decoders.decodeBytes(Decoders.TPDU, hex(submit), TpduDirection.MS_TO_SC), bare)
    }

    @Test
    fun `decodeBytes passes the direction`() {
        val bytes = hex(submit)
        val sent = Decoders.decodeBytes(Decoders.TPDU, bytes, TpduDirection.MS_TO_SC)
        assertEquals(Tpdu.decode(bytes, TpduDirection.MS_TO_SC), sent)
        assertEquals(Tpdu.decode(bytes), Decoders.decodeBytes(Decoders.TPDU, bytes))
        val cb = hex("00 00 00 00")
        val udh = Decoders.decodeBytes(Decoders.UDH, cb, TpduDirection.MS_TO_SC)
        assertEquals(Decoders.decodeBytes(Decoders.UDH, cb), udh)
    }

    @Test
    fun `anomalies are the same in both framings`() {
        for (tpdu in listOf(deliver, concat)) {
            assertEquals(emptyList<Any>(), Decoders.anomalies(Decoders.TPDU, hex(smsc + tpdu)))
            assertEquals(emptyList<Any>(), Decoders.anomalies(Decoders.TPDU, hex(tpdu)))
            assertEquals(emptyList<Any>(), Decoders.anomalies(Decoders.TPDU, hex(emptySmsc + tpdu)))
        }
        val prefixed = Decoders.anomalies(Decoders.TPDU, hex(smsc + malformed))
        val bare = Decoders.anomalies(Decoders.TPDU, hex(malformed))
        assertFalse(prefixed.isEmpty())
        assertEquals(prefixed, bare)
        assertEquals(TpduParser.parseEitherFraming(hex(malformed)).anomalies(), bare)
        // Unusable input: a list, never an exception.
        Decoders.anomalies(Decoders.TPDU, ByteArray(0))
        Decoders.anomalies(Decoders.TPDU, byteArrayOf(0x04))
    }

    @Test
    fun `decoder tree and shared rule agree on the concatenation fields`() {
        for (bytes in listOf(hex(smsc + concat), hex(concat))) {
            val facts = TpduParser.parseEitherFraming(bytes)
            assertTrue(TpduParser.cleanRead(facts))
            assertEquals(hex(concat).size, facts.tpdu().size)
            val tree = Tpdu.decode(bytes)
            assertEquals(emptyList<String>(), errors(tree))
            assertTrue(find(tree, "user_data") != null)
        }
    }
}
