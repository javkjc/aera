package com.zeren.aera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.JobViewData
import com.zeren.aera.data.MuxStatus
import com.zeren.aera.data.ScheduleInfo
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.jobListArgs
import com.zeren.aera.data.parseJobListFrame
import com.zeren.aera.data.scheduleList
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Composable
internal fun JobsSchedulesScreen(
    client: DshClient,
    mux: DshMux?,
    sessions: List<SessionRow>,
    onOpenDrawer: () -> Unit,
    connection: MuxStatus,
    onRetry: () -> Unit,
    onReauth: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var jobsBySource by remember { mutableStateOf<Map<String, List<JobViewData>>>(emptyMap()) }
    var jobsLoading by remember { mutableStateOf(true) }
    var jobsError by remember { mutableStateOf<String?>(null) }
    var jobsReload by remember { mutableStateOf(0) }
    var schedules by remember { mutableStateOf<List<ScheduleInfo>>(emptyList()) }
    var scheduleTotal by remember { mutableStateOf(0) }
    var schedulesLoading by remember { mutableStateOf(true) }
    var schedulesError by remember { mutableStateOf<String?>(null) }
    var schedulesReload by remember { mutableStateOf(0) }
    var selectedJobId by remember { mutableStateOf<String?>(null) }
    var selectedScheduleId by remember { mutableStateOf<String?>(null) }
    var showCreateSchedule by remember { mutableStateOf(false) }
    var editingSchedule by remember { mutableStateOf<ScheduleInfo?>(null) }
    val sessionIds = sessions.map { it.id }

    LaunchedEffect(mux, sessionIds, jobsReload) {
        val live = mux
        jobsBySource = emptyMap()
        jobsError = null
        jobsLoading = true
        if (live == null) {
            jobsLoading = false
            jobsError = "Live stream is not available — reconnect to inspect jobs."
            return@LaunchedEffect
        }
        if (sessionIds.isEmpty()) {
            jobsLoading = false
            return@LaunchedEffect
        }
        val streams = sessionIds.map { sourceId ->
            live.open("job/list", jobListArgs(sourceId)) { frame ->
                if (frame["type"]?.jsonPrimitive?.contentOrNull == "item") {
                    val value = frame["value"] as? JsonObject
                    val rows = value?.let { parseJobListFrame(it) }
                    if (rows != null) {
                        scope.launch {
                            jobsBySource = jobsBySource + (sourceId to rows)
                            jobsLoading = false
                        }
                    }
                }
            }
        }
        try {
            awaitCancellation()
        } finally {
            streams.forEach { live.cancel(it) }
        }
    }

    LaunchedEffect(schedulesReload) {
        schedulesLoading = true
        schedulesError = null
        try {
            val page = withContext(Dispatchers.IO) { client.scheduleList(limit = 200) }
            schedules = page.items
            scheduleTotal = page.total
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            schedulesError = t.message ?: t.javaClass.simpleName
        } finally {
            schedulesLoading = false
        }
    }

    val sessionById = remember(sessions) { sessions.associateBy { it.id } }
    val jobs = remember(jobsBySource, sessionById) {
        val unique = linkedMapOf<String, JobSelection>()
        for ((sourceId, rows) in jobsBySource) {
            for (row in rows) {
                unique.putIfAbsent(
                    row.id,
                    JobSelection(
                        job = row,
                        fenceSessionId = row.owner ?: sourceId,
                        sessionLabel = row.owner?.let { sessionById[it]?.title ?: it.takeLast(8) },
                    ),
                )
            }
        }
        unique.values.sortedWith(
            compareByDescending<JobSelection> { it.job.isActive }
                .thenByDescending { maxOf(it.job.startedAt, it.job.finishedAt ?: 0L) },
        )
    }
    val selectedJob = jobs.firstOrNull { it.job.id == selectedJobId }
    val selectedSchedule = schedules.firstOrNull { it.id == selectedScheduleId }
    val now = System.currentTimeMillis()

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Filled.Menu, contentDescription = "Open sidebar", tint = DshPalette.TextSecondary)
            }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text("Jobs & Schedules", style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold))
                Text("Host activity", style = DshType.Caption.copy(color = DshPalette.TextMuted))
            }
            IconButton(
                onClick = {
                    jobsReload++
                    schedulesReload++
                },
                modifier = Modifier.size(44.dp),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh jobs and schedules", tint = DshPalette.TextSecondary)
            }
        }
        ConnectionPill(
            status = connection,
            onRetry = onRetry,
            onReauth = onReauth,
            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 4.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            InfoTab("Jobs", selected = tab == 0) { tab = 0 }
            InfoTab("Schedules", selected = tab == 1) { tab = 1 }
        }
        if (tab == 0) {
            JobsTab(
                jobs = jobs,
                loading = jobsLoading,
                error = jobsError,
                sessionCount = sessions.size,
                now = now,
                onRetry = { jobsReload++ },
                onOpen = { selectedJobId = it.job.id },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            SchedulesTab(
                schedules = schedules,
                total = scheduleTotal,
                loading = schedulesLoading,
                error = schedulesError,
                onRetry = { schedulesReload++ },
                onOpen = { selectedScheduleId = it.id },
                onCreate = { showCreateSchedule = true },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }

    if (selectedJob != null) {
        JobDetailSheet(client = client, selection = selectedJob, mux = mux, onDismiss = { selectedJobId = null })
    }
    if (selectedSchedule != null) {
        ScheduleDetailSheet(
            initial = selectedSchedule,
            client = client,
            sessions = sessions,
            onDismiss = { selectedScheduleId = null },
            onChanged = { schedulesReload++ },
            onEdit = { toEdit ->
                selectedScheduleId = null
                editingSchedule = toEdit
            },
        )
    }
    if (showCreateSchedule || editingSchedule != null) {
        ScheduleEditorDialog(
            client = client,
            sessions = sessions,
            initial = editingSchedule,
            onDismiss = {
                showCreateSchedule = false
                editingSchedule = null
            },
            onSaved = { saved ->
                showCreateSchedule = false
                editingSchedule = null
                schedulesReload++
                selectedScheduleId = saved.id
            },
        )
    }
}

@Composable
internal fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(message, style = DshType.BodySmall.copy(color = DshPalette.Danger))
        TextButton(onClick = onRetry) { Text("Retry") }
    }
}
