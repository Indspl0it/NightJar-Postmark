package dev.nightjar.app.feature.detail

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.domain.ClassFamily
import dev.nightjar.app.domain.PrimaryAction
import dev.nightjar.app.domain.text.Templates
import dev.nightjar.app.ui.components.LocalNjBottomInset
import dev.nightjar.app.ui.components.NjAction
import dev.nightjar.app.ui.components.NjCard
import dev.nightjar.app.ui.components.NjCollapsedTitle
import dev.nightjar.app.ui.components.NjDialog
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjGroup
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjLineIcons
import dev.nightjar.app.ui.components.NjListRow
import dev.nightjar.app.ui.components.NjMenuItem
import dev.nightjar.app.ui.components.NjOption
import dev.nightjar.app.ui.components.NjOverflowMenu
import dev.nightjar.app.ui.components.NjRowDivider
import dev.nightjar.app.ui.components.NjSegmented
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.app.ui.components.NjTopBarHeight
import dev.nightjar.app.ui.components.SkeletonRow
import dev.nightjar.app.ui.components.TraceRow
import dev.nightjar.app.ui.components.njEnter
import dev.nightjar.app.ui.components.rememberNjTitleCollapsed
import dev.nightjar.app.ui.mode.LocalIsResearcher
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.contract.AnomalyCode
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Fate
import dev.nightjar.contract.Severity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MessageDetailScreen(
    messageId: Long,
    onBack: () -> Unit,
    onOpenMessage: (Long) -> Unit,
    onOpenRule: (Long) -> Unit,
    onExport: () -> Unit,
    // One ViewModel per host entry: the two-pane detail switches it with open(), so a new selection does not leave the
    // flows of the old one running until Messages is popped.
    viewModel: DetailViewModel = hiltViewModel(key = "detail"),
) {
    LaunchedEffect(messageId) { viewModel.open(messageId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    // Snackbars get their own coroutine: `showSnackbar` suspends until it is dismissed, and the collector used to
    // wait for it, so a linked record tapped behind a snackbar was queued for seconds.
    val scope = rememberCoroutineScope()
    // Back and the post-delete timer share one exit, so a user Back inside the 900 ms window is not popped again
    // and does not take the Messages screen with it.
    var popped by remember(messageId) { mutableStateOf(false) }
    val exitOnce: () -> Unit =
        remember(onBack, messageId) {
            {
                if (!popped) {
                    popped = true
                    onBack()
                }
            }
        }
    LaunchedEffect(Unit) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is DetailEvent.Snack -> {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(event.text)
                    }
                }

                is DetailEvent.SnackUndo -> {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val result =
                            snackbar.showSnackbar(
                                message = event.text,
                                actionLabel = resources.getString(R.string.action_undo),
                            )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onAction(DetailAction.UndoMarkExpected(event.knownOriginatorId))
                        }
                    }
                }

                is DetailEvent.Copy -> {
                    copy(context, event.text)
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(resources.getString(R.string.detail_shared))
                    }
                }

                is DetailEvent.OpenMessage -> {
                    onOpenMessage(event.messageId)
                }

                is DetailEvent.OpenRule -> {
                    onOpenRule(event.messageId)
                }

                DetailEvent.Deleted -> {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(resources.getString(R.string.detail_deleted))
                        delay(900)
                        exitOnce()
                    }
                }
            }
        }
    }
    // A message purged by retention, deleted from another screen or a stale notification id: say so and leave
    // instead of showing a blank Detail.
    val deletedElsewhere = state.deleted && !state.deletedHere
    LaunchedEffect(deletedElsewhere) {
        if (!deletedElsewhere) return@LaunchedEffect
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(resources.getString(R.string.snk_09))
        }
        delay(900)
        exitOnce()
    }
    DetailContent(
        state = state,
        researcher = LocalIsResearcher,
        snackbar = snackbar,
        onBack = exitOnce,
        onAction = viewModel::onAction,
        onOpenMessage = onOpenMessage,
        onExport = onExport,
    )
}

@Composable
fun DetailContent(
    state: DetailUiState,
    researcher: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onAction: (DetailAction) -> Unit,
    onOpenMessage: (Long) -> Unit,
    onExport: () -> Unit,
) {
    val view = state.view

    // "2 s visible", not "2 s composed": the timer starts when the destination resumes and is dropped on pause, so
    // a detail behind the lock or another destination never marks the message reviewed.
    val timerScope = rememberCoroutineScope()
    LifecycleResumeEffect(view?.id) {
        val job =
            if (view != null) {
                timerScope.launch {
                    delay(2000)
                    onAction(DetailAction.AutoReview)
                }
            } else {
                null
            }
        onPauseOrDispose { job?.cancel() }
    }

    val listState = rememberLazyListState()
    val collapsed by rememberNjTitleCollapsed(listState)
    Box(Modifier.fillMaxSize().background(NjTheme.roles.bg)) {
        when {
            state.loading -> {
                // No status bar padding: the shell consumes safeDrawing, so that inset is zero here.
                val loading = stringResource(R.string.md_loading)
                Column(Modifier.padding(top = NjTopBarHeight).semantics { contentDescription = loading }) {
                    repeat(5) { SkeletonRow() }
                }
            }

            state.deleted || view == null -> {
                DeletedState(onBack)
            }

            else -> {
                DetailBody(
                    detail = view,
                    state = state,
                    researcher = researcher,
                    listState = listState,
                    onAction = onAction,
                    onOpenMessage = onOpenMessage,
                    onExport = onExport,
                )
            }
        }
        // The small bar sits over the list. Its title fades in when the type name scrolls out of view.
        NjCollapsedTitle(
            title = view?.title ?: stringResource(R.string.screen_s05),
            collapsed = collapsed,
            modifier = Modifier.align(Alignment.TopStart),
            onBack = onBack,
            actions = {
                if (view != null) {
                    IconButton(onClick = { onAction(DetailAction.ToggleStar) }) {
                        Icon(
                            ActionIcons.Star,
                            contentDescription =
                                stringResource(if (view.isStarred) R.string.detail_unstar else R.string.detail_star),
                            tint = if (view.isStarred) NjTheme.roles.acc else NjTheme.roles.mu,
                        )
                    }
                    // The same menu component and look as every other top-right menu. The items do not change.
                    NjOverflowMenu(contentDescription = stringResource(R.string.action_more)) { close ->
                        NjMenuItem(
                            text = stringResource(R.string.detail_copy_text),
                            icon = NjLineIcons.Copy,
                            enabled = view.text != null,
                            onClick = {
                                close()
                                onAction(DetailAction.CopyText)
                            },
                        )
                        if (PrimaryAction.MARK_EXPECTED in listOf(view.primary, view.secondary)) {
                            NjMenuItem(
                                text = stringResource(R.string.detail_mark_expected),
                                icon = NjLineIcons.Check,
                                onClick = {
                                    close()
                                    onAction(DetailAction.MarkExpected)
                                },
                            )
                        }
                        if (PrimaryAction.TRUST_APP in listOf(view.primary, view.secondary)) {
                            NjMenuItem(
                                text = stringResource(R.string.detail_trust_app),
                                icon = NjLineIcons.TrustApp,
                                onClick = {
                                    close()
                                    onAction(DetailAction.TrustApp)
                                },
                            )
                        }
                        if (researcher) {
                            NjMenuItem(
                                text = stringResource(R.string.detail_copy_hex),
                                icon = NjLineIcons.Code,
                                onClick = {
                                    close()
                                    onAction(DetailAction.CopyHex)
                                },
                            )
                        }
                        NjMenuItem(
                            text = stringResource(R.string.detail_export),
                            icon = NjLineIcons.Export,
                            onClick = {
                                close()
                                onExport()
                            },
                        )
                        NjMenuItem(
                            text = stringResource(R.string.detail_mark_unreviewed),
                            icon = NjLineIcons.Unreviewed,
                            onClick = {
                                close()
                                onAction(DetailAction.MarkReviewed(false))
                            },
                        )
                        NjMenuItem(
                            text = stringResource(R.string.md_action_delete),
                            icon = NjIcons.Delete,
                            onClick = {
                                close()
                                onAction(DetailAction.AskDelete)
                            },
                        )
                    }
                }
            },
        )
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalNjBottomInset.current),
        )
    }

    if (state.showDeleteDialog && view != null) {
        NjDialog(
            title = pluralStringResource(R.plurals.dlg_09_title, 1, 1),
            text = stringResource(R.string.dlg_09_body),
            confirmText = stringResource(R.string.dlg_09_confirm),
            dismissText = stringResource(R.string.dlg_09_cancel),
            destructive = true,
            onDismiss = { onAction(DetailAction.CancelDelete) },
            onConfirm = { onAction(DetailAction.ConfirmDelete) },
        )
    }

    // Detail confirms a release before it hands the message back to the system. The Home and Messages rows and the
    // notification action release in one tap by design.
    if (state.showReleaseDialog) {
        NjDialog(
            title = stringResource(R.string.dlg_08_title),
            text = stringResource(R.string.dlg_08_body),
            confirmText = stringResource(R.string.dlg_08_confirm),
            dismissText = stringResource(R.string.dlg_08_cancel),
            onDismiss = { onAction(DetailAction.CancelRelease) },
            onConfirm = { onAction(DetailAction.ConfirmRelease) },
        )
    }

    // Trusting an app silences its background SMS, so the package is named before it is stored.
    val trustPackage = view?.packageName
    if (state.showTrustDialog && trustPackage != null) {
        NjDialog(
            title = Templates.format(stringResource(R.string.dlg_21_title), mapOf("app" to trustPackage)),
            text = stringResource(R.string.dlg_21_body),
            confirmText = stringResource(R.string.dlg_21_confirm),
            dismissText = stringResource(R.string.dlg_21_cancel),
            onDismiss = { onAction(DetailAction.CancelTrustApp) },
            onConfirm = { onAction(DetailAction.ConfirmTrustApp) },
        )
    }

    // Exact number or prefix; the snackbar after the write offers Undo.
    val expectedFor = if (state.showExpectedDialog) view else null
    if (expectedFor != null) {
        var prefix by remember { mutableStateOf(false) }
        NjDialog(
            title =
                Templates.format(
                    stringResource(R.string.dlg_22_title),
                    mapOf("number" to expectedFor.originatorText.orEmpty()),
                ),
            text = stringResource(R.string.dlg_22_body),
            confirmText = stringResource(R.string.dlg_22_confirm),
            dismissText = stringResource(R.string.dlg_22_cancel),
            onDismiss = { onAction(DetailAction.CancelMarkExpected) },
            onConfirm = { onAction(DetailAction.ConfirmMarkExpected(prefix)) },
        ) {
            NjSegmented(
                options =
                    listOf(
                        NjOption(false, stringResource(R.string.dlg_22_exact)),
                        NjOption(true, stringResource(R.string.dlg_22_prefix)),
                    ),
                selected = prefix,
                onSelect = { prefix = it },
            )
        }
    }
}

/** The "purged or never existed" body of Detail; the screen pops itself right after. */
@Composable
private fun DeletedState(onBack: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        NjEmptyState(
            title = stringResource(R.string.md_missing_title),
            spoken = stringResource(R.string.md_missing_body),
            actionLabel = stringResource(R.string.md_missing_action),
            onAction = onBack,
        )
    }
}

/**
 * The message as data, top to bottom: the head card, the numbered timeline, the detections and anomalies, the policy
 * rows, the message text behind a tap, the size bar, the key and value groups, the actions and, in Researcher mode,
 * the raw PDU. A group without a value is not in the list.
 */
@Composable
private fun DetailBody(
    detail: DetailView,
    state: DetailUiState,
    researcher: Boolean,
    listState: LazyListState,
    onAction: (DetailAction) -> Unit,
    onOpenMessage: (Long) -> Unit,
    onExport: () -> Unit,
) {
    val split = remember(detail.decoded, detail.raw) { sizeSplitOf(detail.decoded, detail.raw.size) }
    val tpdu = remember(detail.evidence) { factsWithValue(detail.evidence) }
    val text = detail.text?.takeIf { it.isNotBlank() }
    val hasAddresses = !detail.originatorText.isNullOrBlank() || detail.addresses.isNotEmpty()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding =
            PaddingValues(
                start = NjSpacing.m,
                end = NjSpacing.m,
                // The shell already pads and consumes the status bar inset (NightjarShell), so only the bar height is
                // added here. `WindowInsets.statusBars` ignores that consumption and gave a double top gap.
                top = NjTopBarHeight,
                bottom = LocalNjBottomInset.current + NjSpacing.l,
            ),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.m),
    ) {
        item(key = "header") { DetailHeadCard(detail, Modifier.njEnter(0)) }
        item(key = "timeline") {
            DetailSection(title = stringResource(R.string.detail_timeline_title), modifier = Modifier.njEnter(1)) {
                DetailTimeline(detail.timeline, onOpenMessage)
            }
        }
        if (detail.detections.isNotEmpty()) {
            item(key = "detections") {
                DetailSection(
                    title = stringResource(R.string.v2det_group_detections),
                    modifier = Modifier.njEnter(2),
                    aside = detail.detections.size.toString(),
                ) {
                    NjGroup {
                        detail.detections.forEachIndexed { index, summary ->
                            if (index > 0) NjRowDivider()
                            NjListRow(title = summary, leadingIcon = NjIcons.Warning)
                        }
                    }
                }
            }
        }
        if (detail.anomalies.isNotEmpty()) {
            item(key = "anomaly-rows") {
                DetailSection(
                    title = stringResource(R.string.detail_x_anomalies),
                    modifier = Modifier.njEnter(2),
                    aside = detail.anomalies.size.toString(),
                ) {
                    NjGroup {
                        detail.anomalies.forEachIndexed { index, row ->
                            if (index > 0) NjRowDivider()
                            DetailAnomalyRow(row)
                        }
                    }
                }
            }
        }
        // No "No format errors found" group. A real format error still shows.
        if (detail.formatErrors.isNotEmpty()) {
            item(key = "format") {
                DetailSection(
                    title = stringResource(R.string.v2det_group_format),
                    modifier = Modifier.njEnter(2),
                    aside = detail.formatErrors.size.toString(),
                ) {
                    NjGroup {
                        detail.formatErrors.forEachIndexed { index, error ->
                            if (index > 0) NjRowDivider()
                            NjListRow(title = error, leadingIcon = NjIcons.Warning)
                        }
                    }
                }
            }
        }
        if (detail.extraMatches.isNotEmpty()) {
            item(key = "extra") {
                DetailSection(title = stringResource(R.string.detail_x_extra_subtypes), modifier = Modifier.njEnter(2)) {
                    NjGroup {
                        detail.extraMatches.forEachIndexed { index, match ->
                            if (index > 0) NjRowDivider()
                            DetailKvRow(label = match.text, value = if (match.code != match.text) match.code else "")
                        }
                    }
                }
            }
        }
        if (hasPolicyRows(detail)) {
            item(key = "policy") { DetailPolicyGroup(detail, Modifier.njEnter(2)) }
        }
        if (text != null) {
            item(key = "text") {
                DetailTextCard(text, detail, onCopy = { onAction(DetailAction.CopyText) }, modifier = Modifier.njEnter(3))
            }
        }
        if (detail.parts.size > 1 || detail.partsWaiting > 0) {
            item(key = "parts") { DetailPartsGroup(detail, Modifier.njEnter(3)) }
        }
        if (split.total > 0) {
            item(key = "size") { DetailSizeBar(split, Modifier.njEnter(3)) }
        }
        if (hasAddresses) {
            item(key = "addresses") {
                AddressGroup(detail, onCopySender = { onAction(DetailAction.CopySender) }, modifier = Modifier.njEnter(4))
            }
        }
        if (tpdu.isNotEmpty()) {
            item(key = "tpdu") { DetailFactGroup(stringResource(R.string.v2det_group_tpdu), tpdu, Modifier.njEnter(4)) }
        }
        if (detail.headers.isNotEmpty()) {
            item(key = "headers") {
                DetailFactGroup(stringResource(R.string.v2det_group_headers), detail.headers, Modifier.njEnter(4))
            }
        }
        item(key = "actions") { DetailActions(detail, onAction, onExport, Modifier.njEnter(5)) }
        // Simple mode has no Raw PDU section. Researcher mode shows the first bytes, and all of them after a tap.
        if (researcher) {
            item(key = "raw") {
                RawSection(
                    detail = detail,
                    expanded = state.technicalExpanded,
                    selected = state.selectedField,
                    onAction = onAction,
                    modifier = Modifier.njEnter(6),
                )
            }
        }
        if (detail.links.isNotEmpty() || detail.siblings.isNotEmpty()) {
            item(key = "linked") {
                Column(Modifier.njEnter(6), verticalArrangement = Arrangement.spacedBy(NjSpacing.m)) {
                    LinkedRecords(detail, onOpenMessage)
                }
            }
        }
    }
}

/**
 * The Addresses group: the sender (a tap copies it, and a known sender is marked), then the recipient, the service
 * centre, the SIM and the app. The sender shows in full, so a long sender needs no "show full" button.
 */
@Composable
private fun AddressGroup(
    detail: DetailView,
    onCopySender: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sender = detail.originatorText?.takeIf { it.isNotBlank() }
    val rows =
        buildList<@Composable () -> Unit> {
            if (sender != null) {
                add {
                    val known = stringResource(R.string.detail_known)
                    DetailKvRow(
                        label = stringResource(R.string.md_sender_label),
                        value = if (detail.senderKnown) sender + DATA_SEPARATOR + known else sender,
                        trailingIcon = NjLineIcons.Copy,
                        onClick = onCopySender,
                        onClickLabel = stringResource(R.string.md_sender_copy),
                    )
                }
            }
            detail.addresses.forEach { fact ->
                add { DetailKvRow(label = fact.label, value = fact.value, mono = fact.mono) }
            }
        }
    if (rows.isEmpty()) return
    DetailSection(title = stringResource(R.string.v2det_group_addresses), modifier = modifier) { DetailRowGroup(rows) }
}

/**
 * The Raw PDU section (Researcher mode). Closed, it shows the first bytes as text. Open, each byte is a button that
 * selects its decoded field, and the decoded fields and the pipeline trace follow. The hex sits on the card surface.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RawSection(
    detail: DetailView,
    expanded: Boolean,
    selected: DecodedNode?,
    onAction: (DetailAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val size = detail.raw.size
    Column(modifier, verticalArrangement = Arrangement.spacedBy(NjSpacing.m)) {
        DetailSection(title = stringResource(R.string.detail_raw_pdu), aside = stringResource(R.string.v2det_bytes, size)) {
            NjCard {
                if (expanded) {
                    LinkedHexView(
                        bytes = detail.raw,
                        selected = selected,
                        onByte = { offset -> onAction(DetailAction.SelectField(deepestNodeAt(detail.decoded, offset))) },
                    )
                } else {
                    HexPreview(detail.raw)
                }
                FlowRow(
                    modifier = Modifier.padding(top = NjSpacing.s),
                    horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
                    verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
                ) {
                    NjTonalButton(
                        text = stringResource(R.string.detail_copy_hex),
                        onClick = { onAction(DetailAction.CopyHex) },
                        icon = NjLineIcons.Copy,
                    )
                    NjTonalButton(
                        text = if (expanded) stringResource(R.string.v2det_raw_less) else stringResource(R.string.v2det_raw_all, size),
                        onClick = { onAction(DetailAction.ToggleTechnical) },
                    )
                }
            }
        }
        if (expanded && detail.decoded.isNotEmpty()) {
            DetailSection(title = stringResource(R.string.detail_decoded)) {
                DecodedTree(
                    nodes = detail.decoded,
                    selected = selected,
                    onSelect = { node -> onAction(DetailAction.SelectField(node)) },
                )
            }
        }
        if (expanded && detail.trace.isNotEmpty()) {
            DetailSection(title = stringResource(R.string.detail_trace_title)) {
                NjGroup {
                    detail.trace.forEachIndexed { index, row ->
                        if (index > 0) NjRowDivider()
                        DetailKvRow(
                            label = row.stage,
                            value = listOfNotNull(row.relative, row.detail).filter { it.isNotBlank() }.joinToString(DATA_SEPARATOR),
                        )
                    }
                }
            }
        }
    }
}

/** How many rows of 8 bytes the closed Raw PDU section shows. */
private const val PREVIEW_ROWS = 5
private const val BYTES_PER_ROW = 8

/** The first bytes of the PDU as monospace text: the offset, then 8 bytes on each line. A screen reader gets the size. */
@Composable
private fun HexPreview(bytes: ByteArray) {
    if (bytes.isEmpty()) return
    val roles = NjTheme.roles
    val spoken = stringResource(R.string.v2det_raw_cd, bytes.size)
    val offsetColor = roles.mu
    val text =
        remember(bytes, offsetColor) {
            buildAnnotatedString {
                val shown = minOf(bytes.size, PREVIEW_ROWS * BYTES_PER_ROW)
                var offset = 0
                while (offset < shown) {
                    val end = minOf(offset + BYTES_PER_ROW, shown)
                    if (offset > 0) append("\n")
                    withStyle(SpanStyle(color = offsetColor)) { append("%04X".format(offset)) }
                    for (i in offset until end) append(" %02X".format(bytes[i]))
                    offset = end
                }
                if (shown < bytes.size) append(" \u2026")
            }
        }
    Text(
        text = text,
        style = NjType.mono,
        color = roles.tx,
        softWrap = false,
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .clearAndSetSemantics { contentDescription = spoken },
    )
}

@Composable
private fun LinkedRecords(
    view: DetailView,
    onOpenMessage: (Long) -> Unit,
) {
    if (view.links.isNotEmpty()) {
        DetailSection(title = stringResource(R.string.detail_links)) {
            NjGroup {
                view.links.forEachIndexed { index, link ->
                    if (index > 0) NjRowDivider()
                    LinkedRowItem(link, onOpenMessage)
                }
            }
        }
    }
    if (view.siblings.isNotEmpty()) {
        DetailSection(title = stringResource(R.string.detail_siblings)) {
            NjGroup {
                view.siblings.forEachIndexed { index, link ->
                    if (index > 0) NjRowDivider()
                    LinkedRowItem(link, onOpenMessage)
                }
            }
        }
    }
}

@Composable
private fun LinkedRowItem(
    row: LinkedRow,
    onOpenMessage: (Long) -> Unit,
) {
    NjListRow(title = row.title, supporting = row.caption, onClick = { onOpenMessage(row.id) })
}

/**
 * All bytes of the PDU, 8 on each line, on the card surface. A tap on a byte selects its decoded field, and the
 * bytes of the selected field have the accent fill. Bytes are labelled so TalkBack reads the offset rather than a
 * wall of hex.
 */
@Composable
private fun LinkedHexView(
    bytes: ByteArray,
    selected: DecodedNode?,
    onByte: (Int) -> Unit,
) {
    if (bytes.isEmpty()) return
    val roles = NjTheme.roles
    val scroll = rememberScrollState()
    val byteFormat = stringResource(R.string.detail_hex_byte)
    val selectLabel = stringResource(R.string.v2det_select_field)
    val byteDescription = { offsetText: String, byteText: String -> byteFormat.format(offsetText, byteText) }
    Column(
        modifier = Modifier.fillMaxWidth().horizontalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(NjSpacing.xs),
    ) {
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + BYTES_PER_ROW, bytes.size)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("%04X".format(offset), style = NjType.mono, color = roles.mu, modifier = Modifier.width(48.dp))
                for (i in offset until end) {
                    val inRange = selected != null && i >= selected.offset && i < selected.offset + selected.length
                    Box(
                        modifier =
                            Modifier
                                // 48 dp is the minimum touch target; the glyph stays small in the centre.
                                .size(48.dp)
                                .clip(NjShape.chip)
                                .background(if (inRange) roles.acc.copy(alpha = SELECTED_ALPHA) else Color.Transparent)
                                .clickable(role = Role.Button, onClickLabel = selectLabel) { onByte(i) }
                                .semantics {
                                    contentDescription = byteDescription("%04X".format(i), "%02X".format(bytes[i]))
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("%02X".format(bytes[i]), style = NjType.mono, color = roles.tx)
                    }
                }
            }
            offset = end
        }
    }
}

@Composable
private fun DecodedTree(
    nodes: List<DecodedNode>,
    selected: DecodedNode?,
    onSelect: (DecodedNode) -> Unit,
) {
    if (nodes.isEmpty()) return
    NjCard(padding = NjSpacing.s) {
        nodes.forEachIndexed { index, node ->
            val isGroup = node.depth == 0 && node.value == null
            if (index > 0 && node.depth == 0) NjRowDivider(Modifier.padding(vertical = NjSpacing.xs))
            val isSelected = selected === node
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(NjShape.chip)
                        .background(if (isSelected) NjTheme.roles.acc.copy(alpha = SELECTED_ALPHA) else Color.Transparent)
                        // Every field is a tap target, so it reaches 48 dp.
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onSelect(node) }
                        .padding(start = (node.depth * 16).dp + NjSpacing.s, end = NjSpacing.s, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = prettyName(node.name),
                        style =
                            if (isGroup) {
                                MaterialTheme.typography.titleSmall
                            } else {
                                MaterialTheme.typography.labelMedium
                            },
                        color =
                            if (node.error != null) {
                                NjTheme.roles.hi
                            } else if (isGroup) {
                                NjTheme.roles.tx
                            } else {
                                NjTheme.roles.mu
                            },
                    )
                    node.value?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = NjTheme.roles.tx,
                        )
                    }
                    node.error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = NjTheme.roles.hi)
                    }
                }
                if (node.length > 0) {
                    Spacer(Modifier.width(NjSpacing.s))
                    Text(
                        text =
                            if (node.length == 1) "${node.offset}" else "${node.offset}\u2013${node.offset + node.length - 1}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = NjTheme.roles.mu,
                    )
                }
            }
        }
    }
}

/** The fill of a selected byte or field: the accent, light enough for the text on it. */
private const val SELECTED_ALPHA = 0.24f

/** `user_data_header` / `userDataHeader` -> "User data header". */
private fun prettyName(name: String): String {
    val spaced = name.replace('_', ' ').replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").trim()
    return spaced.replaceFirstChar { it.uppercase() }
}

private fun copy(
    context: Context,
    text: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val clip = ClipData.newPlainText(context.getString(R.string.app_name), text)
    // Message text and hex are the user's private data: keep them out of the Android 13+ clipboard preview and
    // keyboard suggestions.
    clip.description.extras =
        PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    clipboard.setPrimaryClip(clip)
}

/**
 * Action glyphs bundled with the screen: a text arrow and a vertical ellipsis are read as punctuation by
 * TalkBack and do not mirror in RTL. The star is not a severity mark, so it is drawn here instead of borrowing
 * [dev.nightjar.app.ui.theme.SeverityTokens]. The overflow menu uses [NjOverflowMenu].
 */
private object ActionIcons {
    val Star: ImageVector by lazy {
        icon("Star") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 17.27f)
                lineTo(18.18f, 21f)
                lineTo(16.54f, 13.97f)
                lineTo(22f, 9.24f)
                lineTo(14.81f, 8.63f)
                lineTo(12f, 2f)
                lineTo(9.19f, 8.63f)
                lineTo(2f, 9.24f)
                lineTo(7.46f, 13.97f)
                lineTo(5.82f, 21f)
                close()
            }
        }
    }

    private fun icon(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector =
        ImageVector
            .Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
                autoMirror = autoMirror,
            ).apply(block)
            .build()
}

// ------------------------------------------------------------------ previews

@Preview(name = "detail light, on hold", heightDp = 1100)
@Composable
private fun DetailLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) {
        DetailContent(
            state = DetailUiState(loading = false, view = previewView()),
            researcher = false,
            snackbar = SnackbarHostState(),
            onBack = {},
            onAction = {},
            onOpenMessage = {},
            onExport = {},
        )
    }
}

@Preview(
    name = "detail dark, on hold, researcher",
    heightDp = 1100,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DetailDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        DetailContent(
            state = DetailUiState(loading = false, view = previewView()),
            researcher = true,
            snackbar = SnackbarHostState(),
            onBack = {},
            onAction = {},
            onOpenMessage = {},
            onExport = {},
        )
    }
}

@Preview(name = "detail dark, blocked sent message", heightDp = 1100, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailDarkSentPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) {
        DetailContent(
            state = DetailUiState(loading = false, view = previewSentView()),
            researcher = false,
            snackbar = SnackbarHostState(),
            onBack = {},
            onAction = {},
            onOpenMessage = {},
            onExport = {},
        )
    }
}

internal fun previewView(): DetailView =
    DetailView(
        id = 1,
        eventId = "e1",
        title = "Malformed WAP push: WSP header length is wrong",
        classId = ClassId.WAP_UNREADABLE,
        severity = Severity.HIGH,
        isQuarantined = false,
        isStarred = false,
        isReviewed = true,
        explanation =
            "NightJar cannot read this push message, because its header is wrong: WSP header length is wrong. " +
                "The cause can be a transmission fault or a message made to stop the phone service.",
        detections = emptyList(),
        facts = emptyList(),
        fateText = "NightJar blocked it",
        // Synthetic sender +10000004821 (TP-OA BCD 01 00 00 40 28 F1), never a real number.
        raw = byteArrayOf(0x00, 0x04, 0x0B, 0x91.toByte(), 0x01, 0x00, 0x00, 0x40, 0x28, 0xF1.toByte()),
        hex = "00040B910100004028F1",
        decoded =
            listOf(
                DecodedNode("tpdu", null, 0, 10, 0, null),
                DecodedNode("mt", "1", 0, 1, 1, null),
            ),
        trace = listOf(TraceRow("radio", "+0.000 ms", "newSms")),
        parts = emptyList(),
        partsWaiting = 0,
        purgeText = null,
        links = emptyList(),
        siblings = emptyList(),
        primary = PrimaryAction.BLOCK_LIKE_THIS,
        secondary = PrimaryAction.MARK_EXPECTED,
        canRelease = false,
        originator = "+10000004821",
        originatorText = "+1…821",
        packageName = null,
        text = null,
        family = ClassFamily.WAP,
        simLabel = "SIM 1",
        actionBadge = NjAction.BLOCK,
        senderLine = "From +1…821 · Fri 13 Nov, 21:14",
        evidence =
            listOf(
                DetailFact("PID", "0x00 · Normal", mono = true),
                DetailFact("DCS", "0x04 · 8-bit data", mono = true),
                DetailFact("UDL", "140", mono = true),
            ),
        addresses =
            listOf(
                DetailFact("SMSC", "+1…001", mono = true),
                DetailFact("SIM", "SIM 1 · SMS (CS)"),
            ),
        headers =
            listOf(
                DetailFact("Port", "2948", mono = true),
                DetailFact("Content type", "application/vnd.wap.sic", mono = true),
            ),
        policyData = "Block · Recommended",
        anomalies = listOf(AnomalyRow("WSP header length is wrong", Severity.HIGH, AnomalyCode.WSP_HLEN.wire())),
        extraMatches = emptyList(),
        timeline =
            listOf(
                TimelineStep("Phone service received it", "21:14:03", TimelineTone.INFO, label = "Received", data = "SMS (CS)"),
                TimelineStep(
                    "Classified as Malformed WAP push",
                    "21:14:03",
                    TimelineTone.INFO,
                    label = "Classified",
                    data = ClassId.WAP_UNREADABLE.name,
                ),
                TimelineStep("Rule action: Block", "21:14:03", TimelineTone.INFO, label = "Rule matched", data = "Block"),
                TimelineStep("NightJar blocked it", "21:14:03", TimelineTone.BLOCK, label = "Blocked", data = Fate.BLOCKED.name),
            ),
        buttons = detailButtonsFor(isQuarantined = false, releasable = false, direction = Direction.IN, fate = Fate.BLOCKED),
        outcome = MessageOutcome.BLOCKED,
        ruleAction = RuleAction.BLOCK,
        timeText = "Fri 13 Nov, 21:14",
        policyText = "The Recommended preset blocks this type of message.",
    )

/** A sent message with two delivery reports. A sent message has no action badge and no Block similar tile. */
internal fun previewSentView(): DetailView =
    previewView().copy(
        title = "Sent message",
        classId = ClassId.NORMAL,
        severity = Severity.INFO,
        isQuarantined = false,
        explanation = "You sent this message.",
        fateText = "Sent",
        anomalies = emptyList(),
        evidence = emptyList(),
        addresses = listOf(DetailFact("SMSC", "+1…001", mono = true), DetailFact("SIM", "SIM 1 · Sent (CS)")),
        headers = emptyList(),
        policyData = "",
        family = ClassFamily.OUTBOUND,
        actionBadge = null,
        senderLine = "Fri 13 Nov, 21:20",
        timeline =
            listOf(
                TimelineStep("Phone service sent it", "21:20:01", TimelineTone.INFO, label = "Sent", data = "Sent (CS)"),
                TimelineStep(
                    "Delivery report: pending",
                    "21:20:02",
                    TimelineTone.INFO,
                    linkId = 2,
                    label = "Delivery report",
                    data = "Pending",
                ),
                TimelineStep(
                    "Delivery report: delivered",
                    "21:20:09",
                    TimelineTone.OK,
                    linkId = 3,
                    label = "Delivery report",
                    data = "Delivered",
                ),
            ),
        buttons = detailButtonsFor(isQuarantined = false, releasable = false, direction = Direction.OUT, fate = Fate.SENT),
        outcome = MessageOutcome.SENT,
        ruleAction = null,
        originatorText = null,
        timeText = "Fri 13 Nov, 21:20",
        // A sent message has no policy line: the class actions apply to incoming messages only.
        policyText = "",
    )
