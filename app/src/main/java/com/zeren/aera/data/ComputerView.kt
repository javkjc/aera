package com.zeren.aera.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Base64
import kotlin.math.min

/**
 * Pure-Kotlin wire contract & geometry helpers for DSH's live desktop view plugin
 * (see `docs/COMPUTER_USE_PLUGIN.md`).
 *
 * Routes (all `auth: 'required'`, cookie-authenticated via the live `/connect` peer):
 * - GET  /api/live-desktop-view/capture?session=<id>&frameMs=<ms>&maxFrames=<n>  (NDJSON)
 * - GET|POST|DELETE /api/live-desktop-view/takeover?session=<id>
 * - POST /api/live-desktop-view/input?session=<id>
 */
object ComputerViewDefaults {
    /** Preview cadence recommended for idle Tailscale/cellular viewing. */
    const val PREVIEW_FRAME_MS = 850
    /** Smooth cadence used when Live mode or a computer-use tool call is actively running. */
    const val ACTIVE_WATCH_FRAME_MS = 360
    /** Fastest cadence used while Take over is active and the dialog is visible. */
    const val CONTROL_FRAME_MS = 320
    const val DEFAULT_MAX_FRAMES = 14400
    const val STALE_FRAME_WARN_MS = 5_000L
    const val TAKEOVER_POLL_MS = 3_000L
    const val MAX_TEXT_LENGTH = 2_000
    const val MAX_BACKSPACES = 100
    const val MAX_STREAM_RECONNECT_ATTEMPTS = 5

    val ALLOWED_KEYS = setOf(
        "enter",
        "backspace",
        "tab",
        "escape",
        "delete",
        "up",
        "down",
        "left",
        "right",
        "home",
        "end",
    )
}

const val CV_REFRESH_SMOOTH = "smooth"
const val CV_REFRESH_BALANCED = "balanced"
const val CV_REFRESH_SAVER = "saver"
const val DEFAULT_CV_REFRESH_PRESET = CV_REFRESH_BALANCED

fun normalizeComputerViewRefreshPreset(raw: String?): String = when (raw?.trim()?.lowercase()) {
    CV_REFRESH_SMOOTH -> CV_REFRESH_SMOOTH
    CV_REFRESH_SAVER -> CV_REFRESH_SAVER
    else -> DEFAULT_CV_REFRESH_PRESET
}

/**
 * Pick the optimal desktop capture interval for the active state and selected [preset]:
 * - `smooth`: takenOver `160`, active `180`, preview `600`
 * - `balanced`: takenOver `320`, active `360`, preview `850`
 * - `saver`: takenOver `500`, active `850`, preview `1400`
 */
fun selectComputerViewFrameMs(
    takenOver: Boolean,
    liveActive: Boolean,
    computerUseActive: Boolean,
    preset: String = DEFAULT_CV_REFRESH_PRESET,
): Int = when (normalizeComputerViewRefreshPreset(preset)) {
    CV_REFRESH_SMOOTH -> when {
        takenOver -> 160
        liveActive || computerUseActive -> 180
        else -> 600
    }
    CV_REFRESH_SAVER -> when {
        takenOver -> 500
        liveActive || computerUseActive -> 850
        else -> 1400
    }
    else -> when {
        takenOver -> ComputerViewDefaults.CONTROL_FRAME_MS
        liveActive || computerUseActive -> ComputerViewDefaults.ACTIVE_WATCH_FRAME_MS
        else -> ComputerViewDefaults.PREVIEW_FRAME_MS
    }
}

/** Compute live measured FPS from a rolling window of frame arrival timestamps (`null` when `< 2` frames). */
fun computeComputerViewFps(timestampsMs: Collection<Long>): Float? {
    if (timestampsMs.size < 2) return null
    val spanMs = timestampsMs.last() - timestampsMs.first()
    if (spanMs <= 0L) return null
    return (timestampsMs.size - 1) * 1000f / spanMs.toFloat()
}

data class ComputerViewFrame(
    val jpegBytes: ByteArray,
    val app: String,
    val sentAtMs: Long,
    val receivedAtMs: Long,
    val pointerFx: Float? = null,
    val pointerFy: Float? = null,
)

sealed interface ComputerViewEvent {
    data class Frame(val frame: ComputerViewFrame) : ComputerViewEvent
    data class Error(val reason: String, val fatal: Boolean = false) : ComputerViewEvent
}

sealed interface DesktopInput {
    data class Tap(val fx: Float, val fy: Float) : DesktopInput
    data class Text(val text: String) : DesktopInput
    data class Key(val key: String) : DesktopInput
    data class Backspaces(val count: Int) : DesktopInput
}

data class ContentRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

private val computerViewJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * Parse one NDJSON line from `/api/live-desktop-view/capture`.
 * Returns `null` for blank/unrecognized/malformed lines so the stream reader stays resilient.
 */
fun parseComputerViewLine(line: String, receivedAtMs: Long): ComputerViewEvent? {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return null
    val obj = runCatching { computerViewJson.parseToJsonElement(trimmed).jsonObject }.getOrNull()
        ?: return null
    return when (obj["kind"]?.jsonPrimitive?.contentOrNull) {
        "frame" -> {
            val encoded = obj["data"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
                ?: return null
            val bytes = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            val app = obj["app"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: "The whole desktop"
            val sentAtMs = obj["at"]?.jsonPrimitive?.longOrNull ?: receivedAtMs
            val pointerObj = obj["pointer"] as? JsonObject
            val pfx = pointerObj?.get("fx")?.jsonPrimitive?.doubleOrNull
                ?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f)
            val pfy = pointerObj?.get("fy")?.jsonPrimitive?.doubleOrNull
                ?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f)
            ComputerViewEvent.Frame(
                ComputerViewFrame(
                    jpegBytes = bytes,
                    app = app,
                    sentAtMs = sentAtMs,
                    receivedAtMs = receivedAtMs,
                    pointerFx = if (pfx != null && pfy != null) pfx else null,
                    pointerFy = if (pfx != null && pfy != null) pfy else null,
                )
            )
        }
        "error" -> {
            val reason = obj["reason"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: "Capture error"
            val fatal = obj["fatal"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: false
            ComputerViewEvent.Error(reason = reason, fatal = fatal)
        }
        else -> null
    }
}

/** Validate and encode a [DesktopInput] payload for `POST /api/live-desktop-view/input`. */
fun encodeDesktopInput(input: DesktopInput): JsonObject = when (input) {
    is DesktopInput.Tap -> {
        require(input.fx.isFinite() && input.fy.isFinite()) { "Tap coordinates must be finite" }
        buildJsonObject {
            put("kind", "tap")
            put("fx", input.fx.coerceIn(0f, 1f).toDouble())
            put("fy", input.fy.coerceIn(0f, 1f).toDouble())
        }
    }
    is DesktopInput.Text -> {
        require(input.text.isNotEmpty() && input.text.length <= ComputerViewDefaults.MAX_TEXT_LENGTH) {
            "Text length must be 1..${ComputerViewDefaults.MAX_TEXT_LENGTH}"
        }
        buildJsonObject {
            put("kind", "text")
            put("text", input.text)
        }
    }
    is DesktopInput.Key -> {
        val normalized = input.key.trim().lowercase()
        require(normalized in ComputerViewDefaults.ALLOWED_KEYS) { "Unsupported key: $normalized" }
        buildJsonObject {
            put("kind", "key")
            put("key", normalized)
        }
    }
    is DesktopInput.Backspaces -> {
        require(input.count in 1..ComputerViewDefaults.MAX_BACKSPACES) {
            "Backspace count must be 1..${ComputerViewDefaults.MAX_BACKSPACES}"
        }
        buildJsonObject {
            put("kind", "backspaces")
            put("count", input.count)
        }
    }
}

/** Compute the rendered rectangle of an image scaled with `ContentScale.Fit` inside a container. */
fun computeFitContentRect(
    containerWidth: Float,
    containerHeight: Float,
    imageWidth: Float,
    imageHeight: Float,
): ContentRect {
    if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0f || imageHeight <= 0f) {
        return ContentRect(0f, 0f, 0f, 0f)
    }
    val scale = min(containerWidth / imageWidth, containerHeight / imageHeight)
    val drawnWidth = imageWidth * scale
    val drawnHeight = imageHeight * scale
    val left = (containerWidth - drawnWidth) / 2f
    val top = (containerHeight - drawnHeight) / 2f
    return ContentRect(left = left, top = top, width = drawnWidth, height = drawnHeight)
}

/**
 * Map a touch point inside the image container into virtual-desktop fractional coordinates.
 * Returns `null` when the tap falls in the letterbox margin outside [rect].
 */
fun mapTapToDesktopFraction(tapX: Float, tapY: Float, rect: ContentRect): Pair<Float, Float>? {
    if (rect.width <= 0f || rect.height <= 0f) return null
    val fx = (tapX - rect.left) / rect.width
    val fy = (tapY - rect.top) / rect.height
    if (fx < 0f || fx > 1f || fy < 0f || fy > 1f) return null
    return fx.coerceIn(0f, 1f) to fy.coerceIn(0f, 1f)
}

/** Clamp pan offsets so the zoomed viewport never drifts completely off-screen. */
fun clampDesktopPan(
    panX: Float,
    panY: Float,
    zoom: Float,
    containerWidth: Float,
    containerHeight: Float,
): Pair<Float, Float> {
    if (zoom <= 1f || containerWidth <= 0f || containerHeight <= 0f) return 0f to 0f
    val maxX = ((zoom - 1f) * containerWidth) / 2f
    val maxY = ((zoom - 1f) * containerHeight) / 2f
    return panX.coerceIn(-maxX, maxX) to panY.coerceIn(-maxY, maxY)
}

/**
 * Invert `graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = panX, translationY = panY)`
 * around the container center and map the tap to Windows virtual-desktop `(fx, fy)` coordinates.
 */
fun mapZoomedTapToDesktopFraction(
    tapX: Float,
    tapY: Float,
    containerWidth: Float,
    containerHeight: Float,
    imageWidth: Float,
    imageHeight: Float,
    zoom: Float,
    panX: Float,
    panY: Float,
): Pair<Float, Float>? {
    if (zoom <= 0f || !zoom.isFinite()) return null
    val cx = containerWidth / 2f
    val cy = containerHeight / 2f
    val unzoomedX = (tapX - cx - panX) / zoom + cx
    val unzoomedY = (tapY - cy - panY) / zoom + cy
    val rect = computeFitContentRect(containerWidth, containerHeight, imageWidth, imageHeight)
    return mapTapToDesktopFraction(unzoomedX, unzoomedY, rect)
}

/** Format frame age cleanly for the footer (`—`, `450 ms`, `1.4 s`, `12 s`). */
fun formatDesktopFrameAge(ageMs: Long?): String {
    if (ageMs == null) return "—"
    val clamped = ageMs.coerceAtLeast(0L)
    return when {
        clamped < 1_000L -> "$clamped ms"
        clamped < 10_000L -> "%.1f s".format(clamped / 1000.0)
        else -> "${clamped / 1_000L} s"
    }
}

/** Exponential backoff (`1_000`, `2_000`, `4_000`, capped at `5_000` ms) for Computer View reconnects. */
fun computeComputerViewReconnectDelayMs(attempt: Int): Long {
    val shift = (attempt - 1).coerceIn(0, 3)
    return minOf(1_000L * (1L shl shift), 5_000L)
}

/** HTTP 401/404 require user re-auth or host setup and must not be auto-retried. */
fun isFatalComputerViewHttpStatus(statusCode: Int): Boolean =
    statusCode == 401 || statusCode == 404
