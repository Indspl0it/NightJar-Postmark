package dev.nightjar.app.feature.home

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The proof lines of the Home status header: a line is a fault only when the report proves the fault. */
class HomeStatusProofTest {
    @Test
    fun `protected with blocking hooks shows three live lines`() {
        assertEquals(
            StatusProof(module = ProofState.LIVE, capture = ProofState.LIVE, blocking = ProofState.LIVE),
            statusProof(HomeStatus.PROTECTED, firewallAvailable = true),
        )
    }

    @Test
    fun `blocking hooks that the phone does not have are absent and never a fault`() {
        assertEquals(
            StatusProof(module = ProofState.LIVE, capture = ProofState.LIVE, blocking = ProofState.ABSENT),
            statusProof(HomeStatus.PROTECTED, firewallAvailable = false),
        )
        assertEquals(
            StatusProof(module = ProofState.LIVE, capture = ProofState.LIVE, blocking = ProofState.ABSENT),
            statusProof(HomeStatus.MONITOR_ONLY, firewallAvailable = false),
        )
    }

    @Test
    fun `the blocking switch off shows blocking as off`() {
        assertEquals(
            StatusProof(module = ProofState.LIVE, capture = ProofState.LIVE, blocking = ProofState.OFF),
            statusProof(HomeStatus.MONITOR_ONLY, firewallAvailable = true),
        )
    }

    @Test
    fun `a pause and safe mode show blocking as paused with and without blocking hooks`() {
        val paused = StatusProof(module = ProofState.LIVE, capture = ProofState.LIVE, blocking = ProofState.PAUSED)
        for (status in listOf(HomeStatus.BLOCKING_PAUSED, HomeStatus.SAFE_MODE)) {
            for (available in listOf(true, false)) {
                assertEquals(paused, statusProof(status, available), "$status, blocking hooks $available")
            }
        }
    }

    @Test
    fun `a module that does not run is the one fault and the other lines are unknown`() {
        for (available in listOf(true, false)) {
            assertEquals(
                StatusProof(module = ProofState.FAULT, capture = ProofState.UNKNOWN, blocking = ProofState.UNKNOWN),
                statusProof(HomeStatus.NOT_ACTIVE, available),
            )
        }
    }

    @Test
    fun `a phone that is not supported has a live module and a capture fault`() {
        for (available in listOf(true, false)) {
            assertEquals(
                StatusProof(module = ProofState.LIVE, capture = ProofState.FAULT, blocking = ProofState.UNKNOWN),
                statusProof(HomeStatus.UNSUPPORTED, available),
            )
        }
    }

    @Test
    fun `a proof has a fault line only for a state with a proven fault`() {
        for (status in HomeStatus.entries) {
            for (available in listOf(true, false)) {
                val proof = statusProof(status, available)
                val hasFault = ProofState.FAULT in listOf(proof.module, proof.capture, proof.blocking)
                assertEquals(isProvenFault(status), hasFault, "$status, blocking hooks $available")
            }
        }
    }

    @Test
    fun `only not active and not supported are proven faults`() {
        assertTrue(isProvenFault(HomeStatus.NOT_ACTIVE))
        assertTrue(isProvenFault(HomeStatus.UNSUPPORTED))
        val others = HomeStatus.entries - setOf(HomeStatus.NOT_ACTIVE, HomeStatus.UNSUPPORTED)
        for (status in others) assertFalse(isProvenFault(status), status.name)
    }

    @Test
    fun `blocking is never a fault line`() {
        for (status in HomeStatus.entries) {
            for (available in listOf(true, false)) {
                assertFalse(statusProof(status, available).blocking == ProofState.FAULT, "$status, blocking hooks $available")
            }
        }
    }
}
