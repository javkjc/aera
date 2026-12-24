package com.zeren.aera

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.SessionProjectionSnapshot
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.SubagentCatalogEntryView
import com.zeren.aera.data.TurnOutlineEntry
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.SettledUserQuestionView
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.serialization.json.add

@Composable
internal fun InfoTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        ),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onClick() },
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SessionInfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, Modifier.width(96.dp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "—" }, Modifier.weight(1f), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionInfoSheet(
    session: SessionRow,
    modelName: String,
    modelEffort: String? = null,
    agentPreset: String,
    workingDirectory: String,
    permission: String,
    turns: Int?,
    steps: Int?,
    totalTokens: Long?,
    ctxUsed: Int?,
    ctxWindow: Int?,
    outline: List<TurnOutlineEntry>,
    trajectoryLines: List<ChatLine> = emptyList(),
    trajectoryHasMore: Boolean = false,
    trajectoryLoading: Boolean = false,
    onLoadMoreTrajectory: () -> Unit = {},
    answeredQuestions: List<SettledUserQuestionView> = emptyList(),
    snapshot: SessionProjectionSnapshot = SessionProjectionSnapshot(),
    onDismiss: () -> Unit,
    onJumpToTurn: (Long) -> Unit,
    onOpenSubagent: (String, String) -> Unit = { _, _ -> },
    initialTab: Int = 0,
) {
    var tab by remember(initialTab) { mutableStateOf(initialTab) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val turnCount = turns ?: outline.size
    val used = ctxUsed
    val window = ctxWindow
    val ctxPct = if (used != null && window != null && window > 0) {
        (used * 100.0 / window).toInt().coerceIn(0, 100)
    } else null
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DshPalette.Surface,
        contentColor = DshPalette.Text,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.9f).padding(horizontal = 18.dp).padding(bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Session", Modifier.weight(1f), style = DshType.Title.copy(fontSize = 18.sp, color = DshPalette.Text))
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close session info",
                        modifier = Modifier.size(16.dp),
                        tint = DshPalette.TextMuted,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                SessionStatTile(
                    label = "Context",
                    value = if (ctxPct != null) "$ctxPct%" else "—",
                    detail = if (ctxPct != null) "${formatTokens(used!!)} / ${formatTokens(window!!)}" else null,
                    modifier = Modifier.weight(1f),
                )
                SessionStatTile(
                    label = "Turns", value = turnCount.toString(), modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SessionStatTile(
                    label = "Steps", value = steps?.toString() ?: "—", modifier = Modifier.weight(1f),
                )
                SessionStatTile(
                    label = "Tokens", value = formatTokenCount(totalTokens ?: 0L), modifier = Modifier.weight(1f),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
            ) {
                InfoTab("Info", selected = tab == 0) { tab = 0 }
                InfoTab("Usage", selected = tab == 1) { tab = 1 }
                InfoTab("Trajectory · ${outline.size}", selected = tab == 2) { tab = 2 }
                InfoTab(
                    "Answers · ${answeredQuestions.size}",
                    selected = tab == 3,
                ) { tab = 3 }
                InfoTab(
                    "Agents" + if (snapshot.subagents.isNotEmpty()) " · ${snapshot.subagents.size}" else "",
                    selected = tab == 4,
                ) { tab = 4 }
            }
            Spacer(Modifier.height(8.dp))
            when (tab) {
                0 -> {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        SessionInfoRow("Title", session.title)
                        SessionFullValue("Session ID", session.id)
                        SessionFullValue("Directory", workingDirectory)
                        SessionInfoRow("Preset", agentPreset)
                        SessionInfoRow("Model", modelName + (modelEffort?.let { " · $it" } ?: ""))
                        SessionInfoRow("Permission", permissionLabel(permission))
                        SessionInfoRow(
                            "Plan mode",
                            when {
                                snapshot.planPending -> "Changing…"
                                snapshot.planActive -> "Active"
                                else -> "Off"
                            },
                        )
                        snapshot.goal?.let { goal ->
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = DshPalette.SurfaceRaised,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("GOAL", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                                    Text(
                                        goal.objective,
                                        style = DshType.BodySmall.copy(color = DshPalette.Text),
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                    Text(
                                        "${goal.phase} · rounds ${goal.roundsStarted ?: "—"}/${goal.maxGoalRounds ?: "—"}",
                                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                    goal.blockedReason?.let { reason ->
                                        Text(
                                            reason,
                                            style = DshType.Caption.copy(color = DshPalette.Danger),
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> SessionUsageTab(snapshot, Modifier.weight(1f))
                2 -> SessionTrajectoryTab(
                    outline, trajectoryLines, onJumpToTurn, Modifier.weight(1f),
                    trajectoryHasMore, trajectoryLoading, onLoadMoreTrajectory,
                )
                3 -> SessionAnswersTab(answeredQuestions, Modifier.weight(1f))
                else -> SessionAgentsTab(snapshot.subagents, onOpenSubagent, Modifier.weight(1f))
            }
        }
    }
}


@Composable
internal fun SessionTrajectoryTab(
    outline: List<TurnOutlineEntry>,
    trajectoryLines: List<ChatLine>,
    onJumpToTurn: (Long) -> Unit,
    modifier: Modifier = Modifier,
    hasMoreEvents: Boolean = false,
    loadingEvents: Boolean = false,
    onLoadMoreEvents: () -> Unit = {},
) {
    var events by remember { mutableStateOf(false) }
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            InfoTab("Turns · ${outline.size}", selected = !events) { events = false }
            InfoTab("Events · ${trajectoryLines.size}", selected = events) { events = true }
        }
        Spacer(Modifier.height(6.dp))
        if (events) {
            if (trajectoryLines.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    Text("No loaded events for this session.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(trajectoryLines, key = { _, line -> "event-${line.seq}-${line.role}" }) { _, line ->
                        val body = line.result?.takeIf { it.isNotBlank() }
                            ?: line.text.takeIf { it.isNotBlank() }
                            ?: line.detail.orEmpty()
                        Surface(shape = RoundedCornerShape(12.dp), color = DshPalette.SurfaceRaised, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
                                Text(
                                    "${line.role.uppercase()} · event ${line.seq}",
                                    style = DshType.SectionTitle.copy(color = DshPalette.TextMuted),
                                )
                                Text(
                                    body.ifBlank { "(empty)" },
                                    Modifier.padding(top = 3.dp),
                                    style = DshType.BodySmall.copy(color = DshPalette.TextSecondary),
                                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (hasMoreEvents) {
                        item(key = "trajectory-load-older") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                if (loadingEvents) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    TextButton(onClick = onLoadMoreEvents) { Text("Load older events") }
                                }
                            }
                        }
                    }
                }
            }
        } else if (outline.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text("No turn outline returned for this session.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
            }
        } else {
            Text(
                "Tap a turn to jump; older turns page in automatically.",
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
            )
            Spacer(Modifier.height(6.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(outline, key = { _, e -> "turn-${e.turn}-${e.seq}" }) { _, entry ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = DshPalette.SurfaceRaised,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onJumpToTurn(entry.seq) },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(entry.turn.toString(), Modifier.width(24.dp), style = DshType.Caption.copy(color = DshPalette.Amber, fontWeight = FontWeight.SemiBold))
                            Column(Modifier.weight(1f)) {
                                Text(entry.prompt.ifBlank { "(no prompt preview)" }, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = DshPalette.Text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                if (entry.response.isNotBlank()) {
                                    Text(entry.response, fontSize = 11.sp, color = DshPalette.TextMuted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Jump to turn ${entry.turn}", tint = DshPalette.TextMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SessionAnswersTab(answers: List<SettledUserQuestionView>, modifier: Modifier = Modifier) {
    if (answers.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
            Text("No answered questions yet.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
        }
        return
    }
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(answers.asReversed(), key = { _, answer -> answer.callId }) { _, answer ->
            Surface(shape = RoundedCornerShape(12.dp), color = DshPalette.SurfaceRaised, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(
                        "ANSWERED · ${answer.callId.takeLast(8)}",
                        style = DshType.SectionTitle.copy(color = DshPalette.TextMuted),
                    )
                    val visible = answer.answers.filter { it.selected.isNotEmpty() || !it.custom.isNullOrBlank() }
                    if (visible.isEmpty()) {
                        Text("No selected answer was recorded.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    } else {
                        visible.forEach { item ->
                            val value = item.custom?.takeIf { it.isNotBlank() } ?: item.selected.joinToString(" · ")
                            Text(
                                value,
                                Modifier.padding(top = 4.dp),
                                style = DshType.BodySmall.copy(color = DshPalette.TextSecondary),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SessionStatTile(label: String, value: String, detail: String? = null, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DshPalette.SurfaceRaised,
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = DshType.Meta.copy(color = DshPalette.TextMuted))
            Text(
                value,
                style = DshType.Title.copy(color = DshPalette.Text),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            detail?.let {
                Text(
                    it,
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun SessionFullValue(label: String, value: String) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = DshType.Meta.copy(color = DshPalette.TextMuted))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                value.ifBlank { "—" },
                Modifier.weight(1f),
                style = DshType.Mono.copy(color = DshPalette.Text),
                maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false,
            )
            if (value.isNotBlank()) {
                IconButton(onClick = { copyText(context, value) }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Copy $label",
                        modifier = Modifier.size(14.dp),
                        tint = DshPalette.TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SessionUsageRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
        Text(value, style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium))
    }
}

@Composable
internal fun SessionUsageTab(snapshot: SessionProjectionSnapshot, modifier: Modifier = Modifier) {
    Column(modifier.verticalScroll(rememberScrollState())) {
        Text("TOKEN BREAKDOWN", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
        val usage = snapshot.tokenUsage
        if (usage == null) {
            Text("No token usage recorded.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
        } else {
            SessionUsageRow("Uncached input", formatTokenCount(usage.uncachedInput))
            SessionUsageRow("Cache read", formatTokenCount(usage.cacheRead))
            SessionUsageRow("Cache write", formatTokenCount(usage.cacheWrite))
            SessionUsageRow("Output", formatTokenCount(usage.output))
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = DshPalette.Divider)
            SessionUsageRow("Total", formatTokenCount(usage.total))
        }
        Spacer(Modifier.height(14.dp))
        Text("TIMING", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
        val timings = buildList {
            snapshot.llmMs?.takeIf { it > 0 }?.let { add("LLM" to it) }
            snapshot.toolMs?.takeIf { it > 0 }?.let { add("Tools" to it) }
            snapshot.ttftMs?.takeIf { it > 0 }?.let { add("Time to first token" to it) }
            snapshot.decodeMs?.takeIf { it > 0 }?.let { add("Decode" to it) }
            snapshot.subagentTiming?.settledMs?.takeIf { it > 0 }?.let { add("Subagent time" to it) }
        }
        if (timings.isEmpty()) {
            Text("No timing metrics recorded.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
        } else {
            for ((label, value) in timings) SessionUsageRow(label, formatDuration(value))
        }
    }
}

@Composable
internal fun SessionAgentsTab(
    subagents: List<SubagentCatalogEntryView>,
    onOpenSubagent: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (subagents.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
            Text("No subagent sessions recorded for this session.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
        }
        return
    }
    val now = System.currentTimeMillis()
    Column(modifier) {
        Text(
            "Direct child sessions",
            style = DshType.Meta.copy(color = DshPalette.TextMuted),
            modifier = Modifier.padding(bottom = 6.dp),
        )
        LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(subagents, key = { it.id }) { entry ->
                val title = entry.label ?: entry.name ?: "Subagent"
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DshPalette.SurfaceRaised,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenSubagent(entry.id, title) },
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                title,
                                style = DshType.TitleSmall.copy(color = DshPalette.Text),
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            val details = listOfNotNull(
                                entry.name?.takeIf { it != title },
                                entry.mode,
                                entry.createdAt?.let { formatRelativeTime(it, now) },
                            ).joinToString(" · ")
                            if (details.isNotBlank()) {
                                Text(details, style = DshType.Caption.copy(color = DshPalette.TextMuted))
                            }
                        }
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = "Open subagent",
                            tint = DshPalette.TextMuted,
                        )
                    }
                }
            }
        }
    }
}
