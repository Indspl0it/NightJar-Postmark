// The file name says which fixtures these are; the object keeps the short name that every screenshot test uses.
@file:Suppress("ktlint:standard:filename")

package dev.nightjar.app.screenshot

import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.data.repository.WeekCounts
import dev.nightjar.app.domain.ClassFamily
import dev.nightjar.app.domain.PrimaryAction
import dev.nightjar.app.feature.detail.AnomalyRow
import dev.nightjar.app.feature.detail.DecodedNode
import dev.nightjar.app.feature.detail.DetailFact
import dev.nightjar.app.feature.detail.DetailView
import dev.nightjar.app.feature.detail.LinkedRow
import dev.nightjar.app.feature.detail.PartRow
import dev.nightjar.app.feature.detail.TimelineStep
import dev.nightjar.app.feature.detail.TimelineTone
import dev.nightjar.app.feature.detail.detailButtonsFor
import dev.nightjar.app.feature.home.DayBar
import dev.nightjar.app.feature.home.HomeStatus
import dev.nightjar.app.feature.home.HomeUiState
import dev.nightjar.app.feature.home.TypeRow
import dev.nightjar.app.feature.home.dayFilter
import dev.nightjar.app.ui.components.NjAction
import dev.nightjar.app.ui.components.TraceRow
import dev.nightjar.contract.AnomalyCode
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import dev.nightjar.contract.Verdict
import java.time.Instant
import java.time.ZoneOffset

/**
 * All fake data of the screenshot tests, in one file. Every text and number is synthetic: the numbers use the
 * fictional 555-01xx range and no text is from a real message. When a screen changes its state class, change the
 * builder here and every test follows.
 */
object Fixtures {
    /** A synthetic sender. */
    const val SENDER = "+15550104821"

    /** [SENDER] with the masking preference applied. */
    const val SENDER_MASKED = "+1…821"

    /** A 140-character sender, to show text that is too long for its place. */
    val LONG_SENDER: String = "SYNTHETIC-SENDER-0123456789-".repeat(5)

    /** UCS-2 samples: Devanagari and Arabic (right to left). */
    const val TEXT_DEVANAGARI = "नमस्ते, यह एक कृत्रिम परीक्षण संदेश है। आपका कोड 000000 है।"
    const val TEXT_ARABIC = "مرحبا، هذه رسالة اختبار اصطناعية. الرمز الخاص بك هو 000000."
    const val TEXT_LATIN = "Synthetic test message. Your code is 000000."

    private const val MINUTE_MS = 60_000L
    const val DAY_MINUTES = 24L * 60

    // ---------------------------------------------------------------- list rows (Home and Messages)

    fun row(
        id: Long,
        minutesAgo: Long,
        classId: ClassId,
        title: String,
        severity: Severity = Severity.INFO,
        quarantined: Boolean = false,
        fate: Fate = Fate.SYSTEM,
        originator: String = SENDER,
        textPreview: String = "",
        direction: Direction = Direction.IN,
        partsHave: Int = 1,
        partsTotal: Int = 1,
        isReviewed: Boolean = false,
        deliveryStatus: String? = null,
        relatedMessageId: Long? = null,
    ) = MessageListItem(
        id = id,
        eventId = "shot-$id",
        receivedAtWall = FIXED_NOW - minutesAgo * MINUTE_MS,
        classId = classId,
        severity = severity,
        title = title,
        originator = originator,
        textPreview = textPreview,
        fate = fate,
        verdict = Verdict.ALLOW,
        isQuarantined = quarantined,
        isReviewed = isReviewed,
        isStarred = false,
        direction = direction,
        subId = 1,
        slot = 0,
        partsHave = partsHave,
        partsTotal = partsTotal,
        consumerPackage = null,
        consumerPackageLabel = null,
        isReplay = false,
        deliveryStatus = deliveryStatus,
        relatedMessageId = relatedMessageId,
    )

    val heldRow =
        row(
            1,
            5,
            ClassId.ME_DEPERSO,
            "Phone unlock message (de-personalization)",
            Severity.HIGH,
            quarantined = true,
            fate = Fate.QUARANTINED,
        )
    val blockedRow =
        row(2, 12, ClassId.WAP_UNREADABLE, "Malformed WAP push: WSP header length is wrong", Severity.HIGH, fate = Fate.BLOCKED)
    val longSenderRow = row(3, 20, ClassId.SILENT, "Silent SMS (Type 0)", Severity.SUSPICIOUS, originator = LONG_SENDER)

    /** The ready list: held, blocked, long sender, non-Latin text, multipart with missing parts, sent and its report. */
    val rows: List<MessageListItem> =
        listOf(
            heldRow,
            blockedRow,
            longSenderRow,
            row(4, 40, ClassId.WAP_SUPL, "Silent location request", Severity.SUSPICIOUS, fate = Fate.BLOCKED),
            row(5, 50, ClassId.NORMAL, "Normal message", textPreview = TEXT_DEVANAGARI),
            row(6, 55, ClassId.NORMAL, "Normal message", textPreview = TEXT_ARABIC, fate = Fate.SHOWN),
            row(
                7,
                70,
                ClassId.MULTIPART_INCOMPLETE,
                "Incomplete multipart message",
                Severity.NOTABLE,
                fate = Fate.INCOMPLETE,
                partsHave = 2,
                partsTotal = 5,
            ),
            row(8, 90, ClassId.MO_VISIBLE, "Sent message", direction = Direction.OUT, fate = Fate.SENT),
            row(9, 89, ClassId.STATUS, "Delivery report", fate = Fate.SYSTEM, deliveryStatus = "DELIVERED", relatedMessageId = 8),
            row(10, DAY_MINUTES + 30, ClassId.WAP_CP, "Settings push (APN or proxy)", Severity.SUSPICIOUS, fate = Fate.BLOCKED),
            row(
                11,
                DAY_MINUTES + 95,
                ClassId.MALFORMED_SMS,
                "Malformed SMS: user data is too short",
                Severity.HIGH,
                quarantined = true,
                fate = Fate.QUARANTINED,
            ),
        )

    /** Rows that only wait for the user. */
    val heldRows: List<MessageListItem> = rows.filter { it.isQuarantined && it.fate != Fate.BLOCKED }

    // ---------------------------------------------------------------- Home

    fun home(
        status: HomeStatus = HomeStatus.PROTECTED,
        empty: Boolean = false,
    ): HomeUiState {
        val today = Instant.ofEpochMilli(FIXED_NOW).atZone(ZoneOffset.UTC).toLocalDate()
        val counts = if (empty) List(7) { 0 } else listOf(4, 6, 3, 9, 7, 12, 6)
        val (title, body) =
            when (status) {
                HomeStatus.PROTECTED -> "Protected" to ""
                HomeStatus.BLOCKING_PAUSED -> "Blocking paused" to ""
                HomeStatus.MONITOR_ONLY -> "Blocking off" to "NightJar records messages but does not block or hold them."
                HomeStatus.NOT_ACTIVE -> "Not active" to "The module does not run. Turn it on in Vector or LSPosed."
                HomeStatus.SAFE_MODE -> "Safe mode is on" to "NightJar does not block messages."
                HomeStatus.UNSUPPORTED -> "Not supported" to "NightJar cannot read messages on this phone."
            }
        return HomeUiState(
            loading = false,
            heroTitle = title,
            heroBody = body,
            status = status,
            week = if (empty) WeekCounts.ZERO else WeekCounts(hidden = 47, suspicious = 3, onHold = 2, blocked = 5),
            days =
                counts.mapIndexed { index, count ->
                    val date = today.minusDays((counts.size - 1 - index).toLong())
                    DayBar(label = date.toString(), count = count, filter = dayFilter(date, ZoneOffset.UTC))
                },
            byType =
                if (empty) {
                    emptyList()
                } else {
                    listOf(
                        TypeRow(ClassId.SILENT, "Silent SMS (Type 0)", 12),
                        TypeRow(ClassId.MWI, "Voicemail indicator", 9),
                        TypeRow(ClassId.WAP_UNREADABLE, "Malformed WAP push", 1),
                    )
                },
            safeModeOn = status == HomeStatus.SAFE_MODE,
            simSlots = listOf(0, 1),
        )
    }

    val homeLoading = HomeUiState(loading = true)

    /** The "Needs attention" rows of Home. */
    val attention: List<MessageListItem> = listOf(heldRow, longSenderRow, blockedRow)

    // ---------------------------------------------------------------- Detail

    /** A blocked malformed WAP push: the base of the other detail views. */
    val detailMalformed: DetailView =
        DetailView(
            id = 1,
            eventId = "e1",
            title = "Malformed WAP push: WSP header length is wrong",
            classId = ClassId.WAP_UNREADABLE,
            severity = Severity.HIGH,
            isQuarantined = false,
            isStarred = false,
            isReviewed = true,
            explanation =
                "NightJar cannot read this push message, because its header is wrong: WSP header length is wrong. " +
                    "The cause can be a transmission fault or a message made to stop the phone service. " +
                    "The Balanced preset blocks this type of message.",
            detections = emptyList(),
            facts = emptyList(),
            fateText = "NightJar blocked it",
            // Synthetic sender +10000004821 (TP-OA BCD 01 00 00 40 28 F1), never a real number.
            raw = byteArrayOf(0x00, 0x04, 0x0B, 0x91.toByte(), 0x01, 0x00, 0x00, 0x40, 0x28, 0xF1.toByte()),
            hex = "00040B910100004028F1",
            decoded =
                listOf(
                    DecodedNode("tpdu", null, 0, 10, 0, null),
                    DecodedNode("mt", "1", 0, 1, 1, null),
                ),
            trace = listOf(TraceRow("radio", "+0.000 ms", "newSms")),
            parts = emptyList(),
            partsWaiting = 0,
            purgeText = null,
            links = emptyList(),
            siblings = emptyList(),
            primary = PrimaryAction.BLOCK_LIKE_THIS,
            secondary = PrimaryAction.MARK_EXPECTED,
            canRelease = false,
            originator = SENDER,
            originatorText = SENDER_MASKED,
            packageName = null,
            text = null,
            family = ClassFamily.WAP,
            simLabel = "SIM 1",
            actionBadge = NjAction.BLOCK,
            senderLine = "From $SENDER_MASKED · Fri 13 Nov, 21:14",
            evidence =
                listOf(
                    DetailFact("Protocol ID (TP-PID)", "0x00 · Normal", mono = true),
                    DetailFact("Data coding (TP-DCS)", "0x04 · 8-bit data", mono = true),
                    DetailFact("User data length", "140", mono = true),
                    DetailFact("Destination port", "2948 · WAP push", mono = true),
                    DetailFact("Service centre", "+1…001", mono = true),
                ),
            formatErrors = listOf("WSP header length (field 3) is larger than the message"),
            anomalies = listOf(AnomalyRow("WSP header length is wrong", Severity.HIGH, AnomalyCode.WSP_HLEN.wire())),
            extraMatches = emptyList(),
            timeline =
                listOf(
                    TimelineStep("Phone service received it", "21:14:03", TimelineTone.INFO),
                    TimelineStep("Classified as Malformed WAP push", "21:14:03", TimelineTone.INFO),
                    TimelineStep("NightJar blocked it", "21:14:03", TimelineTone.BLOCK),
                ),
            buttons = detailButtonsFor(isQuarantined = false, releasable = false, direction = Direction.IN, fate = Fate.BLOCKED),
        )

    /** A normal SMS that NightJar allowed. */
    fun detailNormal(text: String = TEXT_LATIN): DetailView =
        detailMalformed.copy(
            title = "Normal message",
            classId = ClassId.NORMAL,
            severity = Severity.INFO,
            explanation = "This is a normal text message. Your messaging app shows it.",
            fateText = "Shown in Messages",
            text = text,
            family = ClassFamily.SYSTEM,
            actionBadge = NjAction.ALLOW,
            evidence =
                listOf(
                    DetailFact("Protocol ID (TP-PID)", "0x00 · Normal", mono = true),
                    DetailFact("Data coding (TP-DCS)", "0x08 · UCS-2", mono = true),
                    DetailFact("Service centre", "+1…001", mono = true),
                ),
            formatErrors = emptyList(),
            anomalies = emptyList(),
            timeline =
                listOf(
                    TimelineStep("Phone service received it", "21:14:03", TimelineTone.INFO),
                    TimelineStep("Classified as Normal message", "21:14:03", TimelineTone.INFO),
                    TimelineStep("Shown in Messages", "21:14:04", TimelineTone.OK),
                ),
            buttons = detailButtonsFor(isQuarantined = false, releasable = false, direction = Direction.IN, fate = Fate.SHOWN),
        )

    /** The sender has 140 characters in the header, the fact row and the dialogs. */
    val detailLongSender: DetailView =
        detailNormal().copy(
            title = "Silent SMS (Type 0) from a sender with a very long alphanumeric name",
            classId = ClassId.SILENT,
            severity = Severity.SUSPICIOUS,
            originator = LONG_SENDER,
            originatorText = LONG_SENDER,
            senderLine = "From $LONG_SENDER · Fri 13 Nov, 21:14",
            facts = listOf(DetailFact("From", LONG_SENDER), DetailFact("SIM", "SIM 1")),
            detections = listOf("Silent SMS: the phone shows nothing, but the network learns that the phone is on."),
        )

    /** A complete multipart message of 6 parts with a long text. */
    val detailMultipart: DetailView =
        detailNormal(text = (TEXT_LATIN + " ").repeat(12).trim()).copy(
            title = "Normal message (6 parts)",
            parts = (1..6).map { PartRow(index = it, at = "21:14:0$it") },
        )

    /** A multipart message that still waits for parts. */
    val detailMultipartIncomplete: DetailView =
        detailMultipart.copy(
            title = "Incomplete multipart message",
            classId = ClassId.MULTIPART_INCOMPLETE,
            severity = Severity.NOTABLE,
            parts = (1..2).map { PartRow(index = it, at = "21:14:0$it") },
            partsWaiting = 4,
            purgeText = "Android deletes the parts on 20 Nov",
            actionBadge = null,
        )

    /** A held message: Release, Block similar and Delete. */
    val detailHeld: DetailView =
        detailMalformed.copy(
            title = "Phone unlock message (de-personalization)",
            classId = ClassId.ME_DEPERSO,
            severity = Severity.HIGH,
            isQuarantined = true,
            isReviewed = false,
            explanation = "This message tries to remove the SIM lock of the phone. NightJar holds it until you decide.",
            fateText = "On hold in NightJar",
            canRelease = true,
            family = ClassFamily.SYSTEM,
            actionBadge = NjAction.HOLD,
            formatErrors = emptyList(),
            anomalies = emptyList(),
            detections = listOf("Phone unlock message from the network. An operator sends it rarely."),
            timeline =
                listOf(
                    TimelineStep("Phone service received it", "21:14:03", TimelineTone.INFO),
                    TimelineStep("NightJar put it on hold", "21:14:03", TimelineTone.HOLD),
                ),
            buttons = detailButtonsFor(isQuarantined = true, releasable = true, direction = Direction.IN, fate = Fate.QUARANTINED),
        )

    /** A delivery report with a link to the sent message. No action badge. */
    val detailDeliveryReport: DetailView =
        detailNormal().copy(
            title = "Delivery report: delivered",
            classId = ClassId.STATUS,
            explanation = "The network reports that your message arrived.",
            fateText = "Android received it and did not keep it",
            text = null,
            actionBadge = null,
            links = listOf(LinkedRow(id = 8, title = "Sent message", caption = "Fri 13 Nov, 21:12")),
            timeline =
                listOf(
                    TimelineStep("Phone service sent it", "21:12:01", TimelineTone.INFO, linkId = 8),
                    TimelineStep("Delivery report: delivered", "21:14:03", TimelineTone.OK),
                ),
            buttons = detailButtonsFor(isQuarantined = false, releasable = false, direction = Direction.IN, fate = Fate.SYSTEM),
        )
}
