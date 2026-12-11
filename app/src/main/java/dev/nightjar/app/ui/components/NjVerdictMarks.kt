// The file is named for the group of functions it holds; NjVerdictKind is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nightjar.app.ui.theme.NJ_BADGE_TINT_ALPHA
import dev.nightjar.app.ui.theme.NjRoles
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSize
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme
import dev.nightjar.app.ui.theme.NjType
import dev.nightjar.contract.Severity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The verdict a mark shows. Each kind has its own drawn shape, so colour is never the only cue: [OK] a disc with a tick
 * (green), [INFO] a ring, [NOTE] a diamond, [WARN] a rounded triangle (amber), [BAD] a 12-point burst (red), [FAIL] a
 * cross in a ring (a check that did not run; neutral) and [NONE] a small dot.
 */
enum class NjVerdictKind {
    OK,
    INFO,
    NOTE,
    WARN,
    BAD,
    FAIL,
    NONE,
    ;

    /** True for amber and red, the two colours that the colour budget rations. */
    val rationed: Boolean get() = this == WARN || this == BAD

    companion object {
        /** Normal = ring, unusual = neutral diamond, suspicious = amber triangle, high = red burst. */
        fun fromSeverity(severity: Severity): NjVerdictKind =
            when (severity) {
                Severity.INFO -> INFO
                Severity.NOTABLE -> NOTE
                Severity.SUSPICIOUS -> WARN
                Severity.HIGH -> BAD
            }
    }
}

/** The colour of the shape of [kind]. Only [NjVerdictKind.OK], [NjVerdictKind.WARN] and [NjVerdictKind.BAD] have a hue. */
fun NjRoles.verdictColor(kind: NjVerdictKind): Color =
    when (kind) {
        NjVerdictKind.OK -> ok
        NjVerdictKind.WARN -> sus
        NjVerdictKind.BAD -> hi
        NjVerdictKind.INFO -> mu
        NjVerdictKind.NOTE -> tx
        NjVerdictKind.FAIL -> tx3
        NjVerdictKind.NONE -> controlOff
    }

@Composable
@ReadOnlyComposable
private fun inkOn(): Color = njCardColor()

private const val VIEW = 24f
private const val BURST_POINTS = 12
private const val BURST_OUTER = 10.5f
private const val BURST_INNER = 8.4f

/**
 * The drawn glyph of [kind] in a square of [size]. It is decorative when [contentDescription] is null: put the verdict
 * word beside it. The glyph is not mirrored in a right-to-left layout.
 */
@Composable
fun NjVerdictGlyph(
    kind: NjVerdictKind,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    val color = NjTheme.roles.verdictColor(kind)
    val ink = inkOn()
    val described =
        if (contentDescription != null) {
            Modifier.semantics { this.contentDescription = contentDescription }
        } else {
            Modifier
        }
    Canvas(modifier.size(size).then(described)) { drawVerdict(kind, color, ink) }
}

private fun DrawScope.drawVerdict(
    kind: NjVerdictKind,
    color: Color,
    ink: Color,
) {
    val u = this.size.minDimension / VIEW
    val c = Offset(this.size.width / 2f, this.size.height / 2f)

    fun at(
        x: Float,
        y: Float,
    ) = Offset(c.x + (x - VIEW / 2f) * u, c.y + (y - VIEW / 2f) * u)

    fun mark(top: Float) {
        drawLine(ink, at(12f, top), at(12f, top + 5f), strokeWidth = 2f * u, cap = StrokeCap.Round)
        drawCircle(ink, radius = 1.2f * u, center = at(12f, top + 8.4f))
    }
    when (kind) {
        NjVerdictKind.OK -> {
            drawCircle(color, radius = 10f * u, center = c)
            val tick =
                Path().apply {
                    moveTo(at(7.6f, 12.2f).x, at(7.6f, 12.2f).y)
                    lineTo(at(10.7f, 15.3f).x, at(10.7f, 15.3f).y)
                    lineTo(at(16.4f, 9.2f).x, at(16.4f, 9.2f).y)
                }
            drawPath(tick, ink, style = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        NjVerdictKind.WARN -> {
            val triangle =
                Path().apply {
                    moveTo(at(12f, 4.4f).x, at(12f, 4.4f).y)
                    lineTo(at(20.6f, 19.2f).x, at(20.6f, 19.2f).y)
                    lineTo(at(3.4f, 19.2f).x, at(3.4f, 19.2f).y)
                    close()
                }
            drawPath(triangle, color)
            drawPath(triangle, color, style = Stroke(2.6f * u, join = StrokeJoin.Round))
            mark(top = 8.6f)
        }

        NjVerdictKind.BAD -> {
            val burst = Path()
            for (i in 0 until BURST_POINTS * 2) {
                val r = (if (i % 2 == 0) BURST_OUTER else BURST_INNER) * u
                val a = PI * i / BURST_POINTS - PI / 2
                val x = c.x + r * cos(a).toFloat()
                val y = c.y + r * sin(a).toFloat()
                if (i == 0) burst.moveTo(x, y) else burst.lineTo(x, y)
            }
            burst.close()
            drawPath(burst, color)
            drawPath(burst, color, style = Stroke(1.2f * u, join = StrokeJoin.Round))
            mark(top = 6.6f)
        }

        NjVerdictKind.INFO -> {
            drawCircle(color, radius = 8f * u, center = c, style = Stroke(2f * u))
        }

        NjVerdictKind.NOTE -> {
            val diamond =
                Path().apply {
                    moveTo(at(12f, 3.6f).x, at(12f, 3.6f).y)
                    lineTo(at(20.4f, 12f).x, at(20.4f, 12f).y)
                    lineTo(at(12f, 20.4f).x, at(12f, 20.4f).y)
                    lineTo(at(3.6f, 12f).x, at(3.6f, 12f).y)
                    close()
                }
            drawPath(diamond, color)
            drawPath(diamond, color, style = Stroke(1.6f * u, join = StrokeJoin.Round))
        }

        NjVerdictKind.FAIL -> {
            drawCircle(color, radius = 9f * u, center = c, style = Stroke(1.8f * u))
            drawLine(color, at(8.6f, 8.6f), at(15.4f, 15.4f), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
            drawLine(color, at(15.4f, 8.6f), at(8.6f, 15.4f), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
        }

        NjVerdictKind.NONE -> {
            drawCircle(color, radius = 3f * u, center = c)
        }
    }
}

/**
 * The header badge: the one severity mark of a screen. A 48 dp circle filled with the verdict hue at 16 percent (neutral
 * `s3` for a kind without a hue), with a 26 dp [icon] in the hue or, without an icon, the drawn glyph of [kind].
 *
 * Use one per screen, in the header card. Amber and red here count as the top mark of the screen: do not add a second
 * amber or red badge or a verdict tag on the same screen.
 */
@Composable
fun NjSeverityBadge(
    kind: NjVerdictKind,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    contentDescription: String? = null,
) {
    val roles = NjTheme.roles
    val hue = roles.verdictColor(kind)
    val tinted = kind == NjVerdictKind.OK || kind.rationed
    if (kind.rationed) RecordSeverityUse(kind, NjSeverityRole.TOP_MARK)
    Box(
        modifier =
            modifier
                .size(NjSize.headerBadge)
                .clip(CircleShape)
                .background(if (tinted) hue.copy(alpha = NJ_BADGE_TINT_ALPHA) else roles.s3)
                .then(
                    if (contentDescription != null) {
                        Modifier.semantics { this.contentDescription = contentDescription }
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = if (tinted) hue else roles.tx, modifier = Modifier.size(NjSize.headerBadgeIcon))
        } else {
            NjVerdictGlyph(kind, size = NjSize.headerBadgeIcon)
        }
    }
}

/**
 * A verdict tag: the 16 dp glyph of [kind] and the verdict word [text] on a neutral `s3` pill. Only the glyph has the
 * colour; the text is always the main text colour. An amber or red tag counts as the top mark of its screen, so a screen
 * with a header badge in amber or red does not also show one.
 */
@Composable
fun NjVerdictTag(
    text: String,
    kind: NjVerdictKind,
    modifier: Modifier = Modifier,
) {
    if (text.isBlank()) return
    if (kind.rationed) RecordSeverityUse(kind, NjSeverityRole.TOP_MARK)
    NjTagRow(text = text, modifier = modifier) { NjVerdictGlyph(kind, size = 16.dp) }
}

/**
 * The leading verdict glyph of a list row, centred in the 40 dp lead column. A list may show any number of them. It is
 * decorative: the row text names the verdict.
 */
@Composable
fun NjRowLeadGlyph(
    kind: NjVerdictKind,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    if (kind.rationed) RecordSeverityUse(kind, NjSeverityRole.ROW_LEAD)
    Box(modifier.size(NjSize.leadIcon), contentAlignment = Alignment.Center) {
        NjVerdictGlyph(kind, size = size)
    }
}

/** A neutral tag: an optional leading mark and [text] in the main text colour on an `s3` pill. The text wraps. */
@Composable
internal fun NjTagRow(
    text: String,
    modifier: Modifier = Modifier,
    lead: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier =
            modifier
                .clip(NjShape.chip)
                .background(NjTheme.roles.s3)
                .heightIn(min = 26.dp)
                .padding(horizontal = NjSpacing.s + 2.dp, vertical = NjSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead != null) {
            lead()
            Spacer(Modifier.width(NjSpacing.xs + 2.dp))
        }
        Text(text = text, style = NjType.tag, color = NjTheme.roles.tx)
    }
}
