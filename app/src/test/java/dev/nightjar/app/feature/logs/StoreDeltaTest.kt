package dev.nightjar.app.feature.logs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The change between two reads of the module log store. The store adds lines at its end and drops lines at its start.
 * Every line is synthetic.
 */
class StoreDeltaTest {
    /** A new String object for each call, as a read of the store over IPC gives. */
    private fun fresh(vararg lines: String): List<String> = lines.map { String(it.toCharArray()) }

    @Test
    fun `two empty reads are unchanged`() {
        assertEquals(StoreDelta.Unchanged, storeDelta(emptyList(), emptyList()))
    }

    @Test
    fun `the first lines of an empty store are appended`() {
        assertEquals(StoreDelta.Appended(listOf("a", "b")), storeDelta(emptyList(), fresh("a", "b")))
    }

    @Test
    fun `the same list object is unchanged`() {
        val lines = fresh("a", "b", "c")
        assertEquals(StoreDelta.Unchanged, storeDelta(lines, lines))
    }

    @Test
    fun `equal lines in new objects are unchanged`() {
        assertEquals(StoreDelta.Unchanged, storeDelta(fresh("a", "b", "c"), fresh("a", "b", "c")))
    }

    @Test
    fun `one equal line is unchanged`() {
        assertEquals(StoreDelta.Unchanged, storeDelta(fresh("a"), fresh("a")))
    }

    @Test
    fun `lines added at the end are the only result`() {
        assertEquals(StoreDelta.Appended(listOf("c", "d")), storeDelta(fresh("a", "b"), fresh("a", "b", "c", "d")))
    }

    @Test
    fun `lines dropped at the start and added at the end give the added lines only`() {
        assertEquals(StoreDelta.Appended(listOf("d", "e")), storeDelta(fresh("a", "b", "c"), fresh("b", "c", "d", "e")))
    }

    @Test
    fun `a full store that drops one line for each new line gives the new line`() {
        assertEquals(StoreDelta.Appended(listOf("d")), storeDelta(fresh("a", "b", "c"), fresh("b", "c", "d")))
    }

    @Test
    fun `only the last line stays and new lines follow`() {
        assertEquals(StoreDelta.Appended(listOf("d", "e")), storeDelta(fresh("a", "b", "c"), fresh("c", "d", "e")))
    }

    @Test
    fun `lines dropped at the start with no new line are unchanged`() {
        assertEquals(StoreDelta.Unchanged, storeDelta(fresh("a", "b", "c"), fresh("b", "c")))
    }

    @Test
    fun `equal lines one after the other count one time each`() {
        assertEquals(StoreDelta.Appended(listOf("a")), storeDelta(fresh("a", "a"), fresh("a", "a", "a")))
    }

    @Test
    fun `a store with all new content is replaced`() {
        assertEquals(StoreDelta.Replaced(listOf("x", "y")), storeDelta(fresh("a", "b"), fresh("x", "y")))
    }

    @Test
    fun `a store with the same number of different lines is replaced`() {
        assertEquals(StoreDelta.Replaced(listOf("x", "y", "z")), storeDelta(fresh("a", "b", "c"), fresh("x", "y", "z")))
    }

    @Test
    fun `a cleared store is replaced by no line`() {
        assertEquals(StoreDelta.Replaced(emptyList()), storeDelta(fresh("a", "b"), emptyList()))
    }

    @Test
    fun `a store that starts again with fewer lines is replaced`() {
        assertEquals(StoreDelta.Replaced(listOf("x")), storeDelta(fresh("a", "b", "c"), fresh("x")))
    }

    @Test
    fun `a line in the middle of the last read is not taken as kept`() {
        // "b" is not at the end of the last read, so the store did not only drop and add.
        assertEquals(StoreDelta.Replaced(listOf("b", "x")), storeDelta(fresh("a", "b", "c"), fresh("b", "x")))
    }

    @Test
    fun `the result does not change when the read list changes later`() {
        val now = fresh("a", "b", "c").toMutableList()
        val delta = storeDelta(fresh("a"), now)
        now.clear()
        assertEquals(StoreDelta.Appended(listOf("b", "c")), delta)
    }
}
