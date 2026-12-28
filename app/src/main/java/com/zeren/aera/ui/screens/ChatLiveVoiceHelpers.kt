package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.DuplexPhase
import com.zeren.aera.data.RulesVoicePresenter
import com.zeren.aera.data.sanitizeForSpeech
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DuplexVoiceManager
import com.zeren.aera.ui.components.DuplexVoiceBar
import com.zeren.aera.ui.components.LiveNotchPill

internal fun computeComputerViewActivityLabel(
    sending: Boolean,
    lines: List<ChatLine>,
    liveText: String,
): String? {
    if (!sending) return null
    val activeTool = lines.lastOrNull { it.role == "tool_call" && it.result == null }
    return when {
        activeTool != null ->
            RulesVoicePresenter.formatToolProgressCallout(activeTool.text)
                ?: "Working on ${activeTool.text}…"
        liveText.isNotBlank() -> "Responding…"
        else -> "Thinking…"
    }
}

internal fun computeComputerViewActivityDetail(
    sending: Boolean,
    lines: List<ChatLine>,
    liveText: String,
    liveReasoning: String,
): String? {
    if (!sending) return null
    val activeTool = lines.lastOrNull { it.role == "tool_call" && it.result == null }
    return when {
        activeTool != null -> buildString {
            append(activeTool.text)
            activeTool.detail?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append(": ")
                append(it)
            }
        }.take(240)
        liveText.isNotBlank() -> liveText.trim().takeLast(240)
        liveReasoning.isNotBlank() -> liveReasoning.trim().takeLast(240)
        else -> null
    }
}

internal fun computeComputerViewLiveCaption(
    sending: Boolean,
    liveText: String,
    turnStartAssistantKey: String?,
    lastAssistantKey: String?,
    lastAssistantText: String,
    settledCaption: String?,
): String? {
    if (!sending) return settledCaption
    val candidate = when {
        liveText.isNotBlank() -> liveText
        turnStartAssistantKey != null && lastAssistantKey != turnStartAssistantKey -> lastAssistantText
        else -> ""
    }
    return sanitizeForSpeech(candidate).trim().take(220).takeIf { it.isNotEmpty() }
}

@Composable
internal fun ChatDuplexVoiceBar(
    duplex: DuplexVoiceManager,
    onClose: () -> Unit,
    reasoningEffort: String? = null,
    availableReasoningEfforts: List<String> = emptyList(),
    onSelectReasoningEffort: ((String) -> Unit)? = null,
) {
    if (duplex.isActive || !duplex.statusError.isNullOrBlank()) {
        DuplexVoiceBar(
            phase = duplex.phase,
            partialTranscript = duplex.partialTranscript,
            error = duplex.statusError,
            inStandby = duplex.inStandby,
            onWakeStandby = { duplex.wakeFromStandby() },
            onInterrupt = { duplex.interrupt() },
            onTogglePause = {
                if (duplex.phase == DuplexPhase.PAUSED) duplex.resume() else duplex.pause()
            },
            onClose = onClose,
            reasoningEffort = reasoningEffort,
            availableReasoningEfforts = availableReasoningEfforts,
            onSelectReasoningEffort = onSelectReasoningEffort,
        )
    }
}

@Composable
internal fun ComputerViewVoiceOverlay(
    duplex: DuplexVoiceManager,
    onClose: () -> Unit,
) {
    LiveNotchPill(
        phase = duplex.phase,
        partialTranscript = duplex.partialTranscript,
        error = duplex.statusError,
        inStandby = duplex.inStandby,
        onWakeStandby = { duplex.wakeFromStandby() },
        onInterrupt = { duplex.interrupt() },
        onTogglePause = {
            if (duplex.phase == DuplexPhase.PAUSED) duplex.resume() else duplex.pause()
        },
        onClose = onClose,
    )
}

@Composable
internal fun GatekeeperNoticeBanner(
    heldVoiceTranscript: String?,
    gatekeeperNotice: String?,
    onSendAnyway: (String) -> Unit,
    onDismissHeld: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
    localReplyOriginalTranscript: String? = null,
    onAskDeepSeek: ((String) -> Unit)? = null,
) {
    heldVoiceTranscript?.let { held ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = DshPalette.SurfaceHigh,
            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
            modifier = modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    Text(
                        gatekeeperNotice ?: "Voice turn sounded incomplete",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DshPalette.Amber,
                    )
                    Text(
                        held,
                        fontSize = 12.sp,
                        color = DshPalette.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = { onSendAnyway(held) }) {
                    Text("Send anyway", fontSize = 12.sp)
                }
                TextButton(onClick = onDismissHeld) {
                    Text("Dismiss", fontSize = 12.sp)
                }
            }
        }
    }
    if (heldVoiceTranscript == null && gatekeeperNotice != null) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = DshPalette.SurfaceVariant,
            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
            modifier = modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    gatekeeperNotice,
                    Modifier.weight(1f).padding(vertical = 6.dp),
                    fontSize = 11.sp,
                    color = DshPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val escalationTranscript = localReplyOriginalTranscript?.takeIf { it.isNotBlank() }
                if (escalationTranscript != null && onAskDeepSeek != null) {
                    TextButton(
                        onClick = { onAskDeepSeek(escalationTranscript) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Ask DeepSeek", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                IconButton(onClick = onDismissNotice, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Dismiss gatekeeper notice",
                        modifier = Modifier.size(14.dp),
                        tint = DshPalette.TextMuted,
                    )
                }
            }
        }
    }
}
