// The file is named for the chips it holds; ChipKind is only a helper type of them.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.njCardColor
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType

/** What a tap on a [FilterChipItem] does, and how a screen reader names the chip. */
internal enum class ChipKind {
    /** One of several chips that can be on at the same time (type, severity). A checkbox for a screen reader. */
    TOGGLE,

    /** One chip of a group where one is on (date, quick chips). A radio button for a screen reader. */
    CHOICE,

    /** A condition of the filter with a cross. A tap removes it. */
    REMOVE,

    /** A plain button in the shape of a chip ("All 40", "Pick dates"). */
    ACTION,
}

/**
 * The chip of the Messages filter: the quick chips above the list, the removable conditions, and the choices of the
 * filter sheet. It draws 32 dp high inside a 48 dp touch target, with no outline: a selected chip has the accent
 * fill and the accent text. The label wraps at a large font size, so no label is cut. [count] is a number after the
 * label in monospace. [spoken] replaces the label for a screen reader. [actionLabel] names the tap of a
 * [ChipKind.REMOVE] chip.
 */
@Composable
internal fun FilterChipItem(
    label: String,
    selected: Boolean,
    kind: ChipKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: String? = null,
    spoken: String? = null,
    actionLabel: String? = null,
) {
    val roles = NjTheme.roles
    val container = if (selected) roles.accContainer else njCardColor()
    val content = if (selected) roles.acc else roles.tx
    val interaction = remember { MutableInteractionSource() }
    // The tap area is the 48 dp box. The ripple shows on the chip only.
    val tap =
        when (kind) {
            ChipKind.TOGGLE -> {
                Modifier.toggleable(
                    value = selected,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                )
            }

            ChipKind.CHOICE -> {
                Modifier.selectable(
                    selected = selected,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.RadioButton,
                    onClick = onClick,
                )
            }

            ChipKind.REMOVE, ChipKind.ACTION -> {
                Modifier.clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClickLabel = actionLabel,
                    role = Role.Button,
                    onClick = onClick,
                )
            }
        }
    Box(modifier = modifier.heightIn(min = NjSize.touchTarget).then(tap), contentAlignment = Alignment.Center) {
        Row(
            modifier =
                Modifier
                    .clip(NjShape.chip)
                    .background(container)
                    .indication(interaction, ripple())
                    .heightIn(min = NjSize.chip)
                    .padding(horizontal = ChipPaddingHorizontal, vertical = ChipPaddingVertical),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ChipGap),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = content,
                // No weight: the row of quick chips scrolls sideways and has no width limit.
                modifier = if (spoken != null) Modifier.semantics { contentDescription = spoken } else Modifier,
            )
            if (count != null) {
                // The number is in the spoken text of the chip.
                Text(
                    text = count,
                    style = NjType.mono,
                    color = if (selected) roles.acc else roles.mu,
                    maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            if (kind == ChipKind.REMOVE) {
                Icon(NjIcons.Close, contentDescription = null, tint = content, modifier = Modifier.size(ChipIcon))
            }
        }
    }
}

private val ChipPaddingHorizontal = 12.dp
private val ChipPaddingVertical = 6.dp
private val ChipGap = 6.dp
private val ChipIcon = 16.dp
