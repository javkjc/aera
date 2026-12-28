package com.zeren.aera.data

import android.content.Context
import android.content.SharedPreferences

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
        const val KEY_KEEP_CONNECTED_BG = "keep_connected_bg"

        val ALL_PREF_KEYS: List<String> = listOf(
            KEY_THEME_MODE,
            KEY_VOICE_LOCALE,
            KEY_VOICE_AUTO_SEND,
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
            KEY_KEEP_CONNECTED_BG,
        )

        const val DEFAULT_THEME_MODE = "system"
        const val DEFAULT_VOICE_LOCALE = ""
        const val DEFAULT_VOICE_AUTO_SEND = false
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
