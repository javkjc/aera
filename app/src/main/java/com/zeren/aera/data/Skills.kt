package com.zeren.aera.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

data class SkillInfo(
    val id: String,
    val name: String,
    val description: String?,
    val whenToUse: String? = null,
    val path: String? = null,
    val modelInvocable: Boolean = true,
)

data class SkillDocument(
    val id: String,
    val name: String,
    val description: String?,
    val content: String,
    val truncated: Boolean = false,
)

private fun skStr(obj: JsonObject, vararg keys: String): String? =
    keys.firstNotNullOfOrNull { key ->
        (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }

fun parseSkillList(value: JsonElement): List<SkillInfo> {
    val root = value as? JsonObject
    val array = (root?.get("skills") as? JsonArray) ?: (value as? JsonArray) ?: return emptyList()
    return array.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val name = skStr(obj, "name", "id") ?: return@mapNotNull null
        SkillInfo(
            id = name,
            name = name,
            description = skStr(obj, "description"),
            whenToUse = skStr(obj, "whenToUse"),
            path = skStr(obj, "path"),
            modelInvocable = (obj["modelInvocable"] as? JsonPrimitive)?.booleanOrNull ?: true,
        )
    }
}

/** Read a skill's SKILL.md through the Session-scoped workspace file endpoint. */
fun readSkillDocument(client: DshClient, sessionId: String, skill: SkillInfo): SkillDocument {
    val path = skill.path ?: throw DshException("This skill has no filesystem path to read")
    val page = client.workspaceReadText(sessionId, path, offset = 1, limit = 5_000)
    return SkillDocument(
        id = skill.id,
        name = skill.name,
        description = skill.description,
        content = page.text,
        truncated = !page.eof,
    )
}
