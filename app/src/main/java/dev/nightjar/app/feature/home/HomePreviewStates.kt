package dev.nightjar.app.feature.home

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.data.model.MessageListItem
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import dev.nightjar.contract.Verdict
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Fixed fake states of Home, one for each state of the screen. Nothing reads a clock, a database or the device, so a
 * preview or a screenshot test of a state always draws the same pixels. All senders and titles are synthetic.
 */
internal object HomePreviewStates {
    /** The last day of every fake range. */
    val TODAY: LocalDate = LocalDate.of(2026, 3, 14)

    private fun dayStart(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    // Hidden messages are rare: most days of the fake range have none.
    private val shownPattern = listOf(0, 2, 0, 0, 3, 0, 7, 0, 0, 1)
    private val heldPattern = listOf(0, 0, 0, 0, 1, 0, 1, 0, 0, 0)
    private val blockedPattern = listOf(0, 0, 0, 0, 0, 0, 1, 0, 0, 0)

    private val simOneDays = listOf(0, 2, 0, 0, 1, 0, 0, 0, 0, 3, 0, 0, 0, 1, 0, 0, 0, 0, 5, 0, 0, 2, 0, 0, 0, 1, 0, 9)
    private val simTwoDays = listOf(0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 3, 0, 0, 0)

    /** Four weeks of two SIMs: SIM 1 has a message today and one day with a flagged message, SIM 2 is quiet for 3 days. */
    val simActivity: List<SimActivity> =
        listOf(
            SimActivity(
                slot = 0,
                days =
                    simOneDays.mapIndexed { index, n ->
                        when (index) {
                            simOneDays.lastIndex -> OutcomeCounts(total = n, held = 1, blocked = 1, flagged = 2)
                            FLAGGED_DAY -> OutcomeCounts(total = n, flagged = 1)
                            else -> OutcomeCounts(total = n)
                        }
                    },
                lastWall = dayStart(TODAY) + 11 * 3_600_000L + 5 * 60_000L,
            ),
            SimActivity(
                slot = 1,
                days = simTwoDays.map { OutcomeCounts(total = it) },
                lastWall =
                    dayStart(TODAY.minusDays(3)) + 3 * 3_600_000L,
            ),
        )

    private const val FLAGGED_DAY = 18

    /** Chart data for [range] with a fixed pattern, or all zero when [empty]. */
    fun stats(
        range: HomeRange,
        empty: Boolean = false,
    ): HomeStats {
        val days =
            (range.days - 1 downTo 0).mapIndexed { index, back ->
                val date = TODAY.minusDays(back.toLong())
                val held = if (empty) 0 else heldPattern[index % heldPattern.size]
                val blocked = if (empty) 0 else blockedPattern[index % blockedPattern.size]
                val shown = if (empty) 0 else shownPattern[index % shownPattern.size]
                OutcomeDay(
                    date = date,
                    counts = OutcomeCounts(total = shown + held + blocked, held = held, blocked = blocked, flagged = held + blocked),
                    filter = FilterSpec(fromWall = dayStart(date), toWall = dayStart(date.plusDays(1)), showDeliveryReports = false),
                )
            }
        val totals = days.fold(OutcomeCounts.ZERO) { sum, day -> sum + day.counts }
        val classes =
            if (empty) {
                emptyList()
            } else {
                listOf(
                    ClassOutcome(ClassId.SILENT, OutcomeCounts(total = totals.total / 2, held = totals.held)),
                    ClassOutcome(ClassId.MWI, OutcomeCounts(total = totals.total / 4)),
                    ClassOutcome(ClassId.WAP_UNREADABLE, OutcomeCounts(total = totals.blocked, blocked = totals.blocked)),
                    ClassOutcome(ClassId.FLASH, OutcomeCounts(total = 3)),
                    ClassOutcome(ClassId.WAP_SISL, OutcomeCounts(total = 2)),
                    ClassOutcome(ClassId.CB, OutcomeCounts(total = 1)),
                    ClassOutcome(ClassId.VVM, OutcomeCounts(total = 1)),
                )
            }
        val sims =
            if (empty) {
                emptyList()
            } else {
                listOf(
                    SimOutcome(0, OutcomeCounts(total = totals.total * 2 / 3, held = totals.held, blocked = totals.blocked / 2)),
                    SimOutcome(
                        1,
                        OutcomeCounts(total = totals.total - totals.total * 2 / 3, blocked = totals.blocked - totals.blocked / 2),
                    ),
                )
            }
        return HomeStats(
            range = range,
            days = days,
            totals = totals,
            classes = classes,
            sims = sims,
            fromWall = dayStart(days.first().date),
            toWall = dayStart(TODAY.plusDays(1)),
        )
    }

    private val classTitles =
        listOf(
            TypeRow(ClassId.SILENT, "Silent SMS (Type 0)", 0),
            TypeRow(ClassId.MWI, "Voicemail indicator", 0),
            TypeRow(ClassId.WAP_UNREADABLE, "Malformed WAP push", 0),
            TypeRow(ClassId.FLASH, "Flash SMS", 0),
            TypeRow(ClassId.WAP_SISL, "WAP service message", 0),
            TypeRow(ClassId.CB, "Cell broadcast", 0),
            TypeRow(ClassId.VVM, "Visual voicemail", 0),
        )

    private fun row(
        id: Long,
        classId: ClassId,
        title: String,
        severity: Severity,
        held: Boolean,
        fate: Fate,
        slot: Int,
    ): MessageListItem =
        MessageListItem(
            id = id,
            eventId = "e$id",
            receivedAtWall = dayStart(TODAY) + id * 3_600_000L,
            classId = classId,
            severity = severity,
            title = title,
            originator = "+10000004821",
            textPreview = "",
            fate = fate,
            verdict = Verdict.ALLOW,
            isQuarantined = held,
            isReviewed = false,
            isStarred = false,
            direction = Direction.IN,
            subId = slot + 1,
            slot = slot,
            partsHave = 1,
            partsTotal = 1,
            consumerPackage = null,
            consumerPackageLabel = null,
            isReplay = false,
        )

    /** Ranked as the query ranks: the held row first, then High, then Suspicious. */
    val attention: AttentionSummary =
        AttentionSummary(
            rows =
                listOf(
                    row(1, ClassId.ME_DEPERSO, "Phone unlock message (de-personalization)", Severity.HIGH, true, Fate.QUARANTINED, 0),
                    row(2, ClassId.WAP_UNREADABLE, "Malformed WAP push: WSP header length is wrong", Severity.HIGH, false, Fate.BLOCKED, 1),
                    row(3, ClassId.SILENT, "Silent SMS (Type 0)", Severity.SUSPICIOUS, false, Fate.SHOWN, 0),
                ),
            total = 5,
            held = 1,
            high = 2,
        )

    private fun hero(status: HomeStatus): Pair<String, String> =
        when (status) {
            HomeStatus.PROTECTED -> "Protected" to ""
            HomeStatus.BLOCKING_PAUSED -> "Blocking paused" to ""
            HomeStatus.MONITOR_ONLY -> "Blocking off" to "NightJar records messages but does not block or hold them."
            HomeStatus.NOT_ACTIVE -> "Not active" to "The module does not run. Turn it on in Vector or LSPosed."
            HomeStatus.SAFE_MODE -> "Safe mode is on" to "NightJar does not block messages."
            HomeStatus.UNSUPPORTED -> "Not supported" to "NightJar cannot read messages on this phone."
        }

    /** Ready: data for [range], with or without rows that need attention. */
    fun ready(
        status: HomeStatus = HomeStatus.PROTECTED,
        range: HomeRange = HomeRange.DAYS_7,
        withAttention: Boolean = true,
        firewallAvailable: Boolean = true,
    ): HomeUiState {
        val (title, body) = hero(status)
        val stats = stats(range)
        return HomeUiState(
            loading = false,
            heroTitle = title,
            heroBody = body,
            status = status,
            week = stats.totals.toWeekCounts(),
            days = stats.days.map { DayBar(it.date.toString(), it.counts.total, it.filter) },
            byType = classTitles,
            safeModeOn = status == HomeStatus.SAFE_MODE || status == HomeStatus.BLOCKING_PAUSED,
            simSlots = listOf(0, 1),
            firewallAvailable = firewallAvailable,
            failedHook = if (status == HomeStatus.UNSUPPORTED) "InboundSmsHandler.dispatchPdus" else null,
            range = range,
            stats = stats,
            attention = if (withAttention) attention else AttentionSummary(),
            simActivity = simActivity,
        )
    }

    /** The first frame: no protection report and no counts. */
    val starting: HomeUiState = HomeUiState(statusPending = true, attention = AttentionSummary())

    /** The status is in, the counts are not. No SIM days either: their tag would need the date of the range. */
    val loading: HomeUiState =
        ready(
            withAttention = false,
        ).copy(loading = true, stats = null, days = emptyList(), simActivity = emptyList())

    /** A new install with a live module: no message stored. */
    val emptyLive: HomeUiState =
        ready(
            withAttention = false,
        ).copy(hasMessages = false, stats = stats(HomeRange.DAYS_7, empty = true), simActivity = emptyList())

    /** A new install where the module is not active: the header has the fix button. */
    val emptyNotActive: HomeUiState =
        ready(status = HomeStatus.NOT_ACTIVE, withAttention = false)
            .copy(hasMessages = false, stats = stats(HomeRange.DAYS_7, empty = true), simActivity = emptyList())

    /** Messages are stored, but none is in the range. */
    val rangeEmpty: HomeUiState =
        ready(
            withAttention = false,
        ).copy(stats = stats(HomeRange.DAYS_7, empty = true), simActivity = emptyList())

    /** The message database gave an error. */
    val error: HomeUiState = ready(withAttention = false).copy(loadError = true, stats = null)

    /** The module is not active, with messages from before. */
    val notActive: HomeUiState = ready(status = HomeStatus.NOT_ACTIVE)

    /** The blocking hooks are absent on this phone: neutral, never a fault. */
    val blockingAbsent: HomeUiState = ready(firewallAvailable = false, withAttention = false)
}

/** Home with a fixed [state] and no behaviour: the entry point for previews and screenshot tests. */
@Composable
internal fun HomeStateContent(state: HomeUiState) {
    val rows = state.attention?.rows.orEmpty()
    HomeContent(
        state = state,
        attentionCount = rows.size,
        attentionAt = { rows.getOrNull(it) },
        snackbar = remember { SnackbarHostState() },
        onRefresh = {},
        onOpenHealth = {},
        onRunSelfTest = {},
        onSeeAll = {},
        onOpenMessage = {},
        onOpenFilter = {},
        onRelease = {},
        onBlockSimilar = {},
        onSetSafeMode = {},
        onHelp = {},
    )
}

@Composable
private fun StatePreview(
    state: HomeUiState,
    theme: ThemeMode = ThemeMode.DARK,
) {
    PreviewTheme(themeMode = theme) { HomeStateContent(state) }
}

@Preview(name = "Home ready 7 days dark", heightDp = 1700)
@Composable
private fun HomeReadyDarkPreview() = StatePreview(HomePreviewStates.ready())

@Preview(name = "Home ready 7 days light", heightDp = 1700)
@Composable
private fun HomeReadyLightPreview() = StatePreview(HomePreviewStates.ready(), ThemeMode.LIGHT)

@Preview(name = "Home ready 30 days", heightDp = 1700)
@Composable
private fun HomeReady30Preview() = StatePreview(HomePreviewStates.ready(range = HomeRange.DAYS_30))

@Preview(name = "Home ready font 200%", heightDp = 2600, fontScale = 2f)
@Composable
private fun HomeReadyLargeFontPreview() = StatePreview(HomePreviewStates.ready())

@Preview(name = "Home ready RTL", heightDp = 1700, locale = "ar")
@Composable
private fun HomeReadyRtlPreview() = StatePreview(HomePreviewStates.ready())

@Preview(name = "Home no attention", heightDp = 1400)
@Composable
private fun HomeCalmPreview() = StatePreview(HomePreviewStates.ready(withAttention = false))

@Preview(name = "Home starting", heightDp = 800)
@Composable
private fun HomeStartingPreview() = StatePreview(HomePreviewStates.starting)

@Preview(name = "Home loading", heightDp = 800)
@Composable
private fun HomeLoadingPreview() = StatePreview(HomePreviewStates.loading)

@Preview(name = "Home empty, module live", heightDp = 800)
@Composable
private fun HomeEmptyLivePreview() = StatePreview(HomePreviewStates.emptyLive)

@Preview(name = "Home empty, module not active", heightDp = 900)
@Composable
private fun HomeEmptyNotActivePreview() = StatePreview(HomePreviewStates.emptyNotActive)

@Preview(name = "Home range empty", heightDp = 800)
@Composable
private fun HomeRangeEmptyPreview() = StatePreview(HomePreviewStates.rangeEmpty)

@Preview(name = "Home error", heightDp = 800)
@Composable
private fun HomeErrorPreview() = StatePreview(HomePreviewStates.error)

@Preview(name = "Home module not active", heightDp = 1700)
@Composable
private fun HomeNotActivePreview() = StatePreview(HomePreviewStates.notActive)

@Preview(name = "Home blocking absent on this phone", heightDp = 1400)
@Composable
private fun HomeBlockingAbsentPreview() = StatePreview(HomePreviewStates.blockingAbsent)
