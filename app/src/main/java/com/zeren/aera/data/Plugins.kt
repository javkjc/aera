package com.zeren.aera.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class PluginModule(
    val id: String,
    val moduleName: String,
    val title: String?,
    val description: String?,
    val enabled: Boolean,
    val phase: String?,
    val diagnostic: String?,
    val readOnlyReason: String?,
)

data class PluginChangeResult(
    val changed: Boolean,
    val application: String,
    val message: String?,
)

private fun localizedText(element: JsonElement?): String? = when (element) {
    is JsonPrimitive -> element.contentOrNull
    is JsonObject -> element["en"]?.jsonPrimitive?.contentOrNull
        ?: element.values.firstOrNull()?.jsonPrimitive?.contentOrNull
    else -> null
}

fun parsePluginList(value: JsonElement): List<PluginModule> =
    (value as? kotlinx.serialization.json.JsonArray)?.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = obj["entryId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val meta = obj["meta"] as? JsonObject
        PluginModule(
            id = id,
            moduleName = obj["moduleName"]?.jsonPrimitive?.contentOrNull ?: id,
            title = localizedText(meta?.get("title")),
            description = localizedText(meta?.get("description")),
            enabled = obj["enabled"]?.jsonPrimitive?.booleanOrNull == true,
            phase = obj["fiberPhase"]?.jsonPrimitive?.contentOrNull,
            diagnostic = obj["diagnostic"]?.jsonPrimitive?.contentOrNull,
            readOnlyReason = obj["readOnlyReason"]?.jsonPrimitive?.contentOrNull,
        )
    } ?: emptyList()

fun parsePluginChangeResult(value: JsonElement): PluginChangeResult {
    val root = value as? JsonObject ?: JsonObject(emptyMap())
    val error = root["error"] as? JsonObject
    return PluginChangeResult(
        changed = root["changed"]?.jsonPrimitive?.booleanOrNull == true,
        application = root["application"]?.jsonPrimitive?.contentOrNull ?: "unknown",
        message = error?.get("diagnostic")?.jsonPrimitive?.contentOrNull
            ?: error?.get("code")?.jsonPrimitive?.contentOrNull,
    )
}
