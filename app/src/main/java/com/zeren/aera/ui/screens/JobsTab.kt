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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.DshMux
import com.zeren.aera.data.JobFollowData
import com.zeren.aera.data.JobViewData
import com.zeren.aera.data.jobFollowArgs
import com.zeren.aera.data.killJob
import com.zeren.aera.data.parseJobFollowFrame
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val MAX_JOB_OUTPUT_CHARS = 200_000

internal data class JobSelection(
    val job: JobViewData,
    val fenceSessionId: String,
    val sessionLabel: String?,
)

@Composable
internal fun JobsTab(
    jobs: List<JobSelection>,
    loading: Boolean,
    error: String?,
    sessionCount: Int,
    now: Long,
    onRetry: () -> Unit,
    onOpen: (JobSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by remember { mutableStateOf(JobListFilter.ALL) }
    val shownJobs = jobs.filter { jobMatchesFilter(it.job, filter) }
    when {
        loading && jobs.isEmpty() -> Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Text("Loading jobs…", style = DshType.Meta.copy(color = DshPalette.TextMuted))
            }
        }
        error != null -> ErrorState(error, onRetry, modifier)
        jobs.isEmpty() -> Box(modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                if (sessionCount == 0) "No sessions are available to inspect."
                else "No jobs recorded for these sessions.",
                style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
            )
        }
        else -> LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            item(key = "jobs-filter") {
                Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        JobListFilter.entries.forEach { option ->
                            InfoTab(option.label, selected = filter == option) { filter = option }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (filter == JobListFilter.ALL) "All sessions · running first" else "${filter.label} jobs",
                            Modifier.weight(1f),
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                        )
                        Text(
                            "${jobs.count { it.job.isActive }} active · ${jobs.size} total",
                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        )
                    }
                }
            }
            if (shownJobs.isEmpty()) {
                item(key = "jobs-filter-empty") {
                    Text(
                        "No ${filter.label.lowercase()} jobs.",
                        Modifier.padding(horizontal = 4.dp, vertical = 22.dp),
                        style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                    )
                }
            }
            items(shownJobs, key = { it.job.id }) { selection ->
                JobCard(selection, now) { onOpen(selection) }
                HorizontalDivider(Modifier.padding(horizontal = 2.dp), color = DshPalette.Divider)
            }
            item(key = "jobs-bottom") { Spacer(Modifier.height(10.dp)) }
        }
    }
}

@Composable
private fun JobCard(selection: JobSelection, now: Long, onClick: () -> Unit) {
    val job = selection.job
    val statusColor = jobStatusColor(job)
    val preview = jobPreviewTitle(job.label).ifBlank { job.id }
    val meta = listOfNotNull(
        selection.sessionLabel,
        formatRelativeTime(job.finishedAt ?: job.startedAt, now),
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 2.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (job.isActive) PulsingDot(statusColor, 7.dp)
        else Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                preview,
                style = DshType.TitleSmall.copy(color = DshPalette.Text),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    meta,
                    Modifier.weight(1f),
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    jobDisplayStatus(job),
                    style = DshType.Caption.copy(color = statusColor, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = "Open job",
            tint = DshPalette.TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

internal enum class JobListFilter(val label: String) { ALL("All"), RUNNING("Running"), FAILED("Failed") }

internal fun jobIsFailed(job: JobViewData): Boolean =
    job.status == "failed" || (job.exitCode != null && job.exitCode != 0)

internal fun jobDisplayStatus(job: JobViewData): String = when {
    jobIsFailed(job) -> job.exitCode?.let { "Failed · exit $it" } ?: "Failed"
    job.status == "killed" -> "Stopped"
    job.status == "stopping" -> "Stopping"
    job.status == "running" -> "Running"
    job.status == "completed" -> "Done"
    else -> job.status.replaceFirstChar { it.uppercaseChar() }
}

internal fun jobMatchesFilter(job: JobViewData, filter: JobListFilter): Boolean = when (filter) {
    JobListFilter.ALL -> true
    JobListFilter.RUNNING -> job.isActive
    JobListFilter.FAILED -> jobIsFailed(job)
}

private fun jobStatusColor(job: JobViewData): androidx.compose.ui.graphics.Color = when {
    jobIsFailed(job) -> DshPalette.Danger
    job.status == "completed" -> DshPalette.Success
    job.status == "running" || job.status == "stopping" -> DshPalette.Amber
    else -> DshPalette.TextMuted
}

private fun firstJobStatement(text: String): Pair<String, String> {
    var quote: Char? = null
    var index = 0
    while (index < text.length) {
        val ch = text[index]
        if (quote != null) {
            if (ch == quote) {
                if (index + 1 < text.length && text[index + 1] == quote) index++ else quote = null
            }
        } else {
            when (ch) {
                '\'', '"' -> quote = ch
                ';', '\n', '\r' -> return text.substring(0, index).trim() to text.substring(index + 1).trimStart()
            }
        }
        index++
    }
    return text.trim() to ""
}

private val jobSetupAssignment = Regex("^(?:\\\$env:[A-Za-z_][\\w]*|\\\$[A-Za-z_][\\w]*)\\s*=")
private val jobSetupLocation = Regex("""^(?:Set-Location|Push-Location)\b""", RegexOption.IGNORE_CASE)

/** Preview line strips shell setup so the useful command leads; the detail sheet keeps the full label. */
internal fun jobPreviewTitle(label: String): String {
    val original = label.replace(Regex("\\s+"), " ").trim()
    var rest = label.trim()
    while (rest.isNotEmpty()) {
        val (statement, tail) = firstJobStatement(rest)
        val setup = jobSetupAssignment.containsMatchIn(statement) || jobSetupLocation.containsMatchIn(statement)
        if (!setup) break
        rest = tail
    }
    val cleaned = rest.replace(Regex("\\s+"), " ").trim()
    return cleaned.ifBlank { original }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JobDetailSheet(
    client: DshClient,
    selection: JobSelection,
    mux: DshMux?,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val jobId = selection.job.id
    var job by remember(jobId) { mutableStateOf(selection.job) }
    var output by remember(jobId) { mutableStateOf("") }
    var lossy by remember(jobId) { mutableStateOf(false) }
    var followError by remember(jobId) { mutableStateOf<String?>(null) }
    var confirmKill by remember(jobId) { mutableStateOf(false) }
    var killing by remember(jobId) { mutableStateOf(false) }
    var notice by remember(jobId) { mutableStateOf<String?>(null) }
    var actionError by remember(jobId) { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(selection.job) { job = selection.job }

    DisposableEffect(jobId, mux) {
        val live = mux
        if (live == null) {
            followError = "Live follow is unavailable while disconnected."
            onDispose { }
        } else {
            val stream = live.open("job/follow", jobFollowArgs(jobId, selection.job.owner)) { frame ->
                if (frame["type"]?.jsonPrimitive?.contentOrNull == "item") {
                    val value = frame["value"] as? JsonObject
                    val parsed = value?.let { parseJobFollowFrame(it) }
                    if (parsed != null) {
                        scope.launch {
                            when (parsed) {
                                is JobFollowData.Opened -> {
                                    job = parsed.job
                                    output = ""
                                    lossy = false
                                    followError = null
                                }
                                is JobFollowData.Output -> {
                                    if (parsed.lossy || parsed.chunks.any { it.gapBefore }) lossy = true
                                    val text = parsed.chunks.joinToString("") { it.text }
                                    if (text.isNotEmpty()) {
                                        val merged = output + text
                                        output = if (merged.length > MAX_JOB_OUTPUT_CHARS) merged.takeLast(MAX_JOB_OUTPUT_CHARS)
                                        else merged
                                    }
                                }
                                is JobFollowData.Status -> job = parsed.job
                            }
                        }
                    }
                }
            }
            onDispose { live.cancel(stream) }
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
                    Text("Job", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text(if (job.isActive) "Live follow" else "Retained log", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close job detail", modifier = Modifier.size(16.dp), tint = DshPalette.TextMuted)
                }
            }
            Text(
                job.label.replace(Regex("\\s+"), " ").trim().ifBlank { job.id },
                Modifier.padding(top = 4.dp),
                style = DshType.Title.copy(color = DshPalette.Text),
                maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(jobDisplayStatus(job), style = DshType.Caption.copy(color = jobStatusColor(job), fontWeight = FontWeight.SemiBold))
                Text(" · ${job.kind}", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                job.exitCode?.let { Text(" · exit $it", style = DshType.Caption.copy(color = if (it == 0) DshPalette.Success else DshPalette.Danger)) }
                Text(" · ${job.id}", style = DshType.Caption.copy(color = DshPalette.TextMuted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            selection.sessionLabel?.let {
                Text("Owner: $it", style = DshType.Caption.copy(color = DshPalette.TextMuted))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                job.progress?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = DshType.BodySmall.copy(color = DshPalette.TextSecondary))
                }
                job.detail?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                }
                Text("OUTPUT", style = DshType.SectionTitle.copy(color = DshPalette.Amber), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                Surface(
                    color = DshPalette.ToolBackground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        output.ifEmpty { if (job.isActive) "Waiting for output…" else "No retained output." },
                        Modifier.padding(10.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = DshPalette.CodeText,
                    )
                }
                if (lossy) {
                    Text("Earlier output was trimmed by host retention.", style = DshType.Caption.copy(color = DshPalette.Warning), modifier = Modifier.padding(top = 4.dp))
                }
                followError?.let { Text(it, style = DshType.Caption.copy(color = DshPalette.Danger), modifier = Modifier.padding(top = 4.dp)) }
                notice?.let { Text(it, style = DshType.Caption.copy(color = DshPalette.Success), modifier = Modifier.padding(top = 8.dp)) }
                actionError?.let { Text(it, style = DshType.Caption.copy(color = DshPalette.Danger), modifier = Modifier.padding(top = 8.dp)) }
                Spacer(Modifier.height(12.dp))
            }
            if (job.isActive) {
                TextButton(
                    onClick = { confirmKill = true },
                    enabled = !killing,
                    modifier = Modifier.align(Alignment.End),
                ) { Text(if (killing) "Stopping…" else "Kill job", color = DshPalette.Danger) }
            }
        }
    }
    if (confirmKill) {
        AlertDialog(
            onDismissRequest = { if (!killing) confirmKill = false },
            title = { Text("Kill job?") },
            text = {
                Text(
                    "Stop ${job.label.replace(Regex("\\s+"), " ").trim().take(100)}? This may terminate work already in progress.",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !killing,
                    onClick = {
                        killing = true
                        actionError = null
                        notice = null
                        scope.launch {
                            try {
                                val outcome = withContext(Dispatchers.IO) { client.killJob(selection.fenceSessionId, jobId) }
                                notice = if (outcome == "already-finished") "Job was already finished." else "Kill requested."
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                actionError = t.message ?: t.javaClass.simpleName
                            } finally {
                                killing = false
                                confirmKill = false
                            }
                        }
                    },
                ) { Text("Kill", color = DshPalette.Danger) }
            },
            dismissButton = {
                TextButton(enabled = !killing, onClick = { confirmKill = false }) { Text("Cancel") }
            },
        )
    }
}
