package dev.nightjar.app.feature.home

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.nightjar.app.data.db.HomeStatsDao
import dev.nightjar.app.data.db.NightjarDatabase
import dev.nightjar.app.data.db.OutcomeSlotRow
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.data.model.parseWire
import dev.nightjar.app.data.model.toListItem
import dev.nightjar.app.data.repository.WeekCounts
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** The range of the Home charts. */
enum class HomeRange(
    val days: Int,
) {
    DAYS_7(7),
    DAYS_30(30),
}

/**
 * Counted messages split by outcome. [held] are on hold now, [blocked] were blocked, and [shown] is the rest: the
 * phone handled them as usual. [flagged] is the part of [total] that is on hold or has a severity that needs the user.
 */
data class OutcomeCounts(
    val total: Int = 0,
    val held: Int = 0,
    val blocked: Int = 0,
    val flagged: Int = 0,
) {
    val shown: Int get() = (total - held - blocked).coerceAtLeast(0)

    operator fun plus(other: OutcomeCounts): OutcomeCounts =
        OutcomeCounts(total + other.total, held + other.held, blocked + other.blocked, flagged + other.flagged)

    companion object {
        val ZERO = OutcomeCounts()
    }
}

/** The counts of one local day and the filter that opens the day in Messages. */
data class OutcomeDay(
    val date: LocalDate,
    val counts: OutcomeCounts,
    val filter: FilterSpec,
)

/** The counts of one message class in the range. */
data class ClassOutcome(
    val classId: ClassId,
    val counts: OutcomeCounts,
)

/** The counts of one SIM slot (0-based) in the range. A negative slot means the SIM is unknown. */
data class SimOutcome(
    val slot: Int,
    val counts: OutcomeCounts,
)

/**
 * The last days of one SIM slot (0-based, negative when the SIM is unknown): one entry for each day, oldest first and
 * today last, and the time of the newest message in those days. [lastWall] is null when the days have no message.
 */
data class SimActivity(
    val slot: Int,
    val days: List<OutcomeCounts>,
    val lastWall: Long? = null,
)

/** Everything the Home charts show for one range. [days] is oldest first and has one entry for each day. */
data class HomeStats(
    val range: HomeRange,
    val days: List<OutcomeDay>,
    val totals: OutcomeCounts,
    val classes: List<ClassOutcome>,
    val sims: List<SimOutcome>,
    /** The start (inclusive) and the end (exclusive) of the range, in wall time. */
    val fromWall: Long,
    val toWall: Long,
)

/** "Needs attention": the ranked first rows and the size of the whole list. */
data class AttentionSummary(
    val rows: List<MessageListItem> = emptyList(),
    val total: Int = 0,
    val held: Int = 0,
    val high: Int = 0,
)

/** The data source of the Home charts and of "Needs attention". Tests and previews use a fake. */
interface HomeStatsRepository {
    /** The counts of the [range] that ends with the local day of [nowWall] in [zone]. */
    fun stats(
        nowWall: Long,
        zone: ZoneId,
        range: HomeRange,
    ): Flow<HomeStats>

    /** The last [days] local days of each SIM slot that has a message in them, lowest slot first. */
    fun simActivity(
        nowWall: Long,
        zone: ZoneId,
        days: Int,
    ): Flow<List<SimActivity>>

    /** True when one counted message of any age is stored. */
    fun hasMessages(): Flow<Boolean>

    /** The first [limit] ranked rows of "Needs attention" and the counts of the whole list. */
    fun attention(limit: Int): Flow<AttentionSummary>
}

/**
 * The start of each local day of the range and then the start of the day after the last one, so day `i` is
 * `[bounds[i], bounds[i + 1])`. The limits come from the zone rules: a day with a time change is 23 or 25 hours long.
 */
internal fun dayBounds(
    nowWall: Long,
    zone: ZoneId,
    days: Int,
): Pair<List<LocalDate>, List<Long>> {
    val last = Instant.ofEpochMilli(nowWall).atZone(zone).toLocalDate()
    val dates = (days - 1 downTo 0).map { last.minusDays(it.toLong()) }
    val bounds = (dates + last.plusDays(1)).map { it.atStartOfDay(zone).toInstant().toEpochMilli() }
    return dates to bounds
}

/**
 * Adds the slot counts into the days of [bounds]. A slot belongs to the day that contains its start. Slots are sorted,
 * so one pass is enough.
 */
internal fun sumSlotsIntoDays(
    slots: List<OutcomeSlotRow>,
    bounds: List<Long>,
    slotMs: Long,
): List<OutcomeCounts> {
    val dayCount = (bounds.size - 1).coerceAtLeast(0)
    val sums = MutableList(dayCount) { OutcomeCounts.ZERO }
    var day = 0
    for (row in slots) {
        val start = row.slot * slotMs
        if (dayCount == 0 || start >= bounds[dayCount]) break
        // The first slot can start before the first day when the day limit is inside the slot; it counts for day 0.
        while (day < dayCount - 1 && start >= bounds[day + 1]) day++
        sums[day] = sums[day] + OutcomeCounts(row.total, row.held, row.blocked, row.flagged)
    }
    return sums
}

@Singleton
class RoomHomeStatsRepository
    @Inject
    constructor(
        private val dao: HomeStatsDao,
    ) : HomeStatsRepository {
        private val blockedFate = Fate.BLOCKED.wire()
        private val reportClass = ClassId.STATUS.wire()
        private val counterOnly = listOf(ClassId.NORMAL.wire(), ClassId.MO_VISIBLE.wire())
        private val flagged = FilterSpec.ATTENTION_SEVERITIES.map { it.wire() }
        private val high = Severity.HIGH.wire()

        override fun stats(
            nowWall: Long,
            zone: ZoneId,
            range: HomeRange,
        ): Flow<HomeStats> {
            val (dates, bounds) = dayBounds(nowWall, zone, range.days)
            val from = bounds.first()
            val to = bounds.last()
            val slots = dao.outcomeSlots(from, to, SLOT_MS, blockedFate, flagged, reportClass, counterOnly)
            val classes = dao.classOutcomes(from, to, blockedFate, reportClass, counterOnly)
            val sims = dao.simOutcomes(from, to, blockedFate, reportClass, counterOnly)
            return combine(slots, classes, sims) { slotRows, classRows, simRows ->
                val perDay = sumSlotsIntoDays(slotRows, bounds, SLOT_MS)
                HomeStats(
                    range = range,
                    days =
                        dates.mapIndexed { i, date ->
                            OutcomeDay(
                                date = date,
                                counts = perDay[i],
                                // The counts leave out delivery reports, so the list they open leaves them out too.
                                filter = FilterSpec(fromWall = bounds[i], toWall = bounds[i + 1], showDeliveryReports = false),
                            )
                        },
                    totals = perDay.fold(OutcomeCounts.ZERO) { sum, day -> sum + day },
                    classes =
                        classRows.map {
                            ClassOutcome(
                                classId = parseWire(ClassId::class.java, it.classId, ClassId.NORMAL),
                                counts = OutcomeCounts(total = it.total, held = it.held, blocked = it.blocked),
                            )
                        },
                    sims = simRows.map { SimOutcome(it.simSlot, OutcomeCounts(total = it.total, held = it.held, blocked = it.blocked)) },
                    fromWall = from,
                    toWall = to,
                )
            }.distinctUntilChanged()
        }

        override fun simActivity(
            nowWall: Long,
            zone: ZoneId,
            days: Int,
        ): Flow<List<SimActivity>> {
            val (_, bounds) = dayBounds(nowWall, zone, days)
            return dao
                .simSlots(bounds.first(), bounds.last(), SLOT_MS, blockedFate, flagged, reportClass, counterOnly)
                .map { rows ->
                    rows
                        .groupBy { it.simSlot }
                        .map { (slot, own) ->
                            SimActivity(
                                slot = slot,
                                days =
                                    sumSlotsIntoDays(
                                        own.map { OutcomeSlotRow(it.bucket, it.total, it.held, it.blocked, it.flagged) },
                                        bounds,
                                        SLOT_MS,
                                    ),
                                lastWall = own.maxOf { it.lastWall },
                            )
                        }.sortedBy { it.slot }
                }.distinctUntilChanged()
        }

        override fun hasMessages(): Flow<Boolean> = dao.hasMessages(blockedFate, reportClass, counterOnly).distinctUntilChanged()

        override fun attention(limit: Int): Flow<AttentionSummary> =
            combine(
                dao.attentionTop(limit, flagged, high, blockedFate, counterOnly),
                dao.attentionCounts(flagged, high, blockedFate, counterOnly),
            ) { rows, counts ->
                AttentionSummary(
                    rows = rows.map { it.message.toListItem(it.consumerPackageLabel) },
                    total = counts.total,
                    held = counts.held,
                    high = counts.high,
                )
            }.distinctUntilChanged()

        private companion object {
            /**
             * 15 minutes. Every time zone offset is a multiple of 15 minutes and a time change moves the clock at a
             * full hour, so each local day starts on a slot limit and the day sums are exact.
             */
            const val SLOT_MS = 900_000L
        }
    }

@Module
@InstallIn(SingletonComponent::class)
abstract class HomeStatsModule {
    @Binds
    abstract fun repository(impl: RoomHomeStatsRepository): HomeStatsRepository

    companion object {
        @Provides
        fun homeStatsDao(db: NightjarDatabase): HomeStatsDao = db.homeStatsDao()
    }
}

/** The 7-day or 30-day window of a filter that keeps the rows of the chart. */
internal fun rangeFilter(
    stats: HomeStats,
): FilterSpec = FilterSpec(fromWall = stats.fromWall, toWall = stats.toWall, showDeliveryReports = false)

/** The fraction of [count] relative to [max], from 0 to 1. */
internal fun shareFraction(
    count: Int,
    max: Int,
): Float = if (max <= 0) 0f else (count.coerceAtLeast(0).toFloat() / max).coerceIn(0f, 1f)

/** The legacy week counters of the same counts. */
internal fun OutcomeCounts.toWeekCounts(): WeekCounts = WeekCounts(hidden = total, suspicious = flagged, onHold = held, blocked = blocked)
