package com.zeren.aera.ui.dialogs

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zeren.aera.data.ComputerViewDefaults
import com.zeren.aera.data.DEFAULT_CV_REFRESH_PRESET
import com.zeren.aera.data.DesktopInput
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.clampDesktopPan
import com.zeren.aera.data.formatDesktopFrameAge
import com.zeren.aera.data.mapZoomedTapToDesktopFraction
import com.zeren.aera.effortDisplayName
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Full-screen dialog streaming DSH's live desktop view (`The whole desktop`).
 *
 * Design notes matching the host contract:
 * - Single stream per device; pauses on Hide/dismiss or Android `ON_STOP` (background/screen off).
 * - Uses 850 ms preview cadence for cellular/Tailscale efficiency; switches to 360 ms while Live
 *   or CUA is active and 320 ms while Take over is active (scaled by [refreshPreset]).
 * - Supports pinch-to-zoom + pan (`1x..4x`) with inverse-mapped tap coordinates, landscape toggle,
 *   and a unified top-center Live notch pill overlay in both portrait and landscape.
 * - Take over requires explicit confirmation, warns that the host guard is per-session (not a
 *   global lock), and auto-releases when backgrounded or closed.
 */
@Composable
fun ComputerViewDialog(
    client: DshClient,
    sessionId: String,
    connected: Boolean = true,
    liveActive: Boolean = false,
    computerUseActive: Boolean = false,
    refreshPreset: String = DEFAULT_CV_REFRESH_PRESET,
    reasoningEffort: String? = null,
    availableReasoningEfforts: List<String> = emptyList(),
    onSelectReasoningEffort: ((String) -> Unit)? = null,
    activityLabel: String? = null,
    activityDetail: String? = null,
    liveCaption: String? = null,
    noticeBanner: (@Composable () -> Unit)? = null,
    voiceOverlay: (@Composable () -> Unit)? = null,
    onActiveAppChanged: ((String) -> Unit)? = null,
    onStreamError: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val activity = remember(context) { context.findActivity() }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    var landscapeForced by remember { mutableStateOf(false) }
    DisposableEffect(activity) {
        onDispose {
            if (landscapeForced) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    var isForeground by remember { mutableStateOf(true) }

    var takenOver by remember { mutableStateOf(false) }
    var ownedTakeover by remember { mutableStateOf(false) }
    var takeoverBusy by remember { mutableStateOf(false) }
    var showTakeoverConfirm by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    var inputStatus by remember { mutableStateOf<String?>(null) }

    var activityExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(activityLabel) {
        if (activityLabel.isNullOrBlank()) activityExpanded = false
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var tapRipplePoint by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var tapRippleSeq by remember { mutableIntStateOf(0) }
    val tapRippleProgress = remember { Animatable(1f) }
    LaunchedEffect(tapRippleSeq) {
        if (tapRippleSeq == 0) return@LaunchedEffect
        tapRippleProgress.snapTo(0f)
        tapRippleProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
        )
    }

    // Ticker for live Age readout.
    LaunchedEffect(Unit) {
        while (isActive) {
            nowMs = System.currentTimeMillis()
            delay(250)
        }
    }

    fun releaseTakeoverIfOwned() {
        if (!ownedTakeover) return
        ownedTakeover = false
        takenOver = false
        // Must outlive composition disposal so closing the dialog never cancels DELETE takeover.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                withTimeoutOrNull(5_000L) {
                    client.setComputerViewTakeover(sessionId, active = false)
                }
            }
        }
    }

    // Pause stream & auto-release takeover when the app goes to background or screen turns off.
    DisposableEffect(lifecycleOwner, sessionId) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isForeground = true
                Lifecycle.Event.ON_STOP -> {
                    isForeground = false
                    releaseTakeoverIfOwned()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releaseTakeoverIfOwned()
        }
    }

    // Poll takeover state every 3 s while visible and connected.
    LaunchedEffect(sessionId, isForeground, connected) {
        if (!isForeground || !connected) return@LaunchedEffect
        while (isActive) {
            val active = withContext(Dispatchers.IO) {
                runCatching { client.getComputerViewTakeover(sessionId) }.getOrNull()
            }
            if (active != null) {
                takenOver = active
                if (!active) ownedTakeover = false
            }
            delay(ComputerViewDefaults.TAKEOVER_POLL_MS)
        }
    }

    val streamState = rememberComputerViewStreamState(
        client = client,
        sessionId = sessionId,
        connected = connected,
        isForeground = isForeground,
        takenOver = takenOver,
        liveActive = liveActive,
        computerUseActive = computerUseActive,
        refreshPreset = refreshPreset,
        onStreamError = onStreamError,
    )
    LaunchedEffect(streamState.frameApp) {
        onActiveAppChanged?.invoke(streamState.frameApp)
    }

    fun sendInput(input: DesktopInput, statusLabel: String) {
        scope.launch(Dispatchers.IO) {
            val result = runCatching { client.sendComputerViewInput(sessionId, input) }
            withContext(Dispatchers.Main) {
                inputStatus = result.fold(
                    onSuccess = { statusLabel },
                    onFailure = { "Input failed: ${it.message ?: it.javaClass.simpleName}" },
                )
            }
        }
    }

    fun toggleTakeover() {
        if (takenOver) {
            takeoverBusy = true
            scope.launch(Dispatchers.IO) {
                val res = runCatching { client.setComputerViewTakeover(sessionId, active = false) }
                withContext(Dispatchers.Main) {
                    takeoverBusy = false
                    res.onSuccess {
                        takenOver = it
                        if (!it) {
                            ownedTakeover = false
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        inputStatus = "Released desktop control"
                    }.onFailure {
                        inputStatus = "Release failed: ${it.message ?: "error"}"
                    }
                }
            }
        } else {
            showTakeoverConfirm = true
        }
    }

    fun submitInputText() {
        val payload = inputText
        if (payload.isNotEmpty()) {
            inputText = ""
            sendInput(DesktopInput.Text(payload), "Sent ${payload.length} chars")
        }
    }

    LaunchedEffect(isLandscape) {
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    BackHandler {
        releaseTakeoverIfOwned()
        onDismiss()
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = DshPalette.Ink,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
        ) {
                // Header (slimmer in landscape so the 16:9 desktop gets maximum height)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = if (isLandscape) 4.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    streamState.paused -> DshPalette.TextMuted
                                    streamState.reconnectingStream -> DshPalette.Warning
                                    streamState.streamError != null -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = streamState.frameApp,
                        style = (if (isLandscape) DshType.TitleSmall else DshType.Title).copy(
                            color = DshPalette.Text,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (availableReasoningEfforts.isNotEmpty() && onSelectReasoningEffort != null) {
                        var effortMenuExpanded by remember { mutableStateOf(false) }
                        val currentEffortLabel = reasoningEffort
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?.lowercase()
                            ?: availableReasoningEfforts.first().lowercase()
                        Box {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = DshPalette.SurfaceHigh,
                                border = BorderStroke(1.dp, DshPalette.Outline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { effortMenuExpanded = true },
                            ) {
                                Text(
                                    text = "Think: $currentEffortLabel",
                                    style = DshType.Caption.copy(
                                        color = DshPalette.Text,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = effortMenuExpanded,
                                onDismissRequest = { effortMenuExpanded = false },
                            ) {
                                availableReasoningEfforts.forEach { effort ->
                                    val selected = effort.equals(reasoningEffort, ignoreCase = true)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (selected) "${effortDisplayName(effort)} ✓" else effortDisplayName(effort),
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (selected) DshPalette.Amber else DshPalette.Text,
                                            )
                                        },
                                        onClick = {
                                            effortMenuExpanded = false
                                            onSelectReasoningEffort(effort)
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    OutlinedButton(
                        onClick = { toggleTakeover() },
                        enabled = connected && !takeoverBusy,
                        colors = if (takenOver) {
                            ButtonDefaults.outlinedButtonColors(
                                containerColor = DshPalette.AmberContainer,
                                contentColor = DshPalette.Amber,
                            )
                        } else {
                            ButtonDefaults.outlinedButtonColors()
                        },
                        border = BorderStroke(
                            1.dp,
                            if (takenOver) DshPalette.Amber.copy(alpha = 0.6f) else DshPalette.Outline,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp),
                    ) {
                        Text(
                            text = if (takenOver) "Release" else "Take over",
                            fontSize = 12.sp,
                            fontWeight = if (takenOver) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    if (activity != null) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (isLandscape) {
                                    landscapeForced = false
                                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                } else {
                                    landscapeForced = true
                                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                }
                            },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ScreenRotation,
                                contentDescription = if (isLandscape) "Return to portrait" else "Rotate to landscape",
                                tint = DshPalette.Text,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            streamState.togglePaused()
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = if (streamState.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = if (streamState.paused) "Resume view" else "Pause view",
                            tint = DshPalette.Text,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            releaseTakeoverIfOwned()
                            onDismiss()
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Hide view",
                            tint = DshPalette.Text,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                HorizontalDivider(color = DshPalette.Divider)

                // Main desktop viewport with pinch-to-zoom, pan, and zoomed tap mapping
                val currentFrame = streamState.decodedFrame
                val hasBitmap = currentFrame != null
                val latestImageWidth by rememberUpdatedState(currentFrame?.width?.toFloat() ?: 0f)
                val latestImageHeight by rememberUpdatedState(currentFrame?.height?.toFloat() ?: 0f)
                val latestZoom by rememberUpdatedState(zoom)
                val latestPanX by rememberUpdatedState(panX)
                val latestPanY by rememberUpdatedState(panY)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .background(DshPalette.Surface)
                        .onSizeChanged { newSize ->
                            containerSize = newSize
                            val (cx, cy) = clampDesktopPan(panX, panY, zoom, newSize.width.toFloat(), newSize.height.toFloat())
                            panX = cx
                            panY = cy
                        }
                        .pointerInput(hasBitmap, containerSize) {
                            if (!hasBitmap) return@pointerInput
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                val (cx, cy) = clampDesktopPan(
                                    panX = panX + pan.x,
                                    panY = panY + pan.y,
                                    zoom = nextZoom,
                                    containerWidth = containerSize.width.toFloat(),
                                    containerHeight = containerSize.height.toFloat(),
                                )
                                zoom = nextZoom
                                panX = cx
                                panY = cy
                            }
                        }
                        .pointerInput(takenOver, hasBitmap, containerSize) {
                            if (!hasBitmap) return@pointerInput
                            detectTapGestures(
                                onDoubleTap = if (!takenOver) {
                                    {
                                        if (latestZoom > 1.05f) {
                                            zoom = 1f
                                            panX = 0f
                                            panY = 0f
                                        } else {
                                            zoom = 2.2f
                                        }
                                    }
                                } else null,
                                onTap = { offset ->
                                    if (!takenOver) return@detectTapGestures
                                    val imgW = latestImageWidth
                                    val imgH = latestImageHeight
                                    if (imgW <= 0f || imgH <= 0f) return@detectTapGestures
                                    val mapped = mapZoomedTapToDesktopFraction(
                                        tapX = offset.x,
                                        tapY = offset.y,
                                        containerWidth = containerSize.width.toFloat(),
                                        containerHeight = containerSize.height.toFloat(),
                                        imageWidth = imgW,
                                        imageHeight = imgH,
                                        zoom = latestZoom,
                                        panX = latestPanX,
                                        panY = latestPanY,
                                    )
                                    if (mapped != null) {
                                        tapRipplePoint = mapped
                                        tapRippleSeq++
                                        sendInput(
                                            DesktopInput.Tap(mapped.first, mapped.second),
                                            "Tapped (${"%.2f".format(mapped.first)}, ${"%.2f".format(mapped.second)})",
                                        )
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (currentFrame != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = zoom,
                                    scaleY = zoom,
                                    translationX = panX,
                                    translationY = panY,
                                ),
                        ) {
                            Image(
                                bitmap = currentFrame.imageBitmap,
                                contentDescription = "Live desktop view",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (containerSize.width > 0 && containerSize.height > 0) {
                                DesktopCursorAndRippleOverlay(
                                    pointerFx = streamState.pointerFx,
                                    pointerFy = streamState.pointerFy,
                                    tapRipplePoint = tapRipplePoint,
                                    tapRippleProgress = tapRippleProgress.value,
                                    imageWidth = currentFrame.width.toFloat(),
                                    imageHeight = currentFrame.height.toFloat(),
                                    zoom = zoom,
                                    markerColor = MaterialTheme.colorScheme.primary,
                                    ringColor = DshPalette.Text,
                                    tapRippleColor = DshPalette.Amber,
                                )
                            }
                        }
                    } else if (!connected) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DshPalette.SurfaceRaised,
                            border = BorderStroke(1.dp, DshPalette.Warning.copy(alpha = 0.45f)),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp,
                                    color = DshPalette.Warning,
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Reconnecting to DSH…",
                                    style = DshType.TitleSmall.copy(color = DshPalette.Text),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Desktop capture resumes automatically once connected.",
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                )
                            }
                        }
                    } else if (streamState.paused) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DshPalette.SurfaceRaised,
                            border = BorderStroke(1.dp, DshPalette.Divider),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Pause,
                                    contentDescription = null,
                                    tint = DshPalette.TextMuted,
                                    modifier = Modifier.size(24.dp),
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "View paused",
                                    style = DshType.TitleSmall.copy(color = DshPalette.Text),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Tap play above to resume live frames.",
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                )
                            }
                        }
                    } else if (streamState.waitingForFirstFrame && (streamState.streamError == null || streamState.reconnectingStream)) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DshPalette.SurfaceRaised,
                            border = BorderStroke(1.dp, DshPalette.Divider),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.5.dp,
                                    color = if (streamState.reconnectingStream) DshPalette.Warning else MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = if (streamState.reconnectingStream) "Reconnecting stream…" else "Starting desktop capture…",
                                    style = DshType.TitleSmall.copy(color = DshPalette.Text),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (streamState.reconnectingStream) {
                                        "Trying again automatically."
                                    } else {
                                        "First frame usually takes 3–5 seconds."
                                    },
                                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DshPalette.SurfaceRaised,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            ) {
                                Text(
                                    text = streamState.streamError ?: "No frame received.",
                                    style = DshType.BodySmall.copy(color = MaterialTheme.colorScheme.error),
                                )
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(onClick = { streamState.retry() }) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry")
                                }
                            }
                        }
                    }

                    // Top-center floating MacBook-style Live notch pill in both portrait and landscape
                    if (voiceOverlay != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 8.dp, start = 12.dp, end = 12.dp),
                        ) {
                            voiceOverlay()
                        }
                    }

                    // 1-tap zoom reset badge and tappable live activity status pill + peek card
                    if (zoom > 1.05f || !activityLabel.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(
                                    top = if (!isLandscape && voiceOverlay != null) 54.dp else 8.dp,
                                    start = 8.dp,
                                    end = 8.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (zoom > 1.05f) {
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            zoom = 1f
                                            panX = 0f
                                            panY = 0f
                                        },
                                    shape = RoundedCornerShape(50),
                                    color = DshPalette.Ink.copy(alpha = 0.84f),
                                    border = BorderStroke(1.dp, DshPalette.Outline),
                                ) {
                                    Text(
                                        text = "${"%.1f".format(zoom)}x · Reset",
                                        style = DshType.Caption.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            if (!activityLabel.isNullOrBlank()) {
                                val canExpand = !activityDetail.isNullOrBlank()
                                Surface(
                                    modifier = Modifier
                                        .widthIn(
                                            max = if (isLandscape && voiceOverlay != null) 180.dp else 260.dp,
                                        )
                                        .clip(RoundedCornerShape(50))
                                        .then(
                                            if (canExpand) {
                                                Modifier.clickable { activityExpanded = !activityExpanded }
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    shape = RoundedCornerShape(50),
                                    color = DshPalette.Ink.copy(alpha = 0.84f),
                                    border = BorderStroke(1.dp, DshPalette.Outline),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(10.dp),
                                            strokeWidth = 1.5.dp,
                                            color = DshPalette.Amber,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = activityLabel,
                                            style = DshType.Caption.copy(
                                                color = DshPalette.Text,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (activityExpanded && !activityDetail.isNullOrBlank()) {
                                    Surface(
                                        modifier = Modifier
                                            .widthIn(max = if (isLandscape) 320.dp else 280.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { activityExpanded = false },
                                        shape = RoundedCornerShape(12.dp),
                                        color = DshPalette.Ink.copy(alpha = 0.90f),
                                        border = BorderStroke(1.dp, DshPalette.Outline),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Text(
                                                text = activityDetail,
                                                style = DshType.Caption.copy(color = DshPalette.TextSecondary),
                                                maxLines = 4,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Collapse activity detail",
                                                tint = DshPalette.TextMuted,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!liveCaption.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .widthIn(max = 520.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = DshPalette.Ink.copy(alpha = 0.84f),
                            border = BorderStroke(1.dp, DshPalette.Outline.copy(alpha = 0.7f)),
                        ) {
                            Text(
                                text = liveCaption,
                                style = DshType.BodySmall.copy(color = DshPalette.Text),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }

                // Inline error strip when a frame exists but stream errored
                if (currentFrame != null && streamState.streamError != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(DshPalette.SurfaceHigh)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = streamState.streamError ?: "",
                            style = DshType.Caption.copy(
                                color = if (streamState.reconnectingStream) DshPalette.Warning else MaterialTheme.colorScheme.error,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { streamState.retry() }) {
                            Text("Retry", fontSize = 12.sp)
                        }
                    }
                }

                // Gatekeeper notices / held voice transcript actions (never hidden behind overlay)
                noticeBanner?.invoke()

                val ageMs = streamState.frameReceivedAtMs?.let { (nowMs - it).coerceAtLeast(0L) }
                val stale = !streamState.paused && ageMs != null && ageMs > ComputerViewDefaults.STALE_FRAME_WARN_MS
                if (!isLandscape || !inputStatus.isNullOrBlank() || stale) {
                    HorizontalDivider(color = DshPalette.Divider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = buildString {
                                if (!streamState.paused) {
                                    streamState.measuredFps?.let { fps ->
                                        append("%.1f fps · ".format(Locale.US, fps))
                                    }
                                }
                                append("Age: ")
                                append(formatDesktopFrameAge(ageMs))
                                append(" · ")
                                append(if (streamState.paused) "paused" else "${streamState.frameMs} ms")
                                if (stale) append(" · stale")
                            },
                            style = DshType.Caption.copy(
                                color = if (stale) MaterialTheme.colorScheme.error else DshPalette.TextMuted
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!inputStatus.isNullOrBlank()) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = inputStatus!!,
                                style = DshType.Caption.copy(
                                    color = if (inputStatus!!.startsWith("Input failed") || inputStatus!!.startsWith("Take over failed") || inputStatus!!.startsWith("Release failed")) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        DshPalette.TextSecondary
                                    }
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                // Compact remote input controls (visible only while Take over is active)
                if (takenOver) {
                    Surface(color = DshPalette.SurfaceHigh, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = inputText,
                                    onValueChange = {
                                        if (it.length <= ComputerViewDefaults.MAX_TEXT_LENGTH) inputText = it
                                    },
                                    placeholder = { Text("Type text for focused window…", fontSize = 13.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { submitInputText() }),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(6.dp))
                                IconButton(
                                    onClick = { submitInputText() },
                                    enabled = inputText.isNotEmpty(),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send text",
                                        tint = if (inputText.isNotEmpty()) MaterialTheme.colorScheme.primary else DshPalette.TextMuted,
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    "Enter" to "enter",
                                    "Backspace" to "backspace",
                                    "Tab" to "tab",
                                    "Esc" to "escape",
                                    "Del" to "delete",
                                    "←" to "left",
                                    "↑" to "up",
                                    "↓" to "down",
                                    "→" to "right",
                                ).forEach { (label, key) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { sendInput(DesktopInput.Key(key), "Key: $key") },
                                        label = { Text(label, fontSize = 12.sp) },
                                        modifier = Modifier.height(30.dp),
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }

    if (showTakeoverConfirm) {
        AlertDialog(
            onDismissRequest = { showTakeoverConfirm = false },
            title = { Text("Take over desktop?") },
            text = {
                Text(
                    "Taps and text will be sent to the desktop and focused window. " +
                        "The host guard blocks new computer-use calls only for this session — it is not a global lock " +
                        "and will not cancel an in-flight action. Control releases automatically if you close " +
                        "this view or background the app."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showTakeoverConfirm = false
                    takeoverBusy = true
                    scope.launch(Dispatchers.IO) {
                        val res = runCatching { client.setComputerViewTakeover(sessionId, active = true) }
                        withContext(Dispatchers.Main) {
                            takeoverBusy = false
                            res.onSuccess {
                                takenOver = it
                                ownedTakeover = it
                                if (it) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                inputStatus = if (it) "Take over active" else "Take over unavailable"
                            }.onFailure {
                                inputStatus = "Take over failed: ${it.message ?: "error"}"
                            }
                        }
                    }
                }) {
                    Text("Take over")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTakeoverConfirm = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}
