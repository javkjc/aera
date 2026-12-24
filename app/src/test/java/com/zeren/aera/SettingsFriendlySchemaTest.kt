package com.zeren.aera

import com.zeren.aera.data.SettingsNamespace
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFriendlySchemaTest {
    private val schema = Json.parseToJsonElement(
        """
        {
          "uid": 0,
          "refs": {
            "0": {"type": "object", "dict": {"enabled": 1, "mode": 2, "limit": 3, "nested": 4}},
            "1": {"type": "boolean", "meta": {"default": true}},
            "2": {"type": "union", "list": [5, 6]},
            "3": {"type": "number", "meta": {"min": 1, "max": 10, "step": 1, "default": 2}},
            "4": {"type": "object"},
            "5": {"type": "const", "value": "fast"},
            "6": {"type": "const", "value": "slow"}
          }
        }
        """.trimIndent(),
    ).jsonObject

    private val ns = SettingsNamespace("ui-chat", "{}", 3, "next-turn", schema)

    @Test
    fun parsesTopLevelSchemaIntoFriendlyControls() {
        val fields = friendlySettingsFields(ns)
        assertEquals(listOf("enabled", "mode", "limit", "nested"), fields.map { it.key })
        assertEquals(FriendlyFieldKind.SWITCH, fields[0].kind)
        assertEquals("Turn this on or off. Default: true.", fields[0].summary)
        assertEquals(FriendlyFieldKind.ENUM, fields[1].kind)
        assertEquals(listOf("fast", "slow"), fields[1].choices.map { it.value })
        assertEquals("Choose one of: Fast, Slow.", fields[1].summary)
        assertEquals(FriendlyFieldKind.NUMBER, fields[2].kind)
        assertEquals("Whole number between 1 and 10. Default: 2.", fields[2].summary)
        assertEquals(FriendlyFieldKind.COMPLEX, fields[3].kind)
        assertEquals("Structured setting — edit with { } Raw JSON.", fields[3].summary)
    }

    @Test
    fun labelsAndNamespaceTitlesAreHumanReadable() {
        assertEquals("Base URL", humanizeSettingName("baseURL"))
        assertEquals("API Key", humanizeSettingName("apiKey"))
        assertEquals("Chat presentation", friendlyNamespaceTitle("ui-chat"))
        assertEquals("Enabled, Mode, Limit, Nested", settingsNamespacePreview(ns))
        assertTrue(settingsSearchText(ns).contains("Enabled"))
    }

    @Test
    fun schemaFieldDefaultsSurviveAndMissingSchemaIsSafe() {
        val fields = friendlySettingsFields(ns)
        assertNotNull(fields[0].defaultValue)
        assertTrue(friendlySettingsFields(SettingsNamespace("plain", "{}", 0, null)).isEmpty())
    }
}
