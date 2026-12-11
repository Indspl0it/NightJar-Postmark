package dev.nightjar.app.ui.components

import androidx.compose.ui.graphics.Color
import dev.nightjar.app.R
import dev.nightjar.app.ui.theme.NjRoles

/** What Nightjar does with a class of message (redesign 7.1): let it through, hold it, or block it. */
enum class NjAction { ALLOW, HOLD, BLOCK }

/**
 * The colour of an action mark: always the main text colour. Allow, Hold and Block are action states, not severities,
 * so they have no green, amber or red. The icon and the word tell them apart.
 */
@Suppress("UNUSED_PARAMETER") // `action` stays for the callers; every action has the same neutral colour.
internal fun njActionColor(
    roles: NjRoles,
    action: NjAction,
): Color =
    roles.tx

/** The label resource of an action. */
internal fun njActionLabelRes(action: NjAction): Int =
    when (action) {
        NjAction.ALLOW -> R.string.nj_cmp_action_allow
        NjAction.HOLD -> R.string.nj_cmp_action_hold
        NjAction.BLOCK -> R.string.nj_cmp_action_block
    }
