package dev.nightjar.app.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjVerdict
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.contract.Severity

// ------------------------------------------------------------------ buttons

/**
 * The single most important action on a screen: at most one per screen. Filled with the accent. [destructive] does not
 * change the colour: no action is red, and a risky action gets a confirm step instead.
 */
@Suppress("UNUSED_PARAMETER") // `destructive` stays for the callers; it no longer changes the colour.
@Composable
fun NjPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    destructive: Boolean = false,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(),
    ) {
        ButtonContent(text, icon)
    }
}

/** A secondary action. Tonal fill. */
@Composable
fun NjTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled) {
        ButtonContent(text, icon)
    }
}

/**
 * A risky action on a screen (Block similar, Delete): a neutral `s3` fill with the main text colour. It is not red:
 * red is kept for severity marks. An action that cannot be undone asks in a [NjDialog] first.
 */
@Composable
fun NjDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val roles = NjTheme.roles
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = roles.s3, contentColor = roles.tx),
    ) {
        ButtonContent(text, icon)
    }
}

/** A low-emphasis action (Cancel, Learn more). No fill, text in the accent. [destructive] does not change the colour. */
@Suppress("UNUSED_PARAMETER") // `destructive` stays for the callers; it no longer changes the colour.
@Composable
fun NjTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(),
    ) {
        Text(text)
    }
}

@Composable
private fun ButtonContent(
    text: String,
    icon: ImageVector?,
) {
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(NjSpacing.s))
    }
    Text(text)
}

// ------------------------------------------------------------------ chips

/**
 * Non-interactive label chip, fully round, neutral `s3` by default. Do not pass a severity colour as [container] or
 * [content]: use [NjVerdictTag] for a verdict, so only its glyph has the colour.
 */
@Composable
fun NjChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier =
            modifier
                .clip(NjShape.chip)
                .background(container)
                .heightIn(min = 26.dp)
                .padding(horizontal = NjSpacing.s + 2.dp, vertical = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(NjSpacing.xs))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = content)
    }
}

/**
 * Outcome chip: a neutral `s3` tag with an icon for [verdict] (hidden, suspicious, on hold, info). Only the icon has a
 * colour, and only for suspicious; the text is always the main text colour.
 */
@Composable
fun NjVerdictChip(
    text: String,
    verdict: NjVerdict,
    modifier: Modifier = Modifier,
) {
    val tone = NjTheme.colors.of(verdict)
    val icon =
        when (verdict) {
            NjVerdict.HIDDEN -> NjIcons.Diamond
            NjVerdict.SUSPICIOUS -> NjIcons.Warning
            NjVerdict.QUARANTINED -> NjIcons.Lock
            NjVerdict.INFO -> NjIcons.Info
        }
    NjTagRow(text = text, modifier = modifier) {
        Icon(icon, contentDescription = null, tint = tone.accent, modifier = Modifier.size(16.dp))
    }
}

/** [NjVerdictChip] for a contract [Severity], using the severity's own label. */
@Composable
fun NjVerdictChip(
    severity: Severity,
    modifier: Modifier = Modifier,
) {
    NjVerdictChip(
        text =
            dev.nightjar.app.ui.theme.SeverityTokens
                .label(severity),
        verdict = NjVerdict.fromSeverity(severity),
        modifier = modifier,
    )
}

/** A horizontally scrolling row of filter chips. Multi-select: [selected] is the set of active values. */
@Composable
fun <T> NjFilterChips(
    options: List<NjOption<T>>,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
    ) {
        val roles = NjTheme.roles
        val colors =
            FilterChipDefaults.filterChipColors(
                containerColor = roles.s2,
                labelColor = roles.tx,
                selectedContainerColor = roles.accContainer,
                selectedLabelColor = roles.acc,
            )
        options.forEach { option ->
            key(option.value) {
                // No outline: selection changes the fill. The chip draws 32 dp high inside a 48 dp touch target.
                FilterChip(
                    selected = option.value in selected,
                    onClick = { onToggle(option.value) },
                    label = { Text(option.label, maxLines = 1) },
                    shape = NjShape.pill,
                    colors = colors,
                    border = null,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ text fields

/**
 * Pill-shaped search box with a leading magnifier and a clear button once there is text. [leading] replaces the
 * magnifier, for example with a Back button while the search is in use. [trailing] is a control after the clear
 * button, for example the menu of the screen.
 */
@Suppress("ComposableLambdaParameterNaming") // Optional slots, not the main content. Callers pass them by name.
@Composable
fun NjSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = leading ?: { Icon(NjIcons.Search, contentDescription = null) },
        trailingIcon =
            if (value.isNotEmpty() || trailing != null) {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (value.isNotEmpty()) {
                            IconButton(onClick = { onValueChange("") }) {
                                Icon(NjIcons.Close, contentDescription = stringResource(R.string.nj_cmp_search_clear))
                            }
                        }
                        trailing?.invoke()
                    }
                }
            } else {
                null
            },
        singleLine = true,
        shape = NjShape.pill,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
            ),
    )
}

/**
 * Standard text field: filled `s2`, 14 dp corners, no outline and no underline, with an optional [supporting] line under
 * it. With [isError] the supporting line gets a warning icon and a heavier weight; it is never red. TalkBack still
 * announces the error.
 */
@Composable
fun NjTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val roles = NjTheme.roles
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        supportingText =
            if (supporting != null) {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isError) {
                            Icon(NjIcons.Warning, contentDescription = null, tint = roles.tx, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(NjSpacing.xs))
                        }
                        Text(
                            supporting,
                            style =
                                if (isError) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                            color = if (isError) roles.tx else roles.mu,
                        )
                    }
                }
            } else {
                null
            },
        isError = isError,
        singleLine = singleLine,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        shape = NjShape.field,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = roles.s2,
                unfocusedContainerColor = roles.s2,
                disabledContainerColor = roles.s2,
                errorContainerColor = roles.s2,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                focusedLabelColor = roles.acc,
                unfocusedLabelColor = roles.mu,
                errorLabelColor = roles.tx,
                errorCursorColor = roles.acc,
            ),
    )
}

// ------------------------------------------------------------------ overlays

/**
 * Modal bottom sheet with an optional [title]. Content scrolls if it is taller than the sheet. Dismiss with a swipe, the
 * scrim or back; always call [onDismiss] to hide it. With [dismissible] false the sheet stays open until the caller
 * removes it. [footer] stays at the bottom of the sheet while the content scrolls, for the buttons of a long sheet.
 * [scrollState] is the scroll position of the content; a caller passes its own to read it or to start scrolled.
 */
@Suppress("ComposableLambdaParameterNaming") // `footer` is an optional slot, not the main content.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NjBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    dismissible: Boolean = true,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    // With [dismissible] false, a swipe, a scrim tap and Back cannot hide the sheet (the caller would refuse the
    // dismiss, and a hidden sheet would leave an invisible modal on the screen).
    val canHide by rememberUpdatedState(dismissible)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState =
            rememberModalBottomSheetState(
                skipPartiallyExpanded = true,
                confirmValueChange = { value -> canHide || value != SheetValue.Hidden },
            ),
        sheetGesturesEnabled = dismissible,
        shape = NjShape.sheet,
        containerColor = NjTheme.roles.s1,
        scrimColor = NjTheme.roles.scrim,
        tonalElevation = 0.dp,
    ) {
        CompositionLocalProvider(LocalNjInSheet provides true) {
            Column(Modifier.navigationBarsPadding()) {
                Column(
                    // Without a footer the content keeps its own height. With one, the content gets the height that
                    // the footer leaves, and scrolls in it.
                    modifier =
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(scrollState)
                            .padding(bottom = if (footer == null) NjSpacing.m else 0.dp),
                ) {
                    if (title != null) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            modifier =
                                Modifier
                                    .padding(horizontal = NjSpacing.m)
                                    .padding(bottom = NjSpacing.s)
                                    .semantics { heading() },
                        )
                    }
                    content()
                }
                footer?.invoke(this)
            }
        }
    }
}

/** A bottom sheet that lists [options] as radio rows; tapping one calls [onSelect] (the caller closes the sheet). */
@Composable
fun <T> NjChoiceSheet(
    title: String,
    options: List<NjOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    NjBottomSheet(onDismiss = onDismiss, title = title) {
        options.forEach { option ->
            NjChoiceRow(
                title = option.label,
                supporting = option.supporting,
                selected = option.value == selected,
                onSelect = { onSelect(option.value) },
            )
        }
    }
}

/**
 * Confirmation / form dialog on `s2` with 28 dp corners. [text] is a plain message; [content] adds a form below it.
 * [destructive] does not make the confirm button red: the title and the text say what cannot be undone. Pass
 * [dismissText] = null for a single-button acknowledgement.
 */
@Composable
fun NjDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    dismissText: String? = stringResource(R.string.action_cancel),
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        shape = NjShape.largeContainer,
        containerColor = NjTheme.roles.s2,
        titleContentColor = NjTheme.roles.tx,
        textContentColor = NjTheme.roles.mu,
        tonalElevation = 0.dp,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text =
            if (text != null || content != null) {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
                        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium)
                        content?.invoke(this)
                    }
                }
            } else {
                null
            },
        confirmButton = {
            NjTextButton(text = confirmText, onClick = onConfirm, enabled = confirmEnabled, destructive = destructive)
        },
        dismissButton =
            if (dismissText != null) {
                { NjTextButton(text = dismissText, onClick = onDismiss) }
            } else {
                null
            },
    )
}

/** Caption under a control, 13 sp, in the secondary text colour. */
@Composable
fun NjCaption(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Preview(name = "Danger and top bar buttons dark", widthDp = 360)
@Composable
private fun NjDangerButtonDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { NjDangerButtonSample() }
}

@Preview(name = "Danger and top bar buttons light", widthDp = 360)
@Composable
private fun NjDangerButtonLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { NjDangerButtonSample() }
}

@Composable
private fun NjDangerButtonSample() {
    Row(
        modifier = Modifier.background(NjTheme.roles.bg).padding(NjSpacing.m),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NjDangerButton(text = stringResource(R.string.home_action_block_similar), onClick = {})
        NjTopBarIconButton(icon = NjIcons.Search, contentDescription = stringResource(R.string.home_search_messages), onClick = {})
        NjTopBarIconButton(icon = NjIcons.Tune, contentDescription = stringResource(R.string.home_filter_messages), onClick = {})
    }
}
