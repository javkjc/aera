package com.zeren.aera.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class PersistedModelRestore(
    val provider: String,
    val model: String,
    val effort: String?,
)

/**
 * Typed repository for local app preferences (`"dsh"`) and per-session composer drafts (`"dsh_drafts"`).
 */
class AppPreferences(
    private val prefs: SharedPreferences,
    private val draftPrefs: SharedPreferences,
    private val secretCipher: SecretCipher? = null,
) {
    constructor(context: Context) : this(
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        draftPrefs = context.getSharedPreferences(DRAFTS_PREFS_NAME, Context.MODE_PRIVATE),
        secretCipher = AndroidKeystoreCipher,
    )

    var themeMode: String
        get() = normalizeThemeMode(prefs.getString(KEY_THEME_MODE, DEFAULT_THEME_MODE))
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, normalizeThemeMode(value)).apply()
        }

    var voiceLocale: String
        get() = normalizeVoiceLocale(prefs.getString(KEY_VOICE_LOCALE, DEFAULT_VOICE_LOCALE))
        set(value) {
            prefs.edit().putString(KEY_VOICE_LOCALE, normalizeVoiceLocale(value)).apply()
        }

    var voiceAutoSend: Boolean
        get() = prefs.getBoolean(KEY_VOICE_AUTO_SEND, DEFAULT_VOICE_AUTO_SEND)
        set(value) {
            prefs.edit().putBoolean(KEY_VOICE_AUTO_SEND, value).apply()
        }

    var voiceSpeechRate: Float
        get() = normalizeVoiceSpeechRate(prefs.getFloat(KEY_VOICE_SPEECH_RATE, DEFAULT_VOICE_SPEECH_RATE))
        set(value) {
            prefs.edit().putFloat(KEY_VOICE_SPEECH_RATE, normalizeVoiceSpeechRate(value)).apply()
        }

    var voicePitch: Float
        get() = normalizeVoicePitch(prefs.getFloat(KEY_VOICE_PITCH, DEFAULT_VOICE_PITCH))
        set(value) {
            prefs.edit().putFloat(KEY_VOICE_PITCH, normalizeVoicePitch(value)).apply()
        }

    var bargeInMode: String
        get() = normalizeBargeInMode(prefs.getString(KEY_BARGE_IN_MODE, DEFAULT_BARGE_IN_MODE))
        set(value) {
            prefs.edit().putString(KEY_BARGE_IN_MODE, normalizeBargeInMode(value)).apply()
        }

    var bargeInSensitivity: String
        get() = normalizeBargeInSensitivity(
            prefs.getString(KEY_BARGE_IN_SENSITIVITY, DEFAULT_BARGE_IN_SENSITIVITY),
        )
        set(value) {
            prefs.edit().putString(KEY_BARGE_IN_SENSITIVITY, normalizeBargeInSensitivity(value)).apply()
        }

    var loudspeakerBargeIn: Boolean
        get() = prefs.getBoolean(KEY_LOUDSPEAKER_BARGE_IN, DEFAULT_LOUDSPEAKER_BARGE_IN)
        set(value) {
            prefs.edit().putBoolean(KEY_LOUDSPEAKER_BARGE_IN, value).apply()
        }

    var gatekeeperMode: String
        get() = normalizeGatekeeperMode(prefs.getString(KEY_GATEKEEPER_MODE, DEFAULT_GATEKEEPER_MODE))
        set(value) {
            prefs.edit().putString(KEY_GATEKEEPER_MODE, normalizeGatekeeperMode(value)).apply()
        }

    var computerViewRefreshPreset: String
        get() = normalizeComputerViewRefreshPreset(
            prefs.getString(KEY_CV_REFRESH_PRESET, DEFAULT_CV_REFRESH_PRESET),
        )
        set(value) {
            prefs.edit()
                .putString(KEY_CV_REFRESH_PRESET, normalizeComputerViewRefreshPreset(value))
                .apply()
        }

    var autoFollowIdleSeconds: Int
        get() = normalizeAutoFollowIdleSeconds(
            prefs.getInt(KEY_AUTO_FOLLOW_IDLE_SECONDS, DEFAULT_AUTO_FOLLOW_IDLE_SECONDS),
        )
        set(value) {
            prefs.edit()
                .putInt(KEY_AUTO_FOLLOW_IDLE_SECONDS, normalizeAutoFollowIdleSeconds(value))
                .apply()
        }

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, DEFAULT_KEEP_SCREEN_ON)
        set(value) {
            prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()
        }

    var completionHaptics: Boolean
        get() = prefs.getBoolean(KEY_COMPLETION_HAPTICS, DEFAULT_COMPLETION_HAPTICS)
        set(value) {
            prefs.edit().putBoolean(KEY_COMPLETION_HAPTICS, value).apply()
        }

    var notifyTurnCompleted: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_TURN_COMPLETED, DEFAULT_NOTIFY_TURN_COMPLETED)
        set(value) {
            prefs.edit().putBoolean(KEY_NOTIFY_TURN_COMPLETED, value).apply()
        }

    var notifyNeedsInput: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_NEEDS_INPUT, DEFAULT_NOTIFY_NEEDS_INPUT)
        set(value) {
            prefs.edit().putBoolean(KEY_NOTIFY_NEEDS_INPUT, value).apply()
        }

    var pinnedSessionIds: Set<String>
        get() = prefs.getStringSet(KEY_PINNED_SESSION_IDS, emptySet())?.toSet() ?: emptySet()
        set(value) {
            prefs.edit().putStringSet(KEY_PINNED_SESSION_IDS, value.toSet()).apply()
        }

    var launchLink: String
        get() {
            val raw = prefs.getString(KEY_LAUNCH_LINK, DEFAULT_LAUNCH_LINK).orEmpty()
            if (raw.isEmpty()) return ""
            val cipher = secretCipher ?: return raw
            return if (raw.startsWith(ENCRYPTED_VALUE_PREFIX)) {
                cipher.decrypt(raw).orEmpty()
            } else {
                // Transparently migrate legacy plaintext launch links into Keystore-encrypted storage.
                runCatching { cipher.encrypt(raw) }.getOrNull()?.let { encrypted ->
                    prefs.edit().putString(KEY_LAUNCH_LINK, encrypted).apply()
                }
                raw
            }
        }
        set(value) {
            if (value.isEmpty()) {
                prefs.edit().remove(KEY_LAUNCH_LINK).apply()
            } else {
                val stored = secretCipher?.let { cipher ->
                    runCatching { cipher.encrypt(value) }.getOrNull()
                } ?: value
                prefs.edit().putString(KEY_LAUNCH_LINK, stored).apply()
            }
        }

    fun clearLaunchLink() {
        prefs.edit().remove(KEY_LAUNCH_LINK).apply()
    }

    var hostProfiles: List<HostProfile>
        get() {
            val raw = prefs.getString(KEY_HOST_PROFILES, "").orEmpty()
            if (raw.isEmpty()) return emptyList()
            val decodedJson = secretCipher?.let { cipher ->
                if (raw.startsWith(ENCRYPTED_VALUE_PREFIX)) cipher.decrypt(raw).orEmpty() else raw
            } ?: raw
            return decodeHostProfiles(decodedJson)
        }
        set(value) {
            if (value.isEmpty()) {
                prefs.edit().remove(KEY_HOST_PROFILES).apply()
            } else {
                val encoded = encodeHostProfiles(value)
                val stored = secretCipher?.let { cipher ->
                    runCatching { cipher.encrypt(encoded) }.getOrNull()
                } ?: encoded
                prefs.edit().putString(KEY_HOST_PROFILES, stored).apply()
            }
        }

    fun saveHostProfile(link: DshLink, launchLinkText: String, preferredName: String? = null) {
        hostProfiles = upsertHostProfile(hostProfiles, link, launchLinkText, preferredName)
    }

    fun removeHostProfile(id: String) {
        hostProfiles = removeHostProfile(hostProfiles, id)
    }

    var updateManifestUrl: String
        get() = normalizeUpdateManifestUrl(
            prefs.getString(KEY_UPDATE_MANIFEST_URL, DEFAULT_UPDATE_MANIFEST_URL),
        )
        set(value) {
            prefs.edit().putString(KEY_UPDATE_MANIFEST_URL, normalizeUpdateManifestUrl(value)).apply()
        }

    var screenPrivacyLock: Boolean
        get() = prefs.getBoolean(KEY_SCREEN_PRIVACY_LOCK, DEFAULT_SCREEN_PRIVACY_LOCK)
        set(value) {
            prefs.edit().putBoolean(KEY_SCREEN_PRIVACY_LOCK, value).apply()
        }

    var keepConnectedInBackground: Boolean
        get() = prefs.getBoolean(KEY_KEEP_CONNECTED_BG, DEFAULT_KEEP_CONNECTED_BG)
        set(value) {
            prefs.edit().putBoolean(KEY_KEEP_CONNECTED_BG, value).apply()
        }

    var imageModelProvider: String
        get() = prefs.getString(KEY_IMAGE_MODEL_PROVIDER, "").orEmpty().trim()
        set(value) {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                prefs.edit().remove(KEY_IMAGE_MODEL_PROVIDER).apply()
            } else {
                prefs.edit().putString(KEY_IMAGE_MODEL_PROVIDER, trimmed).apply()
            }
        }

    var imageModelId: String
        get() = prefs.getString(KEY_IMAGE_MODEL_ID, "").orEmpty().trim()
        set(value) {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                prefs.edit().remove(KEY_IMAGE_MODEL_ID).apply()
            } else {
                prefs.edit().putString(KEY_IMAGE_MODEL_ID, trimmed).apply()
            }
        }

    var imageModelName: String
        get() = prefs.getString(KEY_IMAGE_MODEL_NAME, "").orEmpty().trim()
        set(value) {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) {
                prefs.edit().remove(KEY_IMAGE_MODEL_NAME).apply()
            } else {
                prefs.edit().putString(KEY_IMAGE_MODEL_NAME, trimmed).apply()
            }
        }

    fun clearImageModel() {
        prefs.edit()
            .remove(KEY_IMAGE_MODEL_PROVIDER)
            .remove(KEY_IMAGE_MODEL_ID)
            .remove(KEY_IMAGE_MODEL_NAME)
            .apply()
    }

    fun hasImageModel(): Boolean = imageModelProvider.isNotBlank() && imageModelId.isNotBlank()

    fun savePendingImageModelRestore(
        sessionId: String,
        provider: String,
        model: String,
        effort: String?,
    ) {
        val id = draftKey(sessionId) ?: return
        val trimmedProvider = provider.trim()
        val trimmedModel = model.trim()
        if (trimmedProvider.isEmpty() || trimmedModel.isEmpty()) return
        val payload = buildJsonObject {
            put("provider", trimmedProvider)
            put("model", trimmedModel)
            effort?.trim()?.takeIf { it.isNotEmpty() }?.let { put("effort", it) }
        }.toString()
        prefs.edit().putString("$KEY_PENDING_IMG_RESTORE_PREFIX$id", payload).apply()
    }

    fun getPendingImageModelRestore(sessionId: String): PersistedModelRestore? {
        val id = draftKey(sessionId) ?: return null
        val raw = prefs.getString("$KEY_PENDING_IMG_RESTORE_PREFIX$id", "").orEmpty().trim()
        if (raw.isEmpty()) return null
        val obj = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val provider = obj["provider"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val model = obj["model"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (provider.isEmpty() || model.isEmpty()) return null
        val effort = obj["effort"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        return PersistedModelRestore(provider = provider, model = model, effort = effort)
    }

    fun clearPendingImageModelRestore(sessionId: String) {
        val id = draftKey(sessionId) ?: return
        prefs.edit().remove("$KEY_PENDING_IMG_RESTORE_PREFIX$id").apply()
    }

    fun getDraft(sessionId: String): String {
        val key = draftKey(sessionId) ?: return ""
        return draftPrefs.getString(key, "").orEmpty()
    }

    fun setDraft(sessionId: String, text: String) {
        val key = draftKey(sessionId) ?: return
        if (text.isBlank()) {
            draftPrefs.edit().remove(key).apply()
        } else {
            draftPrefs.edit().putString(key, text).apply()
        }
    }

    fun clearDraft(sessionId: String) {
        val key = draftKey(sessionId) ?: return
        draftPrefs.edit().remove(key).apply()
    }

    /** All non-blank per-session drafts, for local backup/export. */
    fun allDrafts(): Map<String, String> = draftPrefs.all.mapNotNull { (key, value) ->
        if (value is String && value.isNotBlank()) key to value else null
    }.toMap()

    companion object {
        const val PREFS_NAME = "dsh"
        const val DRAFTS_PREFS_NAME = "dsh_drafts"

        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_VOICE_LOCALE = "voice_locale"
        const val KEY_VOICE_AUTO_SEND = "voice_auto_send"
        const val KEY_VOICE_SPEECH_RATE = "voice_speech_rate"
        const val KEY_VOICE_PITCH = "voice_pitch"
        const val KEY_BARGE_IN_MODE = "barge_in_mode"
        const val KEY_LOUDSPEAKER_BARGE_IN = "loudspeaker_barge_in"
        const val KEY_GATEKEEPER_MODE = "gatekeeper_mode"
        const val KEY_AUTO_FOLLOW_IDLE_SECONDS = "auto_follow_idle_seconds"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on_while_running"
        const val KEY_COMPLETION_HAPTICS = "completion_haptics"
        const val KEY_NOTIFY_TURN_COMPLETED = "notify_turn_completed"
        const val KEY_NOTIFY_NEEDS_INPUT = "notify_needs_input"
        const val KEY_PINNED_SESSION_IDS = "pinned_session_ids"
        const val KEY_LAUNCH_LINK = "link"
        const val KEY_HOST_PROFILES = "host_profiles"
        const val KEY_UPDATE_MANIFEST_URL = "update_manifest_url"
        const val KEY_SCREEN_PRIVACY_LOCK = "screen_privacy_lock"
        const val KEY_CV_REFRESH_PRESET = "cv_refresh_preset"
        const val KEY_BARGE_IN_SENSITIVITY = "barge_in_sensitivity"
        const val KEY_KEEP_CONNECTED_BG = "keep_connected_bg"
        const val KEY_IMAGE_MODEL_PROVIDER = "image_model_provider"
        const val KEY_IMAGE_MODEL_ID = "image_model_id"
        const val KEY_IMAGE_MODEL_NAME = "image_model_name"
        private const val KEY_PENDING_IMG_RESTORE_PREFIX = "pending_img_restore_"

        val ALL_PREF_KEYS: List<String> = listOf(
            KEY_THEME_MODE,
            KEY_VOICE_LOCALE,
            KEY_VOICE_AUTO_SEND,
            KEY_VOICE_SPEECH_RATE,
            KEY_VOICE_PITCH,
            KEY_BARGE_IN_MODE,
            KEY_LOUDSPEAKER_BARGE_IN,
            KEY_GATEKEEPER_MODE,
            KEY_AUTO_FOLLOW_IDLE_SECONDS,
            KEY_KEEP_SCREEN_ON,
            KEY_COMPLETION_HAPTICS,
            KEY_NOTIFY_TURN_COMPLETED,
            KEY_NOTIFY_NEEDS_INPUT,
            KEY_PINNED_SESSION_IDS,
            KEY_LAUNCH_LINK,
            KEY_HOST_PROFILES,
            KEY_UPDATE_MANIFEST_URL,
            KEY_SCREEN_PRIVACY_LOCK,
            KEY_CV_REFRESH_PRESET,
            KEY_BARGE_IN_SENSITIVITY,
            KEY_KEEP_CONNECTED_BG,
            KEY_IMAGE_MODEL_PROVIDER,
            KEY_IMAGE_MODEL_ID,
            KEY_IMAGE_MODEL_NAME,
        )

        const val DEFAULT_THEME_MODE = "system"
        const val DEFAULT_VOICE_LOCALE = ""
        const val DEFAULT_VOICE_AUTO_SEND = false
        const val DEFAULT_LOUDSPEAKER_BARGE_IN = true
        const val DEFAULT_AUTO_FOLLOW_IDLE_SECONDS = 30
        const val MAX_AUTO_FOLLOW_IDLE_SECONDS = 3600
        const val DEFAULT_KEEP_SCREEN_ON = true
        const val DEFAULT_COMPLETION_HAPTICS = true
        const val DEFAULT_NOTIFY_TURN_COMPLETED = true
        const val DEFAULT_NOTIFY_NEEDS_INPUT = true
        const val DEFAULT_LAUNCH_LINK = ""
        const val DEFAULT_UPDATE_MANIFEST_URL = ""
        const val DEFAULT_SCREEN_PRIVACY_LOCK = false
        const val DEFAULT_KEEP_CONNECTED_BG = true

        fun normalizeThemeMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
            "dark" -> "dark"
            "light" -> "light"
            else -> DEFAULT_THEME_MODE
        }

        fun normalizeVoiceLocale(raw: String?): String = raw?.trim().orEmpty()

        fun normalizeAutoFollowIdleSeconds(stored: Int): Int =
            if (stored < 0) DEFAULT_AUTO_FOLLOW_IDLE_SECONDS
            else stored.coerceAtMost(MAX_AUTO_FOLLOW_IDLE_SECONDS)

        fun normalizeUpdateManifestUrl(raw: String?): String = raw?.trim().orEmpty()

        fun draftKey(sessionId: String): String? = sessionId.trim().takeIf { it.isNotEmpty() }
    }
}
