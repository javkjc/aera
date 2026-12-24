package com.zeren.aera

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType

/** Stays visible across app screens while a newer manifest version is waiting. */
@Composable
internal fun UpdateAvailableBanner(
    versionName: String,
    busy: Boolean,
    message: String?,
    onUpdate: () -> Unit,
) {
    Surface(
        color = DshPalette.SurfaceRaised,
        contentColor = DshPalette.Text,
        modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = DshPalette.Tertiary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Update available · v$versionName",
                    style = DshType.Meta.copy(color = DshPalette.Text, fontWeight = FontWeight.SemiBold),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    message ?: "Download, verify SHA-256, then install.",
                    style = DshType.Caption.copy(color = if (message == null) DshPalette.TextMuted else DshPalette.Danger),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onUpdate,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
            ) {
                Text(if (busy) "Updating…" else "Update", fontSize = 12.sp)
            }
        }
    }
}
