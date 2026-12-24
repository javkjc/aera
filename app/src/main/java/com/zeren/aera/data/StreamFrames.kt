package com.zeren.aera.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private fun frameType(frame: JsonObject): String? =
    frame["type"]?.jsonPrimitive?.contentOrNull

/** A stream item frame carries the endpoint's value; end frames do not. */
fun muxItemValue(frame: JsonObject): JsonElement? =
    if (frameType(frame) == "item") frame["value"] else null

/** Extract a readable message from a mux error frame. */
fun muxErrorMessage(frame: JsonObject): String? {
    if (frameType(frame) != "error") return null
    val raw = frame["error"] ?: frame["message"] ?: frame["diagnostic"]
    return when (raw) {
        is JsonPrimitive -> raw.contentOrNull?.takeIf { it.isNotBlank() }
        is JsonObject -> listOf("message", "diagnostic", "code")
            .firstNotNullOfOrNull { key -> (raw[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
        else -> raw?.toString()
    } ?: "Stream error"
}
