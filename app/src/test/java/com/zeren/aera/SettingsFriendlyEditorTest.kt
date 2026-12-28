package com.zeren.aera

import com.zeren.aera.data.SettingsNamespace
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFriendlyEditorTest {
    @Test
    fun sensitiveSettingKeyDetectionMatchesSecretsAndSkipsNormalFields() {
        assertTrue(isSensitiveSettingKey("apiKey"))
        assertTrue(isSensitiveSettingKey("api_key"))
        assertTrue(isSensitiveSettingKey("x-api-key"))
        assertTrue(isSensitiveSettingKey("authToken"))
        assertTrue(isSensitiveSettingKey("access_token"))
        assertTrue(isSensitiveSettingKey("secret"))
        assertTrue(isSensitiveSettingKey("clientSecret"))
        assertTrue(isSensitiveSettingKey("password"))
        assertTrue(isSensitiveSettingKey("authorization"))
        assertTrue(isSensitiveSettingKey("key"))

        assertFalse(isSensitiveSettingKey("baseUrl"))
        assertFalse(isSensitiveSettingKey("model"))
        assertFalse(isSensitiveSettingKey("maxTokens"))
        assertFalse(isSensitiveSettingKey("contextWindow"))
        assertFalse(isSensitiveSettingKey("keyboardShortcut"))
    }

    @Test
    fun advancedSettingsCategoryMapsNamespacesIntoExpectedGroups() {
        assertEquals("Models & AI", advancedSettingsCategory("llm-pi-ai"))
        assertEquals("Models & AI", advancedSettingsCategory("llm-deepseek"))
        assertEquals("Models & AI", advancedSettingsCategory("agent-default-model"))
        assertEquals("Models & AI", advancedSettingsCategory("ui-settings-models"))
        assertEquals("Models & AI", advancedSettingsCategory("session-log-deepseek"))

        assertEquals("Agent & Tools", advancedSettingsCategory("agent-loop"))
        assertEquals("Agent & Tools", advancedSettingsCategory("mcp-manager"))
        assertEquals("Agent & Tools", advancedSettingsCategory("web-search-deepseek"))
        assertEquals("Agent & Tools", advancedSettingsCategory("pwsh-sandbox"))
        assertEquals("Agent & Tools", advancedSettingsCategory("action-cards"))
        assertEquals("Agent & Tools", advancedSettingsCategory("tool-defaults"))

        assertEquals("Interface & Theme", advancedSettingsCategory("ui-chat"))
        assertEquals("Interface & Theme", advancedSettingsCategory("ui-theme"))
        assertEquals("Interface & Theme", advancedSettingsCategory("locale"))

        assertEquals("Connection & System", advancedSettingsCategory("connection"))
        assertEquals("Connection & System", advancedSettingsCategory("app-cast"))
        assertEquals("Connection & System", advancedSettingsCategory("remote"))
        assertEquals("Connection & System", advancedSettingsCategory("auth"))
        assertEquals("Connection & System", advancedSettingsCategory("security"))
        assertEquals("Connection & System", advancedSettingsCategory("update"))

        assertEquals("Other", advancedSettingsCategory("shortcuts"))
        assertEquals("Other", advancedSettingsCategory("permission"))
        assertEquals("Other", advancedSettingsCategory("subagent"))
    }

    @Test
    fun numericPrimitiveParserPreservesIntegerAndDecimalTypes() {
        val whole = parseNumericJsonPrimitive("4096")!!
        assertFalse(whole.isString)
        assertEquals(4096L, whole.longOrNull)

        val decimal = parseNumericJsonPrimitive("0.75")!!
        assertFalse(decimal.isString)
        assertEquals(0.75, decimal.doubleOrNull ?: 0.0, 0.0001)

        assertNull(parseNumericJsonPrimitive(""))
        assertNull(parseNumericJsonPrimitive("abc"))
        assertNull(parseNumericJsonPrimitive("NaN"))
    }

    @Test
    fun emptySkeletonClonesObjectAndArrayShapesWithoutCopyingSecrets() {
        val template = Json.parseToJsonElement(
            """
            {
              "baseUrl": "https://api.example.com",
              "apiKey": "sk-secret",
              "enabled": true,
              "maxTokens": 4096,
              "models": [{"id": "m1"}]
            }
            """.trimIndent(),
        )
        val skeleton = emptySkeletonFrom(template).jsonObject
        assertEquals("", (skeleton["baseUrl"] as JsonPrimitive).content)
        assertEquals("", (skeleton["apiKey"] as JsonPrimitive).content)
        assertEquals(false, (skeleton["enabled"] as JsonPrimitive).booleanOrNull)
        assertEquals(0L, (skeleton["maxTokens"] as JsonPrimitive).longOrNull)
        assertEquals(JsonArray(emptyList()), skeleton["models"])
    }

    @Test
    fun structuredNamespaceDetectsComplexSchemaOrNestedJsonValues() {
        val schemaWithObject = Json.parseToJsonElement(
            """
            {
              "uid": 0,
              "refs": {
                "0": {"type": "object", "dict": {"providers": 1}},
                "1": {"type": "object"}
              }
            }
            """.trimIndent(),
        ).jsonObject
        val structuredNs = SettingsNamespace("llm-pi-ai", "{}", 1, null, schemaWithObject)
        assertTrue(isStructuredNamespace(structuredNs))

        val schemalessNestedNs = SettingsNamespace("custom", """{"nested":{"a":1}}""", 0, null, null)
        assertTrue(isStructuredNamespace(schemalessNestedNs))

        val flatNs = SettingsNamespace("ui-theme", """{"preference":"dark"}""", 0, null, null)
        assertFalse(isStructuredNamespace(flatNs))
    }
}
