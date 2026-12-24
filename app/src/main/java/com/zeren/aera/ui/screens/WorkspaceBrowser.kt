package com.zeren.aera

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.WorkspaceEntry
import com.zeren.aera.data.WorkspaceListing
import com.zeren.aera.data.WorkspaceTextPage
import com.zeren.aera.data.WorkspaceSearchResult
import com.zeren.aera.data.workspaceChildPath
import com.zeren.aera.data.workspaceParentPath
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun WorkspaceBrowserDialog(
    client: DshClient,
    sessionId: String,
    initialPath: String,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var currentPath by remember(initialPath) { mutableStateOf(initialPath.ifBlank { "." }) }
    var listing by remember { mutableStateOf<WorkspaceListing?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var rootPath by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResult by remember { mutableStateOf<WorkspaceSearchResult?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    var filePath by remember { mutableStateOf<String?>(null) }
    var filePage by remember { mutableStateOf<WorkspaceTextPage?>(null) }
    var fileText by remember { mutableStateOf("") }
    var fileLoading by remember { mutableStateOf(false) }
    var fileError by remember { mutableStateOf<String?>(null) }
    var fileEof by remember { mutableStateOf(false) }
    var fileJob by remember { mutableStateOf<Job?>(null) }
    var fileRequest by remember { mutableStateOf(0) }
    var fileBinary by remember { mutableStateOf<ByteArray?>(null) }
    var fileBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var fileBinarySize by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(currentPath, reloadTick) {
        loading = true
        error = null
        try {
            val next = withContext(Dispatchers.IO) { client.workspaceList(sessionId, currentPath) }
            listing = next
            if (rootPath == null) rootPath = next.path
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            listing = null
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    LaunchedEffect(searchQuery) {
        searching = false
        searchResult = null
        searchError = null
        val query = searchQuery.trim()
        if (query.isEmpty()) return@LaunchedEffect
        delay(350)
        searching = true
        try {
            searchResult = withContext(Dispatchers.IO) { client.workspaceSearch(sessionId, query) }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            searchError = t.message ?: t.javaClass.simpleName
        } finally {
            searching = false
        }
    }

    fun openFile(path: String) {
        fileJob?.cancel()
        val generation = fileRequest + 1
        fileRequest = generation
        filePath = path
        filePage = null
        fileText = ""
        fileBinary = null
        fileBitmap = null
        fileBinarySize = null
        fileError = null
        fileEof = false
        fileLoading = true
        fileJob = scope.launch {
            try {
                val page = withContext(Dispatchers.IO) { client.workspaceReadText(sessionId, path) }
                if (fileRequest == generation) {
                    filePage = page
                    fileText = page.text
                    fileEof = page.eof
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (fileRequest != generation) return@launch
                try {
                    val (bytes, bitmap) = withContext(Dispatchers.IO) {
                        val payload = client.workspaceReadBytes(sessionId, path)
                        val decoded = runCatching { decodeOrientedBitmap(payload.data) }.getOrNull()
                        payload to decoded
                    }
                    if (fileRequest == generation) {
                        fileBinary = bytes.data
                        fileBinarySize = bytes.bytes
                        fileBitmap = bitmap
                        fileError = null
                    }
                } catch (binaryError: Throwable) {
                    if (binaryError is CancellationException) throw binaryError
                    if (fileRequest == generation) {
                        fileError = binaryError.message ?: binaryError.javaClass.simpleName
                    }
                }
            } finally {
                if (fileRequest == generation) fileLoading = false
            }
        }
    }

    fun loadMoreFile() {
        val path = filePath ?: return
        val page = filePage ?: return
        if (fileLoading || fileEof) return
        val generation = fileRequest
        fileLoading = true
        fileError = null
        fileJob = scope.launch {
            try {
                val next = withContext(Dispatchers.IO) {
                    client.workspaceReadText(sessionId, path, offset = page.offset + page.lines, limit = 500)
                }
                if (fileRequest == generation) {
                    filePage = next
                    fileText = if (fileText.isEmpty() || fileText.endsWith("\n")) {
                        fileText + next.text
                    } else {
                        fileText + "\n" + next.text
                    }
                    fileEof = next.eof
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (fileRequest == generation) fileError = t.message ?: t.javaClass.simpleName
            } finally {
                if (fileRequest == generation) fileLoading = false
            }
        }
    }

    Dialog(
        onDismissRequest = {
            fileJob?.cancel()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            val path = listing?.path
                            if (path != null && path != rootPath) {
                                currentPath = workspaceParentPath(path) ?: currentPath
                            }
                        },
                        enabled = listing?.path != null && listing?.path != rootPath,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Parent directory")
                    }
                    Text(
                        "Workspace",
                        Modifier.weight(1f),
                        style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold),
                    )
                    IconButton(onClick = {
                        fileJob?.cancel()
                        onDismiss()
                    }) { Icon(Icons.Filled.Close, contentDescription = "Close workspace browser") }
                }
                Text(
                    listing?.path ?: currentPath,
                    Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                    style = DshType.Meta.copy(color = DshPalette.TextMuted, fontFamily = FontFamily.Monospace),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp),
                    singleLine = true,
                    placeholder = { Text("Search workspace", color = DshPalette.TextMuted) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear workspace search")
                            }
                        }
                    },
                    textStyle = DshType.BodySmall.copy(color = DshPalette.Text),
                )
                HorizontalDivider(color = DshPalette.Divider)
                when {
                    searchQuery.isNotBlank() -> when {
                        searching -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                        searchError != null -> Column(
                            Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(searchError ?: "Could not search workspace", color = DshPalette.Danger, style = DshType.BodySmall)
                        }
                        searchResult != null -> {
                            val result = searchResult!!
                            val matches = result.matches
                            if (matches.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("No matches in this workspace", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                                }
                            } else {
                                LazyColumn(Modifier.fillMaxSize()) {
                                    items(matches, key = { it.path }) { match ->
                                        WorkspaceEntryRow(WorkspaceEntry(match.path, match.type)) {
                                            if (match.type == "directory") {
                                                searchQuery = ""
                                                currentPath = match.path
                                            } else {
                                                openFile(match.path)
                                            }
                                        }
                                    }
                                    if (result.truncated || result.incomplete) {
                                        item {
                                            Text(
                                                if (result.truncated) {
                                                    "Results are limited. Refine your search."
                                                } else {
                                                    "Search was incomplete. Some folders may be missing."
                                                },
                                                Modifier.padding(16.dp),
                                                style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    error != null -> Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(error ?: "Could not list workspace", color = DshPalette.Danger, style = DshType.BodySmall)
                        TextButton(onClick = { reloadTick += 1 }) { Text("Retry") }
                    }
                    listing != null -> {
                        val entries = listing?.entries.orEmpty()
                        if (entries.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Empty folder", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(entries, key = { it.name }) { entry ->
                                    WorkspaceEntryRow(entry) {
                                        if (entry.type == "directory") {
                                            currentPath = workspaceChildPath(listing?.path.orEmpty(), entry.name)
                                        } else {
                                            openFile(workspaceChildPath(listing?.path.orEmpty(), entry.name))
                                        }
                                    }
                                }
                                if (listing?.truncated == true) {
                                    item {
                                        Text(
                                            "This directory listing is truncated.",
                                            Modifier.padding(16.dp),
                                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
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

    filePath?.let { path ->
        Dialog(
            onDismissRequest = {
                fileJob?.cancel()
                filePath = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {
                            fileJob?.cancel()
                            filePath = null
                        }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to file list") }
                        Text(
                            path.substringAfterLast('/').substringAfterLast('\\'),
                            Modifier.weight(1f),
                            style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        path,
                        Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted, fontFamily = FontFamily.Monospace),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    HorizontalDivider(color = DshPalette.Divider)
                    when {
                        fileLoading && filePage == null && fileBinary == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                        fileError != null -> Column(
                            Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(fileError ?: "Could not read file", color = DshPalette.Danger, style = DshType.BodySmall)
                            TextButton(onClick = { openFile(path) }) { Text("Retry") }
                        }
                        fileBitmap != null -> Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
                        ) {
                            val bitmap = fileBitmap
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "Workspace image preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    "${bitmap.width}×${bitmap.height} · ${formatByteSize(fileBinarySize ?: fileBinary?.size?.toLong() ?: 0L)}",
                                    Modifier.padding(top = 8.dp),
                                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                )
                            }
                        }
                        fileBinary != null -> Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
                        ) {
                            Text(
                                "Binary file · ${formatByteSize(fileBinarySize ?: fileBinary?.size?.toLong() ?: 0L)}",
                                style = DshType.Meta.copy(color = DshPalette.TextMuted),
                            )
                            Text(
                                binaryHexPreview(fileBinary ?: ByteArray(0)),
                                Modifier.padding(top = 8.dp),
                                style = DshType.BodySmall.copy(
                                    color = DshPalette.Text,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 16.sp,
                                ),
                            )
                        }
                        else -> Column(Modifier.fillMaxSize()) {
                            Column(
                                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(14.dp),
                            ) {
                                Text(
                                    fileText,
                                    style = DshType.BodySmall.copy(
                                        color = DshPalette.Text,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 18.sp,
                                    ),
                                )
                            }
                            if (!fileEof) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Button(onClick = { loadMoreFile() }, enabled = !fileLoading) {
                                        if (fileLoading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        else Text("Load more")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun binaryHexPreview(bytes: ByteArray, maxBytes: Int = 2048): String {
    val count = minOf(bytes.size, maxBytes)
    val hex = "0123456789ABCDEF"
    val out = StringBuilder()
    var offset = 0
    while (offset < count) {
        out.append(offset.toString(16).uppercase().padStart(4, '0')).append("  ")
        for (index in 0 until 16) {
            val byteIndex = offset + index
            if (byteIndex < count) {
                val value = bytes[byteIndex].toInt() and 0xFF
                out.append(hex[value ushr 4]).append(hex[value and 0x0F]).append(' ')
            } else {
                out.append("   ")
            }
        }
        out.append(' ')
        for (index in 0 until 16) {
            val byteIndex = offset + index
            if (byteIndex < count) {
                val value = bytes[byteIndex].toInt() and 0xFF
                out.append(if (value in 32..126) value.toChar() else '.')
            } else {
                out.append(' ')
            }
        }
        out.append('\n')
        offset += 16
    }
    if (bytes.size > maxBytes) out.append("… ${bytes.size - maxBytes} more bytes")
    return out.toString().trimEnd()
}

@Composable
private fun WorkspaceEntryRow(entry: WorkspaceEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (entry.type == "directory") Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
            contentDescription = if (entry.type == "directory") "Folder" else "File",
            tint = if (entry.type == "directory") MaterialTheme.colorScheme.primary else DshPalette.TextMuted,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            entry.name,
            Modifier.weight(1f),
            style = DshType.BodySmall.copy(color = DshPalette.Text),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (entry.type != "directory") {
            entry.size?.let { Text(formatByteSize(it), style = DshType.Meta.copy(color = DshPalette.TextMuted)) }
        }
    }
}
