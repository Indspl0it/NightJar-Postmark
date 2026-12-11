package dev.nightjar.app.feature.detail

import androidx.annotation.StringRes
import dev.nightjar.app.R
import dev.nightjar.app.domain.model.EventFacts
import dev.nightjar.app.domain.text.PolicyAction
import dev.nightjar.app.feature.messages.RowFate
import dev.nightjar.app.feature.messages.fateWordOf
import dev.nightjar.app.ui.components.NjAction
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Verdict
import dev.nightjar.app.domain.text.MessageOutcome as SharedOutcome

// The pure logic of the Detail header and Result section: what happened to this message, and what the rule did.
// The two are separate facts. A rule can say Block while the message was shown, and the screen must say both.

/**
 * What happened to one message. The header tag and the Result sentence both come from this value.
 *
 * Shown, On hold and Blocked are the three words of the shared outcome ([SharedOutcome]) and use its strings, so the
 * list, the notifications and this screen say the same word. The other values tell the cases apart for which the
 * shared outcome has no word.
 */
enum class MessageOutcome(
    @param:StringRes val word: Int,
    @param:StringRes val sentence: Int,
) {
    SHOWN(R.string.outcome_shown, R.string.md_fact_shown),
    ON_HOLD(R.string.outcome_on_hold, R.string.md_fact_on_hold),
    BLOCKED(R.string.outcome_blocked, R.string.md_fact_blocked),
    RELEASED(R.string.md_outcome_released, R.string.md_fact_released),
    NOT_SHOWN(R.string.md_outcome_not_shown, R.string.md_fact_not_shown),
    WAITING(R.string.md_outcome_waiting, R.string.md_fact_waiting),
    SENT(R.string.md_outcome_sent, R.string.md_fact_sent),
    NOT_SENT(R.string.md_outcome_not_sent, R.string.md_fact_not_sent),
    REPORT(R.string.md_outcome_report, R.string.md_fact_report),
    UNKNOWN(R.string.md_outcome_unknown, R.string.md_fact_unknown),
}

/** The action that a rule gave this message. */
enum class RuleAction(
    @param:StringRes val word: Int,
) {
    ALLOW(R.string.md_rule_allow),
    HOLD(R.string.md_rule_hold),
    BLOCK(R.string.md_rule_block),
}

/**
 * The outcome of a message. The shared outcome of [event] ([SharedOutcome.of]) decides Shown, On hold and Blocked, so
 * this screen cannot say "Shown" for a message that Android dropped. This function only adds what the shared
 * outcome leaves out:
 *
 * - a delivery report ([isReport], or the status report class) is always a report;
 * - a message that the app still holds ([isQuarantined]) is on hold, unless it was blocked;
 * - a shown message with the released fate is "Released";
 * - a message with no shared outcome gets the word of its fate: not shown, waiting, sent or not sent.
 */
fun messageOutcomeOf(
    event: EventFacts,
    isQuarantined: Boolean,
    isReport: Boolean,
): MessageOutcome {
    if (isReport || event.classId == ClassId.STATUS) return MessageOutcome.REPORT
    val shared = SharedOutcome.of(event)
    return when {
        shared == SharedOutcome.BLOCKED -> MessageOutcome.BLOCKED
        isQuarantined && event.fate != Fate.BLOCKED -> MessageOutcome.ON_HOLD
        shared == SharedOutcome.ON_HOLD -> MessageOutcome.ON_HOLD
        shared == SharedOutcome.SHOWN -> if (event.fate == Fate.RELEASED) MessageOutcome.RELEASED else MessageOutcome.SHOWN
        else -> outcomeWithoutSharedWord(event.fate)
    }
}

/**
 * The outcome of a message for which the shared outcome has no word: an outgoing message, a message that Android
 * or the phone maker dropped, a message that waits, or a result that NightJar did not see. It never gives Shown:
 * only the shared outcome can say that the phone showed a message.
 */
private fun outcomeWithoutSharedWord(fate: Fate): MessageOutcome =
    when (fateWordOf(fate)) {
        RowFate.SENT -> MessageOutcome.SENT
        RowFate.NOT_SENT -> MessageOutcome.NOT_SENT
        RowFate.WAITING -> MessageOutcome.WAITING
        RowFate.NOT_DELIVERED -> MessageOutcome.NOT_SHOWN
        RowFate.BLOCKED -> MessageOutcome.BLOCKED
        RowFate.ON_HOLD -> MessageOutcome.ON_HOLD
        RowFate.RELEASED, RowFate.DELIVERED, null -> MessageOutcome.UNKNOWN
    }

/**
 * The action badge of [outcome]: Hold for a message on hold, Block for a blocked one, Allow for a message that the
 * phone showed (also after a release). Every other outcome has no badge: a sent message, a delivery report, and a
 * message that Android dropped or that still waits were not allowed, held or blocked by NightJar.
 */
fun actionBadgeOf(outcome: MessageOutcome): NjAction? =
    when (outcome) {
        MessageOutcome.ON_HOLD -> NjAction.HOLD

        MessageOutcome.BLOCKED -> NjAction.BLOCK

        MessageOutcome.SHOWN, MessageOutcome.RELEASED -> NjAction.ALLOW

        MessageOutcome.NOT_SHOWN, MessageOutcome.WAITING, MessageOutcome.SENT, MessageOutcome.NOT_SENT,
        MessageOutcome.REPORT, MessageOutcome.UNKNOWN,
        -> null
    }

/** The tone of the timeline step that tells what happened: it follows [outcome], not the rule verdict. */
fun outcomeTone(outcome: MessageOutcome): TimelineTone =
    when (outcome) {
        MessageOutcome.ON_HOLD -> TimelineTone.HOLD
        MessageOutcome.BLOCKED -> TimelineTone.BLOCK
        else -> TimelineTone.INFO
    }

/**
 * The rule action to show, or null when no rule acted on the message. Allow shows only when a user rule matched
 * ([hasRule]): the default Allow of a message with no rule is not a rule action. A sent message and a delivery
 * report have no rule action.
 */
fun ruleActionOf(
    verdict: Verdict,
    hasRule: Boolean,
    direction: Direction,
    isReport: Boolean,
): RuleAction? =
    when {
        direction == Direction.OUT || isReport -> null
        verdict == Verdict.BLOCK -> RuleAction.BLOCK
        verdict == Verdict.QUARANTINE -> RuleAction.HOLD
        hasRule -> RuleAction.ALLOW
        else -> null
    }

/**
 * True when the rule action and the outcome disagree: the rule said Block or Hold, but the phone showed the
 * message. The screen then says so in words, so the two facts do not read as a contradiction.
 */
fun ruleHadNoEffect(
    action: RuleAction?,
    outcome: MessageOutcome,
): Boolean = (action == RuleAction.BLOCK || action == RuleAction.HOLD) && outcome == MessageOutcome.SHOWN

/**
 * True when the Result section must say that the action of the rules now ([policy]) is not what happened to this
 * message: the preset changed after the message arrived, or a rule for one sender applied. Only Shown, On hold and
 * Blocked compare with an action. A released message and a rule action with no effect have their own sentence, so
 * they do not get this one too.
 */
fun policyDiffers(
    policy: PolicyAction?,
    outcome: MessageOutcome,
    ruleAction: RuleAction?,
): Boolean {
    val expected =
        when (policy) {
            PolicyAction.ALLOW -> MessageOutcome.SHOWN
            PolicyAction.HOLD -> MessageOutcome.ON_HOLD
            PolicyAction.BLOCK -> MessageOutcome.BLOCKED
            null -> return false
        }
    val comparable =
        outcome == MessageOutcome.SHOWN || outcome == MessageOutcome.ON_HOLD || outcome == MessageOutcome.BLOCKED
    return comparable && outcome != expected && !ruleHadNoEffect(ruleAction, outcome)
}

/** A sender longer than this many characters shows in a short form until the user expands it. */
const val SENDER_SHORT_MAX = 28

private const val SENDER_HEAD = 14
private const val SENDER_TAIL = 10

/** The short form of a long sender: the first and the last characters with an ellipsis in the middle. */
fun shortSender(
    sender: String,
    head: Int = SENDER_HEAD,
    tail: Int = SENDER_TAIL,
): String =
    if (sender.length <= head + tail + SENDER_SLACK) {
        sender
    } else {
        sender.take(head).trimEnd() + "…" + sender.takeLast(tail).trimStart()
    }

/** A sender only a few characters above the limit stays whole: the short form would save nothing. */
private const val SENDER_SLACK = 4

/** Above this number of paragraphs the text draws as one block. The direction still follows the text. */
const val MAX_TEXT_PARAGRAPHS = 60

/**
 * The paragraphs of a message text, for a text direction per paragraph: an Arabic line starts at the right and an
 * English line at the left in the same message. A very long list of lines stays one block.
 */
fun textParagraphs(text: String): List<String> {
    val lines = text.split('\n')
    return if (lines.size > MAX_TEXT_PARAGRAPHS) listOf(text) else lines
}
