package dev.nightjar.app.feature.logs

import dev.nightjar.app.core.log.LogLevel

/**
 * Fixed states of the Logs screen for previews and screenshot tests. Every line is synthetic: it has no message text
 * and no phone number. Pass a state to [LogsContent] with [LogsActions.None].
 */
internal object LogsSamples {
    private const val DAY = "2026-11-05T"
    private const val ZONE = "+00:00"

    /** One line in the format of the app log. [second] gives the time and the id, so a later line is a newer line. */
    private fun line(
        second: Int,
        level: LogLevel,
        tag: String,
        message: String,
    ): LogLine {
        val at = DAY + "12:00:" + second.toString().padStart(2, '0') + ".000" + ZONE
        return LogLine(
            at = at,
            level = level,
            tag = tag,
            message = message,
            raw = at + "  " + level.letter + "  " + tag + "  " + message,
            id = second.toLong(),
        )
    }

    /** Newest first, as the view model gives them. */
    private val lines: List<LogLine> =
        listOf(
            line(9, LogLevel.I, "ingest", "batch committed count=3"),
            line(8, LogLevel.D, "detect", "detectors ran count=12 took_ms=4"),
            line(7, LogLevel.E, "snapshot", "snapshot_push_failed reason=timeout"),
            line(6, LogLevel.W, "ipc", "session_stale age_s=40"),
            line(5, LogLevel.I, "ipc", "hello accepted protocol=3"),
            line(4, LogLevel.I, "snapshot", "snapshot compiled entries=18"),
            line(3, LogLevel.D, "ingest", "staging empty"),
            line(2, LogLevel.I, "notify", "channels ready count=4"),
            line(1, LogLevel.I, "app", "start version_code=42"),
        )

    /** The app log with lines of every level, live and at the newest line. */
    val ready = LogsUiState(tab = LogTab.APP, lines = lines)

    /** The live reading is stopped; the list keeps its lines. */
    val paused = ready.copy(paused = true)

    /** The user reads older lines, so the "Show newest lines" button shows. */
    val notFollowing = ready.copy(follow = false)

    /** Errors and warnings only. */
    val errorsAndWarnings = ready.copy(levels = setOf(LogLevel.E, LogLevel.W))

    /** A search with matches. */
    val search = ready.copy(query = "snapshot")

    /** The source has no line. */
    val empty = LogsUiState(tab = LogTab.APP)

    /** The search text is in no line. */
    val filteredEmpty = ready.copy(query = "no-such-text")

    /** Every level chip is off. */
    val noLevel = ready.copy(levels = emptySet())

    /** The log has lines, but none at the one selected level. */
    val levelEmpty = LogsUiState(tab = LogTab.APP, lines = lines.filter { it.level == LogLevel.I }, levels = setOf(LogLevel.E))

    /** The first read runs. */
    val loading = LogsUiState(tab = LogTab.APP, loading = true)

    /** The app log file exists, but the read did not complete. */
    val error = LogsUiState(tab = LogTab.APP, loadFailed = true)

    /** The module log, live. */
    val module = ready.copy(tab = LogTab.PAYLOAD)

    /** The payload did not push its log. */
    val moduleMissing = LogsUiState(tab = LogTab.PAYLOAD, payloadUnavailable = true)

    /** The framework log: read on demand, with Refresh in the place of Pause. */
    val framework = ready.copy(tab = LogTab.COMPANION)

    /** The framework log needs root, and the root manager refused. */
    val needsRoot = LogsUiState(tab = LogTab.COMPANION, companionNeedsRoot = true)

    /** The Audit source: pass an [AuditBinding] with a state of [AuditSamples] to [LogsContent]. */
    val audit = LogsUiState(tab = LogTab.AUDIT)
}
