package dev.nightjar.app.feature.health

import dev.nightjar.app.data.maintenance.RetentionReport
import dev.nightjar.app.data.model.HookStatus
import dev.nightjar.contract.HookState

/** Live/total hook counts for the Health summary (02). */
data class HookCounts(
    val live: Int,
    val total: Int,
    /** Hooks for a function that this device does not have. Not a fault. */
    val notApplicable: Int = 0,
    /** Hooks that did not attach: the target was not found or the hook threw. */
    val failed: Int = 0,
    /** Hooks that the module reports as disabled. */
    val off: Int = 0,
) {
    val allLive: Boolean get() = total > 0 && live == total

    /** True when no hook is failed or off: each hook is live or not applicable on this device. */
    val healthy: Boolean get() = total > 0 && live + notApplicable == total
}

fun hookCounts(hooks: List<HookStatus>): HookCounts =
    HookCounts(
        live = hooks.count { it.state == HookState.LIVE },
        total = hooks.size,
        notApplicable = hooks.count { it.state == HookState.NOT_APPLICABLE },
        failed = hooks.count { it.state == HookState.FAILED || it.state == HookState.NOT_FOUND },
        off = hooks.count { it.state == HookState.DISABLED },
    )

/** The short build label of the Health screen: the fingerprint's first three fields. */
fun shortFingerprint(full: String?): String {
    if (full.isNullOrBlank()) return ""
    return full.split('/').take(3).joinToString("/")
}

/** The database row is shown only above the retention report's limit. */
fun shouldShowDatabaseRow(bytes: Long): Boolean = bytes > RetentionReport.SIZE_LIMIT_BYTES
