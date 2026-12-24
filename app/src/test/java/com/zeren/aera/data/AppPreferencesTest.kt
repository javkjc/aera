package com.zeren.aera.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPreferencesTest {
    @Test
    fun preferenceKeysAreUniqueNonBlankAndMatchLegacyNames() {
        assertEquals("dsh", AppPreferences.PREFS_NAME)
        assertEquals("dsh_drafts", AppPreferences.DRAFTS_PREFS_NAME)
        assertEquals(AppPreferences.ALL_PREF_KEYS.size, AppPreferences.ALL_PREF_KEYS.distinct().size)
        assertTrue(AppPreferences.ALL_PREF_KEYS.all { it.isNotBlank() })

        assertEquals("theme_mode", AppPreferences.KEY_THEME_MODE)
        assertEquals("voice_locale", AppPreferences.KEY_VOICE_LOCALE)
        assertEquals("voice_auto_send", AppPreferences.KEY_VOICE_AUTO_SEND)
        assertEquals("auto_follow_idle_seconds", AppPreferences.KEY_AUTO_FOLLOW_IDLE_SECONDS)
        assertEquals("keep_screen_on_while_running", AppPreferences.KEY_KEEP_SCREEN_ON)
        assertEquals("completion_haptics", AppPreferences.KEY_COMPLETION_HAPTICS)
        assertEquals("pinned_session_ids", AppPreferences.KEY_PINNED_SESSION_IDS)
        assertEquals("link", AppPreferences.KEY_LAUNCH_LINK)
        assertEquals("update_manifest_url", AppPreferences.KEY_UPDATE_MANIFEST_URL)
    }

    @Test
    fun normalizationHelpersHandleDefaultsAndInvalidInputs() {
        assertEquals("system", AppPreferences.normalizeThemeMode(null))
        assertEquals("system", AppPreferences.normalizeThemeMode(""))
        assertEquals("system", AppPreferences.normalizeThemeMode("unknown"))
        assertEquals("dark", AppPreferences.normalizeThemeMode("  DARK "))
        assertEquals("light", AppPreferences.normalizeThemeMode("Light"))

        assertEquals("", AppPreferences.normalizeVoiceLocale(null))
        assertEquals("", AppPreferences.normalizeVoiceLocale("   "))
        assertEquals("en-US", AppPreferences.normalizeVoiceLocale("  en-US \n"))

        assertEquals(30, AppPreferences.normalizeAutoFollowIdleSeconds(-1))
        assertEquals(30, AppPreferences.normalizeAutoFollowIdleSeconds(Int.MIN_VALUE))
        assertEquals(0, AppPreferences.normalizeAutoFollowIdleSeconds(0))
        assertEquals(60, AppPreferences.normalizeAutoFollowIdleSeconds(60))
        assertEquals(3600, AppPreferences.normalizeAutoFollowIdleSeconds(99999))

        assertEquals("", AppPreferences.normalizeUpdateManifestUrl(null))
        assertEquals(
            "https://example.com/latest.json",
            AppPreferences.normalizeUpdateManifestUrl("  https://example.com/latest.json  "),
        )
    }

    @Test
    fun draftKeyRejectsBlankAndTrimsValidSessionIds() {
        assertNull(AppPreferences.draftKey(""))
        assertNull(AppPreferences.draftKey("   \t\n"))
        assertEquals("sess-123", AppPreferences.draftKey("sess-123"))
        assertEquals("sess-123", AppPreferences.draftKey("  sess-123  "))
    }

    @Test
    fun repositoryReadsDefaultsAndPersistsTypedValues() {
        val mainStore = InMemorySharedPreferences()
        val draftStore = InMemorySharedPreferences()
        val prefs = AppPreferences(mainStore, draftStore)

        assertEquals("system", prefs.themeMode)
        assertEquals("", prefs.voiceLocale)
        assertFalse(prefs.voiceAutoSend)
        assertEquals(30, prefs.autoFollowIdleSeconds)
        assertTrue(prefs.keepScreenOn)
        assertTrue(prefs.completionHaptics)
        assertEquals(emptySet<String>(), prefs.pinnedSessionIds)
        assertEquals("", prefs.launchLink)
        assertEquals("", prefs.updateManifestUrl)

        prefs.themeMode = "DARK"
        assertEquals("dark", prefs.themeMode)
        prefs.themeMode = "bogus"
        assertEquals("system", prefs.themeMode)

        prefs.voiceLocale = "  zh-CN  "
        assertEquals("zh-CN", prefs.voiceLocale)

        prefs.voiceAutoSend = true
        assertTrue(prefs.voiceAutoSend)

        prefs.autoFollowIdleSeconds = 9999
        assertEquals(3600, prefs.autoFollowIdleSeconds)
        prefs.autoFollowIdleSeconds = -5
        assertEquals(30, prefs.autoFollowIdleSeconds)

        prefs.keepScreenOn = false
        assertFalse(prefs.keepScreenOn)

        prefs.completionHaptics = false
        assertFalse(prefs.completionHaptics)

        val pinned = mutableSetOf("s1", "s2")
        prefs.pinnedSessionIds = pinned
        pinned.add("s3")
        assertEquals(setOf("s1", "s2"), prefs.pinnedSessionIds)

        prefs.launchLink = "https://host/?token=abc"
        assertEquals("https://host/?token=abc", prefs.launchLink)
        prefs.clearLaunchLink()
        assertEquals("", prefs.launchLink)
        assertFalse(mainStore.contains(AppPreferences.KEY_LAUNCH_LINK))

        prefs.updateManifestUrl = "  https://host/latest.json "
        assertEquals("https://host/latest.json", prefs.updateManifestUrl)
    }

    @Test
    fun draftsAreStoredPerSessionAndRemovedWhenBlank() {
        val draftStore = InMemorySharedPreferences()
        val prefs = AppPreferences(InMemorySharedPreferences(), draftStore)

        assertEquals("", prefs.getDraft("s1"))
        assertEquals("", prefs.getDraft("   "))

        prefs.setDraft("   ", "ignored")
        assertTrue(draftStore.all.isEmpty())

        prefs.setDraft("s1", "hello world")
        prefs.setDraft("s2", "second draft")
        assertEquals("hello world", prefs.getDraft("s1"))
        assertEquals("second draft", prefs.getDraft("s2"))

        prefs.setDraft("s1", "   ")
        assertEquals("", prefs.getDraft("s1"))
        assertFalse(draftStore.contains("s1"))
        assertEquals("second draft", prefs.getDraft("s2"))

        prefs.clearDraft("s2")
        assertEquals("", prefs.getDraft("s2"))
        assertFalse(draftStore.contains("s2"))
    }

    @Test
    fun localBackupRoundTripsSafeSettingsAndDraftsWithoutToken() {
        val prefs = AppPreferences(InMemorySharedPreferences(), InMemorySharedPreferences()).apply {
            themeMode = "dark"
            voiceLocale = "en-US"
            voiceAutoSend = true
            autoFollowIdleSeconds = 12
            keepScreenOn = false
            completionHaptics = false
            pinnedSessionIds = setOf("s1")
            updateManifestUrl = "https://host/manifest.json"
            setDraft("s1", "draft one")
            launchLink = "https://host/?token=SECRET"
        }
        val backup = localBackupFromPreferences(prefs)
        val encoded = encodeLocalBackup(backup, 123L)
        assertFalse(encoded.contains("SECRET"))
        assertFalse(encoded.contains("launchLink"))

        val decoded = decodeLocalBackup(encoded)
        assertEquals(backup, decoded)
        val target = AppPreferences(InMemorySharedPreferences(), InMemorySharedPreferences()).apply {
            launchLink = "https://host/?token=keep"
        }
        applyLocalBackup(decoded, target)
        assertEquals("dark", target.themeMode)
        assertEquals("en-US", target.voiceLocale)
        assertEquals(12, target.autoFollowIdleSeconds)
        assertEquals("draft one", target.getDraft("s1"))
        assertEquals("https://host/?token=keep", target.launchLink)
        assertTrue(runCatching { decodeLocalBackup("{\"schema\":\"other\"}") }.isFailure)
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private val removals = linkedSetOf<String>()
            private var clearAll = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
                if (value == null) removals.add(key) else pending[key] = value
            }

            override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (values == null) removals.add(key) else pending[key] = values.toSet()
            }

            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply {
                pending[key] = value
            }

            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply {
                pending[key] = value
            }

            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply {
                pending[key] = value
            }

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply {
                pending[key] = value
            }

            override fun remove(key: String): SharedPreferences.Editor = apply {
                pending.remove(key)
                removals.add(key)
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
                pending.clear()
                removals.clear()
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                removals.forEach { data.remove(it) }
                pending.forEach { (k, v) -> data[k] = v }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
    }
}
