package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

const val CHAT_BACKUP_SCHEMA = "dsh-mobile-chat-backup-v1"

data class RestoredChat(
    val session: SessionRow,
    val history: OfflineHistorySnapshot,
)

private data class ChatBackupEntry(
    val sessionId: String,
    val title: String,
    val cwd: String?,
    val exportPath: String,
)

private fun parseChatBackupManifest(raw: String): Pair<Long, List<ChatBackupEntry>> {
    val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()
        ?: throw DshException("Not a valid chat backup manifest")
    if (root["schema"]?.jsonPrimitive?.contentOrNull != CHAT_BACKUP_SCHEMA) {
        throw DshException("Unsupported chat backup version")
    }
    val createdAt = root["createdAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: System.currentTimeMillis()
    val entries = (root["sessions"] as? JsonArray)?.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val sessionId = obj["sessionId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val exportPath = obj["export"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        ChatBackupEntry(
            sessionId = sessionId,
            title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Untitled chat",
            cwd = obj["cwd"]?.jsonPrimitive?.contentOrNull,
            exportPath = exportPath,
        )
    } ?: emptyList()
    return createdAt to entries
}

/** Write an outer ZIP containing a manifest and one host session-export ZIP per session. */
fun buildChatBackupArchive(
    sessions: List<SessionRow>,
    output: File,
    onProgress: (Int, Int) -> Unit = { _, _ -> },
    exportSession: (SessionRow, File) -> Unit,
) {
    output.parentFile?.mkdirs()
    ZipOutputStream(output.outputStream().buffered()).use { zip ->
        val manifest = buildJsonObject {
            put("schema", CHAT_BACKUP_SCHEMA)
            put("createdAt", System.currentTimeMillis())
            putJsonArray("sessions") {
                sessions.forEachIndexed { index, row ->
                    addJsonObject {
                        put("sessionId", row.id)
                        put("title", row.title)
                        row.cwd?.let { put("cwd", it) }
                        put("export", "sessions/$index.zip")
                    }
                }
            }
        }.toString()
        zip.putNextEntry(ZipEntry("manifest.json"))
        zip.write(manifest.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        sessions.forEachIndexed { index, row ->
            val temp = File.createTempFile("dsh-chat-backup-session-", ".zip", output.parentFile)
            try {
                exportSession(row, temp)
                zip.putNextEntry(ZipEntry("sessions/$index.zip"))
                temp.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            } finally {
                temp.delete()
            }
            onProgress(index + 1, sessions.size)
        }
    }
}

fun chatLinesFromSessionLog(raw: String): List<ChatLine> {
    val parsed = mutableListOf<ChatLine>()
    raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
        val event = runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return@forEach
        parsed.addAll(parseEvent(event))
    }
    return foldToolResults(parsed).distinct()
}

/** Read a backup archive into session rows and reconstructed history snapshots. */
fun readChatBackupArchive(
    archive: File,
    onProgress: (Int, Int) -> Unit = { _, _ -> },
): List<RestoredChat> {
    ZipFile(archive).use { outer ->
        val manifestEntry = outer.getEntry("manifest.json")
            ?: throw DshException("Not a DSH Mobile chat backup (manifest missing)")
        val manifestText = outer.getInputStream(manifestEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val (createdAt, entries) = parseChatBackupManifest(manifestText)
        val restored = mutableListOf<RestoredChat>()
        entries.forEachIndexed { index, item ->
            val exportEntry = outer.getEntry(item.exportPath)
                ?: throw DshException("Chat backup is missing ${item.exportPath}")
            val inner = File.createTempFile("dsh-chat-restore-", ".zip")
            try {
                outer.getInputStream(exportEntry).use { input -> inner.outputStream().use { input.copyTo(it) } }
                val lines = chatLinesFromSessionLog(readRootSessionLogFromExportZip(inner))
                restored.add(
                    RestoredChat(
                        SessionRow(
                            id = item.sessionId,
                            title = item.title,
                            running = false,
                            cwd = item.cwd,
                            updatedAt = createdAt,
                        ),
                        OfflineHistorySnapshot(
                            sessionId = item.sessionId,
                            savedAtMs = createdAt,
                            lines = lines,
                            hasMore = false,
                        ),
                    )
                )
            } finally {
                inner.delete()
            }
            onProgress(index + 1, entries.size)
        }
        return restored
    }
}
