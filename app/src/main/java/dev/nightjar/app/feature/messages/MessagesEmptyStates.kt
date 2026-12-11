package dev.nightjar.app.feature.messages

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import dev.nightjar.app.R
import dev.nightjar.app.data.model.FeedChip
import dev.nightjar.app.data.model.FilterSpec
import dev.nightjar.app.ui.components.NjEmptyState
import dev.nightjar.app.ui.components.NjIcons
import dev.nightjar.app.ui.components.NjTonalButton
import dev.nightjar.contract.Fate

// The empty and error states of the Messages list. Each empty state names what the filter shows and, when a filter
// or a search hides the rows, gives the action that shows them again.

/** The action of an empty state. */
enum class FeedEmptyAction { NONE, CLEAR_FILTERS, CLEAR_SEARCH }

/** Why the list is empty. The first filter that explains the empty list decides, in the order of [feedEmptyKindOf]. */
enum class FeedEmptyKind(
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    val action: FeedEmptyAction,
) {
    ALL(R.string.ml_empty_all_title, R.string.ml_empty_all_body, FeedEmptyAction.NONE),
    SEARCH(R.string.ml_empty_search_title, R.string.ml_empty_search_body, FeedEmptyAction.CLEAR_SEARCH),
    HELD(R.string.ml_empty_held_title, R.string.ml_empty_held_body, FeedEmptyAction.CLEAR_FILTERS),
    BLOCKED(R.string.ml_empty_blocked_title, R.string.ml_empty_blocked_body, FeedEmptyAction.CLEAR_FILTERS),
    ATTENTION(R.string.ml_empty_attention_title, R.string.ml_empty_attention_body, FeedEmptyAction.CLEAR_FILTERS),
    STARRED(R.string.ml_empty_starred_title, R.string.ml_empty_starred_body, FeedEmptyAction.CLEAR_FILTERS),
    FILTER(R.string.ml_empty_filter_title, R.string.ml_empty_filter_body, FeedEmptyAction.CLEAR_FILTERS),
}

private val BLOCKED_FATES = setOf(Fate.BLOCKED, Fate.BLOCKLIST)

/**
 * The empty state for [spec]. A search wins, because the user typed it last. A spec with more than one filter gets
 * the general filter state, so the text never names one filter while another one hides the rows.
 */
fun feedEmptyKindOf(spec: FilterSpec): FeedEmptyKind {
    if (spec.isDefault) return FeedEmptyKind.ALL
    if (!spec.search.isNullOrBlank()) return FeedEmptyKind.SEARCH
    val unfiltered = FilterSpec(showDeliveryReports = spec.showDeliveryReports)
    return when (spec) {
        unfiltered.copy(chip = FeedChip.QUARANTINED) -> {
            FeedEmptyKind.HELD
        }

        unfiltered.copy(attentionOnly = true) -> {
            FeedEmptyKind.ATTENTION
        }

        unfiltered.copy(starredOnly = true) -> {
            FeedEmptyKind.STARRED
        }

        unfiltered.copy(fates = spec.fates) -> {
            if (spec.fates.isNotEmpty() && BLOCKED_FATES.containsAll(spec.fates)) FeedEmptyKind.BLOCKED else FeedEmptyKind.FILTER
        }

        else -> {
            FeedEmptyKind.FILTER
        }
    }
}

@Composable
internal fun FeedEmptyState(
    kind: FeedEmptyKind,
    onClearFilters: () -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val icon: ImageVector = if (kind == FeedEmptyKind.SEARCH) NjIcons.Search else NjIcons.Inbox
    NjEmptyState(
        title = stringResource(kind.title),
        modifier = modifier,
        spoken = stringResource(kind.body),
        icon = icon,
        action =
            when (kind.action) {
                FeedEmptyAction.NONE -> {
                    null
                }

                FeedEmptyAction.CLEAR_FILTERS -> {
                    { NjTonalButton(text = stringResource(R.string.ml_empty_clear_filters), onClick = onClearFilters) }
                }

                FeedEmptyAction.CLEAR_SEARCH -> {
                    { NjTonalButton(text = stringResource(R.string.ml_empty_clear_search), onClick = onClearSearch) }
                }
            },
    )
}

/** The list did not load: the cause in words and one action. */
@Composable
internal fun FeedErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NjEmptyState(
        title = stringResource(R.string.ml_error_title),
        modifier = modifier,
        spoken = stringResource(R.string.ml_error_body),
        icon = NjIcons.Warning,
        action = { NjTonalButton(text = stringResource(R.string.ml_error_retry), onClick = onRetry) },
    )
}
