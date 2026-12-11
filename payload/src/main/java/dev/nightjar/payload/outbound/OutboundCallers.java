package dev.nightjar.payload.outbound;

import java.util.function.IntFunction;

/**
 * Finds the package that sent an outbound message when the {@code SmsController#send*} call did not name one.
 *
 * <p>An app may pass a null calling package: the framework then fills it from the calling uid, after the point where
 * the request hook reads the arguments. The request therefore carries a null package and the calling uid. This class
 * gives the event the same answer the framework reaches, in this order:
 * <ol>
 *   <li>the package of the request, when the caller named one (never replaced);
 *   <li>the package of the dispatcher tracker linked to the request: the framework resolved it itself;
 *   <li>the packages of the calling uid, from the package manager.
 * </ol>
 *
 * <p>A uid shared by several packages gives one package only, and the others stay out of the event. The phone uid
 * gives {@value #PHONE_PACKAGE} and the system uid gives {@value #SYSTEM_PACKAGE} when the uid has that package.
 * Otherwise the first package of the list is used: the framework fills a null calling package the same way, so a send
 * that reached the dispatcher and one that did not get the same package.
 *
 * <p>The package manager lookup is a binder call. It must run on the worker, never in a hook body. Lookups are kept
 * in a small map for {@link #TTL_NS}, so a multipart send costs one lookup. The entries expire because Android can
 * give the uid of a removed app to a new app, and the event must not name the old one. A failed lookup is not kept.
 *
 * <p>Thread: worker only (the map is not synchronised). {@link #isPackageName} and {@link #pick} are pure and safe
 * on any thread.
 */
public final class OutboundCallers {
    /** App id of the system uid; the uid of user {@code n} is {@code n * 100000 + appId}. */
    public static final int SYSTEM_APP_ID = 1000;
    /** App id of the phone uid. */
    public static final int PHONE_APP_ID = 1001;
    /** The package reported for the system uid. */
    public static final String SYSTEM_PACKAGE = "android";
    /** The package reported for the phone uid: the phone process itself. */
    public static final String PHONE_PACKAGE = "com.android.phone";

    /** Most uids kept; a new uid then replaces the oldest lookup. */
    static final int MAX_ENTRIES = 32;
    /** How long one lookup is trusted. */
    static final long TTL_NS = 60_000_000_000L;

    private static final int PER_USER_RANGE = 100_000;
    private static final int MAX_NAME_LENGTH = 255;

    /** A resolver that knows nothing: every lookup gives null. */
    public static final OutboundCallers NONE = new OutboundCallers(null);

    private final IntFunction<String[]> resolver;
    // The map: three parallel arrays and a write position, so the class adds no nested class to the payload dex.
    // A slot is in use when its package is not null. A full map overwrites its oldest lookup.
    private final int[] uids = new int[MAX_ENTRIES];
    private final String[] pkgs = new String[MAX_ENTRIES];
    private final long[] atNs = new long[MAX_ENTRIES];
    private int next;

    /**
     * @param resolver uid to packages, the runtime's package resolver ({@code packages::packagesForUid}); it may
     *     return null or throw. Null means no lookup at all.
     */
    public OutboundCallers(IntFunction<String[]> resolver) {
        this.resolver = resolver;
    }

    /**
     * The calling package for the event of {@code request}. Never throws.
     *
     * @param request the request as the hook read it; null gives null
     * @param trackerPackage the package of the linked dispatcher tracker, or null when no tracker was linked
     * @param nowNs elapsed time of the worker step, for the age of a kept lookup
     * @return the package, or null when the caller named none and neither the tracker nor the uid gives one
     */
    public String callingPackage(OutboundRequest request, String trackerPackage, long nowNs) {
        try {
            if (request == null) return null;
            String named = request.callingPackage();
            if (named != null && !named.isEmpty()) return named;
            if (isPackageName(trackerPackage)) return trackerPackage;
            return packageForUid(request.uid(), nowNs);
        } catch (Throwable t) {
            // Fail open: an unknown sender is recorded as unknown.
            return null;
        }
    }

    /**
     * The package of {@code uid}: from the map when the entry is fresh, else from the resolver. Never throws.
     *
     * @return null for a negative uid, a uid without a package, or a lookup that failed
     */
    public String packageForUid(int uid, long nowNs) {
        if (uid < 0 || resolver == null) return null;
        try {
            int slot = -1;
            for (int i = 0; i < MAX_ENTRIES; i++) {
                if (pkgs[i] != null && uids[i] == uid) {
                    slot = i;
                    break;
                }
            }
            if (slot >= 0) {
                long age = nowNs - atNs[slot];
                if (age >= 0 && age < TTL_NS) return pkgs[slot];
                pkgs[slot] = null;
            }
            String pkg = pick(uid, resolver.apply(uid));
            if (pkg == null) return null;
            if (slot < 0) {
                slot = next;
                next = (next + 1) % MAX_ENTRIES;
            }
            uids[slot] = uid;
            pkgs[slot] = pkg;
            atNs[slot] = nowNs;
            return pkg;
        } catch (Throwable t) {
            // The package manager is gone or refused the call: no package, and nothing is kept.
            return null;
        }
    }

    /**
     * The one package reported for {@code uid} out of {@code packages}. Entries that are not package names are
     * ignored.
     *
     * @return null when the list is null or has no package name
     */
    public static String pick(int uid, String[] packages) {
        if (packages == null) return null;
        String preferred = wellKnownPackage(uid);
        String first = null;
        for (String p : packages) {
            if (!isPackageName(p)) continue;
            if (p.equals(preferred)) return p;
            if (first == null) first = p;
        }
        return first;
    }

    /** The package that stands for a system uid, or null for every other uid. */
    private static String wellKnownPackage(int uid) {
        if (uid < 0) return null;
        int appId = uid % PER_USER_RANGE;
        if (appId == PHONE_APP_ID) return PHONE_PACKAGE;
        if (appId == SYSTEM_APP_ID) return SYSTEM_PACKAGE;
        return null;
    }

    /**
     * True when {@code s} has the form of an Android package name: two or more segments separated by a dot, each
     * segment a letter followed by letters, digits or underscores. {@value #SYSTEM_PACKAGE} is the one name with a
     * single segment.
     *
     * <p>This is a form check only; it does not ask whether the package is installed. It keeps a value that cannot
     * be a package (a phone number, a text) out of the package field. No allocation, so it is safe in a hook body.
     */
    public static boolean isPackageName(String s) {
        if (s == null) return false;
        int n = s.length();
        if (n == 0 || n > MAX_NAME_LENGTH) return false;
        if (SYSTEM_PACKAGE.equals(s)) return true;
        boolean segmentStart = true;
        boolean dotted = false;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            boolean letter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
            if (segmentStart) {
                if (!letter) return false;
                segmentStart = false;
            } else if (c == '.') {
                segmentStart = true;
                dotted = true;
            } else if (!letter && !(c >= '0' && c <= '9') && c != '_') {
                return false;
            }
        }
        return dotted && !segmentStart;
    }

    /** Uids kept now (tests). */
    int cached() {
        int n = 0;
        for (String p : pkgs) {
            if (p != null) n++;
        }
        return n;
    }
}
