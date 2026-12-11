// The file is named for the group of functions it holds; SizeSplit is only a helper type of that group.
@file:Suppress("MatchingDeclarationName")

package dev.nightjar.app.feature.detail

import android.content.Context
import androidx.annotation.StringRes
import dev.nightjar.app.R
import dev.nightjar.app.core.security.NumberDisplay
import dev.nightjar.app.core.security.formatNumber
import dev.nightjar.app.data.model.MessageDetail
import dev.nightjar.app.domain.text.PolicyAction
import dev.nightjar.app.feature.rules.verdictLabelRes
import dev.nightjar.app.ui.components.TraceRow
import java.util.Locale

// The compact data rows of the Detail screen: key and value pairs, one fact each. The screen shows no sentence, so
// every fact that was a sentence is a row here.

/** The policy as data: the action word, then the preset name (or "Custom rules"), then "Blocking off". */
internal fun policyDataOf(
    context: Context,
    policy: DetailPolicy,
): String {
    val action =
        when (policy.action) {
            PolicyAction.ALLOW -> R.string.md_rule_allow
            PolicyAction.HOLD -> R.string.md_rule_hold
            PolicyAction.BLOCK -> R.string.md_rule_block
        }
    return listOfNotNull(
        context.getString(action),
        context.getString(presetNameRes(policy.preset) ?: R.string.v2det_v_custom),
        context.getString(R.string.v2det_v_blocking_off).takeIf { policy.notEnforced },
    ).joinToString(DATA_SEPARATOR)
}

/**
 * The Addresses rows after the sender: the recipient of a sent message, the service centre, the SIM with the
 * transport ([sim]) and the app that sent or received the message. Every number is masked like the sender. A field
 * without a real value has no row.
 */
internal fun addressRowsOf(
    context: Context,
    detail: MessageDetail,
    sim: String,
    display: NumberDisplay,
): List<DetailFact> =
    factsWithValue(
        listOfNotNull(
            formatNumber(detail.destination, display)?.let { DetailFact(context.getString(R.string.detail_to), it, mono = true) },
            formatNumber(detail.smsc, display)?.let { DetailFact(context.getString(R.string.v2det_k_smsc), it, mono = true) },
            DetailFact(context.getString(R.string.detail_sim), sim),
            detail.consumerPackage?.let { DetailFact(context.getString(R.string.v2det_k_app), it, mono = true) },
        ),
    )

/**
 * The header rows: the destination port, the content type, the parts of a multipart message with its reference
 * number, and the safety limit that changed the rule action, with its reason.
 */
internal fun headerRowsOf(
    context: Context,
    detail: MessageDetail,
): List<DetailFact> {
    val parts =
        if (detail.partsTotal > 1) {
            val reference = detail.concatRef?.let { "0x%02X".format(Locale.ROOT, it) }
            listOfNotNull("${detail.partsHave}/${detail.partsTotal}", reference).joinToString(DATA_SEPARATOR)
        } else {
            null
        }
    val limit =
        detail.clampedFrom?.let { from ->
            context.getString(
                R.string.v2det_clamp_value,
                context.getString(verdictLabelRes(from)),
                context.getString(verdictLabelRes(detail.verdict)),
            )
        }
    return factsWithValue(
        listOfNotNull(
            detail.destPort?.let { DetailFact(context.getString(R.string.detail_port), it.toString(), mono = true) },
            detail.contentType?.let { DetailFact(context.getString(R.string.detail_content_type), it, mono = true) },
            parts?.let { DetailFact(context.getString(R.string.v2det_k_part_count), it, mono = true) },
            limit?.let { DetailFact(context.getString(R.string.detail_clamp_label), it) },
            detail.clampReason?.takeIf { detail.clampedFrom != null }?.let {
                DetailFact(context.getString(R.string.v2det_k_clamp_reason), it, mono = true)
            },
        ),
    )
}

/** The status of a delivery report as one word. */
@StringRes
internal fun reportWordRes(status: String?): Int =
    when (status) {
        STATUS_DELIVERED -> R.string.v2det_report_delivered
        STATUS_PENDING -> R.string.v2det_report_pending
        STATUS_FAILED -> R.string.v2det_report_failed
        else -> R.string.v2det_report_unknown
    }

/** The pipeline trace with the ACK result ([ackResult], when the module reported one) and the outcome at the end. */
internal fun traceWithResult(
    context: Context,
    pipeline: List<TraceRow>,
    ackResult: Int?,
    fateText: String,
): List<TraceRow> =
    buildList {
        addAll(pipeline)
        ackResult?.let {
            add(
                TraceRow(
                    stage = context.getString(R.string.detail_ack),
                    relative = "",
                    detail = context.getString(R.string.detail_result, it),
                ),
            )
        }
        add(TraceRow(stage = context.getString(R.string.detail_fate), relative = "", detail = fateText))
    }

/**
 * How the bytes of a message divide: the TPDU header with the addresses ([header]), the user data header ([udh]),
 * the WSP header of a push ([wsp]) and the rest of the user data ([body]). A part that the message does not have
 * is 0.
 */
data class SizeSplit(
    val header: Int,
    val udh: Int,
    val wsp: Int,
    val body: Int,
) {
    val total: Int get() = header + udh + wsp + body
}

private const val NODE_USER_DATA = "user_data"
private const val NODE_UDL = "udl"
private const val NODE_UDH = "udh"
private const val NODE_WSP = "wsp_push"
private const val NODE_BODY = "body"

/**
 * Reads the size split from the flattened decoder tree. [total] is the number of stored bytes. A message of several
 * parts adds the parts together. A tree without a user data node (a cell broadcast page, an unreadable PDU) is all
 * body. Bad lengths from a malformed message never give a negative part, and the parts always add up to [total].
 */
fun sizeSplitOf(
    nodes: List<DecodedNode>,
    total: Int,
): SizeSplit {
    if (total <= 0) return SizeSplit(0, 0, 0, 0)
    var userData = 0
    var udh = 0
    var wsp = 0
    var sawUserData = false
    nodes.forEachIndexed { index, node ->
        when (node.name) {
            NODE_USER_DATA -> {
                // Only a group counts. The length octet at its start belongs to the TPDU header.
                if (node.value == null) {
                    sawUserData = true
                    val next = nodes.getOrNull(index + 1)
                    val lengthOctet = if (next != null && next.name == NODE_UDL && next.depth == node.depth + 1) next.length else 0
                    userData += (node.length - lengthOctet).coerceAtLeast(0)
                }
            }

            NODE_UDH -> {
                udh += node.length.coerceAtLeast(0)
            }

            NODE_WSP -> {
                wsp += (node.length - wspBodyLength(nodes, index)).coerceAtLeast(0)
            }
        }
    }
    if (!sawUserData) return SizeSplit(header = 0, udh = 0, wsp = 0, body = total)
    val data = userData.coerceAtMost(total)
    val udhBytes = udh.coerceAtMost(data)
    val wspBytes = wsp.coerceAtMost(data - udhBytes)
    return SizeSplit(header = total - data, udh = udhBytes, wsp = wspBytes, body = data - udhBytes - wspBytes)
}

/** The length of the body field directly under the WSP node at [wspIndex], or 0 when the push has no body. */
private fun wspBodyLength(
    nodes: List<DecodedNode>,
    wspIndex: Int,
): Int {
    val wsp = nodes[wspIndex]
    for (i in wspIndex + 1 until nodes.size) {
        val node = nodes[i]
        if (node.depth <= wsp.depth) break
        if (node.depth == wsp.depth + 1 && node.name == NODE_BODY) return node.length.coerceAtLeast(0)
    }
    return 0
}
