package dev.nightjar.app.feature.health

import dev.nightjar.app.data.model.HookStatus
import dev.nightjar.app.domain.protection.ModuleInstallState
import dev.nightjar.app.domain.protection.ProtectionReason
import dev.nightjar.app.domain.protection.ProtectionReport
import dev.nightjar.contract.HookState
import dev.nightjar.contract.ProtectionState
import kotlinx.coroutines.CancellationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class HealthStatusLogicTest {
    private val report =
        ProtectionReport(
            state = ProtectionState.PROTECTED,
            reason = ProtectionReason.NONE,
            blockingPaused = false,
            firewallAvailable = true,
            firewallEnabled = true,
        )

    private val healthy =
        HealthUiState(
            loading = false,
            report = report,
            moduleState = ModuleInstallState.INSTALLED,
            rooted = true,
            framework = true,
            hooksLive = 6,
            hooksTotal = 6,
            rules = RulesHealth(),
            payloadNewer = false,
        )

    private fun status(
        state: HealthUiState,
        researcher: Boolean = true,
    ): HealthStatus = HealthStatusLogic.of(state, HealthChecklist.evaluate(state, researcher))

    private fun List<HealthCheck>.stateOf(id: HealthCheckId): HealthCheckState? = firstOrNull { it.id == id }?.state

    private fun hook(
        id: String,
        state: HookState,
    ) = HookStatus(
        buildFingerprint = "fp",
        hookId = id,
        state = state,
        errorCount = 0,
        lastError = null,
        updatedAt = 0,
    )

    // ------------------------------------------------------------------ status card

    @Test
    fun `a new screen starts with Starting and no open check`() {
        val first = status(HealthUiState())
        assertEquals(HealthStatusKind.STARTING, first.kind)
        assertEquals(0, first.openChecks)
        assertFalse(first.checksKnown)
    }

    @Test
    fun `a report that arrives during the first read shows without a check count`() {
        // The default values of the state (no framework, module not installed) are not results of a read.
        val early = status(HealthUiState(report = report))
        assertEquals(HealthStatusKind.REPORT, early.kind)
        assertEquals(0, early.openChecks)
        assertFalse(early.checksKnown)
    }

    @Test
    fun `a healthy phone shows the report with all checks known and none open`() {
        assertEquals(HealthStatus(HealthStatusKind.REPORT, openChecks = 0, checksKnown = true), status(healthy))
    }

    @Test
    fun `open checks are counted only after the read`() {
        val problems = healthy.copy(lostEvents = 3, rules = RulesHealth(behind = true))
        assertEquals(HealthStatus(HealthStatusKind.REPORT, openChecks = 2, checksKnown = true), status(problems))
    }

    @Test
    fun `no report after the read is still Starting, not a fault`() {
        assertEquals(HealthStatusKind.STARTING, status(healthy.copy(report = null)).kind)
    }

    @Test
    fun `a failed first read shows no status card`() {
        val failed = HealthUiState(loading = false, refreshFailed = true, moduleKnown = false)
        assertEquals(HealthStatusKind.NONE, status(failed).kind)
    }

    @Test
    fun `a failed read with an older report keeps the report`() {
        assertEquals(HealthStatusKind.REPORT, status(healthy.copy(refreshFailed = true)).kind)
    }

    // ------------------------------------------------------------------ refresh result

    @Test
    fun `a refresh with only successful reads did not fail`() {
        assertFalse(HealthStatusLogic.refreshFailed(emptyList()))
        assertFalse(HealthStatusLogic.refreshFailed(listOf(Result.success(Unit), Result.success(1))))
    }

    @Test
    fun `one read that stopped with an error fails the refresh`() {
        assertTrue(HealthStatusLogic.refreshFailed(listOf(Result.success(Unit), Result.failure<Unit>(IOException("read")))))
        assertTrue(HealthStatusLogic.refreshFailed(listOf(Result.failure<Unit>(IllegalStateException("state")))))
    }

    @Test
    fun `a cancelled read is not a failed refresh`() {
        assertFalse(HealthStatusLogic.refreshFailed(listOf(Result.failure<Unit>(CancellationException("replaced")))))
        assertTrue(
            HealthStatusLogic.refreshFailed(
                listOf(
                    Result.failure<Unit>(CancellationException("replaced")),
                    Result.failure<Unit>(IOException("read")),
                ),
            ),
        )
    }

    // ------------------------------------------------------------------ checks without a result

    @Test
    fun `without a module read the module and framework checks are unknown, not failed`() {
        val unread = HealthUiState(loading = false, report = report, refreshFailed = true, moduleKnown = false)
        val checks = HealthChecklist.evaluate(unread, researcher = false)
        assertEquals(HealthCheckState.UNKNOWN, checks.stateOf(HealthCheckId.MODULE))
        assertEquals(HealthCheckState.UNKNOWN, checks.stateOf(HealthCheckId.FRAMEWORK))
        assertFalse(checks.first { it.id == HealthCheckId.MODULE }.needsFix)
        assertFalse(checks.first { it.id == HealthCheckId.FRAMEWORK }.needsFix)
    }

    @Test
    fun `an unknown check is not an open check and stops All checks OK`() {
        val unread = healthy.copy(refreshFailed = true, moduleKnown = false)
        val result = status(unread)
        assertEquals(0, result.openChecks)
        assertFalse(result.checksKnown)
    }

    @Test
    fun `with a module read a missing framework still fails`() {
        val missing = healthy.copy(moduleState = ModuleInstallState.NOT_INSTALLED, framework = false)
        val checks = HealthChecklist.evaluate(missing, researcher = false)
        assertEquals(HealthCheckState.FAILED, checks.stateOf(HealthCheckId.MODULE))
        assertEquals(HealthCheckState.FAILED, checks.stateOf(HealthCheckId.FRAMEWORK))
    }

    // ------------------------------------------------------------------ hooks check

    @Test
    fun `hooks that are not applicable do not open the hooks check`() {
        val state = healthy.copy(hooksLive = 5, hooksTotal = 7, hooksNotApplicable = 2)
        assertEquals(HealthCheckState.OK, HealthChecklist.evaluate(state, researcher = true).stateOf(HealthCheckId.HOOKS))
        assertEquals(0, status(state).openChecks)
    }

    @Test
    fun `a failed hook opens the hooks check`() {
        val state = healthy.copy(hooksLive = 4, hooksTotal = 7, hooksNotApplicable = 2, hooksFailed = 1)
        assertEquals(HealthCheckState.WARNING, HealthChecklist.evaluate(state, researcher = true).stateOf(HealthCheckId.HOOKS))
    }

    @Test
    fun `a hook that is off opens the hooks check`() {
        val state = healthy.copy(hooksLive = 5, hooksTotal = 7, hooksNotApplicable = 1, hooksOff = 1)
        assertEquals(HealthCheckState.WARNING, HealthChecklist.evaluate(state, researcher = true).stateOf(HealthCheckId.HOOKS))
    }

    @Test
    fun `the hooks check stays out of Simple mode, so a failed hook does not count there`() {
        val state = healthy.copy(hooksLive = 4, hooksTotal = 7, hooksNotApplicable = 2, hooksFailed = 1)
        assertEquals(0, status(state, researcher = false).openChecks)
        assertEquals(1, status(state, researcher = true).openChecks)
    }

    // ------------------------------------------------------------------ hook counts

    @Test
    fun `hook counts put each state in one group`() {
        val counts =
            hookCounts(
                listOf(
                    hook("a", HookState.LIVE),
                    hook("b", HookState.LIVE),
                    hook("c", HookState.NOT_APPLICABLE),
                    hook("d", HookState.FAILED),
                    hook("e", HookState.NOT_FOUND),
                    hook("f", HookState.DISABLED),
                ),
            )
        assertEquals(HookCounts(live = 2, total = 6, notApplicable = 1, failed = 2, off = 1), counts)
        assertEquals(counts.total, counts.live + counts.notApplicable + counts.failed + counts.off)
    }

    @Test
    fun `live and not applicable hooks only are healthy but not all live`() {
        val counts = hookCounts(listOf(hook("a", HookState.LIVE), hook("b", HookState.NOT_APPLICABLE)))
        assertTrue(counts.healthy)
        assertFalse(counts.allLive)
    }

    @Test
    fun `a failed, missing or disabled hook is not healthy`() {
        listOf(HookState.FAILED, HookState.NOT_FOUND, HookState.DISABLED).forEach { state ->
            assertFalse(hookCounts(listOf(hook("a", HookState.LIVE), hook("b", state))).healthy, state.name)
        }
    }

    @Test
    fun `an empty hook table is not healthy`() {
        val counts = hookCounts(emptyList())
        assertEquals(HookCounts(live = 0, total = 0), counts)
        assertFalse(counts.healthy)
    }
}
