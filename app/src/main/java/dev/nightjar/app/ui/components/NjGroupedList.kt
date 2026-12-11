package dev.nightjar.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import dev.nightjar.app.ui.theme.NjShape
import dev.nightjar.app.ui.theme.NjSpacing
import dev.nightjar.app.ui.theme.NjTheme

/**
 * A grouped list: each item is its own filled surface, 2 dp from the next, with 26 dp corners at the outside of the group
 * and 6 dp corners between items. There is no card behind it and no divider line. Items are `s1` on a screen and `s2`
 * inside a sheet ([inSheet], or automatic inside [NjBottomSheet]).
 *
 * [itemKey] gives each item a stable identity, so a change in the list recomposes only the items that changed. An empty
 * list draws nothing. Do not put a grouped list inside a card. For a long or lazy list use [njGroupedItem] on the items
 * of a `LazyColumn` with `Arrangement.spacedBy(NjSpacing.groupGap)`.
 */
@Composable
fun <T> NjGroupedList(
    items: List<T>,
    modifier: Modifier = Modifier,
    inSheet: Boolean = LocalNjInSheet.current,
    itemKey: ((T) -> Any)? = null,
    itemContent: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) return
    CompositionLocalProvider(LocalNjInSheet provides inSheet) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(NjSpacing.groupGap)) {
            val count = items.size
            items.forEachIndexed { index, item ->
                key(itemKey?.invoke(item) ?: index) {
                    Box(Modifier.fillMaxWidth().njGroupedItem(index, count, inSheet)) { itemContent(item) }
                }
            }
        }
    }
}

/**
 * The surface of item [index] of [count] in a grouped list: the group shape for its position and the group fill. For the
 * items of a `LazyColumn`. Put it before `clickable`, so the ripple is clipped to the shape.
 */
@Composable
fun Modifier.njGroupedItem(
    index: Int,
    count: Int,
    inSheet: Boolean = LocalNjInSheet.current,
): Modifier {
    val roles = NjTheme.roles
    val shape = NjShape.grouped(index, count)
    return this.clip(shape).background(if (inSheet) roles.s2 else roles.s1)
}
