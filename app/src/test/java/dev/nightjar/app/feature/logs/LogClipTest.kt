package dev.nightjar.app.feature.logs

import dev.nightjar.app.core.log.LogLevel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The text of a copy to the clipboard: the lines in the order of the list, cut after the last line that fits.
 * Every line is synthetic.
 */
class LogClipTest {
    private fun line(raw: String): LogLine = LogLine(at = "", level = LogLevel.I, tag = "test", message = raw, raw = raw)

    private fun lines(vararg raw: String): List<LogLine> = raw.map(::line)

    @Test
    fun `no line gives an empty text`() {
        val clip = logClip(emptyList())

        assertEquals("", clip.text)
        assertEquals(0, clip.lines)
        assertEquals(0, clip.total)
        assertFalse(clip.partial)
    }

    @Test
    fun `lines under the limit are all copied in the order of the list`() {
        val clip = logClip(lines("cccc", "bbbb", "aaaa"), maxChars = 100)

        assertEquals("cccc\nbbbb\naaaa", clip.text)
        assertEquals(3, clip.lines)
        assertEquals(3, clip.total)
        assertFalse(clip.partial)
    }

    @Test
    fun `the text has the raw line and no line end after the last line`() {
        val one = LogLine(at = "t", level = null, tag = "tag", message = "message", raw = "the raw line")

        val clip = logClip(listOf(one), maxChars = 100)

        assertEquals("the raw line", clip.text)
        assertEquals(1, clip.lines)
        assertFalse(clip.partial)
    }

    @Test
    fun `lines that fill the limit exactly are all copied`() {
        // 4 + 1 + 4 characters.
        val clip = logClip(lines("aaaa", "bbbb"), maxChars = 9)

        assertEquals("aaaa\nbbbb", clip.text)
        assertEquals(9, clip.text.length)
        assertEquals(2, clip.lines)
        assertFalse(clip.partial)
    }

    @Test
    fun `one character over the limit leaves out the last line`() {
        val clip = logClip(lines("aaaa", "bbbb"), maxChars = 8)

        assertEquals("aaaa", clip.text)
        assertEquals(1, clip.lines)
        assertEquals(2, clip.total)
        assertTrue(clip.partial)
    }

    @Test
    fun `the cut is at a line boundary`() {
        val clip = logClip(lines("aaaa", "bbbb", "cccc", "dddd"), maxChars = 16)

        // Three lines need 14 characters; the fourth needs 19.
        assertEquals("aaaa\nbbbb\ncccc", clip.text)
        assertEquals(3, clip.lines)
        assertEquals(4, clip.total)
        assertTrue(clip.partial)
        assertFalse(clip.text.endsWith("\n"))
    }

    @Test
    fun `the copy stops at the first line that does not fit and keeps the order`() {
        // "c" has space after "aaaa", but a copy with a gap is not the list.
        val clip = logClip(lines("aaaa", "bbbbbbbb", "c"), maxChars = 6)

        assertEquals("aaaa", clip.text)
        assertEquals(1, clip.lines)
        assertEquals(3, clip.total)
        assertTrue(clip.partial)
    }

    @Test
    fun `the first line is in the result when it is longer than the limit`() {
        val clip = logClip(lines("a".repeat(20), "bbbb"), maxChars = 8)

        assertEquals("a".repeat(8), clip.text)
        assertEquals(1, clip.lines)
        assertEquals(2, clip.total)
        assertTrue(clip.partial)
    }

    @Test
    fun `a first line of the limit length is whole`() {
        val clip = logClip(lines("a".repeat(8)), maxChars = 8)

        assertEquals("a".repeat(8), clip.text)
        assertEquals(1, clip.lines)
        assertFalse(clip.partial)
    }

    @Test
    fun `the text is never longer than the limit`() {
        val source = List(50) { index -> line("line-$index-" + "x".repeat(index % 7)) }
        for (limit in 1..200) {
            val clip = logClip(source, maxChars = limit)

            assertTrue(clip.text.length <= limit, "limit $limit")
            assertTrue(clip.lines in 1..source.size, "limit $limit")
            assertEquals(source.size, clip.total)
            assertEquals(clip.lines < source.size, clip.partial, "limit $limit")
            if (clip.lines > 1) {
                assertEquals(source.take(clip.lines).joinToString("\n") { it.raw }, clip.text, "limit $limit")
            }
        }
    }

    @Test
    fun `the default limit cuts a long log at a line boundary`() {
        // 99 characters and one line end for each line: 1 000 lines are 99 999 characters.
        val source = List(1_200) { line("y".repeat(99)) }

        val clip = logClip(source)

        assertEquals(1_000, clip.lines)
        assertEquals(1_200, clip.total)
        assertTrue(clip.partial)
        assertEquals(LOG_CLIP_MAX_CHARS - 1, clip.text.length)
        assertTrue(clip.text.endsWith("y"))
    }

    @Test
    fun `the default limit copies a log that is under it`() {
        val source = List(100) { index -> line("line $index") }

        val clip = logClip(source)

        assertEquals(100, clip.lines)
        assertFalse(clip.partial)
        assertEquals(source.joinToString("\n") { it.raw }, clip.text)
    }
}
