package dev.nightjar.payload.outbound;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.nightjar.payload.hook.Param;
import org.junit.jupiter.api.Test;

/**
 * How the request hook reads the calling package argument of {@code sendDataForSubscriber}. The arguments are plain
 * objects in the order of the index map; every name and number is synthetic.
 */
class OutboundRequestsTest {
    private static final String APP = "com.example.sender";
    private static final String DEST = "+15550100";
    private static final byte[] DATA = {1, 2, 3};

    private static final OutboundRequests.Map DATA_SEND = OutboundRequests.map("sendDataForSubscriber", 9);

    @Test
    void aNamedPackageIsReadAsIs() {
        OutboundRequest r = dataSend(APP);

        assertEquals(APP, r.callingPackage());
        assertEquals(DEST, r.destAddr());
        assertEquals(9200, r.destPort());
        assertEquals(DATA.length, r.dataLen());
        assertEquals(OutboundKind.DATA, r.kind());
    }

    @Test
    void aNullPackageArgumentStaysNullForTheWorkerToResolve() {
        OutboundRequest r = dataSend(null);

        assertNull(r.callingPackage());
        assertEquals(DEST, r.destAddr(), "the other arguments are still read");
        assertEquals(9200, r.destPort());
    }

    @Test
    void anArgumentThatIsNotAStringGivesNoPackage() {
        assertNull(dataSend(Integer.valueOf(7)).callingPackage());
        assertNull(dataSend(new Object()).callingPackage());
        assertNull(dataSend(new byte[] {1}).callingPackage());
        assertNull(dataSend(Boolean.TRUE).callingPackage());
    }

    @Test
    void aStringThatCannotBeAPackageNameGivesNoPackage() {
        assertNull(dataSend(DEST).callingPackage(), "a moved parameter must not put a number in the package");
        assertNull(dataSend("").callingPackage());
        assertNull(dataSend("some text").callingPackage());
        assertNull(dataSend("tag").callingPackage());
    }

    @Test
    void noOtherArgumentIsTakenAsThePackage() {
        // A build that moved the package to the attribution tag position: the package is unknown, not guessed.
        Param p = param(1, null, APP, DEST, null, 9200, DATA, null, null);

        OutboundRequest r = OutboundRequests.of(DATA_SEND, p, false);

        assertNull(r.callingPackage());
        assertEquals(APP, r.attributionTag());
    }

    @Test
    void aShortArgumentArrayDoesNotThrow() {
        OutboundRequest r = assertDoesNotThrow(() -> OutboundRequests.of(DATA_SEND, param(1), false));

        assertNull(r.callingPackage());
        assertNull(r.destAddr());
        assertEquals(-1, r.destPort());
    }

    // ------------------------------------------------------------------ helpers

    /** {@code sendDataForSubscriber(subId, pkg, attributionTag, dest, sc, port, data, sent, delivery)}. */
    private static OutboundRequest dataSend(Object pkg) {
        assertNotNull(DATA_SEND);
        return OutboundRequests.of(DATA_SEND, param(1, pkg, null, DEST, null, 9200, DATA, null, null), false);
    }

    /** A hook parameter set whose receiver is a placeholder: {@code [this, p0…]}. */
    private static Param param(Object... args) {
        Object[] full = new Object[args.length + 1];
        full[0] = new Object();
        System.arraycopy(args, 0, full, 1, args.length);
        return Param.of(null, full, void.class);
    }
}
