package dev.nightjar.app.feature.settings

import dev.nightjar.app.core.settings.DigestMode
import dev.nightjar.app.core.settings.LockTimeout
import dev.nightjar.app.core.settings.Retention
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.core.settings.UiMode
import dev.nightjar.app.ui.theme.NjAccent
import dev.nightjar.contract.ClassId

/**
 * What a row of Settings can change or ask for. [SettingsViewModel] is the real implementation. A screenshot test and a
 * preview use [NoSettingsEdits], so each screen renders from fixed state with no ViewModel.
 *
 * A `set…` function writes the setting at once. A `request…` function can open a confirmation first.
 */
@Suppress("TooManyFunctions") // One function per row of Settings: the width is the catalogue's.
interface SettingsEdits {
    fun requestMode(mode: UiMode)

    fun setTheme(theme: ThemeMode)

    fun setDynamicColor(enabled: Boolean)

    fun setAutoReview(enabled: Boolean)

    fun setAccent(accent: NjAccent)

    fun setTrueBlack(enabled: Boolean)

    fun setFloatingBar(enabled: Boolean)

    fun setListAnimations(enabled: Boolean)

    fun setListBounce(enabled: Boolean)

    fun setReduceMotion(enabled: Boolean)

    fun setHaptics(enabled: Boolean)

    fun setNotifySuspicious(enabled: Boolean)

    fun setNotifyNotable(enabled: Boolean)

    fun setNotifyCb(enabled: Boolean)

    fun setDigest(mode: DigestMode)

    fun setRateLimit(minutes: Int)

    fun setSilentCount(count: Int)

    fun setSilentWindow(minutes: Int)

    fun setSilentNewSender(enabled: Boolean)

    fun setSilentRoaming(enabled: Boolean)

    fun setSuplGrace(minutes: Int)

    fun requestSeverity(classId: ClassId)

    fun setOutgoingEnabled(enabled: Boolean)

    fun setOutgoingLogVisible(enabled: Boolean)

    fun setCbLog(enabled: Boolean)

    fun setCbAllChannels(enabled: Boolean)

    fun setMaskNumbers(enabled: Boolean)

    fun setHideInNotifications(enabled: Boolean)

    fun setBlockScreenshots(enabled: Boolean)

    fun setLockTimeout(timeout: LockTimeout)

    fun setAppLock(enabled: Boolean)

    fun requestRetention(target: Retention)

    fun requestDeleteAll()

    fun requestRemoveModule()

    fun requestRestartPhone()

    fun setDebugLogging(enabled: Boolean)

    /** [undoable] is false for the write that an Undo made, so the screen does not offer Undo again. */
    fun setSafeMode(
        enabled: Boolean,
        undoable: Boolean = true,
    )
}

/** Edits that do nothing: for a screenshot test or a preview, where the state is fixed. */
@Suppress("TooManyFunctions")
internal object NoSettingsEdits : SettingsEdits {
    override fun requestMode(mode: UiMode) = Unit

    override fun setTheme(theme: ThemeMode) = Unit

    override fun setDynamicColor(enabled: Boolean) = Unit

    override fun setAutoReview(enabled: Boolean) = Unit

    override fun setAccent(accent: NjAccent) = Unit

    override fun setTrueBlack(enabled: Boolean) = Unit

    override fun setFloatingBar(enabled: Boolean) = Unit

    override fun setListAnimations(enabled: Boolean) = Unit

    override fun setListBounce(enabled: Boolean) = Unit

    override fun setReduceMotion(enabled: Boolean) = Unit

    override fun setHaptics(enabled: Boolean) = Unit

    override fun setNotifySuspicious(enabled: Boolean) = Unit

    override fun setNotifyNotable(enabled: Boolean) = Unit

    override fun setNotifyCb(enabled: Boolean) = Unit

    override fun setDigest(mode: DigestMode) = Unit

    override fun setRateLimit(minutes: Int) = Unit

    override fun setSilentCount(count: Int) = Unit

    override fun setSilentWindow(minutes: Int) = Unit

    override fun setSilentNewSender(enabled: Boolean) = Unit

    override fun setSilentRoaming(enabled: Boolean) = Unit

    override fun setSuplGrace(minutes: Int) = Unit

    override fun requestSeverity(classId: ClassId) = Unit

    override fun setOutgoingEnabled(enabled: Boolean) = Unit

    override fun setOutgoingLogVisible(enabled: Boolean) = Unit

    override fun setCbLog(enabled: Boolean) = Unit

    override fun setCbAllChannels(enabled: Boolean) = Unit

    override fun setMaskNumbers(enabled: Boolean) = Unit

    override fun setHideInNotifications(enabled: Boolean) = Unit

    override fun setBlockScreenshots(enabled: Boolean) = Unit

    override fun setLockTimeout(timeout: LockTimeout) = Unit

    override fun setAppLock(enabled: Boolean) = Unit

    override fun requestRetention(target: Retention) = Unit

    override fun requestDeleteAll() = Unit

    override fun requestRemoveModule() = Unit

    override fun requestRestartPhone() = Unit

    override fun setDebugLogging(enabled: Boolean) = Unit

    override fun setSafeMode(
        enabled: Boolean,
        undoable: Boolean,
    ) = Unit
}
