package dev.nightjar.app.feature.messages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import dev.nightjar.app.R
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.domain.ClassRegistry
import dev.nightjar.app.domain.text.genericTitle
import dev.nightjar.app.domain.text.simDisplay
import dev.nightjar.app.ui.text.LocalStrings
import dev.nightjar.app.ui.theme.SeverityTokens
import dev.nightjar.contract.Direction
import java.time.LocalDate

// The texts of the Messages filter: one place, so a condition has the same words on its chip above the list and in
// the filter sheet.

/** The name of a date preset. */
@Composable
internal fun presetLabel(preset: DatePreset): String =
    stringResource(
        when (preset) {
            DatePreset.ANY -> R.string.filter_date_any
            DatePreset.TODAY -> R.string.filter_date_today
            DatePreset.THIS_WEEK -> R.string.ml_sheet_date_week
            DatePreset.THIS_MONTH -> R.string.ml_sheet_date_month
            DatePreset.LAST_7_DAYS -> R.string.filter_date_7d
            DatePreset.LAST_30_DAYS -> R.string.filter_date_30d
        },
    )

/** The dates of a filter as text: "Today", "13 Nov", "Nov 2026", "27 – 30 Nov". */
@Composable
internal fun dateLabelText(
    label: DateLabel,
    today: LocalDate,
): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (label) {
        is DateLabel.Preset -> {
            presetLabel(label.preset)
        }

        is DateLabel.Day -> {
            remember(label, today, locale) { dayText(label.day, today, locale) }
        }

        is DateLabel.Month -> {
            remember(label, locale) { monthText(label.month, locale) }
        }

        is DateLabel.Range -> {
            val (first, last) = remember(label, today, locale) { rangeTexts(label.start, label.end, today, locale) }
            stringResource(R.string.v2msg_span, first, last)
        }

        is DateLabel.From -> {
            stringResource(R.string.ml_chip_date_from, remember(label, today, locale) { dayText(label.day, today, locale) })
        }

        is DateLabel.Until -> {
            stringResource(R.string.ml_chip_date_until, remember(label, today, locale) { dayText(label.day, today, locale) })
        }
    }
}

/** The text of the chip of [filter], a condition of [spec]. */
@Composable
internal fun activeFilterLabel(
    filter: ActiveFilter,
    spec: FilterSpec,
    calendar: FeedCalendar,
): String {
    val strings = LocalStrings.current
    return when (filter) {
        ActiveFilter.Date -> {
            dateLabelOf(spec, calendar)?.let { dateLabelText(it, calendar.today) } ?: stringResource(R.string.filter_date)
        }

        is ActiveFilter.Type -> {
            strings.genericTitle(ClassRegistry.of(filter.classId).titleKey)
        }

        is ActiveFilter.Sim -> {
            strings.simDisplay(filter.slot, carrierName = null)
        }

        is ActiveFilter.Subscription -> {
            stringResource(R.string.ml_chip_subscription, filter.subId)
        }

        is ActiveFilter.Outcome -> {
            stringResource(fateLabel(filter.outcome))
        }

        is ActiveFilter.SeverityIs -> {
            SeverityTokens.label(filter.severity)
        }

        ActiveFilter.Starred -> {
            stringResource(R.string.ml_chip_starred)
        }

        ActiveFilter.ToReview -> {
            stringResource(R.string.ml_chip_to_review)
        }

        ActiveFilter.Attention -> {
            stringResource(R.string.home_needs_attention)
        }

        is ActiveFilter.DirectionIs -> {
            stringResource(if (filter.direction == Direction.OUT) R.string.filter_outbound else R.string.filter_inbound)
        }

        is ActiveFilter.Sender -> {
            stringResource(R.string.ml_chip_sender, filter.query)
        }

        is ActiveFilter.Port -> {
            stringResource(R.string.ml_chip_port, filter.port)
        }

        is ActiveFilter.ContentType -> {
            filter.query
        }

        is ActiveFilter.App -> {
            stringResource(R.string.ml_chip_app, filter.query)
        }

        ActiveFilter.Other -> {
            stringResource(R.string.ml_chip_other)
        }
    }
}
