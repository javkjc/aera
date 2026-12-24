package com.zeren.aera

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.SkillDocument
import com.zeren.aera.data.SkillInfo
import com.zeren.aera.data.readSkillDocument
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsSkillsPage(client: DshClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var skills by remember { mutableStateOf<List<SkillInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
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
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${skills.size} skills",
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
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(skills, key = { it.id }) { skill ->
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
        AlertDialog(
            onDismissRequest = { opened = null },
            title = { Text(skill.name) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    when {
                        docLoading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        docError != null -> Text(docError ?: "", color = DshPalette.Danger, style = DshType.Meta)
                        else -> {
                            doc?.description?.takeIf { it.isNotBlank() }?.let {
                                Text(it, Modifier.padding(bottom = 8.dp), style = DshType.BodySmall.copy(color = DshPalette.TextSecondary))
                            }
                            Text(
                                doc?.content?.ifBlank { "No SKILL.md content returned." } ?: "",
                                style = DshType.Meta.copy(fontFamily = FontFamily.Monospace, color = DshPalette.CodeText),
                            )
                            if (doc?.truncated == true) {
                                Text(
                                    "Content truncated at 5,000 units. Open SKILL.md on the host for the rest.",
                                    Modifier.padding(top = 6.dp),
                                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { opened = null }) { Text("Close") }
            },
        )
    }
}
