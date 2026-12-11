package dev.nightjar.app.feature.logs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

/**
 * The reader of a log file that grows: it returns each complete line one time, keeps an incomplete line in the file,
 * and asks for a full reload when the file is not the file that it read. Every line is synthetic.
 */
class LogTailReaderTest {
    @TempDir
    lateinit var dir: File

    private val log: File get() = File(dir, "app.log")

    private fun write(text: String) = log.writeBytes(text.toByteArray(Charsets.UTF_8)) // mask-ok: synthetic log lines in a test file

    private fun append(text: String) = log.appendBytes(text.toByteArray(Charsets.UTF_8)) // mask-ok: synthetic log lines in a test file

    /** Puts a new file under the name of the log and keeps the old file, so the new file cannot get its identity. */
    private fun rotate(newText: String) {
        assertTrue(log.renameTo(File(dir, "app.log.1")), "rename of the old log")
        write(newText)
    }

    private fun appended(vararg lines: String): TailResult = TailResult.Appended(lines.toList())

    // ------------------------------------------------------------------ first read

    @Test
    fun `the first read returns every complete line, oldest first`() {
        write("one\ntwo\nthree\n")
        val reader = LogTailReader()

        assertEquals(listOf("one", "two", "three"), reader.readAll(log))
        assertTrue(reader.attached)
        assertEquals(TailResult.Unchanged, reader.poll())
    }

    @Test
    fun `blank lines and both line end forms are handled`() {
        write("one\r\n\r\n   \ntwo\n\n")
        val reader = LogTailReader()

        assertEquals(listOf("one", "two"), reader.readAll(log))
    }

    @Test
    fun `an empty file gives no line and is followed`() {
        write("")
        val reader = LogTailReader()

        assertEquals(emptyList<String>(), reader.readAll(log))
        assertTrue(reader.attached)
        assertEquals(TailResult.Unchanged, reader.poll())

        append("first\n")
        assertEquals(appended("first"), reader.poll())
    }

    @Test
    fun `the first read keeps back a last line without its line end`() {
        write("one\ntw")
        val reader = LogTailReader()

        assertEquals(listOf("one"), reader.readAll(log))
        assertEquals(TailResult.Unchanged, reader.poll())

        append("o\n")
        assertEquals(appended("two"), reader.poll())
    }

    // ------------------------------------------------------------------ append

    @Test
    fun `a poll returns only the lines that were appended`() {
        write("one\ntwo\n")
        val reader = LogTailReader()
        reader.readAll(log)

        append("three\nfour\n")
        assertEquals(appended("three", "four"), reader.poll())
        assertEquals(TailResult.Unchanged, reader.poll())

        append("five\n")
        assertEquals(appended("five"), reader.poll())
        assertEquals(TailResult.Unchanged, reader.poll())
    }

    @Test
    fun `a partial last line is not returned until its line end arrives`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)

        append("tw")
        assertEquals(TailResult.Unchanged, reader.poll())
        append("o")
        assertEquals(TailResult.Unchanged, reader.poll())
        append("\nthr")
        assertEquals(appended("two"), reader.poll())
        assertEquals(TailResult.Unchanged, reader.poll())
        append("ee\n")
        assertEquals(appended("three"), reader.poll())
    }

    @Test
    fun `a file that has only a partial line gives the line when it completes`() {
        write("par")
        val reader = LogTailReader()

        assertEquals(emptyList<String>(), reader.readAll(log))
        assertEquals(TailResult.Unchanged, reader.poll())

        append("tial\n")
        assertEquals(appended("partial"), reader.poll())
    }

    @Test
    fun `appended blank lines give no result and are not read again`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)

        append("\n  \n")
        assertEquals(TailResult.Unchanged, reader.poll())

        append("two\n")
        assertEquals(appended("two"), reader.poll())
    }

    // ------------------------------------------------------------------ the file changed

    @Test
    fun `a truncated file gives a restart`() {
        write("one\ntwo\nthree\n")
        val reader = LogTailReader()
        reader.readAll(log)

        write("new\n")
        assertEquals(TailResult.Restart, reader.poll())

        assertEquals(listOf("new"), reader.readAll(log))
        assertEquals(TailResult.Unchanged, reader.poll())
    }

    @Test
    fun `a file cut to zero bytes gives a restart`() {
        write("one\ntwo\n")
        val reader = LogTailReader()
        reader.readAll(log)

        write("")
        assertEquals(TailResult.Restart, reader.poll())
        assertEquals(emptyList<String>(), reader.readAll(log))
    }

    @Test
    fun `a rotation to a smaller file gives a restart`() {
        write("one\ntwo\nthree\n")
        val reader = LogTailReader()
        reader.readAll(log)

        rotate("a\n")
        assertEquals(TailResult.Restart, reader.poll())
        assertEquals(listOf("a"), reader.readAll(log))
    }

    @Test
    fun `a rotation to a larger file gives a restart and not a read from the old position`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)
        // The reader knows a larger new file only by its identity. Some file systems give none.
        assumeTrue(hasFileKey(log), "the file system gives no file identity")

        rotate("alpha\nbeta\ngamma\n")
        assertEquals(TailResult.Restart, reader.poll())
        assertEquals(listOf("alpha", "beta", "gamma"), reader.readAll(log))
    }

    @Test
    fun `a rotation to a file of the same size gives a restart`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)
        assumeTrue(hasFileKey(log), "the file system gives no file identity")

        rotate("uno\n")
        assertEquals(TailResult.Restart, reader.poll())
    }

    @Test
    fun `a deleted file gives a restart`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)

        assertTrue(log.delete())
        assertEquals(TailResult.Restart, reader.poll())
        // The reader stays on the name, so each poll says the same until the next full read.
        assertEquals(TailResult.Restart, reader.poll())
    }

    @Test
    fun `a missing file fails the first read, and the file is read after it is created`() {
        val reader = LogTailReader()

        assertThrows(IOException::class.java) { reader.readAll(log) }
        assertFalse(reader.attached)
        assertEquals(TailResult.Restart, reader.poll())

        write("one\n")
        assertEquals(listOf("one"), reader.readAll(log))
        assertTrue(reader.attached)
        append("two\n")
        assertEquals(appended("two"), reader.poll())
    }

    @Test
    fun `a failed read forgets the file of the last read`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)

        assertThrows(IOException::class.java) { reader.readAll(File(dir, "absent.log")) }
        assertFalse(reader.attached)
        assertEquals(TailResult.Restart, reader.poll())
    }

    @Test
    fun `a poll before the first read and after detach gives a restart`() {
        val reader = LogTailReader()
        assertFalse(reader.attached)
        assertEquals(TailResult.Restart, reader.poll())

        write("one\n")
        reader.readAll(log)
        reader.detach()
        assertFalse(reader.attached)
        append("two\n")
        assertEquals(TailResult.Restart, reader.poll())
    }

    // ------------------------------------------------------------------ bounded window

    @Test
    fun `a gap of the largest size is read`() {
        write("one\n")
        val reader = LogTailReader(maxChunkBytes = CHUNK)
        reader.readAll(log)

        val line = "x".repeat(CHUNK - 1)
        append(line + "\n")
        assertEquals(appended(line), reader.poll())
    }

    @Test
    fun `a gap larger than the largest size gives a restart`() {
        write("one\n")
        val reader = LogTailReader(maxChunkBytes = CHUNK)
        reader.readAll(log)

        append("x".repeat(CHUNK) + "\n")
        assertEquals(TailResult.Restart, reader.poll())
        // The full read then takes all lines and follows from the end.
        assertEquals(2, reader.readAll(log).size)
        assertEquals(TailResult.Unchanged, reader.poll())
    }

    @Test
    fun `many small appends never exceed the window`() {
        write("")
        val reader = LogTailReader(maxChunkBytes = CHUNK)
        reader.readAll(log)

        val seen = ArrayList<String>()
        repeat(40) { index ->
            append("line $index\n")
            val result = reader.poll()
            assertTrue(result is TailResult.Appended, "poll $index")
            seen += (result as TailResult.Appended).lines
        }
        assertEquals(List(40) { "line $it" }, seen)
    }

    @Test
    fun `a very long last part without a line end is taken by the full read`() {
        val tail = "y".repeat(CHUNK + 1)
        write("one\n$tail")
        val reader = LogTailReader(maxChunkBytes = CHUNK)

        // A poll could never read this part, so the full read does not keep it back.
        assertEquals(listOf("one", tail), reader.readAll(log))
        assertEquals(TailResult.Unchanged, reader.poll())

        append("\nnext\n")
        assertEquals(appended("next"), reader.poll())
    }

    // ------------------------------------------------------------------ bytes that are not UTF-8

    @Test
    fun `bytes that are not UTF-8 do not throw in the full read`() {
        log.writeBytes(byteArrayOf(0x61, 0xFF.toByte(), 0xFE.toByte(), 0x62, 0x0A, 0xC3.toByte(), 0x0A, 0x63, 0x0A))
        val reader = LogTailReader()

        val lines = reader.readAll(log)

        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("a") && lines[0].endsWith("b"), "first line keeps its ASCII")
        assertEquals("c", lines[2])
    }

    @Test
    fun `bytes that are not UTF-8 do not throw in a poll`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)

        log.appendBytes(byteArrayOf(0x80.toByte(), 0xBF.toByte(), 0x7A, 0x0A, 0x00, 0x0A))
        val result = reader.poll()

        assertTrue(result is TailResult.Appended)
        val lines = (result as TailResult.Appended).lines
        assertEquals(2, lines.size)
        assertTrue(lines[0].endsWith("z"))
        assertEquals(TailResult.Unchanged, reader.poll())
    }

    @Test
    fun `a character of more than one byte that arrives in two parts stays whole`() {
        write("one\n")
        val reader = LogTailReader()
        reader.readAll(log)

        // U+00E9 is C3 A9 in UTF-8.
        log.appendBytes(byteArrayOf(0x61, 0xC3.toByte()))
        assertEquals(TailResult.Unchanged, reader.poll())
        log.appendBytes(byteArrayOf(0xA9.toByte(), 0x0A))
        assertEquals(appended("aé"), reader.poll())
    }

    private fun hasFileKey(file: File): Boolean =
        runCatching { Files.readAttributes(file.toPath(), BasicFileAttributes::class.java).fileKey() }.getOrNull() != null

    private companion object {
        const val CHUNK = 64
    }
}
