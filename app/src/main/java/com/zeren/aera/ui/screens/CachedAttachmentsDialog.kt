package com.zeren.aera

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zeren.aera.data.CachedAttachment
import com.zeren.aera.data.deleteCachedAttachmentFiles
import com.zeren.aera.data.listCachedAttachments
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun CachedAttachmentsDialog(
    root: File,
    onDismiss: () -> Unit,
    onDeleted: (Int) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<CachedAttachment>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            val next = withContext(Dispatchers.IO) { listCachedAttachments(root) }
            items = next
            selected = selected.intersect(next.map { it.path }.toSet())
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    Dialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("Cached attachments", style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold))
                        Text(
                            "Downloaded copies on this device. Removing them does not change chat history.",
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !deleting) {
                        Icon(Icons.Filled.Close, contentDescription = "Close cached attachments")
                    }
                }
                HorizontalDivider(Modifier.padding(top = 4.dp), color = DshPalette.Divider)
                when {
                    loading -> Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    error != null -> Text(
                        error ?: "Could not inspect attachment cache",
                        Modifier.padding(24.dp),
                        color = DshPalette.Danger,
                        style = DshType.BodySmall,
                    )
                    items.isEmpty() -> Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("No downloaded attachments", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                    }
                    else -> {
                        val allSelected = items.isNotEmpty() && selected.size == items.size
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selected = if (allSelected) emptySet() else items.map { it.path }.toSet()
                            }.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = allSelected, onCheckedChange = { checked ->
                                selected = if (checked) items.map { it.path }.toSet() else emptySet()
                            })
                            Text("Select all · ${items.size}", style = DshType.BodySmall.copy(color = DshPalette.Text))
                        }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            items(items, key = { it.path }) { item ->
                                val checked = item.path in selected
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        selected = if (checked) selected - item.path else selected + item.path
                                    }.padding(end = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = { isChecked ->
                                        selected = if (isChecked) selected + item.path else selected - item.path
                                    })
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            item.name,
                                            style = DshType.BodySmall.copy(color = DshPalette.Text),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            formatByteSize(item.bytes),
                                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = DshPalette.Divider)
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${selected.size} selected",
                                Modifier.weight(1f),
                                style = DshType.Meta.copy(color = DshPalette.TextMuted),
                            )
                            Button(
                                onClick = {
                                    deleting = true
                                    scope.launch {
                                        try {
                                            val count = withContext(Dispatchers.IO) {
                                                deleteCachedAttachmentFiles(root, selected)
                                            }
                                            selected = emptySet()
                                            onDeleted(count)
                                            reload += 1
                                        } catch (t: Throwable) {
                                            if (t is CancellationException) throw t
                                            error = t.message ?: t.javaClass.simpleName
                                        } finally {
                                            deleting = false
                                        }
                                    }
                                },
                                enabled = selected.isNotEmpty() && !deleting,
                            ) { Text(if (deleting) "Deleting…" else "Delete selected") }
                        }
                    }
                }
            }
        }
    }
}
