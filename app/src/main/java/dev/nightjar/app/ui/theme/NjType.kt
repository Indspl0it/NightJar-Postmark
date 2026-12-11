package dev.nightjar.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

/**
 * A text style in the Android system font. Every style has tabular numerals (`tnum`), so numbers that change keep their
 * width, no letter spacing, and a text direction that follows the content.
 */
private fun style(
    size: Int,
    line: Int,
    weight: FontWeight = FontWeight.Normal,
    family: FontFamily = FontFamily.Default,
) = TextStyle(
    fontFamily = family,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum",
    textDirection = TextDirection.Content,
)

/**
 * The type scale by purpose. Weights 400 and 500 only, sentence case, no upper-case label style. 13 sp is the minimum
 * for a label; only [chartAxis] is smaller. [mono] is for hex, codes, identifiers and raw data only.
 */
object NjType {
    /** 28/34: screen headline and large title. */
    val headline = style(28, 34)

    /** 22/28: title of a top bar. */
    val topTitle = style(22, 28)

    /** 22/28 medium: title of a header card. */
    val heroTitle = style(22, 28, FontWeight.Medium)

    /** 18/24 medium: title of a sheet, a dialog and a full-screen state. */
    val sheetTitle = style(18, 24, FontWeight.Medium)

    /** 15/20 medium: title of a card. */
    val cardTitle = style(15, 20, FontWeight.Medium)

    /** 15/20 medium: title of a list row. */
    val rowTitle = cardTitle

    /** 14/20 medium: button label. */
    val button = style(14, 20, FontWeight.Medium)

    /** 15/20: long body text. */
    val bodyLarge = style(15, 20)

    /** 14/20: body. */
    val body = style(14, 20)

    /** 13/18: sub-line under a title, and the supporting text of a row. */
    val sub = style(13, 18)

    /** 14/20 medium: section label. */
    val section = style(14, 20, FontWeight.Medium)

    /** 13/18: aside or link beside a section label. */
    val sectionAside = sub

    /** 14/20 medium: chip and segment. Selection changes the fill, not the weight. */
    val chip = button

    /** 13/18 medium: tag and compact button label. */
    val tag = style(13, 18, FontWeight.Medium)

    /** 13/16 medium: navigation label. */
    val navLabel = style(13, 16, FontWeight.Medium)

    /** 11/14: chart axis ticks. Use few of them. */
    val chartAxis = style(11, 14)

    /** 13/18 monospace: hex, codes, identifiers and raw data. */
    val mono = style(13, 18, family = FontFamily.Monospace)

    /** 34/38: large number in a tile or a header. */
    val bigNumber = style(34, 38)

    /** 24/28: value of a stat tile. */
    val statValue = style(24, 28)
}
