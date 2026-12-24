package com.zeren.aera.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class AgentPresetDocument(
    val agentPreset: String,
    val name: String?,
    val description: String?,
    val content: String,
)

fun parseAgentPresetDocument(value: JsonElement): AgentPresetDocument {
    val root = value as? JsonObject ?: JsonObject(emptyMap())
    return AgentPresetDocument(
        agentPreset = root["agentPreset"]?.jsonPrimitive?.contentOrNull ?: "",
        name = root["name"]?.jsonPrimitive?.contentOrNull,
        description = root["description"]?.jsonPrimitive?.contentOrNull,
        content = root["content"]?.jsonPrimitive?.contentOrNull ?: "",
    )
}
