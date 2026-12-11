package dev.nightjar.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme

/**
 * Single-choice control of 2 to 4 equal-width options, 2 dp apart: 20 dp corners at the outside and 8 dp between
 * segments. The selected one is fully round, filled with the accent container and carries a check, so colour is never
 * the only cue. Use for presets and short either/or settings; use [NjChoiceSheet] for longer lists.
 */
@Composable
fun <T> NjSegmented(
    options: List<NjOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup().alpha(if (enabled) 1f else 0.5f),
        horizontalArrangement = Arrangement.spacedBy(NjSpacing.groupGap),
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option.value == selected
            val container = if (isSelected) NjTheme.roles.accContainer else NjTheme.roles.s2
            val content = if (isSelected) NjTheme.roles.acc else NjTheme.roles.tx
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(if (isSelected) NjShape.pill else NjShape.segment(index, options.size))
                        .background(container)
                        .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton) { onSelect(option.value) }
                        .padding(horizontal = NjSpacing.s),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSelected) {
                        Icon(NjIcons.Check, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(NjSpacing.xs))
                    }
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
