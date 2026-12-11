package dev.nightjar.app.core.ipc

import android.os.IBinder
import android.os.IInterface
import android.os.Parcel
import dev.nightjar.app.data.repository.Clock
import dev.nightjar.app.feature.classify.ReleaseOutcome
import dev.nightjar.app.feature.detail.RELEASE_NOT_ACTIVE
import dev.nightjar.app.feature.detail.RELEASE_SERVICE_RESTARTED
import dev.nightjar.app.feature.protection.SessionRegistry
import dev.nightjar.contract.Control
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.FileDescriptor

/**
 * A release without a live control connection has two results, and they stay apart up to the release outcome:
 * "this app process has no connection" and "the phone service stopped a moment ago".
 */
class ReleaseGatewayResultTest {
    private var now = 1_000_000L
    private val clock = Clock { now }
    private val sessions = IpcSessionStore(SessionRegistry(clock), clock)
    private val connection = PayloadConnection(sessions)

    /** A control binder that a test can kill. It never gets a transaction: a dead binder is found before the call. */
    private class FakeBinder : IBinder {
        var recipient: IBinder.DeathRecipient? = null
        var alive = true

        override fun getInterfaceDescriptor(): String? = null

        override fun pingBinder(): Boolean = alive

        override fun isBinderAlive(): Boolean = alive

        override fun queryLocalInterface(descriptor: String): IInterface? = null

        override fun dump(
            fd: FileDescriptor,
            args: Array<out String>?,
        ) = Unit

        override fun dumpAsync(
            fd: FileDescriptor,
            args: Array<out String>?,
        ) = Unit

        override fun transact(
            code: Int,
            data: Parcel,
            reply: Parcel?,
            flags: Int,
        ): Boolean = error("a dead binder gets no transaction")

        override fun linkToDeath(
            recipient: IBinder.DeathRecipient,
            flags: Int,
        ) {
            this.recipient = recipient
        }

        override fun unlinkToDeath(
            recipient: IBinder.DeathRecipient,
            flags: Int,
        ): Boolean {
            val had = this.recipient === recipient
            this.recipient = null
            return had
        }

        /** The phone service stops, and the death watch of the session store hears it. */
        fun die() {
            alive = false
            recipient?.binderDied()
        }

        /** The phone service stops, and no death notification came yet. */
        fun dieSilently() {
            alive = false
        }
    }

    private fun hello(control: IBinder?) {
        sessions.begin(
            payloadVersion = "1.0",
            buildFingerprint = "fp",
            bootCount = 7,
            userUnlocked = true,
            control = control,
            droppedCount = 0,
            hookHealthJson = null,
        )
    }

    /** One release call with synthetic arguments. Without a live binder it returns before it writes a parcel. */
    private fun release(): ControlResult<ReleaseResult> = connection.release("event-1", emptyList(), "3gpp", 1)

    // ------------------------------------------------------------ the mapping of the gateway

    @Test
    fun `no session and a dead binder give different release codes`() {
        val noSession = releaseOutcomeOf(ControlResult.NoSession)
        val dead = releaseOutcomeOf(ControlResult.Dead)

        assertEquals(ReleaseOutcome.Failed(RELEASE_NOT_ACTIVE), noSession)
        assertEquals(ReleaseOutcome.Failed(RELEASE_SERVICE_RESTARTED), dead)
        assertNotEquals(noSession, dead)
    }

    @Test
    fun `a handled release is released and a result code keeps its reason`() {
        assertEquals(ReleaseOutcome.Released, releaseOutcomeOf(ControlResult.Ok(ReleaseResult.Released)))
        assertEquals(
            ReleaseOutcome.Failed("RELEASE_TIMEOUT"),
            releaseOutcomeOf(ControlResult.Ok(ReleaseCodes.map(Control.ReleaseResult.TIMEOUT))),
        )
    }

    @Test
    fun `a failed remote call gives the general code`() {
        assertEquals(
            ReleaseOutcome.Failed("RELEASE_GENERIC_FAILURE"),
            releaseOutcomeOf(ControlResult.Failed("remote failure")),
        )
    }

    // ------------------------------------------------------------ the result of the connection

    @Test
    fun `without a hello in this process the result is no session`() {
        assertFalse(sessions.controlDiedRecently)
        assertEquals(ControlResult.NoSession, release())
    }

    @Test
    fun `a session without a control binder is no session`() {
        hello(control = null)

        assertEquals(ControlResult.NoSession, release())
        assertFalse(sessions.controlDiedRecently)
    }

    @Test
    fun `a binder that is found dead at the call gives dead and ends the session`() {
        val binder = FakeBinder()
        hello(binder)
        binder.dieSilently()

        assertEquals(ControlResult.Dead, release())
        assertNull(sessions.session)
        assertTrue(sessions.controlDiedRecently)
    }

    @Test
    fun `after the death watch ended the session the result is still dead`() {
        val binder = FakeBinder()
        hello(binder)
        binder.die()
        assertNull(sessions.session)

        // The death watch was first. Without the stored death this read as "no session", so as "module not active".
        assertEquals(ControlResult.Dead, release())
        now += IpcSessionStore.CONTROL_RESTART_WINDOW_MS
        assertEquals(ControlResult.Dead, release())
    }

    @Test
    fun `when the phone service does not come back the result becomes no session`() {
        val binder = FakeBinder()
        hello(binder)
        binder.die()

        now += IpcSessionStore.CONTROL_RESTART_WINDOW_MS + 1

        assertFalse(sessions.controlDiedRecently)
        assertEquals(ControlResult.NoSession, release())
    }

    @Test
    fun `a clock that went back ends the restart window`() {
        val binder = FakeBinder()
        hello(binder)
        binder.die()

        now -= 1

        assertFalse(sessions.controlDiedRecently)
        assertEquals(ControlResult.NoSession, release())
    }

    @Test
    fun `the next hello ends the restart window`() {
        val first = FakeBinder()
        hello(first)
        first.die()
        assertTrue(sessions.controlDiedRecently)

        val second = FakeBinder()
        hello(second)
        assertFalse(sessions.controlDiedRecently)

        // The new phone service stops too: the window starts again from that death.
        now += IpcSessionStore.CONTROL_RESTART_WINDOW_MS * 2
        second.die()
        assertTrue(sessions.controlDiedRecently)
        assertEquals(ControlResult.Dead, release())
    }

    @Test
    fun `a session that the app drops is not a death`() {
        hello(FakeBinder())

        sessions.clear()

        assertFalse(sessions.controlDiedRecently)
        assertEquals(ControlResult.NoSession, release())
    }

    @Test
    fun `the late death of a replaced binder does not start the window`() {
        val first = FakeBinder()
        hello(first)
        val firstRecipient = checkNotNull(first.recipient)
        hello(FakeBinder())

        firstRecipient.binderDied()

        assertFalse(sessions.controlDiedRecently)
    }
}
