package dev.nightjar.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import dev.nightjar.app.ui.components.NjAccessState
import dev.nightjar.app.ui.components.NjChartEmpty
import dev.nightjar.app.ui.components.NjChartTone
import dev.nightjar.app.ui.components.NjEmptyLine
import dev.nightjar.app.ui.components.NjErrorState
import dev.nightjar.app.ui.components.NjGroupedList
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjLoadingState
import dev.nightjar.app.ui.components.NjMetric
import dev.nightjar.app.ui.components.NjMetricTiles
import dev.nightjar.app.ui.components.NjOutcomeBar
import dev.nightjar.app.ui.components.NjOutcomeSegment
import dev.nightjar.app.ui.components.NjRowLeadGlyph
import dev.nightjar.app.ui.components.NjSeverityBadge
import dev.nightjar.app.ui.components.NjSparkline
import dev.nightjar.app.ui.components.NjVerdictKind
import dev.nightjar.app.ui.components.NjVerdictTag
import dev.nightjar.app.ui.components.NjWeekBar
import dev.nightjar.app.ui.components.NjWeekBars
import dev.nightjar.app.ui.theme.NjSpacing
import org.junit.Test

/**
 * The gallery of the shared components: the verdict marks, the state blocks, the grouped list, the charts and the stat
 * tiles. Each group is one image in every variant, true black too. All text and numbers are synthetic.
 */
class KitGalleryScreenshotTest : ScreenshotTestBase() {
    /** The header badge, the tag and the row glyph, one row for each [NjVerdictKind]. */
    @Test
    fun verdictMarks() =
        shoot("verdict_marks") {
            for (kind in NjVerdictKind.entries) {
                val label = kind.name.lowercase().replaceFirstChar { it.uppercase() }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(NjSpacing.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NjRowLeadGlyph(kind)
                    NjSeverityBadge(kind, contentDescription = label)
                    NjVerdictTag(text = label, kind = kind)
                }
            }
        }

    @Test
    fun errorState() =
        shoot("state_error") {
            NjErrorState(
                title = "The messages did not load",
                body = "NightJar could not read its database.",
                actionLabel = "Try again",
                onAction = {},
            )
            NjErrorState(title = "The export stopped")
        }

    @Test
    fun accessState() =
        shoot("state_access") {
            NjAccessState(
                title = "Notifications are off",
                body = "NightJar cannot tell you about a held message.",
                limit = "Android does not show the request again.",
                actionLabel = "Open settings",
                onAction = {},
                secondaryLabel = "Not now",
                onSecondary = {},
            )
            NjAccessState(title = "This phone has no blocking hooks", body = "NightJar records messages only.")
        }

    @Test
    fun loadingState() =
        shoot("state_loading") {
            NjLoadingState()
            NjLoadingState(rows = 1)
        }

    @Test
    fun emptyLine() =
        shoot("state_empty_line") {
            NjEmptyLine(text = "No messages on hold")
            NjEmptyLine(text = "No message has this sender, this type and this date range", icon = NjIcons.Search)
        }

    @Test
    fun groupedList() =
        shoot("grouped_list") {
            NjGroupedList(items = GROUP_ROWS, itemKey = { it.title }) { row ->
                NjListRow(title = row.title, supporting = row.supporting, trailingValue = row.value)
            }
            NjGroupedList(items = GROUP_ROWS.take(1)) { row -> NjListRow(title = row.title, onClick = {}) }
        }

    /** Only the week bars have an incident mark: one chart with marks on a screen. */
    @Test
    fun charts() =
        shoot("charts") {
            NjWeekBars(bars = WEEK, markIndices = setOf(3), onBarClick = {})
            NjOutcomeBar(
                segments =
                    listOf(
                        NjOutcomeSegment("Shown", 41, NjChartTone.NEUTRAL),
                        NjOutcomeSegment("On hold", 3, NjChartTone.STRONG),
                        NjOutcomeSegment("Blocked", 1, NjChartTone.PRIMARY),
                        NjOutcomeSegment("Not sent", 0, NjChartTone.FAINT),
                    ),
            )
            NjSparkline(values = listOf(4f, 6f, 0f, 9f, 7f, 12f, 5f), contentDescription = "Messages, 7 days, falling")
        }

    /** No data: the bars are at their minimum height, the outcome bar is an empty track, the sparkline is flat. */
    @Test
    fun chartsEmpty() =
        shoot("charts_empty") {
            NjWeekBars(bars = WEEK.map { it.copy(value = 0) })
            NjOutcomeBar(segments = emptyList())
            NjSparkline(values = listOf(0f), contentDescription = "Messages, 7 days, none")
            NjChartEmpty()
        }

    @Test
    fun metricTiles() =
        shoot("metric_tiles") {
            NjMetricTiles(
                listOf(
                    NjMetric(label = "Messages", value = "128"),
                    NjMetric(label = "On hold", value = "3", onClick = {}),
                    NjMetric(label = "Database", value = "4.2", unit = "MB"),
                ),
            )
            NjMetricTiles(
                listOf(
                    NjMetric(label = "Last self-test", value = null, note = "Not run yet"),
                    NjMetric(label = "Blocked", value = "0"),
                ),
            )
        }

    private fun shoot(
        state: String,
        content: @Composable ColumnScope.() -> Unit,
    ) = capture("Kit", state, ShotVariant.ALL) { ComponentFrame(content) }
}

private class GroupRow(
    val title: String,
    val supporting: String?,
    val value: String?,
)

private val GROUP_ROWS: List<GroupRow> =
    listOf(
        GroupRow("Module", "Active in this boot", "1.0.0"),
        GroupRow("Hooks", null, "12 of 12"),
        GroupRow("Device profile with a long name that goes to a second line", "Not tested on this build", null),
    )

private val WEEK: List<NjWeekBar> =
    listOf("Mon" to 4, "Tue" to 6, "Wed" to 0, "Thu" to 9, "Fri" to 7, "Sat" to 12, "Sun" to 5)
        .map { (day, count) -> NjWeekBar(day, count) }
