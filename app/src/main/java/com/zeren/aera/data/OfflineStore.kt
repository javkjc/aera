package com.zeren.aera.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.util.UUID

data class OfflineHistorySnapshot(
    val sessionId: String,
    val savedAtMs: Long,
    val lines: List<ChatLine>,
    val hasMore: Boolean,
)

private const val OFFLINE_SESSIONS_SCHEMA = "dsh-mobile-offline-sessions-v1"
private const val OFFLINE_HISTORY_SCHEMA = "dsh-mobile-offline-history-v1"

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.long(key: String): Long? = str(key)?.toLongOrNull()
private fun JsonObject.int(key: String): Int? = str(key)?.toIntOrNull()
private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

private fun sessionRowJson(row: SessionRow): JsonObject = buildJsonObject {
    put("id", row.id)
    put("title", row.title)
    put("running", row.running)
    row.cwd?.let { put("cwd", it) }
    row.updatedAt?.let { put("updatedAt", it) }
    row.lastPromptAt?.let { put("lastPromptAt", it) }
    if (row.blank) put("blank", true)
}

private fun parseSessionRow(obj: JsonObject): SessionRow? {
    val id = obj.str("id") ?: return null
    return SessionRow(
        id = id,
        title = obj.str("title") ?: "Untitled chat",
        running = obj.flag("running") == true,
        cwd = obj.str("cwd"),
        updatedAt = obj.long("updatedAt"),
        lastPromptAt = obj.long("lastPromptAt"),
        blank = obj.flag("blank") == true,
    )
}

private fun chatLineJson(line: ChatLine): JsonObject = buildJsonObject {
    put("role", line.role)
    put("text", line.text)
    put("seq", line.seq)
    line.timeMs?.let { put("timeMs", it) }
    line.detail?.let { put("detail", it) }
    line.callId?.let { put("callId", it) }
    line.result?.let { put("result", it) }
    if (line.resultIsError) put("resultIsError", true)
    if (line.images.isNotEmpty()) {
        putJsonArray("images") {
            line.images.forEach { image ->
                addJsonObject {
                    put("attachmentId", image.attachmentId)
                    put("mediaType", image.mediaType)
                    image.width?.let { put("width", it) }
                    image.height?.let { put("height", it) }
                    image.name?.let { put("name", it) }
                    put("refJson", image.refJson)
                }
            }
        }
    }
    if (line.files.isNotEmpty()) {
        putJsonArray("files") {
            line.files.forEach { file ->
                addJsonObject {
                    put("attachmentId", file.attachmentId)
                    put("name", file.name)
                    file.bytes?.let { put("bytes", it) }
                }
            }
        }
    }
}

private fun parseChatLine(obj: JsonObject): ChatLine? {
    val role = obj.str("role") ?: return null
    val images = (obj["images"] as? JsonArray)?.mapNotNull { element ->
        val image = element as? JsonObject ?: return@mapNotNull null
        val id = image.str("attachmentId") ?: return@mapNotNull null
        ChatImage(
            attachmentId = id,
            mediaType = image.str("mediaType") ?: "image/jpeg",
            width = image.int("width"),
            height = image.int("height"),
            name = image.str("name"),
            refJson = image.str("refJson") ?: "{}",
        )
    } ?: emptyList()
    val files = (obj["files"] as? JsonArray)?.mapNotNull { element ->
        val file = element as? JsonObject ?: return@mapNotNull null
        ChatFile(
            attachmentId = file.str("attachmentId") ?: return@mapNotNull null,
            name = file.str("name") ?: "file",
            bytes = file.long("bytes"),
        )
    } ?: emptyList()
    return ChatLine(
        role = role,
        text = obj.str("text") ?: "",
        seq = obj.long("seq") ?: 0L,
        timeMs = obj.long("timeMs"),
        detail = obj.str("detail"),
        images = images,
        files = files,
        callId = obj.str("callId"),
        result = obj.str("result"),
        resultIsError = obj.flag("resultIsError") == true,
    )
}

fun encodeOfflineSessionList(sessions: List<SessionRow>): String = buildJsonObject {
    put("schema", OFFLINE_SESSIONS_SCHEMA)
    putJsonArray("sessions") { sessions.forEach { add(sessionRowJson(it)) } }
}.toString()

fun decodeOfflineSessionList(raw: String): List<SessionRow> {
    val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
    if (root.str("schema") != OFFLINE_SESSIONS_SCHEMA) return emptyList()
    return (root["sessions"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseSessionRow) } ?: emptyList()
}

fun encodeOfflineHistory(snapshot: OfflineHistorySnapshot): String = buildJsonObject {
    put("schema", OFFLINE_HISTORY_SCHEMA)
    put("sessionId", snapshot.sessionId)
    put("savedAtMs", snapshot.savedAtMs)
    put("hasMore", snapshot.hasMore)
    putJsonArray("lines") { snapshot.lines.forEach { add(chatLineJson(it)) } }
}.toString()

fun decodeOfflineHistory(raw: String): OfflineHistorySnapshot? {
    val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
    if (root.str("schema") != OFFLINE_HISTORY_SCHEMA) return null
    val sessionId = root.str("sessionId") ?: return null
    val lines = (root["lines"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::parseChatLine) } ?: emptyList()
    return OfflineHistorySnapshot(
        sessionId = sessionId,
        savedAtMs = root.long("savedAtMs") ?: 0L,
        lines = lines,
        hasMore = root.flag("hasMore") == true,
    )
}

/** Small flat-file cache for read-only offline visibility. No tokens are stored. */
class OfflineStore internal constructor(private val root: File) {
    constructor(context: Context) : this(File(context.filesDir, "offline"))
    private val sessionsFile = File(root, "sessions.json")
    private val historyDir = File(root, "history")

    fun saveSessions(sessions: List<SessionRow>) {
        writeAtomic(sessionsFile, encodeOfflineSessionList(sessions))
    }

    fun loadSessions(): List<SessionRow> =
        if (sessionsFile.isFile) decodeOfflineSessionList(runCatching { sessionsFile.readText() }.getOrDefault("")) else emptyList()

    fun saveHistory(snapshot: OfflineHistorySnapshot) {
        writeAtomic(historyFile(snapshot.sessionId), encodeOfflineHistory(snapshot))
    }

    fun loadHistory(sessionId: String): OfflineHistorySnapshot? {
        val file = historyFile(sessionId)
        if (!file.isFile) return null
        val parsed = decodeOfflineHistory(runCatching { file.readText() }.getOrDefault("")) ?: return null
        return parsed.takeIf { it.sessionId == sessionId }
    }

    fun clearAll() {
        runCatching { root.deleteRecursively() }
    }

    private fun historyFile(sessionId: String): File =
        File(historyDir, UUID.nameUUIDFromBytes(sessionId.toByteArray()).toString() + ".json")

    private fun writeAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(text)
        if (!temp.renameTo(target)) target.writeText(text)
    }
}
