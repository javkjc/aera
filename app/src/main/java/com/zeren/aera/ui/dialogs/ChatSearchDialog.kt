package com.zeren.aera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.messageSearchMatches
import com.zeren.aera.data.searchSnippet
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType

@Composable
internal fun ChatSearchDialog(
    lines: List<ChatLine>,
    onDismiss: () -> Unit,
    onJump: (Long) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(lines, query) { messageSearchMatches(lines, query) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Row {
                    Text("Search messages", style = DshType.Title.copy(color = DshPalette.Text))
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Text, reasoning, tool details…", fontSize = 12.sp) },
                    shape = RoundedCornerShape(12.dp),
                )
                if (query.isBlank()) {
                    Text(
                        "Search loaded messages, then tap a match to jump to it.",
                        Modifier.padding(top = 10.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                } else if (matches.isEmpty()) {
                    Text(
                        "No loaded messages match “${query.trim()}”.",
                        Modifier.padding(top = 10.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                } else {
                    Text(
                        "${matches.size} match${if (matches.size == 1) "" else "es"} in loaded history",
                        Modifier.padding(top = 8.dp), style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    LazyColumn(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(matches, key = { "${it.seq}-${it.role}-${it.callId}" }) { line ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = DshPalette.SurfaceRaised,
                                modifier = Modifier.fillMaxWidth().clickable { onJump(line.seq) },
                            ) {
                                Column(Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
                                    Text(
                                        "${line.role.uppercase()} · event ${line.seq}",
                                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                    )
                                    Text(
                                        searchSnippet(line.result ?: line.text.ifBlank { line.detail.orEmpty() }, query),
                                        Modifier.padding(top = 2.dp),
                                        fontSize = 12.sp,
                                        color = DshPalette.TextSecondary,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
