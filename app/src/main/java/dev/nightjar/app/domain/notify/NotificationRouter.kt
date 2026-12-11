package dev.nightjar.app.domain.notify

import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.detect.DetectionDraft
import dev.nightjar.app.domain.model.EventFacts
import dev.nightjar.app.domain.settings.ClassifierSettings
import dev.nightjar.app.domain.text.Explainer
import dev.nightjar.app.domain.text.TextKey
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Severity
import dev.nightjar.contract.Verdict

/** Channel importance, mapped to `NotificationManager.IMPORTANCE_*` by the Android layer. */
enum class Importance { HIGH, DEFAULT, LOW, MIN }

/**
 * How serious a notification is. Only [ALERT] can make a sound, and only on the Threat channel.
 *
 * - [ALERT]: a Suspicious or Threat message. It always has its own notification.
 * - [INFO]: an unusual message. It never notifies on its own; it counts in the weekly summary. It posts, silently,
 *   only when the user asked for it (the "unusual messages" switch or a rule with the Notify action).
 * - [RECORD]: plain changes and copies (a failed release, a broadcast copy, protection status, the weekly summary).
 *   Always silent.
 */
enum class AlertLayer { ALERT, INFO, RECORD }

/**
 * The channels. Exactly one, [THREAT], has high importance; every other channel is silent.
 *
 * Android keeps the settings of a channel id, also after the app deletes the channel, and an app cannot change the
 * importance of a channel that exists. A channel whose importance must change therefore gets a new id, and
 * `NotificationChannels` deletes the channels of the group whose id is not in this list. A channel that only gets a
 * new name or description keeps its id, so the user's settings stay.
 *
 * - [THREAT] keeps the id of the old high-importance channel: a user who silenced or changed it keeps that choice.
 * - [SUSPICIOUS] is new: Suspicious messages moved from the high-importance channel to a silent one.
 * - [HIDDEN] and [STATUS] have a new id: their importance went from default (sound) to low (silent).
 * - [FIREWALL], [BROADCAST] and [DIGEST] did not change.
 */
enum class ChannelId(
    val channelId: String,
    val importance: Importance,
    val layer: AlertLayer,
    val titleKey: TextKey,
    val descriptionKey: TextKey,
) {
    THREAT("nc01_suspicious_v2", Importance.HIGH, AlertLayer.ALERT, TextKey.NOTIF_CHANNEL_THREAT, TextKey.NOTIF_CHANNEL_THREAT_DESC),
    SUSPICIOUS(
        "nc07_suspicious_silent",
        Importance.LOW,
        AlertLayer.ALERT,
        TextKey.NOTIF_CHANNEL_SUSPICIOUS,
        TextKey.NOTIF_CHANNEL_SUSPICIOUS_DESC,
    ),
    HIDDEN("nc02_hidden_v3", Importance.LOW, AlertLayer.INFO, TextKey.NOTIF_CHANNEL_HIDDEN, TextKey.NOTIF_CHANNEL_HIDDEN_DESC),
    FIREWALL("nc03_firewall_v2", Importance.LOW, AlertLayer.RECORD, TextKey.NOTIF_CHANNEL_FIREWALL, TextKey.NOTIF_CHANNEL_FIREWALL_DESC),
    BROADCAST(
        "nc04_broadcast_v2",
        Importance.LOW,
        AlertLayer.RECORD,
        TextKey.NOTIF_CHANNEL_BROADCAST,
        TextKey.NOTIF_CHANNEL_BROADCAST_DESC,
    ),
    STATUS("nc05_status_v3", Importance.LOW, AlertLayer.RECORD, TextKey.NOTIF_CHANNEL_STATUS, TextKey.NOTIF_CHANNEL_STATUS_DESC),
    DIGEST("nc06_digest_v2", Importance.MIN, AlertLayer.RECORD, TextKey.NOTIF_CHANNEL_DIGEST, TextKey.NOTIF_CHANNEL_DIGEST_DESC),
    ;

    companion object {
        /** One channel group "NightJar" holds every channel. */
        const val GROUP_ID = "nightjar"

        val GROUP_NAME_KEY: TextKey = TextKey.NOTIF_CHANNEL_GROUP
    }
}

/**
 * Notification actions. The actions fit the state: Blocked -> Open. On hold -> Release, Block.
 * Notify -> Open. `OPEN` opens the app; `ALLOW` (label "Release": it releases the held message) and `BLOCK` (keep it
 * out) do not.
 */
enum class NotificationAction(
    val labelKey: TextKey,
    val opensUi: Boolean,
) {
    OPEN(TextKey.NOTIF_ACTION_OPEN, opensUi = true),
    ALLOW(TextKey.NOTIF_ACTION_ALLOW, opensUi = false),
    BLOCK(TextKey.NOTIF_ACTION_BLOCK, opensUi = false),
}

/**
 * What the notification is about; decides the id space and the renderer's style. [SUMMARY] is the silent summary of
 * one notification group ([GroupSummary]).
 */
enum class AlertKind { MESSAGE, BURST, DIGEST, BROADCAST, PROTECTION_STATUS, SUMMARY }

/**
 * A rendered notification, ready for `NotificationCompat`. Strings are already resolved, so the same plan can be
 * asserted in a JVM test without Android.
 *
 * @param publicTitle the lock-screen title: the app name and at most the verdict word. Never a sender, a type or
 *   message text. Before the first unlock it is also the visible title.
 * @param publicText the lock-screen text; empty for a message, so the lock screen shows the title only
 * @param alerting false means "post/update silently" (rate limit, burst continuation)
 * @param onlyAlertOnce true for burst updates
 * @param timeoutMs Android removes the notification after this time; null keeps it until the user removes it
 */
data class AlertPlan(
    val kind: AlertKind,
    val channel: ChannelId,
    val notificationId: Int,
    val title: String,
    val text: String,
    val bigText: String?,
    val publicTitle: String,
    val publicText: String,
    val groupKey: String?,
    val alerting: Boolean,
    val onlyAlertOnce: Boolean,
    val actions: List<NotificationAction>,
    val deepLink: String?,
    val inboxLines: List<String> = emptyList(),
    /** Small header text beside the app name: operator and SIM slot, when known. */
    val subText: String? = null,
    /** Row id of the message the alert is about, so a receiver action can look it up. Null for aggregate alerts. */
    val messageId: Long? = null,
    val timeoutMs: Long? = null,
    /** The time the notification shows: when the message arrived. Null shows the time of the post. */
    val whenMs: Long? = null,
    /** True for the summary of [groupKey]; a summary never alerts and has no actions. */
    val isGroupSummary: Boolean = false,
) {
    /** The layer of the channel: only an [AlertLayer.ALERT] plan on the Threat channel can make a sound. */
    val layer: AlertLayer get() = channel.layer
}

/** Input to routing for one message. */
data class NotificationInput(
    val event: EventFacts,
    val messageId: Long,
    val severity: Severity,
    val detection: DetectionDraft? = null,
    val muted: Boolean = false,
    val beforeFirstUnlock: Boolean = false,
    /**
     * The time the rate limiter measures the heads-up window with, in milliseconds. The app passes a monotonic time
     * (time since boot), so a change of the wall clock cannot shorten or extend the window. The default is the wall
     * time of the event, which is enough for a caller that has no monotonic clock (a JVM test).
     */
    val rateClockMs: Long = event.receivedAtWallMs,
)

/** Formats the "time" fragment of a notification line. */
fun interface TimeFormatter {
    fun time(wallMs: Long): String
}

/** Deep-link scheme owned by the navigation graph. */
object DeepLinks {
    const val MESSAGE = "nightjar://message/"
    const val QUARANTINED = "nightjar://messages?filter=quarantined"
    const val ALL_MESSAGES = "nightjar://messages?filter=all"
    const val HEALTH = "nightjar://health"

    fun message(id: Long): String = MESSAGE + id
}

/** Stable notification ids: the same message or burst always updates the same notification. */
object NotificationIds {
    private const val STATUS_BASE = 0x0F00_0000
    private const val LEGACY_FIREWALL_SUMMARY = 0x0E00_0001
    private const val DIGEST = 0x0E00_0002
    private const val SUMMARY_SALT = 0x5355_4D4D_4152_59L

    fun message(messageId: Long): Int = mix(messageId)

    fun detection(
        detector: String,
        mergeKey: String,
    ): Int = mix((detector + ':' + mergeKey).hashCode().toLong())

    val digest: Int get() = DIGEST

    /** The summary of one group. The key is salted, so it does not share a hash input with a message or a detection. */
    fun groupSummary(groupKey: String): Int = mix(("summary:" + groupKey).hashCode().toLong() xor SUMMARY_SALT)

    /** The id of the old per-message firewall summary (U7); the app removes a copy that an older version left. */
    val legacyFirewallSummary: Int get() = LEGACY_FIREWALL_SUMMARY

    fun status(kind: StatusKind): Int = STATUS_BASE + kind.ordinal

    /** States, each with its own notification so clearing one does not clear another. */
    enum class StatusKind { NOT_ACTIVE, SAFE_MODE, FIREWALL_DISABLED, VERSION_MISMATCH }

    /** 31-bit non-negative mix; a notification id of 0 is valid, so no offset is needed. */
    private fun mix(value: Long): Int {
        val x = value * -0x61c8864680b583ebL
        return ((x xor (x ushr 32)).toInt()) and 0x7FFF_FFFF
    }
}

/**
 * Decides what to post.
 *
 * Pure apart from the shared [RateLimiter], which keeps the rate-limit and burst state for the current process. That
 * is the lifetime the rate limits need: "one alert per burst" and "at most one alert per class per interval", not a
 * persisted policy. A router is built for each pass, so the state must not live in the router.
 *
 * The copy: the title is the verdict word and the finding ("Threat · Settings push blocked"), the text is one short
 * sentence, and the actions fit the state ([AlertState]).
 *
 * Calm by construction: only a Threat (severity HIGH) alerts, at most once per SIM per `notify.rateLimitMin`; inside
 * that window a Threat posts silently on the Suspicious channel. Suspicious and unusual messages always post silently.
 */
class NotificationRouter(
    private val settings: ClassifierSettings,
    private val explainer: Explainer,
    private val rateLimiter: RateLimiter,
) {
    fun route(input: NotificationInput): AlertPlan? {
        val event = input.event
        // Self-test records and their canaries never notify.
        if (isTestTraffic(event) || input.muted) return null
        if (event.classId == ClassId.CB) return broadcastCopy(event, input.messageId)

        val routed = channelFor(input.severity, event.verdict) ?: return null
        val burst = input.detection?.takeIf { it.merges }
        val notificationId =
            if (burst != null) {
                NotificationIds.detection(burst.detectorId.wire, burst.mergeKey.orEmpty())
            } else {
                NotificationIds.message(input.messageId)
            }
        val burstKey = burst?.let { it.detectorId.wire + ':' + it.mergeKey }
        val firstBurstAlert = burstKey == null || rateLimiter.firstAlertOfBurst(burstKey)
        // The heads-up budget of the SIM is spent only by a notification that can alert: a Threat that is not a
        // later update of a burst.
        val alerting =
            routed == ChannelId.THREAT &&
                firstBurstAlert &&
                rateLimiter.allowHeadsUp(event.slot, input.rateClockMs, settings.notifyRateLimitMin)
        val channel = if (routed == ChannelId.THREAT && !alerting) ChannelId.SUSPICIOUS else routed

        val state = NotificationCopy.state(event)
        val finding = burst?.let { explainer.detectionSummary(it, event) } ?: titleFor(event, state)
        val title =
            explainer.render(
                TextKey.NOTIF_TITLE_VERDICT,
                mapOf("verdict" to explainer.severityLabel(input.severity), "finding" to finding),
            )
        val text = textFor(event, state)
        val bigText = bigTextFor(event, state, text)
        val subText = explainer.sim(event).ifEmpty { null }
        val publicTitle = publicTitle(input.severity)
        val visible =
            if (input.beforeFirstUnlock) {
                Triple(publicTitle, explainer.render(TextKey.NOTIF_BEFORE_UNLOCK), null)
            } else {
                Triple(title, text, bigText)
            }
        return AlertPlan(
            kind = if (burst != null) AlertKind.BURST else AlertKind.MESSAGE,
            channel = channel,
            notificationId = notificationId,
            title = visible.first,
            text = visible.second,
            bigText = visible.third,
            publicTitle = publicTitle,
            // The lock screen shows the app name and the verdict word, nothing else.
            publicText = "",
            groupKey = groupKey(event),
            alerting = alerting,
            onlyAlertOnce = burst != null,
            actions = actionsFor(event, state),
            deepLink = DeepLinks.message(input.messageId),
            messageId = input.messageId,
            subText = subText,
            whenMs = event.receivedAtWallMs,
        )
    }

    /**
     * U7 / the weekly digest of the last 7 days. One low-importance notification that never alerts and that
     * Android removes after [DigestSchedule.TIMEOUT_MS]. [DigestSchedule] decides when it may post; this only builds
     * it. Null when the week has nothing to report. The Digest setting (notify.digest) turns it off in [DigestSchedule].
     */
    fun weeklyDigest(counts: DigestCounts): AlertPlan? {
        if (counts.isEmpty) return null
        val publicText = explainer.render(TextKey.NOTIF_PUBLIC_ACTIVITY)
        return AlertPlan(
            kind = AlertKind.DIGEST,
            channel = ChannelId.DIGEST,
            notificationId = NotificationIds.digest,
            title = explainer.render(TextKey.NOTIF_DIGEST_TITLE),
            text =
                explainer.render(
                    TextKey.NOTIF_DIGEST_TEXT,
                    mapOf(
                        "hidden" to counts.hidden.toString(),
                        "suspicious" to counts.suspicious.toString(),
                        "held" to counts.held.toString(),
                        "blocked" to counts.blocked.toString(),
                    ),
                ),
            bigText = null,
            publicTitle = publicText,
            publicText = publicText,
            groupKey = null,
            alerting = false,
            onlyAlertOnce = true,
            actions = listOf(NotificationAction.OPEN),
            deepLink = DeepLinks.ALL_MESSAGES,
            timeoutMs = DigestSchedule.TIMEOUT_MS,
        )
    }

    /** Copies: low importance, never an emergency-style alert. Opens the broadcast row. */
    fun broadcastCopy(
        event: EventFacts,
        messageId: Long,
    ): AlertPlan? {
        if (!settings.notifyBroadcasts) return null
        if (isTestTraffic(event)) return null
        return AlertPlan(
            kind = AlertKind.BROADCAST,
            channel = ChannelId.BROADCAST,
            notificationId = NotificationIds.message(event.eventId.hashCode().toLong()),
            // The category title ("Emergency alert", "Area information") already says what happened.
            title = explainer.title(event),
            text = explainer.render(NotifTopic.BROADCAST.why),
            bigText = null,
            publicTitle = explainer.render(TextKey.NOTIF_PUBLIC_ACTIVITY),
            publicText = explainer.render(TextKey.NOTIF_PUBLIC_ACTIVITY),
            groupKey = groupKey(event),
            alerting = false,
            onlyAlertOnce = true,
            actions = listOf(NotificationAction.OPEN),
            deepLink = DeepLinks.message(messageId),
            messageId = messageId,
            whenMs = event.receivedAtWallMs,
        )
    }

    /** A self-test record or a self-test canary (B3): stored, but never a notification. */
    private fun isTestTraffic(event: EventFacts): Boolean =
        event.flags.selfTest || event.flags.canaryClass != null || event.flags.runId != null

    /**
     * The channel of a message, or null when it does not notify.
     *
     * - Threat (severity HIGH) and Suspicious: the alert layer. They post unless the user turned the switch off; a rule
     *   with the Notify action posts even then.
     * - Unusual and normal messages: the Info layer. They never notify on their own. They post, silently, only when
     *   the user asked: the "unusual messages" switch, or a rule with the Notify action.
     */
    private fun channelFor(
        severity: Severity,
        verdict: Verdict,
    ): ChannelId? {
        val asked = verdict == Verdict.NOTIFY
        return when {
            severity >= Severity.HIGH -> if (asked || settings.notifySuspicious) ChannelId.THREAT else null
            severity == Severity.SUSPICIOUS -> if (asked || settings.notifySuspicious) ChannelId.SUSPICIOUS else null
            asked -> ChannelId.HIDDEN
            severity == Severity.NOTABLE -> if (settings.notifyNotable) ChannelId.HIDDEN else null
            else -> null
        }
    }

    /** "Settings push blocked", "MMS notification on hold", "Silent SMS received", "Data message sent". */
    private fun titleFor(
        event: EventFacts,
        state: AlertState,
    ): String {
        val what = explainer.render(NotificationCopy.topic(event.classId).what)
        return explainer.render(NotificationCopy.titleKey(state, event.direction), mapOf("what" to what))
    }

    /**
     * A held message tells who sent it and what the user can do ("From +1•••••142. Release it or block it.").
     * Every other state tells in one sentence what the message tried to do ("It tried to change your network
     * settings."). The title already says that NightJar blocked it.
     */
    private fun textFor(
        event: EventFacts,
        state: AlertState,
    ): String = if (state == AlertState.ON_HOLD) heldText(event) else whyText(event)

    private fun whyText(event: EventFacts): String {
        // Only the outgoing reasons name the app; the label is a package manager call, so it is read only for them.
        val args = if (event.direction == Direction.OUT) mapOf("app" to appName(event)) else emptyMap()
        return explainer.render(NotificationCopy.topic(event.classId).why, args)
    }

    private fun heldText(event: EventFacts): String {
        // "From" names a sender. An outgoing message has a recipient, so its text has no sender part.
        val who = whoShown(event)?.takeIf { event.direction != Direction.OUT }
        val key = NotificationCopy.heldKey(ClassRegistry.isReleasable(event.classId), withSender = who != null)
        return explainer.render(key, if (who != null) mapOf("who" to who) else emptyMap())
    }

    /**
     * Expanded text. A held message: what it tried to do, then the collapsed text (sender and choice). Every other
     * message: the collapsed text, then the sender or recipient. The SIM is in the header sub-text.
     */
    private fun bigTextFor(
        event: EventFacts,
        state: AlertState,
        text: String,
    ): String {
        if (state == AlertState.ON_HOLD) return whyText(event) + "\n" + text
        val who = whoShown(event) ?: return text
        val key = if (event.direction == Direction.OUT) TextKey.NOTIF_TO else TextKey.NOTIF_FROM
        return text + "\n" + explainer.render(key, mapOf("who" to who))
    }

    /** The name of the app that sent an outgoing message, or "An app" when the payload did not name one. */
    private fun appName(event: EventFacts): String =
        event.callingPackage
            ?.let { explainer.whoOrNull(event.copy(destination = null)) }
            ?: explainer.render(TextKey.NOTIF_SOME_APP)

    /** The sender or recipient line, or null when `privacy.hideInNotifications` keeps numbers out (DOMAIN-X07). */
    private fun whoShown(event: EventFacts): String? = if (settings.hideNumbersInNotifications) null else explainer.whoOrNull(event)

    private fun publicTitle(severity: Severity): String =
        explainer.render(
            when {
                severity >= Severity.HIGH -> TextKey.NOTIF_PUBLIC_THREAT
                severity == Severity.SUSPICIOUS -> TextKey.NOTIF_PUBLIC_SUSPICIOUS
                else -> TextKey.NOTIF_PUBLIC_ACTIVITY
            },
        )

    /** One group per SIM, so a busy SIM folds into one summary. Messages with no known SIM share one group. */
    private fun groupKey(event: EventFacts): String = groupKeyForSlot(event.slot)

    /**
     * U8: Blocked -> Open. On hold -> Release (only for a class that can be released) and Block. Every other
     * state -> Open. A blocked message never offers "Block similar". A tap on the notification always opens the message.
     */
    private fun actionsFor(
        event: EventFacts,
        state: AlertState,
    ): List<NotificationAction> =
        when (state) {
            AlertState.ON_HOLD -> {
                if (ClassRegistry.isReleasable(event.classId)) {
                    listOf(NotificationAction.ALLOW, NotificationAction.BLOCK)
                } else {
                    listOf(NotificationAction.OPEN, NotificationAction.BLOCK)
                }
            }

            AlertState.BLOCKED, AlertState.SEEN -> {
                listOf(NotificationAction.OPEN)
            }
        }

    companion object {
        const val GROUP_KEY = "nightjar.group"

        /**
         * The group of the message notifications of one SIM slot; any negative [slot] is the group of messages with no
         * known SIM. A notification that replaces a message notification uses the same key, so it stays in its group.
         */
        fun groupKeyForSlot(slot: Int): String = GROUP_KEY + ":sim" + if (slot < 0) "-unknown" else slot.toString()
    }
}

/**
 * The silent summary of one notification group. Android needs a summary to fold the group into one row; without one,
 * each message of a busy SIM is its own row. The summary never alerts, has no actions, and shows only a count.
 */
object GroupSummary {
    /** Only notifications about messages count: a status notification that carries a group key is not a message. */
    private val SUMMARISED = setOf(AlertKind.MESSAGE, AlertKind.BURST, AlertKind.BROADCAST)

    /**
     * The summary for the group of [child], or null when [child] has no group or is a summary itself.
     * [childCount] is the number of notifications in the group, the new one included.
     */
    fun plan(
        explainer: Explainer,
        child: AlertPlan,
        childCount: Int,
    ): AlertPlan? {
        val groupKey = child.groupKey ?: return null
        if (child.isGroupSummary || childCount < 1 || child.kind !in SUMMARISED) return null
        return AlertPlan(
            kind = AlertKind.SUMMARY,
            // Never the Threat channel: a summary must not make a sound.
            channel = if (child.channel == ChannelId.THREAT) ChannelId.SUSPICIOUS else child.channel,
            notificationId = NotificationIds.groupSummary(groupKey),
            title = explainer.render(TextKey.NOTIF_SUMMARY_TITLE, mapOf("count" to childCount.toString())),
            text = "",
            bigText = null,
            publicTitle = explainer.render(TextKey.NOTIF_PUBLIC_ACTIVITY),
            publicText = "",
            groupKey = groupKey,
            alerting = false,
            onlyAlertOnce = true,
            actions = emptyList(),
            deepLink = DeepLinks.ALL_MESSAGES,
            subText = child.subText,
            isGroupSummary = true,
        )
    }
}
