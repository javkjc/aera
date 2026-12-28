package com.zeren.aera

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.zeren.aera.data.ChatFile
import com.zeren.aera.data.ChatImage
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.CommandDescriptor
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.FileReferenceCandidate
import com.zeren.aera.data.PromptImage
import com.zeren.aera.data.QueueItem
import com.zeren.aera.data.UploadedFile
import com.zeren.aera.data.chatLineKey
import com.zeren.aera.data.extractChatFileFromSessionExport
import com.zeren.aera.data.safeAttachmentFileName
import com.zeren.aera.data.stripVoiceStyleHint
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import com.zeren.aera.ui.MarkdownText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

@Composable
internal fun MessageBubble(
    line: ChatLine,
    client: DshClient,
    sessionId: String,
    streaming: Boolean = false,
    onEdit: (() -> Unit)? = null,
    artifactHosts: Set<String> = emptySet(),
) {
    val context = LocalContext.current
    if (line.role != "user") {
        // Assistant prose sits directly on the background — cards are reserved for structured output.
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
            if (line.images.isNotEmpty()) {
                SentImageGrid(client, sessionId, line.images, horizontalAlignment = Alignment.Start)
                if (line.text.isNotBlank()) Spacer(Modifier.height(6.dp))
            }
            if (line.text.isNotBlank()) {
                MarkdownText(line.text, artifactHosts = artifactHosts)
            }
            if (streaming) {
                Text("typing…", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
            } else if (line.timeMs != null || line.text.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    line.timeMs?.let {
                        Text(formatTime(it), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                    }
                    if (line.text.isNotBlank()) {
                        IconButton(
                            onClick = { copyText(context, line.text) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = "Copy message",
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
            color = DshPalette.UserBubble,
            border = BorderStroke(1.dp, DshPalette.UserBubbleBorder),
            modifier = Modifier.widthIn(max = 338.dp),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (line.images.isNotEmpty()) {
                    SentImageGrid(client, sessionId, line.images)
                    if (line.text.isNotBlank()) Spacer(Modifier.height(6.dp))
                }
                if (line.files.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        line.files.forEach { file -> ChatFileCard(client, sessionId, file) }
                    }
                    if (line.text.isNotBlank()) Spacer(Modifier.height(6.dp))
                }
                val displayText = stripVoiceStyleHint(line.text)
                if (displayText.isNotBlank()) {
                    Text(displayText, fontSize = 15.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                Row(
                    Modifier.align(Alignment.End).padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    line.timeMs?.let {
                        Text(
                            formatTime(it),
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        )
                    }
                    onEdit?.let { edit ->
                        IconButton(onClick = edit, modifier = Modifier.size(26.dp)) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = "Edit message and branch",
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                        }
                    }
                    if (displayText.isNotBlank()) {
                        IconButton(
                            onClick = { copyText(context, displayText) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = "Copy message",
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatFileCard(client: DshClient, sessionId: String, file: ChatFile) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember(file.attachmentId) { mutableStateOf(false) }
    var error by remember(file.attachmentId) { mutableStateOf<String?>(null) }
    var downloaded by remember(file.attachmentId) { mutableStateOf<File?>(null) }
    var downloadProgress by remember(file.attachmentId) { mutableStateOf<Float?>(null) }

    fun download() {
        if (busy) return
        busy = true
        downloadProgress = null
        error = null
        scope.launch {
            try {
                val target = withContext(Dispatchers.IO) {
                    val digest = file.attachmentId.removePrefix("sha256:")
                    val directory = File(context.cacheDir, "attachments/${digest.take(24)}")
                    val cached = File(directory, safeAttachmentFileName(file.name))
                    if (cached.isFile) {
                        cached
                    } else {
                        val zip = File.createTempFile("dsh-session-export-", ".zip", context.cacheDir)
                        try {
                            client.downloadSessionExport(sessionId, zip) { read, total ->
                                if (total != null && total > 0L) {
                                    val fraction = (read.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    scope.launch { downloadProgress = fraction }
                                }
                            }
                            extractChatFileFromSessionExport(zip, file, directory)
                        } finally {
                            zip.delete()
                        }
                    }
                }
                downloaded = target
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                error = t.message ?: t.javaClass.simpleName
                Toast.makeText(context, "Could not download ${file.name}: $error", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
                downloadProgress = null
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = DshPalette.FileCard,
        modifier = Modifier.fillMaxWidth().clickable(enabled = !busy, onClickLabel = "Download ${file.name}") { download() },
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("FILE", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(file.name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Text(
                    error ?: formatByteSize(file.bytes ?: 0L),
                    fontSize = 11.sp,
                    color = if (error == null) MaterialTheme.colorScheme.onSurfaceVariant else DshPalette.Danger,
                    maxLines = 1,
                )
            }
            if (busy) {
                Column(horizontalAlignment = Alignment.End) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    downloadProgress?.let {
                        Text("${(it * 100).toInt()}%", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else {
                Text("Download", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    downloaded?.let { target ->
        AlertDialog(
            onDismissRequest = { downloaded = null },
            title = { Text(file.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = { Text("Downloaded to the app cache. Open it with another app or share it.") },
            confirmButton = {
                TextButton(onClick = {
                    downloaded = null
                    shareAttachment(context, target, file)
                }) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = {
                    downloaded = null
                    openAttachment(context, target, file)
                }) { Text("Open") }
            },
        )
    }
}

private fun attachmentMimeType(name: String): String {
    val extension = name.substringAfterLast('.', "").lowercase()
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
}

private fun attachmentUri(context: Context, attachment: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", attachment)

private fun openAttachment(context: Context, attachment: File, file: ChatFile) {
    val uri = attachmentUri(context, attachment)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, attachmentMimeType(file.name))
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Open ${file.name}"))
    } catch (t: Throwable) {
        Toast.makeText(context, "No app can open ${file.name}", Toast.LENGTH_SHORT).show()
    }
}

private fun shareAttachment(context: Context, attachment: File, file: ChatFile) {
    val uri = attachmentUri(context, attachment)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = attachmentMimeType(file.name)
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
    } catch (t: Throwable) {
        Toast.makeText(context, "Could not share ${file.name}: ${t.message ?: t.javaClass.simpleName}", Toast.LENGTH_LONG).show()
    }
}

private const val ATTACHMENT_BITMAP_CACHE_BYTES = 24 * 1024 * 1024

private val attachmentBitmapCache = object : LruCache<String, Bitmap>(ATTACHMENT_BITMAP_CACHE_BYTES) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
}

internal fun attachmentCacheKey(sessionId: String, attachmentId: String): String = "$sessionId:$attachmentId"

internal fun sentImageGridColumns(count: Int): Int = when {
    count <= 1 -> 1
    count == 2 -> 2
    else -> 3
}

@Composable
private fun SentImageGrid(
    client: DshClient,
    sessionId: String,
    images: List<ChatImage>,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
) {
    if (images.isEmpty()) return
    val columns = sentImageGridColumns(images.size)
    val tileSize = when (columns) {
        1 -> 148.dp
        2 -> 116.dp
        else -> 84.dp
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = horizontalAlignment,
    ) {
        images.chunked(columns).forEach { rowImages ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                rowImages.forEach { image ->
                    AttachmentImage(client, sessionId, image, Modifier.size(tileSize), cropped = true)
                }
            }
        }
    }
}

@Composable
internal fun AttachmentImage(
    client: DshClient,
    sessionId: String,
    image: ChatImage,
    modifier: Modifier = Modifier,
    cropped: Boolean = false,
) {
    val cacheKey = remember(sessionId, image.attachmentId) { attachmentCacheKey(sessionId, image.attachmentId) }
    var bitmap by remember(cacheKey) { mutableStateOf(attachmentBitmapCache.get(cacheKey)) }
    var failed by remember(cacheKey) { mutableStateOf(false) }
    var showLightbox by remember(cacheKey) { mutableStateOf(false) }
    LaunchedEffect(cacheKey) {
        if (bitmap != null) return@LaunchedEffect
        try {
            val data = withContext(Dispatchers.IO) {
                val inline = runCatching {
                    Json.parseToJsonElement(image.refJson).jsonObject["data"]?.jsonPrimitive?.contentOrNull
                }.getOrNull()?.takeIf { it.isNotBlank() }
                inline ?: client.attachmentData(sessionId, image)
            }
            val bytes = Base64.decode(data, Base64.DEFAULT)
            val decoded = decodeOrientedBitmap(bytes)
            if (decoded != null) {
                attachmentBitmapCache.put(cacheKey, decoded)
                bitmap = decoded
            } else {
                failed = true
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            failed = true
        }
    }
    val visible = bitmap
    when {
        visible != null -> Image(
            bitmap = visible.asImageBitmap(),
            contentDescription = "Image: ${image.name ?: "attachment"} — tap to preview",
            contentScale = if (cropped) ContentScale.Crop else ContentScale.Fit,
            modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable { showLightbox = true },
        )
        failed -> Box(
            modifier.clip(RoundedCornerShape(8.dp)).background(DshPalette.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text("Image unavailable", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> Box(
            modifier.clip(RoundedCornerShape(8.dp)).background(DshPalette.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
    }
    if (showLightbox && visible != null) {
        AttachmentLightbox(
            visible,
            image.name ?: "image attachment",
            "${image.mediaType} · ${visible.width}×${visible.height}",
        ) { showLightbox = false }
    }
}

@Composable
private fun AttachmentLightbox(bitmap: Bitmap, label: String, metadata: String = "", onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember(bitmap) { mutableStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var saving by remember(bitmap) { mutableStateOf(false) }
    var saveMessage by remember(bitmap) { mutableStateOf<String?>(null) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(DshPalette.Ink).systemBarsPadding()) {
            Box(Modifier.fillMaxSize().padding(top = 52.dp), contentAlignment = Alignment.Center) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .pointerInput(bitmap) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 5f)
                                scale = next
                                offset = if (next <= 1f) Offset.Zero
                                else Offset(offset.x + pan.x, offset.y + pan.y)
                            }
                        },
                )
            }
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close image viewer", tint = DshPalette.Text)
                }
                Text(
                    label,
                    Modifier.weight(1f),
                    color = DshPalette.Text,
                    style = DshType.BodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = {
                        if (!saving) {
                            saving = true
                            saveMessage = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    saveBitmapToGallery(context, bitmap, label)
                                }
                                saving = false
                                saveMessage = if (result == null) "Could not save image"
                                else "Saved to $result"
                            }
                        }
                    },
                    enabled = !saving,
                ) {
                    Text(if (saving) "Saving…" else "Save", color = DshPalette.Amber, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TextButton(onClick = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2f
                    }
                }) {
                    Text(if (scale > 1f) "Reset zoom" else "Zoom 2×", color = DshPalette.Amber)
                }
                if (scale <= 1f) {
                    Text("Pinch to zoom", style = DshType.Caption, color = DshPalette.TextMuted)
                }
                if (metadata.isNotBlank()) {
                    Text(metadata, Modifier.padding(top = 2.dp), style = DshType.Caption, color = DshPalette.TextMuted)
                }
                saveMessage?.let { message ->
                    Text(
                        message,
                        Modifier.padding(top = 8.dp),
                        style = DshType.Meta,
                        color = if (message.startsWith("Saved")) DshPalette.Success else DshPalette.Danger,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ReasoningRow(line: ChatLine, live: Boolean = false, startExpanded: Boolean = false) {
    var expanded by remember(line.text, startExpanded) { mutableStateOf(startExpanded) }
    val preview = remember(line.text) { line.text.replace('\n', ' ').trim().take(160) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp).clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (live) Icons.Filled.AutoAwesome else Icons.Filled.Psychology,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (live) "Thinking" else "Think",
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    preview,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse reasoning" else "Expand reasoning",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Text(
                    line.text,
                    Modifier.padding(top = 6.dp),
                    fontSize = 12.sp, lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun toolSummary(detail: String?): String? {
    if (detail.isNullOrBlank()) return null
    return try {
        val obj = Json.parseToJsonElement(detail).jsonObject
        val description = obj["description"]?.jsonPrimitive?.contentOrNull
        if (!description.isNullOrBlank()) {
            description.take(120)
        } else {
            obj["command"]?.jsonPrimitive?.contentOrNull?.lineSequence()?.firstOrNull()?.take(100)
                ?: obj["file_path"]?.jsonPrimitive?.contentOrNull
                ?: obj["path"]?.jsonPrimitive?.contentOrNull
                ?: obj["query"]?.jsonPrimitive?.contentOrNull
                ?: obj["code"]?.jsonPrimitive?.contentOrNull?.lineSequence()?.firstOrNull()?.take(80)
        }
    } catch (t: Throwable) {
        null
    }
}

private fun humanizeToolKey(key: String): String {
    val words = key.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2")
        .replace('_', ' ')
        .replace('-', ' ')
        .split(' ')
        .filter { it.isNotBlank() }
    if (words.isEmpty()) return key
    val acronyms = setOf("api", "url", "urls", "id", "ids", "json", "html", "http", "llm", "ui")
    return words.mapIndexed { index, word ->
        val lower = word.lowercase()
        when {
            lower in acronyms -> lower.uppercase()
            index == 0 -> lower.replaceFirstChar { it.uppercaseChar() }
            else -> lower
        }
    }.joinToString(" ")
}

private fun formatToolDetailValue(value: JsonElement): String = when (value) {
    is JsonNull -> "null"
    is JsonPrimitive -> value.contentOrNull ?: value.toString()
    is JsonArray -> {
        if (value.isEmpty()) {
            "[]"
        } else if (value.size <= 3 && value.all { it is JsonPrimitive }) {
            value.joinToString(", ") { (it as JsonPrimitive).contentOrNull ?: it.toString() }
        } else {
            val compact = value.toString()
            if (compact.length <= 120) compact else "[${value.size} items]"
        }
    }
    is JsonObject -> {
        if (value.isEmpty()) {
            "{}"
        } else {
            val compact = value.toString()
            if (compact.length <= 120) compact else "{${value.size} fields}"
        }
    }
}

internal fun parseToolDetailEntries(detail: String?): List<Pair<String, String>>? {
    if (detail.isNullOrBlank()) return null
    val obj = runCatching { Json.parseToJsonElement(detail) as? JsonObject }.getOrNull() ?: return null
    if (obj.isEmpty()) return null
    return obj.entries.map { (key, value) ->
        val label = humanizeToolKey(key)
        val formatted = if (isSensitiveSettingKey(key)) "••••••••" else formatToolDetailValue(value)
        label to formatted
    }
}

@Composable
internal fun ToolCallRow(line: ChatLine, startExpanded: Boolean = false) {
    val patchFiles = remember(line.text, line.detail) { patchDiffForTool(line.text, line.detail) }
    val isShell = remember(line.text) { isShellToolName(line.text) }
    if (patchFiles != null) {
        PatchToolCallCard(line, patchFiles, startExpanded)
        return
    }
    if (isShell) {
        ShellToolCallCard(line, startExpanded)
        return
    }
    var expanded by remember(line.seq, line.detail, startExpanded) { mutableStateOf(startExpanded) }
    var rawArgs by remember(line.seq, line.detail) { mutableStateOf(false) }
    val summary = remember(line.detail) { toolSummary(line.detail) }
    val detailEntries = remember(line.detail) { parseToolDetailEntries(line.detail) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp).clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Build,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Tool call",
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    line.text + (summary?.let { " · $it" } ?: ""),
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                )
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse tool arguments" else "Expand tool arguments",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Surface(
                    color = DshPalette.ToolBackground,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        if (detailEntries != null) {
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "ARGUMENTS",
                                    Modifier.weight(1f),
                                    style = DshType.Caption.copy(
                                        color = DshPalette.TextMuted,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                )
                                Surface(
                                    shape = RoundedCornerShape(50.dp),
                                    color = DshPalette.SurfaceHigh,
                                    border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50.dp))
                                        .clickable { rawArgs = !rawArgs },
                                ) {
                                    Text(
                                        if (rawArgs) "Fields" else "{ } Raw",
                                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = DshType.Caption.copy(
                                            color = DshPalette.TextSecondary,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                }
                            }
                            if (rawArgs) {
                                Text(
                                    prettyJson(line.detail.orEmpty()),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = DshPalette.CodeText,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    detailEntries.forEach { (label, value) ->
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                            Text(
                                                label,
                                                Modifier.widthIn(min = 72.dp, max = 118.dp).padding(end = 8.dp),
                                                style = DshType.Caption.copy(
                                                    color = DshPalette.TextMuted,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                value,
                                                Modifier.weight(1f),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                lineHeight = 16.sp,
                                                color = DshPalette.CodeText,
                                                maxLines = 6,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                line.detail?.takeIf { it.isNotBlank() }?.let(::prettyJson) ?: "(no arguments)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                val resultText = line.result
                if (!resultText.isNullOrBlank()) {
                    Text(
                        if (line.resultIsError) "RESULT · ERROR" else "RESULT",
                        Modifier.padding(top = 8.dp, bottom = 3.dp),
                        style = DshType.Caption.copy(
                            color = if (line.resultIsError) DshPalette.Danger else DshPalette.TextMuted,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Surface(
                        color = DshPalette.ToolBackground,
                        shape = RoundedCornerShape(8.dp),
                        border = if (line.resultIsError) {
                            BorderStroke(1.dp, DshPalette.Danger.copy(alpha = 0.45f))
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val capped = remember(resultText) {
                            val trimmed = resultText.trim()
                            if (trimmed.length > 1500) trimmed.take(1500) + "\n… (truncated)" else trimmed
                        }
                        Text(
                            capped,
                            Modifier.padding(10.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = if (line.resultIsError) DshPalette.Danger else DshPalette.CodeText,
                            maxLines = 18,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

internal fun buildFeedItems(lines: List<ChatLine>, mode: String = "detailed"): List<List<ChatLine>> {
    if (mode == "verbose") return lines.map { listOf(it) }
    val out = mutableListOf<List<ChatLine>>()
    val process = mutableListOf<ChatLine>()
    fun flush() {
        if (process.isNotEmpty()) {
            out.add(process.toList())
            process.clear()
        }
    }
    for (line in lines) {
        if (line.role == "reasoning" || line.role == "tool_call") {
            process.add(line)
        } else {
            flush()
            out.add(listOf(line))
        }
    }
    flush()
    return out
}

internal fun feedItemKey(item: List<ChatLine>): String =
    if (item.size == 1) chatLineKey(item[0])
    else "process-${item.first().seq}-${item.size}-${item.last().seq}"

internal fun queueItemStillPending(queue: List<QueueItem>, itemId: String): Boolean =
    queue.any { it.id == itemId }

internal fun anchoredFeedTopIndex(
    feedItems: List<List<ChatLine>>,
    anchorKey: String,
    hasMoreHistory: Boolean,
): Int {
    val index = feedItems.indexOfFirst { feedItemKey(it) == anchorKey }
    return if (index < 0) -1 else index + if (hasMoreHistory) 1 else 0
}

@Composable
internal fun ProcessGroupRow(rows: List<ChatLine>, mode: String = "detailed") {
    var expanded by remember(rows.first().seq, rows.size, mode) { mutableStateOf(mode == "detailed") }
    val toolNames = remember(rows) { rows.filter { it.role == "tool_call" }.map { it.text }.distinct() }
    val durationSec = remember(rows) {
        val times = rows.mapNotNull { it.timeMs }
        if (times.isEmpty()) null else ((times.max() - times.min()) / 1000).toInt()
    }
    val summary = buildString {
        append("Worked")
        if (durationSec != null && durationSec > 0) append(" for ${durationSec}s")
        append(" · ${rows.size} steps")
        if (toolNames.isNotEmpty() && mode != "compact") append(" · " + toolNames.take(3).joinToString(", "))
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp).animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { expanded = !expanded }.padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            )
            Spacer(Modifier.width(6.dp))
            Text(summary, Modifier.weight(1f), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse work log" else "Expand work log",
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (row in rows) {
                    when (row.role) {
                        "reasoning" -> ReasoningRow(row)
                        "tool_call" -> ToolCallRow(row)
                    }
                }
            }
        }
    }
}

@Composable
internal fun QueuePanel(item: QueueItem, onEdit: () -> Unit, onSteer: () -> Unit, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                item.text.ifBlank { "(attachment message)" },
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 3,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.placement, Modifier.weight(1f),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onEdit) { Text("Edit", fontSize = 12.sp) }
                TextButton(onClick = onSteer) { Text("Steer", fontSize = 12.sp) }
                TextButton(onClick = onRemove) { Text("Remove", fontSize = 12.sp) }
            }
        }
    }
}

@Composable
internal fun PendingImageCard(image: PromptImage, onRemove: () -> Unit) {
    val previewBitmap = remember(image.base64) {
        runCatching {
            val bytes = Base64.decode(image.base64, Base64.DEFAULT)
            decodeOrientedBitmap(bytes)?.asImageBitmap()
        }.getOrNull()
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp),
    ) {
        if (previewBitmap != null) {
            Image(
                bitmap = previewBitmap,
                contentDescription = image.name ?: "attached image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text("image", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(
            onClick = onRemove,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.heightIn(min = 24.dp),
        ) { Text("Remove", fontSize = 11.sp) }
    }
}

@Composable
internal fun SlashCommandSuggestions(
    query: String,
    slashCatalog: List<CommandDescriptor>,
    commandsEmpty: Boolean,
    commandsLoading: Boolean,
    commandsError: String?,
    onSelect: (CommandDescriptor) -> Unit,
) {
    val matches = slashCatalog.filter {
        query.isBlank() || it.name.contains(query, ignoreCase = true) || it.description.contains(query, ignoreCase = true)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 4.dp),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            when {
                commandsLoading && commandsEmpty -> Text(
                    "Loading commands…",
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                commandsError != null && commandsEmpty -> Text(
                    "Commands unavailable: $commandsError",
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 11.sp, color = DshPalette.Danger,
                )
                matches.isEmpty() -> Text(
                    "No matching command.",
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    matches.take(8).forEach { cmd ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(cmd) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("/${cmd.name}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    cmd.hint?.let {
                                        Spacer(Modifier.width(6.dp))
                                        Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                                Text(cmd.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            if (cmd.acceptsAttachments) {
                                Icon(Icons.Filled.Add, contentDescription = "Accepts attachments", modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text(
                        "Tap a command, then Send. Host results appear above.",
                        Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FileMentionSuggestions(
    mentionLoading: Boolean,
    mentionError: String?,
    mentionResults: List<FileReferenceCandidate>,
    onSelect: (FileReferenceCandidate) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 4.dp),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            when {
                mentionLoading && mentionResults.isEmpty() -> Text(
                    "Searching files…",
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                mentionError != null -> Text(
                    "File search failed: $mentionError",
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 11.sp, color = DshPalette.Danger,
                )
                mentionResults.isEmpty() -> Text(
                    "No matching files.",
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> mentionResults.take(8).forEach { candidate ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(candidate) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (candidate.kind == "directory") "DIR" else "FILE",
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            candidate.path,
                            Modifier.weight(1f),
                            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PendingAttachmentsSection(
    pendingImages: List<PromptImage>,
    pendingFiles: List<UploadedFile>,
    attaching: Boolean,
    uploadingFile: Boolean,
    uploadProgress: Float? = null,
    onRemoveImage: (PromptImage) -> Unit,
    onRemoveFile: (UploadedFile) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        if (pendingImages.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pendingImages.forEach { image ->
                    PendingImageCard(
                        image = image,
                        onRemove = { onRemoveImage(image) },
                    )
                }
            }
        }
        pendingFiles.forEach { file ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = DshPalette.SurfaceHigh,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            ) {
                Row(
                    Modifier.padding(start = 10.dp).heightIn(min = 38.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "FILE  ${file.name} · ${formatByteSize(file.sizeBytes ?: 0L)}",
                        Modifier.weight(1f),
                        style = DshType.Meta.copy(color = DshPalette.Text),
                        maxLines = 1,
                    )
                    TextButton(onClick = { onRemoveFile(file) }) { Text("Remove", fontSize = 11.sp) }
                }
            }
        }
        if (attaching) {
            Text(
                "Preparing image…", Modifier.padding(top = 2.dp),
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
            )
        }
        if (uploadingFile) {
            Text(
                uploadProgress?.let { "Uploading file… ${(it * 100).toInt()}%" } ?: "Uploading file…",
                Modifier.padding(top = 2.dp),
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
            )
        }
    }
}

@Composable
internal fun ExportProgressDialog(exportProgress: String) {
    Dialog(onDismissRequest = {}) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Preparing chat export", fontWeight = FontWeight.SemiBold)
                    Text(exportProgress, style = DshType.Meta.copy(color = DshPalette.TextMuted))
                }
            }
        }
    }
}

@Composable
internal fun ChatTopBar(
    title: String,
    sending: Boolean,
    elapsed: Int,
    showChatMenu: Boolean,
    onOpenDrawer: () -> Unit,
    onToggleMenu: (Boolean) -> Unit,
    onOpenInfo: () -> Unit,
    onShareMarkdown: () -> Unit,
    onShareJson: () -> Unit,
    onShareSessionLog: () -> Unit,
    onViewSessionLog: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenComputerView: () -> Unit = {},
    onStartLive: () -> Unit = {},
    onToggleDuplexVoice: () -> Unit = {},
    duplexVoiceActive: Boolean = false,
    onOpenSearch: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenArchive: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onOpenDrawer, modifier = Modifier.size(42.dp)) {
            Icon(Icons.Filled.Menu, contentDescription = "Open sidebar", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                title,
                style = DshType.Title.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (sending) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsingDot(MaterialTheme.colorScheme.primary, 6.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("working · ${elapsed}s", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Surface(
            onClick = onStartLive,
            shape = RoundedCornerShape(50.dp),
            color = if (duplexVoiceActive) MaterialTheme.colorScheme.primaryContainer else DshPalette.SurfaceHigh,
            modifier = Modifier.padding(end = 2.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.RecordVoiceOver,
                    contentDescription = null,
                    tint = if (duplexVoiceActive) MaterialTheme.colorScheme.primary else DshPalette.Text,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Live",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (duplexVoiceActive) MaterialTheme.colorScheme.primary else DshPalette.Text,
                )
            }
        }
        Box {
            IconButton(onClick = { onToggleMenu(true) }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Session actions", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = showChatMenu, onDismissRequest = { onToggleMenu(false) }) {
                DropdownMenuItem(
                    text = { Text("Session info") },
                    leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                    onClick = onOpenInfo,
                )
                DropdownMenuItem(
                    text = { Text("Computer view") },
                    leadingIcon = { Icon(Icons.Filled.DesktopWindows, contentDescription = null) },
                    onClick = onOpenComputerView,
                )
                DropdownMenuItem(
                    text = { Text(if (duplexVoiceActive) "Stop duplex voice" else "Duplex voice") },
                    leadingIcon = { Icon(Icons.Filled.RecordVoiceOver, contentDescription = null) },
                    onClick = onToggleDuplexVoice,
                )
                DropdownMenuItem(
                    text = { Text("Share chat") },
                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                    onClick = onShareMarkdown,
                )
                DropdownMenuItem(
                    text = { Text("Share chat as JSON") },
                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                    onClick = onShareJson,
                )
                DropdownMenuItem(
                    text = { Text("Share session log (.zip)") },
                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                    onClick = onShareSessionLog,
                )
                DropdownMenuItem(
                    text = { Text("View session log") },
                    leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                    onClick = onViewSessionLog,
                )
                DropdownMenuItem(
                    text = { Text("Search messages") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    onClick = onOpenSearch,
                )
                DropdownMenuItem(
                    text = { Text("Browse workspace") },
                    leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null) },
                    onClick = onOpenWorkspace,
                )
                DropdownMenuItem(
                    text = { Text("Rename session") },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = onOpenRename,
                )
                DropdownMenuItem(
                    text = { Text("Archive session") },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = onOpenArchive,
                )
            }
        }
    }
}
