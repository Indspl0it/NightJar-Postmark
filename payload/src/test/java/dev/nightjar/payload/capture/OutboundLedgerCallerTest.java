package dev.nightjar.payload.capture;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightjar.contract.ClassId;
import dev.nightjar.contract.Fate;
import dev.nightjar.contract.Transport;
import dev.nightjar.payload.config.Settings;
import dev.nightjar.payload.env.Env;
import dev.nightjar.payload.outbound.MoEvent;
import dev.nightjar.payload.outbound.OutboundCallers;
import dev.nightjar.payload.outbound.OutboundKind;
import dev.nightjar.payload.outbound.OutboundRequest;
import dev.nightjar.payload.store.OutboundEvent;
import dev.nightjar.payload.testing.FakeClock;
import dev.nightjar.payload.testing.FakeEnv;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/**
 * The sender the ledger writes into an outbound event when the {@code send*} call named no package. The package
 * manager is a fake map from uid to packages; every name and number is synthetic.
 */
class OutboundLedgerCallerTest {
    private static final String APP = "com.example.sender";
    private static final String OTHER = "com.example.other";
    private static final String TRACKED = "com.example.tracked";
    private static final String DEFAULT_SMS = "com.example.messages";
    private static final String DEST = "+15550100";
    private static final byte[] PDU = {1, 2, 3};
    private static final int APP_UID = 10_123;
    private static final int SHARED_UID = 10_200;
    private static final int TRACKER = 7;
    private static final long T0 = 1_000_000_000L;

    /** Fake package manager: counts every lookup, and throws while {@link #dead} is set. */
    private static final class FakeResolver implements IntFunction<String[]> {
        final Map<Integer, String[]> packages = new HashMap<>();
        final List<Integer> lookups = new ArrayList<>();
        boolean dead;

        @Override
        public String[] apply(int uid) {
            lookups.add(uid);
            if (dead) throw new IllegalStateException("package manager died");
            return packages.get(uid);
        }
    }

    /** An environment where {@link #DEFAULT_SMS} is the default SMS app. */
    private static final class DefaultSmsEnv implements Env {
        @Override
        public String buildFingerprint() {
            return "";
        }

        @Override
        public String payloadVersion() {
            return "";
        }

        @Override
        public String apexVersionsJson() {
            return "{}";
        }

        @Override
        public int bootCount() {
            return 1;
        }

        @Override
        public boolean userUnlocked() {
            return true;
        }

        @Override
        public String carrierName(int subId) {
            return "";
        }

        @Override
        public int slot(int subId) {
            return 0;
        }

        @Override
        public boolean roaming(int subId) {
            return false;
        }

        @Override
        public boolean isDefaultSmsApp(String pkg) {
            return DEFAULT_SMS.equals(pkg);
        }
    }

    private final FakeResolver resolver = new FakeResolver();
    private final FakeClock clock = new FakeClock(T0);
    private OutboundLedger ledger = ledger(new FakeEnv());

    private OutboundLedger ledger(Env env) {
        return new OutboundLedger(clock, env, new Counters(), () -> Settings.DEFAULT, "session-1",
                new OutboundCallers(resolver));
    }

    // ------------------------------------------------------------------ the reported case

    @Test
    void aLinkedRequestWithoutAPackageNamesTheAppOfItsUid() {
        resolver.packages.put(APP_UID, new String[] {APP});

        ledger.accept(MoEvent.request(dataRequest(null, APP_UID)), T0);
        ledger.accept(dispatch(null), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        String json = onlyEvent();
        assertTrue(json.contains(pkg(APP)), json);
        assertTrue(json.contains("\"finalClass\":\"" + ClassId.MO_DATA.wire() + "\""), json);
        assertTrue(json.contains("\"transport\":\"" + Transport.MO_IMS.wire() + "\""), json);
        assertTrue(json.contains("\"fate\":\"" + Fate.SENT.wire() + "\""), json);
        assertTrue(json.contains("\"method\":\"sendDataForSubscriber\""), json);
    }

    @Test
    void theTrackerPackageIsUsedBeforeTheUid() {
        resolver.packages.put(APP_UID, new String[] {APP});

        ledger.accept(MoEvent.request(dataRequest(null, APP_UID)), T0);
        ledger.accept(dispatch(TRACKED), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        String json = onlyEvent();
        assertTrue(json.contains(pkg(TRACKED)), json);
        assertFalse(json.contains(APP), json);
    }

    @Test
    void aRequestWithoutAPackageStillLinksToATrackerOfAnotherPackage() {
        // The uid lookup must not make the request refuse the tracker: one send stays one event.
        resolver.packages.put(SHARED_UID, new String[] {OTHER, APP});

        ledger.accept(MoEvent.request(dataRequest(null, SHARED_UID)), T0);
        ledger.accept(dispatch(APP), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        assertEquals(0, ledger.pendingRequests(), "the request was linked, not left to time out");
        String json = onlyEvent();
        assertTrue(json.contains(pkg(APP)), json);
        assertTrue(json.contains("\"method\":\"sendDataForSubscriber\""), json);
    }

    @Test
    void aNamedPackageIsWrittenAsIs() {
        resolver.packages.put(APP_UID, new String[] {OTHER});

        ledger.accept(MoEvent.request(dataRequest(APP, APP_UID)), T0);
        ledger.accept(dispatch(APP), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        assertTrue(onlyEvent().contains(pkg(APP)));
        assertTrue(resolver.lookups.isEmpty(), "a named package needs no lookup");
    }

    // ------------------------------------------------------------------ shared uid

    @Test
    void aSharedUidNamesOnePackageAndLeavesTheOthersOut() {
        resolver.packages.put(SHARED_UID, new String[] {OTHER, APP});

        ledger.accept(MoEvent.request(dataRequest(null, SHARED_UID)), T0);
        ledger.accept(dispatch(null), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        String json = onlyEvent();
        assertTrue(json.contains(pkg(OTHER)), json);
        assertFalse(json.contains(APP), json);
    }

    // ------------------------------------------------------------------ failed lookup

    @Test
    void aLookupThatThrowsLeavesThePackageUnknownAndTheEventIsStillRecorded() {
        resolver.dead = true;

        assertDoesNotThrow(() -> {
            ledger.accept(MoEvent.request(dataRequest(null, APP_UID)), T0);
            ledger.accept(dispatch(null), T0 + 1);
            ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);
        });

        String json = onlyEvent();
        assertFalse(json.contains("\"callingPackage\":\""), json);
        assertTrue(json.contains("\"fate\":\"" + Fate.SENT.wire() + "\""), json);
    }

    @Test
    void aLedgerWithoutAResolverBehavesAsBefore() {
        OutboundLedger plain = new OutboundLedger(clock, new FakeEnv(), new Counters(), () -> Settings.DEFAULT,
                "session-1");

        plain.accept(MoEvent.request(dataRequest(null, APP_UID)), T0);
        plain.accept(dispatch(null), T0 + 1);
        plain.accept(MoEvent.result(TRACKER, true), T0 + 2);

        List<OutboundEvent> out = plain.drainOutbox();
        assertEquals(1, out.size());
        assertFalse(out.get(0).json().contains("\"callingPackage\":\""), out.get(0).json());
    }

    // ------------------------------------------------------------------ a request that was never dispatched

    @Test
    void aRequestThatWasNeverDispatchedNamesTheAppOfItsUid() {
        resolver.packages.put(APP_UID, new String[] {APP});

        ledger.accept(MoEvent.request(dataRequest(null, APP_UID)), T0);
        List<OutboundEvent> out = ledger.tick(T0 + OutboundLedger.LINK_WINDOW_NS);

        assertEquals(1, out.size());
        String json = out.get(0).json();
        assertTrue(json.contains(pkg(APP)), json);
        assertTrue(json.contains("\"fate\":\"" + Fate.NOT_SENT.wire() + "\""), json);
    }

    // ------------------------------------------------------------------ dispatcher-only path

    @Test
    void aSendSeenOnlyByTheDispatcherIsUnchanged() {
        ledger.accept(dispatch(null), T0);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 1);
        String internal = onlyEvent();

        ledger.accept(dispatch(TRACKED), T0 + 2);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 3);
        String tracked = onlyEvent();

        assertTrue(internal.contains(pkg(OutboundLedger.INTERNAL_PACKAGE)), internal);
        assertTrue(internal.contains("\"method\":\"dispatcher\""), internal);
        assertTrue(tracked.contains(pkg(TRACKED)), tracked);
        assertTrue(resolver.lookups.isEmpty(), "no uid, so no lookup");
    }

    // ------------------------------------------------------------------ default SMS app

    @Test
    void theDefaultSmsAppIsRecognisedThroughItsUid() {
        ledger = ledger(new DefaultSmsEnv());
        resolver.packages.put(APP_UID, new String[] {DEFAULT_SMS});

        ledger.accept(MoEvent.request(dataRequest(null, APP_UID)), T0);
        ledger.accept(dispatch(null), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        assertTrue(ledger.drainOutbox().isEmpty(), "the user's own message is a counter, not an event");
        assertEquals(0, ledger.inFlight());
    }

    @Test
    void theDefaultSmsAppIsRecognisedThroughItsTracker() {
        ledger = ledger(new DefaultSmsEnv());

        ledger.accept(MoEvent.request(dataRequest(null, -1)), T0);
        ledger.accept(dispatch(DEFAULT_SMS), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        assertTrue(ledger.drainOutbox().isEmpty(), "the tracker names the default app");
        assertEquals(0, ledger.inFlight());
    }

    @Test
    void theTrackerDecidesWhenItDisagreesWithTheUidAboutTheDefaultApp() {
        ledger = ledger(new DefaultSmsEnv());
        resolver.packages.put(SHARED_UID, new String[] {DEFAULT_SMS, APP});

        ledger.accept(MoEvent.request(dataRequest(null, SHARED_UID)), T0);
        ledger.accept(dispatch(APP), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        assertTrue(onlyEvent().contains(pkg(APP)), "another app of the shared uid sent it: it is recorded");
    }

    @Test
    void anAppThatIsNotTheDefaultOneIsStillRecorded() {
        ledger = ledger(new DefaultSmsEnv());
        resolver.packages.put(APP_UID, new String[] {APP});

        ledger.accept(MoEvent.request(dataRequest(null, APP_UID)), T0);
        ledger.accept(dispatch(null), T0 + 1);
        ledger.accept(MoEvent.result(TRACKER, true), T0 + 2);

        assertTrue(onlyEvent().contains(pkg(APP)));
    }

    // ------------------------------------------------------------------ helpers

    private String onlyEvent() {
        List<OutboundEvent> out = ledger.drainOutbox();
        assertEquals(1, out.size(), "one send is one event");
        return out.get(0).json();
    }

    private static String pkg(String name) {
        return "\"callingPackage\":\"" + name + "\"";
    }

    /** A hidden data send as the request hook builds it. */
    private static OutboundRequest dataRequest(String pkg, int uid) {
        return new OutboundRequest("sendDataForSubscriber", OutboundKind.DATA, pkg, null, 1, DEST, null, 9200, -1,
                PDU.length, null, false, uid, null, null);
    }

    /** The dispatcher tracker of that send on the IMS transport. */
    private static MoEvent dispatch(String trackerPackage) {
        MoEvent e = MoEvent.dispatch(TRACKER, Transport.MO_IMS);
        e.pkg = trackerPackage;
        e.destAddr = DEST;
        e.pdu = PDU;
        e.destPort = 9200;
        e.subId = 1;
        return e;
    }
}
