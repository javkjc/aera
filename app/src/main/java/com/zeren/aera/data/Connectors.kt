package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

data class ConnectorInfo(
    val id: String,
    val name: String,
    val description: String?,
    val state: String,
    val accountLabel: String?,
    val authUrl: String?,
    val error: String?,
    val badge: String? = null,
    val operationId: String? = null,
    val operationCancellable: Boolean = false,
    val startOperation: String? = null,
) {
    val isConnected: Boolean
        get() = state.lowercase() in setOf("connected", "authorized", "active", "ready", "ok")
}

data class MarketPluginItem(
    val id: String,
    val name: String,
    val description: String?,
    val version: String?,
    val installed: Boolean,
    val publisher: String?,
    val installSpec: String? = null,
)

private fun cStr(obj: JsonObject, vararg keys: String): String? =
    keys.firstNotNullOfOrNull { key ->
        (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

private fun cLocalized(element: JsonElement?): String? = when (element) {
    is JsonPrimitive -> element.contentOrNull?.takeIf { it.isNotBlank() }
    is JsonObject -> cStr(element, "en")
        ?: element.values.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
    else -> null
}

private fun cError(obj: JsonObject): String? {
    val raw = obj["error"] ?: obj["diagnostic"] ?: obj["lastError"] ?: obj["failure"]
    return when (raw) {
        is JsonPrimitive -> raw.contentOrNull?.takeIf { it.isNotBlank() }
        is JsonObject -> cLocalized(raw["text"])
            ?: cStr(raw, "diagnostic", "message", "code")
            ?: (raw["details"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.joinToString("; ")?.takeIf { it.isNotBlank() }
        else -> null
    }
}

private fun cArray(value: JsonElement, vararg keys: String): JsonArray? = when (value) {
    is JsonArray -> value
    is JsonObject -> keys.firstNotNullOfOrNull { key -> value[key] as? JsonArray }
    else -> null
}

fun parseConnectorList(value: JsonElement): List<ConnectorInfo> =
    cArray(value, "accounts", "connectors", "entries", "items", "rows")?.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = cStr(obj, "key", "id", "connectorId", "name") ?: return@mapNotNull null
        val copy = obj["copy"] as? JsonObject
        val display = obj["display"] as? JsonObject
        val operation = obj["operation"] as? JsonObject
        val buttons = display?.get("buttons") as? JsonArray
        val startCommand = buttons?.firstNotNullOfOrNull { button ->
            val buttonObj = button as? JsonObject ?: return@firstNotNullOfOrNull null
            val command = buttonObj["command"] as? JsonObject ?: return@firstNotNullOfOrNull null
            if (cStr(command, "kind") == "start") command else null
        } ?: (display?.get("connect") as? JsonObject)
        ConnectorInfo(
            id = id,
            name = cLocalized(copy?.get("title")) ?: cStr(obj, "name", "displayName", "title") ?: id,
            description = cLocalized(copy?.get("hint")) ?: cLocalized(display?.get("detail")),
            state = cStr(display ?: JsonObject(emptyMap()), "phase")
                ?: cStr(obj, "state", "status", "phase")
                ?: if ((obj["connected"] as? JsonPrimitive)?.booleanOrNull == true) "connected" else "disconnected",
            accountLabel = cLocalized(display?.get("status")),
            authUrl = cStr(operation ?: JsonObject(emptyMap()), "authorizationUrl", "authUrl", "url"),
            error = cError(display ?: JsonObject(emptyMap())) ?: cError(obj),
            badge = cLocalized(display?.get("badge")),
            operationId = cStr(operation ?: JsonObject(emptyMap()), "id"),
            operationCancellable = (operation?.get("cancellable") as? JsonPrimitive)?.booleanOrNull == true,
            startOperation = cStr(startCommand ?: JsonObject(emptyMap()), "operation"),
        )
    } ?: emptyList()

private fun marketInstallSpec(obj: JsonObject, defaultVersion: String?): String? {
    val versions = obj["versions"] as? JsonArray ?: return null
    val parsed = versions.mapNotNull { it as? JsonObject }
    val preferred = defaultVersion?.let { v -> parsed.firstOrNull { cStr(it, "version") == v } }
        ?: parsed.firstOrNull { entry ->
            val compatibility = entry["compatibility"] as? JsonObject
            (compatibility?.get("compatible") as? JsonPrimitive)?.booleanOrNull == true
        }
        ?: parsed.firstOrNull()
    return preferred?.get("install")?.jsonObject?.let { cStr(it, "spec") }
}

fun parseMarketPluginList(value: JsonElement): List<MarketPluginItem> =
    cArray(value, "entries", "plugins", "items", "results")?.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = cStr(obj, "name", "packageName", "id") ?: return@mapNotNull null
        val installation = obj["installation"] as? JsonObject
        val installationStatus = cStr(installation ?: JsonObject(emptyMap()), "status") ?: "not-installed"
        val installedVersion = cStr(installation ?: JsonObject(emptyMap()), "installedVersion")
        val defaultVersion = cStr(obj, "defaultVersion")
        val versions = obj["versions"] as? JsonArray
        val firstVersion = versions?.firstNotNullOfOrNull { child ->
            cStr(child as? JsonObject ?: return@firstNotNullOfOrNull null, "version")
        }
        MarketPluginItem(
            id = id,
            name = cLocalized(obj["title"]) ?: id,
            description = cLocalized(obj["description"]),
            version = defaultVersion ?: installedVersion ?: firstVersion,
            installed = installationStatus != "not-installed",
            publisher = cStr(obj, "author", "publisher", "owner"),
            installSpec = marketInstallSpec(obj, defaultVersion),
        )
    } ?: emptyList()

fun connectorStateLabel(state: String): String = when (state.lowercase()) {
    "connected", "authorized", "active", "ready", "ok" -> "Connected"
    "checking" -> "Checking"
    "pending", "authorizing", "connecting" -> "Connecting"
    "disconnected", "inactive", "not_connected" -> "Not connected"
    "unavailable" -> "Unavailable"
    "expired" -> "Expired"
    "error", "failed" -> "Error"
    else -> state.replaceFirstChar { it.uppercase() }.ifBlank { "Unknown" }
}
