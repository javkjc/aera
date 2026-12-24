package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

data class DirectoryEntry(val name: String, val path: String, val hidden: Boolean = false)

data class DirectoryListing(
    val path: String,
    val home: String,
    val crumbs: List<DirectoryEntry>,
    val entries: List<DirectoryEntry>,
    val truncated: Boolean = false,
)

private fun directoryEntry(element: JsonElement?): DirectoryEntry? {
    val obj = element as? JsonObject ?: return null
    val path = (obj["path"] as? JsonPrimitive)?.contentOrNull ?: return null
    val name = (obj["name"] as? JsonPrimitive)?.contentOrNull ?: path.substringAfterLast('/').ifBlank { path }
    val hidden = (obj["hidden"] as? JsonPrimitive)?.booleanOrNull == true
    return DirectoryEntry(name, path, hidden)
}

fun parseDirectoryListing(value: JsonElement?): DirectoryListing? {
    val obj = value as? JsonObject ?: return null
    val path = (obj["path"] as? JsonPrimitive)?.contentOrNull ?: return null
    val home = (obj["home"] as? JsonPrimitive)?.contentOrNull ?: path
    val crumbs = (obj["crumbs"] as? JsonArray)?.mapNotNull(::directoryEntry) ?: emptyList()
    val entries = (obj["entries"] as? JsonArray)?.mapNotNull(::directoryEntry) ?: emptyList()
    return DirectoryListing(
        path = path,
        home = home,
        crumbs = crumbs,
        entries = entries,
        truncated = (obj["truncated"] as? JsonPrimitive)?.booleanOrNull == true,
    )
}

/** List one directory through the host's real in-app browser endpoint. Null path = host home. */
fun DshClient.directoryListing(path: String?): DirectoryListing {
    val value = rpc("directoryPicker/list", buildJsonObject {
        if (!path.isNullOrBlank()) put("path", path)
    })
    return parseDirectoryListing(value) ?: throw DshException("directoryPicker/list: malformed response")
}
