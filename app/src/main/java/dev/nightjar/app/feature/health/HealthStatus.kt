package dev.nightjar.app.feature.health

import kotlinx.coroutines.CancellationException

/** What the status card at the top of Protection status shows. */
enum class HealthStatusKind {
    /** No protection report yet. The card says "Starting" and shows no fault. */
    STARTING,

    /** A protection report is there. The card shows its title and line. */
    REPORT,

    /** No report, and the last read failed. The read error card speaks; a status card would have nothing to say. */
    NONE,
}

/**
 * The status card. [openChecks] counts only checks with a result that is not OK. [checksKnown] is true when every check
 * has a result; only then the card can say that all checks are OK.
 */
data class HealthStatus(
    val kind: HealthStatusKind,
    val openChecks: Int = 0,
    val checksKnown: Boolean = false,
)

/**
 * Pure decisions of the status card, kept out of the screen so they can be tested without Android.
 *
 * The status starts neutral: the card shows a fault only when a report or a check proves it. Before the first report
 * the card says "Starting". While the first read runs, the checks have no result, so the card does not count them.
 */
object HealthStatusLogic {
    fun of(
        state: HealthUiState,
        checks: List<HealthCheck>,
    ): HealthStatus =
        when {
            state.report == null && state.refreshFailed -> {
                HealthStatus(HealthStatusKind.NONE)
            }

            state.report == null -> {
                HealthStatus(HealthStatusKind.STARTING)
            }

            state.loading -> {
                HealthStatus(HealthStatusKind.REPORT)
            }

            else -> {
                HealthStatus(
                    kind = HealthStatusKind.REPORT,
                    openChecks = HealthChecklist.issueCount(checks),
                    checksKnown = checks.none { it.state == HealthCheckState.UNKNOWN },
                )
            }
        }

    /**
     * True when one of the [reads] of a refresh stopped with an error. A cancelled read is not a fault: a new refresh
     * replaced it.
     */
    fun refreshFailed(reads: List<Result<*>>): Boolean =
        reads.any { read ->
            val error = read.exceptionOrNull()
            error != null && error !is CancellationException
        }
}
