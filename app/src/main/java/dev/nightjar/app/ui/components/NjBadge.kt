package dev.nightjar.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.nightjar.app.core.settings.ThemeMode
import dev.nightjar.app.ui.theme.NjRoles
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.PreviewTheme
import dev.nightjar.app.ui.theme.SeverityTokens
import dev.nightjar.contract.Severity

/**
 * The colour of the glyph of a severity: normal = `mu`, unusual = `tx` (neutral, heavier), suspicious = `sus` (amber),
 * high = `hi` (red). For a glyph only: never colour text, a fill or a border with it.
 */
internal fun severityColor(
    roles: NjRoles,
    severity: Severity,
): Color =
    when (severity) {
        Severity.INFO -> roles.mu
        Severity.NOTABLE -> roles.tx
        Severity.SUSPICIOUS -> roles.sus
        Severity.HIGH -> roles.hi
    }

/** The fill of a badge or tag: always the neutral `s3`. [color] is not used: a fill never carries a severity colour. */
@Suppress("UNUSED_PARAMETER") // `color` stays for the callers; the fill is neutral.
internal fun badgeContainer(
    roles: NjRoles,
    color: Color,
): Color = roles.s3

/**
 * A tag: [text] in 13 sp medium in the main text colour on a neutral `s3` pill. Only the [icon] takes [color]; without
 * an icon the tag is fully neutral. It is not a button. Pass an [icon] whenever two tags differ in meaning, so the shape
 * of the icon carries the difference.
 */
@Composable
fun NjBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Row(
        modifier =
            modifier
                .clip(NjShape.chip)
                .background(badgeContainer(NjTheme.roles, color))
                .heightIn(min = 26.dp)
                .padding(horizontal = NjSpacing.s + 2.dp, vertical = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(NjSpacing.xs + 2.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = NjTheme.roles.tx)
    }
}

/** A verdict tag for a [severity]: the drawn severity glyph in its colour and the severity word in the main text colour. */
@Composable
fun NjBadge(
    severity: Severity,
    modifier: Modifier = Modifier,
) {
    NjVerdictTag(text = SeverityTokens.label(severity), kind = NjVerdictKind.fromSeverity(severity), modifier = modifier)
}

@Composable
private fun PreviewBadges() {
    Row(Modifier.padding(NjSpacing.m), horizontalArrangement = Arrangement.spacedBy(NjSpacing.s)) {
        Severity.entries.forEach { NjBadge(it) }
    }
}

@Preview(name = "Badge dark")
@Composable
private fun NjBadgeDarkPreview() {
    PreviewTheme(themeMode = ThemeMode.DARK) { PreviewBadges() }
}

@Preview(name = "Badge light")
@Composable
private fun NjBadgeLightPreview() {
    PreviewTheme(themeMode = ThemeMode.LIGHT) { PreviewBadges() }
}
