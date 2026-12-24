package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.ScheduleDeliveryView
import com.zeren.aera.data.ScheduleHistoryView
import com.zeren.aera.data.ScheduleInfo
import com.zeren.aera.data.ScheduleRunOutcome
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.scheduleDelete
import com.zeren.aera.data.scheduleHistory
import com.zeren.aera.data.scheduleRun
import com.zeren.aera.data.scheduleView
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SchedulesTab(
    schedules: List<ScheduleInfo>,
    total: Int,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onOpen: (ScheduleInfo) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        loading && schedules.isEmpty() -> Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Text("Loading schedules…", style = DshType.Meta.copy(color = DshPalette.TextMuted))
            }
        }
        error != null -> ErrorState(error, onRetry, modifier)
        schedules.isEmpty() -> Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No schedules yet.", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                TextButton(onClick = onCreate) { Text("+ New schedule", color = DshPalette.Amber) }
            }
        }
        else -> LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "schedules-summary") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Host-wide · ${if (total > 0) total else schedules.size} total",
                        Modifier.weight(1f),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    TextButton(onClick = onCreate) { Text("+ New", color = DshPalette.Amber) }
                }
            }
            items(schedules, key = { it.id }) { schedule -> ScheduleCard(schedule) { onOpen(schedule) } }
            item(key = "schedules-bottom") { Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun ScheduleCard(schedule: ScheduleInfo, onClick: () -> Unit) {
    val color = scheduleStatusColor(schedule.status)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = DshPalette.SurfaceRaised,
        border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(7.dp))
                Text(
                    schedule.title,
                    Modifier.weight(1f),
                    style = DshType.TitleSmall.copy(color = DshPalette.Text),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Icon(Icons.Filled.ChevronRight, contentDescription = "Open schedule", tint = DshPalette.TextMuted)
            }
            Text(
                scheduleTimingText(schedule),
                Modifier.padding(top = 4.dp),
                style = DshType.BodySmall.copy(color = DshPalette.TextSecondary),
            )
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(schedule.status, style = DshType.Caption.copy(color = color, fontWeight = FontWeight.Medium))
                schedule.scheduledAt?.let {
                    Text(
                        " · next ${formatIsoLocal(it)}",
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (schedule.executionActive) {
                    Text(" · running now", style = DshType.Caption.copy(color = DshPalette.Amber))
                }
            }
        }
    }
}

private fun scheduleStatusColor(status: String): androidx.compose.ui.graphics.Color = when (status) {
    "active" -> DshPalette.Success
    "paused" -> DshPalette.Warning
    "ended" -> DshPalette.TextMuted
    else -> DshPalette.TextMuted
}

private fun formatSpan(seconds: Long?): String {
    if (seconds == null) return "—"
    val s = seconds.coerceAtLeast(0)
    return when {
        s >= 86400L -> "${s / 86400}d ${(s % 86400) / 3600}h"
        s >= 3600L -> "${s / 3600}h ${(s % 3600) / 60}m"
        s >= 60L -> "${s / 60}m ${s % 60}s"
        else -> "${s}s"
    }
}

private fun scheduleTimingText(s: ScheduleInfo): String = when (s.kind) {
    "after" -> "One-shot · after ${formatSpan(s.afterSeconds)}"
    "at" -> "One-shot · at ${formatIsoLocal(s.scheduledAt)}"
    "every" -> "Repeats · every ${formatSpan(s.everySeconds)}"
    "daily" -> "Daily · ${s.time ?: "—"} ${s.timeZone.orEmpty()}".trim()
    "weekly" -> {
        val days = s.weekdays.joinToString(",") { n ->
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").getOrNull(n - 1) ?: n.toString()
        }
        "Weekly · $days at ${s.time ?: "—"} ${s.timeZone.orEmpty()}".trim()
    }
    "cron" -> "Cron · ${s.cronExpression ?: "—"} (${s.timeZone.orEmpty()})".trim()
    "rrule" -> "RRULE · ${s.rrule?.replace('\n', ' ') ?: "—"}"
    else -> s.kind.ifBlank { "Schedule" }
}

private fun formatIsoLocal(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    val instant = runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull() ?: return iso
    return DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(instant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleDetailSheet(
    initial: ScheduleInfo,
    client: DshClient,
    sessions: List<SessionRow>,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    onEdit: (ScheduleInfo) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var schedule by remember(initial.id) { mutableStateOf(initial) }
    var history by remember(initial.id) { mutableStateOf<ScheduleHistoryView?>(null) }
    var loading by remember(initial.id) { mutableStateOf(true) }
    var error by remember(initial.id) { mutableStateOf<String?>(null) }
    var reload by remember(initial.id) { mutableStateOf(0) }
    var confirmRun by remember(initial.id) { mutableStateOf(false) }
    var confirmDelete by remember(initial.id) { mutableStateOf(false) }
    var busy by remember(initial.id) { mutableStateOf(false) }
    var notice by remember(initial.id) { mutableStateOf<String?>(null) }
    var actionError by remember(initial.id) { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sessionsById = remember(sessions) { sessions.associateBy { it.id } }

    LaunchedEffect(initial.id, reload) {
        loading = true
        error = null
        try {
            val latest = withContext(Dispatchers.IO) { client.scheduleView(initial.id) }
            if (latest == null) {
                error = "Schedule not found. It may have been deleted or expired."
            } else {
                schedule = latest
                history = withContext(Dispatchers.IO) { client.scheduleHistory(initial.id, limit = 20) }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DshPalette.Surface,
        contentColor = DshPalette.Text,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 18.dp).padding(bottom = 18.dp)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Schedule", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text("Details & delivery history", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close schedule detail", modifier = Modifier.size(16.dp), tint = DshPalette.TextMuted)
                }
            }
            Text(
                schedule.title,
                Modifier.padding(top = 4.dp),
                style = DshType.Title.copy(color = DshPalette.Text),
                maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    schedule.status,
                    style = DshType.Caption.copy(color = scheduleStatusColor(schedule.status), fontWeight = FontWeight.SemiBold),
                )
                schedule.executionActive.takeIf { it }?.let {
                    Text(" · run active", style = DshType.Caption.copy(color = DshPalette.Amber))
                }
            }
            Text(
                scheduleTimingText(schedule),
                Modifier.padding(top = 4.dp),
                style = DshType.BodySmall.copy(color = DshPalette.TextSecondary),
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                schedule.scheduledAt?.let {
                    Text("Next occurrence", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                    Text(formatIsoLocal(it), style = DshType.BodySmall.copy(color = DshPalette.Text))
                }
                val target = schedule.targetKind
                val targetText = when (target) {
                    "session", "new_once" -> sessionsById[schedule.targetSessionId]?.title
                        ?: schedule.targetSessionId?.let { "Session ${it.takeLast(8)}" }
                        ?: "—"
                    "new" -> "New session each run"
                    else -> target ?: "—"
                }
                Text("TARGET", style = DshType.SectionTitle.copy(color = DshPalette.Amber), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                Text(targetText, style = DshType.BodySmall.copy(color = DshPalette.Text))
                schedule.targetCwd?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = DshType.MonoSmall.copy(color = DshPalette.TextMuted))
                }
                schedule.targetAgentPreset?.takeIf { it.isNotBlank() }?.let {
                    Text("Preset: $it", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                }
                Text("PROMPT", style = DshType.SectionTitle.copy(color = DshPalette.Amber), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                Surface(shape = RoundedCornerShape(10.dp), color = DshPalette.ToolBackground, modifier = Modifier.fillMaxWidth()) {
                    Text(schedule.prompt, Modifier.padding(10.dp), style = DshType.BodySmall.copy(color = DshPalette.CodeText))
                }
                schedule.lastDelivery?.let { delivery ->
                    Text("LAST DELIVERY", style = DshType.SectionTitle.copy(color = DshPalette.Amber), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    Text(
                        "Delivered ${formatIsoLocal(delivery.deliveredAt)} · scheduled ${formatIsoLocal(delivery.scheduledAt)}",
                        style = DshType.Caption.copy(color = DshPalette.TextSecondary),
                    )
                }
                Text("HISTORY", style = DshType.SectionTitle.copy(color = DshPalette.Amber), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                when {
                    loading -> Text("Loading history…", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    error != null -> Text(error ?: "", style = DshType.Meta.copy(color = DshPalette.Danger))
                    history == null || history!!.missCode != null ->
                        Text("No saved delivery history.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    history!!.records.isEmpty() ->
                        Text("No deliveries recorded yet.", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    else -> {
                        for (record in history!!.records) DeliveryHistoryRow(record, sessionsById)
                        if (history!!.earlierRecordsUnavailable) {
                            Text("Earlier deliveries are unavailable on this host.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                        if (history!!.earlierRecordsPruned) {
                            Text("Some older deliveries were removed by retention.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                    }
                }
                notice?.let { Text(it, style = DshType.BodySmall.copy(color = DshPalette.Success), modifier = Modifier.padding(top = 8.dp)) }
                actionError?.let { Text(it, style = DshType.BodySmall.copy(color = DshPalette.Danger), modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(12.dp))
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = { confirmDelete = true },
                    enabled = !busy,
                ) { Text("Delete", color = if (busy) DshPalette.TextMuted else DshPalette.Danger) }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { onEdit(schedule) },
                    enabled = !busy,
                ) { Text("Edit", color = if (busy) DshPalette.TextMuted else DshPalette.TextSecondary) }
                TextButton(
                    onClick = { confirmRun = true },
                    enabled = !busy && !schedule.executionActive,
                ) {
                    Text(
                        if (busy) "Working…" else if (schedule.executionActive) "Run pending" else "Run now",
                        color = if (busy || schedule.executionActive) DshPalette.TextMuted else DshPalette.Amber,
                    )
                }
            }
        }
    }
    if (confirmRun) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmRun = false },
            title = { Text("Run schedule now?") },
            text = {
                Text("Deliver “${schedule.title}” to its target now? The regular schedule is not changed.")
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        confirmRun = false
                        busy = true
                        notice = null
                        actionError = null
                        scope.launch {
                            try {
                                when (val outcome = withContext(Dispatchers.IO) { client.scheduleRun(schedule.id) }) {
                                    is ScheduleRunOutcome.Updated -> {
                                        schedule = outcome.schedule
                                        notice = "Run requested. Delivery is queued."
                                        onChanged()
                                        reload++
                                    }
                                    is ScheduleRunOutcome.Refused -> {
                                        actionError = when (outcome.code) {
                                            "schedule_execution_pending" -> "A run is already pending for this schedule."
                                            "schedule_not_found" -> "This schedule no longer exists."
                                            else -> "The host refused the run: ${outcome.code}"
                                        }
                                    }
                                }
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                actionError = t.message ?: t.javaClass.simpleName
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Run now", color = DshPalette.Amber) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { confirmRun = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmDelete = false },
            title = { Text("Delete schedule?") },
            text = {
                Text("Remove “${schedule.title}” from this host? This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        confirmDelete = false
                        busy = true
                        notice = null
                        actionError = null
                        scope.launch {
                            try {
                        withContext(Dispatchers.IO) { client.scheduleDelete(schedule.id, schedule.updatedAt) }
                                onChanged()
                                onDismiss()
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                actionError = t.message ?: t.javaClass.simpleName
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Delete", color = DshPalette.Danger) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DeliveryHistoryRow(record: ScheduleDeliveryView, sessionsById: Map<String, SessionRow>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            "Delivered ${formatIsoLocal(record.deliveredAt)}",
            style = DshType.BodySmall.copy(color = DshPalette.Text),
        )
        Text(
            "Scheduled ${formatIsoLocal(record.scheduledAt)} · " +
                (sessionsById[record.targetSessionId]?.title ?: "Session ${record.targetSessionId?.takeLast(8) ?: "—"}"),
            style = DshType.Caption.copy(color = DshPalette.TextMuted),
        )
        record.prompt?.takeIf { it.isNotBlank() }?.let {
            Text(
                it.take(240),
                style = DshType.MonoSmall.copy(color = DshPalette.TextMuted),
                maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
    HorizontalDivider(color = DshPalette.Divider)
}
