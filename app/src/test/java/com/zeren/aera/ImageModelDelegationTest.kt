package com.zeren.aera

import android.content.SharedPreferences
import com.zeren.aera.data.AppPreferences
import com.zeren.aera.data.ApprovalRequest
import com.zeren.aera.data.ChatLine
import com.zeren.aera.data.CommandDescriptor
import com.zeren.aera.data.CommandOutcome
import com.zeren.aera.data.FileReferenceCandidate
import com.zeren.aera.data.HistoryPage
import com.zeren.aera.data.ModelChoice
import com.zeren.aera.data.ModelGroup
import com.zeren.aera.data.PermissionOption
import com.zeren.aera.data.PersistedModelRestore
import com.zeren.aera.data.PromptImage
import com.zeren.aera.data.QuestionRequest
import com.zeren.aera.data.QueueItem
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.SettingsSnapshot
import com.zeren.aera.data.UploadedFile
import com.zeren.aera.data.findConfiguredImageModel
import com.zeren.aera.data.isConfiguredImageModelStale
import com.zeren.aera.data.isImageGenerationRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageModelDelegationTest {

    @Test
    fun isImageGenerationRequestMatchesExplicitPromptsAndRejectsOrdinaryChat() {
        val positives = listOf(
            "generate an image of a sunset",
            "Generate Image of mountains",
            "draw a cat",
            "draw an astronaut riding a bike",
            "draw me a cozy cabin",
            "create a logo for Aera",
            "create an image of a neon city",
            "make an image of a coffee cup",
            "render an image of a glass cube",
            "generate a picture of a lighthouse",
            "create an illustration of a fox",
            "design a logo for our app",
            "make a mock image of the dashboard",
        )
        positives.forEach { prompt ->
            assertTrue("Expected image generation match for: $prompt", isImageGenerationRequest(prompt))
        }

        val negatives = listOf(
            "",
            "   ",
            "open Chrome",
            "close paint",
            "what is on my screen",
            "check this image",
            "describe this image",
            "describe this screenshot",
            "what's the weather",
            "sample of a question where there are three options",
            "withdraw a check from the bank",
        )
        negatives.forEach { prompt ->
            assertFalse("Expected non-match for: $prompt", isImageGenerationRequest(prompt))
        }
    }

    @Test
    fun findConfiguredImageModelMatchesProviderCaseInsensitivelyAndExactModel() {
        val chatModel = ModelChoice("deepseek", "DeepSeek", "deepseek-chat", "DeepSeek Chat", listOf("low", "high"), "low")
        val imageModel = ModelChoice("openai", "OpenAI", "gpt-image-1", "GPT Image 1", emptyList(), null)
        val altImageModel = ModelChoice("google", "Google", "imagen-3", "Imagen 3", emptyList(), null)
        val groups = listOf(
            ModelGroup("deepseek", "DeepSeek", listOf(chatModel)),
            ModelGroup("openai", "OpenAI", listOf(imageModel)),
            ModelGroup("google", "Google", listOf(altImageModel)),
        )

        assertEquals(imageModel, findConfiguredImageModel(groups, "openai", "gpt-image-1"))
        assertEquals(imageModel, findConfiguredImageModel(groups, "OpenAI", "gpt-image-1"))
        assertEquals(altImageModel, findConfiguredImageModel(groups, "", "imagen-3"))
        assertNull(findConfiguredImageModel(groups, "google", "gpt-image-1"))
        assertNull(findConfiguredImageModel(groups, "openai", "gpt-image-2"))
        assertNull(findConfiguredImageModel(groups, "openai", ""))
    }

    @Test
    fun staleImageModelDetectionWarnsOnlyWhenCatalogLoadedAndModelMissing() {
        val imageModel = ModelChoice("openai", "OpenAI", "gpt-image-1", "GPT Image 1", emptyList(), null)
        val groups = listOf(ModelGroup("openai", "OpenAI", listOf(imageModel)))

        assertFalse(isConfiguredImageModelStale(emptyList(), catalogLoaded = false, "openai", "gpt-image-1"))
        assertFalse(isConfiguredImageModelStale(groups, catalogLoaded = true, "", ""))
        assertFalse(isConfiguredImageModelStale(groups, catalogLoaded = true, "openai", "gpt-image-1"))
        assertTrue(isConfiguredImageModelStale(groups, catalogLoaded = true, "openai", "removed-model"))
        assertTrue(isConfiguredImageModelStale(emptyList(), catalogLoaded = true, "openai", "gpt-image-1"))
    }

    @Test
    fun appPreferencesPersistsAndClearsImageGenerationModelAndPendingRestore() {
        val main = TestSharedPreferences()
        val drafts = TestSharedPreferences()
        val prefs = AppPreferences(main, drafts)

        assertEquals("", prefs.imageModelProvider)
        assertEquals("", prefs.imageModelId)
        assertEquals("", prefs.imageModelName)
        assertFalse(prefs.hasImageModel())
        assertTrue(AppPreferences.KEY_IMAGE_MODEL_PROVIDER in AppPreferences.ALL_PREF_KEYS)
        assertTrue(AppPreferences.KEY_IMAGE_MODEL_ID in AppPreferences.ALL_PREF_KEYS)
        assertTrue(AppPreferences.KEY_IMAGE_MODEL_NAME in AppPreferences.ALL_PREF_KEYS)

        prefs.imageModelProvider = "openai"
        prefs.imageModelId = "gpt-image-1"
        prefs.imageModelName = "GPT Image 1"

        assertTrue(prefs.hasImageModel())
        assertEquals("openai", prefs.imageModelProvider)
        assertEquals("gpt-image-1", prefs.imageModelId)
        assertEquals("GPT Image 1", prefs.imageModelName)

        val reloaded = AppPreferences(main, drafts)
        assertTrue(reloaded.hasImageModel())
        assertEquals("openai", reloaded.imageModelProvider)
        assertEquals("gpt-image-1", reloaded.imageModelId)
        assertEquals("GPT Image 1", reloaded.imageModelName)

        reloaded.clearImageModel()
        assertFalse(reloaded.hasImageModel())
        assertEquals("", reloaded.imageModelProvider)
        assertEquals("", reloaded.imageModelId)
        assertEquals("", reloaded.imageModelName)

        // Crash-safe pending restore persistence
        assertNull(reloaded.getPendingImageModelRestore("sess-1"))
        reloaded.savePendingImageModelRestore("sess-1", "deepseek", "deepseek-reasoner", "high")
        val persisted = reloaded.getPendingImageModelRestore("sess-1")
        assertEquals(PersistedModelRestore("deepseek", "deepseek-reasoner", "high"), persisted)

        reloaded.savePendingImageModelRestore("sess-2", "openai", "gpt-4o", null)
        assertEquals(PersistedModelRestore("openai", "gpt-4o", null), reloaded.getPendingImageModelRestore("sess-2"))

        reloaded.clearPendingImageModelRestore("sess-1")
        assertNull(reloaded.getPendingImageModelRestore("sess-1"))
        assertEquals(PersistedModelRestore("openai", "gpt-4o", null), reloaded.getPendingImageModelRestore("sess-2"))
    }

    @Test
    fun chatControllerDelegatesToImageModelAndRestoresSavedChatModel() = runBlocking {
        val chatChoice = ModelChoice("deepseek", "DeepSeek", "deepseek-reasoner", "DeepSeek R1", listOf("low", "high"), "low")
        val imageChoice = ModelChoice("openai", "OpenAI", "gpt-image-1", "GPT Image 1", emptyList(), null)
        val gateway = DelegationFakeGateway(
            catalogGroups = listOf(
                ModelGroup("deepseek", "DeepSeek", listOf(chatChoice)),
                ModelGroup("openai", "OpenAI", listOf(imageChoice)),
            ),
        )
        val persistedRestores = mutableMapOf<String, PersistedModelRestore>()
        val controller = ChatController(
            gateway = gateway,
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            ioDispatcher = Dispatchers.Unconfined,
            onSavePendingModelRestore = { sid, provider, model, effort ->
                persistedRestores[sid] = PersistedModelRestore(provider, model, effort)
            },
            onLoadPendingModelRestore = { sid -> persistedRestores[sid] },
            onClearPendingModelRestore = { sid -> persistedRestores.remove(sid) },
        )
        controller.modelName = "deepseek-reasoner"
        controller.modelProvider = "deepseek"
        controller.modelEffort = "high"

        // Non-image prompt does not fetch catalog or switch model
        assertFalse(controller.maybeDelegateToImageModel("open Chrome", "openai", "gpt-image-1"))
        assertTrue(gateway.selectModelCalls.isEmpty())
        assertTrue(persistedRestores.isEmpty())

        // Image prompt fetches catalog lazily, switches to image model, and persists restore
        assertTrue(controller.maybeDelegateToImageModel("generate an image of a sunset", "openai", "gpt-image-1"))
        assertEquals("gpt-image-1", controller.modelName)
        assertEquals("openai", controller.modelProvider)
        assertNull(controller.modelEffort)
        assertEquals(listOf("gpt-image-1" to null), gateway.selectModelCalls)
        assertEquals(PersistedModelRestore("deepseek", "deepseek-reasoner", "high"), persistedRestores["s1"])

        // Calling again when already on image model is a no-op
        assertFalse(controller.maybeDelegateToImageModel("draw a cat", "openai", "gpt-image-1"))
        assertEquals(1, gateway.selectModelCalls.size)

        // Restoring after turn restores model, effort, and clears persisted entry
        controller.restoreModelAfterDelegationIfNeeded()
        coroutineContext.job.children.toList().forEach { it.join() }
        assertEquals("deepseek-reasoner", controller.modelName)
        assertEquals("deepseek", controller.modelProvider)
        assertEquals("high", controller.modelEffort)
        assertEquals(listOf("gpt-image-1" to null, "deepseek-reasoner" to "high"), gateway.selectModelCalls)
        assertNull(persistedRestores["s1"])

        // Second restore call is a no-op
        controller.restoreModelAfterDelegationIfNeeded()
        coroutineContext.job.children.toList().forEach { it.join() }
        assertEquals(2, gateway.selectModelCalls.size)
    }

    @Test
    fun crashRecoveryRestoresSavedModelAndClearsPersistedState() = runBlocking {
        val chatChoice = ModelChoice("deepseek", "DeepSeek", "deepseek-reasoner", "DeepSeek R1", listOf("low", "high"), "low")
        val imageChoice = ModelChoice("openai", "OpenAI", "gpt-image-1", "GPT Image 1", emptyList(), null)
        val gateway = DelegationFakeGateway(
            catalogGroups = listOf(
                ModelGroup("deepseek", "DeepSeek", listOf(chatChoice)),
                ModelGroup("openai", "OpenAI", listOf(imageChoice)),
            ),
        )
        val prefs = AppPreferences(TestSharedPreferences(), TestSharedPreferences())
        prefs.savePendingImageModelRestore("s1", "deepseek", "deepseek-reasoner", "high")

        // Simulate fresh ChatController created after app restart / process death
        val recoveredController = ChatController(
            gateway = gateway,
            initialSession = SessionRow("s1", "Chat", false, "/work"),
            scope = this,
            ioDispatcher = Dispatchers.Unconfined,
            onSavePendingModelRestore = { sid, p, m, e -> prefs.savePendingImageModelRestore(sid, p, m, e) },
            onLoadPendingModelRestore = { sid -> prefs.getPendingImageModelRestore(sid) },
            onClearPendingModelRestore = { sid -> prefs.clearPendingImageModelRestore(sid) },
        )
        recoveredController.modelName = "gpt-image-1"
        recoveredController.modelProvider = "openai"

        recoveredController.recoverPendingImageModelRestoreIfNeeded()

        assertEquals(listOf("deepseek-reasoner" to "high"), gateway.selectModelCalls)
        assertEquals("deepseek-reasoner", recoveredController.modelName)
        assertEquals("deepseek", recoveredController.modelProvider)
        assertEquals("high", recoveredController.modelEffort)
        assertNull(prefs.getPendingImageModelRestore("s1"))

        // Subsequent launch/call is a no-op
        recoveredController.recoverPendingImageModelRestoreIfNeeded()
        assertEquals(1, gateway.selectModelCalls.size)
    }

    private class DelegationFakeGateway(
        private val catalogGroups: List<ModelGroup>,
    ) : ChatRpcGateway {
        val selectModelCalls = mutableListOf<Pair<String, String?>>()

        override fun listSessions(): List<SessionRow> = emptyList()
        override fun renameSession(sessionId: String, title: String): String = title
        override fun forkSession(sessionId: String, atSeq: Long): String = "fork-$sessionId"
        override fun archiveSession(sessionId: String, stopActivity: Boolean) {}
        override fun isRunning(sessionId: String): Boolean = false
        override fun parseEvent(event: JsonObject): List<ChatLine> = emptyList()
        override fun foldToolResults(lines: List<ChatLine>): List<ChatLine> = lines
        override fun historyPage(sessionId: String, beforeSeq: Long): HistoryPage = HistoryPage(emptyList(), false)
        override fun sessionProjections(sessionId: String): JsonObject? = null
        override fun answerUserQuestion(clientId: String, eventId: String, answers: JsonArray) {}
        override fun answerEventValue(clientId: String, eventId: String, value: JsonElement) {}
        override fun answerContinuedQuestion(sessionId: String, callId: String, answers: JsonArray): Boolean = true
        override fun prompt(
            sessionId: String,
            text: String,
            images: List<PromptImage>,
            fileReceipts: List<String>,
            requestId: String,
        ) {}
        override fun modelCatalog(): List<ModelGroup> = catalogGroups
        override fun selectModel(sessionId: String, choice: ModelChoice, effort: String?): String {
            selectModelCalls.add(choice.model to effort)
            return choice.model
        }
        override fun cancel(sessionId: String) {}
        override fun uploadFile(
            sessionId: String,
            name: String,
            dataBase64: String,
            onProgress: (Long, Long) -> Unit,
        ): UploadedFile = UploadedFile("r1", name, 1L)
        override fun getQueue(sessionId: String): List<QueueItem> = emptyList()
        override fun continuationSeq(sessionId: String): Long? = null
        override fun updateQueue(sessionId: String, itemId: String, action: JsonObject) {}
        override fun commands(sessionId: String): List<CommandDescriptor> = emptyList()
        override fun executeCommand(
            sessionId: String,
            line: String,
            images: List<PromptImage>,
            fileReceipts: List<String>,
        ): CommandOutcome = CommandOutcome(ok = true, text = "ok")
        override fun fileReferences(sessionId: String, query: String): List<FileReferenceCandidate> = emptyList()
        override fun permissionCatalog(): List<PermissionOption> = emptyList()
        override fun setPermission(sessionId: String, preset: String): String = preset
        override fun settingsDescribe(): SettingsSnapshot = SettingsSnapshot(writable = true, namespaces = emptyList())
    }

    private class TestSharedPreferences : SharedPreferences {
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
            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { pending[key] = value }
            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { pending[key] = value }
            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { pending[key] = value }
            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { pending[key] = value }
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
