package dev.nightjar.payload.ipc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nightjar.contract.Ipc;
import dev.nightjar.payload.store.OutboundEvent;
import dev.nightjar.payload.store.RingBuffer;
import dev.nightjar.payload.testing.FakeClock;
import dev.nightjar.payload.testing.FakeEnv;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The worker does not start a stopped app process for routine work, and still starts it for an event. */
class IpcWorkerLivenessTest {

    static final class FakeWatch implements AppWatch {
        Runnable onDeath;
        int links;

        @Override
        public boolean watch(Object binder, Runnable death) {
            links++;
            onDeath = death;
            return true;
        }
    }

    private static final Object ALIVE = new Object();

    private static IpcReply hello(String sessionId, boolean withAlive) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(Ipc.Key.IPC_VERSION, Ipc.VERSION);
        values.put(Ipc.Key.SESSION_ID, sessionId);
        if (withAlive) values.put(Ipc.Key.APP_ALIVE, ALIVE);
        return new IpcReply(values);
    }

    private static IpcWorker worker(IpcWorkerTest.FakeTransport transport, RingBuffer ring, FakeClock clock) {
        return new IpcWorker(new FakeEnv(), new IpcWorkerTest.FakeTarget(), ring, new IpcWorkerTest.FakeConfig(),
                transport, new IpcWorkerTest.FakeSigner(), clock, new dev.nightjar.payload.log.PLog(clock, null),
                null, null, null);
    }

    /** Runs the worker for {@code ms} of fake time in idle-poll steps. */
    private static void run(IpcWorker w, FakeClock clock, long ms) {
        for (long t = 0; t < ms; t += IpcWorker.IDLE_POLL_MS) {
            clock.advanceMs(IpcWorker.IDLE_POLL_MS);
            w.tick();
        }
    }

    @Test
    void aStoppedAppIsNotStartedForRoutineWork() {
        IpcWorkerTest.FakeTransport transport = new IpcWorkerTest.FakeTransport();
        transport.handlers.put(Ipc.Method.HELLO, r -> hello("s-1", true));
        FakeClock clock = new FakeClock(0);
        FakeWatch watch = new FakeWatch();
        IpcWorker w = worker(transport, new RingBuffer(), clock);
        w.setAppWatch(watch);
        w.tick();
        w.tick();
        assertTrue(w.connected());
        assertEquals(1, watch.links);
        int before = transport.calls.size();

        watch.onDeath.run();
        run(w, clock, 4 * IpcWorker.KEEPALIVE_MS);

        assertEquals(before, transport.calls.size());
        assertFalse(w.connected());
        assertTrue(w.dormant());
        assertEquals(IpcWorker.IDLE_POLL_MS, w.nextDelayMs());
    }

    @Test
    void aLiveWatchedAppGetsNoKeepaliveCall() {
        IpcWorkerTest.FakeTransport transport = new IpcWorkerTest.FakeTransport();
        transport.handlers.put(Ipc.Method.HELLO, r -> hello("s-1", true));
        FakeClock clock = new FakeClock(0);
        IpcWorker w = worker(transport, new RingBuffer(), clock);
        w.setAppWatch(new FakeWatch());
        w.tick();
        w.tick();
        int before = transport.calls.size();

        run(w, clock, 4 * IpcWorker.KEEPALIVE_MS);

        assertEquals(before, transport.calls.size());
        assertTrue(w.connected());
    }

    @Test
    void anEventStartsTheStoppedAppAndRenewsTheSession() {
        IpcWorkerTest.FakeTransport transport = new IpcWorkerTest.FakeTransport();
        int[] n = {0};
        transport.handlers.put(Ipc.Method.HELLO, r -> hello("s-" + (++n[0]), true));
        transport.handlers.put(Ipc.Method.EVENTS,
                r -> new IpcReply(Map.of(Ipc.Key.ACKED, "[\"" + Ipc.ackKey("e1", 1) + "\"]")));
        FakeClock clock = new FakeClock(0);
        FakeWatch watch = new FakeWatch();
        RingBuffer ring = new RingBuffer();
        IpcWorker w = worker(transport, ring, clock);
        w.setAppWatch(watch);
        w.tick();
        w.tick(); // the health document goes; nothing is left to send
        watch.onDeath.run();
        run(w, clock, IpcWorker.KEEPALIVE_MS);
        assertEquals(1, transport.count(Ipc.Method.HELLO));

        ring.add(new OutboundEvent("e1", 1, "{}", 2));
        w.onEventSealed();
        w.tick();
        assertEquals(2, transport.count(Ipc.Method.HELLO));
        assertEquals("s-2", w.sessionId());
        assertEquals(2, watch.links);
        run(w, clock, IpcWorker.IDLE_POLL_MS);

        assertEquals(1, transport.count(Ipc.Method.EVENTS));
        assertEquals(0, ring.pendingCount());
    }

    @Test
    void anAppStartSignalRenewsTheSessionAtOnce() {
        IpcWorkerTest.FakeTransport transport = new IpcWorkerTest.FakeTransport();
        transport.handlers.put(Ipc.Method.HELLO, r -> hello("s-1", true));
        FakeClock clock = new FakeClock(0);
        FakeWatch watch = new FakeWatch();
        IpcWorker w = worker(transport, new RingBuffer(), clock);
        w.setAppWatch(watch);
        w.tick();
        w.tick(); // the health document goes; nothing is left to send
        watch.onDeath.run();
        w.tick();
        assertTrue(w.dormant());

        w.onAppStarted();
        assertEquals(50L, w.nextDelayMs());
        w.tick();

        assertEquals(2, transport.count(Ipc.Method.HELLO));
        assertTrue(w.connected());
    }

    @Test
    void aLateDeathCallbackOfAnOlderLinkIsIgnored() {
        IpcWorkerTest.FakeTransport transport = new IpcWorkerTest.FakeTransport();
        transport.handlers.put(Ipc.Method.HELLO, r -> hello("s-1", true));
        FakeClock clock = new FakeClock(0);
        FakeWatch watch = new FakeWatch();
        IpcWorker w = worker(transport, new RingBuffer(), clock);
        w.setAppWatch(watch);
        w.tick();
        Runnable old = watch.onDeath;
        w.invalidateSession("unlock");
        w.tick();
        assertEquals(2, watch.links);

        old.run();
        w.tick();

        assertTrue(w.connected());
        assertFalse(w.dormant());
    }

    @Test
    void anOldAppWithoutTheLivenessBinderKeepsTheKeepalive() {
        IpcWorkerTest.FakeTransport transport = new IpcWorkerTest.FakeTransport();
        transport.handlers.put(Ipc.Method.HELLO, r -> hello("s-1", false));
        FakeClock clock = new FakeClock(0);
        FakeWatch watch = new FakeWatch();
        IpcWorker w = new IpcWorker(new FakeEnv(), new IpcWorkerTest.FakeTarget(), new RingBuffer(),
                new IpcWorkerTest.FakeConfig(), transport, new IpcWorkerTest.FakeSigner(), clock,
                new dev.nightjar.payload.log.PLog(clock, null), null, null, new HookHealthSource() {
                    @Override
                    public String hookHealthJson() {
                        return "{}";
                    }

                    @Override
                    public long droppedCount() {
                        return 0L;
                    }
                });
        w.setAppWatch(watch);
        w.tick();
        w.tick();
        assertEquals(0, watch.links);
        long before = transport.count(Ipc.Method.HOOK_HEALTH);

        run(w, clock, IpcWorker.KEEPALIVE_MS + IpcWorker.IDLE_POLL_MS);

        assertEquals(before + 1, transport.count(Ipc.Method.HOOK_HEALTH));
    }
}
