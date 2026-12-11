package dev.nightjar.app.feature.detail

import androidx.annotation.StringRes
import dev.nightjar.app.R
import dev.nightjar.app.domain.protection.ProtectionReport
import dev.nightjar.app.feature.classify.QuarantineReleaser
import dev.nightjar.app.feature.classify.ReleaseOutcome
import dev.nightjar.contract.ProtectionState
import kotlinx.coroutines.CancellationException

/**
 * The user text for a release failure (APPDATA-X03). [code] is a technical `RELEASE_*` name from the release gateway and
 * is never shown. An unknown code gets the general text. Home, Messages and Detail use the same texts.
 *
 * This is the text of the code alone. The screens use [attemptRelease], which also finds the cause behind
 * [RELEASE_NOT_ACTIVE] and [RELEASE_SERVICE_RESTARTED].
 */
@StringRes
fun releaseFailureRes(code: String): Int =
    when (code) {
        "RELEASE_NOT_FOUND" -> R.string.release_not_found
        "RELEASE_NOT_RELEASABLE" -> R.string.release_not_releasable
        "RELEASE_NO_PDU" -> R.string.release_no_pdu
        RELEASE_NOT_ACTIVE -> R.string.release_not_active
        RELEASE_SERVICE_RESTARTED -> R.string.md_release_service_restarted
        "RELEASE_TIMEOUT" -> R.string.release_timeout
        "RELEASE_NO_DISPATCHER" -> R.string.release_no_dispatcher
        "RELEASE_CALLER_REJECTED" -> R.string.release_rejected
        else -> R.string.release_failed
    }

/** The code of the release gateway when this app process has no control connection to the module. */
const val RELEASE_NOT_ACTIVE = "RELEASE_NOT_ACTIVE"

/**
 * The code of the release gateway when the control connection was there and the phone service behind it stopped. The
 * phone service starts again by itself, and the module then connects again.
 */
const val RELEASE_SERVICE_RESTARTED = "RELEASE_SERVICE_RESTARTED"

/**
 * Why Release cannot run now, for the cases where the release did not reach the phone service. Each text gives the
 * cause and the next action, and says that the message stays on hold.
 */
enum class ReleaseBlocker(
    @param:StringRes val text: Int,
) {
    /** The module did not connect in this boot: it is off, or the phone was not rebooted after it was turned on. */
    MODULE_NOT_ACTIVE(R.string.md_release_module_not_active),

    /**
     * The module runs, but this app process has no control connection to it. The app process restarted, and the
     * module gives the connection again with its next call to the app.
     */
    NO_CONNECTION(R.string.md_release_no_connection),

    /**
     * The control connection was there, and the phone service behind it stopped. The phone service starts again by
     * itself and the module connects again, so the user can release the message again after a moment.
     */
    SERVICE_RESTARTED(R.string.md_release_service_restarted),

    /** The release did not start, because NightJar could not read the stored message. */
    NOT_STARTED(R.string.md_release_not_started),

    /** This build has no release function. */
    NO_RELEASER(R.string.md_release_no_releaser),
}

/**
 * The cause behind [RELEASE_NOT_ACTIVE]. The gateway gives that code when this app process has no control connection.
 * [report] is the protection report, read after the failure: when the module has a handshake for this boot, only
 * the connection is missing; with no report or no handshake, the module is not active.
 */
fun notActiveBlocker(report: ProtectionReport?): ReleaseBlocker =
    if (report != null && report.state != ProtectionState.NOT_ACTIVE) {
        ReleaseBlocker.NO_CONNECTION
    } else {
        ReleaseBlocker.MODULE_NOT_ACTIVE
    }

/** How one release attempt ended, for the snackbar of the screen that started it. */
sealed interface ReleaseAttempt {
    /** The phone service delivered the message. */
    data object Released : ReleaseAttempt

    /** The message was not released. [text] gives the cause and the next action; it has no placeholders. */
    data class NotReleased(
        @param:StringRes val text: Int,
    ) : ReleaseAttempt
}

/**
 * Releases the held message [messageId] with the first of [releasers] and gives the result as a text for the user.
 * Home, Messages and Detail all call this function, so one cause has one text on every screen:
 *
 * - no releaser is bound: [ReleaseBlocker.NO_RELEASER];
 * - the releaser threw before it reached the phone service: [ReleaseBlocker.NOT_STARTED];
 * - the gateway gave a code: [releaseProblemRes].
 *
 * [protection] gives the protection report. It is called only for [RELEASE_NOT_ACTIVE], after the failure, and must
 * read the report again so that it shows the state of this moment. A cancellation is thrown again.
 */
suspend fun attemptRelease(
    releasers: Set<QuarantineReleaser>,
    messageId: Long,
    protection: suspend () -> ProtectionReport?,
): ReleaseAttempt {
    val releaser = releasers.firstOrNull() ?: return ReleaseAttempt.NotReleased(ReleaseBlocker.NO_RELEASER.text)
    val outcome =
        try {
            releaser.release(messageId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    return when (outcome) {
        ReleaseOutcome.Released -> ReleaseAttempt.Released
        is ReleaseOutcome.Failed -> ReleaseAttempt.NotReleased(releaseProblemRes(outcome.reason, protection))
        null -> ReleaseAttempt.NotReleased(ReleaseBlocker.NOT_STARTED.text)
    }
}

/**
 * The text for the release failure [code], with the cause and the next action where the release did not reach the
 * phone service. [RELEASE_NOT_ACTIVE] has two causes, and [protection] tells them apart ([notActiveBlocker]): the
 * module is not active in this boot, or only this app process lost its connection. [RELEASE_SERVICE_RESTARTED] is
 * [ReleaseBlocker.SERVICE_RESTARTED]. Each other code has the text of [releaseFailureRes].
 *
 * The result is a string resource id. The function has no `@StringRes` mark, because the mark cannot apply to the
 * result of a suspend function.
 */
suspend fun releaseProblemRes(
    code: String,
    protection: suspend () -> ProtectionReport?,
): Int =
    when (code) {
        RELEASE_NOT_ACTIVE -> notActiveBlocker(protection()).text
        RELEASE_SERVICE_RESTARTED -> ReleaseBlocker.SERVICE_RESTARTED.text
        else -> releaseFailureRes(code)
    }
