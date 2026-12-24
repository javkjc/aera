package com.zeren.aera

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.ScheduleDraft
import com.zeren.aera.data.ScheduleInfo
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.draftFromSchedule
import com.zeren.aera.data.scheduleCreate
import com.zeren.aera.data.scheduleUpdate
import com.zeren.aera.data.validateScheduleDraft
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SCHEDULE_KINDS = listOf(
    "daily" to "Daily",
    "weekly" to "Weekly",
    "every" to "Every",
    "cron" to "Cron",
    "rrule" to "RRule",
    "after" to "After",
    "at" to "At",
)

@Composable
internal fun ScheduleEditorDialog(
    client: DshClient,
    sessions: List<SessionRow>,
    initial: ScheduleInfo? = null,
    onDismiss: () -> Unit,
    onSaved: (ScheduleInfo) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val seed = remember(initial?.id) {
        initial?.let(::draftFromSchedule) ?: ScheduleDraft(timeZone = ZoneId.systemDefault().id)
    }
    var title by remember(initial?.id) { mutableStateOf(seed.title) }
    var prompt by remember(initial?.id) { mutableStateOf(seed.prompt) }
    var kind by remember(initial?.id) { mutableStateOf(seed.kind) }
    var secondsText by remember(initial?.id) {
        mutableStateOf((seed.everySeconds ?: seed.afterSeconds)?.toString().orEmpty())
    }
    var timeText by remember(initial?.id) { mutableStateOf(seed.time ?: "09:00") }
    var timeZoneText by remember(initial?.id) {
        mutableStateOf(seed.timeZone ?: ZoneId.systemDefault().id)
    }
    var weekdaysText by remember(initial?.id) {
        mutableStateOf(seed.weekdays.joinToString(","))
    }
    var cronText by remember(initial?.id) { mutableStateOf(seed.cronExpression.orEmpty()) }
    var rruleText by remember(initial?.id) { mutableStateOf(seed.rrule.orEmpty()) }
    var atText by remember(initial?.id) { mutableStateOf(seed.scheduledAt.orEmpty()) }
    var targetKind by remember(initial?.id) { mutableStateOf(seed.targetKind) }
    var targetSessionId by remember(initial?.id) {
        mutableStateOf(seed.targetSessionId ?: sessions.firstOrNull()?.id.orEmpty())
    }
    var saving by remember(initial?.id) { mutableStateOf(false) }
    var error by remember(initial?.id) { mutableStateOf<String?>(null) }

    fun buildDraft(): ScheduleDraft {
        val parsedSeconds = secondsText.trim().toLongOrNull()
        val parsedWeekdays = weekdaysText.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
        return ScheduleDraft(
            title = title,
            prompt = prompt,
            kind = kind,
            everySeconds = if (kind == "every") parsedSeconds else null,
            afterSeconds = if (kind == "after") parsedSeconds else null,
            time = if (kind == "daily" || kind == "weekly") timeText else null,
            timeZone = if (kind in setOf("daily", "weekly", "cron")) timeZoneText else null,
            weekdays = if (kind == "weekly") parsedWeekdays else emptyList(),
            cronExpression = if (kind == "cron") cronText else null,
            rrule = if (kind == "rrule") rruleText else null,
            scheduledAt = if (kind == "at") atText else null,
            targetKind = targetKind,
            targetSessionId = if (targetKind == "session") targetSessionId.takeIf { it.isNotBlank() } else null,
            targetCwd = seed.targetCwd,
            targetAgentPreset = seed.targetAgentPreset,
            expectedUpdatedAt = seed.expectedUpdatedAt,
        )
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(if (initial == null) "New schedule" else "Edit schedule") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Prompt") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SCHEDULE_KINDS.forEach { (key, label) ->
                        FilterChip(
                            selected = kind == key,
                            onClick = { kind = key },
                            label = { Text(label) },
                        )
                    }
                }
                when (kind) {
                    "every", "after" -> OutlinedTextField(
                        value = secondsText,
                        onValueChange = { secondsText = it.filter { ch -> ch.isDigit() } },
                        label = { Text(if (kind == "every") "Every (seconds)" else "After (seconds)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    "daily" -> {
                        OutlinedTextField(
                            value = timeText,
                            onValueChange = { timeText = it },
                            label = { Text("Time (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = timeZoneText,
                            onValueChange = { timeZoneText = it },
                            label = { Text("Time zone") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    "weekly" -> {
                        OutlinedTextField(
                            value = weekdaysText,
                            onValueChange = { weekdaysText = it },
                            label = { Text("Weekdays (1=Mon … 7=Sun)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = timeText,
                            onValueChange = { timeText = it },
                            label = { Text("Time (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = timeZoneText,
                            onValueChange = { timeZoneText = it },
                            label = { Text("Time zone") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    "cron" -> {
                        OutlinedTextField(
                            value = cronText,
                            onValueChange = { cronText = it },
                            label = { Text("Cron expression") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = timeZoneText,
                            onValueChange = { timeZoneText = it },
                            label = { Text("Time zone") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    "rrule" -> OutlinedTextField(
                        value = rruleText,
                        onValueChange = { rruleText = it },
                        label = { Text("RRULE (with DTSTART anchor)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    "at" -> OutlinedTextField(
                        value = atText,
                        onValueChange = { atText = it },
                        label = { Text("ISO timestamp (e.g. 2026-12-24T09:00:00Z)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = targetKind == "new",
                        onClick = { targetKind = "new" },
                        label = { Text("New session") },
                    )
                    FilterChip(
                        selected = targetKind == "session",
                        onClick = { targetKind = "session" },
                        enabled = sessions.isNotEmpty(),
                        label = { Text("Existing session") },
                    )
                }
                if (targetKind == "session" && sessions.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sessions.take(8).forEach { session ->
                            FilterChip(
                                selected = targetSessionId == session.id,
                                onClick = { targetSessionId = session.id },
                                label = { Text(session.title.ifBlank { session.id.takeLast(6) }) },
                            )
                        }
                    }
                }
                error?.let {
                    Text(it, style = DshType.Meta.copy(color = DshPalette.Danger), modifier = Modifier.padding(top = 4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    val draft = buildDraft()
                    val validation = validateScheduleDraft(draft)
                    if (validation != null) {
                        error = validation
                        return@TextButton
                    }
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            val saved = withContext(Dispatchers.IO) {
                                if (initial == null) client.scheduleCreate(draft)
                                else client.scheduleUpdate(initial.id, draft)
                            }
                            onSaved(saved)
                        } catch (t: Throwable) {
                            if (t is CancellationException) throw t
                            error = t.message ?: t.javaClass.simpleName
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(if (saving) "Saving…" else if (initial == null) "Create" else "Save", color = DshPalette.Amber) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") }
        },
    )
}
