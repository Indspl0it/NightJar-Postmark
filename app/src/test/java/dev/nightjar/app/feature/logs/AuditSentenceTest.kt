package dev.nightjar.app.feature.logs

import dev.nightjar.app.R
import dev.nightjar.app.data.audit.AuditAction
import dev.nightjar.app.data.audit.AuditActor
import dev.nightjar.app.data.audit.AuditLog
import dev.nightjar.app.data.model.AuditEntry
import dev.nightjar.app.feature.rules.classLabelRes
import dev.nightjar.app.feature.rules.verdictLabelRes
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.Preset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * One audit record as one sentence: the template and the arguments for each action, for absent and unreadable fields,
 * and for an action that this version does not know. Every record is synthetic. The numbers are from ranges reserved
 * for fiction (+1 555 01xx, UK 07700 900xxx).
 */
class AuditSentenceTest {
    private val user = AuditArg.Res(R.string.audit_actor_user)

    private fun entry(
        action: String,
        target: String? = null,
        before: String? = null,
        after: String? = null,
        actor: String = AuditActor.USER.name,
    ) = AuditEntry(id = 1, at = 0, actor = actor, action = action, target = target, beforeJson = before, afterJson = after)

    private fun sentence(
        action: AuditAction,
        target: String? = null,
        before: String? = null,
        after: String? = null,
    ): AuditSentence = auditSentence(entry(action.name, target, before, after))

    private fun text(value: String) = AuditArg.Text(value)

    private fun presetJson(preset: Preset): String = "{\"preset\":\"" + preset.wire() + "\",\"classActions\":4}"

    /** The text of the argument at [index], which must be a text argument. */
    private fun AuditSentence.textAt(index: Int): String = (args[index] as AuditArg.Text).value

    // ------------------------------------------------------------------ actor

    @Test
    fun `the first argument is the actor`() {
        val expected =
            mapOf(
                AuditActor.USER to R.string.audit_actor_user,
                AuditActor.PRESET to R.string.audit_subject_preset,
                AuditActor.SYSTEM to R.string.audit_subject_system,
            )
        for ((actor, res) in expected) {
            val sentence = auditSentence(entry(AuditAction.SAFE_MODE_ON.name, actor = actor.name))
            assertEquals(listOf<AuditArg>(AuditArg.Res(res)), sentence.args, actor.name)
        }
    }

    @Test
    fun `an actor that is not known is the system`() {
        val sentence = auditSentence(entry(AuditAction.SAFE_MODE_ON.name, actor = "WIDGET"))
        assertEquals(listOf<AuditArg>(AuditArg.Res(R.string.audit_subject_system)), sentence.args)
    }

    // ------------------------------------------------------------------ actions without values

    @Test
    fun `an action without values has its own sentence with the actor only`() {
        val expected =
            mapOf(
                AuditAction.RULE_REORDER to R.string.audit_s_rule_reorder,
                AuditAction.SAFE_MODE_ON to R.string.audit_s_safe_mode_on,
                AuditAction.SAFE_MODE_OFF to R.string.audit_s_safe_mode_off,
                AuditAction.RELEASE to R.string.audit_s_release,
                AuditAction.BLOCK_HELD to R.string.audit_s_block_held,
                AuditAction.DELETE_MESSAGES to R.string.audit_s_delete_messages,
                AuditAction.DELETE_ALL to R.string.audit_s_delete_all,
                AuditAction.MODULE_INSTALL to R.string.audit_s_module_install,
                AuditAction.MODULE_UPDATE to R.string.audit_s_module_update,
                AuditAction.MODULE_REMOVE to R.string.audit_s_module_remove,
                AuditAction.FIREWALL_ENABLE to R.string.audit_s_firewall_on,
                AuditAction.FIREWALL_DISABLE to R.string.audit_s_firewall_off,
                AuditAction.SELF_TEST_RUN to R.string.audit_s_self_test,
                AuditAction.PHONE_RESTART to R.string.audit_s_phone_restart,
            )
        for ((action, template) in expected) {
            // The stored fields of these actions are not a part of the sentence.
            val sentence = sentence(action, target = "ignored", before = "{\"a\":1}", after = "{\"a\":2}")
            assertEquals(AuditSentence(template, listOf(user)), sentence, action.name)
        }
        assertEquals(expected.size, expected.values.toSet().size, "each action has a different sentence")
    }

    // ------------------------------------------------------------------ rules

    @Test
    fun `a new rule shows its name`() {
        val sentence = sentence(AuditAction.RULE_CREATE, target = "rule:5", after = "{\"name\":\"Bank codes\",\"enabled\":true}")
        val rule = AuditArg.Format(R.string.audit_rule_named, "Bank codes")
        assertEquals(AuditSentence(R.string.audit_s_rule_create, listOf(user, rule)), sentence)
    }

    @Test
    fun `a new rule without a name shows its number`() {
        val rule = AuditArg.Format(R.string.audit_rule_numbered, "5")
        val expected = AuditSentence(R.string.audit_s_rule_create, listOf(user, rule))

        assertEquals(expected, sentence(AuditAction.RULE_CREATE, target = "rule:5"))
        assertEquals(expected, sentence(AuditAction.RULE_CREATE, target = "rule:5", after = "{\"name\":\"  \"}"))
        assertEquals(expected, sentence(AuditAction.RULE_CREATE, target = "rule:5", after = "{\"name\":null}"))
        assertEquals(expected, sentence(AuditAction.RULE_CREATE, target = "rule:5", after = "not json"))
    }

    @Test
    fun `a new rule without a name and a number has the short sentence`() {
        val expected = AuditSentence(R.string.audit_s_rule_create_plain, listOf(user))

        assertEquals(expected, sentence(AuditAction.RULE_CREATE))
        assertEquals(expected, sentence(AuditAction.RULE_CREATE, target = "rule:"))
        assertEquals(expected, sentence(AuditAction.RULE_CREATE, target = "rule:abc"))
        assertEquals(expected, sentence(AuditAction.RULE_CREATE, target = "5"))
    }

    @Test
    fun `a deleted rule takes its name from the before field`() {
        val named = sentence(AuditAction.RULE_DELETE, target = "rule:7", before = "{\"name\":\"Old rule\"}")
        val rule = AuditArg.Format(R.string.audit_rule_named, "Old rule")
        assertEquals(AuditSentence(R.string.audit_s_rule_delete, listOf(user, rule)), named)

        // The after field of a delete is not the rule.
        val numbered = sentence(AuditAction.RULE_DELETE, target = "rule:7", after = "{\"name\":\"Other\"}")
        val number = AuditArg.Format(R.string.audit_rule_numbered, "7")
        assertEquals(AuditSentence(R.string.audit_s_rule_delete, listOf(user, number)), numbered)

        assertEquals(AuditSentence(R.string.audit_s_rule_delete_plain, listOf(user)), sentence(AuditAction.RULE_DELETE))
    }

    @Test
    fun `a rule that was turned on or off says so`() {
        val number = AuditArg.Format(R.string.audit_rule_numbered, "5")

        val on = sentence(AuditAction.RULE_UPDATE, target = "rule:5", before = "{\"enabled\":false}", after = "{\"enabled\":true}")
        assertEquals(AuditSentence(R.string.audit_s_rule_on, listOf(user, number)), on)

        val off = sentence(AuditAction.RULE_UPDATE, target = "rule:5", before = "{\"enabled\":true}", after = "{\"enabled\":false}")
        assertEquals(AuditSentence(R.string.audit_s_rule_off, listOf(user, number)), off)

        assertEquals(
            AuditSentence(R.string.audit_s_rule_on_plain, listOf(user)),
            sentence(AuditAction.RULE_UPDATE, after = "{\"enabled\":true}"),
        )
        assertEquals(
            AuditSentence(R.string.audit_s_rule_off_plain, listOf(user)),
            sentence(AuditAction.RULE_UPDATE, after = "{\"enabled\":false}"),
        )
    }

    @Test
    fun `a changed rule shows its name`() {
        val rule = AuditArg.Format(R.string.audit_rule_named, "Bank codes")
        val expected = AuditSentence(R.string.audit_s_rule_update, listOf(user, rule))
        val json = "{\"name\":\"Bank codes\",\"enabled\":true}"

        assertEquals(expected, sentence(AuditAction.RULE_UPDATE, target = "rule:5", before = json, after = json))
        // Without an after field, the name comes from the before field.
        assertEquals(expected, sentence(AuditAction.RULE_UPDATE, target = "rule:5", before = json))
    }

    @Test
    fun `a changed rule without fields has the short sentence`() {
        assertEquals(AuditSentence(R.string.audit_s_rule_update_plain, listOf(user)), sentence(AuditAction.RULE_UPDATE))
        // One field that is not a switch is a change, not "on" or "off".
        val number = AuditArg.Format(R.string.audit_rule_numbered, "5")
        assertEquals(
            AuditSentence(R.string.audit_s_rule_update, listOf(user, number)),
            sentence(AuditAction.RULE_UPDATE, target = "rule:5", after = "{\"enabled\":\"yes\"}"),
        )
    }

    @Test
    fun `a replace of all rules has its own sentence`() {
        val sentence = sentence(AuditAction.RULE_UPDATE, target = "rules:all", before = "{\"rules\":2}", after = "{\"rules\":5}")
        assertEquals(AuditSentence(R.string.audit_s_rules_replace, listOf(user)), sentence)
    }

    // ------------------------------------------------------------------ preset

    @Test
    fun `a preset change shows from and to`() {
        val sentence =
            sentence(
                AuditAction.PRESET_CHANGE,
                target = Preset.RECOMMENDED.wire(),
                before = presetJson(Preset.MONITOR),
                after = presetJson(Preset.RECOMMENDED),
            )
        val args = listOf(user, AuditArg.Res(R.string.preset_monitor), AuditArg.Res(R.string.preset_recommended))
        assertEquals(AuditSentence(R.string.audit_s_preset_from_to, args), sentence)
    }

    @Test
    fun `a preset change without a known old preset shows the new preset only`() {
        val expected = AuditSentence(R.string.audit_s_preset_to, listOf(user, AuditArg.Res(R.string.preset_recommended)))
        val after = presetJson(Preset.RECOMMENDED)

        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, after = after))
        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, before = "not json", after = after))
        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, before = "{\"preset\":null}", after = after))
        // The same preset on both sides is not a change from one to the other.
        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, before = after, after = after))
        // Without an after field, the target names the new preset.
        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, target = Preset.RECOMMENDED.wire()))
        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, target = Preset.RECOMMENDED.wire(), after = "{\"preset\":null}"))
    }

    @Test
    fun `a preset change without fields has the short sentence`() {
        val expected = AuditSentence(R.string.audit_s_preset_plain, listOf(user))

        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE))
        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, target = " ", before = "{}", after = "{}"))
        // The old preset alone does not say what the preset is now.
        assertEquals(expected, sentence(AuditAction.PRESET_CHANGE, before = presetJson(Preset.MONITOR)))
    }

    @Test
    fun `a preset that this version does not know shows its stored name`() {
        val sentence = sentence(AuditAction.PRESET_CHANGE, before = presetJson(Preset.MONITOR), after = "{\"preset\":\"FUTURE_MODE\"}")
        val args = listOf(user, AuditArg.Res(R.string.preset_monitor), text("FUTURE_MODE"))
        assertEquals(AuditSentence(R.string.audit_s_preset_from_to, args), sentence)
    }

    // ------------------------------------------------------------------ action for a message type

    @Test
    fun `a change of the action for a message type shows from and to`() {
        val sentence =
            sentence(
                AuditAction.CLASS_ACTION_CHANGE,
                target = ClassId.SILENT.wire(),
                before = AuditLog.scalar(Verdict.ALLOW.wire()),
                after = AuditLog.scalar(Verdict.QUARANTINE.wire()),
            )
        val args =
            listOf(
                user,
                AuditArg.Res(classLabelRes(ClassId.SILENT)),
                AuditArg.Res(verdictLabelRes(Verdict.ALLOW)),
                AuditArg.Res(verdictLabelRes(Verdict.QUARANTINE)),
            )
        assertEquals(AuditSentence(R.string.audit_s_class_from_to, args), sentence)
    }

    @Test
    fun `a change of the action for a message type has shorter forms for absent values`() {
        val type = AuditArg.Res(classLabelRes(ClassId.SILENT))
        val target = ClassId.SILENT.wire()
        val allow = AuditLog.scalar(Verdict.ALLOW.wire())

        assertEquals(
            AuditSentence(R.string.audit_s_class_to, listOf(user, type, AuditArg.Res(verdictLabelRes(Verdict.ALLOW)))),
            sentence(AuditAction.CLASS_ACTION_CHANGE, target = target, after = allow),
        )
        assertEquals(
            AuditSentence(R.string.audit_s_class, listOf(user, type)),
            sentence(AuditAction.CLASS_ACTION_CHANGE, target = target),
        )
        // The old value alone does not say what the action is now.
        assertEquals(
            AuditSentence(R.string.audit_s_class, listOf(user, type)),
            sentence(AuditAction.CLASS_ACTION_CHANGE, target = target, before = allow),
        )
        assertEquals(
            AuditSentence(R.string.audit_s_class_plain, listOf(user)),
            sentence(AuditAction.CLASS_ACTION_CHANGE, before = allow, after = allow),
        )
    }

    @Test
    fun `a message type and an action that this version does not know show their stored names`() {
        val sentence =
            sentence(
                AuditAction.CLASS_ACTION_CHANGE,
                target = "CL-FUTURE",
                before = AuditLog.scalar(Verdict.ALLOW.wire()),
                after = AuditLog.scalar("FUTURE_VERDICT"),
            )
        val args = listOf(user, text("CL-FUTURE"), AuditArg.Res(verdictLabelRes(Verdict.ALLOW)), text("FUTURE_VERDICT"))
        assertEquals(AuditSentence(R.string.audit_s_class_from_to, args), sentence)
    }

    // ------------------------------------------------------------------ settings

    @Test
    fun `a switch setting shows from off to on`() {
        val sentence =
            sentence(
                AuditAction.SETTINGS_CHANGE,
                target = "notify.notable",
                before = AuditLog.scalar(false),
                after = AuditLog.scalar(true),
            )
        val args = listOf(user, text("notify.notable"), AuditArg.Res(R.string.audit_value_off), AuditArg.Res(R.string.audit_value_on))
        assertEquals(AuditSentence(R.string.audit_s_setting_from_to, args), sentence)
    }

    @Test
    fun `a text setting and a number setting show their values`() {
        val words =
            sentence(AuditAction.SETTINGS_CHANGE, target = "theme", before = AuditLog.scalar("dark"), after = AuditLog.scalar("light"))
        assertEquals(
            AuditSentence(R.string.audit_s_setting_from_to, listOf(user, text("theme"), text("dark"), text("light"))),
            words,
        )

        val numbers =
            sentence(AuditAction.SETTINGS_CHANGE, target = "retention.days", before = AuditLog.scalar(30), after = AuditLog.scalar(90))
        assertEquals(
            AuditSentence(R.string.audit_s_setting_from_to, listOf(user, text("retention.days"), text("30"), text("90"))),
            numbers,
        )
    }

    @Test
    fun `a setting without an old value shows the new value only`() {
        val expected = AuditSentence(R.string.audit_s_setting_to, listOf(user, text("theme"), text("light")))
        val light = AuditLog.scalar("light")

        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", after = light))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", before = "{\"value\":null}", after = light))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", before = "{\"other\":1}", after = light))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", before = "{", after = light))
        // The same value on both sides is not a change from one to the other.
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", before = light, after = light))
    }

    @Test
    fun `a setting without a new value shows the name of the setting only`() {
        val expected = AuditSentence(R.string.audit_s_setting, listOf(user, text("theme")))

        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme"))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", before = AuditLog.scalar("dark")))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", after = "{\"value\":null}"))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", after = "[1,2]"))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "theme", after = "{\"value\":\"\"}"))
    }

    @Test
    fun `a setting change without the name of the setting has the short sentence`() {
        val expected = AuditSentence(R.string.audit_s_setting_plain, listOf(user))
        val before = AuditLog.scalar(false)
        val after = AuditLog.scalar(true)

        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, before = before, after = after))
        assertEquals(expected, sentence(AuditAction.SETTINGS_CHANGE, target = "  ", before = before, after = after))
    }

    // ------------------------------------------------------------------ export

    @Test
    fun `an export shows the count and the format with the plural of the count`() {
        for (count in listOf(0, 1, 240)) {
            val sentence = sentence(AuditAction.EXPORT, target = "JSON", after = AuditLog.scalar(count))
            val expected = AuditSentence(R.plurals.audit_s_export, listOf(user, text(count.toString()), text("JSON")), quantity = count)
            assertEquals(expected, sentence, "count $count")
        }
    }

    @Test
    fun `an export without a readable count or a format has the short sentence`() {
        val expected = AuditSentence(R.string.audit_s_export_plain, listOf(user))

        assertEquals(expected, sentence(AuditAction.EXPORT))
        assertEquals(expected, sentence(AuditAction.EXPORT, target = "JSON"))
        assertEquals(expected, sentence(AuditAction.EXPORT, after = AuditLog.scalar(240)))
        assertEquals(expected, sentence(AuditAction.EXPORT, target = " ", after = AuditLog.scalar(240)))
        assertEquals(expected, sentence(AuditAction.EXPORT, target = "JSON", after = AuditLog.scalar(-1)))
        assertEquals(expected, sentence(AuditAction.EXPORT, target = "JSON", after = AuditLog.scalar("many")))
        assertEquals(expected, sentence(AuditAction.EXPORT, target = "JSON", after = "{\"value\":2.5}"))
        assertEquals(expected, sentence(AuditAction.EXPORT, target = "JSON", after = "{\"value\":99999999999}"))
        assertEquals(expected, sentence(AuditAction.EXPORT, target = "JSON", after = "{\"count\":240}"))
        assertNull(expected.quantity)
    }

    // ------------------------------------------------------------------ actions with a target

    @Test
    fun `an action on an app or a sender shows the target, or the short sentence without one`() {
        val forms =
            listOf(
                Triple(AuditAction.OUTGOING_BLOCK, R.string.audit_s_outgoing_block, R.string.audit_s_outgoing_block_plain),
                Triple(AuditAction.OUTGOING_UNBLOCK, R.string.audit_s_outgoing_unblock, R.string.audit_s_outgoing_unblock_plain),
                Triple(AuditAction.KNOWN_SENDER_ADD, R.string.audit_s_known_add, R.string.audit_s_known_add_plain),
                Triple(AuditAction.KNOWN_SENDER_REMOVE, R.string.audit_s_known_remove, R.string.audit_s_known_remove_plain),
                Triple(AuditAction.TRUST_APP_ADD, R.string.audit_s_trust_add, R.string.audit_s_trust_add_plain),
                Triple(AuditAction.TRUST_APP_REMOVE, R.string.audit_s_trust_remove, R.string.audit_s_trust_remove_plain),
            )
        for ((action, full, bare) in forms) {
            assertEquals(
                AuditSentence(full, listOf(user, text("com.example.messages"))),
                sentence(action, target = "  com.example.messages "),
                action.name,
            )
            assertEquals(AuditSentence(bare, listOf(user)), sentence(action), action.name)
            assertEquals(AuditSentence(bare, listOf(user)), sentence(action, target = "   "), action.name)
            assertNotEquals(full, bare, action.name)
        }
    }

    @Test
    fun `a removed known sender does not show a row id`() {
        assertEquals(
            AuditSentence(R.string.audit_s_known_remove_plain, listOf(user)),
            sentence(AuditAction.KNOWN_SENDER_REMOVE, target = "id:12"),
        )
        assertEquals(
            AuditSentence(R.string.audit_s_known_remove, listOf(user, text("NJ-BANK"))),
            sentence(AuditAction.KNOWN_SENDER_REMOVE, target = "NJ-BANK"),
        )
    }

    // ------------------------------------------------------------------ unknown action

    @Test
    fun `an action that this version does not know shows its stored name in words`() {
        assertEquals(
            AuditSentence(R.string.audit_s_unknown, listOf(user, text("widget reset"))),
            auditSentence(entry("WIDGET_RESET")),
        )
        assertEquals(
            AuditSentence(R.string.audit_s_unknown_target, listOf(user, text("widget reset"), text("home"))),
            auditSentence(entry("WIDGET_RESET", target = "home", before = "{", after = "not json")),
        )
        assertEquals(
            AuditSentence(R.string.audit_s_unknown, listOf(user, text("widget reset"))),
            auditSentence(entry("WIDGET_RESET", target = "  ")),
        )
    }

    @Test
    fun `an empty action name and a name in the wrong case are unknown actions`() {
        assertEquals(AuditSentence(R.string.audit_s_unknown, listOf(user, text("-"))), auditSentence(entry("")))
        assertEquals(AuditSentence(R.string.audit_s_unknown, listOf(user, text("-"))), auditSentence(entry("   ")))
        // Stored action names are exact; a different case is not the known action.
        assertEquals(AuditSentence(R.string.audit_s_unknown, listOf(user, text("export"))), auditSentence(entry("export")))
    }

    // ------------------------------------------------------------------ absent and unreadable fields

    @Test
    fun `every action gives a sentence for absent, blank and unreadable fields`() {
        val fields = listOf(null, "", "   ", "{", "[]", "null", "42", "{}", "{\"value\":{}}", "{\"value\":[1]}", "{\"name\":7}", "\u0000")
        val actions = AuditAction.entries.map { it.name } + listOf("FUTURE_ACTION", "")
        for (action in actions) {
            for (field in fields) {
                val sentence = auditSentence(entry(action, target = field, before = field, after = field))

                assertNotEquals(0, sentence.template, "$action template")
                assertEquals(user, sentence.args.first(), "$action actor")
                assertTrue(sentence.args.size in 1..4, "$action argument count")
            }
        }
    }

    @Test
    fun `each known action with no field has a different sentence from the unknown action`() {
        for (action in AuditAction.entries) {
            val sentence = sentence(action)
            assertNotEquals(R.string.audit_s_unknown, sentence.template, action.name)
            assertNotEquals(R.string.audit_s_unknown_target, sentence.template, action.name)
            assertEquals(listOf<AuditArg>(user), sentence.args, action.name)
        }
    }

    // ------------------------------------------------------------------ masking and length

    @Test
    fun `a number in a target is masked`() {
        val sentence = sentence(AuditAction.KNOWN_SENDER_ADD, target = "+15555550123")

        assertEquals(text(LogRedactor.redact("+15555550123")), sentence.args[1])
        assertFalse(sentence.textAt(1).contains("5555550123"))
        assertTrue(sentence.textAt(1).contains("•"))
    }

    @Test
    fun `a number in a rule name is masked`() {
        val sentence = sentence(AuditAction.RULE_CREATE, target = "rule:5", after = "{\"name\":\"Codes 447700900123\"}")

        val rule = sentence.args[1] as AuditArg.Format
        assertEquals(R.string.audit_rule_named, rule.id)
        assertEquals(LogRedactor.redact("Codes 447700900123"), rule.value)
        assertFalse(rule.value.contains("447700900123"))
    }

    @Test
    fun `a number in a setting value is masked`() {
        val asText =
            sentence(
                AuditAction.SETTINGS_CHANGE,
                target = "forward.to",
                before = AuditLog.scalar("07700 900123"),
                after = AuditLog.scalar("+15555550123"),
            )
        assertFalse(asText.textAt(2).contains("07700 900123"))
        assertFalse(asText.textAt(3).contains("5555550123"))
        assertEquals(LogRedactor.redact("+15555550123"), asText.textAt(3))

        val asNumber = sentence(AuditAction.SETTINGS_CHANGE, target = "forward.to", after = "{\"value\":447700900123}")
        assertFalse(asNumber.textAt(2).contains("447700900123"))
        assertTrue(asNumber.textAt(2).contains("•"))
    }

    @Test
    fun `a number in an unknown action and in an unknown stored name is masked`() {
        val unknown = auditSentence(entry("CALL_447700900123", target = "+15555550123"))
        assertFalse(unknown.textAt(1).contains("447700900123"))
        assertFalse(unknown.textAt(2).contains("5555550123"))

        val preset = sentence(AuditAction.PRESET_CHANGE, after = "{\"preset\":\"447700900123\"}")
        assertFalse(preset.textAt(1).contains("447700900123"))

        val type = sentence(AuditAction.CLASS_ACTION_CHANGE, target = "447700900123", after = AuditLog.scalar("+15555550123"))
        assertFalse(type.textAt(1).contains("447700900123"))
        assertFalse(type.textAt(2).contains("5555550123"))

        val format = sentence(AuditAction.EXPORT, target = "447700900123", after = AuditLog.scalar(3))
        assertFalse(format.textAt(2).contains("447700900123"))
    }

    @Test
    fun `long text is cut`() {
        val target = sentence(AuditAction.TRUST_APP_ADD, target = "k".repeat(200)).textAt(1)
        assertEquals("k".repeat(MAX_CHARS), target)

        val rule = sentence(AuditAction.RULE_CREATE, after = "{\"name\":\"" + "n".repeat(200) + "\"}").args[1] as AuditArg.Format
        assertEquals("n".repeat(MAX_CHARS), rule.value)
    }

    @Test
    fun `a number at the cut of a long text is masked and not left in part`() {
        // The number starts before the cut and ends after it. A cut before the mask would leave its first digits.
        val long = "x".repeat(MAX_CHARS - 6) + " +15555550123"

        val target = sentence(AuditAction.TRUST_APP_ADD, target = long).textAt(1)
        assertTrue(target.length <= MAX_CHARS)
        assertFalse(target.contains("555"), "target")

        val name = sentence(AuditAction.RULE_CREATE, after = "{\"name\":\"$long\"}").args[1] as AuditArg.Format
        assertTrue(name.value.length <= MAX_CHARS)
        assertFalse(name.value.contains("555"), "rule name")

        val value = sentence(AuditAction.SETTINGS_CHANGE, target = "forward.to", after = AuditLog.scalar(long)).textAt(2)
        assertTrue(value.length <= MAX_CHARS)
        assertFalse(value.contains("555"), "setting value")
    }

    private companion object {
        /** The largest length of one text argument. */
        const val MAX_CHARS = 80
    }
}
