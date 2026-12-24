package com.zeren.aera

import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsModelUiTest {
    private fun choice(
        provider: String = "provider",
        model: String = "model",
        name: String = "Model",
        efforts: List<String> = emptyList(),
        defaultEffort: String? = null,
    ) = ModelChoice(provider, provider, model, name, efforts, defaultEffort)

    @Test
    fun settingsSearchMatchesTitleValueAndKeywordsAcrossTerms() {
        assertTrue(settingsSearchMatches("Chat & Display", "Detailed", "work details transcript view", "transcript"))
        assertTrue(settingsSearchMatches("Chat & Display", "Detailed", "work details transcript view", "chat detailed"))
        assertTrue(settingsSearchMatches("Advanced", "36 namespaces", "raw json", "   "))
        assertFalse(settingsSearchMatches("Updates", "Installed v0.21.0", "manifest", "notifications"))
    }

    @Test
    fun providersArePrettifiedAndEquivalentGroupsMerge() {
        assertEquals("Qwen Token Plan", prettyProviderName("qwen-token-plan"))
        assertEquals("DeepSeek API", prettyProviderName("DeepSeek API"))
        assertEquals("DeepSeek Official", prettyProviderName("deepseek-official"))
        val groups = listOf(
            ModelGroup("qwen-a", "qwen-token-plan", listOf(choice(provider = "qwen-a", model = "a"))),
            ModelGroup("qwen-b", "qwen-token-plan", listOf(choice(provider = "qwen-b", model = "b"))),
            ModelGroup("deepseek-official", "DeepSeek API", listOf(choice(provider = "deepseek-official", model = "c"))),
        )
        val grouped = groupedModelChoices(groups)
        assertEquals(listOf("Qwen Token Plan", "DeepSeek API"), grouped.map { it.name })
        assertEquals(2, grouped.first().models.size)
    }

    @Test
    fun modelRowEffortUsesDefaultThenLastSupportedThenFirst() {
        val defaulted = choice(efforts = listOf("low", "high", "max"), defaultEffort = "high")
        assertEquals("high", modelRowEffort(defaulted, "low"))
        val noDefault = choice(efforts = listOf("low", "high", "max"))
        assertEquals("high", modelRowEffort(noDefault, "high"))
        assertEquals("low", modelRowEffort(noDefault, "off"))
        assertNull(modelRowEffort(choice(), "high"))
    }

    @Test
    fun effortLabelsAreReadable() {
        assertEquals(listOf("Off", "Low", "High", "Max"), listOf("off", "low", "high", "max").map(::effortDisplayName))
        assertEquals("Extra high", effortDisplayName("xhigh"))
    }
}
