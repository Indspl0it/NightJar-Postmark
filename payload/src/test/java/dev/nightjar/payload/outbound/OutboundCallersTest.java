package dev.nightjar.payload.outbound;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

/**
 * The sender of an outbound message whose {@code send*} call named no package. The package manager is a fake map
 * from uid to packages; every name and number is synthetic.
 */
class OutboundCallersTest {
    private static final String APP = "com.example.sender";
    private static final String OTHER = "com.example.other";
    private static final String TRACKED = "com.example.tracked";
    private static final String INTERNAL = "android.phone.internal";
    private static final String DEST = "+15550100";
    private static final int APP_UID = 10_123;
    private static final int SHARED_UID = 10_200;
    private static final long T0 = 1_000_000_000L;

    /** Fake package manager: counts every lookup, and throws for the uids in {@link #failing}. */
    private static final class FakeResolver implements IntFunction<String[]> {
        final Map<Integer, String[]> packages = new HashMap<>();
        final List<Integer> failing = new ArrayList<>();
        final List<Integer> lookups = new ArrayList<>();

        @Override
        public String[] apply(int uid) {
            lookups.add(uid);
            if (failing.contains(uid)) throw new IllegalStateException("package manager died");
            return packages.get(uid);
        }
    }

    private final FakeResolver resolver = new FakeResolver();
    private final OutboundCallers callers = new OutboundCallers(resolver);

    // ------------------------------------------------------------------ the reported case

    @Test
    void aNullPackageWithAKnownUidIsFilledFromTheUid() {
        resolver.packages.put(APP_UID, new String[] {APP});

        assertEquals(APP, callers.callingPackage(dataRequest(null, APP_UID), null, T0));
    }

    @Test
    void theTrackerPackageWinsOverTheUidLookup() {
        resolver.packages.put(APP_UID, new String[] {APP});

        assertEquals(TRACKED, callers.callingPackage(dataRequest(null, APP_UID), TRACKED, T0));
        assertTrue(resolver.lookups.isEmpty(), "the framework already resolved it: no binder call");
    }

    @Test
    void aTrackerValueThatIsNotAPackageNameIsIgnored() {
        resolver.packages.put(APP_UID, new String[] {APP});

        assertEquals(APP, callers.callingPackage(dataRequest(null, APP_UID), "", T0));
        assertEquals(APP, callers.callingPackage(dataRequest(null, APP_UID), DEST, T0));
    }

    @Test
    void aNamedPackageIsNeverReplaced() {
        resolver.packages.put(APP_UID, new String[] {OTHER});

        assertEquals(APP, callers.callingPackage(dataRequest(APP, APP_UID), TRACKED, T0));
        assertTrue(resolver.lookups.isEmpty());
    }

    // ------------------------------------------------------------------ dispatcher-only path

    @Test
    void theDispatcherOnlyRequestKeepsItsPackage() {
        OutboundRequest internal = new OutboundRequest("dispatcher", OutboundKind.DATA, INTERNAL, null, 1, DEST, null,
                9200, -1, -1, null, false, -1, null, null);
        OutboundRequest tracked = new OutboundRequest("dispatcher", OutboundKind.DATA, TRACKED, null, 1, DEST, null,
                2948, -1, -1, null, false, -1, null, null);

        assertEquals(INTERNAL, callers.callingPackage(internal, null, T0));
        assertEquals(TRACKED, callers.callingPackage(tracked, TRACKED, T0));
        assertTrue(resolver.lookups.isEmpty(), "a request without a uid never reaches the package manager");
    }

    // ------------------------------------------------------------------ shared and system uids

    @Test
    void aSharedUidGivesOnePackageAndAlwaysTheSameOne() {
        resolver.packages.put(SHARED_UID, new String[] {OTHER, APP});

        assertEquals(OTHER, callers.callingPackage(dataRequest(null, SHARED_UID), null, T0));
        assertEquals(OTHER, OutboundCallers.pick(SHARED_UID, new String[] {OTHER, APP}));
        assertEquals(OTHER, OutboundCallers.pick(SHARED_UID, new String[] {null, "", DEST, OTHER, APP}),
                "entries that are not package names are skipped");
    }

    @Test
    void thePhoneUidGivesThePhonePackage() {
        String[] phoneUid = {"com.example.telephonyprovider", OutboundCallers.PHONE_PACKAGE, "com.example.ims"};
        resolver.packages.put(OutboundCallers.PHONE_APP_ID, phoneUid);

        assertEquals(OutboundCallers.PHONE_PACKAGE,
                callers.callingPackage(dataRequest(null, OutboundCallers.PHONE_APP_ID), null, T0));
        assertEquals(OutboundCallers.PHONE_PACKAGE, OutboundCallers.pick(1_001_001, phoneUid),
                "the phone uid of a secondary user");
    }

    @Test
    void theSystemUidGivesTheSystemPackage() {
        String[] systemUid = {"com.example.settings", OutboundCallers.SYSTEM_PACKAGE};
        resolver.packages.put(OutboundCallers.SYSTEM_APP_ID, systemUid);

        assertEquals(OutboundCallers.SYSTEM_PACKAGE,
                callers.callingPackage(dataRequest(null, OutboundCallers.SYSTEM_APP_ID), null, T0));
    }

    @Test
    void aSystemUidWithoutItsUsualPackageGivesTheFirstOne() {
        assertEquals("com.example.ims",
                OutboundCallers.pick(OutboundCallers.PHONE_APP_ID, new String[] {"com.example.ims", APP}));
    }

    @Test
    void anAppUidDoesNotGetASystemPackagePreference() {
        assertEquals(APP, OutboundCallers.pick(APP_UID, new String[] {APP, OutboundCallers.PHONE_PACKAGE}));
    }

    // ------------------------------------------------------------------ failed lookups

    @Test
    void aLookupThatThrowsGivesNullAndNoException() {
        resolver.failing.add(APP_UID);

        String pkg = assertDoesNotThrow(() -> callers.callingPackage(dataRequest(null, APP_UID), null, T0));

        assertNull(pkg);
        assertEquals(0, callers.cached(), "a failure is not kept");
    }

    @Test
    void aFailedLookupIsTriedAgainOnTheNextSend() {
        resolver.failing.add(APP_UID);
        assertNull(callers.packageForUid(APP_UID, T0));

        resolver.failing.clear();
        resolver.packages.put(APP_UID, new String[] {APP});

        assertEquals(APP, callers.packageForUid(APP_UID, T0 + 1));
        assertEquals(List.of(APP_UID, APP_UID), resolver.lookups);
    }

    @Test
    void anUnknownUidGivesNull() {
        assertNull(callers.callingPackage(dataRequest(null, APP_UID), null, T0), "the resolver returned null");
        resolver.packages.put(SHARED_UID, new String[0]);
        assertNull(callers.callingPackage(dataRequest(null, SHARED_UID), null, T0), "the uid has no package");
        assertNull(callers.callingPackage(dataRequest(null, -1), null, T0), "the uid was unreadable");
        assertEquals(List.of(APP_UID, SHARED_UID), resolver.lookups, "a negative uid is never looked up");
    }

    @Test
    void aMissingRequestOrResolverGivesNull() {
        assertNull(callers.callingPackage(null, TRACKED, T0));
        assertNull(OutboundCallers.NONE.callingPackage(dataRequest(null, APP_UID), null, T0));
        assertNull(new OutboundCallers(null).packageForUid(APP_UID, T0));
        assertNull(OutboundCallers.pick(APP_UID, null));
    }

    // ------------------------------------------------------------------ the map

    @Test
    void oneUidIsLookedUpOnceWhileTheEntryIsFresh() {
        resolver.packages.put(APP_UID, new String[] {APP});

        for (int part = 0; part < 5; part++) {
            assertEquals(APP, callers.packageForUid(APP_UID, T0 + part));
        }

        assertEquals(List.of(APP_UID), resolver.lookups);
    }

    @Test
    void anOldEntryIsLookedUpAgain() {
        resolver.packages.put(APP_UID, new String[] {APP});
        assertEquals(APP, callers.packageForUid(APP_UID, T0));

        // The app was removed and the uid went to another app.
        resolver.packages.put(APP_UID, new String[] {OTHER});

        assertEquals(APP, callers.packageForUid(APP_UID, T0 + OutboundCallers.TTL_NS - 1));
        assertEquals(OTHER, callers.packageForUid(APP_UID, T0 + OutboundCallers.TTL_NS));
        assertEquals(1, callers.cached());
    }

    @Test
    void aClockThatWentBackwardsDoesNotKeepAnEntryAlive() {
        resolver.packages.put(APP_UID, new String[] {APP});
        assertEquals(APP, callers.packageForUid(APP_UID, T0));
        resolver.packages.put(APP_UID, new String[] {OTHER});

        assertEquals(OTHER, callers.packageForUid(APP_UID, T0 - 1));
    }

    @Test
    void theMapKeepsABoundedNumberOfUids() {
        int n = OutboundCallers.MAX_ENTRIES + 8;
        for (int i = 0; i < n; i++) {
            resolver.packages.put(20_000 + i, new String[] {"com.example.app" + i});
            assertEquals("com.example.app" + i, callers.packageForUid(20_000 + i, T0));
        }

        assertEquals(OutboundCallers.MAX_ENTRIES, callers.cached());

        // The oldest uid was dropped, so it costs a second lookup; the newest one does not.
        resolver.lookups.clear();
        callers.packageForUid(20_000 + n - 1, T0);
        callers.packageForUid(20_000, T0);
        assertEquals(List.of(20_000), resolver.lookups);
    }

    // ------------------------------------------------------------------ package name form

    @Test
    void packageNamesAreRecognisedByForm() {
        assertTrue(OutboundCallers.isPackageName("com.example.sender"));
        assertTrue(OutboundCallers.isPackageName("com.Example_1.app2"));
        assertTrue(OutboundCallers.isPackageName("android"));
        assertTrue(OutboundCallers.isPackageName(INTERNAL));
        assertTrue(OutboundCallers.isPackageName(OutboundCallers.PHONE_PACKAGE));

        assertFalse(OutboundCallers.isPackageName(null));
        assertFalse(OutboundCallers.isPackageName(""));
        assertFalse(OutboundCallers.isPackageName("sender"), "one segment");
        assertFalse(OutboundCallers.isPackageName(DEST), "a number");
        assertFalse(OutboundCallers.isPackageName("15550100.5"));
        assertFalse(OutboundCallers.isPackageName("com..example"));
        assertFalse(OutboundCallers.isPackageName(".com.example"));
        assertFalse(OutboundCallers.isPackageName("com.example."));
        assertFalse(OutboundCallers.isPackageName("com.1example"));
        assertFalse(OutboundCallers.isPackageName("com._example"));
        assertFalse(OutboundCallers.isPackageName("com.example sender"));
        assertFalse(OutboundCallers.isPackageName("com.example/sender"));
        assertFalse(OutboundCallers.isPackageName("com." + "a".repeat(260)), "too long");
    }

    // ------------------------------------------------------------------ helpers

    /** A hidden data send as the request hook builds it. */
    private static OutboundRequest dataRequest(String pkg, int uid) {
        return new OutboundRequest("sendDataForSubscriber", OutboundKind.DATA, pkg, null, 1, DEST, null, 9200, -1, 3,
                null, false, uid, null, null);
    }
}
