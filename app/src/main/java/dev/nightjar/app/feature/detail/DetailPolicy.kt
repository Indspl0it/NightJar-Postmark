package dev.nightjar.app.feature.detail

import androidx.annotation.StringRes
import dev.nightjar.app.R
import dev.nightjar.app.domain.text.ClassPolicy
import dev.nightjar.app.domain.text.PolicyAction
import dev.nightjar.app.feature.firewall.PresetId
import dev.nightjar.app.feature.firewall.effectivePreset
import dev.nightjar.app.feature.firewall.resolvedClassActions
import dev.nightjar.app.feature.firewall.toPresetId
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.RulesConfig

// The pure logic of the policy line in the Result section: what the active rules do with the type of a message
// now. It reads the same rule snapshot as the Protection screen and resolves it with the same functions, so the two
// screens cannot name a different action or a different preset.

/** What the active rules do with one message type now. */
data class DetailPolicy(
    val action: PolicyAction,
    /** The preset that the Protection screen shows as selected. CUSTOM when the rules are the user's own. */
    val preset: PresetId,
    /** False when the user turned off the Blocking switch: NightJar then holds and blocks nothing. */
    val enforced: Boolean,
) {
    /** True when the action is Hold or Block, but blocking is off, so the action does not apply to new messages. */
    val notEnforced: Boolean get() = !enforced && action != PolicyAction.ALLOW

    /** The policy for the copy. [presetName] is the name of [preset] on the Protection screen, null for CUSTOM. */
    fun toClassPolicy(presetName: String?): ClassPolicy = ClassPolicy(action, presetName)
}

/**
 * The policy action of a class action. Allow and "Allow and notify" are both Allow: the message is shown. Hold is
 * the QUARANTINE verdict. The Protection screen folds the four verdicts into its three segments in the same way.
 */
fun policyActionOf(verdict: Verdict): PolicyAction =
    when (verdict) {
        Verdict.ALLOW, Verdict.NOTIFY -> PolicyAction.ALLOW
        Verdict.QUARANTINE -> PolicyAction.HOLD
        Verdict.BLOCK -> PolicyAction.BLOCK
    }

/**
 * The policy for [classId] in the rule snapshot [config]. The action is the resolved class action (a class that
 * the snapshot does not name gets the action that the engine applies), and the preset is the one that fits the
 * class actions, as on the Protection screen. [blockingOn] is the user's Blocking switch.
 */
fun detailPolicyOf(
    config: RulesConfig,
    classId: ClassId,
    blockingOn: Boolean,
): DetailPolicy {
    val actions = resolvedClassActions(config)
    return DetailPolicy(
        action = policyActionOf(actions[classId] ?: Verdict.ALLOW),
        preset = effectivePreset(config.preset.toPresetId(), actions),
        enforced = blockingOn,
    )
}

/**
 * True when the Result section shows a policy line. The class actions apply to incoming messages only, and a
 * delivery report is a record about a sent message, so a sent message and a report have no policy line.
 */
fun hasClassPolicy(
    direction: Direction,
    outcome: MessageOutcome,
): Boolean = direction == Direction.IN && outcome != MessageOutcome.REPORT

/** The name of [preset] as the Protection screen shows it, or null for CUSTOM: the rules are then the user's own. */
@StringRes
fun presetNameRes(preset: PresetId): Int? =
    when (preset) {
        PresetId.MONITOR -> R.string.preset_monitor
        PresetId.RECOMMENDED -> R.string.preset_recommended
        PresetId.STRICT -> R.string.preset_strict
        PresetId.QUARANTINE -> R.string.preset_quarantine
        PresetId.CUSTOM -> null
    }
