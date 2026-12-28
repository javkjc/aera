package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType
import okhttp3.MultipartReader
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Phase 1 client: /connect cookie + unary RPC only.
 * Wire facts: see mobile/README.md. Streams (mux WebSocket) come next.
 */
class DshClient(val link: DshLink) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private var cookie: String? = null
    @Volatile var hostVersion: String? = null
    @Volatile var hostCompatWarning: String? = null

    /** GET /connect -> 302 with the signed API cookie. One credential per client. */
    fun connect() {
        val noRedirect = http.newBuilder().followRedirects(false).build()
        val url = link.baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegments("connect")
            ?.addQueryParameter("token", link.token)
            ?.addQueryParameter("interactions", "answer")
            ?.build()?.toString() ?: throw DshException("Invalid launch link")
        val request = Request.Builder().url(url).get().build()
        noRedirect.newCall(request).execute().use { response ->
            if (response.code != 302) throw DshException("/connect refused: HTTP ${response.code}", response.code)
            val cookies = response.headers.values("Set-Cookie")
            if (cookies.isEmpty()) throw DshException("/connect returned no credential")
            cookie = cookies.joinToString("; ") { it.substringBefore(';') }
            val rawVersion = listOf("X-DSH-Version", "X-Harness-Version", "X-Protocol-Version")
                .firstNotNullOfOrNull { header -> response.header(header)?.takeIf { it.isNotBlank() } }
            hostVersion = rawVersion?.trim()
            hostCompatWarning = checkHostCompatibility(hostVersion)
        }
    }

    fun rpc(
        method: String,
        args: JsonObject,
        onWriteProgress: ((Long, Long) -> Unit)? = null,
    ): JsonElement = rpcReply(method, args, onWriteProgress).value

    private fun rpcReply(
        method: String,
        args: JsonObject,
        onWriteProgress: ((Long, Long) -> Unit)? = null,
    ): RpcReply {
        val credential = cookie ?: throw DshException("not connected")
        val envelope = buildJsonObject {
            put("type", "client-request")
            put("rpcId", UUID.randomUUID().toString())
            put("method", method)
            putJsonObject("payload") { put("args", args) }
        }
        val request = Request.Builder()
            .url("${link.baseUrl}/api/$method")
            .header("Cookie", credential)
            .post(
                if (onWriteProgress == null) {
                    envelope.toString().toRequestBody("application/json".toMediaType())
                } else {
                    ProgressRequestBody(
                        envelope.toString().toByteArray(Charsets.UTF_8),
                        "application/json".toMediaType(),
                        onWriteProgress,
                    )
                }
            )
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body ?: throw DshException("$method: empty response")
            if (!response.isSuccessful) {
                body.string()
                throw DshException("$method: HTTP ${response.code}", response.code)
            }
            return parseRpcReply(method, body)
        }
    }

    fun listSessions(): List<SessionRow> {
        val value = rpc("session/list", buildJsonObject { putJsonObject("_request") {} })
        return parseSessionList(value)
    }

    /** Create a new session; cwd/preset are omitted when null/blank (the host default applies). */
    fun createSession(cwd: String?, agentPreset: String? = null): String {
        val value = rpc("session/create", sessionCreateArgs(cwd, agentPreset))
        return value.jsonObject["sessionId"]?.jsonPrimitive?.contentOrNull
            ?: throw DshException("session/create: no sessionId")
    }

    /** Rename a session; returns the host-normalized title. */
    fun renameSession(sessionId: String, title: String): String {
        val value = rpc("session/rename", sessionRenameArgs(sessionId, title))
        return value.jsonObject["title"]?.jsonPrimitive?.contentOrNull ?: title
    }

    /** Fork a new child containing the source log through the inclusive [atSeq] cut. */
    fun forkSession(sessionId: String, atSeq: Long): String {
        val value = rpc("session/fork", sessionForkArgs(sessionId, atSeq))
        return value.jsonObject["sessionId"]?.jsonPrimitive?.contentOrNull
            ?: throw DshException("session/fork: no sessionId")
    }

    /** Agent preset roster (id / label / description / default / broken). */
    fun agentPresets(): List<AgentPreset> {
        val value = rpc("agentPresets/list", buildJsonObject {})
        return parseAgentPresets(value)
    }

    fun agentPresetDocument(agentPreset: String): AgentPresetDocument =
        parseAgentPresetDocument(rpc("agentPresets/read", buildJsonObject { put("agentPreset", agentPreset) }))

    fun pluginModules(): List<PluginModule> =
        parsePluginList(rpc("pluginManager/listPlugins", buildJsonObject {}))

    fun setPluginEnabled(id: String, enabled: Boolean): PluginChangeResult =
        parsePluginChangeResult(rpc("pluginManager/setPluginEnabled", buildJsonObject {
            put("id", id)
            put("enabled", enabled)
        }))

    fun probeMcpServer(serverId: String): McpProbeResult =
        parseMcpProbeResult(rpc("mcpManager/probe", buildJsonObject {
            put("name", serverId)
        }))

    fun restartMcpServer(serverId: String): McpRestartResult {
        rpc("mcpManager/restart", buildJsonObject { put("name", serverId) })
        return McpRestartResult(ok = true, state = null, message = null)
    }

    fun startConnectorAuth(key: String, operation: String): String {
        val value = rpc("connectorAccounts/start", buildJsonObject {
            put("key", key)
            put("operation", operation)
        })
        return value.jsonPrimitive.contentOrNull.orEmpty()
    }

    fun cancelConnectorAuth(key: String, operationId: String) {
        rpc("connectorAccounts/cancel", buildJsonObject {
            put("key", key)
            put("id", operationId)
        })
    }

    fun marketPlugins(query: String = ""): List<MarketPluginItem> {
        val indexes = rpc("pluginMarket/listIndexes", buildJsonObject {}) as? kotlinx.serialization.json.JsonArray
            ?: emptyList()
        val indexUrl = indexes.mapNotNull { it as? JsonObject }
            .firstOrNull { (it["error"] as? JsonPrimitive)?.contentOrNull.isNullOrBlank() }
            ?.get("url")?.jsonPrimitive?.contentOrNull
            ?: throw DshException("No plugin market index is configured")
        val result = rpc("pluginMarket/search", buildJsonObject {
            put("url", indexUrl)
            putJsonObject("query") {
                if (query.isNotBlank()) put("text", query)
                putJsonObject("sort") { put("kind", "relevance") }
                put("offset", 0)
                put("limit", 50)
            }
        })
        return parseMarketPluginList(result)
    }

    fun installMarketPlugin(plugin: MarketPluginItem): PluginChangeResult {
        val spec = plugin.installSpec ?: throw DshException("No compatible install target for ${plugin.name}")
        return parsePluginChangeResult(rpc("pluginManager/installBundle", buildJsonObject {
            put("spec", spec)
        }))
    }

    fun uninstallMarketPlugin(id: String): PluginChangeResult =
        parsePluginChangeResult(rpc("pluginManager/removeBundle", buildJsonObject {
            put("name", id)
        }))

    fun skillsList(sessionId: String): List<SkillInfo> =
        parseSkillList(rpc("skills/list", buildJsonObject {
            putJsonObject("request") { put("sessionId", sessionId) }
        }))

    fun remoteConnectionInfo(): RemoteConnectionInfo {
        val url = runCatching { parseRemoteLoginUrl(rpc("remoteConnection/loginUrl", buildJsonObject {})) }.getOrNull()
        val pairingRequests = runCatching {
            parseRemotePairingRequests(rpc("remoteConnection/pairingRequests", buildJsonObject {}))
        }.getOrDefault(emptyList())
        return RemoteConnectionInfo(loginUrl = url, pairingRequests = pairingRequests)
    }

    /**
     * No session/delete RPC is exposed. The Web client's removal action is the reversible
     * workspace/archiveSession (archive list lives on the host); use that as soft delete.
     */
    fun archiveSession(sessionId: String, stopActivity: Boolean = true) {
        rpc("workspace/archiveSession", workspaceArchiveSessionArgs(sessionId, stopActivity))
    }

    /** Restore one archived session to the active Chats list. */
    fun unarchiveSession(sessionId: String) {
        rpc("workspace/unarchiveSession", buildJsonObject {
            putJsonObject("request") { put("sessionId", sessionId) }
        })
    }

    fun isRunning(sessionId: String): Boolean {
        val value = rpc("session/state", buildJsonObject {
            putJsonObject("request") { put("sessionId", sessionId) }
        })
        return value.jsonObject["running"]?.jsonPrimitive?.booleanOrNull == true
    }

    /** Open the one mux WebSocket this API peer is allowed. Its cookie dies when it closes. */
    fun openMux(listener: WebSocketListener): WebSocket {
        val credential = cookie ?: throw DshException("not connected")
        val request = Request.Builder()
            .url("${link.wsBaseUrl}/api/remote.mux")
            .header("Cookie", credential)
            .header("Origin", link.origin)
            .build()
        return http.newWebSocket(request, listener)
    }

    /**
     * Open a long-lived NDJSON desktop capture stream using the active `/connect` peer cookie.
     * Caller owns closing the response and cancelling the returned [Call] on hide/background.
     */
    fun openComputerViewStream(
        sessionId: String,
        frameMs: Int = ComputerViewDefaults.PREVIEW_FRAME_MS,
        maxFrames: Int = ComputerViewDefaults.DEFAULT_MAX_FRAMES,
    ): okhttp3.Call {
        val credential = cookie ?: throw DshException("not connected")
        val url = link.baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegments("api/live-desktop-view/capture")
            ?.addQueryParameter("session", sessionId)
            ?.addQueryParameter("frameMs", frameMs.coerceAtLeast(120).toString())
            ?.addQueryParameter("maxFrames", maxFrames.coerceIn(1, 36_000).toString())
            ?.build() ?: throw DshException("Invalid host URL")
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Cookie", credential)
            .header("Origin", link.origin)
            .header("Accept", "application/x-ndjson")
            .build()
        val streamClient = http.newBuilder()
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        return streamClient.newCall(request)
    }

    /** Query whether Take over is active for [sessionId]. */
    fun getComputerViewTakeover(sessionId: String): Boolean =
        computerViewTakeoverRequest(sessionId, method = "GET")

    /** Activate (`POST`) or release (`DELETE`) Take over for [sessionId]. */
    fun setComputerViewTakeover(sessionId: String, active: Boolean): Boolean =
        computerViewTakeoverRequest(sessionId, method = if (active) "POST" else "DELETE")

    private fun computerViewTakeoverRequest(sessionId: String, method: String): Boolean {
        val credential = cookie ?: throw DshException("not connected")
        val url = link.baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegments("api/live-desktop-view/takeover")
            ?.addQueryParameter("session", sessionId)
            ?.build() ?: throw DshException("Invalid host URL")
        val body = if (method == "POST") "".toRequestBody("application/json".toMediaType()) else null
        val request = Request.Builder()
            .url(url)
            .method(method, body)
            .header("Cookie", credential)
            .header("Origin", link.origin)
            .build()
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw DshException("Take over HTTP ${response.code}: ${raw.take(180)}", response.code)
            }
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            return obj?.get("active")?.jsonPrimitive?.booleanOrNull ?: false
        }
    }

    /** Send a single tap/text/key/backspaces command while Take over is active for [sessionId]. */
    fun sendComputerViewInput(sessionId: String, input: DesktopInput): Boolean {
        val credential = cookie ?: throw DshException("not connected")
        val url = link.baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegments("api/live-desktop-view/input")
            ?.addQueryParameter("session", sessionId)
            ?.build() ?: throw DshException("Invalid host URL")
        val payload = encodeDesktopInput(input).toString()
        val request = Request.Builder()
            .url(url)
            .post(payload.toRequestBody("application/json".toMediaType()))
            .header("Cookie", credential)
            .header("Origin", link.origin)
            .build()
        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw DshException("Input HTTP ${response.code}: ${raw.take(180)}", response.code)
            }
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            return obj?.get("ok")?.jsonPrimitive?.booleanOrNull ?: true
        }
    }

    /** Durable event -> chat lines: user/assistant text, reasoning rows and tool-call rows. */
    fun parseEvent(event: JsonObject): List<ChatLine> =
        com.zeren.aera.data.parseEvent(event)

    /** Attach tool/result rows by call id, then hide the transport-only result rows. */
    internal fun foldToolResults(lines: List<ChatLine>): List<ChatLine> =
        com.zeren.aera.data.foldToolResults(lines)

    /** Durable history for a session, oldest first. */
    fun history(sessionId: String, maxMessages: Int = 40): List<ChatLine> {
        val value = rpc("session/events", buildJsonObject {
            putJsonObject("request") {
                putJsonObject("address") {
                    put("kind", "session")
                    put("sessionId", sessionId)
                }
                put("maxMessages", maxMessages)
            }
        })
        val records = value.jsonObject["records"]?.jsonArray ?: return emptyList()
        return parseEventRecords(records)
    }

    /** Previous page of history, cut just before [beforeSeq] (exclusive). */
    fun historyPage(sessionId: String, beforeSeq: Long, maxMessages: Int = 30): HistoryPage {
        val value = rpc("session/events", buildJsonObject {
            putJsonObject("request") {
                putJsonObject("address") {
                    put("kind", "session")
                    put("sessionId", sessionId)
                }
                put("beforeSeq", beforeSeq)
                put("maxMessages", maxMessages)
            }
        })
        val obj = value.jsonObject
        val records = obj["records"]?.jsonArray
        return HistoryPage(
            lines = records?.let(::parseEventRecords) ?: emptyList(),
            hasMore = obj["hasMore"]?.jsonPrimitive?.contentOrNull == "true",
        )
    }

    /** Full current projection values (includes turnOutline, which session/list omits). */
    fun sessionProjections(sessionId: String): JsonObject? {
        val value = rpc("session/projections", buildJsonObject {
            putJsonObject("request") { put("sessionId", sessionId) }
        })
        return (value as? JsonObject)?.get("values") as? JsonObject
    }

    /** Answer a blocking `user-questions/request` waterfall received on the $events stream. */
    fun answerUserQuestion(clientId: String, eventId: String, answers: JsonArray) {
        answerEventValue(clientId, eventId, buildJsonObject { put("answers", answers) })
    }

    /** Resolve an `$events` waterfall with an arbitrary JSON value (approvals pass a string). */
    fun answerEventValue(clientId: String, eventId: String, value: JsonElement) {
        rpc("\$events/result", buildJsonObject {
            put("clientId", clientId)
            put("eventId", eventId)
            putJsonObject("outcome") {
                put("kind", "result")
                put("value", value)
            }
        })
    }

    /** Answer a timed question after it became `continued` (steers a new reply into the agent). */
    fun answerContinuedQuestion(sessionId: String, callId: String, answers: JsonArray): Boolean {
        val value = rpc("userQuestions/answer", buildJsonObject {
            put("agentId", sessionId)
            put("callId", callId)
            putJsonObject("answer") { put("answers", answers) }
        })
        return (value as? JsonPrimitive)?.booleanOrNull == true
    }

    fun prompt(
        sessionId: String,
        text: String,
        images: List<PromptImage> = emptyList(),
        fileReceipts: List<String> = emptyList(),
        requestId: String = UUID.randomUUID().toString(),
    ) {
        rpc("session/prompt", buildJsonObject {
            putJsonObject("request") {
                put("requestId", requestId)
                put("sessionId", sessionId)
                put("mode", "queue")
                putJsonArray("content") {
                    images.forEach { image ->
                        addJsonObject {
                            put("type", "image")
                            put("mediaType", image.mediaType)
                            put("data", image.base64)
                            image.name?.let { put("name", it) }
                        }
                    }
                    fileReceipts.forEach { receiptId ->
                        addJsonObject {
                            put("type", "file")
                            put("receiptId", receiptId)
                        }
                    }
                    if (text.isNotBlank()) {
                        addJsonObject {
                            put("type", "text")
                            put("text", text)
                        }
                    }
                }
                put("clientTimeZone", java.util.TimeZone.getDefault().id)
            }
        })
    }

    fun catalogSummary(): String {
        val value = rpc("models/catalog", buildJsonObject {})
        val default = value.jsonObject["default"]?.jsonObject
        val model = default?.get("model")?.jsonPrimitive?.contentOrNull ?: "?"
        val provider = default?.get("provider")?.jsonPrimitive?.contentOrNull ?: "?"
        return "$provider / $model"
    }

    /** Provider-grouped model choices for the composer's model picker. */
    fun modelCatalog(): List<ModelGroup> {
        val value = rpc("models/catalog", buildJsonObject {})
        return parseModelCatalog(value)
    }

    /** Apply a complete selection to this session; returns the model the host resolved. */
    fun selectModel(sessionId: String, choice: ModelChoice, effort: String?): String {
        val value = rpc("session/selectModel", buildJsonObject {
            putJsonObject("request") {
                put("sessionId", sessionId)
                put("provider", choice.provider)
                put("model", choice.model)
                if (!effort.isNullOrBlank()) put("reasoningEffort", effort)
            }
        })
        val selected = value.jsonObject["selected"]?.jsonObject
        return selected?.get("model")?.jsonPrimitive?.contentOrNull ?: choice.model
    }

    /** Ask the host to cancel the running turn of this session. */
    fun cancel(sessionId: String) {
        rpc("session/cancel", buildJsonObject {
            putJsonObject("request") { put("sessionId", sessionId) }
        })
    }

    /** Upload one file's bytes and return its receipt for a later prompt's `file` part. */
    fun uploadFile(
        sessionId: String,
        name: String,
        dataBase64: String,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): UploadedFile {
        val value = rpc("fileUploads/upload", buildJsonObject {
            put("agentId", sessionId)
            putJsonObject("request") {
                put("data", dataBase64)
                put("name", name)
            }
        }, onWriteProgress = onProgress)
        val obj = value.jsonObject
        val receipt = obj["receiptId"]?.jsonPrimitive?.contentOrNull
            ?: throw DshException("fileUploads/upload: no receiptId")
        val file = obj["file"]?.jsonObject
        return UploadedFile(
            receiptId = receipt,
            name = file?.get("name")?.jsonPrimitive?.contentOrNull ?: name,
            sizeBytes = file?.get("bytes")?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
        )
    }

    /** Pending prompts for this session, from session/state.queue (null when no live Agent). */
    fun getQueue(sessionId: String): List<QueueItem> {
        val state = rpc("session/state", buildJsonObject {
            putJsonObject("request") { put("sessionId", sessionId) }
        }).jsonObject
        return parseQueueItems(state)
    }

    /** conversationContinuation: failure seq when an idle failed turn offers "Continue generating". */
    fun continuationSeq(sessionId: String): Long? {
        val value = rpc("session/list", buildJsonObject { putJsonObject("_request") {} })
        val item = value.jsonObject["items"]?.jsonArray?.firstOrNull {
            it.jsonObject["sessionId"]?.jsonPrimitive?.contentOrNull == sessionId
        } ?: return null
        val raw = item.jsonObject["projections"]?.jsonObject?.get("values")?.jsonObject
            ?.get("conversationContinuation")
        return raw?.jsonPrimitive?.contentOrNull?.toLongOrNull()
    }

    /** Apply a QueueAction (edit / steer / remove) to one pending item. */
    fun updateQueue(sessionId: String, itemId: String, action: JsonObject) {
        rpc("session/updateQueue", buildJsonObject {
            putJsonObject("request") {
                put("sessionId", sessionId)
                put("itemId", itemId)
                put("action", action)
            }
        })
    }

    /** Fetch durable image bytes (base64) for a history attachment reference. */
    fun attachmentData(sessionId: String, image: ChatImage): String {
        val reference = Json.parseToJsonElement(image.refJson).jsonObject
        val value = rpc("session/attachment", buildJsonObject {
            putJsonObject("request") {
                put("sessionId", sessionId)
                put("attachment", reference)
            }
        })
        return value.jsonObject["data"]?.jsonPrimitive?.contentOrNull
            ?: throw DshException("session/attachment: no image data")
    }

    /**
     * The host has no per-file attachment RPC; its authenticated session export
     * ZIP includes every referenced file under files/<byte>/<digest>/<name>.
     */
    fun downloadSessionExport(
        sessionId: String,
        destination: File,
        onProgress: (Long, Long?) -> Unit = { _, _ -> },
    ) {
        val credential = cookie ?: throw DshException("not connected")
        val url = link.baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegments("api/session.export")
            ?.addQueryParameter("sessionId", sessionId)
            ?.addQueryParameter("includeDescendants", "false")
            ?.build() ?: throw DshException("Invalid host URL")
        val request = Request.Builder().url(url).header("Cookie", credential).get().build()
        var completed = false
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val detail = response.body?.string()?.take(300).orEmpty()
                    throw DshException(
                        "session export: HTTP ${response.code}" + if (detail.isNotBlank()) " — $detail" else "",
                        response.code,
                    )
                }
                val body = response.body ?: throw DshException("session export: empty response")
                val total = body.contentLength().takeIf { it > 0L }
                destination.parentFile?.mkdirs()
                body.byteStream().use { input ->
                    destination.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read = 0L
                        var lastReport = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            read += count
                            if (read - lastReport >= 256 * 1024 || (total != null && read == total)) {
                                lastReport = read
                                onProgress(read, total)
                            }
                        }
                        if (read != lastReport) onProgress(read, total)
                    }
                }
            }
            completed = true
        } finally {
            if (!completed) destination.delete()
        }
    }

    /** List direct children of a Session workspace directory. */
    fun workspaceList(sessionId: String, path: String): WorkspaceListing =
        parseWorkspaceListing(rpc("workspaceFiles/list", buildJsonObject {
            put("workspaceFileScopeId", sessionId)
            put("path", path)
        }))

    /** Read a paged UTF-8 window from a Session workspace file. */
    fun workspaceReadText(
        sessionId: String,
        path: String,
        offset: Int? = null,
        limit: Int? = null,
    ): WorkspaceTextPage =
        parseWorkspaceTextPage(rpc("workspaceFiles/read", buildJsonObject {
            put("workspaceFileScopeId", sessionId)
            put("path", path)
            putJsonObject("range") {
                if (offset != null) put("offset", offset)
                if (limit != null) put("limit", limit)
            }
        }))

    /** Read a complete regular workspace file as native bytes. */
    fun workspaceReadBytes(sessionId: String, path: String): WorkspaceBytesPage {
        val reply = rpcReply("workspaceFiles/readBytes", buildJsonObject {
            put("workspaceFileScopeId", sessionId)
            put("path", path)
            putJsonObject("options") {}
        })
        val root = reply.value.jsonObject
        val statBytes = root["bytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        val data = reply.bytesAt("data")
            ?: if (statBytes == 0L) ByteArray(0) else throw DshException("workspaceFiles/readBytes: no file data")
        return WorkspaceBytesPage(
            absolutePath = root["absolutePath"]?.jsonPrimitive?.contentOrNull ?: "",
            data = data,
            offset = root["offset"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
            eof = root["eof"]?.jsonPrimitive?.booleanOrNull == true,
            bytes = statBytes,
        )
    }

    /** Search file and directory names across a Session workspace. */
    fun workspaceSearch(sessionId: String, query: String): WorkspaceSearchResult =
        parseWorkspaceSearchResult(rpc("workspaceFiles/search", buildJsonObject {
            put("workspaceFileScopeId", sessionId)
            putJsonObject("request") {
                put("query", query)
                putJsonArray("excludedPaths") {}
                put("includeHidden", false)
                put("respectGitignore", true)
            }
        }))

    /** Session-specific slash-command catalog. */
    fun commands(sessionId: String): List<CommandDescriptor> {
        val value = rpc("commands/list", buildJsonObject { put("agentId", sessionId) })
        return parseCommandDescriptors(value)
    }

    /** Execute a slash command line; returns its normalized success/error outcome. */
    fun executeCommand(
        sessionId: String,
        line: String,
        images: List<PromptImage> = emptyList(),
        fileReceipts: List<String> = emptyList(),
    ): CommandOutcome {
        val value = rpc("commands/execute", buildJsonObject {
            put("agentId", sessionId)
            put("line", line)
            putJsonArray("submittedAttachments") {
                images.forEach { image ->
                    addJsonObject {
                        put("type", "image")
                        put("mediaType", image.mediaType)
                        put("data", image.base64)
                        image.name?.let { put("name", it) }
                    }
                }
                fileReceipts.forEach { receiptId ->
                    addJsonObject {
                        put("type", "file")
                        put("receiptId", receiptId)
                    }
                }
            }
        })
        return parseCommandOutcome(value)
    }

    /** @file completion candidates inside the addressed session's cwd. */
    fun fileReferences(sessionId: String, query: String): List<FileReferenceCandidate> {
        val value = rpc("fileReferences/list", buildJsonObject {
            put("agentId", sessionId)
            put("query", query)
        })
        return parseFileReferenceCandidates(value)
    }

    /** Current-session permission preset options (read-only / workspace-write / danger-full-access…). */
    fun permissionCatalog(): List<PermissionOption> {
        val value = rpc("permissionPresets/catalog", buildJsonObject {})
        return parsePermissionCatalog(value)
    }

    /** Switch the live session's permission preset; returns the value the host confirmed. */
    fun setPermission(sessionId: String, preset: String): String {
        val value = rpc("permissionPresets/set", buildJsonObject {
            putJsonObject("request") {
                put("sessionId", sessionId)
                put("preset", preset)
            }
        })
        return value.jsonObject["currentValue"]?.jsonPrimitive?.contentOrNull ?: preset
    }

    /** All settings namespaces with their effective value JSON (raw string) and revision. */
    fun settingsDescribe(): SettingsSnapshot {
        val value = rpc("settings/describe", buildJsonObject {})
        return parseSettingsSnapshot(value)
    }

    /** Replace one settings namespace's section (advanced full-value edit). */
    fun settingsReplace(ns: String, section: JsonObject, expectedRevision: Int) {
        rpc("settings/replace", buildJsonObject {
            put("ns", ns)
            put("section", section)
            put("expectedRevision", expectedRevision)
        })
    }
}

/** Returns a warning string if [rawVersion] reports a pre-0.2 DSH host, else null. */
fun checkHostCompatibility(rawVersion: String?): String? {
    val clean = rawVersion?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = Regex("""^v?(\d+)\.(\d+)(?:\.\d+)?""").find(clean) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    return if (major == 0 && minor < 2) {
        "Host reports DSH $clean — Aera 1.0 expects DSH 0.2+."
    } else {
        null
    }
}

/** Small helper used by the UI: a brand-new session with this client's cwd semantics. */
fun DshClient.newSession(cwd: String): String =
    rpc("session/create", buildJsonObject {
        putJsonObject("request") { put("cwd", cwd) }
    }).jsonObject["sessionId"]!!.jsonPrimitive.content

internal fun sessionCreateArgs(cwd: String?, agentPreset: String?): JsonObject = buildJsonObject {
    putJsonObject("request") {
        if (!cwd.isNullOrBlank()) put("cwd", cwd.trim())
        if (!agentPreset.isNullOrBlank()) put("agentPreset", agentPreset)
    }
}

internal fun sessionRenameArgs(sessionId: String, title: String): JsonObject = buildJsonObject {
    putJsonObject("request") {
        put("sessionId", sessionId)
        put("title", title)
    }
}

internal fun sessionForkArgs(sessionId: String, atSeq: Long): JsonObject = buildJsonObject {
    putJsonObject("request") {
        put("sessionId", sessionId)
        put("atSeq", atSeq)
    }
}

internal fun workspaceArchiveSessionArgs(sessionId: String, stopActivity: Boolean): JsonObject = buildJsonObject {
    putJsonObject("request") {
        put("sessionId", sessionId)
        put("stopActivity", stopActivity)
    }
}

internal class ProgressRequestBody(
    private val bytes: ByteArray,
    private val contentTypeValue: MediaType,
    private val onProgress: (Long, Long) -> Unit,
) : RequestBody() {
    override fun contentType(): MediaType = contentTypeValue
    override fun contentLength(): Long = bytes.size.toLong()

    override fun writeTo(sink: BufferedSink) {
        val chunk = 32 * 1024
        var offset = 0
        var lastReport = 0L
        while (offset < bytes.size) {
            val count = minOf(chunk, bytes.size - offset)
            sink.write(bytes, offset, count)
            offset += count
            if (offset - lastReport >= 128 * 1024 || offset == bytes.size) {
                lastReport = offset.toLong()
                onProgress(lastReport, bytes.size.toLong())
            }
        }
        if (bytes.isEmpty()) onProgress(0L, 0L)
    }
}

internal data class RpcReply(
    val value: JsonElement,
    val attachments: Map<String, ByteArray> = emptyMap(),
) {
    fun bytesAt(vararg path: String): ByteArray? = attachments[path.joinToString("\u0000")]
}

private val rpcWireJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun parseRpcReply(method: String, body: ResponseBody): RpcReply {
    val contentType = body.contentType()?.toString().orEmpty()
    return if (contentType.startsWith("multipart/", ignoreCase = true)) {
        parseMultipartRpcReply(method, body)
    } else {
        decodeRpcReplyJson(method, body.string())
    }
}

private fun decodeRpcReplyJson(method: String, text: String): RpcReply {
    val root = runCatching { rpcWireJson.parseToJsonElement(text).jsonObject }.getOrNull()
        ?: throw DshException("$method: malformed response")
    val result = root["result"] as? JsonObject ?: throw DshException("$method: malformed response")
    return decodeRpcResult(method, result, emptyMap())
}

private fun parseMultipartRpcReply(method: String, body: ResponseBody): RpcReply {
    var metadata: ByteArray? = null
    val parts = linkedMapOf<String, ByteArray>()
    MultipartReader(body).use { reader ->
        while (true) {
            val part = reader.nextPart() ?: break
            val disposition = part.headers["content-disposition"].orEmpty()
            val name = Regex("""(?:^|;\s*)name=(?:"([^"]+)"|([^;\s]+))""").find(disposition)
                ?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
            val bytes = part.body.readByteArray()
            part.close()
            if (name == "metadata") metadata = bytes else if (name != null) parts[name] = bytes
        }
    }
    val metadataText = metadata?.toString(Charsets.UTF_8)
        ?: throw DshException("$method: malformed multipart response")
    val root = runCatching { rpcWireJson.parseToJsonElement(metadataText).jsonObject }.getOrNull()
        ?: throw DshException("$method: malformed response")
    val result = root["result"] as? JsonObject ?: throw DshException("$method: malformed response")
    return decodeRpcResult(method, result, parts)
}

private fun decodeRpcResult(method: String, result: JsonObject, parts: Map<String, ByteArray>): RpcReply {
    if (result["ok"]?.jsonPrimitive?.booleanOrNull != true) {
        val message = result["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        throw DshException("$method: ${message ?: "gateway error"}")
    }
    val attachments = mutableMapOf<String, ByteArray>()
    (result["attachments"] as? JsonArray)?.forEach { element ->
        val attachment = element as? JsonObject ?: return@forEach
        val path = attachment["path"]?.jsonArray
            ?.joinToString("\u0000") { it.jsonPrimitive.content }
            ?: return@forEach
        val part = attachment["part"]?.jsonPrimitive?.contentOrNull ?: return@forEach
        parts[part]?.let { attachments[path] = it }
    }
    return RpcReply(result["value"] ?: JsonNull, attachments)
}
