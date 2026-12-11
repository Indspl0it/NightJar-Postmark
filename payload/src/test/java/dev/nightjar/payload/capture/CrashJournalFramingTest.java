package dev.nightjar.payload.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightjar.contract.Transport;
import dev.nightjar.payload.testing.Pdu;
import org.junit.jupiter.api.Test;

/**
 * The crash journal skips a plain person-to-person SMS. For an IMS arrival the framing comes from the shared rule,
 * so the journal reads the TPDU the correlator reads. Synthetic PDUs only.
 */
class CrashJournalFramingTest {

    private static final byte[] UCS2 = {0x04, 0x10, 0x04, 0x11};

    @Test
    void imsPlainSmsIsPlainInBothFramings() {
        byte[][] plain = {
            Pdu.deliver().build(),
            Pdu.deliver().dcs(0x08).ud(UCS2).build(),
            Pdu.deliver().originator("NJTEST").build(),
        };
        for (byte[] radio : plain) {
            assertTrue(CrashJournal.plainPersonToPerson(radio, Transport.IMS), "with SMSC");
            assertTrue(CrashJournal.plainPersonToPerson(Pdu.bare(radio), Transport.IMS), "bare");
        }
    }

    @Test
    void imsNotablePduIsJournaledInBothFramings() {
        byte[][] notable = {
            Pdu.deliver().dcs(0x10).build(),
            Pdu.deliver().pid(0x40).build(),
            Pdu.deliver().pid(0x7F).build(),
            Pdu.deliver().dcs(0x08).udh(0x2A, 3, 1, -1).ud(UCS2).build(),
            Pdu.deliver().statusReport().build(),
        };
        for (int i = 0; i < notable.length; i++) {
            assertFalse(CrashJournal.plainPersonToPerson(notable[i], Transport.IMS), "with SMSC, case " + i);
            assertFalse(CrashJournal.plainPersonToPerson(Pdu.bare(notable[i]), Transport.IMS), "bare, case " + i);
        }
    }

    @Test
    void imsVerdictIsTheHeaderOfTheTpduTheSharedRuleChose() {
        byte[][] pdus = {
            Pdu.deliver().build(),
            Pdu.bare(Pdu.deliver().build()),
            Pdu.deliver().dcs(0x10).build(),
            Pdu.bare(Pdu.deliver().dcs(0x10).build()),
        };
        for (byte[] pdu : pdus) {
            PduFacts f = PduFacts.parseEitherFraming(pdu);
            boolean plain = f.valid() && !f.statusReport() && !f.udhi() && f.protocolId() == 0
                    && f.dataCodingScheme() <= 0x0F;
            assertEquals(plain, CrashJournal.plainPersonToPerson(pdu, Transport.IMS));
        }
    }

    @Test
    void unusableInputIsNotPlainAndNeverThrows() {
        for (Transport t : new Transport[] {Transport.IMS, Transport.CS, null}) {
            assertFalse(CrashJournal.plainPersonToPerson(null, t));
            assertFalse(CrashJournal.plainPersonToPerson(new byte[0], t));
            assertFalse(CrashJournal.plainPersonToPerson(new byte[] {0x04}, t));
            assertFalse(CrashJournal.plainPersonToPerson(new byte[] {0x00, 0x04}, t));
        }
    }
}
