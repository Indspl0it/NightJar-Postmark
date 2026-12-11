package dev.nightjar.app.feature.rules

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.components.NjCaption
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjChoiceRow
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjSegmented
import dev.nightjar.app.ui.components.NjSwitchRow
import dev.nightjar.app.ui.components.NjTextField
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.nav.NavActions
import dev.nightjar.app.ui.nav.Route
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.StringMatch

/**
 * Rule editor.
 *
 * The rule in one plain sentence, then four sections (Conditions, Action, Name and status, Preview) above a sticky Save
 * bar. Each section is a grouped list. A problem is shown next to the field it belongs to, and the Save bar says why
 * Save is off. Back with changes asks before it drops them.
 */
@Composable
fun RuleEditorScreen(
    route: Route.RuleEditor,
    actions: NavActions,
) {
    val viewModel: RuleEditorViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val maskNumbers by viewModel.maskNumbers.collectAsStateWithLifecycle()
    val display = NumberDisplay.forSetting(maskNumbers)
    val snackbar = remember { SnackbarHostState() }
    val tooLarge = stringResource(R.string.rule_edit_error_too_large)
    val saveFailed = stringResource(R.string.rule_edit_save_failed)
    val loadFailed = stringResource(R.string.rule_edit_load_failed)
    val currentActions by rememberUpdatedState(actions)
    val editorActions = remember(viewModel) { ViewModelEditorActions(viewModel) }

    LaunchedEffect(route) { viewModel.initialise(route.ruleId, route.messageId) }
    LaunchedEffect(state.closed) { if (state.closed) currentActions.back() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                RuleEditorEvent.Saved -> {
                    RuleSaveSignal.post()
                    currentActions.back()
                }

                RuleEditorEvent.TooLarge -> {
                    showLatestSnackbar(snackbar, tooLarge)
                }

                RuleEditorEvent.Failed -> {
                    showLatestSnackbar(snackbar, saveFailed)
                }

                RuleEditorEvent.LoadFailed -> {
                    showLatestSnackbar(snackbar, loadFailed)
                }
            }
        }
    }

    BackHandler(enabled = state.dirty && !state.closed) { viewModel.requestClose() }

    if (!state.loading && !state.notFound) {
        val suggestion = editorSuggestedName(state.draft, display)
        LaunchedEffect(suggestion) { if (suggestion.isNotEmpty()) viewModel.applySuggestedName(suggestion) }
    }

    RuleEditorContent(state = state, display = display, snackbar = snackbar, actions = editorActions)
}

/**
 * What the user can do in the editor. One type instead of one lambda for each action: the form has many fields, and its
 * list sections are plain functions. Each function does nothing by default, for previews and screenshot tests.
 */
internal interface RuleEditorActions {
    /** Back from the bar or from the "not found" state. With changes, the ViewModel asks before it closes. */
    fun back() = Unit

    fun save() = Unit

    fun toggleClass(classId: ClassId) = Unit

    fun setFromEnabled(enabled: Boolean) = Unit

    fun setFromOp(op: StringMatch.Op) = Unit

    fun setFromValue(value: String) = Unit

    fun setSlot(slot: Int?) = Unit

    fun setAction(action: Verdict) = Unit

    fun setEnabled(enabled: Boolean) = Unit

    fun setName(name: String) = Unit

    fun addCondition(kind: ConditionKind) = Unit

    fun updateCondition(condition: DraftCondition) = Unit

    fun removeCondition(condition: DraftCondition) = Unit

    fun setPreviewHex(hex: String) = Unit

    /** Opens the explanation of the limit that stops a block or hold of all normal messages. */
    fun explainBlockLimit() = Unit

    fun dismissBlockLimit() = Unit

    fun confirmDiscard() = Unit

    fun dismissDiscard() = Unit
}

/** The editor actions of the running screen: each one goes to the ViewModel. */
private class ViewModelEditorActions(
    private val viewModel: RuleEditorViewModel,
) : RuleEditorActions {
    override fun back() = viewModel.requestClose()

    override fun save() = viewModel.save()

    override fun toggleClass(classId: ClassId) = viewModel.toggleClass(classId)

    override fun setFromEnabled(enabled: Boolean) = viewModel.setFromEnabled(enabled)

    override fun setFromOp(op: StringMatch.Op) = viewModel.setFromOp(op)

    override fun setFromValue(value: String) = viewModel.setFromValue(value)

    override fun setSlot(slot: Int?) = viewModel.setSlot(slot)

    override fun setAction(action: Verdict) = viewModel.setAction(action)

    override fun setEnabled(enabled: Boolean) = viewModel.setEnabled(enabled)

    override fun setName(name: String) = viewModel.setName(name)

    override fun addCondition(kind: ConditionKind) = viewModel.addCondition(kind)

    override fun updateCondition(condition: DraftCondition) = viewModel.updateCondition(condition)

    override fun removeCondition(condition: DraftCondition) = viewModel.removeCondition(condition)

    override fun setPreviewHex(hex: String) = viewModel.setPreviewHex(hex)

    override fun explainBlockLimit() = viewModel.explainG05()

    override fun dismissBlockLimit() = viewModel.dismissG05()

    override fun confirmDiscard() = viewModel.confirmDiscard()

    override fun dismissDiscard() = viewModel.dismissDiscard()
}

/**
 * The editor without its ViewModel: the loading state, the "not found" state or the form, and the two dialogs. [display]
 * is how a sender is shown (`privacy.maskNumbers`).
 */
@Composable
internal fun RuleEditorContent(
    state: RuleEditorUiState,
    display: NumberDisplay,
    snackbar: SnackbarHostState,
    actions: RuleEditorActions,
) {
    val editing = !state.loading && !state.notFound
    val title =
        when {
            state.notFound -> R.string.screen_s08
            state.isNew -> R.string.rule_edit_title_new
            else -> R.string.rule_edit_title_edit
        }
    ToolScreen(
        title = stringResource(title),
        onBack = actions::back,
        snackbar = snackbar,
        bottomBar =
            if (editing) {
                { EditorSaveBar(block = state.saveBlock, issueCount = state.issueCount, onSave = actions::save) }
            } else {
                null
            },
    ) {
        when {
            state.loading -> {
                toolLoading(4)
            }

            state.notFound -> {
                item(key = "not-found", contentType = "state") {
                    NjEmptyState(
                        title = stringResource(R.string.rule_edit_not_found_title),
                        body = stringResource(R.string.rule_edit_not_found),
                        icon = NjIcons.Search,
                        actionLabel = stringResource(R.string.action_back),
                        onAction = actions::back,
                        modifier = Modifier.njEnter(1),
                    )
                }
            }

            else -> {
                item(key = "summary", contentType = "summary") {
                    EditorSummary(state.draft, display, Modifier.toolCard().njEnter(1))
                }
                conditionItems(state, actions)
                actionItems(state, actions)
                nameItems(state, actions)
                previewItems(state, display, actions)
            }
        }
    }

    if (state.showDiscardDialog) {
        NjDialog(
            title = stringResource(R.string.dlg_17_title),
            text = stringResource(R.string.dlg_17_body),
            confirmText = stringResource(R.string.dlg_17_confirm),
            dismissText = stringResource(R.string.dlg_17_cancel),
            onConfirm = actions::confirmDiscard,
            onDismiss = actions::dismissDiscard,
            destructive = true,
        )
    }
    if (state.showG05Dialog) {
        NjDialog(
            title = stringResource(R.string.dlg_07_title),
            text = stringResource(R.string.dlg_07_body),
            confirmText = stringResource(R.string.dlg_07_confirm),
            dismissText = null,
            onConfirm = actions::dismissBlockLimit,
            onDismiss = actions::dismissBlockLimit,
        )
    }
}

/** One item of a grouped list of the form. [key] is its list key, so an added condition keeps its text field. */
private class EditorRow(
    val key: String,
    val content: @Composable ColumnScope.() -> Unit,
)

/** [rows] as one grouped list. Each row is its own list item. [enter] is the stagger index of the first row. */
private fun LazyListScope.editorGroup(
    rows: List<EditorRow>,
    enter: Int,
) {
    itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, _ -> "row" }) { index, row ->
        EditorGroupItem(index = index, count = rows.size, modifier = Modifier.njEnter(enter + index), content = row.content)
    }
}

/** The padding and the spacing inside a group item that holds a label, a control and its problems. */
@Composable
private fun EditorRowBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.padding(NjSpacing.m),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
        content = content,
    )
}

// ------------------------------------------------------------------ conditions

/** The Conditions section: type, sender and SIM, the read-only subtypes, each added condition, and the row that adds one. */
private fun LazyListScope.conditionItems(
    state: RuleEditorUiState,
    actions: RuleEditorActions,
) {
    item(key = "conditions-header", contentType = "header") {
        ToolSection(stringResource(R.string.rule_edit_conditions), Modifier.njEnter(2))
    }
    val rows = ArrayList<EditorRow>(10)
    rows += baseConditionRows(state, actions)
    rows += valueConditionRows(state, actions)
    rows += choiceConditionRows(state, actions)
    editorGroup(rows, enter = 3)
}

/** The conditions that every rule shows: type, sender, SIM, and the subtypes of a preset rule. */
private fun baseConditionRows(
    state: RuleEditorUiState,
    actions: RuleEditorActions,
): List<EditorRow> {
    val draft = state.draft
    val rows = ArrayList<EditorRow>(4)
    rows +=
        EditorRow("when-type") {
            EditorRowBody {
                EditorFieldLabel(stringResource(R.string.rule_edit_type), stringResource(R.string.rule_edit_type_hint))
                EditorChips(
                    options = ruleEditorClasses.map { NjOption(it, stringResource(classLabelRes(it))) },
                    selected = draft.classes,
                    onToggle = actions::toggleClass,
                )
                EditorIssueLines(state.issuesFor(DraftField.CLASSES))
            }
        }
    rows +=
        EditorRow("when-from") {
            NjSwitchRow(
                title = stringResource(R.string.rule_edit_from),
                supporting = stringResource(R.string.rule_edit_from_hint),
                checked = draft.fromEnabled,
                onCheckedChange = actions::setFromEnabled,
            )
            if (draft.fromEnabled) {
                Column(
                    modifier = Modifier.padding(start = NjSpacing.m, end = NjSpacing.m, bottom = NjSpacing.m),
                    verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
                ) {
                    EditorOpChips(draft.fromOp, actions::setFromOp)
                    val error = editorIssueText(state.issuesFor(DraftField.FROM))
                    NjTextField(
                        value = draft.fromValue,
                        onValueChange = actions::setFromValue,
                        label = stringResource(R.string.rule_edit_value),
                        supporting = error,
                        isError = error != null,
                    )
                }
            }
        }
    rows +=
        EditorRow("when-sim") {
            EditorRowBody {
                EditorFieldLabel(stringResource(R.string.rule_edit_sim))
                NjSegmented(
                    options =
                        listOf(
                            NjOption<Int?>(null, stringResource(R.string.rule_edit_sim_any)),
                            NjOption<Int?>(0, stringResource(R.string.rule_edit_sim_slot, 1)),
                            NjOption<Int?>(1, stringResource(R.string.rule_edit_sim_slot, 2)),
                        ),
                    selected = draft.slot,
                    onSelect = actions::setSlot,
                )
            }
        }
    draft.subtypes?.let { subtypes ->
        rows +=
            EditorRow("when-subtypes") {
                EditorRowBody {
                    EditorFieldLabel(stringResource(R.string.rules_subtypes_title), stringResource(R.string.rules_subtypes_hint))
                    // Read-only. The chips show the condition; only a preset writes it.
                    EditorChips(
                        options = subtypes.map { NjOption(it, editorSubtypeLabel(draft.classes, it)) },
                        selected = subtypes,
                        onToggle = {},
                        enabled = false,
                    )
                }
            }
    }
    return rows
}

/** The added conditions that hold a typed value: port range, content type, SMSC and text. */
private fun valueConditionRows(
    state: RuleEditorUiState,
    actions: RuleEditorActions,
): List<EditorRow> {
    val draft = state.draft
    val rows = ArrayList<EditorRow>(4)
    draft.port()?.let { condition ->
        rows +=
            EditorRow("cond-port") {
                EditorRowBody {
                    EditorConditionHeader(stringResource(R.string.rule_edit_cond_port_range)) { actions.removeCondition(condition) }
                    val issues = state.issuesFor(DraftField.PORT)
                    Row(horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
                        NjTextField(
                            value = condition.from,
                            onValueChange = { actions.updateCondition(condition.copy(from = it)) },
                            label = stringResource(R.string.rule_edit_cond_port),
                            isError = issues.isNotEmpty(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        NjTextField(
                            value = condition.to,
                            onValueChange = { actions.updateCondition(condition.copy(to = it)) },
                            label = stringResource(R.string.rule_edit_cond_port_to),
                            isError = issues.isNotEmpty(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    EditorIssueLines(issues)
                }
            }
    }
    draft.contentType()?.let { condition ->
        rows +=
            EditorRow("cond-content-type") {
                MatchConditionBody(
                    title = stringResource(R.string.rule_edit_cond_content_type),
                    op = condition.op,
                    value = condition.value,
                    issues = state.issuesFor(DraftField.CONTENT_TYPE),
                    onOp = { actions.updateCondition(condition.copy(op = it)) },
                    onValue = { actions.updateCondition(condition.copy(value = it)) },
                    onRemove = { actions.removeCondition(condition) },
                )
            }
    }
    draft.smsc()?.let { condition ->
        rows +=
            EditorRow("cond-smsc") {
                MatchConditionBody(
                    title = stringResource(R.string.rule_edit_cond_smsc),
                    op = condition.op,
                    value = condition.value,
                    issues = state.issuesFor(DraftField.SMSC),
                    onOp = { actions.updateCondition(condition.copy(op = it)) },
                    onValue = { actions.updateCondition(condition.copy(value = it)) },
                    onRemove = { actions.removeCondition(condition) },
                )
            }
    }
    draft.text()?.let { condition ->
        rows +=
            EditorRow("cond-text") {
                EditorRowBody {
                    EditorConditionHeader(stringResource(R.string.rule_edit_cond_text)) { actions.removeCondition(condition) }
                    val error = editorIssueText(state.issuesFor(DraftField.TEXT))
                    NjTextField(
                        value = condition.value,
                        onValueChange = { actions.updateCondition(condition.copy(value = it)) },
                        label = stringResource(R.string.rule_edit_value),
                        supporting = error,
                        isError = error != null,
                    )
                }
            }
    }
    return rows
}

/** The roaming condition (a choice, no typed value) and the last row of the group, which adds a condition. */
private fun choiceConditionRows(
    state: RuleEditorUiState,
    actions: RuleEditorActions,
): List<EditorRow> {
    val draft = state.draft
    val rows = ArrayList<EditorRow>(2)
    draft.roaming()?.let { condition ->
        rows +=
            EditorRow("cond-roaming") {
                EditorRowBody {
                    EditorConditionHeader(stringResource(R.string.rule_edit_cond_roaming)) { actions.removeCondition(condition) }
                    NjSegmented(
                        options =
                            listOf(
                                NjOption<Boolean?>(null, stringResource(R.string.rule_edit_roaming_any)),
                                NjOption<Boolean?>(true, stringResource(R.string.rule_edit_roaming_only)),
                                NjOption<Boolean?>(false, stringResource(R.string.rule_edit_roaming_not)),
                            ),
                        selected = condition.roaming,
                        onSelect = { actions.updateCondition(condition.copy(roaming = it)) },
                    )
                }
            }
    }
    rows +=
        EditorRow("cond-add") {
            EditorRowBody {
                EditorFieldLabel(stringResource(R.string.rule_edit_more_conditions), stringResource(R.string.rule_edit_add_condition))
                val addable = addableConditions(draft)
                if (addable.isEmpty()) {
                    NjCaption(stringResource(R.string.rule_edit_all_conditions_added))
                } else {
                    EditorChips(
                        options =
                            addable.map { (kind, label) ->
                                NjOption(kind, stringResource(R.string.rule_edit_add_condition_chip, stringResource(label)))
                            },
                        selected = emptySet(),
                        onToggle = actions::addCondition,
                    )
                }
            }
        }
    return rows
}

/** An added condition with an operator and a value (content type, SMSC): head, operator chips, field and its problem. */
@Composable
private fun MatchConditionBody(
    title: String,
    op: StringMatch.Op,
    value: String,
    issues: List<DraftIssue>,
    onOp: (StringMatch.Op) -> Unit,
    onValue: (String) -> Unit,
    onRemove: () -> Unit,
) {
    EditorRowBody {
        EditorConditionHeader(title, onRemove)
        EditorOpChips(op, onOp)
        val error = editorIssueText(issues)
        NjTextField(
            value = value,
            onValueChange = onValue,
            label = stringResource(R.string.rule_edit_value),
            supporting = error,
            isError = error != null,
        )
    }
}

/** The condition kinds that are not on the draft yet, with their chip labels. */
private fun addableConditions(draft: RuleDraft): List<Pair<ConditionKind, Int>> =
    buildList {
        if (draft.port() == null) add(ConditionKind.PORT to R.string.rule_edit_cond_port)
        if (draft.contentType() == null) add(ConditionKind.CONTENT_TYPE to R.string.rule_edit_cond_content_type)
        if (draft.smsc() == null) add(ConditionKind.SMSC to R.string.rule_edit_cond_smsc)
        if (draft.roaming() == null) add(ConditionKind.ROAMING to R.string.rule_edit_cond_roaming)
        if (draft.text() == null) add(ConditionKind.TEXT to R.string.rule_edit_cond_text)
    }

// ------------------------------------------------------------------ action, name, preview

/**
 * The Action section: the actions that the selected types allow, as one grouped list of choices. The problems of the
 * action and of the rules file are under the list.
 */
private fun LazyListScope.actionItems(
    state: RuleEditorUiState,
    actions: RuleEditorActions,
) {
    val draft = state.draft
    item(key = "action-header", contentType = "header") {
        ToolSection(stringResource(R.string.rule_edit_section_action), Modifier.njEnter(6))
    }
    val rows =
        if (state.allowedActions.isEmpty()) {
            // No type gives no action. A selection with no action says what to add.
            val text = if (draft.classes.isEmpty()) R.string.rule_edit_error_classes else R.string.rule_edit_no_action
            listOf(
                EditorRow("action-none") {
                    EditorRowBody { EditorStatusLine(stringResource(text), NjIcons.Info) }
                },
            )
        } else {
            state.allowedActions.map { verdict ->
                EditorRow("action-" + verdict.name) {
                    NjChoiceRow(
                        title = stringResource(verdictLabelRes(verdict)),
                        supporting = stringResource(verdictDescriptionRes(verdict)),
                        selected = draft.action == verdict,
                        onSelect = { actions.setAction(verdict) },
                    )
                }
            }
        }
    editorGroup(rows, enter = 7)
    val issues = state.issuesFor(DraftField.ACTION) + state.issuesFor(DraftField.DOCUMENT)
    if (issues.isNotEmpty()) {
        item(key = "action-issues", contentType = "issues") {
            EditorIssueLines(
                issues = issues,
                modifier = Modifier.toolCard().padding(horizontal = NjSpacing.xs),
                onWhy = actions::explainBlockLimit,
            )
        }
    }
}

/** The Name and status section: the name field and the on/off switch, as one grouped list. */
private fun LazyListScope.nameItems(
    state: RuleEditorUiState,
    actions: RuleEditorActions,
) {
    val draft = state.draft
    item(key = "name-header", contentType = "header") {
        ToolSection(stringResource(R.string.rule_edit_step_name), Modifier.njEnter(8))
    }
    editorGroup(
        listOf(
            EditorRow("name-field") {
                EditorRowBody {
                    NjTextField(
                        value = draft.name,
                        onValueChange = actions::setName,
                        label = stringResource(R.string.rule_edit_name),
                    )
                }
            },
            EditorRow("name-enabled") {
                NjSwitchRow(
                    title = stringResource(R.string.rule_edit_enabled),
                    checked = draft.enabled,
                    onCheckedChange = actions::setEnabled,
                )
            },
        ),
        enter = 8,
    )
}

/** How many of the latest matches the Preview section lists under the count. */
private const val SHOWN_MATCHES = 3

/**
 * The Preview section: what the draft matches in the recorded messages (the count, its limit and the latest matches),
 * and the test of one pasted PDU.
 */
private fun LazyListScope.previewItems(
    state: RuleEditorUiState,
    display: NumberDisplay,
    actions: RuleEditorActions,
) {
    item(key = "preview-header", contentType = "header") {
        ToolSection(stringResource(R.string.rule_edit_preview), Modifier.njEnter(8))
    }
    item(key = "preview-history", contentType = "card") {
        EditorHistory(state, Modifier.toolCard().njEnter(8))
    }
    // The matches are of the last run. They are shown only while that run still describes a draft that can be saved.
    val matches =
        if (state.canPreviewHistory && !state.historyFailed) {
            state.history
                ?.matches
                .orEmpty()
                .take(SHOWN_MATCHES)
        } else {
            emptyList()
        }
    if (matches.isNotEmpty()) {
        item(key = "preview-latest", contentType = "label") {
            Text(
                stringResource(R.string.rule_edit_history_latest),
                style = NjType.section,
                color = NjTheme.roles.mu,
                modifier = Modifier.toolCard().padding(horizontal = NjSpacing.xs),
            )
        }
        editorGroup(
            matches.map { match -> EditorRow("match-" + match.messageId) { EditorHistoryRow(match, display) } },
            enter = 8,
        )
    }
    item(key = "preview-pdu", contentType = "card") {
        NjCard(Modifier.toolCard().njEnter(8)) {
            Text(stringResource(R.string.rule_edit_test_title), style = NjType.section, color = NjTheme.roles.mu)
            NjCaption(stringResource(R.string.rule_edit_preview_hint), Modifier.padding(top = NjSpacing.xs))
            Column(
                modifier = Modifier.padding(top = NjSpacing.s),
                verticalArrangement = Arrangement.spacedBy(NjSpacing.s),
            ) {
                val error = editorPduError(state.preview)
                NjTextField(
                    value = state.previewHex,
                    onValueChange = actions::setPreviewHex,
                    label = stringResource(R.string.rule_edit_preview_label),
                    singleLine = false,
                    supporting = error,
                    isError = error != null,
                )
                EditorPduResult(state.preview, display)
            }
        }
    }
}

// ------------------------------------------------------------------ previews

private const val SAMPLE_AT = 1_760_000_000_000
private const val SAMPLE_SCANNED = 42

/**
 * Fixed states of the rule editor, for previews and screenshot tests. All values are synthetic: a short code as the
 * sender, never a phone number, and no message text. The issues and the allowed actions come from the same checks as on
 * the running screen.
 */
internal object RuleEditorSamples {
    private val stored =
        RuleDraft(
            id = 5,
            name = "Settings push from 12345",
            nameTouched = true,
            classes = setOf(ClassId.WAP_CP),
            fromEnabled = true,
            fromValue = "12345",
            action = Verdict.QUARANTINE,
        )

    private val matches = listOf(31L, 27L, 12L).map { id -> PreviewMatch(id, ClassId.WAP_CP, SAMPLE_AT, "12345", Verdict.QUARANTINE) }

    private fun form(
        draft: RuleDraft,
        history: PreviewResult? = null,
    ): RuleEditorUiState =
        RuleEditorUiState(
            loading = false,
            draft = draft,
            initial = draft,
            issues = validateDraft(draft),
            allowedActions = allowedRuleActions(draft),
            history = history,
        )

    private fun result(found: List<PreviewMatch>): PreviewResult =
        PreviewResult(windowDays = PreviewMatcher.WINDOW_DAYS, scanned = SAMPLE_SCANNED, matches = found, elapsedMs = 4)

    /** A new rule: no type yet, so Save is off and says why. */
    val newRule: RuleEditorUiState get() = form(RuleDraft())

    /** A stored rule; the first run over the recorded messages is on its way. */
    val editing: RuleEditorUiState get() = form(stored).copy(historyPending = true)

    /** An empty sender, a port out of range and an action that the type does not allow. */
    val validationErrors: RuleEditorUiState
        get() =
            form(
                RuleDraft(
                    name = "Normal message",
                    nameTouched = true,
                    classes = setOf(ClassId.NORMAL),
                    fromEnabled = true,
                    conditions = listOf(DraftCondition.Port(from = "70000")),
                    action = Verdict.BLOCK,
                ),
            )

    /** The stored rule matches three of the recorded messages. */
    val previewMatches: RuleEditorUiState get() = form(stored, result(matches))

    /** The stored rule matches none of the recorded messages. */
    val previewNone: RuleEditorUiState get() = form(stored, result(emptyList()))

    /** The rule of the route is not in the store. */
    val notFound: RuleEditorUiState = RuleEditorUiState(loading = false, notFound = true)

    val loading: RuleEditorUiState = RuleEditorUiState(loading = true)
}

/** Actions that do nothing, for the previews. */
private object NoEditorActions : RuleEditorActions

@Composable
private fun PreviewRuleEditor(state: RuleEditorUiState) {
    RuleEditorContent(
        state = state,
        display = NumberDisplay.PLAIN,
        snackbar = remember { SnackbarHostState() },
        actions = NoEditorActions,
    )
}

@Preview(name = "Rule editor dark", widthDp = 400, heightDp = 700)
@Composable
private fun RuleEditorDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewRuleEditor(RuleEditorSamples.validationErrors) }
}

@Preview(name = "Rule editor light", widthDp = 400, heightDp = 700)
@Composable
private fun RuleEditorLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { PreviewRuleEditor(RuleEditorSamples.validationErrors) }
}

@Preview(name = "Rule editor new dark", widthDp = 400, heightDp = 700)
@Composable
private fun RuleEditorNewDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewRuleEditor(RuleEditorSamples.newRule) }
}

@Preview(name = "Rule editor matches dark", widthDp = 400, heightDp = 1400)
@Composable
private fun RuleEditorMatchesDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewRuleEditor(RuleEditorSamples.previewMatches) }
}

@Preview(name = "Rule editor no match dark", widthDp = 400, heightDp = 1400)
@Composable
private fun RuleEditorNoMatchDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewRuleEditor(RuleEditorSamples.previewNone) }
}

@Preview(name = "Rule editor not found dark", widthDp = 400, heightDp = 700)
@Composable
private fun RuleEditorNotFoundDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewRuleEditor(RuleEditorSamples.notFound) }
}
