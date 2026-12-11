// The file is named for the group of functions it holds; ChannelRow is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.DigestMode
import dev.nightjar.app.core.settings.LockTimeout
import dev.nightjar.app.core.settings.Settings
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.notify.ChannelId
import dev.nightjar.app.feature.known.KnownTab
import dev.nightjar.app.feature.rules.classLabelRes
import dev.nightjar.app.ui.components.NjAccessState
import dev.nightjar.app.ui.components.NjCaption
import dev.nightjar.app.ui.components.NjErrorState
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjInfoBanner
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjLoadingState
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSectionHeader
import dev.nightjar.app.ui.components.NjSwitchRow
import dev.nightjar.app.ui.components.NjVerdictChip
import dev.nightjar.app.ui.components.familyLabel
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.nav.Route
import dev.nightjar.app.ui.theme.NjSpacing

// The sub-screens of Settings. Each page is a stateless composable over [SettingsEnv]: the settings, the phone state
// and the actions come in, so a screenshot test shows each state from fixed values (SettingsSamples.kt).

// ------------------------------------------------------------------ list items

/**
 * The item a settings list shows while the stored settings are not read: the loading card, or the failed state with
 * one action that waits for the settings again.
 */
internal fun LazyListScope.settingsLoadItem(
    load: SettingsLoad,
    onRetry: () -> Unit,
) {
    item(key = "load", contentType = "state") {
        val modifier = Modifier.padding(horizontal = NjSpacing.m).njEnter(1)
        if (load == SettingsLoad.FAILED) {
            NjErrorState(
                title = stringResource(R.string.nj_pages_load_failed_title),
                modifier = modifier,
                spoken = stringResource(R.string.nj_pages_load_failed_body),
                actionLabel = stringResource(R.string.nj_pages_load_retry),
                onAction = onRetry,
            )
        } else {
            NjLoadingState(modifier = modifier, label = stringResource(R.string.nj_pages_load_label), showLabel = false)
        }
    }
}

/**
 * One sub-screen of Settings as a list item. [deviceStatus] is the Device status block: the caller gives it, because
 * that block has its own read of the module state.
 */
internal fun LazyListScope.settingsSubPageItem(
    page: SettingsPage,
    env: SettingsEnv,
    deviceStatus: @Composable () -> Unit,
) {
    item(key = "page", contentType = "page") {
        Column(
            modifier = Modifier.padding(horizontal = NjSpacing.m).njEnter(1),
            verticalArrangement = Arrangement.spacedBy(NjSpacing.m),
        ) {
            when (page) {
                // The home is a list of groups, not one block (SettingsHome.kt).
                SettingsPage.HOME -> Unit

                SettingsPage.NOTIFICATIONS -> NotificationsContent(env)

                SettingsPage.DETECTION -> DetectionContent(env)

                SettingsPage.SEVERITY -> SeverityContent(env)

                SettingsPage.CELL -> CellContent(env)

                SettingsPage.OUTGOING -> OutgoingContent(env)

                SettingsPage.PRIVACY -> PrivacyContent(env)

                SettingsPage.APPEARANCE -> AppearancePageContent(env)

                SettingsPage.DEVICE_STATUS -> deviceStatus()
            }
        }
    }
}

/** A noun header and one group of rows under it. */
@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        NjSectionHeader(title)
        NjGroup(content = content)
    }
}

// ------------------------------------------------------------------ Notifications

/** One system notification channel as a row: its Android name and one line that says when it notifies. */
internal class ChannelRow(
    val channel: ChannelId,
    @StringRes val title: Int,
    @StringRes val summary: Int,
)

/**
 * One row for each channel, in the order of [ChannelId]: the channel with sound first. The two `when` blocks have no
 * `else`, so a new channel does not compile until it has a name and a summary here.
 */
internal fun channelRows(): List<ChannelRow> = ChannelId.entries.map { ChannelRow(it, channelTitle(it), channelSummary(it)) }

/** The name Android shows for the channel, so the row and the system settings use the same word. */
@StringRes
private fun channelTitle(channel: ChannelId): Int =
    when (channel) {
        ChannelId.THREAT -> R.string.notif_channel_threat
        ChannelId.SUSPICIOUS -> R.string.notif_channel_suspicious
        ChannelId.HIDDEN -> R.string.notif_channel_hidden
        ChannelId.FIREWALL -> R.string.notif_channel_firewall
        ChannelId.BROADCAST -> R.string.notif_channel_broadcast
        ChannelId.STATUS -> R.string.notif_channel_status
        ChannelId.DIGEST -> R.string.notif_channel_digest
    }

/** When the channel notifies, and if it makes sound. */
@StringRes
private fun channelSummary(channel: ChannelId): Int =
    when (channel) {
        ChannelId.THREAT -> R.string.nj_pages_channel_threat_sub
        ChannelId.SUSPICIOUS -> R.string.nj_pages_channel_suspicious_sub
        ChannelId.HIDDEN -> R.string.nj_pages_channel_hidden_sub
        ChannelId.FIREWALL -> R.string.nj_pages_channel_firewall_sub
        ChannelId.BROADCAST -> R.string.nj_pages_channel_broadcast_sub
        ChannelId.STATUS -> R.string.nj_pages_channel_status_sub
        ChannelId.DIGEST -> R.string.nj_pages_channel_digest_sub
    }

/**
 * Notifications: the Android permission when it is missing, then the digest, the notification limit and one row for
 * each system channel. The notification switches are on the home.
 */
@Composable
internal fun NotificationsContent(env: SettingsEnv) {
    val s = env.settings
    val edit = env.edit
    val minuteSuffix = stringResource(R.string.settings_minutes_suffix)
    val digestOptions = DigestMode.entries.map { NjOption(it, digestLabel(it)) }
    val rateOptions = Settings.RATE_LIMIT_CHOICES.map { NjOption(it, "$it $minuteSuffix") }
    NotificationAccessCard(env.device.notifications, env.system)
    SettingsSection(stringResource(R.string.settings_notify_frequency)) {
        NjListRow(
            title = stringResource(R.string.settings_notify_digest),
            supporting = stringResource(R.string.nj_pages_notify_digest_sub),
            trailingValue = digestLabel(s.notifyDigest),
            showChevron = false,
            onClick = {
                env.pick(
                    title = R.string.settings_notify_digest,
                    options = digestOptions,
                    selected = s.notifyDigest,
                    onSelect = edit::setDigest,
                )
            },
        )
        NjRowDivider()
        NjListRow(
            title = stringResource(R.string.settings_notify_ratelimitmin),
            supporting = stringResource(R.string.nj_pages_notify_rate_sub),
            trailingValue = stringResource(R.string.settings_rate_limit, s.notifyRateLimitMin),
            showChevron = false,
            onClick = {
                env.pick(
                    title = R.string.settings_notify_ratelimitmin,
                    options = rateOptions,
                    selected = s.notifyRateLimitMin,
                    onSelect = edit::setRateLimit,
                )
            },
        )
    }
    SettingsSection(stringResource(R.string.settings_notify_channels)) {
        channelRows().forEachIndexed { index, row ->
            if (index > 0) NjRowDivider()
            NjListRow(
                title = stringResource(row.title),
                supporting = stringResource(row.summary),
                onClick = { env.system.onOpenChannel(row.channel) },
            )
        }
    }
    NjCaption(stringResource(R.string.nj_pages_channel_limit))
}

/**
 * The Android notification permission when NightJar does not have it. Each state has one way forward: the Android
 * request while Android still shows it, the system settings after that.
 */
@Composable
private fun NotificationAccessCard(
    access: NotificationAccess,
    system: SettingsSystemActions,
) {
    val limit = stringResource(R.string.nj_pages_notify_limit)
    val allow = stringResource(R.string.nj_pages_notify_allow)
    val systemSettings = stringResource(R.string.nj_pages_open_system_settings)
    when (access) {
        NotificationAccess.GRANTED -> {
            Unit
        }

        NotificationAccess.NOT_ASKED -> {
            NjAccessState(
                title = stringResource(R.string.nj_pages_notify_ask_title),
                body = stringResource(R.string.nj_pages_notify_ask_body),
                limit = limit,
                actionLabel = allow,
                onAction = system.onRequestNotifications,
                icon = NjIcons.Bell,
            )
        }

        NotificationAccess.REFUSED -> {
            NjAccessState(
                title = stringResource(R.string.nj_pages_notify_refused_title),
                body = stringResource(R.string.nj_pages_notify_refused_body),
                limit = limit,
                actionLabel = allow,
                onAction = system.onRequestNotifications,
                secondaryLabel = systemSettings,
                onSecondary = system.onOpenNotificationSettings,
                icon = NjIcons.Bell,
            )
        }

        NotificationAccess.BLOCKED -> {
            NjAccessState(
                title = stringResource(R.string.nj_pages_notify_blocked_title),
                body = stringResource(R.string.nj_pages_notify_blocked_body),
                limit = limit,
                actionLabel = systemSettings,
                onAction = system.onOpenNotificationSettings,
                icon = NjIcons.Bell,
            )
        }
    }
}

// ------------------------------------------------------------------ Detection

/** Detection: the silent SMS detector values, then the list of known senders. */
@Composable
internal fun DetectionContent(env: SettingsEnv) {
    val s = env.settings
    val edit = env.edit
    val minuteSuffix = stringResource(R.string.settings_minutes_suffix)
    val windowOptions = Settings.SILENT_WINDOW_CHOICES.map { NjOption(it, "$it $minuteSuffix") }
    SettingsSection(stringResource(R.string.settings_group_detectors)) {
        NjListRow(
            title = stringResource(R.string.settings_detect_silent_count),
            supporting = stringResource(R.string.nj_pages_detect_count_sub),
            trailingValue = s.detectSilentCount.toString(),
            showChevron = false,
            onClick = {
                env.askNumber(
                    title = R.string.settings_detect_silent_count,
                    initial = s.detectSilentCount,
                    range = Settings.SILENT_COUNT_RANGE,
                    onConfirm = edit::setSilentCount,
                )
            },
        )
        NjRowDivider()
        NjListRow(
            title = stringResource(R.string.settings_detect_silent_windowmin),
            supporting = stringResource(R.string.nj_pages_detect_window_sub),
            trailingValue = stringResource(R.string.settings_minutes, s.detectSilentWindowMin),
            showChevron = false,
            onClick = {
                env.pick(
                    title = R.string.settings_detect_silent_windowmin,
                    options = windowOptions,
                    selected = s.detectSilentWindowMin,
                    onSelect = edit::setSilentWindow,
                )
            },
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.settings_detect_silent_newsender),
            checked = s.detectSilentNewSender,
            onCheckedChange = edit::setSilentNewSender,
            supporting = stringResource(R.string.nj_pages_detect_new_sender_sub),
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.settings_detect_silent_roaming),
            checked = s.detectSilentRoaming,
            onCheckedChange = edit::setSilentRoaming,
            supporting = stringResource(R.string.nj_pages_detect_roaming_sub),
        )
        NjRowDivider()
        NjListRow(
            title = stringResource(R.string.settings_detect_supl_gracemin),
            supporting = stringResource(R.string.nj_pages_detect_supl_sub),
            trailingValue = stringResource(R.string.settings_minutes, s.detectSuplGraceMin),
            showChevron = false,
            onClick = {
                env.askNumber(
                    title = R.string.settings_detect_supl_gracemin,
                    initial = s.detectSuplGraceMin,
                    range = Settings.SUPL_GRACE_RANGE,
                    onConfirm = edit::setSuplGrace,
                )
            },
        )
    }
    SettingsSection(stringResource(R.string.nj_pages_section_lists)) {
        NjListRow(
            title = stringResource(R.string.settings_known_senders),
            supporting = stringResource(R.string.nj_pages_known_senders_sub),
            onClick = { env.open(Route.KnownSenders()) },
        )
    }
}

// ------------------------------------------------------------------ Severity per type

/** Severity per type: one group for each message family; a row shows Default or the severity the user chose. */
@Composable
internal fun SeverityContent(env: SettingsEnv) {
    val overrides = env.settings.severityOverrides
    NjCaption(stringResource(R.string.settings_severity_intro))
    val byFamily = ClassRegistry.all().groupBy { it.family }
    byFamily.forEach { (family, profiles) ->
        SettingsSection(familyLabel(family)) {
            profiles.forEachIndexed { index, profile ->
                if (index > 0) NjRowDivider()
                val override = overrides[profile.classId]
                NjListRow(
                    title = stringResource(classLabelRes(profile.classId)),
                    trailingValue = if (override == null) stringResource(R.string.settings_severity_default) else null,
                    trailing =
                        if (override != null) {
                            { NjVerdictChip(severity = override) }
                        } else {
                            null
                        },
                    showChevron = false,
                    onClick = { env.edit.requestSeverity(profile.classId) },
                )
            }
        }
    }
}

// ------------------------------------------------------------------ Cell broadcasts

/** Cell broadcasts: the record switch, and for a researcher the switch for all channels. */
@Composable
internal fun CellContent(env: SettingsEnv) {
    val s = env.settings
    val edit = env.edit
    SettingsSection(stringResource(R.string.nj_pages_section_recording)) {
        NjSwitchRow(
            title = stringResource(R.string.settings_cb_log),
            checked = s.cbLog,
            onCheckedChange = edit::setCbLog,
            supporting = stringResource(R.string.nj_pages_cb_log_sub),
        )
        if (env.researcher) {
            NjRowDivider()
            NjSwitchRow(
                title = stringResource(R.string.settings_cb_allchannels),
                checked = s.cbAllChannels,
                onCheckedChange = edit::setCbAllChannels,
                supporting = stringResource(R.string.nj_pages_cb_all_sub),
            )
        }
    }
}

// ------------------------------------------------------------------ Outgoing messages

/**
 * Outgoing messages: the monitor and its two lists of apps. "Also record visible messages" is part of the monitor, so
 * its switch is off-limits while the monitor is off; the stored value stays.
 */
@Composable
internal fun OutgoingContent(env: SettingsEnv) {
    val s = env.settings
    val edit = env.edit
    SettingsSection(stringResource(R.string.nj_pages_section_monitor)) {
        NjSwitchRow(
            title = stringResource(R.string.settings_outgoing_enabled),
            checked = s.outgoingEnabled,
            onCheckedChange = edit::setOutgoingEnabled,
            supporting = stringResource(R.string.nj_pages_outgoing_enabled_sub),
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.settings_outgoing_logvisible),
            checked = s.outgoingLogVisible,
            onCheckedChange = edit::setOutgoingLogVisible,
            supporting = stringResource(R.string.nj_pages_outgoing_visible_sub),
            enabled = s.outgoingEnabled,
        )
    }
    SettingsSection(stringResource(R.string.nj_pages_section_apps)) {
        NjListRow(
            title = stringResource(R.string.settings_trusted_apps),
            supporting = stringResource(R.string.nj_pages_trusted_apps_sub),
            onClick = { env.open(Route.KnownSenders(tab = KnownTab.APPS.name)) },
        )
        NjRowDivider()
        NjListRow(
            title = stringResource(R.string.settings_sending_apps),
            supporting = stringResource(R.string.nj_pages_sending_apps_sub),
            onClick = { env.open(Route.SendingApps) },
        )
    }
}

// ------------------------------------------------------------------ Privacy and lock

/**
 * Privacy and lock. App lock needs a screen lock on the phone: without one the switch is off-limits and a note gives
 * the path to the system settings. A lock that is already on can always be turned off.
 */
@Composable
internal fun PrivacyContent(env: SettingsEnv) {
    val s = env.settings
    val edit = env.edit
    val lockMissing = env.device.capabilities.screenLock == false
    val lockOptions =
        listOf(
            NjOption(LockTimeout.IMMEDIATELY, stringResource(R.string.settings_lock_immediately)),
            NjOption(LockTimeout.ONE_MIN, stringResource(R.string.settings_minutes, 1)),
            NjOption(LockTimeout.FIVE_MIN, stringResource(R.string.settings_minutes, 5)),
            NjOption(LockTimeout.FIFTEEN_MIN, stringResource(R.string.settings_minutes, 15)),
        )
    SettingsSection(stringResource(R.string.nj_pages_section_lock)) {
        NjSwitchRow(
            title = stringResource(R.string.settings_privacy_applock),
            checked = s.appLock,
            onCheckedChange = edit::setAppLock,
            supporting =
                stringResource(
                    if (lockMissing && !s.appLock) R.string.nj_pages_applock_unavailable else R.string.nj_pages_applock_sub,
                ),
            enabled = s.appLock || !lockMissing,
        )
        if (s.appLock) {
            NjRowDivider()
            NjListRow(
                title = stringResource(R.string.settings_privacy_locktimeout),
                supporting = stringResource(R.string.nj_pages_lock_timeout_sub),
                trailingValue = lockTimeoutLabel(s.lockTimeout),
                showChevron = false,
                onClick = {
                    env.pick(
                        title = R.string.settings_privacy_locktimeout,
                        options = lockOptions,
                        selected = s.lockTimeout,
                        onSelect = edit::setLockTimeout,
                    )
                },
            )
        }
    }
    if (lockMissing) {
        NjInfoBanner(
            text = stringResource(R.string.nj_pages_applock_banner),
            actionLabel = stringResource(R.string.nj_pages_open_system_settings),
            onAction = env.system.onOpenSecuritySettings,
        )
    }
    SettingsSection(stringResource(R.string.nj_pages_section_display)) {
        NjSwitchRow(
            title = stringResource(R.string.settings_privacy_masknumbers),
            checked = s.maskNumbers,
            onCheckedChange = edit::setMaskNumbers,
            supporting = stringResource(R.string.nj_pages_mask_numbers_sub),
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.settings_privacy_hideinnotifications),
            checked = s.hideInNotifications,
            onCheckedChange = edit::setHideInNotifications,
            supporting = stringResource(R.string.nj_pages_hide_notif_sub),
        )
        NjRowDivider()
        NjSwitchRow(
            title = stringResource(R.string.settings_privacy_blockscreenshots),
            checked = s.blockScreenshots,
            onCheckedChange = edit::setBlockScreenshots,
            supporting = stringResource(R.string.nj_pages_block_screenshots_sub),
        )
    }
}

// ------------------------------------------------------------------ Appearance

/** Appearance as a settings page: [AppearanceContent] with the edits of [env], then the Messages group. */
@Composable
internal fun AppearancePageContent(env: SettingsEnv) {
    val s = env.settings
    val edit = env.edit
    AppearanceContent(
        settings = s,
        colour =
            AppearanceColourActions(
                onTheme = edit::setTheme,
                onAccent = edit::setAccent,
                onDynamicColor = edit::setDynamicColor,
                onTrueBlack = edit::setTrueBlack,
            ),
        motion =
            AppearanceMotionActions(
                onFloatingBar = edit::setFloatingBar,
                onListAnimations = edit::setListAnimations,
                onListBounce = edit::setListBounce,
                onReduceMotion = edit::setReduceMotion,
                onHaptics = edit::setHaptics,
            ),
        // Not read counts as present: the switch stays usable.
        hapticsAvailable = env.device.capabilities.vibrator != false,
    )
    SettingsSection(stringResource(R.string.group_messages)) {
        NjSwitchRow(
            title = stringResource(R.string.settings_ui_autoreview),
            checked = s.autoReview,
            onCheckedChange = edit::setAutoReview,
            supporting = stringResource(R.string.nj_pages_autoreview_sub),
        )
    }
}
