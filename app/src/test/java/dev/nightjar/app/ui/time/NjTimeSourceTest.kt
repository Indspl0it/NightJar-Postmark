package dev.nightjar.app.ui.time

import dev.nightjar.app.data.repository.Clock
import dev.nightjar.app.feature.messages.previewRows
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** "Today" and the time to the next day come from the clock and the zone of the source, never from the machine. */
class NjTimeSourceTest {
    private fun at(iso: String): Long = Instant.parse(iso).toEpochMilli()

    @Test
    fun `the preview time is Friday 13 November 2026, 21 14 UTC, and it does not move`() {
        assertEquals(at("2026-11-13T21:14:00Z"), NJ_PREVIEW_NOW_MS)
        assertEquals(NJ_PREVIEW_NOW_MS, NjPreviewTime.clock.now())
        assertEquals(ZoneOffset.UTC, NjPreviewTime.zone)
        assertEquals(LocalDate.of(2026, 11, 13), NjPreviewTime.today())
        assertFalse(NjPreviewTime.live)
    }

    @Test
    fun `today is the local date of the zone of the source`() {
        val now = at("2026-11-13T21:14:00Z")

        assertEquals(LocalDate.of(2026, 11, 13), NjTimeSource.fixed(now, ZoneOffset.UTC).today())
        // 21:14 UTC is 06:14 of the next day in Tokyo, and 13:14 of the same day in Los Angeles.
        assertEquals(LocalDate.of(2026, 11, 14), NjTimeSource.fixed(now, ZoneId.of("Asia/Tokyo")).today())
        assertEquals(LocalDate.of(2026, 11, 13), NjTimeSource.fixed(now, ZoneId.of("America/Los_Angeles")).today())
    }

    @Test
    fun `today changes at midnight when the clock moves`() {
        var now = at("2026-11-13T23:59:59.999Z")
        val time = NjTimeSource(Clock { now }, ZoneOffset.UTC, live = true)

        assertEquals(LocalDate.of(2026, 11, 13), time.today())
        assertEquals(1L, time.millisToNextDay())

        now += 1

        assertEquals(LocalDate.of(2026, 11, 14), time.today())
        assertEquals(24L * 60 * 60 * 1000, time.millisToNextDay())
        assertTrue(time.live)
    }

    @Test
    fun `the time to the next day follows a day that is not 24 hours long`() {
        // Clocks go back in Berlin on 25 October 2026 at 03:00, so this day has 25 hours.
        val berlin = ZoneId.of("Europe/Berlin")
        val startOfDay =
            LocalDate
                .of(2026, 10, 25)
                .atStartOfDay(berlin)
                .toInstant()
                .toEpochMilli()

        assertEquals(25L * 60 * 60 * 1000, NjTimeSource.fixed(startOfDay, berlin).millisToNextDay())
    }

    @Test
    fun `the preview rows are on the preview day and on the day before, at any real time`() {
        val zone = NjPreviewTime.zone
        val today = NjPreviewTime.today()
        val days = previewRows().map { Instant.ofEpochMilli(it.receivedAtWall).atZone(zone).toLocalDate() }

        assertEquals(setOf(today, today.minusDays(1)), days.toSet())
        // The same call gives the same rows: no row reads the clock of the machine.
        assertEquals(previewRows(), previewRows())
        assertEquals(previewRows(NJ_PREVIEW_NOW_MS).map { it.receivedAtWall }, previewRows().map { it.receivedAtWall })
    }
}
