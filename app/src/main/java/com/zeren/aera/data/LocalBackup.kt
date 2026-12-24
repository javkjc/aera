package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

const val LOCAL_BACKUP_SCHEMA = "dsh-mobile-backup-v1"

/** Settings and drafts only. The host launch token is deliberately never part of a backup. */
data class LocalBackup(
    val themeMode: String? = null,
    val voiceLocale: String? = null,
    val voiceAutoSend: Boolean? = null,
    val autoFollowIdleSeconds: Int? = null,
    val keepScreenOn: Boolean? = null,
    val completionHaptics: Boolean? = null,
    val pinnedSessionIds: Set<String>? = null,
    val updateManifestUrl: String? = null,
    val drafts: Map<String, String> = emptyMap(),
)

fun localBackupFromPreferences(prefs: AppPreferences): LocalBackup = LocalBackup(
    themeMode = prefs.themeMode,
    voiceLocale = prefs.voiceLocale,
    voiceAutoSend = prefs.voiceAutoSend,
    autoFollowIdleSeconds = prefs.autoFollowIdleSeconds,
    keepScreenOn = prefs.keepScreenOn,
    completionHaptics = prefs.completionHaptics,
    pinnedSessionIds = prefs.pinnedSessionIds,
    updateManifestUrl = prefs.updateManifestUrl,
    drafts = prefs.allDrafts(),
)

fun applyLocalBackup(backup: LocalBackup, prefs: AppPreferences) {
    backup.themeMode?.let { prefs.themeMode = it }
    backup.voiceLocale?.let { prefs.voiceLocale = it }
    backup.voiceAutoSend?.let { prefs.voiceAutoSend = it }
    backup.autoFollowIdleSeconds?.let { prefs.autoFollowIdleSeconds = it }
    backup.keepScreenOn?.let { prefs.keepScreenOn = it }
    backup.completionHaptics?.let { prefs.completionHaptics = it }
    backup.pinnedSessionIds?.let { prefs.pinnedSessionIds = it }
    backup.updateManifestUrl?.let { prefs.updateManifestUrl = it }
    backup.drafts.forEach { (sessionId, text) -> prefs.setDraft(sessionId, text) }
}

fun encodeLocalBackup(backup: LocalBackup, exportedAtMs: Long): String = buildJsonObject {
    put("schema", LOCAL_BACKUP_SCHEMA)
    put("exportedAt", exportedAtMs)
    putJsonObject("settings") {
        backup.themeMode?.let { put("themeMode", it) }
        backup.voiceLocale?.let { put("voiceLocale", it) }
        backup.voiceAutoSend?.let { put("voiceAutoSend", it) }
        backup.autoFollowIdleSeconds?.let { put("autoFollowIdleSeconds", it) }
        backup.keepScreenOn?.let { put("keepScreenOn", it) }
        backup.completionHaptics?.let { put("completionHaptics", it) }
        backup.pinnedSessionIds?.let { ids ->
            putJsonArray("pinnedSessionIds") { ids.sorted().forEach { add(it) } }
        }
        backup.updateManifestUrl?.let { put("updateManifestUrl", it) }
    }
    putJsonObject("drafts") { backup.drafts.forEach { (sessionId, text) -> put(sessionId, text) } }
}.toString()

fun decodeLocalBackup(raw: String): LocalBackup {
    val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull()
        ?: throw IllegalArgumentException("Not a valid DSH Mobile backup file")
    if (root["schema"]?.jsonPrimitive?.contentOrNull != LOCAL_BACKUP_SCHEMA) {
        throw IllegalArgumentException("Unsupported DSH Mobile backup version")
    }
    val settings = root["settings"] as? JsonObject ?: JsonObject(emptyMap())
    val drafts = root["drafts"] as? JsonObject
    return LocalBackup(
        themeMode = settings["themeMode"]?.jsonPrimitive?.contentOrNull,
        voiceLocale = settings["voiceLocale"]?.jsonPrimitive?.contentOrNull,
        voiceAutoSend = settings["voiceAutoSend"]?.jsonPrimitive?.booleanOrNull,
        autoFollowIdleSeconds = settings["autoFollowIdleSeconds"]?.jsonPrimitive?.contentOrNull?.toIntOrNull(),
        keepScreenOn = settings["keepScreenOn"]?.jsonPrimitive?.booleanOrNull,
        completionHaptics = settings["completionHaptics"]?.jsonPrimitive?.booleanOrNull,
        pinnedSessionIds = (settings["pinnedSessionIds"] as? JsonArray)?.mapNotNull {
            it.jsonPrimitive.contentOrNull
        }?.toSet(),
        updateManifestUrl = settings["updateManifestUrl"]?.jsonPrimitive?.contentOrNull,
        drafts = drafts?.mapNotNull { (sessionId, value) ->
            val text = value.jsonPrimitive.contentOrNull
            if (text.isNullOrBlank()) null else sessionId to text
        }?.toMap() ?: emptyMap(),
    )
}
