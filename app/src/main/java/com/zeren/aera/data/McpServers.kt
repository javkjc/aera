package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class McpServerStatus(
    val id: String,
    val name: String,
    val state: String,
    val transport: String?,
    val toolCount: Int?,
    val error: String?,
    val lastCheckedAt: String?,
    val restartable: Boolean = true,
) {
    val isHealthy: Boolean
        get() = state.lowercase() in setOf("connected", "ready", "running", "active", "ok", "healthy")
}

data class McpProbeResult(
    val ok: Boolean,
    val state: String?,
    val latencyMs: Long?,
    val toolCount: Int?,
    val message: String?,
)

data class McpRestartResult(
    val ok: Boolean,
    val state: String?,
    val message: String?,
)

private fun str(obj: JsonObject, vararg keys: String): String? =
    keys.firstNotNullOfOrNull { key ->
        (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

private fun errorText(obj: JsonObject): String? {
    val raw = obj["error"] ?: obj["diagnostic"] ?: obj["lastError"]
    return when (raw) {
        is JsonPrimitive -> raw.contentOrNull?.takeIf { it.isNotBlank() }
        is JsonObject -> str(raw, "diagnostic", "message", "code")
        else -> null
    }
}

private fun toolCountValue(obj: JsonObject): Int? {
    (obj["toolCount"] as? JsonPrimitive)?.intOrNull?.let { return it }
    (obj["toolsCount"] as? JsonPrimitive)?.intOrNull?.let { return it }
    (obj["tools"] as? JsonArray)?.let { return it.size }
    return null
}

private fun serverArray(value: JsonElement): JsonArray? = when (value) {
    is JsonArray -> value
    is JsonObject -> listOf("servers", "entries", "items", "rows")
        .firstNotNullOfOrNull { key -> value[key] as? JsonArray }
    else -> null
}

fun parseMcpServerList(value: JsonElement): List<McpServerStatus> =
    serverArray(value)?.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val name = str(obj, "name", "id", "serverId") ?: return@mapNotNull null
        val status = obj["status"] as? JsonObject ?: obj
        val state = str(status, "state", "status", "phase") ?: "unknown"
        val transport = str(status, "transport", "kind", "type") ?: str(obj, "transport", "kind", "type")
        val restartable = (obj["restartable"] as? JsonPrimitive)?.booleanOrNull
            ?: (obj["configured"] as? JsonPrimitive)?.booleanOrNull
            ?: true
        McpServerStatus(
            id = name,
            name = name,
            state = state,
            transport = transport,
            toolCount = toolCountValue(status) ?: toolCountValue(obj),
            error = errorText(status) ?: errorText(obj),
            lastCheckedAt = str(status, "lastCheckedAt", "checkedAt", "updatedAt")
                ?: str(obj, "lastCheckedAt", "checkedAt", "updatedAt"),
            restartable = restartable,
        )
    } ?: emptyList()

fun parseMcpProbeResult(value: JsonElement): McpProbeResult {
    val root = value as? JsonObject ?: JsonObject(emptyMap())
    val state = str(root, "state", "status", "phase")
    val explicitOk = (root["ok"] as? JsonPrimitive)?.booleanOrNull
        ?: (root["healthy"] as? JsonPrimitive)?.booleanOrNull
    val err = errorText(root)
    val ok = explicitOk ?: (err == null && (state == null || state.lowercase() !in setOf("error", "failed", "unhealthy", "disconnected")))
    return McpProbeResult(
        ok = ok,
        state = state ?: if (ok) "connected" else "failed",
        latencyMs = (root["latencyMs"] as? JsonPrimitive)?.longOrNull
            ?: (root["durationMs"] as? JsonPrimitive)?.longOrNull,
        toolCount = (root["toolNames"] as? JsonArray)?.size ?: toolCountValue(root),
        message = err ?: str(root, "message", "summary"),
    )
}

fun parseMcpRestartResult(value: JsonElement): McpRestartResult {
    val root = value as? JsonObject ?: JsonObject(emptyMap())
    val state = str(root, "state", "status", "phase")
    val explicitOk = (root["ok"] as? JsonPrimitive)?.booleanOrNull
        ?: (root["restarted"] as? JsonPrimitive)?.booleanOrNull
        ?: (root["changed"] as? JsonPrimitive)?.booleanOrNull
    val err = errorText(root)
    return McpRestartResult(
        ok = explicitOk ?: (err == null),
        state = state,
        message = err ?: str(root, "message", "summary"),
    )
}

fun mcpStateLabel(state: String): String = when (state.lowercase()) {
    "connected", "ready", "active" -> "Connected"
    "running" -> "Running"
    "healthy", "ok" -> "Healthy"
    "connecting", "starting", "restarting" -> "Connecting"
    "reconnecting" -> "Reconnecting"
    "waiting-credentials" -> "Waiting for credentials"
    "waiting-authorization" -> "Waiting for authorization"
    "disconnected", "stopped" -> "Disconnected"
    "closed" -> "Closed"
    "disabled" -> "Disabled"
    "error", "failed", "unhealthy" -> "Error"
    else -> state.replaceFirstChar { it.uppercase() }.ifBlank { "Unknown" }
}
