package dev.nightjar.payload.hooks;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightjar.payload.capture.PduFacts;
import dev.nightjar.payload.testing.Pdu;
import org.junit.jupiter.api.Test;

/** The (U)SIM data download hook reads a PDU in either framing with the shared rule. Synthetic PDUs only. */
class FirewallHooksFramingTest {

    @Test
    void simDataDownloadPduReadsTheSameInBothFramings() {
        byte[] radio = Pdu.deliver().pid(0x7F).dcs(0xF6).ud(new byte[] {0x02, 0x70, 0x00}).build();
        PduFacts withSmsc = FirewallHooks.facts(radio);
        PduFacts bare = FirewallHooks.facts(Pdu.bare(radio));
        assertTrue(withSmsc.valid());
        assertTrue(bare.valid());
        assertTrue(withSmsc.usimDataDownload());
        assertTrue(bare.usimDataDownload());
        assertEquals(withSmsc.originator(), bare.originator());
        assertEquals(withSmsc.protocolId(), bare.protocolId());
        assertEquals(withSmsc.dataCodingScheme(), bare.dataCodingScheme());
        assertArrayEquals(withSmsc.tpdu(), bare.tpdu());
        assertEquals(withSmsc.tpduKey(), bare.tpduKey());
    }

    @Test
    void plainDeliverReadsTheSameInBothFramings() {
        byte[] radio = Pdu.deliver().build();
        PduFacts withSmsc = FirewallHooks.facts(radio);
        PduFacts bare = FirewallHooks.facts(Pdu.bare(radio));
        assertTrue(withSmsc.valid());
        assertTrue(bare.valid());
        assertFalse(bare.usimDataDownload());
        assertArrayEquals(withSmsc.tpdu(), bare.tpdu());
    }

    @Test
    void unusableInputNeverThrows() {
        assertNull(FirewallHooks.facts(null));
        assertFalse(FirewallHooks.facts(new byte[0]).valid());
        assertFalse(FirewallHooks.facts(new byte[] {0x7F}).valid());
    }
}
