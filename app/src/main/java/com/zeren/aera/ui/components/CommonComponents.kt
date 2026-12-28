package com.zeren.aera

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.data.MuxPhase
import com.zeren.aera.data.MuxStatus
import com.zeren.aera.data.SessionRow
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlin.math.min

@Composable
internal fun PulsingDot(color: Color, size: Dp = 6.dp, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "active dot")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "active dot alpha",
    )
    Box(
        modifier.size(size).graphicsLayer { this.alpha = alpha }
            .clip(CircleShape).background(color),
    )
}

@Composable
internal fun DrawerNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (selected) DshPalette.Amber else DshPalette.TextSecondary
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (selected) DshPalette.Amber.copy(alpha = 0.12f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            style = DshType.TitleSmall.copy(
                color = tint,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
    }
}

@Composable
internal fun DrawerSessionItem(row: SessionRow, selected: Boolean, now: Long, onClick: () -> Unit) {
    val tint = if (selected) DshPalette.Amber else DshPalette.Text
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (selected) DshPalette.Amber.copy(alpha = 0.11f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                row.title.ifBlank { "Untitled" },
                fontSize = 13.sp, lineHeight = 18.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = tint,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (row.running) {
                PulsingDot(DshPalette.Success, 6.dp)
                Spacer(Modifier.width(4.dp))
            }
            Text(
                formatRelativeShort(row.lastActivityAt, now),
                style = DshType.Caption.copy(color = DshPalette.TextMuted.copy(alpha = 0.8f)),
            )
        }
    }
}

@Composable
internal fun DrawerConnectionFooter(
    host: String,
    connection: MuxStatus,
    settingsSelected: Boolean = false,
    onSettings: (() -> Unit)? = null,
) {
    val (label, tint) = when (connection.phase) {
        MuxPhase.OPEN -> "Connected" to DshPalette.Success
        MuxPhase.CONNECTING -> "Connecting…" to DshPalette.Amber
        MuxPhase.RECONNECTING -> "Reconnecting · attempt ${connection.attempt}" to DshPalette.Warning
        MuxPhase.AUTH_REQUIRED -> "Authentication required" to DshPalette.AuthDanger
        else -> "Offline" to DshPalette.TextMuted
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        HorizontalDivider(color = DshPalette.Divider)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
            Spacer(Modifier.width(7.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = DshType.Meta.copy(color = DshPalette.TextSecondary))
                Text(
                    host,
                    style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (onSettings != null) {
                Row(
                    Modifier.clip(RoundedCornerShape(50.dp))
                        .background(if (settingsSelected) DshPalette.Amber.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { onSettings() }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = null,
                        tint = if (settingsSelected) DshPalette.Amber else DshPalette.TextSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Settings",
                        style = DshType.Meta.copy(
                            color = if (settingsSelected) DshPalette.Amber else DshPalette.TextSecondary,
                            fontWeight = if (settingsSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
internal fun DrawerNewChatItem(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(DshPalette.Amber.copy(alpha = 0.10f))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "+ New chat",
            style = DshType.TitleSmall.copy(color = DshPalette.Amber, fontWeight = FontWeight.SemiBold),
        )
    }
}

internal fun drawerGroupLabel(atMs: Long, nowMs: Long): String {
    if (atMs <= 0L) return "Earlier"
    fun startOfDay(ms: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = ms
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
    val days = ((startOfDay(nowMs) - startOfDay(atMs)) / 86_400_000L).toInt()
    return when {
        days <= 0 -> "Today"
        days == 1 -> "Yesterday"
        days < 7 -> "This week"
        else -> "Earlier"
    }
}

@Composable
internal fun ConnectionPill(
    status: MuxStatus,
    onRetry: () -> Unit,
    onReauth: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (status.phase == MuxPhase.OPEN || status.phase == MuxPhase.IDLE) return
    val auth = status.phase == MuxPhase.AUTH_REQUIRED
    val tint = if (auth) DshPalette.AuthDanger else MaterialTheme.colorScheme.primary
    val label = when (status.phase) {
        MuxPhase.CONNECTING -> "Connecting to host…"
        MuxPhase.RECONNECTING -> status.message
            ?.takeIf { it.startsWith("Waiting for network") }
            ?: "Reconnecting… attempt ${status.attempt}"
        MuxPhase.AUTH_REQUIRED -> "Session expired — re-authenticate"
        MuxPhase.OPEN, MuxPhase.IDLE -> "Connected"
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp).heightIn(min = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (auth) {
                Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(14.dp), tint = tint)
            } else {
                CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = tint)
            }
            Spacer(Modifier.width(8.dp))
            Text(label, Modifier.weight(1f), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
            TextButton(
                onClick = if (auth) onReauth else onRetry,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.heightIn(min = 30.dp),
            ) { Text(if (auth) "Re-auth" else "Retry", fontSize = 11.sp) }
        }
    }
}

@Composable
internal fun DockIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    filled: Boolean = false,
    tint: Color = DshPalette.TextSecondary,
) {
    val background = when {
        filled && enabled -> DshPalette.Amber
        filled -> DshPalette.SurfaceHigh
        else -> Color.Transparent
    }
    val foreground = when {
        filled && enabled -> DshPalette.OnAmber
        filled -> DshPalette.TextMuted
        !enabled -> tint.copy(alpha = 0.38f)
        else -> tint
    }
    Box(
        Modifier.size(if (filled) 40.dp else 32.dp).clip(CircleShape).background(background)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            modifier = Modifier.size(if (filled) 19.dp else 18.dp),
            tint = foreground,
        )
    }
}

@Composable
internal fun PillChip(text: String, onClick: () -> Unit, icon: ImageVector? = null) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onClick() },
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun AttentionBanner(
    title: String,
    subtitle: String,
    actionLabel: String = "Open",
    onClick: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = DshPalette.AmberContainer,
        border = BorderStroke(1.dp, DshPalette.Amber.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(start = 12.dp, end = if (onDismiss != null) 4.dp else 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = DshPalette.Amber,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = DshType.Meta.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = DshType.Caption.copy(color = DshPalette.TextSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            TextButton(
                onClick = onClick,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.heightIn(min = 32.dp),
            ) {
                Text(
                    actionLabel,
                    style = DshType.Caption.copy(color = DshPalette.Amber, fontWeight = FontWeight.SemiBold),
                )
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        tint = DshPalette.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SessionSkeletonRow(
    titleWidthFraction: Float = 0.62f,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = DshPalette.SurfaceRaised,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(
                Modifier
                    .fillMaxWidth(titleWidthFraction)
                    .height(16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(DshPalette.SurfaceHigh),
            )
            Spacer(Modifier.height(11.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.88f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(DshPalette.SurfaceHigh),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.42f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(DshPalette.SurfaceHigh),
            )
        }
    }
}

