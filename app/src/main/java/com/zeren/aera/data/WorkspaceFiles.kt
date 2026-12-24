package com.zeren.aera.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class WorkspaceEntry(
    val name: String,
    val type: String,
    val size: Long? = null,
)

data class WorkspaceListing(
    val path: String,
    val entries: List<WorkspaceEntry>,
    val truncated: Boolean,
)

data class WorkspaceTextPage(
    val absolutePath: String,
    val text: String,
    val offset: Int,
    val lines: Int,
    val eof: Boolean,
)

data class WorkspaceBytesPage(
    val absolutePath: String,
    val data: ByteArray,
    val offset: Int,
    val eof: Boolean,
    val bytes: Long?,
)

data class WorkspaceSearchMatch(
    val path: String,
    val type: String,
)

data class WorkspaceSearchResult(
    val matches: List<WorkspaceSearchMatch>,
    val truncated: Boolean,
    val incomplete: Boolean,
)

fun parseWorkspaceListing(value: JsonElement): WorkspaceListing {
    val root = value.jsonObject
    val entries = root["entries"]?.jsonArray?.mapNotNull { element ->
        val entry = element as? JsonObject ?: return@mapNotNull null
        val name = entry["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        WorkspaceEntry(
            name = name,
            type = entry["type"]?.jsonPrimitive?.contentOrNull ?: "other",
            size = entry["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
        )
    } ?: emptyList()
    return WorkspaceListing(
        path = root["path"]?.jsonPrimitive?.contentOrNull ?: "",
        entries = entries,
        truncated = root["truncated"]?.jsonPrimitive?.booleanOrNull == true,
    )
}

fun parseWorkspaceTextPage(value: JsonElement): WorkspaceTextPage {
    val root = value.jsonObject
    return WorkspaceTextPage(
        absolutePath = root["absolutePath"]?.jsonPrimitive?.contentOrNull ?: "",
        text = root["text"]?.jsonPrimitive?.contentOrNull ?: "",
        offset = root["offset"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
        lines = root["lines"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
        eof = root["eof"]?.jsonPrimitive?.booleanOrNull == true,
    )
}

fun parseWorkspaceSearchResult(value: JsonElement): WorkspaceSearchResult {
    val root = value.jsonObject
    val matches = root["matches"]?.jsonArray?.mapNotNull { element ->
        val match = element as? JsonObject ?: return@mapNotNull null
        WorkspaceSearchMatch(
            path = match["path"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
            type = match["type"]?.jsonPrimitive?.contentOrNull ?: "other",
        )
    } ?: emptyList()
    return WorkspaceSearchResult(
        matches = matches,
        truncated = root["truncated"]?.jsonPrimitive?.booleanOrNull == true,
        incomplete = root["incomplete"]?.jsonPrimitive?.booleanOrNull == true,
    )
}

/** Join a host path without treating Windows backslashes as Android separators. */
fun workspaceChildPath(parent: String, child: String): String {
    if (parent.isBlank()) return child
    val trimmed = parent.trimEnd('/', '\\')
    val separator = if ('\\' in parent && '/' !in parent) "\\" else "/"
    return trimmed + separator + child
}

fun workspaceParentPath(path: String): String? {
    val trimmed = path.trimEnd('/', '\\')
    if (trimmed.isEmpty()) return null
    val slash = maxOf(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
    if (slash < 0) return null
    val parent = trimmed.substring(0, slash)
    return when {
        parent.isEmpty() -> if (path.startsWith("/")) "/" else null
        parent.endsWith(':') -> parent + "\\"
        else -> parent
    }
}
