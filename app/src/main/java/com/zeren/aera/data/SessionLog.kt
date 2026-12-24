package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.zip.ZipFile

data class SessionLogEntry(
    val lineNumber: Int,
    val type: String,
    val seq: Long?,
    val time: Long?,
    val raw: String,
)

fun parseSessionLogEntries(raw: String): List<SessionLogEntry> =
    raw.lineSequence().filter { it.isNotBlank() }.mapIndexed { index, line ->
        val obj = runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull()
        SessionLogEntry(
            lineNumber = index + 1,
            type = obj?.get("type")?.jsonPrimitive?.contentOrNull ?: "unparsed",
            seq = obj?.get("seq")?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            time = obj?.get("time")?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
            raw = line,
        )
    }.toList()

fun prettySessionLogEntry(entry: SessionLogEntry): String = runCatching {
    val element = Json.parseToJsonElement(entry.raw)
    Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), element)
}.getOrDefault(entry.raw)

fun readRootSessionLogFromExportZip(zip: File): String {
    ZipFile(zip).use { archive ->
        val entry = archive.entries().asSequence().firstOrNull { it.name.endsWith(".jsonl") && '/' !in it.name }
            ?: throw DshException("Session log is missing from the export archive")
        return archive.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
