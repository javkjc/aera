package com.zeren.aera.ui.dialogs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.computeFitContentRect
import kotlin.math.hypot

@Composable
internal fun DesktopCursorAndRippleOverlay(
    pointerFx: Float?,
    pointerFy: Float?,
    tapRipplePoint: Pair<Float, Float>?,
    tapRippleProgress: Float,
    imageWidth: Float,
    imageHeight: Float,
    zoom: Float,
    markerColor: Color,
    ringColor: Color,
    tapRippleColor: Color,
) {
    if (pointerFx != null && pointerFy != null) {
        AnimatedDesktopCursor(
            pointerFx = pointerFx,
            pointerFy = pointerFy,
            tapRipplePoint = tapRipplePoint,
            tapRippleProgress = tapRippleProgress,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            zoom = zoom,
            markerColor = markerColor,
            ringColor = ringColor,
            tapRippleColor = tapRippleColor,
        )
    } else if (tapRipplePoint != null && tapRippleProgress < 1f) {
        Canvas(Modifier.fillMaxSize()) {
            val rect = computeFitContentRect(
                containerWidth = size.width,
                containerHeight = size.height,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
            )
            val invScale = 1f / zoom.coerceAtLeast(1f)
            val fade = (1f - tapRippleProgress).coerceIn(0f, 1f)
            val tapCenter = Offset(
                x = rect.left + tapRipplePoint.first * rect.width,
                y = rect.top + tapRipplePoint.second * rect.height,
            )
            drawCircle(
                color = tapRippleColor.copy(alpha = 0.25f * fade),
                radius = (4.dp.toPx() + 10.dp.toPx() * tapRippleProgress) * invScale,
                center = tapCenter,
            )
            drawCircle(
                color = tapRippleColor.copy(alpha = 0.85f * fade),
                radius = (6.dp.toPx() + 20.dp.toPx() * tapRippleProgress) * invScale,
                center = tapCenter,
                style = Stroke(width = 2.2.dp.toPx() * invScale),
            )
        }
    }
}

@Composable
internal fun AnimatedDesktopCursor(
    pointerFx: Float,
    pointerFy: Float,
    tapRipplePoint: Pair<Float, Float>?,
    tapRippleProgress: Float,
    imageWidth: Float,
    imageHeight: Float,
    zoom: Float,
    markerColor: Color,
    ringColor: Color,
    tapRippleColor: Color,
) {
    val animatedFx by animateFloatAsState(
        targetValue = pointerFx,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "pointerFx",
    )
    val animatedFy by animateFloatAsState(
        targetValue = pointerFy,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "pointerFy",
    )
    var prevFx by remember { mutableFloatStateOf(pointerFx) }
    var prevFy by remember { mutableFloatStateOf(pointerFy) }
    var trailStartFx by remember { mutableFloatStateOf(pointerFx) }
    var trailStartFy by remember { mutableFloatStateOf(pointerFy) }
    val pulseProgress = remember { Animatable(1f) }
    LaunchedEffect(pointerFx, pointerFy) {
        val dist = hypot((pointerFx - prevFx).toDouble(), (pointerFy - prevFy).toDouble()).toFloat()
        if (dist > 0.008f) {
            trailStartFx = prevFx
            trailStartFy = prevFy
            prevFx = pointerFx
            prevFy = pointerFy
            pulseProgress.snapTo(0f)
            pulseProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            )
        } else {
            prevFx = pointerFx
            prevFy = pointerFy
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val rect = computeFitContentRect(
            containerWidth = size.width,
            containerHeight = size.height,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
        )
        val invScale = 1f / zoom.coerceAtLeast(1f)
        val center = Offset(
            x = rect.left + animatedFx * rect.width,
            y = rect.top + animatedFy * rect.height,
        )
        val p = pulseProgress.value
        if (p < 1f) {
            val fade = (1f - p).coerceIn(0f, 1f)
            val trailStart = Offset(
                x = rect.left + trailStartFx * rect.width,
                y = rect.top + trailStartFy * rect.height,
            )
            val seg1 = Offset(
                x = trailStart.x + (center.x - trailStart.x) * 0.35f,
                y = trailStart.y + (center.y - trailStart.y) * 0.35f,
            )
            val seg2 = Offset(
                x = trailStart.x + (center.x - trailStart.x) * 0.7f,
                y = trailStart.y + (center.y - trailStart.y) * 0.7f,
            )
            drawLine(
                color = markerColor.copy(alpha = 0.16f * fade),
                start = trailStart,
                end = seg1,
                strokeWidth = 1.2.dp.toPx() * invScale,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = markerColor.copy(alpha = 0.34f * fade),
                start = seg1,
                end = seg2,
                strokeWidth = 2.2.dp.toPx() * invScale,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = markerColor.copy(alpha = 0.56f * fade),
                start = seg2,
                end = center,
                strokeWidth = 3.4.dp.toPx() * invScale,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = markerColor.copy(alpha = 0.65f * fade),
                radius = (9.dp.toPx() + 16.dp.toPx() * p) * invScale,
                center = center,
                style = Stroke(width = 2.dp.toPx() * invScale),
            )
        }
        drawCircle(color = ringColor, radius = 9.dp.toPx() * invScale, center = center)
        drawCircle(color = markerColor, radius = 6.dp.toPx() * invScale, center = center)

        if (tapRipplePoint != null && tapRippleProgress < 1f) {
            val tapFade = (1f - tapRippleProgress).coerceIn(0f, 1f)
            val tapCenter = Offset(
                x = rect.left + tapRipplePoint.first * rect.width,
                y = rect.top + tapRipplePoint.second * rect.height,
            )
            drawCircle(
                color = tapRippleColor.copy(alpha = 0.25f * tapFade),
                radius = (4.dp.toPx() + 10.dp.toPx() * tapRippleProgress) * invScale,
                center = tapCenter,
            )
            drawCircle(
                color = tapRippleColor.copy(alpha = 0.85f * tapFade),
                radius = (6.dp.toPx() + 20.dp.toPx() * tapRippleProgress) * invScale,
                center = tapCenter,
                style = Stroke(width = 2.2.dp.toPx() * invScale),
            )
        }
    }
}
