package dev.nightjar.app.feature.logs

import dev.nightjar.app.data.audit.AuditAction
import dev.nightjar.app.data.audit.AuditActor
import dev.nightjar.app.data.audit.AuditLog
import dev.nightjar.app.data.model.AuditEntry
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.Preset

/**
 * Fixed states of the audit list for previews and screenshot tests. Every record is synthetic: it has no message text
 * and no phone number. Pass a state to [AuditHistoryContent] with [AuditActions.None], or inside an [AuditBinding] to
 * [LogsContent] for the Audit source of Logs.
 */
internal object AuditSamples {
    /** 2026-11-05 12:00 UTC. Every record is near noon UTC, so the day groups are the same in every time zone. */
    private const val NOON = 1_793_880_000_000L
    private const val MINUTE = 60_000L
    private const val DAY = 24 * 60 * MINUTE

    private fun entry(
        id: Long,
        daysAgo: Int,
        minute: Int,
        actor: AuditActor,
        action: String,
        fields: Fields = Fields(),
    ) = AuditEntry(
        id = id,
        at = NOON - daysAgo * DAY + minute * MINUTE,
        actor = actor.name,
        action = action,
        target = fields.target,
        beforeJson = fields.before,
        afterJson = fields.after,
    )

    /** The stored target, before and after fields of a record. */
    private class Fields(
        val target: String? = null,
        val before: String? = null,
        val after: String? = null,
    )

    private fun presetJson(preset: Preset): String = "{\"preset\":\"" + preset.wire() + "\"}"

    private fun switchJson(on: Boolean): String = "{\"on\":$on}"

    private const val RULE_JSON = "{\"name\":\"Bank codes\"}"

    /** Newest first, in three days. The last-but-one record has an action that this version does not know. */
    private val entries: List<AuditEntry> =
        listOf(
            entry(
                id = 12,
                daysAgo = 0,
                minute = 40,
                actor = AuditActor.USER,
                action = AuditAction.PRESET_CHANGE.name,
                fields =
                    Fields(
                        target = Preset.RECOMMENDED.wire(),
                        before = presetJson(Preset.MONITOR),
                        after = presetJson(Preset.RECOMMENDED),
                    ),
            ),
            entry(
                id = 11,
                daysAgo = 0,
                minute = 31,
                actor = AuditActor.USER,
                action = AuditAction.CLASS_ACTION_CHANGE.name,
                fields =
                    Fields(
                        target = ClassId.SILENT.wire(),
                        before = AuditLog.scalar(Verdict.ALLOW.wire()),
                        after = AuditLog.scalar(Verdict.QUARANTINE.wire()),
                    ),
            ),
            entry(
                id = 10,
                daysAgo = 0,
                minute = 12,
                actor = AuditActor.USER,
                action = AuditAction.RULE_CREATE.name,
                fields = Fields(target = "rule:5", after = RULE_JSON),
            ),
            entry(
                id = 9,
                daysAgo = 0,
                minute = 2,
                actor = AuditActor.SYSTEM,
                action = AuditAction.SETTINGS_CHANGE.name,
                fields = Fields(target = "notify.notable", before = AuditLog.scalar(false), after = AuditLog.scalar(true)),
            ),
            entry(
                id = 8,
                daysAgo = 1,
                minute = 35,
                actor = AuditActor.USER,
                action = AuditAction.RULE_UPDATE.name,
                fields = Fields(target = "rule:5", before = switchJson(true), after = switchJson(false)),
            ),
            entry(
                id = 7,
                daysAgo = 1,
                minute = 20,
                actor = AuditActor.USER,
                action = AuditAction.KNOWN_SENDER_ADD.name,
                fields = Fields(target = "NJ-BANK"),
            ),
            entry(
                id = 6,
                daysAgo = 1,
                minute = 9,
                actor = AuditActor.USER,
                action = AuditAction.EXPORT.name,
                fields = Fields(target = "JSON", after = AuditLog.scalar(240)),
            ),
            entry(id = 5, daysAgo = 1, minute = 1, actor = AuditActor.USER, action = AuditAction.SAFE_MODE_ON.name),
            entry(id = 4, daysAgo = 2, minute = 30, actor = AuditActor.SYSTEM, action = AuditAction.SELF_TEST_RUN.name),
            entry(
                id = 3,
                daysAgo = 2,
                minute = 22,
                actor = AuditActor.USER,
                action = AuditAction.TRUST_APP_ADD.name,
                fields = Fields(target = "com.example.messages"),
            ),
            entry(id = 2, daysAgo = 2, minute = 14, actor = AuditActor.SYSTEM, action = "WIDGET_RESET"),
            entry(id = 1, daysAgo = 2, minute = 3, actor = AuditActor.USER, action = AuditAction.RULE_REORDER.name),
        )

    private fun state(records: List<AuditEntry>) =
        AuditUiState(loading = false, entries = records, actions = auditActionsIn(records))

    /** Records of three days, with every sentence form: from and to, to only, a named rule, an unknown action. */
    val ready = state(entries)

    /** The table has no record. */
    val empty = AuditUiState(loading = false)

    /** One action type is selected and has records. */
    val filtered = ready.copy(selected = AuditAction.RULE_CREATE)

    /** The selected action type is not in the loaded records. */
    val filteredEmpty = ready.copy(selected = AuditAction.DELETE_ALL)

    /** The first read runs. */
    val loading = AuditUiState()

    /** The read of the audit table did not complete. */
    val error = AuditUiState(loading = false, failed = true)

    /** The table has older records: the list ends with "Show older records". */
    val moreToLoad = ready.copy(canLoadMore = true)

    /** The window is at its largest size and the table has older records. */
    val windowLimit = ready.copy(atWindowLimit = true)

    /** One record only, so its surface has the shape of a single item. */
    val single = state(entries.take(1))
}
