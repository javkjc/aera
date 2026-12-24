package com.zeren.aera

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.OfflineStore
import com.zeren.aera.data.applyLocalBackup
import com.zeren.aera.data.buildChatBackupArchive
import com.zeren.aera.data.decodeLocalBackup
import com.zeren.aera.data.encodeLocalBackup
import com.zeren.aera.data.localBackupFromPreferences
import com.zeren.aera.data.readChatBackupArchive
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StorageBreakdown(
    val updatesBytes: Long = 0L,
    val exportsBytes: Long = 0L,
    val attachmentsBytes: Long = 0L,
    val otherCacheBytes: Long = 0L,
) {
    val totalBytes: Long get() = updatesBytes + exportsBytes + attachmentsBytes + otherCacheBytes
}

fun directoryBytes(root: File?): Long =
    if (root == null || !root.exists()) 0L else root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

fun storageBreakdown(context: Context): StorageBreakdown {
    val cache = context.cacheDir
    val updates = directoryBytes(File(cache, "updates"))
    val exports = directoryBytes(File(cache, "exports"))
    val attachments = directoryBytes(File(cache, "attachments"))
    val total = directoryBytes(cache)
    return StorageBreakdown(updates, exports, attachments, (total - updates - exports - attachments).coerceAtLeast(0L))
}

fun clearDirectoryContents(root: File?): Boolean {
    if (root == null || !root.exists()) return true
    val children = root.listFiles() ?: return false
    var allCleared = true
    for (child in children) {
        if (!child.deleteRecursively()) allCleared = false
    }
    return allCleared
}

fun clearAppCaches(context: Context): Boolean = clearDirectoryContents(context.cacheDir)

@Composable
internal fun SettingsStoragePage(
    onBack: () -> Unit,
    onSettingsImported: () -> Unit = {},
    onChatsRestored: () -> Unit = {},
    client: DshClient? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backupPrefs = remember(context) { AppPreferences(context) }
    val offlineStore = remember(context) { OfflineStore(context) }
    var breakdown by remember { mutableStateOf(StorageBreakdown()) }
    var loading by remember { mutableStateOf(true) }
    var clearing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var backupBusy by remember { mutableStateOf(false) }
    var showCachedAttachments by remember { mutableStateOf(false) }
    var chatBackupBusy by remember { mutableStateOf(false) }
    var chatBackupProgress by remember { mutableStateOf<String?>(null) }
    var savedSessions by remember { mutableStateOf(offlineStore.loadSessions()) }
    var showSavedChats by remember { mutableStateOf(false) }

    LaunchedEffect(tick) {
        loading = true
        breakdown = withContext(Dispatchers.IO) { storageBreakdown(context) }
        loading = false
    }

    fun importBackup(uri: Uri) {
        backupBusy = true
        notice = null
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read the selected file")
                }
                val backup = decodeLocalBackup(raw)
                applyLocalBackup(backup, backupPrefs)
                onSettingsImported()
                notice = "Backup imported · ${backup.drafts.size} draft(s) restored."
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Could not import backup: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                backupBusy = false
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importBackup(uri)
    }

    fun exportChatBackup() {
        val active = client ?: return
        if (chatBackupBusy) return
        chatBackupBusy = true
        chatBackupProgress = null
        notice = null
        scope.launch {
            try {
                val sessions = withContext(Dispatchers.IO) { active.listSessions() }
                val file = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    dir.listFiles()?.filter { it.name.startsWith("dsh-chat-backup-") }?.forEach { it.delete() }
                    val target = File(dir, "dsh-chat-backup-${System.currentTimeMillis()}.zip")
                    buildChatBackupArchive(
                        sessions = sessions,
                        output = target,
                        onProgress = { done, total ->
                            scope.launch { chatBackupProgress = "$done/$total chats" }
                        },
                    ) { row, zip ->
                        active.downloadSessionExport(row.id, zip)
                    }
                    target
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_SUBJECT, "Aera chat backup")
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("Aera chat backup", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                tick += 1
                notice = "Chat backup ready · ${sessions.size} chats."
                context.startActivity(Intent.createChooser(send, "Export chat backup"))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Could not back up chats: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                chatBackupBusy = false
                chatBackupProgress = null
            }
        }
    }

    fun restoreChatBackup(uri: Uri) {
        if (chatBackupBusy) return
        chatBackupBusy = true
        chatBackupProgress = null
        notice = null
        scope.launch {
            val temp = File(context.cacheDir, "dsh-chat-backup-restore-${System.currentTimeMillis()}.zip")
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Could not read the selected file")
                }
                val restored = withContext(Dispatchers.IO) {
                    readChatBackupArchive(temp) { done, total ->
                        scope.launch { chatBackupProgress = "$done/$total chats" }
                    }
                }
                withContext(Dispatchers.IO) {
                    val merged = offlineStore.loadSessions().associateBy { it.id }.toMutableMap()
                    restored.forEach { item ->
                        merged[item.session.id] = item.session
                        offlineStore.saveHistory(item.history)
                    }
                    offlineStore.saveSessions(merged.values.toList())
                }
                savedSessions = offlineStore.loadSessions()
                onChatsRestored()
                notice = "Restored ${restored.size} chats · ${restored.sumOf { it.history.lines.size }} messages to Saved chats."
                tick += 1
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                notice = "Could not restore chat backup: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                temp.delete()
                chatBackupBusy = false
                chatBackupProgress = null
            }
        }
    }

    val chatRestoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoreChatBackup(uri)
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Storage & caches", "Local files managed by Aera", onBack)
        Column(Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Surface(shape = RoundedCornerShape(16.dp), color = DshPalette.SurfaceRaised, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Temporary files", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Text(
                        "Caches are safe to clear. Chats, settings, pins and drafts are not touched.",
                        Modifier.padding(top = 2.dp), style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    if (loading) {
                        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Checking cache usage…", Modifier.padding(start = 8.dp), style = DshType.Meta.copy(color = DshPalette.TextMuted))
                        }
                    } else {
                        StorageLine("Update downloads", breakdown.updatesBytes)
                        StorageLine("Chat export files", breakdown.exportsBytes)
                        StorageLine("Attachment cache", breakdown.attachmentsBytes)
                        StorageLine("Other temporary cache", breakdown.otherCacheBytes)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DshPalette.Divider)
                        StorageLine("Total cache", breakdown.totalBytes, bold = true)
                    }
                    Button(
                        onClick = {
                            clearing = true
                            notice = null
                            scope.launch {
                                try {
                                    val cleared = withContext(Dispatchers.IO) { clearAppCaches(context) }
                                    notice = if (cleared) {
                                        "Caches cleared."
                                    } else {
                                        "Some cache files could not be cleared."
                                    }
                                    tick += 1
                                } catch (t: Throwable) {
                                    if (t is CancellationException) throw t
                                    notice = "Could not clear caches: ${t.message ?: t.javaClass.simpleName}"
                                } finally {
                                    clearing = false
                                }
                            }
                        },
                        enabled = !clearing && !loading && breakdown.totalBytes > 0L,
                        modifier = Modifier.padding(top = 12.dp),
                    ) { Text(if (clearing) "Clearing…" else "Clear caches") }
                    notice?.let { Text(it, Modifier.padding(top = 8.dp), style = DshType.Meta.copy(color = DshPalette.TextMuted)) }
                    OutlinedButton(
                        onClick = { showCachedAttachments = true },
                        enabled = !clearing,
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text("Manage cached attachments") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = DshPalette.SurfaceRaised, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Settings & drafts backup", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Text(
                        "Export theme, voice, auto-follow, keep-screen, haptics, pins and drafts. " +
                            "The host link and token are never included.",
                        Modifier.padding(top = 2.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    Row(
                        Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                backupBusy = true
                                notice = null
                                scope.launch {
                                    try {
                                        val file = withContext(Dispatchers.IO) {
                                            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                            dir.listFiles()?.filter { it.name.startsWith("dsh-mobile-backup-") }?.forEach { it.delete() }
                                            val target = File(dir, "dsh-mobile-backup-${System.currentTimeMillis()}.json")
                                            target.writeText(
                                                encodeLocalBackup(localBackupFromPreferences(backupPrefs), System.currentTimeMillis()),
                                            )
                                            target
                                        }
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_SUBJECT, "Aera settings & drafts backup")
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            clipData = ClipData.newRawUri("Aera backup", uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(send, "Export settings & drafts"))
                                    } catch (t: Throwable) {
                                        if (t is CancellationException) throw t
                                        notice = "Could not export backup: ${t.message ?: t.javaClass.simpleName}"
                                    } finally {
                                        backupBusy = false
                                    }
                                }
                            },
                            enabled = !backupBusy,
                        ) { Text(if (backupBusy) "Working…" else "Export") }
                        OutlinedButton(
                            onClick = {
                                importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                            },
                            enabled = !backupBusy,
                        ) { Text("Import") }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = DshPalette.SurfaceRaised, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Chat backup & restore", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Text(
                        "Back up all chats with attachments as ZIP. Restore imports them into Saved chats on this device; " +
                            "the host does not support session import.",
                        Modifier.padding(top = 2.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    if (chatBackupBusy) {
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                chatBackupProgress?.let { "Working · $it" } ?: "Working…",
                                Modifier.padding(start = 8.dp),
                                style = DshType.Meta.copy(color = DshPalette.TextMuted),
                            )
                        }
                    }
                    Row(
                        Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { exportChatBackup() },
                            enabled = client != null && !chatBackupBusy,
                        ) { Text(if (chatBackupBusy) "Working…" else "Back up all chats") }
                        OutlinedButton(
                            onClick = {
                                chatRestoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                            },
                            enabled = !chatBackupBusy,
                        ) { Text("Restore backup") }
                    }
                    if (savedSessions.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { showSavedChats = true },
                            enabled = !chatBackupBusy,
                            modifier = Modifier.padding(top = 8.dp),
                        ) { Text("View saved chats · ${savedSessions.size}") }
                    }
                }
            }
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }
    if (showCachedAttachments) {
        CachedAttachmentsDialog(
            root = File(context.cacheDir, "attachments"),
            onDismiss = { showCachedAttachments = false },
            onDeleted = { count ->
                tick += 1
                notice = if (count > 0) "$count cached attachment(s) deleted." else "No cache files were deleted."
            },
        )
    }
    if (showSavedChats) {
        OfflineChatsDialog(
            sessions = savedSessions,
            store = offlineStore,
            onDismiss = { showSavedChats = false },
        )
    }
}

@Composable
private fun StorageLine(label: String, bytes: Long, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            Modifier.weight(1f),
            style = (if (bold) DshType.BodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) else DshType.BodySmall)
                .copy(color = if (bold) DshPalette.Text else DshPalette.TextSecondary),
        )
        Text(formatByteSize(bytes), style = DshType.Meta.copy(color = DshPalette.TextMuted))
    }
}
