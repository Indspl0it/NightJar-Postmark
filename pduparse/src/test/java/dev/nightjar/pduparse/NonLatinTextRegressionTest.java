package dev.nightjar.pduparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A well-formed text message in any script is a normal SMS: no anomaly, not malformed. Covers UCS-2 (single and
 * concatenated, a surrogate pair split over two parts), the national language shift tables, an alphanumeric
 * originator, the DCS values that carry class bits without the class flag, and the TP-UDL limits of TS 23.040.
 *
 * <p>All PDUs are built here from synthetic text. Every case runs as a radio PDU (SMSC prefix) and as a bare TPDU.
 */
class NonLatinTextRegressionTest {
    private static final byte[] SMSC = {0x05, (byte) 0x91, 0x51, 0x55, 0x10, 0x00};
    /** International number +15550142 (reserved test range). */
    private static final byte[] OA_NUMBER = {0x08, (byte) 0x91, 0x51, 0x55, 0x10, 0x24};
    /** Alphanumeric sender "NJTEST": 6 septets packed in 6 octets, 11 useful semi-octets, TOA 0xD0. */
    private static final byte[] OA_ALPHA = {0x0B, (byte) 0xD0, (byte) 0xCE, 0x25, 0x55, 0x3A, (byte) 0xA7, 0x02};
    private static final byte[] SCTS = {0x62, 0x11, 0x50, 0x21, 0x43, 0x65, 0x22};

    private static final byte[] CONCAT_1_OF_2 = {0x05, 0x00, 0x03, 0x2B, 0x02, 0x01};
    private static final byte[] CONCAT_2_OF_2 = {0x05, 0x00, 0x03, 0x2B, 0x02, 0x02};
    private static final byte[] CONCAT16_1_OF_2 = {0x06, 0x08, 0x04, 0x12, 0x34, 0x02, 0x01};

    private static final String DEVANAGARI = "नमस्ते परीक्षण";
    private static final String TAMIL = "வணக்கம் சோதனை";
    private static final String ARABIC = "مرحبا اختبار";
    private static final String CJK = "测试消息 テスト 테스트";
    private static final String MIXED = "Test परीक्षण اختبار 123";
    private static final String EMOJI = "ok 😀🎉";

    @Test
    void ucs2SingleInEveryScriptIsClean() {
        for (String text : List.of(DEVANAGARI, TAMIL, ARABIC, CJK, MIXED, EMOJI)) {
            assertClean(deliver(0x04, OA_NUMBER, 0x00, 0x08, null, ucs2(text)), Encoding.UCS2);
            assertClean(deliver(0x04, OA_ALPHA, 0x00, 0x08, null, ucs2(text)), Encoding.UCS2);
        }
    }

    @Test
    void ucs2WithClassAndAutoDeleteGroupsIsClean() {
        byte[] body = ucs2(DEVANAGARI);
        // 0x18..0x1B: UCS-2 with a message class. 0x48: UCS-2 marked for automatic deletion. 0x09..0x0B: the class
        // bits are set but bit 4 says they have no meaning (TS 23.038 section 4).
        for (int dcs : new int[] {0x09, 0x0A, 0x0B, 0x19, 0x1A, 0x1B, 0x48, 0x59}) {
            assertClean(deliver(0x04, OA_NUMBER, 0x00, dcs, null, body), Encoding.UCS2);
        }
    }

    @Test
    void gsm7WithMeaninglessClassBitsIsClean() {
        // Seen from real networks: DCS 0x01 and 0x03 on plain 7-bit text.
        byte[] packed = pack7("Synthetic seven bit text", 0);
        for (int dcs : new int[] {0x00, 0x01, 0x02, 0x03, 0x10, 0x11, 0x12, 0x13, 0x40}) {
            assertClean(deliverRaw(0x04, OA_ALPHA, 0x00, dcs, 24, packed), Encoding.GSM7);
        }
    }

    @Test
    void ucs2FullLengthPartsAreClean() {
        // 140 octets is the limit: a 6-octet UDH and 67 UCS-2 characters, or 70 characters without a UDH.
        assertClean(deliver(0x04, OA_ALPHA, 0x00, 0x08, null, ucs2(repeat(TAMIL, 70))), Encoding.UCS2);
        assertClean(deliver(0x40, OA_ALPHA, 0x00, 0x08, CONCAT_1_OF_2, ucs2(repeat(DEVANAGARI, 67))), Encoding.UCS2);
        // More-messages-to-send clear on the last part, as networks send it.
        assertClean(deliver(0x44, OA_ALPHA, 0x00, 0x08, CONCAT_2_OF_2, ucs2(repeat(ARABIC, 40))), Encoding.UCS2);
    }

    @Test
    void ucs2SixteenBitReferenceLeavesAnOddBodyRoom() {
        // A 7-octet UDH leaves 133 octets: 66 characters in 132 octets, TP-UDL 139.
        TpduFacts f = assertClean(
                deliver(0x40, OA_NUMBER, 0x00, 0x08, CONCAT16_1_OF_2, ucs2(repeat(CJK, 66))), Encoding.UCS2);
        assertEquals(139, f.udl());
        assertEquals(0x1234, f.concatRef());
    }

    @Test
    void surrogatePairSplitOverTwoPartsIsClean() {
        // 66 characters and the high surrogate end part 1; the low surrogate starts part 2.
        String first = repeat(DEVANAGARI, 66) + "\uD83D";
        String second = "\uDE00" + repeat(TAMIL, 10);
        TpduFacts p1 = assertClean(deliver(0x40, OA_ALPHA, 0x00, 0x08, CONCAT_1_OF_2, ucs2(first)), Encoding.UCS2);
        TpduFacts p2 = assertClean(deliver(0x44, OA_ALPHA, 0x00, 0x08, CONCAT_2_OF_2, ucs2(second)), Encoding.UCS2);
        assertEquals(140, p1.udl());
        assertEquals(p1.concatRef(), p2.concatRef());
        assertEquals(1, p1.concatSeq());
        assertEquals(2, p2.concatSeq());
    }

    @Test
    void singleCharacterAndEmptyBodyAfterHeaderAreClean() {
        assertClean(deliver(0x04, OA_NUMBER, 0x00, 0x08, null, ucs2("ॐ")), Encoding.UCS2);
        // The last part of a concatenated message can be one character long.
        assertClean(deliver(0x44, OA_NUMBER, 0x00, 0x08, CONCAT_2_OF_2, ucs2("௳")), Encoding.UCS2);
    }

    @Test
    void nationalLanguageShiftTablesAreClean() {
        // Single shift (IE 0x24), locking shift (IE 0x25), and both, with table ids of TS 23.038 annex A
        // (1 Turkish, 2 Spanish, 3 Portuguese, 4 Bengali, 6 Hindi, 10 Tamil, 13 Urdu).
        for (int table : new int[] {1, 2, 3, 4, 6, 10, 13}) {
            assertShift(new byte[] {0x03, 0x24, 0x01, (byte) table});
            assertShift(new byte[] {0x03, 0x25, 0x01, (byte) table});
            assertShift(new byte[] {0x06, 0x24, 0x01, (byte) table, 0x25, 0x01, (byte) table});
            assertShift(new byte[] {0x0B, 0x00, 0x03, 0x2B, 0x02, 0x01, 0x24, 0x01, (byte) table, 0x25, 0x01, (byte) table});
        }
    }

    @Test
    void gsm7LengthLimitsAreClean() {
        // 160 septets in 140 octets; 153 septets after a 6-octet UDH; 7 and 8 septets both in 7 octets.
        assertClean(deliverRaw(0x04, OA_NUMBER, 0x00, 0x00, 160, pack7(repeat("abc ", 160), 0)), Encoding.GSM7);
        assertGsm7WithHeader(CONCAT_1_OF_2, repeat("xyz ", 153), 0x40);
        assertClean(deliverRaw(0x04, OA_NUMBER, 0x00, 0x00, 7, pack7("abcdefg", 0)), Encoding.GSM7);
        assertClean(deliverRaw(0x04, OA_NUMBER, 0x00, 0x00, 8, pack7("abcdefgh", 0)), Encoding.GSM7);
        assertClean(deliverRaw(0x04, OA_NUMBER, 0x00, 0x00, 1, pack7("a", 0)), Encoding.GSM7);
    }

    private static void assertShift(byte[] udh) {
        TpduFacts f = assertGsm7WithHeader(udh, "Synthetic shifted text", 0x40);
        assertTrue(f.udh().complete());
    }

    /** A 7-bit message with a UDH: the septets start on the septet boundary after the header. */
    private static TpduFacts assertGsm7WithHeader(byte[] udh, String text, int firstOctet) {
        int headerSeptets = (udh.length * 8 + 6) / 7;
        int fill = headerSeptets * 7 - udh.length * 8;
        ByteArrayOutputStream ud = new ByteArrayOutputStream();
        ud.writeBytes(udh);
        ud.writeBytes(pack7(text, fill));
        return assertClean(
                deliverRaw(firstOctet, OA_ALPHA, 0x00, 0x00, headerSeptets + text.length(), ud.toByteArray()),
                Encoding.GSM7);
    }

    /** Checks the TPDU as a bare TPDU and behind an SMSC prefix. Returns the facts of the bare parse. */
    private static TpduFacts assertClean(byte[] tpdu, Encoding encoding) {
        ByteArrayOutputStream radio = new ByteArrayOutputStream();
        radio.writeBytes(SMSC);
        radio.writeBytes(tpdu);
        TpduFacts bare = TpduParser.parse(tpdu);
        for (TpduFacts f : List.of(bare, TpduParser.parseRadio(radio.toByteArray()))) {
            assertTrue(f.valid());
            assertEquals(List.of(), f.anomalies());
            assertFalse(Anomalies.malformed(f.anomalyMask()));
            assertEquals(encoding, f.encoding());
            assertFalse(f.statusReport());
        }
        return bare;
    }

    /** SMS-DELIVER with octet user data: TP-UDL counts the UDH and the body in octets. */
    private static byte[] deliver(int firstOctet, byte[] oa, int pid, int dcs, byte[] udh, byte[] body) {
        ByteArrayOutputStream ud = new ByteArrayOutputStream();
        if (udh != null) ud.writeBytes(udh);
        ud.writeBytes(body);
        return deliverRaw(firstOctet, oa, pid, dcs, ud.size(), ud.toByteArray());
    }

    private static byte[] deliverRaw(int firstOctet, byte[] oa, int pid, int dcs, int udl, byte[] ud) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(firstOctet);
        out.writeBytes(oa);
        out.write(pid);
        out.write(dcs);
        out.writeBytes(SCTS);
        out.write(udl);
        out.writeBytes(ud);
        return out.toByteArray();
    }

    private static byte[] ucs2(String text) {
        return text.getBytes(StandardCharsets.UTF_16BE);
    }

    /** The first {@code count} UTF-16 units of {@code seed} repeated. */
    private static String repeat(String seed, int count) {
        StringBuilder sb = new StringBuilder(count);
        while (sb.length() < count) sb.append(seed);
        sb.setLength(count);
        return sb.toString();
    }

    /** Packs ASCII letters, digits and spaces (same code in the GSM default alphabet) after {@code fillBits}. */
    private static byte[] pack7(String text, int fillBits) {
        int bits = fillBits + text.length() * 7;
        byte[] out = new byte[(bits + 7) / 8];
        int pos = fillBits;
        for (int i = 0; i < text.length(); i++) {
            int septet = text.charAt(i) & 0x7F;
            for (int bit = 0; bit < 7; bit++, pos++) {
                if ((septet >> bit & 1) != 0) out[pos >> 3] |= (byte) (1 << (pos & 7));
            }
        }
        return out;
    }
}
