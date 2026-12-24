package com.zeren.aera

import androidx.compose.ui.graphics.Color
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.SettingsNamespace
import com.zeren.aera.data.parseSessionProjectionValues
import com.zeren.aera.ui.DshLightPalette
import com.zeren.aera.ui.DshPalette
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishTest {
    @Test
    fun recentFoldersAreNewestFirstAndDistinct() {
        val sessions = listOf(
            SessionRow("a", "A", false, "C:\\work\\alpha", updatedAt = 10L),
            SessionRow("b", "B", false, "C:\\work\\beta", updatedAt = 20L),
            SessionRow("c", "C", false, "C:\\work\\alpha", updatedAt = 30L),
            SessionRow("d", "D", false, null, updatedAt = 50L),
        )
        assertEquals(listOf("C:\\work\\alpha", "C:\\work\\beta"), recentWorkspaceFolders(sessions))
        assertEquals("alpha", folderShortName("C:\\work\\alpha\\"))
        assertEquals("beta", folderShortName("/tmp/beta/"))
        assertEquals("Host default", folderShortName(""))
    }

    @Test
    fun defaultModelAndVoiceHelpersUseFriendlyValues() {
        val ns = SettingsNamespace(
            "agent-default-model",
            "{\"provider\":\"qwen-token-plan\",\"model\":\"deepseek-v4.1-flash-1214\",\"reasoningEffort\":\"high\"}",
            24,
            null,
        )
        val selected = parseDefaultModel(ns.value)
        assertNotNull(selected)
        assertEquals("qwen-token-plan", selected!!.provider)
        assertEquals("high", selected.effort)
        assertEquals(shortModelName(selected.model), defaultModelLabel(listOf(ns)))
        assertEquals("System default", voiceLocaleValue(""))
        assertEquals("en-US", voiceLocaleValue("en-US"))
    }

    @Test
    fun dshWebPaletteUsesDarkAndLightSemanticTokens() {
        assertEquals(Color(0xFF0D1117), DshPalette.Ink)
        assertEquals(Color(0xFF111620), DshPalette.Surface)
        assertEquals(Color(0xFF4D8DFF), DshPalette.Amber)
        assertEquals(Color(0xFFFFFFFF), DshPalette.OnAmber)
        assertEquals(Color(0xFF163326), DshPalette.SuccessContainer)
        assertEquals(Color(0xFFF8FAFC), DshLightPalette.Ink)
        assertEquals(Color(0xFF0F172A), DshLightPalette.Text)
        assertEquals(Color(0xFF0284C7), DshLightPalette.Tertiary)
        assertFalse(DshPalette.Ink == Color(0xFF08080B))
    }

    @Test
    fun projectionSnapshotCarriesTitleAndModelForNewChatSelfHeal() {
        val snapshot = parseSessionProjectionValues(
            buildJsonObject {
                put("title", JsonPrimitive("QA Ping Reply With Only"))
                put(
                    "modelSelection",
                    buildJsonObject {
                        put(
                            "next",
                            buildJsonObject {
                                put("provider", JsonPrimitive("qwen-token-plan"))
                                put("model", JsonPrimitive("deepseek-v4.1-flash-1214"))
                                put("reasoningEffort", JsonPrimitive("high"))
                            },
                        )
                    },
                )
            },
        )
        assertEquals("QA Ping Reply With Only", snapshot.title)
        assertEquals("deepseek-v4.1-flash-1214", snapshot.model)
        assertEquals("high", snapshot.reasoningEffort)
    }

    @Test
    fun crashReportRedactionRemovesTokensCookiesAndUserNames() {
        val raw = listOf(
            "Authorization: Bearer abc123",
            "api_key=super-secret",
            "open https://host/path?token=tok123&x=1",
            "C:\\Users\\alice\\project\\main.kt",
        ).joinToString("\n")
        val safe = AppDiagnostics.redact(raw)
        assertTrue(safe.contains("Authorization: [REDACTED]"))
        assertTrue(safe.contains("api_key=[REDACTED]"))
        assertTrue(safe.contains("https://host/path?[REDACTED]"))
        assertTrue(safe.contains("C:\\Users\\<redacted>\\project\\main.kt"))
        assertFalse(safe.contains("abc123"))
        assertFalse(safe.contains("super-secret"))
        assertFalse(safe.contains("alice"))
    }
}
