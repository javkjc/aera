package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.ApprovalRequest
import com.zeren.aera.data.QuestionRequest
import com.zeren.aera.data.formatQuestionWait
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.MarkdownText

@Composable
internal fun QuestionDialog(
    request: QuestionRequest,
    remainingMs: Long? = null,
    onAnswer: (List<Pair<String, List<String>>>) -> Unit,
) {
    var selected by remember(request) { mutableStateOf<Map<String, Set<String>>>(emptyMap()) }
    val intentKind = request.questions.firstNotNullOfOrNull { it.intent?.kind }
    val heading = when {
        intentKind == "plan-review" -> "Plan review"
        intentKind == "approval" -> "Approval requested"
        request.timed -> "Question · timed"
        else -> "Question"
    }
    val decisionKind = intentKind == "plan-review" || intentKind == "approval"
    val decisionReady = !decisionKind || request.questions.all { selected[it.id].orEmpty().isNotEmpty() }
    Dialog(onDismissRequest = {}) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(heading, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                if (intentKind == "plan-review") {
                    Text(
                        "Review the plan, then choose whether to approve it.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (intentKind == "approval") {
                    Text(
                        "Choose whether to allow this request.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (request.timed && remainingMs != null) {
                    Text(
                        formatQuestionWait(remainingMs),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (request.state == "continued") {
                    Text(
                        "The agent has continued. Your answer will be sent as a follow-up message.",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (request.timed) {
                    Text(
                        "Timed question — the agent can continue when the timer ends; you can still answer afterwards.",
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(request.questions, key = { it.id }) { q ->
                        Column {
                            q.header?.let { header ->
                                Text(header, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            }
                            Text(q.question, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            q.detail?.takeIf { it.isNotBlank() }?.let { MarkdownText(it) }
                            q.options.forEach { option ->
                                val isSelected = selected[q.id]?.contains(option.label) == true
                                val isApprove = q.intent?.approve == option.label
                                val isReject = q.intent?.reject == option.label ||
                                    (q.intent?.kind == "plan-review" && !isApprove)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clickable {
                                        val old = selected[q.id].orEmpty()
                                        val next = if (q.multiSelect) {
                                            if (option.label in old) old - option.label else old + option.label
                                        } else {
                                            setOf(option.label)
                                        }
                                        selected = selected + (q.id to next)
                                    },
                                ) {
                                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                        Text(
                                            (if (isSelected) "✓ " else "") + option.label,
                                            fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (isApprove || isReject) {
                                            Text(
                                                when {
                                                    isApprove && q.intent?.kind == "plan-review" -> "Approves this plan"
                                                    isApprove -> "Allows this request"
                                                    q.intent?.kind == "plan-review" -> "Declines this plan"
                                                    else -> "Rejects this request"
                                                },
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isApprove) DshPalette.SuccessText else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        option.description?.takeIf { it.isNotBlank() }?.let {
                                            Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!decisionKind) {
                        TextButton(onClick = { onAnswer(request.questions.map { it.id to emptyList<String>() }) }) { Text("Skip") }
                        Spacer(Modifier.width(6.dp))
                    }
                    Button(
                        onClick = {
                            onAnswer(request.questions.map { it.id to (selected[it.id] ?: emptySet()).toList() })
                        },
                        enabled = decisionReady,
                    ) {
                        Text(
                            when (intentKind) {
                                "plan-review" -> "Submit plan decision"
                                "approval" -> "Submit approval decision"
                                else -> "Send answer"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ApprovalDialog(
    request: ApprovalRequest,
    busy: Boolean,
    error: String?,
    onDecide: (String) -> Unit,
) {
    Dialog(onDismissRequest = {}) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("Approval requested", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Text(request.toolName, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                request.callId?.let { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                request.reason?.takeIf { it.isNotBlank() }?.let {
                    Text(it, Modifier.padding(top = 8.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Allow this tool action once? The decision applies only to this request.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 11.sp, color = DshPalette.Danger) }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { onDecide("rejected") }, enabled = !busy) { Text("Reject") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { onDecide("allowed-once") }, enabled = !busy) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Allow once")
                    }
                }
            }
        }
    }
}
