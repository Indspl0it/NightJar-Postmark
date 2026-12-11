package dev.nightjar.app.feature.detail

import dev.nightjar.app.R
import dev.nightjar.app.domain.protection.ProtectionReason
import dev.nightjar.app.domain.protection.ProtectionReport
import dev.nightjar.app.feature.classify.QuarantineReleaser
import dev.nightjar.app.feature.classify.ReleaseOutcome
import dev.nightjar.contract.ProtectionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/** APPDATA-X03: a release failure code never reaches the user as text; each known code has its own message. */
class ReleaseTextTest {
    @Test
    fun `known codes map to their own text`() {
        assertEquals(R.string.release_not_active, releaseFailureRes("RELEASE_NOT_ACTIVE"))
        assertEquals(R.string.release_no_pdu, releaseFailureRes("RELEASE_NO_PDU"))
        assertEquals(R.string.release_timeout, releaseFailureRes("RELEASE_TIMEOUT"))
    }

    @Test
    fun `an unknown code gets the general text`() {
        assertEquals(R.string.release_failed, releaseFailureRes("RELEASE_OUT_OF_MEMORY"))
        assertEquals(R.string.release_failed, releaseFailureRes(""))
    }

    @Test
    fun `no connection to the module has the not-active code`() {
        assertEquals(R.string.release_not_active, releaseFailureRes(RELEASE_NOT_ACTIVE))
    }

    @Test
    fun `without a handshake in this boot the module is not active`() {
        assertEquals(ReleaseBlocker.MODULE_NOT_ACTIVE, notActiveBlocker(null))
        val notActive =
            ProtectionReport(
                state = ProtectionState.NOT_ACTIVE,
                reason = ProtectionReason.NO_HANDSHAKE_THIS_BOOT,
                blockingPaused = false,
                firewallAvailable = false,
                firewallEnabled = false,
            )
        assertEquals(ReleaseBlocker.MODULE_NOT_ACTIVE, notActiveBlocker(notActive))
    }

    @Test
    fun `with a handshake in this boot only the connection is missing`() {
        val protecting =
            ProtectionReport(
                state = ProtectionState.PROTECTED,
                reason = ProtectionReason.NONE,
                blockingPaused = false,
                firewallAvailable = true,
                firewallEnabled = true,
            )
        assertEquals(ReleaseBlocker.NO_CONNECTION, notActiveBlocker(protecting))
        // The module runs, but its capture hooks failed: the module is there, so the cause is the connection.
        val unsupported = protecting.copy(state = ProtectionState.UNSUPPORTED, reason = ProtectionReason.CAPTURE_TIER_FAILED)
        assertEquals(ReleaseBlocker.NO_CONNECTION, notActiveBlocker(unsupported))
    }

    @Test
    fun `each blocker has its own text, and none is the old placeholder`() {
        val texts = ReleaseBlocker.entries.map { it.text }
        assertEquals(texts.size, texts.toSet().size)
        for (blocker in ReleaseBlocker.entries) {
            assertNotEquals(R.string.detail_release_unavailable, blocker.text, blocker.name)
        }
        assertEquals(R.string.md_release_module_not_active, ReleaseBlocker.MODULE_NOT_ACTIVE.text)
        assertEquals(R.string.md_release_no_connection, ReleaseBlocker.NO_CONNECTION.text)
        assertEquals(R.string.md_release_not_started, ReleaseBlocker.NOT_STARTED.text)
        assertEquals(R.string.md_release_no_releaser, ReleaseBlocker.NO_RELEASER.text)
        assertEquals(R.string.md_release_service_restarted, ReleaseBlocker.SERVICE_RESTARTED.text)
    }

    // ------------------------------------------------------------ the phone service restarted

    @Test
    fun `a phone service that stopped has its own code and its own text`() {
        assertNotEquals(RELEASE_NOT_ACTIVE, RELEASE_SERVICE_RESTARTED)
        assertEquals(R.string.md_release_service_restarted, releaseFailureRes(RELEASE_SERVICE_RESTARTED))
        assertNotEquals(releaseFailureRes(RELEASE_NOT_ACTIVE), releaseFailureRes(RELEASE_SERVICE_RESTARTED))
    }

    @Test
    fun `a phone service that stopped is not shown as module not active`() =
        runTest {
            var reads = 0
            // Also with a report that says "not active": the death of the phone service ended the handshake.
            val text =
                releaseProblemRes(RELEASE_SERVICE_RESTARTED) {
                    reads++
                    notActiveReport
                }

            assertEquals(ReleaseBlocker.SERVICE_RESTARTED.text, text)
            assertNotEquals(ReleaseBlocker.MODULE_NOT_ACTIVE.text, text)
            assertNotEquals(ReleaseBlocker.NO_CONNECTION.text, text)
            assertEquals(0, reads, "the report is read only for the not-active code")
        }

    // ------------------------------------------------------------ one mapping for Home, Messages and Detail

    @Test
    fun `the not-active code reads the report and gives the cause`() =
        runTest {
            assertEquals(ReleaseBlocker.MODULE_NOT_ACTIVE.text, releaseProblemRes(RELEASE_NOT_ACTIVE) { null })
            assertEquals(ReleaseBlocker.MODULE_NOT_ACTIVE.text, releaseProblemRes(RELEASE_NOT_ACTIVE) { notActiveReport })
            assertEquals(ReleaseBlocker.NO_CONNECTION.text, releaseProblemRes(RELEASE_NOT_ACTIVE) { protectedReport })
        }

    @Test
    fun `an other code has the text of the code and does not read the report`() =
        runTest {
            val noReport: suspend () -> ProtectionReport? = { error("the report is not needed") }

            assertEquals(R.string.release_timeout, releaseProblemRes("RELEASE_TIMEOUT", noReport))
            assertEquals(R.string.release_no_pdu, releaseProblemRes("RELEASE_NO_PDU", noReport))
            assertEquals(R.string.release_failed, releaseProblemRes("RELEASE_OUT_OF_MEMORY", noReport))
        }

    @Test
    fun `a release that works is released`() =
        runTest {
            val releaser = FakeReleaser { ReleaseOutcome.Released }

            assertEquals(ReleaseAttempt.Released, attemptRelease(setOf(releaser), MESSAGE_ID) { null })
            assertEquals(listOf(MESSAGE_ID), releaser.released)
        }

    @Test
    fun `without a releaser the text says that this version cannot release`() =
        runTest {
            assertEquals(
                ReleaseAttempt.NotReleased(ReleaseBlocker.NO_RELEASER.text),
                attemptRelease(emptySet(), MESSAGE_ID) { protectedReport },
            )
        }

    @Test
    fun `a releaser that throws gives the not-started text`() =
        runTest {
            val releaser = FakeReleaser { throw IllegalStateException("fake database error") }

            assertEquals(
                ReleaseAttempt.NotReleased(ReleaseBlocker.NOT_STARTED.text),
                attemptRelease(setOf(releaser), MESSAGE_ID) { protectedReport },
            )
        }

    @Test
    fun `a cancelled release is thrown again and is not a failure text`() {
        val releaser = FakeReleaser { throw CancellationException("fake cancel") }

        assertThrows(CancellationException::class.java) {
            // `runTest` would hide the exception as a cancelled test body; a plain blocking call shows it.
            kotlinx.coroutines.runBlocking { attemptRelease(setOf(releaser), MESSAGE_ID) { null } }
        }
    }

    @Test
    fun `each failure of the gateway gets the text of its cause`() =
        runTest {
            suspend fun textOf(
                code: String,
                report: ProtectionReport?,
            ): ReleaseAttempt = attemptRelease(setOf(FakeReleaser { ReleaseOutcome.Failed(code) }), MESSAGE_ID) { report }

            assertEquals(
                ReleaseAttempt.NotReleased(ReleaseBlocker.MODULE_NOT_ACTIVE.text),
                textOf(RELEASE_NOT_ACTIVE, notActiveReport),
            )
            assertEquals(
                ReleaseAttempt.NotReleased(ReleaseBlocker.NO_CONNECTION.text),
                textOf(RELEASE_NOT_ACTIVE, protectedReport),
            )
            assertEquals(
                ReleaseAttempt.NotReleased(ReleaseBlocker.SERVICE_RESTARTED.text),
                textOf(RELEASE_SERVICE_RESTARTED, notActiveReport),
            )
            assertEquals(ReleaseAttempt.NotReleased(R.string.release_timeout), textOf("RELEASE_TIMEOUT", protectedReport))
        }

    @Test
    fun `no failure of an attempt is the old placeholder`() =
        runTest {
            val attempts =
                listOf(
                    attemptRelease(emptySet(), MESSAGE_ID) { null },
                    attemptRelease(setOf(FakeReleaser { throw IllegalStateException("fake") }), MESSAGE_ID) { null },
                    attemptRelease(setOf(FakeReleaser { ReleaseOutcome.Failed(RELEASE_NOT_ACTIVE) }), MESSAGE_ID) { null },
                    attemptRelease(setOf(FakeReleaser { ReleaseOutcome.Failed(RELEASE_SERVICE_RESTARTED) }), MESSAGE_ID) { null },
                )
            for (attempt in attempts) {
                val text = (attempt as ReleaseAttempt.NotReleased).text
                assertNotEquals(R.string.detail_release_unavailable, text)
            }
        }

    /** A releaser with a fixed answer. It records the ids it was asked to release. */
    private class FakeReleaser(
        private val answer: () -> ReleaseOutcome,
    ) : QuarantineReleaser {
        val released = mutableListOf<Long>()

        override suspend fun release(messageId: Long): ReleaseOutcome {
            released += messageId
            return answer()
        }
    }

    private val notActiveReport =
        ProtectionReport(
            state = ProtectionState.NOT_ACTIVE,
            reason = ProtectionReason.NO_HANDSHAKE_THIS_BOOT,
            blockingPaused = false,
            firewallAvailable = false,
            firewallEnabled = false,
        )

    private val protectedReport =
        ProtectionReport(
            state = ProtectionState.PROTECTED,
            reason = ProtectionReason.NONE,
            blockingPaused = false,
            firewallAvailable = true,
            firewallEnabled = true,
        )

    private companion object {
        /** A synthetic row id. */
        const val MESSAGE_ID = 42L
    }
}
