package com.zeren.aera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.SkillDocument
import com.zeren.aera.data.SkillInfo
import com.zeren.aera.data.readSkillDocument
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import com.zeren.aera.ui.MarkdownText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsSkillsPage(client: DshClient, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var skills by remember { mutableStateOf<List<SkillInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var sessionId by remember { mutableStateOf<String?>(null) }
    var sessionTitle by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<SkillInfo?>(null) }
    var doc by remember { mutableStateOf<SkillDocument?>(null) }
    var docLoading by remember { mutableStateOf(false) }
    var docError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                val session = client.listSessions().firstOrNull()
                if (session == null) null else session to client.skillsList(session.id)
            }
            if (loaded == null) {
                sessionId = null
                sessionTitle = null
                skills = emptyList()
                error = "Open a chat first — skills are listed per Session."
            } else {
                sessionId = loaded.first.id
                sessionTitle = loaded.first.title
                skills = loaded.second
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    fun openSkill(skill: SkillInfo) {
        opened = skill
        doc = null
        docError = null
        val sid = sessionId
        if (sid == null) {
            docError = "No Session is available for reading this skill."
            docLoading = false
            return
        }
        docLoading = true
        scope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) { readSkillDocument(client, sid, skill) }
                if (opened?.id == skill.id) doc = loaded
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (opened?.id == skill.id) docError = t.message ?: t.javaClass.simpleName
            } finally {
                if (opened?.id == skill.id) docLoading = false
            }
        }
    }

    val needle = query.trim()
    val filteredSkills = remember(skills, needle) {
        if (needle.isEmpty()) skills
        else skills.filter { skill ->
            skill.name.contains(needle, ignoreCase = true) ||
                skill.description?.contains(needle, ignoreCase = true) == true ||
                skill.whenToUse?.contains(needle, ignoreCase = true) == true ||
                skill.path?.contains(needle, ignoreCase = true) == true ||
                skill.id.contains(needle, ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Skills", sessionTitle?.let { "Session: $it" } ?: "Installed agent skills", onBack)
        when {
            loading -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            error != null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(error ?: "Could not load skills", color = DshPalette.Danger, style = DshType.BodySmall)
                TextButton(onClick = { reload += 1 }) { Text("Retry") }
            }
            else -> Column(Modifier.fillMaxSize()) {
                if (skills.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = DshPalette.Surface,
                        border = BorderStroke(1.dp, DshPalette.Divider),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = null,
                                tint = DshPalette.TextMuted,
                                modifier = Modifier.size(17.dp),
                            )
                            Box(Modifier.weight(1f).padding(horizontal = 10.dp).padding(vertical = 10.dp)) {
                                if (query.isEmpty()) {
                                    Text(
                                        "Search skills",
                                        style = DshType.BodySmall.copy(color = DshPalette.TextMuted.copy(alpha = 0.75f)),
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = DshType.BodySmall.copy(color = DshPalette.Text),
                                    cursorBrush = SolidColor(DshPalette.Amber),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }, modifier = Modifier.size(36.dp)) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Clear search",
                                        tint = DshPalette.TextMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (needle.isEmpty()) "${skills.size} skills" else "${filteredSkills.size} of ${skills.size} skills",
                        Modifier.weight(1f),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    TextButton(onClick = { reload += 1 }) { Text("Refresh") }
                }
                if (skills.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.AutoAwesome,
                        title = "No skills installed",
                        subtitle = "Skills available in the active session will appear here.",
                        actionLabel = "Refresh",
                        onAction = { reload += 1 },
                    )
                } else if (filteredSkills.isEmpty()) {
                    SettingsEmptyState(
                        icon = Icons.Filled.Search,
                        title = "No matching skills",
                        subtitle = "Try a different search term or clear your filter.",
                        actionLabel = "Clear search",
                        onAction = { query = "" },
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(filteredSkills, key = { it.id }) { skill ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .clickable { openSkill(skill) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                Text(
                                    skill.name,
                                    style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOfNotNull(
                                        skill.whenToUse ?: skill.path,
                                        if (!skill.modelInvocable) "Human-only" else null,
                                    ).joinToString(" · ").ifBlank { skill.id },
                                    Modifier.padding(top = 2.dp),
                                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                skill.description?.takeIf { it.isNotBlank() }?.let {
                                    Text(
                                        it,
                                        Modifier.padding(top = 3.dp),
                                        style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            HorizontalDivider(color = DshPalette.Divider)
                        }
                    }
                }
            }
        }
    }

    opened?.let { skill ->
        var rawMode by remember(skill.id) { mutableStateOf(false) }
        val content = doc?.content.orEmpty()
        Dialog(onDismissRequest = { opened = null }) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                skill.name,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DshPalette.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                skill.path?.takeIf { it.isNotBlank() } ?: skill.id,
                                Modifier.padding(top = 2.dp),
                                style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!docLoading && docError == null && content.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50.dp),
                                color = if (rawMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else DshPalette.SurfaceHigh,
                                border = BorderStroke(
                                    1.dp,
                                    if (rawMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    else DshPalette.Outline.copy(alpha = 0.55f),
                                ),
                                modifier = Modifier.clip(RoundedCornerShape(50.dp)).clickable { rawMode = !rawMode },
                            ) {
                                Text(
                                    if (rawMode) "Formatted" else "Raw",
                                    Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    style = DshType.Caption.copy(
                                        color = if (rawMode) MaterialTheme.colorScheme.primary else DshPalette.TextSecondary,
                                        fontWeight = if (rawMode) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                )
                            }
                            Spacer(Modifier.width(2.dp))
                            IconButton(
                                onClick = { copyText(context, content) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Filled.ContentCopy,
                                    contentDescription = "Copy skill content",
                                    modifier = Modifier.size(16.dp),
                                    tint = DshPalette.TextMuted,
                                )
                            }
                        }
                        IconButton(onClick = { opened = null }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Close skill",
                                modifier = Modifier.size(16.dp),
                                tint = DshPalette.TextMuted,
                            )
                        }
                    }
                    doc?.description?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            it,
                            Modifier.padding(top = 6.dp),
                            style = DshType.BodySmall.copy(color = DshPalette.TextSecondary),
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DshPalette.Divider)
                    when {
                        docLoading -> Box(
                            Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        }
                        docError != null -> Text(
                            docError ?: "",
                            Modifier.padding(vertical = 8.dp),
                            color = DshPalette.Danger,
                            style = DshType.Meta,
                        )
                        else -> Column(
                            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                        ) {
                            if (content.isBlank()) {
                                Text(
                                    "No SKILL.md content returned.",
                                    style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                                )
                            } else if (rawMode) {
                                Text(
                                    content,
                                    style = DshType.Meta.copy(fontFamily = FontFamily.Monospace, color = DshPalette.CodeText),
                                )
                            } else {
                                MarkdownText(content)
                            }
                            if (doc?.truncated == true) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Content truncated at 5,000 units. Open SKILL.md on the host for the rest.",
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
