package dev.nightjar.app.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * The counted messages of one time slot. A slot is a fixed span of wall time, short enough that every local day limit
 * falls on a slot limit, so the caller can sum slots into local days without the time zone in SQL.
 */
data class OutcomeSlotRow(
    val slot: Long,
    // [flagged] counts the rows that are on hold or have a severity that needs the user.
    val total: Int,
    val held: Int,
    val blocked: Int,
    val flagged: Int,
)

/** The counted messages of one class in a time range. */
data class ClassOutcomeRow(
    val classId: String,
    val total: Int,
    val held: Int,
    val blocked: Int,
)

/** The counted messages of one SIM slot in a time range. A negative slot means the SIM is unknown. */
data class SimOutcomeRow(
    val simSlot: Int,
    val total: Int,
    val held: Int,
    val blocked: Int,
)

/** The counted messages of one SIM slot in one time slot, and the time of the newest of them. */
data class SimSlotRow(
    val simSlot: Int,
    val bucket: Long,
    val total: Int,
    val held: Int,
    val blocked: Int,
    val flagged: Int,
    val lastWall: Long,
)

/** How many messages need the user: all of them, those on hold, and those with the highest severity. */
data class AttentionCountsRow(
    val total: Int,
    val held: Int,
    val high: Int,
)

/** One "Needs attention" row with the label of the app that got the message. */
data class AttentionRow(
    @Embedded val message: MessageEntity,
    val consumerPackageLabel: String?,
)

/**
 * The aggregates of Home. Every count is done by SQLite; the app only adds slots into days.
 *
 * All queries count the same rows as the Messages list: no self-test rows, no delivery reports, and no class that only
 * feeds counters unless the row was blocked. The class and fate names come in as parameters, so the wire names stay in
 * the contract module.
 */
@Dao
interface HomeStatsDao {
    /** Counts per time slot of [slotMs] for [fromWall] (inclusive) up to [toWall] (exclusive), oldest first. */
    @Query(
        """
        SELECT receivedAtWall / :slotMs AS slot,
               COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN isQuarantined = 1 THEN 1 ELSE 0 END), 0) AS held,
               COALESCE(SUM(CASE WHEN isQuarantined = 0 AND fate = :blockedFate THEN 1 ELSE 0 END), 0) AS blocked,
               COALESCE(SUM(CASE WHEN isQuarantined = 1 OR severity IN (:flaggedSeverities) THEN 1 ELSE 0 END), 0) AS flagged
        FROM message
        WHERE isSelfTest = 0 AND receivedAtWall >= :fromWall AND receivedAtWall < :toWall
          AND classId <> :reportClass AND (classId NOT IN (:counterOnlyClasses) OR fate = :blockedFate)
        GROUP BY receivedAtWall / :slotMs
        ORDER BY receivedAtWall / :slotMs
        """,
    )
    fun outcomeSlots(
        fromWall: Long,
        toWall: Long,
        slotMs: Long,
        blockedFate: String,
        flaggedSeverities: List<String>,
        reportClass: String,
        counterOnlyClasses: List<String>,
    ): Flow<List<OutcomeSlotRow>>

    /** Counts per class for the same rows as [outcomeSlots], most frequent first. */
    @Query(
        """
        SELECT classId,
               COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN isQuarantined = 1 THEN 1 ELSE 0 END), 0) AS held,
               COALESCE(SUM(CASE WHEN isQuarantined = 0 AND fate = :blockedFate THEN 1 ELSE 0 END), 0) AS blocked
        FROM message
        WHERE isSelfTest = 0 AND receivedAtWall >= :fromWall AND receivedAtWall < :toWall
          AND classId <> :reportClass AND (classId NOT IN (:counterOnlyClasses) OR fate = :blockedFate)
        GROUP BY classId
        ORDER BY total DESC, classId
        """,
    )
    fun classOutcomes(
        fromWall: Long,
        toWall: Long,
        blockedFate: String,
        reportClass: String,
        counterOnlyClasses: List<String>,
    ): Flow<List<ClassOutcomeRow>>

    /** Counts per SIM slot for the same rows as [outcomeSlots], lowest slot first. */
    @Query(
        """
        SELECT slot AS simSlot,
               COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN isQuarantined = 1 THEN 1 ELSE 0 END), 0) AS held,
               COALESCE(SUM(CASE WHEN isQuarantined = 0 AND fate = :blockedFate THEN 1 ELSE 0 END), 0) AS blocked
        FROM message
        WHERE isSelfTest = 0 AND receivedAtWall >= :fromWall AND receivedAtWall < :toWall
          AND classId <> :reportClass AND (classId NOT IN (:counterOnlyClasses) OR fate = :blockedFate)
        GROUP BY slot
        ORDER BY slot
        """,
    )
    fun simOutcomes(
        fromWall: Long,
        toWall: Long,
        blockedFate: String,
        reportClass: String,
        counterOnlyClasses: List<String>,
    ): Flow<List<SimOutcomeRow>>

    /**
     * Counts per SIM slot and time slot of [slotMs] for the same rows as [outcomeSlots], lowest SIM slot first and
     * then oldest first. [SimSlotRow.lastWall] is the time of the newest message of the group.
     */
    @Query(
        """
        SELECT message.slot AS simSlot,
               receivedAtWall / :slotMs AS bucket,
               COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN isQuarantined = 1 THEN 1 ELSE 0 END), 0) AS held,
               COALESCE(SUM(CASE WHEN isQuarantined = 0 AND fate = :blockedFate THEN 1 ELSE 0 END), 0) AS blocked,
               COALESCE(SUM(CASE WHEN isQuarantined = 1 OR severity IN (:flaggedSeverities) THEN 1 ELSE 0 END), 0) AS flagged,
               MAX(receivedAtWall) AS lastWall
        FROM message
        WHERE isSelfTest = 0 AND receivedAtWall >= :fromWall AND receivedAtWall < :toWall
          AND classId <> :reportClass AND (classId NOT IN (:counterOnlyClasses) OR fate = :blockedFate)
        GROUP BY message.slot, receivedAtWall / :slotMs
        ORDER BY message.slot, receivedAtWall / :slotMs
        """,
    )
    fun simSlots(
        fromWall: Long,
        toWall: Long,
        slotMs: Long,
        blockedFate: String,
        flaggedSeverities: List<String>,
        reportClass: String,
        counterOnlyClasses: List<String>,
    ): Flow<List<SimSlotRow>>

    /** True when the database has one counted message of any age. Home shows its empty state while this is false. */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM message
            WHERE isSelfTest = 0
              AND classId <> :reportClass AND (classId NOT IN (:counterOnlyClasses) OR fate = :blockedFate)
        )
        """,
    )
    fun hasMessages(
        blockedFate: String,
        reportClass: String,
        counterOnlyClasses: List<String>,
    ): Flow<Boolean>

    /** The size of "Needs attention": messages that are not reviewed and are on hold or flagged. */
    @Query(
        """
        SELECT COUNT(*) AS total,
               COALESCE(SUM(CASE WHEN isQuarantined = 1 THEN 1 ELSE 0 END), 0) AS held,
               COALESCE(SUM(CASE WHEN severity = :highSeverity THEN 1 ELSE 0 END), 0) AS high
        FROM message
        WHERE isSelfTest = 0 AND isReviewed = 0
          AND (isQuarantined = 1 OR severity IN (:flaggedSeverities))
          AND (classId NOT IN (:counterOnlyClasses) OR fate = :blockedFate)
        """,
    )
    fun attentionCounts(
        flaggedSeverities: List<String>,
        highSeverity: String,
        blockedFate: String,
        counterOnlyClasses: List<String>,
    ): Flow<AttentionCountsRow>

    /**
     * The first [limit] rows of "Needs attention", ranked: messages on hold first, then by severity, then the newest.
     * A message on hold waits for the user, so it is above a message that the phone already handled. Repeats of one
     * kind from one sender in the same minute show as the newest row only; messages on hold are never merged.
     */
    @Query(
        """
        SELECT m.*, pl.label AS consumerPackageLabel
        FROM message AS m
        LEFT JOIN package_label AS pl ON pl.packageName = m.consumerPackage
        WHERE m.isSelfTest = 0 AND m.isReviewed = 0
          AND (m.isQuarantined = 1 OR m.severity IN (:flaggedSeverities))
          AND (m.classId NOT IN (:counterOnlyClasses) OR m.fate = :blockedFate)
          AND (m.isQuarantined = 1 OR NOT EXISTS (
                SELECT 1 FROM message AS e
                WHERE e.isSelfTest = 0 AND e.isQuarantined = 0 AND e.isReviewed = 0
                  AND e.classId = m.classId AND e.direction = m.direction
                  AND COALESCE(e.originator, '') = COALESCE(m.originator, '')
                  AND e.receivedAtWall / 60000 = m.receivedAtWall / 60000
                  AND (e.receivedAtWall > m.receivedAtWall OR (e.receivedAtWall = m.receivedAtWall AND e.id > m.id))))
        ORDER BY m.isQuarantined DESC,
                 CASE WHEN m.severity = :highSeverity THEN 2 WHEN m.severity IN (:flaggedSeverities) THEN 1 ELSE 0 END DESC,
                 m.receivedAtWall DESC,
                 m.id DESC
        LIMIT :limit
        """,
    )
    fun attentionTop(
        limit: Int,
        flaggedSeverities: List<String>,
        highSeverity: String,
        blockedFate: String,
        counterOnlyClasses: List<String>,
    ): Flow<List<AttentionRow>>
}
