package dev.nightjar.app.feature.logs

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

/** The result of one look at a log file that grows. */
internal sealed interface TailResult {
    /** No complete new line since the last look. */
    data object Unchanged : TailResult

    /** The file is a different file now (rotated, deleted or cut), or the gap is too large. Read the log again. */
    data object Restart : TailResult

    /** The complete lines that were appended since the last look, oldest first. */
    data class Appended(
        val lines: List<String>,
    ) : TailResult
}

/**
 * Reads the lines that a writer appends to one text file, without a second read of the bytes that it already returned.
 *
 * [readAll] reads the file one time and remembers the end of the last complete line. Each [poll] then reads only the
 * bytes after that position. A line without its line end stays in the file until the writer completes it. The reader
 * also remembers the identity of the file, so a rotation that puts a new file under the same name gives
 * [TailResult.Restart] and not a read from a wrong position.
 *
 * The class has no lock of its own and does blocking file I/O: call it from one background thread at a time.
 */
internal class LogTailReader(
    private val maxChunkBytes: Int = DEFAULT_MAX_CHUNK_BYTES,
) {
    private var file: File? = null
    private var fileKey: Any? = null
    private var offset = 0L

    /** True after a [readAll] that completed, until [detach]. */
    val attached: Boolean get() = file != null

    /** Forgets the file. The next [poll] gives [TailResult.Restart]. */
    fun detach() {
        file = null
        fileKey = null
        offset = 0L
    }

    /**
     * Reads every complete line of [target], oldest first, and starts to follow the file from the end of the last
     * complete line. Blank lines are not returned.
     */
    @Throws(IOException::class)
    fun readAll(target: File): List<String> {
        detach()
        val key = keyOf(target)
        val bytes = target.readBytes()
        var end = completeEnd(bytes)
        // A very long last part without a line end is not a line in progress: take it, or each poll would restart.
        if (bytes.size - end > maxChunkBytes) end = bytes.size
        file = target
        fileKey = key
        offset = end.toLong()
        return splitLines(bytes, end)
    }

    /** Reads the lines that were appended since [readAll] or since the last [poll]. Never throws. */
    fun poll(): TailResult {
        val current = file ?: return TailResult.Restart
        return try {
            pollFile(current)
        } catch (_: IOException) {
            TailResult.Restart
        } catch (_: SecurityException) {
            TailResult.Restart
        }
    }

    private fun pollFile(current: File): TailResult {
        val length = if (current.exists()) current.length() else -1L
        val key = keyOf(current)
        val replaced = fileKey != null && key != null && key != fileKey
        return when {
            replaced || length < offset || length - offset > maxChunkBytes -> TailResult.Restart
            length == offset -> TailResult.Unchanged
            else -> readFrom(current, (length - offset).toInt())
        }
    }

    private fun readFrom(
        current: File,
        count: Int,
    ): TailResult {
        val chunk = ByteArray(count)
        RandomAccessFile(current, "r").use { reader ->
            reader.seek(offset)
            reader.readFully(chunk)
        }
        val end = completeEnd(chunk)
        if (end == 0) return TailResult.Unchanged
        offset += end
        val lines = splitLines(chunk, end)
        return if (lines.isEmpty()) TailResult.Unchanged else TailResult.Appended(lines)
    }

    /** The inode of [target] where the file system has one. Null when it cannot be read. */
    private fun keyOf(target: File): Any? =
        runCatching { Files.readAttributes(target.toPath(), BasicFileAttributes::class.java).fileKey() }.getOrNull()

    private companion object {
        /** A gap larger than this is read as a full reload, so one poll never holds more than this in memory. */
        const val DEFAULT_MAX_CHUNK_BYTES = 256 * 1024

        const val LINE_END: Byte = 0x0A

        /** The index after the last line end in [bytes], or 0. A line end byte is never a part of a UTF-8 sequence. */
        fun completeEnd(bytes: ByteArray): Int {
            var index = bytes.size - 1
            while (index >= 0 && bytes[index] != LINE_END) index--
            return index + 1
        }

        fun splitLines(
            bytes: ByteArray,
            end: Int,
        ): List<String> =
            if (end <= 0) {
                emptyList()
            } else {
                String(bytes, 0, end, Charsets.UTF_8).lineSequence().filter { it.isNotBlank() }.toList()
            }
    }
}

/** How a list of stored lines changed between two reads of a store that appends at the end and trims at the start. */
internal sealed interface StoreDelta {
    data object Unchanged : StoreDelta

    /** The new lines at the end, oldest first. */
    data class Appended(
        val lines: List<String>,
    ) : StoreDelta

    /** No line of the last read is in the store now (the store was cleared or fully replaced). The new content. */
    data class Replaced(
        val lines: List<String>,
    ) : StoreDelta
}

/**
 * Compares the lines [seen] at the last read with the lines [now], both oldest first. The store can drop lines at its
 * start and add lines at its end, so the function finds the longest end of [seen] that is the start of [now]; the lines
 * after it are new. Only the new lines need a parse.
 */
internal fun storeDelta(
    seen: List<String>,
    now: List<String>,
): StoreDelta {
    if (seen.isEmpty()) return if (now.isEmpty()) StoreDelta.Unchanged else StoreDelta.Appended(now)
    if (now.size == seen.size && now.first() === seen.first() && now.last() === seen.last()) return StoreDelta.Unchanged
    for (dropped in seen.indices) {
        val kept = seen.size - dropped
        if (kept <= now.size && regionEquals(seen, dropped, now, kept)) {
            return if (kept == now.size) StoreDelta.Unchanged else StoreDelta.Appended(now.subList(kept, now.size).toList())
        }
    }
    return StoreDelta.Replaced(now)
}

/** True when [count] items of [seen] from [from] are equal to the first [count] items of [now]. */
private fun regionEquals(
    seen: List<String>,
    from: Int,
    now: List<String>,
    count: Int,
): Boolean {
    for (index in 0 until count) {
        val a = seen[from + index]
        val b = now[index]
        if (a !== b && a != b) return false
    }
    return true
}
