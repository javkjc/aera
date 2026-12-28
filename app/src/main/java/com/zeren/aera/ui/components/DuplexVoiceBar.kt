package com.zeren.aera.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.DuplexPhase
import com.zeren.aera.data.duplexPhaseLabel
import com.zeren.aera.effortDisplayName
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType

/** Compact control pill shown above the chat composer while orchestrated duplex voice is active. */
@Composable
fun DuplexVoiceBar(
    phase: DuplexPhase,
    partialTranscript: String,
    error: String?,
    onInterrupt: () -> Unit,
    onTogglePause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    inStandby: Boolean = false,
    onWakeStandby: (() -> Unit)? = null,
    reasoningEffort: String? = null,
    availableReasoningEfforts: List<String> = emptyList(),
    onSelectReasoningEffort: ((String) -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val canInterrupt = phase == DuplexPhase.SPEAKING || phase == DuplexPhase.THINKING
    val isStandby = phase == DuplexPhase.LISTENING && inStandby
    val isPaused = phase == DuplexPhase.PAUSED
    val isInformationalPause = isPaused && !error.isNullOrBlank() &&
        (error.startsWith("Paused", ignoreCase = true) || error.startsWith("Mic muted", ignoreCase = true))
    val subtitle = when {
        !error.isNullOrBlank() -> error
        phase == DuplexPhase.LISTENING && partialTranscript.isNotBlank() -> partialTranscript
        phase == DuplexPhase.SPEAKING -> "Tap anywhere here to speak"
        phase == DuplexPhase.THINKING -> "Working… tap here to steer or stop"
        isStandby -> "Quiet standby — speak or tap"
        phase == DuplexPhase.LISTENING -> "Speak naturally — sends automatically"
        phase == DuplexPhase.PAUSED -> "Mic paused · tap to resume"
        else -> ""
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(
                when {
                    canInterrupt -> Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onInterrupt()
                    }
                    isStandby && onWakeStandby != null -> Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onWakeStandby()
                    }
                    isPaused -> Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePause()
                    }
                    else -> Modifier
                }
            ),
        shape = RoundedCornerShape(12.dp),
        color = DshPalette.SurfaceHigh,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiveVoiceIndicator(phase = phase, error = error, inStandby = inStandby)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Duplex · ${duplexPhaseLabel(phase)}",
                    style = DshType.Caption.copy(
                        color = DshPalette.Text,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = subtitle,
                        style = DshType.Caption.copy(
                            color = when {
                                error != null && !isInformationalPause -> DshPalette.Danger
                                isInformationalPause -> DshPalette.Warning
                                else -> DshPalette.TextMuted
                            }
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (availableReasoningEfforts.isNotEmpty() && onSelectReasoningEffort != null) {
                var effortMenuExpanded by remember { mutableStateOf(false) }
                val currentEffortLabel = reasoningEffort
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.lowercase()
                    ?: availableReasoningEfforts.first().lowercase()
                Spacer(Modifier.width(6.dp))
                Box {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = DshPalette.Surface,
                        border = BorderStroke(1.dp, DshPalette.Outline),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { effortMenuExpanded = true },
                    ) {
                        Text(
                            text = "Think: $currentEffortLabel",
                            style = DshType.Caption.copy(
                                color = DshPalette.Text,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = effortMenuExpanded,
                        onDismissRequest = { effortMenuExpanded = false },
                    ) {
                        availableReasoningEfforts.forEach { effort ->
                            val selected = effort.equals(reasoningEffort, ignoreCase = true)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (selected) "${effortDisplayName(effort)} ✓" else effortDisplayName(effort),
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) DshPalette.Amber else DshPalette.Text,
                                    )
                                },
                                onClick = {
                                    effortMenuExpanded = false
                                    onSelectReasoningEffort(effort)
                                },
                            )
                        }
                    }
                }
            }
            if (phase == DuplexPhase.SPEAKING || phase == DuplexPhase.THINKING) {
                TextButton(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onInterrupt()
                }) {
                    Text("Interrupt", fontSize = 12.sp)
                }
            }
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTogglePause()
                },
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = if (phase == DuplexPhase.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = if (phase == DuplexPhase.PAUSED) "Resume duplex voice" else "Pause duplex voice",
                    tint = DshPalette.Text,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClose()
                },
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "End duplex voice",
                    tint = DshPalette.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Sleek top-center floating capsule (MacBook notch / Dynamic Island style) used in Computer View
 * so live spoken transcripts and interrupt controls stay visible in both portrait and landscape.
 */
@Composable
fun LiveNotchPill(
    phase: DuplexPhase,
    partialTranscript: String,
    error: String?,
    onInterrupt: () -> Unit,
    onTogglePause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    inStandby: Boolean = false,
    onWakeStandby: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val canInterrupt = phase == DuplexPhase.SPEAKING || phase == DuplexPhase.THINKING
    val isStandby = phase == DuplexPhase.LISTENING && inStandby
    val isPaused = phase == DuplexPhase.PAUSED
    val isInformationalPause = isPaused && !error.isNullOrBlank() &&
        (error.startsWith("Paused", ignoreCase = true) || error.startsWith("Mic muted", ignoreCase = true))
    val label = when {
        !error.isNullOrBlank() -> error
        partialTranscript.isNotBlank() && phase == DuplexPhase.LISTENING -> "\"$partialTranscript\""
        canInterrupt && partialTranscript.isBlank() ->
            if (phase == DuplexPhase.THINKING) "Working · tap" else "Speaking · tap"
        canInterrupt -> "\"$partialTranscript\""
        isStandby -> "Ready · speak"
        phase == DuplexPhase.LISTENING -> "Listening…"
        phase == DuplexPhase.PAUSED -> "Paused · tap to resume"
        else -> "Live"
    }
    Surface(
        modifier = modifier
            .widthIn(min = 160.dp, max = 380.dp)
            .animateContentSize()
            .clip(RoundedCornerShape(50))
            .then(
                when {
                    canInterrupt -> Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onInterrupt()
                    }
                    isStandby && onWakeStandby != null -> Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onWakeStandby()
                    }
                    isPaused -> Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePause()
                    }
                    else -> Modifier
                }
            ),
        shape = RoundedCornerShape(50),
        color = DshPalette.Ink.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, DshPalette.Outline),
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiveVoiceIndicator(phase = phase, error = error, inStandby = inStandby)
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = DshType.Meta.copy(
                    color = when {
                        error != null && !isInformationalPause -> DshPalette.Danger
                        isInformationalPause -> DshPalette.Warning
                        else -> DshPalette.Text
                    },
                    fontWeight = if (partialTranscript.isNotBlank()) FontWeight.Normal else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(4.dp))
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTogglePause()
                },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = if (phase == DuplexPhase.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = if (phase == DuplexPhase.PAUSED) "Resume Live voice" else "Pause Live voice",
                    tint = DshPalette.Text,
                    modifier = Modifier.size(17.dp),
                )
            }
            IconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClose()
                },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "End Live voice",
                    tint = DshPalette.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** Animated status indicator for Live voice: 3 equalizer bars, pulsing ring, or static dot. */
@Composable
fun LiveVoiceIndicator(
    phase: DuplexPhase,
    error: String?,
    modifier: Modifier = Modifier,
    inStandby: Boolean = false,
) {
    val dotColor = duplexDotColor(phase, error)
    Box(
        modifier = modifier.size(width = 15.dp, height = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            error == null && ((phase == DuplexPhase.LISTENING && !inStandby) || phase == DuplexPhase.SPEAKING) -> {
                val transition = rememberInfiniteTransition(label = "liveVoiceBars")
                val offsets = listOf(0, 170, 340)
                val barHeights = offsets.mapIndexed { index, offsetMs ->
                    val animated by transition.animateFloat(
                        initialValue = 5f,
                        targetValue = 14f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                            initialStartOffset = StartOffset(offsetMs),
                        ),
                        label = "liveBar$index",
                    )
                    animated
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    barHeights.forEach { barHeight ->
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(barHeight.dp)
                                .clip(RoundedCornerShape(50))
                                .background(dotColor),
                        )
                    }
                }
            }
            error == null && phase == DuplexPhase.THINKING -> {
                val transition = rememberInfiniteTransition(label = "liveThinkingPulse")
                val ringSize by transition.animateFloat(
                    initialValue = 10f,
                    targetValue = 16f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "liveThinkingRingSize",
                )
                val ringAlpha by transition.animateFloat(
                    initialValue = 0.72f,
                    targetValue = 0.16f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "liveThinkingRingAlpha",
                )
                Box(
                    modifier = Modifier
                        .size(ringSize.dp)
                        .border(1.5.dp, dotColor.copy(alpha = ringAlpha), CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            }
        }
    }
}

@Composable
private fun duplexDotColor(phase: DuplexPhase, error: String?): Color {
    val isInformationalPause = phase == DuplexPhase.PAUSED && !error.isNullOrBlank() &&
        (error.startsWith("Paused", ignoreCase = true) || error.startsWith("Mic muted", ignoreCase = true))
    return when {
        error != null && !isInformationalPause -> DshPalette.Danger
        isInformationalPause -> DshPalette.Warning
        phase == DuplexPhase.LISTENING -> DshPalette.Success
        phase == DuplexPhase.SPEAKING -> MaterialTheme.colorScheme.primary
        phase == DuplexPhase.THINKING -> DshPalette.Warning
        else -> DshPalette.TextMuted
    }
}
