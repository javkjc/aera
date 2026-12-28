package com.zeren.aera.data

import android.content.Context
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

internal enum class ModelGatekeeperLabel {
    SEND,
    SEND_FAST,
    SEND_DEEP,
    REPLY,
    DROP_NOISE,
    CLARIFY,
}

internal data class ModelGatekeeperResult(
    val label: ModelGatekeeperLabel,
    val correctedText: String? = null,
    val localReply: String? = null,
)

private const val GATEKEEPER_INPUT_MAX_CHARS = 1_000
private const val LOCAL_REPLY_MAX_CHARS = 220
private const val SPEECH_SUMMARY_INPUT_MAX_CHARS = 3_000
private const val SPEECH_SUMMARY_OUTPUT_MAX_CHARS = 360
private const val ON_SCREEN_SUFFIX = "Full details are on screen."

internal fun buildGatekeeperClassificationPrompt(
    utterance: String,
    activeAppHint: String? = null,
    allowLocalReply: Boolean = false,
): String {
    val clipped = utterance.trim().take(GATEKEEPER_INPUT_MAX_CHARS)
    val appLine = activeAppHint?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { "Active desktop app: $it\n" }
        .orEmpty()
    return buildString {
        appendLine("You route and clean Android voice transcripts for Aera, a desktop/coding voice assistant.")
        append(appLine)
        appendLine("Reply with ONLY ONE line:")
        appendLine("- DROP_NOISE  (background chatter, cough, TV, accidental mic noise, meaningless fragment)")
        appendLine("- CLARIFY     (speaker stopped mid-thought, corrected themselves, or clearly cut off)")
        if (allowLocalReply) {
            appendLine("- REPLY: <1 short warm sentence under 140 chars>  (ONLY for pure casual banter, greetings, or simple self-contained general Q&A needing NO PC, NO web/live info, NO prior chat context)")
        }
        appendLine("- SEND_FAST: <text>  (simple PC actions, quick lookups, short conversational turns; fix obvious speech-recognition mishears like \"clothespin\" -> \"close paint\", \"area\" -> \"Aera\", \"obsidion\" -> \"Obsidian\")")
        appendLine("- SEND_DEEP: <text>  (complex coding, debugging, architecture, multi-step planning, or deep analysis; fix obvious mishears if any)")
        appendLine("If no fix is needed, repeat the transcript verbatim. Do not invent new commands, summarize, or explain.")
        append("Transcript: ")
        append(clipped)
    }
}

internal fun parseGatekeeperModelResult(rawOutput: String?): ModelGatekeeperResult? {
    val firstLine = rawOutput
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.isNotEmpty() }
        ?: return null
    val label = parseGatekeeperModelLabel(firstLine) ?: return null
    val colonIdx = firstLine.indexOf(':')
    return when (label) {
        ModelGatekeeperLabel.REPLY -> {
            if (colonIdx < 0) return null
            val rawReply = firstLine.substring(colonIdx + 1)
                .trim()
                .trim('"', '\'')
            val sanitized = sanitizeForSpeech(rawReply).trim()
            if (sanitized.isEmpty() || sanitized.length > LOCAL_REPLY_MAX_CHARS) {
                return null
            }
            ModelGatekeeperResult(ModelGatekeeperLabel.REPLY, localReply = sanitized)
        }
        ModelGatekeeperLabel.SEND,
        ModelGatekeeperLabel.SEND_FAST,
        ModelGatekeeperLabel.SEND_DEEP -> {
            val corrected = if (colonIdx >= 0) {
                firstLine.substring(colonIdx + 1)
                    .trim()
                    .trim('"', '\'')
                    .takeIf { it.isNotEmpty() && it.length <= GATEKEEPER_INPUT_MAX_CHARS }
            } else {
                null
            }
            ModelGatekeeperResult(label, correctedText = corrected)
        }
        ModelGatekeeperLabel.DROP_NOISE,
        ModelGatekeeperLabel.CLARIFY -> ModelGatekeeperResult(label)
    }
}

internal fun parseGatekeeperModelLabel(rawOutput: String?): ModelGatekeeperLabel? {
    val firstLine = rawOutput
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.isNotEmpty() }
        ?: return null
    val firstWord = firstLine
        .split(Regex("\\s+"), limit = 2)
        .firstOrNull()
        ?.uppercase()
        ?.trim { !it.isLetterOrDigit() && it != '_' }
        ?: return null
    return when (firstWord) {
        "DROP_NOISE", "DROP" -> ModelGatekeeperLabel.DROP_NOISE
        "CLARIFY" -> ModelGatekeeperLabel.CLARIFY
        "SEND_FAST" -> ModelGatekeeperLabel.SEND_FAST
        "SEND_DEEP" -> ModelGatekeeperLabel.SEND_DEEP
        "SEND" -> ModelGatekeeperLabel.SEND
        "REPLY" -> ModelGatekeeperLabel.REPLY
        else -> null
    }
}

internal fun buildSpeechSummaryPrompt(markdown: String): String {
    val truncated = markdown.trim().take(SPEECH_SUMMARY_INPUT_MAX_CHARS)
    return buildString {
        appendLine("Rewrite this assistant reply for text-to-speech in 1 to 2 short spoken sentences under 180 characters.")
        appendLine("Speak naturally like a calm human co-pilot and preserve exact numbers, prices, and names.")
        appendLine("Use plain conversational speech only: no markdown, no code, no file paths, no em-dashes, and no filler preamble.")
        appendLine("Reply:")
        append(truncated)
    }
}

internal fun normalizeSpokenSummary(rawOutput: String?): String? {
    val raw = rawOutput?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val cleaned = sanitizeForSpeech(raw).trim()
    if (cleaned.isEmpty() || cleaned.length > SPEECH_SUMMARY_OUTPUT_MAX_CHARS) return null
    return if (cleaned.endsWith("on screen.", ignoreCase = true)) {
        cleaned
    } else {
        "$cleaned $ON_SCREEN_SUFFIX"
    }
}

enum class OnDeviceAiStatus {
    GEMINI_NANO_AVAILABLE,
    GEMINI_NANO_DOWNLOADABLE,
    GEMINI_NANO_DOWNLOADING,
    LITERT_READY,
    RULES_ONLY,
}

object LocalModelStore {
    const val DEFAULT_GEMMA_3_1B_URL =
        "https://huggingface.co/MiCkSoftware/Gemma3-1B-IT-LiteRT/resolve/main/gemma3-1b-it-int4.litertlm"

    const val MAX_MODEL_DOWNLOAD_BYTES = 2L * 1024L * 1024L * 1024L

    private const val MODEL_DIR_NAME = "models"
    private const val MODEL_FILE_NAME = "local-gatekeeper.litertlm"
    private const val CACHE_DIR_NAME = "litertlm"
    private const val MIN_VALID_MODEL_BYTES = 1024L
    private const val BUFFER_BYTES = 64 * 1024

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    fun modelFile(context: Context): File =
        File(File(context.filesDir, MODEL_DIR_NAME), MODEL_FILE_NAME)

    fun cacheDir(context: Context): File =
        File(context.cacheDir, CACHE_DIR_NAME)

    fun hasModel(context: Context): Boolean {
        val file = modelFile(context)
        return file.exists() && file.isFile && file.length() > MIN_VALID_MODEL_BYTES
    }

    fun modelSizeBytes(context: Context): Long {
        val file = modelFile(context)
        return if (file.exists() && file.isFile) file.length() else 0L
    }

    fun deleteModel(context: Context): Boolean {
        val file = modelFile(context)
        val tmp = File(file.parentFile, file.name + ".tmp")
        var allDeleted = true
        if (tmp.exists() && !tmp.delete()) allDeleted = false
        if (file.exists() && !file.delete()) allDeleted = false
        val cache = cacheDir(context)
        if (cache.exists() && !cache.deleteRecursively()) allDeleted = false
        return allDeleted
    }

    fun importFromUri(context: Context, uri: Uri, onProgress: (Long) -> Unit = {}): File {
        val target = modelFile(context)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        if (tmp.exists()) tmp.delete()
        var renamed = false
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open selected model file")
            var totalRead = 0L
            input.use { stream ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        if (Thread.interrupted()) {
                            throw InterruptedIOException("Model import cancelled")
                        }
                        val read = stream.read(buffer)
                        if (read < 0) break
                        if (read > 0) {
                            out.write(buffer, 0, read)
                            totalRead += read
                            onProgress(totalRead)
                        }
                    }
                }
            }
            if (totalRead <= MIN_VALID_MODEL_BYTES) {
                throw IOException("Selected model file is too small or empty")
            }
            if (target.exists() && !target.delete()) {
                throw IOException("Could not replace existing local model")
            }
            if (!tmp.renameTo(target)) {
                throw IOException("Could not finalize imported model file")
            }
            renamed = true
            return target
        } finally {
            if (!renamed && tmp.exists()) {
                tmp.delete()
            }
        }
    }

    fun downloadFromUrl(
        context: Context,
        url: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): File = downloadToFile(
        target = modelFile(context),
        url = url,
        maxBytes = MAX_MODEL_DOWNLOAD_BYTES,
        onProgress = onProgress,
    )

    internal fun downloadToFile(
        target: File,
        url: String,
        maxBytes: Long = MAX_MODEL_DOWNLOAD_BYTES,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): File {
        val trimmedUrl = url.trim()
        validateTransferUrl(trimmedUrl)?.let { throw IOException(it) }
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        if (tmp.exists()) tmp.delete()
        var renamed = false
        val call = downloadClient.newCall(Request.Builder().url(trimmedUrl).build())
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Model download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Model download returned an empty body")
                val contentLength = body.contentLength()
                if (contentLength > maxBytes) {
                    call.cancel()
                    throw IOException("Model file exceeds maximum allowed size")
                }
                var totalRead = 0L
                body.byteStream().use { stream ->
                    tmp.outputStream().use { out ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            if (Thread.interrupted()) {
                                call.cancel()
                                throw InterruptedIOException("Model download cancelled")
                            }
                            val read = stream.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                totalRead += read
                                if (totalRead > maxBytes) {
                                    call.cancel()
                                    throw IOException("Model file exceeds maximum allowed size")
                                }
                                out.write(buffer, 0, read)
                                onProgress(totalRead, contentLength)
                            }
                        }
                    }
                }
                if (totalRead <= MIN_VALID_MODEL_BYTES) {
                    throw IOException("Downloaded model file is too small or incomplete")
                }
            }
            if (target.exists() && !target.delete()) {
                throw IOException("Could not replace existing local model")
            }
            if (!tmp.renameTo(target)) {
                throw IOException("Could not finalize downloaded model file")
            }
            renamed = true
            return target
        } finally {
            if (!renamed && tmp.exists()) {
                tmp.delete()
            }
        }
    }
}

class GeminiNanoRuntime {
    private val lock = Any()
    private var client: GenerativeModel? = null
    @Volatile
    private var cachedStatus: Int? = null

    private fun getOrCreateClient(): GenerativeModel = synchronized(lock) {
        client ?: Generation.getClient().also { client = it }
    }

    suspend fun checkStatus(): Int {
        val status = try {
            getOrCreateClient().checkStatus()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            FeatureStatus.UNAVAILABLE
        }
        cachedStatus = status
        return status
    }

    suspend fun checkStatusCached(): Int = cachedStatus ?: checkStatus()

    suspend fun download(onProgressBytes: (Long) -> Unit = {}): Boolean {
        cachedStatus = null
        var completed = false
        return try {
            getOrCreateClient().download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadProgress -> {
                        onProgressBytes(status.totalBytesDownloaded)
                    }
                    is DownloadStatus.DownloadCompleted -> {
                        completed = true
                    }
                    is DownloadStatus.DownloadFailed -> {
                        completed = false
                    }
                    else -> Unit
                }
            }
            if (completed) {
                cachedStatus = FeatureStatus.AVAILABLE
            } else {
                cachedStatus = null
            }
            completed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            cachedStatus = null
            false
        }
    }

    suspend fun generateText(prompt: String, timeoutMs: Long): String? {
        return try {
            withTimeoutOrNull(timeoutMs) {
                getOrCreateClient().generateContent(prompt).candidates.firstOrNull()?.text
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            cachedStatus = null
            null
        }
    }

    fun close() {
        cachedStatus = null
        val toClose = synchronized(lock) {
            client.also { client = null }
        }
        runCatching { toClose?.close() }
    }
}

class LiteRtLmRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val closed = AtomicBoolean(false)
    private val generating = AtomicBoolean(false)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "litertlm-runtime").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val runtimeScope = CoroutineScope(SupervisorJob() + dispatcher)
    private var activeEngine: Engine? = null

    private fun ensureEngineOnExecutor(): Engine? {
        if (closed.get()) return null
        activeEngine?.let { return it }
        if (!LocalModelStore.hasModel(appContext)) return null
        val modelFile = LocalModelStore.modelFile(appContext)
        val cacheDir = LocalModelStore.cacheDir(appContext).apply { mkdirs() }
        val engine = Engine(
            EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.CPU(),
                cacheDir = cacheDir.absolutePath,
            ),
        )
        return try {
            engine.initialize()
            activeEngine = engine
            engine
        } catch (t: Throwable) {
            runCatching { engine.close() }
            throw t
        }
    }

    private fun unloadOnExecutor() {
        val engine = activeEngine ?: return
        activeEngine = null
        runCatching { engine.close() }
    }

    @OptIn(DelicateCoroutinesApi::class)
    suspend fun generateText(prompt: String, timeoutMs: Long): String? {
        if (closed.get() || !LocalModelStore.hasModel(appContext)) return null
        if (!generating.compareAndSet(false, true)) return null
        val deferred = try {
            runtimeScope.async(start = CoroutineStart.ATOMIC) {
                try {
                    val engine = ensureEngineOnExecutor() ?: return@async null
                    engine.createConversation().use { conv ->
                        conv.sendMessage(prompt).toString()
                    }
                } finally {
                    generating.set(false)
                }
            }
        } catch (t: Throwable) {
            generating.set(false)
            if (t is CancellationException) {
                coroutineContext.ensureActive()
            }
            return null
        }
        return try {
            val result = withTimeoutOrNull(timeoutMs) {
                deferred.await()
            }
            if (result == null) {
                deferred.cancel()
            }
            result
        } catch (e: CancellationException) {
            deferred.cancel()
            coroutineContext.ensureActive()
            null
        } catch (_: Throwable) {
            deferred.cancel()
            null
        }
    }

    fun unload() {
        if (executor.isShutdown) return
        runCatching { executor.execute { unloadOnExecutor() } }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { executor.execute { unloadOnExecutor() } }
        runtimeScope.cancel()
        executor.shutdown()
    }
}

private const val GATEKEEPER_MODEL_TIMEOUT_MS = 1_500L

internal fun shouldTryGatekeeperModel(
    mode: String,
    rulesDecision: GatekeeperDecision,
    context: GatekeeperContext,
    heard: String,
): Boolean =
    normalizeGatekeeperMode(mode) == GATEKEEPER_AUTO &&
        rulesDecision is GatekeeperDecision.PassThrough &&
        context.isVoice &&
        !context.turnInProgress &&
        !context.hasAttachments &&
        !containsTechnicalContent(heard)

internal suspend fun evaluateVoiceWithModel(
    heard: String,
    context: GatekeeperContext,
    mode: String,
    activeAppHint: String? = null,
    generate: suspend (prompt: String, timeoutMs: Long) -> String?,
): GatekeeperDecision {
    val rulesDecision = RulesGatekeeper.evaluateSync(heard, context)
    if (!shouldTryGatekeeperModel(mode, rulesDecision, context, heard)) {
        return rulesDecision
    }
    val passThrough = rulesDecision as GatekeeperDecision.PassThrough
    val allowLocalReply = canAllowLocalAiReply(passThrough.text, context)
    val raw = try {
        generate(
            buildGatekeeperClassificationPrompt(passThrough.text, activeAppHint, allowLocalReply),
            GATEKEEPER_MODEL_TIMEOUT_MS,
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        return rulesDecision
    }
    val parsed = parseGatekeeperModelResult(raw) ?: return rulesDecision
    return when (parsed.label) {
        ModelGatekeeperLabel.DROP_NOISE ->
            GatekeeperDecision.DropNoise("Ignored noise (on-device AI)")
        ModelGatekeeperLabel.CLARIFY ->
            GatekeeperDecision.HoldForClarify(
                passThrough.text,
                "Voice turn sounded unclear (on-device AI)",
            )
        ModelGatekeeperLabel.REPLY -> {
            val reply = parsed.localReply?.trim()
            if (allowLocalReply && !reply.isNullOrEmpty()) {
                GatekeeperDecision.ReplyLocally(
                    spokenReply = reply,
                    feedback = "Answered locally (Nano)",
                    originalTranscript = passThrough.text,
                )
            } else {
                rulesDecision
            }
        }
        ModelGatekeeperLabel.SEND,
        ModelGatekeeperLabel.SEND_FAST,
        ModelGatekeeperLabel.SEND_DEEP -> {
            val tier = when (parsed.label) {
                ModelGatekeeperLabel.SEND_FAST -> VoiceReasoningTier.FAST
                ModelGatekeeperLabel.SEND_DEEP -> VoiceReasoningTier.DEEP
                else -> VoiceReasoningTier.DEFAULT
            }
            val corrected = parsed.correctedText
            val reasonableCorrection = corrected != null &&
                !corrected.equals(passThrough.text, ignoreCase = false) &&
                corrected.length <= (passThrough.text.length * 2 + 12)
            if (reasonableCorrection) {
                GatekeeperDecision.CleanAndSend(corrected, passThrough.text, tier)
            } else {
                GatekeeperDecision.PassThrough(passThrough.text, tier)
            }
        }
    }
}

class CompositeOnDeviceAi(context: Context) {
    private val appContext = context.applicationContext
    private val geminiNano = GeminiNanoRuntime()
    private val liteRtLm = LiteRtLmRuntime(appContext)

    suspend fun warmup() {
        geminiNano.checkStatus()
    }

    suspend fun resolveStatus(): OnDeviceAiStatus {
        return when (geminiNano.checkStatus()) {
            FeatureStatus.AVAILABLE -> OnDeviceAiStatus.GEMINI_NANO_AVAILABLE
            FeatureStatus.DOWNLOADABLE -> OnDeviceAiStatus.GEMINI_NANO_DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> OnDeviceAiStatus.GEMINI_NANO_DOWNLOADING
            else -> if (LocalModelStore.hasModel(appContext)) {
                OnDeviceAiStatus.LITERT_READY
            } else {
                OnDeviceAiStatus.RULES_ONLY
            }
        }
    }

    suspend fun downloadGeminiNano(onProgressBytes: (Long) -> Unit = {}): Boolean =
        geminiNano.download(onProgressBytes)

    private suspend fun generateWithActiveModel(prompt: String, timeoutMs: Long): String? {
        return if (geminiNano.checkStatusCached() == FeatureStatus.AVAILABLE) {
            // One phone, at most one model: never load LiteRT-LM when Gemini Nano is available.
            geminiNano.generateText(prompt, timeoutMs)
        } else if (LocalModelStore.hasModel(appContext)) {
            liteRtLm.generateText(prompt, timeoutMs)
        } else {
            null
        }
    }

    suspend fun evaluateVoice(
        heard: String,
        context: GatekeeperContext,
        mode: String,
        activeAppHint: String? = null,
    ): GatekeeperDecision = evaluateVoiceWithModel(
        heard = heard,
        context = context,
        mode = mode,
        activeAppHint = activeAppHint,
    ) { prompt, timeoutMs ->
        generateWithActiveModel(prompt = prompt, timeoutMs = timeoutMs)
    }

    suspend fun presentLongReplyForSpeech(markdown: String, mode: String): String {
        if (normalizeGatekeeperMode(mode) == GATEKEEPER_AUTO &&
            needsConciseSpeechSummary(markdown)
        ) {
            val raw = try {
                generateWithActiveModel(
                    prompt = buildSpeechSummaryPrompt(markdown),
                    timeoutMs = SPEECH_SUMMARY_MODEL_TIMEOUT_MS,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            val normalized = normalizeSpokenSummary(raw)
            if (normalized != null) return normalized
        }
        return RulesVoicePresenter.presentForSpeech(markdown)
    }

    fun unloadLocalModel() {
        liteRtLm.unload()
    }

    fun close() {
        geminiNano.close()
        liteRtLm.close()
    }

    private companion object {
        const val SPEECH_SUMMARY_MODEL_TIMEOUT_MS = 2_500L
    }
}

object GeminiNanoDownloadState {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val active = AtomicBoolean(false)
    private val lock = Any()
    private var activeAi: CompositeOnDeviceAi? = null
    private var detachedAi: CompositeOnDeviceAi? = null

    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _downloadedBytes = MutableStateFlow(0L)
    val downloadedBytes: StateFlow<Long> = _downloadedBytes.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun startDownload(ai: CompositeOnDeviceAi, onFinished: (Boolean) -> Unit = {}) {
        if (!active.compareAndSet(false, true)) return
        synchronized(lock) {
            activeAi = ai
            detachedAi = null
        }
        _isDownloading.value = true
        _downloadedBytes.value = 0L
        _lastError.value = null
        scope.launch {
            var ok = false
            try {
                ok = ai.downloadGeminiNano { bytes ->
                    _downloadedBytes.value = bytes
                }
                if (!ok) {
                    _lastError.value = "Gemini Nano download did not complete."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _lastError.value = t.message ?: t.javaClass.simpleName
            } finally {
                val toClose = synchronized(lock) {
                    val closing = if (detachedAi === ai) ai else null
                    if (activeAi === ai) activeAi = null
                    detachedAi = null
                    closing
                }
                if (toClose != null) {
                    runCatching { toClose.close() }
                }
                _isDownloading.value = false
                active.set(false)
                runCatching { onFinished(ok) }
            }
        }
    }

    internal fun detachIfActive(ai: CompositeOnDeviceAi): Boolean = synchronized(lock) {
        if (activeAi === ai && active.get()) {
            detachedAi = ai
            true
        } else {
            false
        }
    }

    fun clearError() {
        _lastError.value = null
    }
}
