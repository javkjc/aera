package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Render a chronological chat history as shareable Markdown. */
fun chatExportMarkdown(session: SessionRow, lines: List<ChatLine>, exportedAtMs: Long): String {
    val out = StringBuilder()
    out.append("# ").append(session.title.ifBlank { "Untitled" }).append("\n\n")
    out.append("- Session: `").append(session.id).append("`\n")
    session.cwd?.takeIf { it.isNotBlank() }?.let { out.append("- Directory: `").append(it).append("`\n") }
    val stamp = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(
        Instant.ofEpochMilli(exportedAtMs).atZone(ZoneId.systemDefault()),
    )
    out.append("- Exported: ").append(stamp).append("\n\n---\n\n")
    lines.sortedBy { it.seq }.forEach { line ->
        val heading = when (line.role) {
            "user" -> "User"
            "assistant" -> "Assistant"
            "reasoning" -> "Reasoning"
            "tool_call" -> "Tool call"
            else -> line.role.replaceFirstChar { it.uppercase() }
        }
        out.append("### ").append(heading).append("\n\n")
        if (line.images.isNotEmpty()) {
            out.append("_Images: ").append(line.images.joinToString { it.name ?: it.attachmentId }).append("_\n\n")
        }
        if (line.files.isNotEmpty()) {
            out.append("_Files: ").append(line.files.joinToString { it.name }).append("_\n\n")
        }
        if (line.text.isNotBlank()) out.append(line.text.trimEnd()).append("\n\n")
        if (line.role == "tool_call" && !line.detail.isNullOrBlank()) {
            out.append("```json\n").append(line.detail).append("\n```\n\n")
        }
        if (!line.result.isNullOrBlank()) {
            out.append("**Result").append(if (line.resultIsError) " (error)" else "").append("**\n\n")
            out.append(line.result.trimEnd()).append("\n\n")
        }
        out.append("---\n\n")
    }
    return out.toString().trimEnd() + "\n"
}

/** Machine-readable export for backups and tooling. */
fun chatExportJson(session: SessionRow, lines: List<ChatLine>, exportedAtMs: Long): String {
    val root = buildJsonObject {
        put("schema", "dsh-chat-export-v1")
        put("exportedAt", exportedAtMs)
        putJsonObject("session") {
            put("id", session.id)
            put("title", session.title)
            session.cwd?.let { put("cwd", it) }
        }
        putJsonArray("messages") {
            lines.sortedBy { it.seq }.forEach { line ->
                addJsonObject {
                    put("seq", line.seq)
                    put("role", line.role)
                    line.timeMs?.let { put("timeMs", it) }
                    if (line.text.isNotBlank()) put("text", line.text)
                    line.detail?.let { put("detail", it) }
                    line.result?.let { put("result", it) }
                    if (line.resultIsError) put("resultIsError", true)
                    line.callId?.let { put("callId", it) }
                    if (line.images.isNotEmpty()) {
                        putJsonArray("images") {
                            line.images.forEach { image ->
                                addJsonObject {
                                    put("attachmentId", image.attachmentId)
                                    image.name?.let { put("name", it) }
                                    put("mediaType", image.mediaType)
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
            }
        }
    }
    return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), root)
}
