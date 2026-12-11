package dev.nightjar.app.feature.logs

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.data.audit.AuditAction
import dev.nightjar.app.feature.rules.ToolScreen
import dev.nightjar.app.feature.rules.toolCard
import dev.nightjar.app.feature.settings.UiFormat
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjErrorState
import dev.nightjar.app.ui.components.NjFilterChips
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLoadingState
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjSectionLabel
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.components.njGroupedItem
import dev.nightjar.app.ui.nav.NavActions
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.PreviewTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Audit history: each change to rules, settings and data as one sentence, in groups of one day. */
@Composable
fun AuditHistoryScreen(actions: NavActions) {
    val audit = auditBinding()
    AuditHistoryContent(state = audit.state, actions = audit.actions, onBack = { actions.back() })
}

/** The Audit history screen for a fixed [state]. Screenshot tests call it with the states of [AuditSamples]. */
@Composable
internal fun AuditHistoryContent(
    state: AuditUiState,
    actions: AuditActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ToolScreen(title = stringResource(R.string.audit_title), onBack = onBack, modifier = modifier) {
        auditItems(state = state, actions = actions, firstIndex = 1)
    }
}

/**
 * The audit list as list items: an error, loading or empty state, or the action filter chips and then the records in
 * groups of one day. [firstIndex] is the stagger index of the first item.
 */
internal fun LazyListScope.auditItems(
    state: AuditUiState,
    actions: AuditActions,
    firstIndex: Int,
) {
    when {
        state.failed -> {
            item(key = "audit-error", contentType = "state") {
                NjErrorState(
                    title = stringResource(R.string.audit_error_title),
                    body = stringResource(R.string.audit_error_body),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = actions::onRetry,
                    modifier = Modifier.toolCard().njEnter(firstIndex),
                )
            }
        }

        state.loading -> {
            item(key = "audit-loading", contentType = "state") {
                NjLoadingState(modifier = Modifier.toolCard(), rows = LOADING_ROWS)
            }
        }

        state.entries.isEmpty() -> {
            item(key = "audit-empty", contentType = "state") {
                NjEmptyState(
                    title = stringResource(R.string.audit_title),
                    body = stringResource(R.string.audit_empty) + " " + stringResource(R.string.audit_empty_hint),
                    modifier = Modifier.njEnter(firstIndex),
                )
            }
        }

        else -> {
            auditRecords(state = state, actions = actions, firstIndex = firstIndex)
        }
    }
}

/** The filter chips, the day groups (or the empty state of the filter) and the end of the list. */
private fun LazyListScope.auditRecords(
    state: AuditUiState,
    actions: AuditActions,
    firstIndex: Int,
) {
    item(key = "audit-filter", contentType = "chips") {
        val options =
            listOf(NjOption<AuditAction?>(null, stringResource(R.string.audit_filter_all))) +
                state.actions.map { NjOption<AuditAction?>(it, stringResource(auditActionLabel(it))) }
        NjFilterChips(
            options = options,
            selected = setOf(state.selected),
            onToggle = actions::onSelect,
            modifier = Modifier.toolCard().njEnter(firstIndex),
        )
    }
    val days = state.days
    if (days.isEmpty()) {
        // The selected action type is not in the loaded records (the list changed after the selection).
        item(key = "audit-filter-empty", contentType = "state") {
            NjEmptyState(
                title = state.selected?.let { stringResource(auditActionLabel(it)) } ?: stringResource(R.string.audit_title),
                body = stringResource(R.string.audit_filter_empty),
                icon = NjIcons.Search,
                actionLabel = stringResource(R.string.audit_show_all),
                onAction = { actions.onSelect(null) },
                modifier = Modifier.njEnter(firstIndex + 1),
            )
        }
    }
    days.forEach { day ->
        item(key = "audit-day-" + day.epochDay, contentType = "audit-day") {
            NjSectionLabel(
                title = UiFormat.date(day.at),
                aside = pluralStringResource(R.plurals.audit_day_records, day.items.size, day.items.size),
                modifier = Modifier.padding(start = NjSpacing.m, end = NjSpacing.m, top = NjSpacing.screenGap),
            )
        }
        // The record id is the key, so a new record at the top does not recompose the rows on the screen.
        items(count = day.items.size, key = { day.items[it].id }, contentType = { "audit-row" }) { index ->
            AuditItemRow(
                item = day.items[index],
                modifier =
                    Modifier
                        .padding(
                            start = NjSpacing.m,
                            end = NjSpacing.m,
                            top = if (index == 0) NjSpacing.s else NjSpacing.groupGap,
                        ).njGroupedItem(index, day.items.size),
            )
        }
    }
    when {
        state.canLoadMore -> {
            item(key = "audit-more", contentType = "audit-end") {
                Box(Modifier.fillMaxWidth().padding(top = NjSpacing.m), contentAlignment = Alignment.Center) {
                    NjTonalButton(text = stringResource(R.string.audit_more), onClick = actions::onLoadMore)
                }
            }
        }

        state.atWindowLimit -> {
            item(key = "audit-limit", contentType = "audit-end") {
                Text(
                    text = stringResource(R.string.audit_window_limit, state.entries.size),
                    style = NjType.sub,
                    color = NjTheme.roles.tx3,
                    modifier = Modifier.padding(start = NjSpacing.m + NjSpacing.xs, end = NjSpacing.m, top = NjSpacing.m),
                )
            }
        }
    }
}

/** One record on its own surface: the sentence, and the time of day at the end. TalkBack reads both as one item. */
@Composable
private fun AuditItemRow(
    item: AuditItem,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    val time = remember(item.at) { auditTime(item.at) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = AuditRowMinHeight)
                .padding(horizontal = AuditRowPaddingHorizontal, vertical = AuditRowPaddingVertical)
                .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = auditSentenceText(item.sentence),
            style = NjType.body,
            color = roles.tx,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(NjSpacing.sm))
        Text(text = time, style = NjType.sub, color = roles.mu)
    }
}

/**
 * The text of [sentence]: its template with the arguments in order.
 *
 * The string resource functions only accept varargs, and a sentence has a small, fixed number of arguments.
 */
@Suppress("SpreadOperator")
@Composable
private fun auditSentenceText(sentence: AuditSentence): String {
    val args =
        sentence.args
            .map { arg ->
                when (arg) {
                    is AuditArg.Res -> stringResource(arg.id)
                    is AuditArg.Text -> arg.value
                    is AuditArg.Format -> stringResource(arg.id, arg.value)
                }
            }.toTypedArray()
    val quantity = sentence.quantity
    return if (quantity != null) {
        pluralStringResource(sentence.template, quantity, *args)
    } else {
        stringResource(sentence.template, *args)
    }
}

/** The time of day of a record, on the 24-hour clock, in the zone of the phone. */
private fun auditTime(atMillis: Long): String =
    DateTimeFormatter
        .ofPattern("HH:mm", Locale.getDefault())
        .format(Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault()))

private const val LOADING_ROWS = 4
private val AuditRowMinHeight = 52.dp
private val AuditRowPaddingHorizontal = 14.dp
private val AuditRowPaddingVertical = 10.dp

// One branch per AuditAction, so a new action cannot ship without a label. A lookup table would lose that check.
@Suppress("CyclomaticComplexMethod")
@StringRes
internal fun auditActionLabel(action: AuditAction): Int =
    when (action) {
        AuditAction.RULE_CREATE -> R.string.audit_action_rule_create
        AuditAction.RULE_UPDATE -> R.string.audit_action_rule_update
        AuditAction.RULE_DELETE -> R.string.audit_action_rule_delete
        AuditAction.RULE_REORDER -> R.string.audit_action_rule_reorder
        AuditAction.PRESET_CHANGE -> R.string.audit_action_preset_change
        AuditAction.CLASS_ACTION_CHANGE -> R.string.audit_action_class_action_change
        AuditAction.SAFE_MODE_ON -> R.string.audit_action_safe_mode_on
        AuditAction.SAFE_MODE_OFF -> R.string.audit_action_safe_mode_off
        AuditAction.RELEASE -> R.string.audit_action_release
        AuditAction.BLOCK_HELD -> R.string.audit_action_block_held
        AuditAction.DELETE_MESSAGES -> R.string.audit_action_delete_messages
        AuditAction.DELETE_ALL -> R.string.audit_action_delete_all
        AuditAction.EXPORT -> R.string.audit_action_export
        AuditAction.MODULE_INSTALL -> R.string.audit_action_module_install
        AuditAction.MODULE_UPDATE -> R.string.audit_action_module_update
        AuditAction.MODULE_REMOVE -> R.string.audit_action_module_remove
        AuditAction.FIREWALL_ENABLE -> R.string.audit_action_firewall_enable
        AuditAction.FIREWALL_DISABLE -> R.string.audit_action_firewall_disable
        AuditAction.OUTGOING_BLOCK -> R.string.audit_action_outgoing_block
        AuditAction.OUTGOING_UNBLOCK -> R.string.audit_action_outgoing_unblock
        AuditAction.KNOWN_SENDER_ADD -> R.string.audit_action_known_sender_add
        AuditAction.KNOWN_SENDER_REMOVE -> R.string.audit_action_known_sender_remove
        AuditAction.TRUST_APP_ADD -> R.string.audit_action_trust_app_add
        AuditAction.TRUST_APP_REMOVE -> R.string.audit_action_trust_app_remove
        AuditAction.SETTINGS_CHANGE -> R.string.audit_action_settings_change
        AuditAction.SELF_TEST_RUN -> R.string.audit_action_self_test_run
        AuditAction.PHONE_RESTART -> R.string.audit_action_phone_restart
    }

// ------------------------------------------------------------------ previews

@Preview(name = "Audit dark", widthDp = 400, heightDp = 640)
@Composable
private fun AuditDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        AuditHistoryContent(state = AuditSamples.ready, actions = AuditActions.None, onBack = {})
    }
}

@Preview(name = "Audit light", widthDp = 400, heightDp = 640)
@Composable
private fun AuditLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) {
        AuditHistoryContent(state = AuditSamples.ready, actions = AuditActions.None, onBack = {})
    }
}

@Preview(name = "Audit empty dark", widthDp = 400, heightDp = 640)
@Composable
private fun AuditEmptyDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        AuditHistoryContent(state = AuditSamples.empty, actions = AuditActions.None, onBack = {})
    }
}
