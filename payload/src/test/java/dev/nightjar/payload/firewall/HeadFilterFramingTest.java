package dev.nightjar.payload.firewall;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightjar.contract.ClassId;
import dev.nightjar.contract.Verdict;
import dev.nightjar.payload.capture.ClassPredictor;
import dev.nightjar.payload.capture.PduFacts;
import dev.nightjar.payload.capture.ProvisionalClassifier;
import dev.nightjar.payload.testing.Pdu;
import dev.nightjar.pduparse.TpduParser;
import dev.nightjar.rules.Preset;
import dev.nightjar.rules.Presets;
import dev.nightjar.rules.RuleEngine;
import dev.nightjar.rules.RulesConfig;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The head filter reads a PDU in either framing (with the SMSC prefix, or the bare TPDU) with the shared framing
 * rule. A well-formed message must get the same verdict in both framings, and only a PDU that is damaged in both
 * gets the action for malformed SMS. All PDUs are synthetic.
 */
class HeadFilterFramingTest {

    /** UCS-2 user data: four synthetic code units. */
    private static final byte[] UCS2 = {0x04, 0x10, 0x04, 0x11, 0x04, 0x12, 0x04, 0x13};

    private static byte[] gsm7() {
        return Pdu.deliver().build();
    }

    private static byte[] ucs2() {
        return Pdu.deliver().dcs(0x08).ud(UCS2).build();
    }

    private static byte[] ucs2Part(int seq) {
        return Pdu.deliver().dcs(0x08).udh(0x2A, 3, seq, -1).ud(UCS2).build();
    }

    private static byte[] alphaOriginator() {
        return Pdu.deliver().originator("NJTEST").build();
    }

    /** SMS-DELIVER whose TP-UDL (0x50 septets) is far longer than the three octets that follow. */
    private static byte[] malformed() {
        return new byte[] {
            0x07, (byte) 0x91, 0x00, 0x00, 0x00, 0x00, 0x00, (byte) 0xF0,
            0x04,
            0x0C, (byte) 0x91, 0x19, 0x09, 0x00, 0x00, 0x00, 0x00,
            0x00,
            0x00,
            0x62, 0x11, 0x50, 0x00, 0x00, 0x00, 0x00,
            0x50, 0x41, 0x42, 0x43,
        };
    }

    /** SMS-SUBMIT (no validity period), bare. */
    private static byte[] submitBare() {
        return new byte[] {
            0x01, 0x00,
            0x0C, (byte) 0x91, 0x19, 0x09, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00,
            0x03, 0x41, 0x42, 0x43,
        };
    }

    private static Map<String, byte[]> wellFormed() {
        Map<String, byte[]> m = new LinkedHashMap<>();
        m.put("gsm7", gsm7());
        m.put("ucs2", ucs2());
        m.put("ucs2 part 1 of 3", ucs2Part(1));
        m.put("ucs2 part 2 of 3", ucs2Part(2));
        m.put("ucs2 part 3 of 3", ucs2Part(3));
        m.put("alphanumeric originator", alphaOriginator());
        return m;
    }

    private static Enforcer enforcer(RulesConfig config) {
        RuleEngine engine = config == null ? null : RuleEngine.compile(config);
        FirewallState state = new FirewallState(new SmsFilterCoreTest.FixedClock());
        state.setAvailable(true);
        state.setEnabled(true);
        return new Enforcer(() -> engine, state, TextSource.NONE, null);
    }

    private static SmsFilterCore core(RulesConfig config) {
        return new SmsFilterCore(enforcer(config), InjectionLookup.NONE, new SmsFilterCoreTest.FixedClock(), null);
    }

    private static SmsFilterCore.Input input(byte[] pdu) {
        return new SmsFilterCore.Input(new byte[][] {pdu}, -1, true, 0, false);
    }

    private static ClassId classOf(PduFacts f) {
        ProvisionalClassifier.Result r = ClassPredictor.predictResult(f, false, false, null);
        return r == null ? ClassId.NORMAL : r.classId();
    }

    private static void assertAllowed(SmsFilterCore core, byte[] pdu, String what) {
        SmsFilterCoreTest.RecordingHost host = new SmsFilterCoreTest.RecordingHost();
        assertFalse(core.filter(input(pdu), host), what + ": not consumed");
        assertEquals(0, host.drops, what + ": not dropped");
        assertEquals(0, host.errors, what + ": no error");
        for (VerdictRecord v : host.verdicts) {
            assertEquals(Verdict.ALLOW, v.action(), what + ": verdict");
        }
    }

    // ------------------------------------------------------------------ verdicts

    @Test
    void wellFormedDeliverIsAllowedInBothFramingsUnderEveryPreset() {
        for (Preset preset : Preset.values()) {
            if (preset == Preset.CUSTOM) continue;
            SmsFilterCore core = core(Presets.apply(preset, RulesConfig.DEFAULT));
            for (Map.Entry<String, byte[]> e : wellFormed().entrySet()) {
                String what = preset + " / " + e.getKey();
                assertAllowed(core, e.getValue(), what + " / with SMSC");
                assertAllowed(core, Pdu.bare(e.getValue()), what + " / bare");
            }
        }
    }

    @Test
    void wellFormedDeliverIsAllowedWithDefaultRules() {
        SmsFilterCore core = core(RulesConfig.DEFAULT);
        for (Map.Entry<String, byte[]> e : wellFormed().entrySet()) {
            assertAllowed(core, e.getValue(), e.getKey() + " / with SMSC");
            assertAllowed(core, Pdu.bare(e.getValue()), e.getKey() + " / bare");
        }
    }

    @Test
    void malformedPduGetsThePresetActionForMalformedSmsInBothFramings() {
        assertEquals(Verdict.BLOCK, Presets.classAction(Preset.RECOMMENDED, ClassId.MALFORMED_SMS));
        byte[][] framings = {malformed(), Pdu.bare(malformed())};
        for (byte[] pdu : framings) {
            assertEquals(ClassId.MALFORMED_SMS, classOf(SmsFilterCore.facts(pdu)), "class, length " + pdu.length);
        }
        for (Preset preset : Preset.values()) {
            if (preset == Preset.CUSTOM) continue;
            RulesConfig config = Presets.apply(preset, RulesConfig.DEFAULT);
            Verdict expected = config.classAction(ClassId.MALFORMED_SMS);
            boolean consumed = expected == Verdict.BLOCK || expected == Verdict.QUARANTINE;
            for (byte[] pdu : framings) {
                String what = preset + " / length " + pdu.length;
                SmsFilterCoreTest.RecordingHost host = new SmsFilterCoreTest.RecordingHost();
                assertEquals(consumed, core(config).filter(input(pdu), host), what);
                assertEquals(consumed ? 1 : 0, host.drops, what + ": drops");
                assertEquals(0, host.errors, what);
                if (preset == Preset.RECOMMENDED) {
                    assertEquals(1, host.verdicts.size(), what);
                    assertEquals(Verdict.BLOCK, host.verdicts.get(0).action(), what);
                }
            }
        }
    }

    @Test
    void missingSnapshotAllowsEverything() {
        SmsFilterCore core = core(null);
        byte[][] pdus = {gsm7(), Pdu.bare(gsm7()), ucs2Part(1), malformed(), Pdu.bare(malformed())};
        for (byte[] pdu : pdus) {
            SmsFilterCoreTest.RecordingHost host = new SmsFilterCoreTest.RecordingHost();
            assertFalse(core.filter(input(pdu), host), "length " + pdu.length);
            assertEquals(0, host.drops);
        }
    }

    @Test
    void nullEmptyAndOneOctetInputNeverThrowAndAreDelivered() {
        SmsFilterCore core = core(Presets.apply(Preset.STRICT, RulesConfig.DEFAULT));
        SmsFilterCoreTest.RecordingHost host = new SmsFilterCoreTest.RecordingHost();
        assertFalse(core.filter(null, host));
        assertFalse(core.filter(new SmsFilterCore.Input(null, -1, true, 0, false), host));
        assertFalse(core.filter(new SmsFilterCore.Input(new byte[0][], -1, true, 0, false), host));
        assertFalse(core.filter(input(null), host));
        assertFalse(core.filter(input(new byte[0]), host));
        assertFalse(core.filter(input(gsm7()), null));
        assertEquals(0, host.drops);
        assertEquals(0, host.errors);
        for (int b = 0; b < 256; b++) {
            SmsFilterCoreTest.RecordingHost one = new SmsFilterCoreTest.RecordingHost();
            core.filter(input(new byte[] {(byte) b}), one);
            assertEquals(0, one.errors, "one octet " + b + " must not throw inside the filter");
        }
        // Facts of unusable input: a result, never an exception.
        assertNotNull(SmsFilterCore.facts(null));
        assertFalse(SmsFilterCore.facts(new byte[0]).valid());
        assertFalse(SmsFilterCore.facts(new byte[] {0x04}).valid());
    }

    // ------------------------------------------------------------------ facts in both framings

    @Test
    void factsAreTheSameInBothFramings() {
        for (Map.Entry<String, byte[]> e : wellFormed().entrySet()) {
            PduFacts radio = SmsFilterCore.facts(e.getValue());
            PduFacts bare = SmsFilterCore.facts(Pdu.bare(e.getValue()));
            String what = e.getKey();
            assertTrue(radio.valid(), what);
            assertTrue(bare.valid(), what);
            assertTrue(radio.anomalies().isEmpty(), what + ": " + radio.anomalies());
            assertTrue(bare.anomalies().isEmpty(), what + ": " + bare.anomalies());
            assertEquals(ClassId.NORMAL, classOf(radio), what);
            assertEquals(ClassId.NORMAL, classOf(bare), what);
            assertEquals(radio.originator(), bare.originator(), what);
            assertEquals(radio.dataCodingScheme(), bare.dataCodingScheme(), what);
            assertEquals(radio.concatRef(), bare.concatRef(), what);
            assertEquals(radio.concatTotal(), bare.concatTotal(), what);
            assertEquals(radio.concatSeq(), bare.concatSeq(), what);
            assertArrayEquals(radio.tpdu(), bare.tpdu(), what);
            assertEquals(radio.tpduKey(), bare.tpduKey(), what);
        }
        PduFacts part = SmsFilterCore.facts(Pdu.bare(ucs2Part(2)));
        assertEquals(0x2A, part.concatRef());
        assertEquals(3, part.concatTotal());
        assertEquals(2, part.concatSeq());
        assertEquals("NJTEST", SmsFilterCore.facts(Pdu.bare(alphaOriginator())).originator());
    }

    // ------------------------------------------------------------------ SMSC prefix for the framework decoder

    @Test
    void prefixedPduIsNotPrefixedAgain() {
        for (Map.Entry<String, byte[]> e : wellFormed().entrySet()) {
            byte[] radio = e.getValue();
            assertSame(radio, FrameworkText.withSmscPrefix(radio), e.getKey());
        }
        byte[] report = Pdu.deliver().statusReport().build();
        assertSame(report, FrameworkText.withSmscPrefix(report), "status report");
    }

    @Test
    void barePduGetsExactlyOneEmptySmscAddress() {
        for (Map.Entry<String, byte[]> e : wellFormed().entrySet()) {
            byte[] bare = Pdu.bare(e.getValue());
            byte[] radio = FrameworkText.withSmscPrefix(bare);
            assertEquals(bare.length + 1, radio.length, e.getKey());
            assertEquals(0x00, radio[0], e.getKey());
            assertArrayEquals(bare, java.util.Arrays.copyOfRange(radio, 1, radio.length), e.getKey());
            // The result is in the radio form: a second pass adds nothing.
            assertSame(radio, FrameworkText.withSmscPrefix(radio), e.getKey() + ": second pass");
        }
    }

    // ------------------------------------------------------------------ one reading on every site

    /**
     * The correlator ({@code Correlator.parseEitherFraming}), the head filter and the decoder
     * ({@code TpduParser.parseEitherFraming}) all read through the one shared rule. The same PDU gives each of them
     * the same class, originator and concatenation fields.
     */
    @Test
    void headFilterCorrelatorAndDecoderRuleAgree() {
        Map<String, byte[]> pdus = new LinkedHashMap<>();
        pdus.put("gsm7", gsm7());
        pdus.put("gsm7 bare", Pdu.bare(gsm7()));
        pdus.put("ucs2 part 2 of 3", ucs2Part(2));
        pdus.put("ucs2 part 2 of 3 bare", Pdu.bare(ucs2Part(2)));
        pdus.put("status report", Pdu.deliver().statusReport().build());
        pdus.put("status report bare", Pdu.bare(Pdu.deliver().statusReport().build()));
        pdus.put("submit bare", submitBare());
        pdus.put("malformed", malformed());
        pdus.put("malformed bare", Pdu.bare(malformed()));
        for (Map.Entry<String, byte[]> e : pdus.entrySet()) {
            String what = e.getKey();
            PduFacts head = SmsFilterCore.facts(e.getValue());
            PduFacts correlator = PduFacts.parseEitherFraming(e.getValue());
            PduFacts decoder = new PduFactsView(e.getValue()).facts;
            for (PduFacts other : new PduFacts[] {correlator, decoder}) {
                assertEquals(head.valid(), other.valid(), what);
                assertEquals(head.statusReport(), other.statusReport(), what);
                assertEquals(classOf(head), classOf(other), what);
                assertEquals(head.originator(), other.originator(), what);
                assertEquals(head.concatRef(), other.concatRef(), what);
                assertEquals(head.concatTotal(), other.concatTotal(), what);
                assertEquals(head.concatSeq(), other.concatSeq(), what);
                assertEquals(head.anomalies(), other.anomalies(), what);
                assertArrayEquals(head.tpdu(), other.tpdu(), what);
            }
            // The facts are those of the parser rule the decoder calls.
            assertEquals(TpduParser.parseEitherFraming(e.getValue()).anomalies(), head.facts().anomalies(), what);
        }
        assertTrue(SmsFilterCore.facts(Pdu.deliver().statusReport().build()).statusReport());
        assertTrue(SmsFilterCore.facts(Pdu.bare(Pdu.deliver().statusReport().build())).statusReport());
    }

    /** A second, independent read with the shared rule (what the decoder gets from {@code :pduparse}). */
    private static final class PduFactsView {
        final PduFacts facts;

        PduFactsView(byte[] pdu) {
            facts = PduFacts.parseEitherFraming(pdu.clone());
        }
    }
}
