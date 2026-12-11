package dev.nightjar.app.notifications

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.nightjar.app.data.model.MessageDetail
import dev.nightjar.app.domain.notify.AlertKind
import dev.nightjar.app.domain.notify.AlertPlan
import dev.nightjar.app.domain.notify.ChannelId
import dev.nightjar.app.domain.notify.DeepLinks
import dev.nightjar.app.domain.notify.GroupSummary
import dev.nightjar.app.domain.notify.Importance
import dev.nightjar.app.domain.notify.NotificationAction
import dev.nightjar.app.domain.notify.NotificationIds
import dev.nightjar.app.domain.notify.NotificationRouter
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.app.domain.text.ReleaseFailureText
import dev.nightjar.app.domain.text.TextKey
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts [AlertPlan]s (T03, T04).
 *
 * Every `PendingIntent` is immutable and carries an explicit target: Android 12+ forbids broadcast trampolines, so
 * "Open" goes straight to the activity, and the actions that must work without opening the UI (Release, Block)
 * go to [NotificationActionReceiver].
 */
@Singleton
class Notifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val explainer: Explainer,
        private val channels: NotificationChannels,
    ) {
        /**
         * Posts or updates one notification. Returns false when notifications are not allowed.
         * `areNotificationsEnabled()` (via NotificationChannels) is false while POST_NOTIFICATIONS is denied.
         */
        @SuppressLint("MissingPermission")
        fun post(plan: AlertPlan): Boolean {
            if (!channels.notificationsAllowed()) return false
            if (!channels.channelEnabled(plan.channel)) return false
            NotificationManagerCompat.from(context).notify(plan.notificationId, build(plan))
            postSummary(plan)
            return true
        }

        fun cancel(notificationId: Int) {
            NotificationManagerCompat.from(context).cancel(notificationId)
            removeEmptySummaries(notificationId)
        }

        /**
         * Posts or updates the silent summary of the group of [plan] (one group per SIM), so a busy SIM is one row
         * in the shade. A fault here must never stop the alert that was posted, so every failure is swallowed:
         * without a summary the group shows as single rows.
         */
        @SuppressLint("MissingPermission")
        private fun postSummary(plan: AlertPlan) {
            val groupKey = plan.groupKey ?: return
            if (plan.isGroupSummary) return
            try {
                // The new notification may not be in the active list yet, so its id is added by hand.
                val ids = childIds(groupKey) + plan.notificationId
                val summary = GroupSummary.plan(explainer, plan, ids.size) ?: return
                if (!channels.channelEnabled(summary.channel)) return
                NotificationManagerCompat.from(context).notify(summary.notificationId, build(summary))
            } catch (_: RuntimeException) {
                // No summary: the children stay visible as single rows.
            }
        }

        /**
         * Removes each summary whose group has no child left after [cancelledId] went away. Android removes the
         * summary itself only when the user clears the group, not when the app cancels the last child.
         */
        private fun removeEmptySummaries(cancelledId: Int) {
            try {
                val manager = context.getSystemService(NotificationManager::class.java) ?: return
                val active = manager.activeNotifications ?: return
                for (entry in active) {
                    if (!isSummary(entry.notification)) continue
                    val group = entry.notification.group ?: continue
                    val left =
                        active.count { it.notification.group == group && !isSummary(it.notification) && it.id != cancelledId }
                    if (left == 0) manager.cancel(entry.id)
                }
            } catch (_: RuntimeException) {
                // The summary stays until the user clears it.
            }
        }

        /** The ids of the notifications of [groupKey] that are visible now, without the summary. */
        private fun childIds(groupKey: String): Set<Int> {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return emptySet()
            return manager.activeNotifications
                .orEmpty()
                .filter { it.notification.group == groupKey && !isSummary(it.notification) }
                .mapTo(HashSet()) { it.id }
        }

        private fun isSummary(notification: Notification): Boolean =
            notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

        /**
         * AC3: a failed release posts a follow-up notification instead of silently doing nothing.
         * [reason] is the `RELEASE_*` code of the failure, or null when it is not known. the text is the
         * STE sentence for that code (`ReleaseFailureText`), never the raw code, and never message content.
         *
         * A failed release is a record ([dev.nightjar.app.domain.notify.AlertLayer.RECORD]), so it is silent: only a
         * Threat can make a sound. The user still sees it, because it has the id of the message notification and thus
         * replaces the row on which the user pressed Release, in the same SIM group. It shows again on each failure
         * and stays until the user opens or removes it.
         */
        fun releaseFailedNotice(
            reason: String?,
            message: MessageDetail,
        ): AlertPlan =
            AlertPlan(
                // It replaces the notification of the message that could not be released, not the firewall summary.
                kind = AlertKind.MESSAGE,
                channel = ChannelId.FIREWALL,
                notificationId = NotificationIds.message(message.id),
                title = message.title,
                text = explainer.render(ReleaseFailureText.keyOf(reason)),
                bigText = null,
                publicTitle = explainer.render(TextKey.NOTIF_PUBLIC_ACTIVITY),
                publicText = explainer.render(TextKey.NOTIF_PUBLIC_ACTIVITY),
                // The group of the row it replaces. Without it the row would leave the group and the summary of the
                // SIM could stay with no child.
                groupKey = NotificationRouter.groupKeyForSlot(message.slot),
                alerting = false,
                onlyAlertOnce = true,
                actions = listOf(NotificationAction.OPEN),
                deepLink = DeepLinks.message(message.id),
                messageId = message.id,
                whenMs = message.receivedAtWall,
            )

        /** Removes a status notification once the state it described has cleared. */
        fun cancelStatus(kind: NotificationIds.StatusKind) = cancel(NotificationIds.status(kind))

        fun build(plan: AlertPlan): Notification {
            val builder =
                NotificationCompat
                    .Builder(context, plan.channel.channelId)
                    .setSmallIcon(dev.nightjar.app.R.drawable.ic_notification)
                    .setContentTitle(plan.title)
                    .setSubText(plan.subText)
                    .setPublicVersion(publicVersion(plan))
                    .setAutoCancel(plan.kind != AlertKind.PROTECTION_STATUS)
                    .setOnlyAlertOnce(plan.onlyAlertOnce)
                    .setSilent(!plan.alerting)
                    // A copy on a watch or a second device would show the sender outside the lock of this phone.
                    .setLocalOnly(true)
                    .setCategory(
                        if (plan.kind in STATUS_KINDS) NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_MESSAGE,
                    ).setPriority(priorityOf(plan.channel.importance))
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

            if (plan.text.isNotEmpty()) builder.setContentText(plan.text)
            // A summary shows its title only; a style would repeat it.
            if (!plan.isGroupSummary) builder.setStyle(styleFor(plan))
            plan.whenMs?.let { builder.setWhen(it).setShowWhen(true) }
            plan.deepLink?.let { builder.setContentIntent(activityIntent(it, plan.notificationId)) }
            plan.groupKey?.let {
                // Only a child can alert. The summary is silent, also on a device that alerts on summaries by default.
                builder
                    .setGroup(it)
                    .setGroupSummary(plan.isGroupSummary)
                    .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            }
            plan.timeoutMs?.let { builder.setTimeoutAfter(it) }
            for (action in plan.actions) builder.addAction(actionFor(plan, action))
            return builder.build()
        }

        private fun styleFor(plan: AlertPlan): NotificationCompat.Style =
            if (plan.inboxLines.isNotEmpty()) {
                NotificationCompat.InboxStyle().setBigContentTitle(plan.title).also { style ->
                    plan.inboxLines.forEach(style::addLine)
                }
            } else {
                NotificationCompat.BigTextStyle().bigText(plan.bigText ?: plan.text)
            }

        /**
         * The lock-screen version carries no sender, type, SIM or text: only the app name and, for an alert, the
         * verdict word. It is a separate notification because Android shows it instead of the real one on a secure
         * lock screen. It has no actions: a held message is released only after the phone is unlocked.
         */
        private fun publicVersion(plan: AlertPlan): Notification {
            val builder =
                NotificationCompat
                    .Builder(context, plan.channel.channelId)
                    .setSmallIcon(dev.nightjar.app.R.drawable.ic_notification)
                    .setContentTitle(plan.publicTitle)
                    .setLocalOnly(true)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // A text that repeats the title adds nothing.
            if (plan.publicText.isNotEmpty() && plan.publicText != plan.publicTitle) builder.setContentText(plan.publicText)
            return builder.build()
        }

        private fun actionFor(
            plan: AlertPlan,
            action: NotificationAction,
        ): NotificationCompat.Action {
            val label = explainer.render(action.labelKey)
            val intent =
                if (action.opensUi) {
                    val uri = plan.deepLink ?: DeepLinks.ALL_MESSAGES
                    activityIntent(uri, plan.notificationId * ACTION_ID_MULTIPLIER + action.ordinal)
                } else {
                    NotificationActionReceiver.intent(context, action, plan.notificationId, plan.messageId)
                }
            return NotificationCompat.Action.Builder(0, label, intent).build()
        }

        private fun activityIntent(
            deepLink: String,
            requestCode: Int,
        ): PendingIntent {
            val intent =
                Intent(Intent.ACTION_VIEW, deepLink.toUri()).apply {
                    setPackage(context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** The priority follows the channel importance, so the two can never disagree. */
        private fun priorityOf(importance: Importance): Int =
            when (importance) {
                Importance.HIGH -> NotificationCompat.PRIORITY_HIGH
                Importance.DEFAULT -> NotificationCompat.PRIORITY_DEFAULT
                Importance.LOW -> NotificationCompat.PRIORITY_LOW
                Importance.MIN -> NotificationCompat.PRIORITY_MIN
            }

        private companion object {
            val STATUS_KINDS = setOf(AlertKind.PROTECTION_STATUS, AlertKind.SUMMARY, AlertKind.DIGEST)

            /** Keeps activity request codes apart from notification ids. */
            const val ACTION_ID_MULTIPLIER = 8
        }
    }
