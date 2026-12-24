package com.zeren.aera

import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.ENCRYPTED_VALUE_PREFIX
import com.zeren.aera.data.SecretCipher
import com.zeren.aera.data.isPublicCleartextHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import android.content.SharedPreferences

class PlatformHardeningTest {
    private class FakeCipher : SecretCipher {
        override fun encrypt(plaintext: String): String =
            "${ENCRYPTED_VALUE_PREFIX}fake:${plaintext.reversed()}"

        override fun decrypt(stored: String): String? {
            if (!stored.startsWith("${ENCRYPTED_VALUE_PREFIX}fake:")) return null
            return stored.removePrefix("${ENCRYPTED_VALUE_PREFIX}fake:").reversed()
        }
    }

    private class MemoryPrefs : SharedPreferences {
        val data = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clear = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clear) data.clear()
                pending.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test
    fun launchLinkEncryptsAndMigratesLegacyPlaintext() {
        val main = MemoryPrefs()
        val drafts = MemoryPrefs()
        val prefs = AppPreferences(main, drafts, secretCipher = FakeCipher())

        prefs.launchLink = "http://100.64.0.5:8080/connect?token=secret"
        val rawStored = main.getString(AppPreferences.KEY_LAUNCH_LINK, null)!!
        assertTrue(rawStored.startsWith(ENCRYPTED_VALUE_PREFIX))
        assertFalse(rawStored.contains("secret"))
        assertEquals("http://100.64.0.5:8080/connect?token=secret", prefs.launchLink)

        // Legacy plaintext migration on read
        main.edit().putString(AppPreferences.KEY_LAUNCH_LINK, "https://host/legacy").apply()
        assertEquals("https://host/legacy", prefs.launchLink)
        assertTrue(main.getString(AppPreferences.KEY_LAUNCH_LINK, "")!!.startsWith(ENCRYPTED_VALUE_PREFIX))
    }

    @Test
    fun detectsPublicCleartextHttpOnly() {
        assertFalse(isPublicCleartextHttp("https://example.com"))
        assertFalse(isPublicCleartextHttp("http://localhost:3000"))
        assertFalse(isPublicCleartextHttp("http://127.0.0.1:8080"))
        assertFalse(isPublicCleartextHttp("http://10.0.2.2:8080"))
        assertFalse(isPublicCleartextHttp("http://192.168.1.25:8080"))
        assertFalse(isPublicCleartextHttp("http://100.90.12.34:8080"))
        assertFalse(isPublicCleartextHttp("http://172.16.0.10:8080"))
        assertFalse(isPublicCleartextHttp("http://mybox.tail1234.ts.net:8080"))
        assertFalse(isPublicCleartextHttp("http://devbox.local:8080"))

        assertTrue(isPublicCleartextHttp("http://example.com"))
        assertTrue(isPublicCleartextHttp("http://203.0.113.10:8080"))
        assertTrue(isPublicCleartextHttp("http://172.32.0.1:8080"))
        assertTrue(isPublicCleartextHttp("http://100.128.0.1:8080"))
    }

    @Test
    fun diagnosticsRedactHeadersAndOpenAiStyleKeys() {
        val raw = """
            CF-Access-Client-Secret: super-secret-cf-value
            x-api-key: another-secret-key-999
            Inline x-api-key: inline-key-123 and key=sk-projAbCdEfGhIjKlMnOpQr1234
        """.trimIndent()
        val redacted = AppDiagnostics.redact(raw)

        assertFalse(redacted.contains("super-secret-cf-value"))
        assertFalse(redacted.contains("another-secret-key-999"))
        assertFalse(redacted.contains("inline-key-123"))
        assertFalse(redacted.contains("sk-projAbCdEfGhIjKlMnOpQr1234"))
        assertTrue(redacted.contains("[REDACTED]"))
    }
}
