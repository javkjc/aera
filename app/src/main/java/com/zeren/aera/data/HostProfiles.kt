package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

data class HostProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val launchLink: String,
)

private val hostProfilesJson = Json { ignoreUnknownKeys = true; isLenient = true }

fun hostDisplayLabel(link: DshLink): String =
    if (link.pathPrefix.isBlank()) link.host else "${link.host}${link.pathPrefix}"

fun encodeHostProfiles(profiles: List<HostProfile>): String =
    buildJsonArray {
        profiles.forEach { profile ->
            addJsonObject {
                put("id", profile.id)
                put("name", profile.name)
                put("baseUrl", profile.baseUrl)
                put("launchLink", profile.launchLink)
            }
        }
    }.toString()

fun decodeHostProfiles(raw: String?): List<HostProfile> {
    if (raw.isNullOrBlank()) return emptyList()
    val arr = runCatching { hostProfilesJson.parseToJsonElement(raw) as? JsonArray }.getOrNull()
        ?: return emptyList()
    return arr.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: id
        val baseUrl = (obj["baseUrl"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val rawLaunchLink = (obj["launchLink"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (rawLaunchLink.isBlank()) return@mapNotNull null
        HostProfile(
            id = id,
            name = name,
            baseUrl = baseUrl,
            launchLink = rawLaunchLink,
        )
    }
}

fun upsertHostProfile(
    existing: List<HostProfile>,
    link: DshLink,
    launchLinkText: String,
    preferredName: String? = null,
): List<HostProfile> {
    val trimmedLink = launchLinkText.trim()
    if (trimmedLink.isEmpty()) return existing
    val baseUrl = link.baseUrl
    val current = existing.firstOrNull { it.baseUrl.equals(baseUrl, ignoreCase = true) }
    val label = preferredName?.trim()?.takeIf { it.isNotEmpty() }
        ?: current?.name
        ?: hostDisplayLabel(link)
    val id = current?.id ?: baseUrl.lowercase()
    val updated = HostProfile(
        id = id,
        name = label,
        baseUrl = baseUrl,
        launchLink = trimmedLink,
    )
    return listOf(updated) + existing.filterNot { it.id == id || it.baseUrl.equals(baseUrl, ignoreCase = true) }
}

fun removeHostProfile(existing: List<HostProfile>, id: String): List<HostProfile> =
    existing.filterNot { it.id == id }
