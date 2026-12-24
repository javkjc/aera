package com.zeren.aera

import com.zeren.aera.data.parsePluginChangeResult
import com.zeren.aera.data.parsePluginList
import com.zeren.aera.data.parseAgentPresetDocument
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginsTest {
    @Test
    fun parsesPluginInventoryAndChangeResult() {
        val plugins = parsePluginList(Json.parseToJsonElement(
            """[{"entryId":"p1","moduleName":"dsh-example","meta":{"title":{"en":"Example plugin","zh":"示例"},"description":"Does things"},"enabled":true,"fiberPhase":"active","readOnlyReason":"management-required"}]""",
        ))
        assertEquals(1, plugins.size)
        assertEquals("p1", plugins[0].id)
        assertEquals("Example plugin", plugins[0].title)
        assertEquals("Does things", plugins[0].description)
        assertTrue(plugins[0].enabled)
        assertEquals("management-required", plugins[0].readOnlyReason)

        val applied = parsePluginChangeResult(Json.parseToJsonElement("""{"changed":true,"application":"applied"}"""))
        assertTrue(applied.changed)
        assertEquals("applied", applied.application)
        val restart = parsePluginChangeResult(Json.parseToJsonElement(
            """{"changed":true,"application":"restart-required","warnings":["restart host"],"error":{"code":"operation-error","diagnostic":"restart needed"}}""",
        ))
        assertEquals("restart-required", restart.application)
        assertEquals("restart needed", restart.message)
        val failed = parsePluginChangeResult(Json.parseToJsonElement("""{"changed":false,"application":"failed"}"""))
        assertFalse(failed.changed)
        assertEquals("failed", failed.application)
    }

    @Test
    fun parsesAgentPresetDocument() {
        val document = parseAgentPresetDocument(Json.parseToJsonElement(
            """{"agentPreset":"planner","name":"Planner","description":"Plans work","content":"# Prompt\nDo it"}""",
        ))
        assertEquals("planner", document.agentPreset)
        assertEquals("Planner", document.name)
        assertEquals("Plans work", document.description)
        assertEquals("# Prompt\nDo it", document.content)
    }
}
