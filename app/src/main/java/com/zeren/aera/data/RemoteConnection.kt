package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

data class RemotePairingRequest(
    val id: String,
    val code: String,
    val authority: String?,
    val sourceIp: String?,
    val expiresInMs: Long?,
)

data class RemoteConnectionInfo(
    val loginUrl: String?,
    val pairingRequests: List<RemotePairingRequest> = emptyList(),
)

private fun rcStr(obj: JsonObject, vararg keys: String): String? =
    keys.firstNotNullOfOrNull { key ->
        (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

fun parseRemoteLoginUrl(value: JsonElement): String? = when (value) {
    is JsonPrimitive -> value.contentOrNull?.takeIf { it.isNotBlank() }
    is JsonObject -> rcStr(value, "loginUrl", "url", "link")
    else -> null
}

fun parseRemotePairingRequests(value: JsonElement): List<RemotePairingRequest> {
    val array = when (value) {
        is JsonArray -> value
        is JsonObject -> value["requests"] as? JsonArray
        else -> null
    } ?: return emptyList()
    return array.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = rcStr(obj, "id") ?: return@mapNotNull null
        RemotePairingRequest(
            id = id,
            code = rcStr(obj, "code") ?: "",
            authority = rcStr(obj, "authority"),
            sourceIp = rcStr(obj, "sourceIp"),
            expiresInMs = (obj["expiresInMs"] as? JsonPrimitive)?.longOrNull,
        )
    }
}
