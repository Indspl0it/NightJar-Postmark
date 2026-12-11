// The file is named for the group of functions it holds; DetailFakeState is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.detail

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.nightjar.app.domain.ClassFamily
import dev.nightjar.app.domain.PrimaryAction
import dev.nightjar.app.ui.components.NjAction
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity

// Fixed states of the Detail screen for previews and screenshot tests. Every value is synthetic: the numbers are
// in a reserved test range and the texts are placeholders.

/** Every state of the Detail screen that a screenshot test renders. */
enum class DetailFakeState {
    LOADING,
    NOT_FOUND,
    ON_HOLD,
    BLOCKED,
    SHOWN,
    SHOWN_RULE_BLOCK,
    MALFORMED,
    TYPE_CORRECTED,
    DELIVERY_REPORT,
    SENT,
    LONG_SENDER,
    MULTIPART_RTL,
}

/** The fixed UI state of [state]. It reads no data source, so each render is the same. */
fun detailFakeUiState(state: DetailFakeState): DetailUiState =
    when (state) {
        DetailFakeState.LOADING -> DetailUiState(loading = true)
        DetailFakeState.NOT_FOUND -> DetailUiState(loading = false, deleted = true)
        else -> DetailUiState(loading = false, view = detailFakeView(state))
    }

/** The stateless Detail screen in [state]. Researcher mode adds the raw data section. */
@Composable
fun DetailStateContent(
    state: DetailFakeState,
    researcher: Boolean = false,
) {
    DetailContent(
        state = remember(state) { detailFakeUiState(state) },
        researcher = researcher,
        snackbar = remember { SnackbarHostState() },
        onBack = {},
        onAction = {},
        onOpenMessage = {},
        onExport = {},
    )
}

private const val FAKE_TIME = "Fri 13 Nov, 21:14"

private fun shownView(): DetailView =
    previewView().copy(
        title = "Text message",
        classId = ClassId.NORMAL,
        severity = Severity.INFO,
        explanation = "A text message for the messaging app.",
        fateText = "Shown in the messaging app",
        anomalies = emptyList(),
        family = ClassFamily.APP,
        actionBadge = NjAction.ALLOW,
        text = "Placeholder text of a test message.",
        timeText = FAKE_TIME,
        outcome = MessageOutcome.SHOWN,
        ruleAction = null,
        policyText = "The Recommended preset allows this type of message.",
        policyData = "Allow · Recommended",
        headers = emptyList(),
        timeline =
            listOf(
                TimelineStep("Phone service received it", "21:14:03", TimelineTone.INFO, label = "Received", data = "SMS (CS)"),
                TimelineStep(
                    "Classified as Text message",
                    "21:14:03",
                    TimelineTone.INFO,
                    label = "Classified",
                    data = ClassId.NORMAL.name,
                ),
                TimelineStep("Shown in the messaging app", "21:14:03", TimelineTone.INFO, label = "Shown", data = Fate.SHOWN.name),
            ),
        buttons = detailButtonsFor(isQuarantined = false, releasable = false, direction = Direction.IN, fate = Fate.SHOWN),
    )

private fun blockedView(): DetailView =
    previewView().copy(
        timeText = FAKE_TIME,
        outcome = MessageOutcome.BLOCKED,
        ruleAction = RuleAction.BLOCK,
        malformed = false,
    )

@Suppress("CyclomaticComplexMethod") // One flat table of fixed states.
private fun detailFakeView(state: DetailFakeState): DetailView =
    when (state) {
        DetailFakeState.ON_HOLD -> {
            blockedView().copy(
                title = "Silent message (type 0)",
                classId = ClassId.NORMAL,
                severity = Severity.SUSPICIOUS,
                isQuarantined = true,
                canRelease = true,
                primary = PrimaryAction.RELEASE,
                explanation = "A message that the phone does not show. A network can use it to find a phone.",
                fateText = "On hold",
                anomalies = emptyList(),
                actionBadge = NjAction.HOLD,
                outcome = MessageOutcome.ON_HOLD,
                ruleAction = RuleAction.HOLD,
                policyText = "The Recommended preset holds this type of message.",
                policyData = "Hold · Recommended",
                headers = emptyList(),
                timeline =
                    listOf(
                        TimelineStep("Phone service received it", "21:14:03", TimelineTone.INFO, label = "Received", data = "SMS (CS)"),
                        TimelineStep("Rule action: Hold", "21:14:03", TimelineTone.INFO, label = "Rule matched", data = "Hold"),
                        TimelineStep("On hold", "21:14:03", TimelineTone.HOLD, label = "On hold", data = Fate.QUARANTINED.name),
                    ),
                buttons =
                    detailButtonsFor(isQuarantined = true, releasable = true, direction = Direction.IN, fate = Fate.QUARANTINED),
            )
        }

        DetailFakeState.BLOCKED -> {
            blockedView().copy(anomalies = emptyList())
        }

        DetailFakeState.SHOWN -> {
            shownView()
        }

        // The rule said Block, the phone showed the message: both facts show, with the "no effect" line.
        DetailFakeState.SHOWN_RULE_BLOCK -> {
            blockedView().copy(
                actionBadge = NjAction.ALLOW,
                fateText = "Shown in the messaging app",
                outcome = MessageOutcome.SHOWN,
                ruleAction = RuleAction.BLOCK,
                timeline =
                    listOf(
                        TimelineStep("Phone service received it", "21:14:03", TimelineTone.INFO, label = "Received", data = "SMS (CS)"),
                        TimelineStep(
                            "Rule action: Block",
                            "21:14:03",
                            TimelineTone.INFO,
                            label = "Rule matched",
                            data = "Block · No effect",
                        ),
                        TimelineStep("Shown in the messaging app", "21:14:03", TimelineTone.INFO, label = "Shown", data = Fate.SHOWN.name),
                    ),
                buttons = detailButtonsFor(isQuarantined = false, releasable = false, direction = Direction.IN, fate = Fate.SHOWN),
            )
        }

        DetailFakeState.MALFORMED -> {
            blockedView().copy(
                malformed = true,
                formatErrors = listOf("WSP header: the length is larger than the data"),
            )
        }

        DetailFakeState.TYPE_CORRECTED -> {
            shownView().copy(typeCorrected = true)
        }

        DetailFakeState.DELIVERY_REPORT -> {
            previewSentView().copy(
                title = "Delivery report: delivered",
                classId = ClassId.STATUS,
                explanation = "The network reports the result for a sent message.",
                family = ClassFamily.OUTBOUND,
                originatorText = null,
                timeText = FAKE_TIME,
                outcome = MessageOutcome.REPORT,
                timeline =
                    listOf(
                        TimelineStep("Phone service received it", "21:20:09", TimelineTone.INFO, label = "Received", data = "SMS (CS)"),
                        TimelineStep(
                            "Delivery report: delivered",
                            "21:20:09",
                            TimelineTone.OK,
                            label = "Delivery report",
                            data = "Delivered",
                        ),
                        TimelineStep("Report for a sent message", "21:20:09", TimelineTone.INFO, linkId = 2, label = "Sent message"),
                    ),
            )
        }

        DetailFakeState.SENT -> {
            previewSentView().copy(originatorText = null, timeText = FAKE_TIME, outcome = MessageOutcome.SENT)
        }

        DetailFakeState.LONG_SENDER -> {
            shownView().copy(
                title = "Email through the text gateway with a long subject line for the title limit",
                originatorText = "long.synthetic.sender.name.for.layout.tests.0001@gateway.example.invalid/route-a/route-b/route-c/route-d",
            )
        }

        DetailFakeState.MULTIPART_RTL -> {
            shownView().copy(
                // Placeholder words only: one right-to-left paragraph, one left-to-right paragraph.
                text = "نص تجريبي للاختبار فقط\nPlaceholder text of a test message.",
                parts = listOf(PartRow(1, "21:14:03"), PartRow(2, "21:14:04"), PartRow(3, "21:14:05")),
            )
        }

        DetailFakeState.LOADING, DetailFakeState.NOT_FOUND -> {
            shownView()
        }
    }
