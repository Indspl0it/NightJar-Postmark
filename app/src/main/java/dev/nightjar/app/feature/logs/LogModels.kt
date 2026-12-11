package dev.nightjar.app.feature.logs

import dev.nightjar.app.core.log.LogLevel
import dev.nightjar.contract.Masker

/** The sources of the Logs screen: the module log, the app log, the framework log and the audit list. */
enum class LogTab {
    PAYLOAD,
    APP,
    COMPANION,
    AUDIT,
}

/**
 * One parsed log line. [raw] is the redacted text that is displayed, copied, shared and exported. [id] is the identity
 * of the line in the list: a newer line has a larger id, and no two lines of one list share an id.
 */
data class LogLine(
    val at: String,
    val level: LogLevel?,
    val tag: String,
    val message: String,
    val raw: String,
    val id: Long = 0L,
)

/** Why the list of lines is empty. Each reason has its own text and its own next step. */
enum class LogEmptyReason {
    /** The source has no line. */
    NO_LINES,

    /** Every level chip is off. */
    NO_LEVEL,

    /** The source has lines, but none at the selected levels. */
    LEVELS,

    /** No line at the selected levels contains the search text. */
    SEARCH,
}

data class LogsUiState(
    val tab: LogTab = LogTab.APP,
    /** The lines of the selected source, newest first, at most the window that the view model keeps. */
    val lines: List<LogLine> = emptyList(),
    val levels: Set<LogLevel> = LogLevel.entries.toSet(),
    val query: String = "",
    val loading: Boolean = false,
    /** True when the Module tab has no line yet: the payload did not push its log since it connected. */
    val payloadUnavailable: Boolean = false,
    val companionNeedsRoot: Boolean = false,
    /** True when the app log file exists but the read did not complete. */
    val loadFailed: Boolean = false,
    /** True while the user stopped the live reading. The list then keeps its lines until the user resumes. */
    val paused: Boolean = false,
    /** True while the list stays at the newest line when new lines arrive. */
    val follow: Boolean = true,
) {
    /** True for a source that the view model reads live: new lines arrive without a refresh. */
    val live: Boolean
        get() = tab == LogTab.APP || tab == LogTab.PAYLOAD

    /**
     * The lines that pass the level filter and the search. Level and search are presentation filters; the file itself is
     * never rewritten. The result is computed one time for each state and then kept.
     */
    val visibleLines: List<LogLine> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val allLevels = levels.size == LogLevel.entries.size
        when {
            allLevels && query.isBlank() -> {
                lines
            }

            else -> {
                lines.filter { line ->
                    (line.level == null || line.level in levels) &&
                        (query.isBlank() || line.raw.contains(query, ignoreCase = true))
                }
            }
        }
    }

    /** Null while there is a line to show. */
    val emptyReason: LogEmptyReason?
        get() =
            when {
                visibleLines.isNotEmpty() -> null
                lines.isEmpty() -> LogEmptyReason.NO_LINES
                levels.isEmpty() -> LogEmptyReason.NO_LEVEL
                query.isNotBlank() -> LogEmptyReason.SEARCH
                else -> LogEmptyReason.LEVELS
            }

    /** True when a filter differs from its default, so "Reset filters" has an effect. */
    val filtered: Boolean
        get() = query.isNotEmpty() || levels.size != LogLevel.entries.size
}

/**
 * The text of a copy to the clipboard: [lines] of the [total] visible lines fit. [cutLine] is true when the first
 * line alone was longer than the limit and lost its end.
 */
internal class LogClip(
    val text: String,
    val lines: Int,
    val total: Int,
    val cutLine: Boolean = false,
) {
    val partial: Boolean get() = cutLine || lines < total
}

/**
 * Joins [lines] for the clipboard, in the order of the list, up to [maxChars] characters. The clipboard goes through a
 * binder call with a size limit, so a long log is cut after the last line that fits. The first line is always in the
 * result.
 */
internal fun logClip(
    lines: List<LogLine>,
    maxChars: Int = LOG_CLIP_MAX_CHARS,
): LogClip {
    val out = StringBuilder(minOf(maxChars, lines.size * 96))
    var count = 0
    var cutLine = false
    for (line in lines) {
        if (count == 0) {
            cutLine = line.raw.length > maxChars
            out.append(line.raw.take(maxChars))
        } else {
            if (out.length + 1 + line.raw.length > maxChars) break
            out.append('\n').append(line.raw)
        }
        count++
    }
    return LogClip(text = out.toString(), lines = count, total = lines.size, cutLine = cutLine)
}

/** 100 000 UTF-16 characters are about 200 kB, well below the binder limit of the clipboard call. */
internal const val LOG_CLIP_MAX_CHARS = 100_000

/**
 * Defence in depth for every L2 line is already masked where it is written, and the viewer masks anything
 * that still looks like a phone number before it is shown, copied or exported.
 *
 * Three forms are masked: a number with a leading `+`, a run of seven or more digits, and a national number written in
 * groups ("07700 900123", "07700-900123", "0770 090 0123") with nine or more digits in total. The timestamp prefix is
 * left alone: its digit groups touch a letter or a colon (`2026-11-13T10:22:33`) and have fewer than nine digits.
 */
object LogRedactor {
    private val international = Regex("""\+\d[\d\s().-]{5,}\d""")
    private val grouped = Regex("""(?<![\w.:+-])\d{2,5}(?:[ .-]\d{2,6}){1,4}(?![\w:-]|\.\d)""")
    private val longDigits = Regex("""(?<![\w-])\d{7,}(?![\w-])""")

    /** A digit group of fewer digits is a date, a version or a count, not a phone number. */
    private const val GROUPED_MIN_DIGITS = 9

    fun redact(line: String): String {
        var out = international.replace(line) { Masker.maskNumber(it.value) }
        out =
            grouped.replace(out) { match ->
                if (match.value.count(Char::isDigit) >= GROUPED_MIN_DIGITS) Masker.maskNumber(match.value) else match.value
            }
        out = longDigits.replace(out) { Masker.maskNumber(it.value) }
        return out
    }
}
