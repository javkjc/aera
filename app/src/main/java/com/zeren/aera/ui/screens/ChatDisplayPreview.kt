package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.ChatLine
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType

internal fun transcriptModeSummary(mode: String): String = when (mode) {
    "compact" -> "One collapsed work group. Tool names are hidden."
    "standard" -> "One collapsed work group. Tool names stay in its summary."
    "detailed" -> "The work group opens by default, showing reasoning and tool rows."
    else -> "No grouping. Every reasoning and tool row is shown and starts expanded."
}

private val previewReasoning = ChatLine(
    role = "reasoning",
    text = "I'll reproduce the failing test, then inspect the cache.",
    seq = 91_001L,
    timeMs = 1_000L,
)

private val previewTool = ChatLine(
    role = "tool_call",
    text = "read_file",
    detail = "{\"path\":\"src/Cache.kt\"}",
    seq = 91_002L,
    timeMs = 5_200L,
    callId = "display-preview",
)

@Composable
internal fun ChatDisplayModePreview(mode: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DshPalette.Surface,
        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "PREVIEW · ${mode.uppercase()}",
                style = DshType.SectionTitle.copy(color = DshPalette.Amber),
            )
            Text(
                "A sample turn showing how work details appear.",
                Modifier.padding(top = 2.dp),
                style = DshType.Caption.copy(color = DshPalette.TextMuted),
            )
            Column(Modifier.padding(top = 8.dp)) {
                if (mode == "verbose") {
                    ReasoningRow(previewReasoning, startExpanded = true)
                    Spacer(Modifier.height(4.dp))
                    ToolCallRow(previewTool, startExpanded = true)
                } else {
                    ProcessGroupRow(listOf(previewReasoning, previewTool), mode)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Found it: a stale cache entry was never cleared. Fixed and covered by a test.",
                    style = DshType.BodySmall.copy(color = DshPalette.Text),
                )
            }
        }
    }
}
