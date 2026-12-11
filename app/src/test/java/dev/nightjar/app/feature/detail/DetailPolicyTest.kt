package dev.nightjar.app.feature.detail

import dev.nightjar.app.R
import dev.nightjar.app.domain.text.ClassPolicy
import dev.nightjar.app.domain.text.PolicyAction
import dev.nightjar.app.feature.firewall.FirewallUiState
import dev.nightjar.app.feature.firewall.PresetId
import dev.nightjar.app.feature.firewall.firewallRows
import dev.nightjar.app.feature.firewall.resolvedClassActions
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Direction
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.Preset
import dev.nightjar.rules.Presets
import dev.nightjar.rules.RulesConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The policy of the Result section: the action and the preset come from the rule snapshot of the Protection screen. */
class DetailPolicyTest {
    private fun preset(preset: Preset): RulesConfig = Presets.apply(preset, RulesConfig.DEFAULT)

    @Test
    fun `each verdict maps to its policy action`() {
        assertEquals(PolicyAction.ALLOW, policyActionOf(Verdict.ALLOW))
        // "Allow and notify" shows the message: it is Allow.
        assertEquals(PolicyAction.ALLOW, policyActionOf(Verdict.NOTIFY))
        assertEquals(PolicyAction.HOLD, policyActionOf(Verdict.QUARANTINE))
        assertEquals(PolicyAction.BLOCK, policyActionOf(Verdict.BLOCK))
    }

    @Test
    fun `the action of every class is the action of the engine in every preset`() {
        for (name in listOf(Preset.MONITOR, Preset.RECOMMENDED, Preset.STRICT, Preset.QUARANTINE)) {
            val config = preset(name)
            for (classId in ClassId.entries) {
                val policy = detailPolicyOf(config, classId, blockingOn = true)
                assertEquals(policyActionOf(config.classAction(classId)), policy.action, "$name $classId")
            }
        }
    }

    @Test
    fun `the action is the action that the Protection screen shows for the type`() {
        for (name in listOf(Preset.MONITOR, Preset.RECOMMENDED, Preset.STRICT, Preset.QUARANTINE)) {
            val config = preset(name)
            val protection = FirewallUiState(rows = firewallRows(resolvedClassActions(config)))
            for (row in protection.rows) {
                val policy = detailPolicyOf(config, row.classId, blockingOn = true)
                assertEquals(policyActionOf(protection.action(row.classId)), policy.action, "$name ${row.classId}")
            }
        }
    }

    @Test
    fun `a preset keeps its name and the Monitor preset allows every type`() {
        assertEquals(PresetId.MONITOR, detailPolicyOf(preset(Preset.MONITOR), ClassId.WAP_CP, true).preset)
        assertEquals(PresetId.RECOMMENDED, detailPolicyOf(preset(Preset.RECOMMENDED), ClassId.WAP_CP, true).preset)
        assertEquals(PresetId.STRICT, detailPolicyOf(preset(Preset.STRICT), ClassId.WAP_CP, true).preset)
        assertEquals(PresetId.QUARANTINE, detailPolicyOf(preset(Preset.QUARANTINE), ClassId.WAP_CP, true).preset)
        for (classId in ClassId.entries) {
            assertEquals(PolicyAction.ALLOW, detailPolicyOf(preset(Preset.MONITOR), classId, true).action, classId.name)
        }
    }

    @Test
    fun `a changed class action gives the new action and the Custom preset`() {
        val base = preset(Preset.MONITOR)
        val held = base.withClassAction(ClassId.WAP_CP, Verdict.QUARANTINE)
        val blocked = base.withClassAction(ClassId.WAP_CP, Verdict.BLOCK)
        val notified = base.withClassAction(ClassId.WAP_CP, Verdict.NOTIFY)
        assertEquals(DetailPolicy(PolicyAction.HOLD, PresetId.CUSTOM, enforced = true), detailPolicyOf(held, ClassId.WAP_CP, true))
        assertEquals(DetailPolicy(PolicyAction.BLOCK, PresetId.CUSTOM, enforced = true), detailPolicyOf(blocked, ClassId.WAP_CP, true))
        assertEquals(DetailPolicy(PolicyAction.ALLOW, PresetId.CUSTOM, enforced = true), detailPolicyOf(notified, ClassId.WAP_CP, true))
        // Another type of the same snapshot keeps its action, and the preset is Custom for it too.
        assertEquals(DetailPolicy(PolicyAction.ALLOW, PresetId.CUSTOM, enforced = true), detailPolicyOf(held, ClassId.WAP_DM, true))
    }

    @Test
    fun `a stored preset name that does not fit the class actions is Custom`() {
        val recommended = preset(Preset.RECOMMENDED)
        val mislabelled =
            RulesConfig(
                recommended.schema,
                recommended.revision,
                Preset.STRICT,
                recommended.classActions,
                recommended.rules,
                emptyList(),
                emptyList(),
                RulesConfig.SUPL_GRACE_MIN_FLOOR,
            )
        // The check is the one of the Protection screen: the same snapshot gives the same preset on both screens.
        val expected =
            if (Presets.classActions(Preset.STRICT) == Presets.classActions(Preset.RECOMMENDED)) PresetId.STRICT else PresetId.CUSTOM
        assertEquals(expected, detailPolicyOf(mislabelled, ClassId.WAP_CP, true).preset)
    }

    @Test
    fun `an unreadable SMS that the snapshot does not name is held outside Monitor`() {
        val recommended = preset(Preset.RECOMMENDED)
        val old =
            RulesConfig(
                recommended.schema,
                recommended.revision,
                recommended.preset,
                recommended.classActions - ClassId.UNREADABLE_SMS,
                recommended.rules,
                emptyList(),
                emptyList(),
                RulesConfig.SUPL_GRACE_MIN_FLOOR,
            )
        val policy = detailPolicyOf(old, ClassId.UNREADABLE_SMS, true)
        assertEquals(PolicyAction.HOLD, policy.action)
        assertEquals(PresetId.RECOMMENDED, policy.preset)
        assertEquals(PolicyAction.ALLOW, detailPolicyOf(RulesConfig.DEFAULT, ClassId.UNREADABLE_SMS, true).action)
    }

    @Test
    fun `the blocking switch does not change the action, it marks the policy as not enforced`() {
        val config = preset(Preset.MONITOR).withClassAction(ClassId.WAP_CP, Verdict.BLOCK)
        val on = detailPolicyOf(config, ClassId.WAP_CP, blockingOn = true)
        val off = detailPolicyOf(config, ClassId.WAP_CP, blockingOn = false)
        assertEquals(PolicyAction.BLOCK, off.action)
        assertFalse(on.notEnforced)
        assertTrue(off.notEnforced)
        // Allow needs no blocking: there is nothing that the switch stops.
        assertFalse(detailPolicyOf(config, ClassId.WAP_DM, blockingOn = false).notEnforced)
    }

    @Test
    fun `the class policy for the copy has the action and the preset name`() {
        val policy = DetailPolicy(PolicyAction.HOLD, PresetId.STRICT, enforced = true)
        assertEquals(ClassPolicy(PolicyAction.HOLD, "Strict"), policy.toClassPolicy("Strict"))
        // The user's own rules have no preset name.
        assertEquals(ClassPolicy(PolicyAction.HOLD, null), policy.copy(preset = PresetId.CUSTOM).toClassPolicy(null))
    }

    @Test
    fun `each preset has the name of the Protection screen and Custom has none`() {
        assertEquals(R.string.preset_monitor, presetNameRes(PresetId.MONITOR))
        assertEquals(R.string.preset_recommended, presetNameRes(PresetId.RECOMMENDED))
        assertEquals(R.string.preset_strict, presetNameRes(PresetId.STRICT))
        assertEquals(R.string.preset_quarantine, presetNameRes(PresetId.QUARANTINE))
        assertNull(presetNameRes(PresetId.CUSTOM))
    }

    @Test
    fun `only an incoming message that is not a delivery report has a policy line`() {
        assertTrue(hasClassPolicy(Direction.IN, MessageOutcome.SHOWN))
        assertTrue(hasClassPolicy(Direction.IN, MessageOutcome.ON_HOLD))
        assertTrue(hasClassPolicy(Direction.IN, MessageOutcome.BLOCKED))
        assertTrue(hasClassPolicy(Direction.IN, MessageOutcome.RELEASED))
        assertTrue(hasClassPolicy(Direction.IN, MessageOutcome.NOT_SHOWN))
        assertFalse(hasClassPolicy(Direction.IN, MessageOutcome.REPORT))
        assertFalse(hasClassPolicy(Direction.OUT, MessageOutcome.SENT))
        assertFalse(hasClassPolicy(Direction.OUT, MessageOutcome.BLOCKED))
    }
}
