// The file is named for the group of functions it holds; KnownSendersSamples is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.known

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.data.model.KnownOriginator
import dev.nightjar.app.data.model.KnownOriginatorKind
import dev.nightjar.app.data.model.Mute
import dev.nightjar.app.data.model.MuteScope
import dev.nightjar.app.data.model.TrustedPackage
import dev.nightjar.app.domain.known.KnownOriginator.Companion.LABEL_CARRIER
import dev.nightjar.app.domain.rules.KnownOriginatorPolicy
import dev.nightjar.app.feature.detail.DetailIcons
import dev.nightjar.app.feature.rules.ToolCardGap
import dev.nightjar.app.feature.rules.ToolScreen
import dev.nightjar.app.feature.rules.classLabelRes
import dev.nightjar.app.feature.rules.joinWith
import dev.nightjar.app.feature.rules.showLatestSnackbar
import dev.nightjar.app.feature.rules.toolCard
import dev.nightjar.app.feature.rules.toolLoading
import dev.nightjar.app.feature.settings.UiFormat
import dev.nightjar.app.ui.components.NjBottomSheet
import dev.nightjar.app.ui.components.NjCaption
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjPrimaryButton
import dev.nightjar.app.ui.components.NjSearchField
import dev.nightjar.app.ui.components.NjSegmented
import dev.nightjar.app.ui.components.NjTextButton
import dev.nightjar.app.ui.components.NjTextField
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.components.njGroupedItem
import dev.nightjar.app.ui.nav.NavActions
import dev.nightjar.app.ui.nav.TopDestination
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Wire

/**
 * Known senders, trusted apps and mutes. [initialTab] is the tab the screen opens on, for example Trusted apps from
 * Settings.
 */
@Composable
fun KnownSendersScreen(
    actions: NavActions,
    initialTab: KnownTab = KnownTab.SENDERS,
) {
    val viewModel: KnownSendersViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    // Applied once per screen: a rotation keeps the tab the user chose.
    var tabApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!tabApplied) {
            viewModel.selectTab(initialTab)
            tabApplied = true
        }
    }

    val deletedText =
        mapOf(
            KnownEntryKind.SENDER to stringResource(R.string.known_deleted),
            KnownEntryKind.APP to stringResource(R.string.known_trust_deleted),
            KnownEntryKind.MUTE to stringResource(R.string.known_mute_deleted),
        )
    val restoredText =
        mapOf(
            KnownEntryKind.SENDER to stringResource(R.string.known_restored),
            KnownEntryKind.APP to stringResource(R.string.known_trust_restored),
            KnownEntryKind.MUTE to stringResource(R.string.known_mute_restored),
        )
    val undo = stringResource(R.string.action_undo)
    val saved = stringResource(R.string.known_saved)
    val trustSaved = stringResource(R.string.trusted_saved)
    val failed = stringResource(R.string.change_failed)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                KnownSendersEvent.Saved -> {
                    showLatestSnackbar(snackbar, saved)
                }

                KnownSendersEvent.TrustSaved -> {
                    showLatestSnackbar(snackbar, trustSaved)
                }

                is KnownSendersEvent.Deleted -> {
                    showLatestSnackbar(snackbar, deletedText.getValue(event.kind), actionLabel = undo) {
                        viewModel.undoDelete(event.token)
                    }
                }

                is KnownSendersEvent.Restored -> {
                    showLatestSnackbar(snackbar, restoredText.getValue(event.kind))
                }

                KnownSendersEvent.Failed -> {
                    showLatestSnackbar(snackbar, failed)
                }
            }
        }
    }

    // The picker covers the screen. It has no route of its own, so the shell and the graph do not change.
    if (state.pickerOpen) {
        AppPickerScreen(onClose = viewModel::closePicker)
        return
    }

    KnownSendersContent(
        state = state,
        snackbar = snackbar,
        onBack = { actions.back() },
        onTab = viewModel::selectTab,
        onQuery = viewModel::setQuery,
        onAdd = viewModel::openAdd,
        onEdit = viewModel::openEdit,
        onDeleteSender = viewModel::deleteSender,
        onAddApps = viewModel::openPicker,
        onRemoveApp = viewModel::removeTrustedApp,
        onUnmute = viewModel::clearMute,
        onOpenMessages = { actions.upTo(TopDestination.MESSAGES) },
    )

    state.form?.let { form ->
        KnownFormSheet(
            form = form,
            validation = state.validation,
            busy = state.busy,
            onForm = viewModel::updateForm,
            onSave = viewModel::saveForm,
            onDismiss = viewModel::closeForm,
        )
    }
}

/**
 * The screen without its ViewModel: the tabs, one line that says what the open list changes, and the list of the open
 * tab. A list with entries has a search field. An empty list has one action.
 */
@Composable
internal fun KnownSendersContent(
    state: KnownSendersUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onTab: (KnownTab) -> Unit,
    onQuery: (String) -> Unit,
    onAdd: () -> Unit,
    onEdit: (KnownOriginator) -> Unit,
    onDeleteSender: (KnownOriginator) -> Unit,
    onAddApps: () -> Unit,
    onRemoveApp: (TrustedPackage) -> Unit,
    onUnmute: (Mute) -> Unit,
    onOpenMessages: () -> Unit,
) {
    val tabOptions = KnownTab.entries.map { NjOption(it, tabLabel(it)) }
    // The shown words are read here, so the search tests the text that is on the screen.
    val senders =
        state.senders
            .map { SenderEntry(it, it.label?.let { label -> labelText(label) }) }
            .filter { matchesKnownQuery(state.query, it.sender.value, it.label) }
    val apps = state.apps.filter { matchesKnownQuery(state.query, it.label, it.packageName) }
    val mutes =
        state.mutes
            .map { MuteEntry(it, muteTitle(it)) }
            .filter { matchesKnownQuery(state.query, it.title) }
    ToolScreen(
        title = stringResource(R.string.screen_s13),
        onBack = onBack,
        snackbar = snackbar,
    ) {
        item(key = "tabs") {
            NjSegmented(
                options = tabOptions,
                selected = state.tab,
                onSelect = onTab,
                modifier = Modifier.toolCard().njEnter(1),
            )
        }
        item(key = "note") { KnownNote(state.tab, Modifier.toolCard().njEnter(2)) }
        when {
            state.loading -> {
                toolLoading(3)
            }

            state.tab == KnownTab.SENDERS -> {
                senderItems(state.senders.size, senders, state.query, onQuery, onAdd, onEdit, onDeleteSender)
            }

            state.tab == KnownTab.APPS -> {
                trustedAppItems(state.apps.size, apps, state.query, onQuery, onAddApps, onRemoveApp)
            }

            else -> {
                muteItems(state.mutes.size, mutes, state.query, onQuery, onUnmute, onOpenMessages)
            }
        }
    }
}

/** A known sender with the shown text of its label. */
private class SenderEntry(
    val sender: KnownOriginator,
    val label: String?,
)

/** A mute with its shown title: the type name for a type mute, the sender for a sender mute. */
private class MuteEntry(
    val mute: Mute,
    val title: String,
)

/** The stagger index of the first entry: after the title, the tabs, the note, the search field and the add button. */
private const val FIRST_ENTRY_INDEX = 5

/** One line under the tabs: what an entry of the open list changes. Each line states only what the code does. */
@Composable
private fun KnownNote(
    tab: KnownTab,
    modifier: Modifier = Modifier,
) {
    Text(
        text =
            stringResource(
                when (tab) {
                    KnownTab.SENDERS -> R.string.known_note_senders
                    KnownTab.APPS -> R.string.known_note_apps
                    KnownTab.MUTES -> R.string.known_note_mutes
                },
            ),
        style = NjType.sub,
        color = NjTheme.roles.mu,
        modifier = modifier.fillMaxWidth().padding(horizontal = NjSpacing.xs),
    )
}

/** The search field of a list that has entries. */
private fun LazyListScope.searchItem(
    query: String,
    onQuery: (String) -> Unit,
) {
    item(key = "search", contentType = "search") {
        NjSearchField(
            value = query,
            onValueChange = onQuery,
            placeholder = stringResource(R.string.known_search),
            modifier = Modifier.toolCard().njEnter(3),
        )
    }
}

/** The search found no entry: the state names it, and its one action clears the search. */
private fun LazyListScope.noResultItem(onQuery: (String) -> Unit) {
    item(key = "no-result", contentType = "state") {
        NjEmptyState(
            title = stringResource(R.string.known_search_none_title),
            body = stringResource(R.string.known_search_none_body),
            icon = NjIcons.Search,
            modifier = Modifier.njEnter(FIRST_ENTRY_INDEX),
            actionLabel = stringResource(R.string.known_search_clear),
            onAction = { onQuery("") },
        )
    }
}

/**
 * The Senders tab. With no known sender it shows the empty state with the "Add sender" button. With known senders the
 * search field and the "Add sender" button stay above the list.
 */
private fun LazyListScope.senderItems(
    total: Int,
    rows: List<SenderEntry>,
    query: String,
    onQuery: (String) -> Unit,
    onAdd: () -> Unit,
    onEdit: (KnownOriginator) -> Unit,
    onDelete: (KnownOriginator) -> Unit,
) {
    if (total == 0) {
        item(key = "empty-senders", contentType = "state") {
            NjEmptyState(
                title = stringResource(R.string.known_empty_senders_title),
                body = stringResource(R.string.known_empty_senders_body),
                icon = DetailIcons.Person,
                modifier = Modifier.njEnter(3),
                action = { NjPrimaryButton(text = stringResource(R.string.known_add), onClick = onAdd) },
            )
        }
        return
    }
    searchItem(query, onQuery)
    item(key = "add") {
        NjTonalButton(
            text = stringResource(R.string.known_add),
            onClick = onAdd,
            modifier = Modifier.fillMaxWidth().toolCard().njEnter(4),
        )
    }
    if (rows.isEmpty()) {
        noResultItem(onQuery)
        return
    }
    itemsIndexed(rows, key = { _, entry -> "sender-" + entry.sender.id }, contentType = { _, _ -> "row" }) { index, entry ->
        val sender = entry.sender
        val kindLabel =
            stringResource(
                if (sender.kind == KnownOriginatorKind.PREFIX) {
                    R.string.known_kind_prefix
                } else {
                    R.string.known_kind_exact
                },
            )
        val added = stringResource(R.string.known_added, UiFormat.date(sender.addedAt))
        KnownRow(
            index = index,
            count = rows.size,
            title = sender.value,
            subtitle = joinWith(listOfNotNull(kindLabel, entry.label, added), R.string.known_sender_row),
            onEdit = { onEdit(sender) },
            onRemove = { onDelete(sender) },
            modifier = Modifier.njEnter(FIRST_ENTRY_INDEX + index),
        )
    }
}

/**
 * The Apps tab. With no trusted app it shows the empty state with the "Add apps" button. With trusted apps the search
 * field and the "Add apps" button stay above the list, like on the Senders tab.
 */
private fun LazyListScope.trustedAppItems(
    total: Int,
    rows: List<TrustedPackage>,
    query: String,
    onQuery: (String) -> Unit,
    onAddApps: () -> Unit,
    onRemove: (TrustedPackage) -> Unit,
) {
    if (total == 0) {
        item(key = "empty-apps", contentType = "state") {
            NjEmptyState(
                title = stringResource(R.string.trusted_empty_title),
                icon = NjIcons.Shield,
                modifier = Modifier.njEnter(3),
                action = {
                    NjPrimaryButton(text = stringResource(R.string.trusted_add_apps), onClick = onAddApps)
                },
            )
        }
        return
    }
    searchItem(query, onQuery)
    item(key = "add-apps") {
        NjTonalButton(
            text = stringResource(R.string.trusted_add_apps),
            onClick = onAddApps,
            modifier = Modifier.fillMaxWidth().toolCard().njEnter(4),
        )
    }
    if (rows.isEmpty()) {
        noResultItem(onQuery)
        return
    }
    itemsIndexed(rows, key = { _, app -> "app-" + app.packageName }, contentType = { _, _ -> "row" }) { index, app ->
        KnownRow(
            index = index,
            count = rows.size,
            title = app.label ?: app.packageName,
            subtitle =
                stringResource(
                    R.string.known_sender_row,
                    app.packageName,
                    stringResource(R.string.known_added, UiFormat.date(app.addedAt)),
                ),
            onEdit = null,
            onRemove = { onRemove(app) },
            removeLabel = R.string.known_remove_trust,
            modifier = Modifier.njEnter(FIRST_ENTRY_INDEX + index),
        )
    }
}

/**
 * The Mutes tab. A mute starts in Messages, so the empty state opens Messages. With mutes the search field stays above
 * the list.
 */
private fun LazyListScope.muteItems(
    total: Int,
    rows: List<MuteEntry>,
    query: String,
    onQuery: (String) -> Unit,
    onUnmute: (Mute) -> Unit,
    onOpenMessages: () -> Unit,
) {
    if (total == 0) {
        item(key = "empty-mutes", contentType = "state") {
            NjEmptyState(
                title = stringResource(R.string.known_empty_mutes_title),
                body = stringResource(R.string.known_empty_mutes_body),
                icon = NjIcons.Bell,
                modifier = Modifier.njEnter(3),
                actionLabel = stringResource(R.string.known_open_messages),
                onAction = onOpenMessages,
            )
        }
        return
    }
    searchItem(query, onQuery)
    if (rows.isEmpty()) {
        noResultItem(onQuery)
        return
    }
    itemsIndexed(rows, key = { _, entry -> "mute-" + entry.mute.id }, contentType = { _, _ -> "row" }) { index, entry ->
        val mute = entry.mute
        KnownRow(
            index = index,
            count = rows.size,
            title = entry.title,
            subtitle =
                stringResource(
                    R.string.known_sender_row,
                    when (mute.scope) {
                        MuteScope.CLASS -> stringResource(R.string.known_scope_class)
                        MuteScope.ORIGINATOR -> stringResource(R.string.known_scope_originator)
                    },
                    if (mute.until == Long.MAX_VALUE) {
                        stringResource(R.string.known_until_always)
                    } else {
                        stringResource(R.string.known_until, UiFormat.dateTime(mute.until))
                    },
                ),
            onEdit = null,
            onRemove = { onUnmute(mute) },
            removeLabel = R.string.known_unmute,
            modifier = Modifier.njEnter(FIRST_ENTRY_INDEX + index),
        )
    }
}

/** The shown title of a mute: the type name for a type mute, the stored sender for a sender mute. */
@Composable
private fun muteTitle(mute: Mute): String =
    when (mute.scope) {
        MuteScope.CLASS -> classMuteLabel(mute.value)
        MuteScope.ORIGINATOR -> mute.value
    }

@Composable
private fun classMuteLabel(wire: String): String {
    val classId = Wire.parse(ClassId::class.java, wire, null)
    return if (classId != null) stringResource(classLabelRes(classId)) else wire
}

/** The shown text of a stored label: a [KnownOriginatorPolicy.LABELS] value is translated, an older free text is not. */
@Composable
private fun labelText(label: String): String =
    when (label) {
        LABEL_CARRIER -> stringResource(R.string.known_label_carrier)
        LABEL_BANK -> stringResource(R.string.known_label_bank)
        LABEL_OTHER -> stringResource(R.string.known_label_other)
        else -> label
    }

private const val LABEL_BANK = "bank"
private const val LABEL_OTHER = "other"

/**
 * One entry as an item of the grouped list: tap the row to edit (when editable), the trailing button removes it. The
 * button names its entry for TalkBack, and the edit tap carries a named action, because [NjListRow] has no click label.
 */
@Composable
private fun KnownRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    onEdit: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    removeLabel: Int = R.string.known_remove,
) {
    val editLabel = stringResource(R.string.known_edit_entry, title)
    val removeText = stringResource(removeLabel)
    val removeDescription = stringResource(R.string.known_remove_entry, removeText, title)
    val rowModifier =
        if (onEdit == null) {
            modifier
        } else {
            modifier.semantics {
                customActions =
                    listOf(
                        CustomAccessibilityAction(editLabel) {
                            onEdit()
                            true
                        },
                    )
            }
        }
    KnownGroupItem(index = index, count = count, modifier = rowModifier) {
        NjListRow(
            title = title,
            supporting = subtitle,
            onClick = onEdit,
            showChevron = false,
            trailing = {
                NjTextButton(
                    text = removeText,
                    onClick = onRemove,
                    destructive = true,
                    modifier = Modifier.semantics { contentDescription = removeDescription },
                )
            },
        )
    }
}

/**
 * The surface of item [index] of [count] in the grouped list of a tab: its own filled surface, 2 dp from the next item,
 * with no divider line. The first item carries the gap above the group. Each entry is its own list item, so a long list
 * stays lazy.
 */
@Composable
private fun KnownGroupItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = NjSpacing.m,
                    end = NjSpacing.m,
                    top = if (index == 0) ToolCardGap else NjSpacing.groupGap,
                ).njGroupedItem(index, count),
        content = content,
    )
}

@Composable
private fun KnownFormSheet(
    form: KnownForm,
    validation: KnownValidation?,
    busy: Boolean,
    onForm: (KnownForm) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    NjBottomSheet(
        onDismiss = onDismiss,
        title = stringResource(if (form.id == null) R.string.bs_06_title else R.string.known_edit_title),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = NjSpacing.m),
            verticalArrangement = Arrangement.spacedBy(NjSpacing.m),
        ) {
            NjTextField(
                value = form.value,
                onValueChange = { onForm(form.copy(value = it)) },
                label = stringResource(R.string.known_value),
                isError = validation != null,
                supporting = validation?.let { validationText(it) },
            )
            NjSegmented(
                options =
                    listOf(
                        NjOption(KnownOriginatorKind.EXACT, stringResource(R.string.known_kind_exact)),
                        NjOption(KnownOriginatorKind.PREFIX, stringResource(R.string.known_kind_prefix)),
                    ),
                selected = form.kind,
                onSelect = { onForm(form.copy(kind = it)) },
            )
            NjCaption(stringResource(R.string.known_label))
            NjSegmented(
                options = labelOptions(form.label),
                selected = form.label,
                onSelect = { onForm(form.copy(label = it)) },
            )
            NjPrimaryButton(
                text = stringResource(if (form.id == null) R.string.known_add_confirm else R.string.action_save),
                onClick = onSave,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            NjTextButton(
                text = stringResource(R.string.known_cancel),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The label choices: no label plus [KnownOriginatorPolicy.LABELS]. The OMA CP detector compares the label exactly, so
 * free text cannot be typed any more; an older free-text label stays as a choice so that an edit does not drop it.
 */
@Composable
private fun labelOptions(current: String): List<NjOption<String>> {
    val options = ArrayList<NjOption<String>>(KnownOriginatorPolicy.LABELS.size + 2)
    options += NjOption("", stringResource(R.string.known_label_none))
    KnownOriginatorPolicy.LABELS.forEach { options += NjOption(it, labelText(it)) }
    if (current.isNotBlank() && current !in KnownOriginatorPolicy.LABELS) options += NjOption(current, current)
    return options
}

@Composable
private fun validationText(validation: KnownValidation): String =
    stringResource(
        when (validation) {
            KnownValidation.EMPTY -> R.string.known_error_empty
            KnownValidation.TOO_LONG -> R.string.known_error_long
            KnownValidation.NOT_A_NUMBER -> R.string.known_error_invalid
            KnownValidation.DUPLICATE -> R.string.known_error_duplicate
        },
    )

@Composable
private fun tabLabel(tab: KnownTab): String =
    stringResource(
        when (tab) {
            KnownTab.SENDERS -> R.string.trusted_tab_senders
            KnownTab.APPS -> R.string.trusted_tab_apps
            KnownTab.MUTES -> R.string.known_tab_mutes
        },
    )

// ------------------------------------------------------------------ previews

private const val SAMPLE_ADDED_AT = 1_760_000_000_000
private const val SAMPLE_HOUR_MS = 3_600_000L

/**
 * Fixed states of the known senders screen, for previews and screenshot tests. All values are synthetic: alphanumeric
 * sender IDs and a short code, never a phone number.
 */
internal object KnownSendersSamples {
    private val senders =
        listOf(
            KnownOriginator(1, "NJ-TEST", KnownOriginatorKind.EXACT, LABEL_CARRIER, SAMPLE_ADDED_AT),
            KnownOriginator(2, "12345", KnownOriginatorKind.PREFIX, null, SAMPLE_ADDED_AT),
            KnownOriginator(3, "NJ-PAY", KnownOriginatorKind.EXACT, LABEL_BANK, SAMPLE_ADDED_AT),
        )
    private val apps =
        listOf(
            TrustedPackage("dev.example.notes", "Example notes", SAMPLE_ADDED_AT),
            TrustedPackage("dev.example.sync", null, SAMPLE_ADDED_AT),
        )
    private val mutes =
        listOf(
            Mute(1, MuteScope.ORIGINATOR, "NJ-TEST", SAMPLE_ADDED_AT + SAMPLE_HOUR_MS),
            Mute(2, MuteScope.CLASS, ClassId.FLASH.wire(), Long.MAX_VALUE),
        )

    /** Every list has entries; the Senders tab is open. */
    val ready: KnownSendersUiState = KnownSendersUiState(loading = false, senders = senders, apps = apps, mutes = mutes)

    /** The same lists with the Apps tab open. */
    val readyApps: KnownSendersUiState = ready.copy(tab = KnownTab.APPS)

    /** The same lists with the Mutes tab open. */
    val readyMutes: KnownSendersUiState = ready.copy(tab = KnownTab.MUTES)

    val emptySenders: KnownSendersUiState = KnownSendersUiState(loading = false, tab = KnownTab.SENDERS)
    val emptyApps: KnownSendersUiState = KnownSendersUiState(loading = false, tab = KnownTab.APPS)
    val emptyMutes: KnownSendersUiState = KnownSendersUiState(loading = false, tab = KnownTab.MUTES)
    val loading: KnownSendersUiState = KnownSendersUiState(loading = true)

    /** A search text that one known sender contains. */
    val searchResult: KnownSendersUiState = ready.copy(query = "pay")

    /** A search text that no known sender contains. */
    val searchNoResult: KnownSendersUiState = ready.copy(query = "zz")
}

@Composable
private fun PreviewKnownSenders(state: KnownSendersUiState) {
    KnownSendersContent(
        state = state,
        snackbar = remember { SnackbarHostState() },
        onBack = {},
        onTab = {},
        onQuery = {},
        onAdd = {},
        onEdit = {},
        onDeleteSender = {},
        onAddApps = {},
        onRemoveApp = {},
        onUnmute = {},
        onOpenMessages = {},
    )
}

@Preview(name = "Known senders dark", widthDp = 400, heightDp = 700)
@Composable
private fun KnownSendersDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewKnownSenders(KnownSendersSamples.ready) }
}

@Preview(name = "Known senders light", widthDp = 400, heightDp = 700)
@Composable
private fun KnownSendersLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { PreviewKnownSenders(KnownSendersSamples.ready) }
}

@Preview(name = "Known senders apps empty dark", widthDp = 400, heightDp = 640)
@Composable
private fun KnownSendersAppsEmptyDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewKnownSenders(KnownSendersSamples.emptyApps) }
}

@Preview(name = "Known senders mutes empty dark", widthDp = 400, heightDp = 640)
@Composable
private fun KnownSendersEmptyDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewKnownSenders(KnownSendersSamples.emptyMutes) }
}

@Preview(name = "Known senders senders empty dark", widthDp = 400, heightDp = 640)
@Composable
private fun KnownSendersSendersEmptyDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewKnownSenders(KnownSendersSamples.emptySenders) }
}

@Preview(name = "Known senders loading dark", widthDp = 400, heightDp = 640)
@Composable
private fun KnownSendersLoadingDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewKnownSenders(KnownSendersSamples.loading) }
}

@Preview(name = "Known senders search no result dark", widthDp = 400, heightDp = 640)
@Composable
private fun KnownSendersSearchNoResultDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewKnownSenders(KnownSendersSamples.searchNoResult) }
}
