package dev.nightjar.app.feature.logs

import androidx.annotation.StringRes
import dev.nightjar.app.R
import dev.nightjar.app.data.audit.AuditAction
import dev.nightjar.app.data.audit.AuditActor
import dev.nightjar.app.data.model.AuditEntry
import dev.nightjar.app.feature.firewall.presetNameRes
import dev.nightjar.app.feature.firewall.toPresetId
import dev.nightjar.app.feature.rules.classLabelRes
import dev.nightjar.app.feature.rules.verdictLabelRes
import dev.nightjar.contract.ClassId
import dev.nightjar.contract.Verdict
import dev.nightjar.rules.Preset
import org.json.JSONObject

/** One argument of an [AuditSentence]. */
internal sealed interface AuditArg {
    /** A string resource: the actor, a preset name, a message type, an action name. */
    data class Res(
        val id: Int,
    ) : AuditArg

    /** Text from the record, already cut and masked. */
    data class Text(
        val value: String,
    ) : AuditArg

    /** A string resource with one text argument, for example the name of a rule in quotation marks. */
    data class Format(
        val id: Int,
        val value: String,
    ) : AuditArg
}

/**
 * One audit record as one plain sentence: who did what, and from which value to which value. [template] is a string
 * resource, or a plurals resource when [quantity] is set. [args] fill its placeholders in order; the first is the actor.
 */
internal data class AuditSentence(
    val template: Int,
    val args: List<AuditArg>,
    val quantity: Int? = null,
)

/**
 * Builds the sentence for [entry] from its stored actor, action, target, before and after fields.
 *
 * The function never throws. A field that is absent or not readable gives a shorter sentence of the same action. An
 * action that this version does not know gives a general sentence with the stored action name. Text from the record
 * goes through [LogRedactor], because the audit list is a part of Logs and a target can hold a number.
 *
 * One branch per AuditAction, so a new action cannot ship without a sentence. A lookup table would lose that check.
 */
@Suppress("CyclomaticComplexMethod")
internal fun auditSentence(entry: AuditEntry): AuditSentence {
    val who = actorArg(entry.actor)
    val action = AuditAction.from(entry.action) ?: return unknownAction(who, entry)
    return when (action) {
        AuditAction.RULE_CREATE -> {
            ruleSentence(who, entry, entry.afterJson, R.string.audit_s_rule_create, R.string.audit_s_rule_create_plain)
        }

        AuditAction.RULE_UPDATE -> {
            ruleUpdate(who, entry)
        }

        AuditAction.RULE_DELETE -> {
            ruleSentence(who, entry, entry.beforeJson, R.string.audit_s_rule_delete, R.string.audit_s_rule_delete_plain)
        }

        AuditAction.RULE_REORDER -> {
            plain(who, R.string.audit_s_rule_reorder)
        }

        AuditAction.PRESET_CHANGE -> {
            presetChange(who, entry)
        }

        AuditAction.CLASS_ACTION_CHANGE -> {
            classChange(who, entry)
        }

        AuditAction.SAFE_MODE_ON -> {
            plain(who, R.string.audit_s_safe_mode_on)
        }

        AuditAction.SAFE_MODE_OFF -> {
            plain(who, R.string.audit_s_safe_mode_off)
        }

        AuditAction.RELEASE -> {
            plain(who, R.string.audit_s_release)
        }

        AuditAction.BLOCK_HELD -> {
            plain(who, R.string.audit_s_block_held)
        }

        AuditAction.DELETE_MESSAGES -> {
            plain(who, R.string.audit_s_delete_messages)
        }

        AuditAction.DELETE_ALL -> {
            plain(who, R.string.audit_s_delete_all)
        }

        AuditAction.EXPORT -> {
            exportSentence(who, entry)
        }

        AuditAction.MODULE_INSTALL -> {
            plain(who, R.string.audit_s_module_install)
        }

        AuditAction.MODULE_UPDATE -> {
            plain(who, R.string.audit_s_module_update)
        }

        AuditAction.MODULE_REMOVE -> {
            plain(who, R.string.audit_s_module_remove)
        }

        AuditAction.FIREWALL_ENABLE -> {
            plain(who, R.string.audit_s_firewall_on)
        }

        AuditAction.FIREWALL_DISABLE -> {
            plain(who, R.string.audit_s_firewall_off)
        }

        AuditAction.OUTGOING_BLOCK -> {
            targeted(who, entry.target, R.string.audit_s_outgoing_block, R.string.audit_s_outgoing_block_plain)
        }

        AuditAction.OUTGOING_UNBLOCK -> {
            targeted(who, entry.target, R.string.audit_s_outgoing_unblock, R.string.audit_s_outgoing_unblock_plain)
        }

        AuditAction.KNOWN_SENDER_ADD -> {
            targeted(who, entry.target, R.string.audit_s_known_add, R.string.audit_s_known_add_plain)
        }

        AuditAction.KNOWN_SENDER_REMOVE -> {
            targeted(who, senderTarget(entry), R.string.audit_s_known_remove, R.string.audit_s_known_remove_plain)
        }

        AuditAction.TRUST_APP_ADD -> {
            targeted(who, entry.target, R.string.audit_s_trust_add, R.string.audit_s_trust_add_plain)
        }

        AuditAction.TRUST_APP_REMOVE -> {
            targeted(who, entry.target, R.string.audit_s_trust_remove, R.string.audit_s_trust_remove_plain)
        }

        AuditAction.SETTINGS_CHANGE -> {
            settingChange(who, entry)
        }

        AuditAction.SELF_TEST_RUN -> {
            plain(who, R.string.audit_s_self_test)
        }

        AuditAction.PHONE_RESTART -> {
            plain(who, R.string.audit_s_phone_restart)
        }
    }
}

// ------------------------------------------------------------------ sentence forms

private fun plain(
    who: AuditArg,
    @StringRes template: Int,
): AuditSentence = AuditSentence(template, listOf(who))

/** [full] with [subject] when there is one, else [bare]. */
private fun withSubject(
    who: AuditArg,
    subject: AuditArg?,
    @StringRes full: Int,
    @StringRes bare: Int,
): AuditSentence = if (subject != null) AuditSentence(full, listOf(who, subject)) else AuditSentence(bare, listOf(who))

/** A sentence about the app, the sender or the other thing that [target] names. */
private fun targeted(
    who: AuditArg,
    target: String?,
    @StringRes full: Int,
    @StringRes bare: Int,
): AuditSentence = withSubject(who, target?.takeIf { it.isNotBlank() }?.let(::textArg), full, bare)

/**
 * "... from A to B" when both values are known and differ, "... to B" when only the new value is known, and the
 * sentence without values in all other cases.
 */
private fun fromTo(
    who: AuditArg,
    subject: AuditArg,
    values: Pair<AuditArg?, AuditArg?>,
    templates: Triple<Int, Int, Int>,
): AuditSentence {
    val (from, to) = values
    val (full, toOnly, bare) = templates
    return when {
        from != null && to != null && from != to -> AuditSentence(full, listOf(who, subject, from, to))
        to != null -> AuditSentence(toOnly, listOf(who, subject, to))
        else -> AuditSentence(bare, listOf(who, subject))
    }
}

// ------------------------------------------------------------------ actions with values

private fun ruleSentence(
    who: AuditArg,
    entry: AuditEntry,
    ruleJson: String?,
    @StringRes full: Int,
    @StringRes bare: Int,
): AuditSentence = withSubject(who, ruleRef(entry, ruleJson), full, bare)

private fun ruleUpdate(
    who: AuditArg,
    entry: AuditEntry,
): AuditSentence {
    if (entry.target == ALL_RULES_TARGET) return plain(who, R.string.audit_s_rules_replace)
    val ref = ruleRef(entry, entry.afterJson ?: entry.beforeJson)
    return when (singleSwitch(entry.afterJson)) {
        true -> withSubject(who, ref, R.string.audit_s_rule_on, R.string.audit_s_rule_on_plain)
        false -> withSubject(who, ref, R.string.audit_s_rule_off, R.string.audit_s_rule_off_plain)
        null -> withSubject(who, ref, R.string.audit_s_rule_update, R.string.audit_s_rule_update_plain)
    }
}

private fun presetChange(
    who: AuditArg,
    entry: AuditEntry,
): AuditSentence {
    val from = presetArg(parse(entry.beforeJson)?.textOrNull(KEY_PRESET))
    val to = presetArg(parse(entry.afterJson)?.textOrNull(KEY_PRESET)) ?: presetArg(entry.target)
    return when {
        from != null && to != null && from != to -> AuditSentence(R.string.audit_s_preset_from_to, listOf(who, from, to))
        to != null -> AuditSentence(R.string.audit_s_preset_to, listOf(who, to))
        else -> plain(who, R.string.audit_s_preset_plain)
    }
}

private fun classChange(
    who: AuditArg,
    entry: AuditEntry,
): AuditSentence {
    val type = classArg(entry.target) ?: return plain(who, R.string.audit_s_class_plain)
    return fromTo(
        who = who,
        subject = type,
        values = verdictArg(scalar(entry.beforeJson)) to verdictArg(scalar(entry.afterJson)),
        templates = Triple(R.string.audit_s_class_from_to, R.string.audit_s_class_to, R.string.audit_s_class),
    )
}

private fun settingChange(
    who: AuditArg,
    entry: AuditEntry,
): AuditSentence {
    val key = entry.target?.takeIf { it.isNotBlank() } ?: return plain(who, R.string.audit_s_setting_plain)
    return fromTo(
        who = who,
        subject = textArg(key),
        values = valueArg(scalar(entry.beforeJson)) to valueArg(scalar(entry.afterJson)),
        templates = Triple(R.string.audit_s_setting_from_to, R.string.audit_s_setting_to, R.string.audit_s_setting),
    )
}

private fun exportSentence(
    who: AuditArg,
    entry: AuditEntry,
): AuditSentence {
    val count = scalar(entry.afterJson)?.toIntOrNull()?.takeIf { it >= 0 }
    val format = entry.target?.takeIf { it.isNotBlank() }
    if (count == null || format == null) return plain(who, R.string.audit_s_export_plain)
    return AuditSentence(
        template = R.plurals.audit_s_export,
        args = listOf(who, AuditArg.Text(count.toString()), textArg(format)),
        quantity = count,
    )
}

/** The stored action name in words, and the target when the record has one. */
private fun unknownAction(
    who: AuditArg,
    entry: AuditEntry,
): AuditSentence {
    val name =
        textArg(
            entry.action
                .lowercase()
                .replace('_', ' ')
                .ifBlank { UNKNOWN_NAME },
        )
    val target = entry.target?.takeIf { it.isNotBlank() }
    return if (target != null) {
        AuditSentence(R.string.audit_s_unknown_target, listOf(who, name, textArg(target)))
    } else {
        AuditSentence(R.string.audit_s_unknown, listOf(who, name))
    }
}

// ------------------------------------------------------------------ arguments

private fun actorArg(actor: String): AuditArg =
    AuditArg.Res(
        when (AuditActor.from(actor)) {
            AuditActor.USER -> R.string.audit_actor_user
            AuditActor.PRESET -> R.string.audit_subject_preset
            AuditActor.SYSTEM -> R.string.audit_subject_system
        },
    )

/** Text from a record, masked and cut. */
private fun textArg(value: String): AuditArg = AuditArg.Text(maskedText(value))

/**
 * Masks [value], then cuts it to a sane length. The mask comes first: a cut before the mask can go through a number,
 * and the digits that stay are then too few for [LogRedactor] to see them as a number.
 */
private fun maskedText(value: String): String = LogRedactor.redact(value.trim()).take(MAX_TEXT_CHARS)

/**
 * The rule that a record is about: its name from [ruleJson] when the record has one, else its number from the target
 * (`rule:5`). Null when the record has neither.
 */
private fun ruleRef(
    entry: AuditEntry,
    ruleJson: String?,
): AuditArg? {
    val name =
        parse(ruleJson)
            ?.textOrNull(KEY_NAME)
            .orEmpty()
            .trim()
    if (name.isNotEmpty()) return AuditArg.Format(R.string.audit_rule_named, maskedText(name))
    val target = entry.target.orEmpty()
    val number = target.removePrefix(RULE_TARGET_PREFIX)
    val numbered = target.startsWith(RULE_TARGET_PREFIX) && number.isNotEmpty() && number.all(Char::isDigit)
    return if (numbered) AuditArg.Format(R.string.audit_rule_numbered, number) else null
}

/** A removed known sender has its masked value as target, or the row id (`id:12`), which is not for the user. */
private fun senderTarget(entry: AuditEntry): String? = entry.target?.takeUnless { it.startsWith(ROW_ID_PREFIX) }

private fun presetArg(wire: String?): AuditArg? {
    if (wire.isNullOrBlank()) return null
    val preset = Preset.entries.firstOrNull { it.wire() == wire } ?: return textArg(wire)
    return AuditArg.Res(presetNameRes(preset.toPresetId()))
}

private fun classArg(wire: String?): AuditArg? {
    if (wire.isNullOrBlank()) return null
    val classId = ClassId.entries.firstOrNull { it.wire() == wire } ?: return textArg(wire)
    return AuditArg.Res(classLabelRes(classId))
}

private fun verdictArg(wire: String?): AuditArg? {
    if (wire.isNullOrBlank()) return null
    val verdict = Verdict.entries.firstOrNull { it.wire() == wire } ?: return textArg(wire)
    return AuditArg.Res(verdictLabelRes(verdict))
}

/** A setting value: a switch value shows as "on" or "off", any other value as its text. */
private fun valueArg(value: String?): AuditArg? =
    when {
        value.isNullOrBlank() -> null
        value == true.toString() -> AuditArg.Res(R.string.audit_value_on)
        value == false.toString() -> AuditArg.Res(R.string.audit_value_off)
        else -> textArg(value)
    }

// ------------------------------------------------------------------ stored JSON

private fun parse(json: String?): JSONObject? {
    if (json.isNullOrBlank()) return null
    return runCatching { JSONObject(json) }.getOrNull()
}

/**
 * The text of [key]. Null when the key is absent or holds JSON null: the platform `optString` gives the word "null"
 * for a JSON null, and that word must not show as a rule name or a preset name.
 */
private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else optString(key)

/** The value of the one-scalar form `{"value": x}`, as text. Null when the JSON has a different form. */
private fun scalar(json: String?): String? {
    val parsed = parse(json) ?: return null
    if (!parsed.has(KEY_VALUE) || parsed.isNull(KEY_VALUE)) return null
    return parsed.opt(KEY_VALUE)?.toString()
}

/** The value of a JSON object that holds exactly one switch (a rule turned on or off). Null for any other form. */
private fun singleSwitch(json: String?): Boolean? {
    val parsed = parse(json) ?: return null
    if (parsed.length() != 1) return null
    return parsed.opt(parsed.keys().next()) as? Boolean
}

private const val KEY_VALUE = "value"
private const val KEY_PRESET = "preset"
private const val KEY_NAME = "name"
private const val RULE_TARGET_PREFIX = "rule:"
private const val ALL_RULES_TARGET = "rules:all"
private const val ROW_ID_PREFIX = "id:"
private const val UNKNOWN_NAME = "-"
private const val MAX_TEXT_CHARS = 80
