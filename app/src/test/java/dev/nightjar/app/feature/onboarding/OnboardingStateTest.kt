package dev.nightjar.app.feature.onboarding

import dev.nightjar.app.domain.protection.InstallCheck
import dev.nightjar.app.domain.protection.InstallCheckId
import dev.nightjar.app.feature.protection.InstallUiState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OnboardingStateTest {
    private fun checks(module: InstallCheck.State): List<InstallCheck> =
        listOf(
            InstallCheck(InstallCheckId.ROOT, InstallCheck.State.OK),
            InstallCheck(InstallCheckId.FRAMEWORK, InstallCheck.State.OK),
            InstallCheck(InstallCheckId.MODULE, module),
        )

    private val active =
        OnboardingUiState(step = OnboardingStep.DONE, checks = checks(InstallCheck.State.OK), checksRan = true)

    @Test
    fun `allowed notifications have no refusal state, also when Android reports blocked`() {
        assertEquals(NotificationPrompt.NOT_ASKED, NotificationPrompt.of(granted = true, blocked = false))
        assertEquals(NotificationPrompt.NOT_ASKED, NotificationPrompt.of(granted = true, blocked = true))
    }

    @Test
    fun `a refusal that Android can ask again is refused`() {
        assertEquals(NotificationPrompt.REFUSED, NotificationPrompt.of(granted = false, blocked = false))
    }

    @Test
    fun `a refusal that Android does not ask again is blocked`() {
        assertEquals(NotificationPrompt.BLOCKED, NotificationPrompt.of(granted = false, blocked = true))
    }

    @Test
    fun `a new state has not asked for notifications`() {
        assertEquals(NotificationPrompt.NOT_ASKED, OnboardingUiState().notificationPrompt)
    }

    @Test
    fun `the module is active only after a check run that found it active`() {
        assertTrue(active.moduleActive)
    }

    @Test
    fun `the module is not active before the first check run`() {
        assertFalse(OnboardingUiState().moduleActive)
        assertFalse(active.copy(checksRan = false).moduleActive)
    }

    @Test
    fun `a module that did not load this boot is not active`() {
        assertFalse(active.copy(checks = checks(InstallCheck.State.WARNING)).moduleActive)
        assertFalse(active.copy(checks = checks(InstallCheck.State.FAILED)).moduleActive)
    }

    @Test
    fun `a module that waits for the reboot is not active`() {
        val waiting =
            active.copy(
                checks = checks(InstallCheck.State.WARNING),
                install = InstallUiState.Success(needsReboot = true),
            )
        assertEquals(SetupAction.REBOOT, waiting.action)
        assertFalse(waiting.moduleActive)
    }

    @Test
    fun `a check error is not proof that the module is active`() {
        assertFalse(active.copy(error = true).moduleActive)
    }

    @Test
    fun `missing root or a missing framework is not active`() {
        val noRoot = active.checks.map { if (it.id == InstallCheckId.ROOT) InstallCheck(it.id, InstallCheck.State.FAILED) else it }
        val noFramework =
            active.checks.map { if (it.id == InstallCheckId.FRAMEWORK) InstallCheck(it.id, InstallCheck.State.FAILED) else it }
        assertFalse(active.copy(checks = noRoot).moduleActive)
        assertFalse(active.copy(checks = noFramework).moduleActive)
    }
}
