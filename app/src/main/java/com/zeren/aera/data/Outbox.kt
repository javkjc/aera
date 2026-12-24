package com.zeren.aera.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

data class PendingSend(
    val requestId: String,
    val sessionId: String,
    val text: String,
    val images: List<PromptImage> = emptyList(),
    val files: List<UploadedFile> = emptyList(),
)

fun encodeOutbox(items: Map<String, PendingSend>): String = buildJsonObject {
    items.forEach { (sessionId, item) ->
        putJsonObject(sessionId) {
            put("requestId", item.requestId)
            put("sessionId", item.sessionId)
            put("text", item.text)
            putJsonArray("images") {
                item.images.forEach { image ->
                    addJsonObject {
                        put("mediaType", image.mediaType)
                        put("base64", image.base64)
                        image.name?.let { put("name", it) }
                    }
                }
            }
            putJsonArray("files") {
                item.files.forEach { file ->
                    addJsonObject {
                        put("receiptId", file.receiptId)
                        put("name", file.name)
                        file.sizeBytes?.let { put("sizeBytes", it) }
                    }
                }
            }
        }
    }
}.toString()

fun decodeOutbox(raw: String): Map<String, PendingSend> {
    val root = try { Json.parseToJsonElement(raw).jsonObject } catch (_: Throwable) { return emptyMap() }
    return root.mapNotNull { (sessionId, element) ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val requestId = obj["requestId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val images = (obj["images"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { imageElement ->
            val image = imageElement as? JsonObject ?: return@mapNotNull null
            PromptImage(
                mediaType = image["mediaType"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                base64 = image["base64"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                name = image["name"]?.jsonPrimitive?.contentOrNull,
            )
        } ?: emptyList()
        val files = (obj["files"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { fileElement ->
            val file = fileElement as? JsonObject ?: return@mapNotNull null
            UploadedFile(
                receiptId = file["receiptId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                name = file["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                sizeBytes = file["sizeBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            )
        } ?: emptyList()
        sessionId to PendingSend(requestId, obj["sessionId"]?.jsonPrimitive?.contentOrNull ?: sessionId, text, images, files)
    }.toMap()
}

/** Flat JSON file outbox; no SQLite/Room, no per-entry SharedPreferences limits. */
class OutboxStore(context: Context) {
    private val file = File(context.filesDir, "outbox.json")
    private var cache: Map<String, PendingSend>? = null

    @Synchronized
    private fun read(): Map<String, PendingSend> =
        cache ?: (if (file.exists()) decodeOutbox(runCatching { file.readText() }.getOrDefault("")) else emptyMap()).also { cache = it }

    @Synchronized
    fun get(sessionId: String): PendingSend? = read()[sessionId]

    @Synchronized
    fun put(sessionId: String, pending: PendingSend?) {
        val next = read().toMutableMap()
        if (pending == null) next.remove(sessionId) else next[sessionId] = pending
        val text = encodeOutbox(next)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) file.writeText(text)
        cache = next
    }
}
