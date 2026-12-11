package dev.nightjar.app.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nightjar.app.R
import dev.nightjar.app.ui.components.windowWidth
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType

// The rows that the three onboarding screens share. A row has a label of three words or less and a value or one
// short data line. A full sentence goes only to the screen reader.

/** Above this font scale a row puts its value or its button under its label. */
private const val STACK_FONT_SCALE = 1.3f

/** Below this width (dp) a row has no space for a label and a button side by side. */
private const val NARROW_WIDTH_DP = 360

/** True when the font is large. */
@Composable
internal fun onboardingLargeFont(): Boolean = LocalDensity.current.fontScale > STACK_FONT_SCALE

/** True on a small phone. */
@Composable
internal fun onboardingNarrow(): Boolean = windowWidth() < NARROW_WIDTH_DP.dp

/**
 * A fact as a key and a value: the [key] at the start in the muted colour, the [value] at the end. With a large font
 * the value goes under the key. [description] is the full sentence for a screen reader; without it the screen reader
 * says "key: value".
 */
@Composable
internal fun OnboardingKeyValueRow(
    key: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    description: String? = null,
) {
    val roles = NjTheme.roles
    val valueStyle = if (mono) NjType.mono else NjType.body
    val spoken = description ?: stringResource(R.string.v2setup_row_a11y, key, value)
    val frame =
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp)
            .clearAndSetSemantics { contentDescription = spoken }
    if (onboardingLargeFont()) {
        Column(frame, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
            Text(key, style = NjType.body, color = roles.mu)
            Text(value, style = valueStyle, color = roles.tx)
        }
    } else {
        Row(frame, verticalAlignment = Alignment.CenterVertically) {
            Text(key, style = NjType.body, color = roles.mu, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(NjSpacing.sm))
            Text(value, style = valueStyle, color = roles.tx, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * A thing NightJar shows: a line [icon], the [title] and one short [data] line of codes. [description] is the full
 * sentence for a screen reader.
 */
@Composable
internal fun OnboardingFactRow(
    icon: ImageVector,
    title: String,
    data: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val roles = NjTheme.roles
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = NjSpacing.m, vertical = NjSpacing.s + 2.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = roles.mu, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(NjSpacing.rowGap))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = NjType.rowTitle, color = roles.tx)
            Text(data, style = NjType.mono, color = roles.mu)
        }
    }
}
