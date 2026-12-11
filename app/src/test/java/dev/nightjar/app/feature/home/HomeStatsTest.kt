package dev.nightjar.app.feature.home

import dev.nightjar.app.data.db.OutcomeSlotRow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** The day limits of the Home charts and the sum of the 15-minute slots into local days. All data is synthetic. */
class HomeStatsTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val kolkata = ZoneId.of("Asia/Kolkata")
    private val kathmandu = ZoneId.of("Asia/Kathmandu")

    private fun ms(iso: String): Long = Instant.parse(iso).toEpochMilli()

    /** One slot row that starts at [startMs], which must be on a slot limit. */
    private fun slot(
        startMs: Long,
        total: Int = 1,
        held: Int = 0,
        blocked: Int = 0,
        flagged: Int = 0,
    ): OutcomeSlotRow {
        assertEquals(0L, startMs % SLOT_MS, "the test slot must start on a slot limit")
        return OutcomeSlotRow(slot = startMs / SLOT_MS, total = total, held = held, blocked = blocked, flagged = flagged)
    }

    /** One message in each slot from [from] (inclusive) to [to] (exclusive). */
    private fun everySlot(
        from: Long,
        to: Long,
    ): List<OutcomeSlotRow> = (from until to step SLOT_MS).map { slot(it) }

    // ------------------------------------------------------------------ dayBounds

    @Test
    fun `the range ends with the local day of now and has one limit more than days`() {
        val (dates, bounds) = dayBounds(ms("2026-03-14T10:00:00Z"), ZoneOffset.UTC, 7)

        assertEquals((8..14).map { LocalDate.of(2026, 3, it) }, dates)
        assertEquals(8, bounds.size)
        assertEquals(ms("2026-03-08T00:00:00Z"), bounds.first())
        assertEquals(ms("2026-03-15T00:00:00Z"), bounds.last())
        assertTrue(bounds.zipWithNext().all { (start, end) -> end - start == DAY_MS })
    }

    @Test
    fun `one day gives the start of today and the start of tomorrow`() {
        val (dates, bounds) = dayBounds(ms("2026-03-14T00:00:00Z"), ZoneOffset.UTC, 1)

        assertEquals(listOf(LocalDate.of(2026, 3, 14)), dates)
        assertEquals(listOf(ms("2026-03-14T00:00:00Z"), ms("2026-03-15T00:00:00Z")), bounds)
    }

    @Test
    fun `the last millisecond of a day is in that day`() {
        val (dates, _) = dayBounds(ms("2026-03-15T00:00:00Z") - 1, ZoneOffset.UTC, 1)

        assertEquals(listOf(LocalDate.of(2026, 3, 14)), dates)
    }

    @Test
    fun `a zone at plus 5 30 starts its day at 18 30 UTC of the day before`() {
        // 20:00 UTC on 14 March is 01:30 on 15 March in India.
        val (dates, bounds) = dayBounds(ms("2026-03-14T20:00:00Z"), kolkata, 2)

        assertEquals(listOf(LocalDate.of(2026, 3, 14), LocalDate.of(2026, 3, 15)), dates)
        assertEquals(
            listOf(ms("2026-03-13T18:30:00Z"), ms("2026-03-14T18:30:00Z"), ms("2026-03-15T18:30:00Z")),
            bounds,
        )
    }

    @Test
    fun `a zone at plus 5 45 starts its day at 18 15 UTC of the day before`() {
        // 18:20 UTC on 14 March is 00:05 on 15 March in Nepal; one minute before 18:15 UTC is still 14 March.
        val (after, bounds) = dayBounds(ms("2026-03-14T18:20:00Z"), kathmandu, 1)
        val (before, _) = dayBounds(ms("2026-03-14T18:14:00Z"), kathmandu, 1)

        assertEquals(listOf(LocalDate.of(2026, 3, 15)), after)
        assertEquals(listOf(ms("2026-03-14T18:15:00Z"), ms("2026-03-15T18:15:00Z")), bounds)
        assertEquals(listOf(LocalDate.of(2026, 3, 14)), before)
    }

    @Test
    fun `the day limits of every zone are on a slot limit`() {
        for (zone in listOf(ZoneOffset.UTC, berlin, kolkata, kathmandu)) {
            val (_, bounds) = dayBounds(ms("2026-03-30T12:00:00Z"), zone, 30)
            assertTrue(bounds.all { it % SLOT_MS == 0L }, "a day of $zone does not start on a slot limit")
        }
    }

    @Test
    fun `the day that loses an hour is 23 hours long`() {
        // Europe/Berlin moves the clock forward on 29 March 2026.
        val (dates, bounds) = dayBounds(ms("2026-03-30T12:00:00Z"), berlin, 3)

        assertEquals(listOf(LocalDate.of(2026, 3, 28), LocalDate.of(2026, 3, 29), LocalDate.of(2026, 3, 30)), dates)
        assertEquals(
            listOf(
                ms("2026-03-27T23:00:00Z"),
                ms("2026-03-28T23:00:00Z"),
                ms("2026-03-29T22:00:00Z"),
                ms("2026-03-30T22:00:00Z"),
            ),
            bounds,
        )
        assertEquals(listOf(24 * HOUR_MS, 23 * HOUR_MS, 24 * HOUR_MS), bounds.zipWithNext { start, end -> end - start })
    }

    @Test
    fun `the day that gains an hour is 25 hours long`() {
        // Europe/Berlin moves the clock back on 25 October 2026.
        val (dates, bounds) = dayBounds(ms("2026-10-25T12:00:00Z"), berlin, 1)

        assertEquals(listOf(LocalDate.of(2026, 10, 25)), dates)
        assertEquals(listOf(ms("2026-10-24T22:00:00Z"), ms("2026-10-25T23:00:00Z")), bounds)
        assertEquals(25 * HOUR_MS, bounds[1] - bounds[0])
    }

    // ------------------------------------------------------------------ sumSlotsIntoDays

    @Test
    fun `a slot belongs to the day that contains its start`() {
        val (_, bounds) = dayBounds(ms("2026-03-14T10:00:00Z"), ZoneOffset.UTC, 2)
        val slots =
            listOf(
                slot(ms("2026-03-13T00:00:00Z"), total = 4, held = 1, blocked = 2, flagged = 3),
                slot(ms("2026-03-13T23:45:00Z"), total = 2, flagged = 1),
                slot(ms("2026-03-14T00:00:00Z"), total = 5, blocked = 5),
                slot(ms("2026-03-14T23:45:00Z"), total = 1, held = 1, flagged = 1),
            )

        val days = sumSlotsIntoDays(slots, bounds, SLOT_MS)

        assertEquals(
            listOf(
                OutcomeCounts(total = 6, held = 1, blocked = 2, flagged = 4),
                OutcomeCounts(total = 6, held = 1, blocked = 5, flagged = 1),
            ),
            days,
        )
    }

    @Test
    fun `a day with no slot is zero and the days after it keep their counts`() {
        val (_, bounds) = dayBounds(ms("2026-03-14T10:00:00Z"), ZoneOffset.UTC, 4)
        val slots = listOf(slot(ms("2026-03-11T08:00:00Z"), total = 2), slot(ms("2026-03-14T08:00:00Z"), total = 7))

        val days = sumSlotsIntoDays(slots, bounds, SLOT_MS)

        assertEquals(listOf(2, 0, 0, 7), days.map { it.total })
    }

    @Test
    fun `no slots give one zero for each day`() {
        val (_, bounds) = dayBounds(ms("2026-03-14T10:00:00Z"), ZoneOffset.UTC, 7)

        assertEquals(List(7) { OutcomeCounts.ZERO }, sumSlotsIntoDays(emptyList(), bounds, SLOT_MS))
    }

    @Test
    fun `fewer than two limits give no day`() {
        val slots = listOf(slot(ms("2026-03-14T00:00:00Z")))

        assertEquals(emptyList<OutcomeCounts>(), sumSlotsIntoDays(slots, emptyList(), SLOT_MS))
        assertEquals(emptyList<OutcomeCounts>(), sumSlotsIntoDays(slots, listOf(ms("2026-03-14T00:00:00Z")), SLOT_MS))
    }

    @Test
    fun `a slot at or after the end of the range is not counted`() {
        val (_, bounds) = dayBounds(ms("2026-03-14T10:00:00Z"), ZoneOffset.UTC, 1)
        val slots =
            listOf(
                slot(ms("2026-03-14T12:00:00Z"), total = 3),
                slot(ms("2026-03-15T00:00:00Z"), total = 50),
                slot(ms("2026-03-15T09:00:00Z"), total = 60),
            )

        assertEquals(listOf(3), sumSlotsIntoDays(slots, bounds, SLOT_MS).map { it.total })
    }

    @Test
    fun `a slot that starts before the range counts for the first day`() {
        val (_, bounds) = dayBounds(ms("2026-03-14T10:00:00Z"), ZoneOffset.UTC, 2)
        val slots = listOf(slot(ms("2026-03-12T23:45:00Z"), total = 2), slot(ms("2026-03-14T00:00:00Z"), total = 1))

        assertEquals(listOf(2, 1), sumSlotsIntoDays(slots, bounds, SLOT_MS).map { it.total })
    }

    @Test
    fun `the days of a zone at plus 5 30 split at 18 30 UTC`() {
        val (_, bounds) = dayBounds(ms("2026-03-14T20:00:00Z"), kolkata, 2)
        val slots =
            listOf(
                // 23:45 on 14 March in India: the last slot of the first day.
                slot(ms("2026-03-14T18:15:00Z"), total = 3),
                // 00:00 on 15 March in India: the first slot of the second day.
                slot(ms("2026-03-14T18:30:00Z"), total = 5),
            )

        assertEquals(listOf(3, 5), sumSlotsIntoDays(slots, bounds, SLOT_MS).map { it.total })
    }

    @Test
    fun `the days of a zone at plus 5 45 split at 18 15 UTC`() {
        val (_, bounds) = dayBounds(ms("2026-03-14T18:20:00Z"), kathmandu, 2)
        val slots =
            listOf(
                // 23:45 on 14 March in Nepal: the last slot of the first day.
                slot(ms("2026-03-14T18:00:00Z"), total = 3),
                // 00:00 on 15 March in Nepal: the first slot of the second day.
                slot(ms("2026-03-14T18:15:00Z"), total = 5),
            )

        assertEquals(listOf(3, 5), sumSlotsIntoDays(slots, bounds, SLOT_MS).map { it.total })
    }

    @Test
    fun `every slot of a full day is counted in a zone with a quarter-hour offset`() {
        for (zone in listOf(kolkata, kathmandu)) {
            val (_, bounds) = dayBounds(ms("2026-03-14T20:00:00Z"), zone, 3)

            val days = sumSlotsIntoDays(everySlot(bounds.first(), bounds.last()), bounds, SLOT_MS)

            assertEquals(listOf(SLOTS_PER_HOUR * 24, SLOTS_PER_HOUR * 24, SLOTS_PER_HOUR * 24), days.map { it.total }, zone.id)
        }
    }

    @Test
    fun `the day that loses an hour has 92 slots and the day that gains an hour has 100`() {
        val (_, spring) = dayBounds(ms("2026-03-30T12:00:00Z"), berlin, 3)
        val (_, autumn) = dayBounds(ms("2026-10-26T12:00:00Z"), berlin, 3)

        val springDays = sumSlotsIntoDays(everySlot(spring.first(), spring.last()), spring, SLOT_MS)
        val autumnDays = sumSlotsIntoDays(everySlot(autumn.first(), autumn.last()), autumn, SLOT_MS)

        assertEquals(listOf(96, 92, 96), springDays.map { it.total })
        assertEquals(listOf(96, 100, 96), autumnDays.map { it.total })
    }

    @Test
    fun `the sum of the days is the sum of the slots in the range`() {
        val (_, bounds) = dayBounds(ms("2026-03-30T12:00:00Z"), berlin, 7)
        val slots =
            everySlot(bounds.first(), bounds.last()).mapIndexed { index, row ->
                row.copy(total = 3, held = index % 2, blocked = if (index % 5 == 0) 1 else 0, flagged = index % 2)
            }

        val total = sumSlotsIntoDays(slots, bounds, SLOT_MS).fold(OutcomeCounts.ZERO) { sum, day -> sum + day }

        assertEquals(
            OutcomeCounts(
                total = slots.sumOf { it.total },
                held = slots.sumOf { it.held },
                blocked = slots.sumOf { it.blocked },
                flagged = slots.sumOf { it.flagged },
            ),
            total,
        )
    }

    private companion object {
        /** The slot size of the repository: 15 minutes. */
        const val SLOT_MS = 900_000L
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 24 * HOUR_MS
        const val SLOTS_PER_HOUR = 4
    }
}
