package com.zeren.aera

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zeren.aera.data.HostProfile
import com.zeren.aera.data.MuxStatus
import com.zeren.aera.data.SettingsNamespace
import com.zeren.aera.data.UpdateInfo
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType

@Composable
internal fun SettingsConnectionPage(
    host: String,
    activeBaseUrl: String,
    connection: MuxStatus,
    connectionValue: String,
    savedHosts: List<HostProfile> = emptyList(),
    screenPrivacyLock: Boolean = false,
    onScreenPrivacyLockChange: (Boolean) -> Unit = {},
    keepConnectedInBackground: Boolean = true,
    onKeepConnectedInBackgroundChange: (Boolean) -> Unit = {},
    onSwitchHost: (String) -> Unit = {},
    onRemoveHost: (String) -> Unit = {},
    onRetry: () -> Unit,
    onReauth: () -> Unit,
    onRequestDisconnect: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Connection", "Host, network & disconnect", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ConnectionPill(
                status = connection,
                onRetry = onRetry,
                onReauth = onReauth,
                modifier = Modifier.fillMaxWidth(),
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("HOST", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Text(
                        host,
                        Modifier.padding(top = 8.dp),
                        style = DshType.Title.copy(color = DshPalette.Text),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        connectionValue,
                        Modifier.padding(top = 4.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "SAVED HOSTS",
                        style = DshType.SectionTitle.copy(color = DshPalette.Amber),
                    )
                    if (savedHosts.isEmpty()) {
                        Text(
                            "No saved hosts yet.",
                            style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                        )
                    } else {
                        savedHosts.forEachIndexed { index, profile ->
                            if (index > 0) HorizontalDivider(color = DshPalette.Divider)
                            val isActive = profile.baseUrl.equals(activeBaseUrl, ignoreCase = true)
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        profile.name + if (isActive) " · Active" else "",
                                        style = DshType.BodySmall.copy(
                                            color = if (isActive) DshPalette.SuccessText else DshPalette.Text,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        profile.baseUrl,
                                        Modifier.padding(top = 2.dp),
                                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!isActive) {
                                    TextButton(onClick = { onSwitchHost(profile.launchLink) }) {
                                        Text("Switch", color = DshPalette.Amber)
                                    }
                                    TextButton(onClick = { onRemoveHost(profile.id) }) {
                                        Text("Remove", color = DshPalette.TextMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SECURITY & BACKGROUND", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Screen privacy lock", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                            Text(
                                "Block screenshots, screen recording, and app-switcher preview",
                                Modifier.padding(top = 2.dp),
                                style = DshType.Caption.copy(color = DshPalette.TextMuted),
                            )
                        }
                        Switch(checked = screenPrivacyLock, onCheckedChange = onScreenPrivacyLockChange)
                    }
                    HorizontalDivider(color = DshPalette.Divider)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Keep connected in background", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                            Text(
                                "Stay connected for 5 min when switching apps",
                                Modifier.padding(top = 2.dp),
                                style = DshType.Caption.copy(color = DshPalette.TextMuted),
                            )
                        }
                        Switch(checked = keepConnectedInBackground, onCheckedChange = onKeepConnectedInBackgroundChange)
                    }
                    HorizontalDivider(color = DshPalette.Divider)
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Battery optimization", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                            Text(
                                "Open system battery settings to prevent background disconnects",
                                Modifier.padding(top = 2.dp),
                                style = DshType.Caption.copy(color = DshPalette.TextMuted),
                            )
                        }
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = DshPalette.TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            TextButton(
                onClick = onRequestDisconnect,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 3.dp),
            ) { Text("Disconnect from this host", color = DshPalette.Danger, fontSize = 13.sp) }
            Text(
                "Disconnecting forgets the saved launch link on this phone and returns to onboarding. Your host and sessions are not changed. The update manifest URL is kept.",
                style = DshType.Caption.copy(color = DshPalette.TextMuted),
            )
        }
    }
}

@Composable
internal fun SettingsChatDisplayPage(
    transcriptView: String,
    transcriptBusy: Boolean,
    transcriptError: String?,
    onSelectTranscriptView: (String) -> Unit,
    autoFollowSeconds: Int,
    onSelectAutoFollowSeconds: (Int) -> Unit,
    keepScreenOn: Boolean,
    onKeepScreenOnChange: (Boolean) -> Unit,
    completionHaptics: Boolean,
    onCompletionHapticsChange: (Boolean) -> Unit,
    notifyTurnCompleted: Boolean = true,
    onNotifyTurnCompletedChange: (Boolean) -> Unit = {},
    notifyNeedsInput: Boolean = true,
    onNotifyNeedsInputChange: (Boolean) -> Unit = {},
    themeMode: String,
    onSelectThemeMode: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Chat & Display", "Work details and display comfort", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Work details", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Text(
                        "How much reasoning and tool activity Chat shows.",
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    Row(
                        Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TRANSCRIPT_VIEW_MODES.forEach { mode ->
                            val selected = transcriptView == mode
                            Surface(
                                shape = RoundedCornerShape(50.dp),
                                color = if (selected) DshPalette.Amber else DshPalette.SurfaceHigh,
                                modifier = Modifier.clip(RoundedCornerShape(50.dp))
                                    .clickable(enabled = !transcriptBusy) { onSelectTranscriptView(mode) },
                            ) {
                                Text(
                                    mode.replaceFirstChar { it.uppercaseChar() },
                                    Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    style = DshType.Meta.copy(
                                        color = if (selected) DshPalette.OnAmber else DshPalette.TextSecondary,
                                    ),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    transcriptError?.let {
                        Text(
                            it, Modifier.padding(top = 6.dp),
                            style = DshType.Meta.copy(color = DshPalette.Danger),
                        )
                    }
                    Text(
                        transcriptModeSummary(transcriptView),
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    ChatDisplayModePreview(
                        mode = transcriptView,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Text(
                        "Tap the work group in the preview to toggle it.",
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Return to latest", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Text(
                        "If you scroll up, Chat goes back to the newest message after this long without a scroll.",
                        Modifier.padding(top = 2.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    Row(
                        Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AUTO_FOLLOW_CHOICES.forEach { (seconds, label) ->
                            val selected = autoFollowSeconds == seconds
                            Surface(
                                shape = RoundedCornerShape(50.dp),
                                color = if (selected) DshPalette.Amber else DshPalette.SurfaceHigh,
                                modifier = Modifier.clip(RoundedCornerShape(50.dp)).clickable {
                                    onSelectAutoFollowSeconds(seconds)
                                },
                            ) {
                                Text(
                                    label,
                                    Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    style = DshType.Meta.copy(
                                        color = if (selected) DshPalette.OnAmber else DshPalette.TextSecondary,
                                    ),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    Text(
                        if (autoFollowSeconds == 0) "Off — Chat stays where you scrolled."
                        else "Waits ${autoFollowSeconds}s after your last scroll, then returns to latest.",
                        Modifier.padding(top = 6.dp),
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Comfort", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Keep screen on while Chat works", style = DshType.BodySmall.copy(color = DshPalette.Text))
                            Text("Prevents the display from sleeping during a running turn.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                        Switch(checked = keepScreenOn, onCheckedChange = onKeepScreenOnChange)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Completion haptics", style = DshType.BodySmall.copy(color = DshPalette.Text))
                            Text("Light tick when a turn ends or a question/approval arrives.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                        Switch(checked = completionHaptics, onCheckedChange = onCompletionHapticsChange)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Turn completed notifications", style = DshType.BodySmall.copy(color = DshPalette.Text))
                            Text("Notify when DSH finishes a turn while the app is in the background.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                        Switch(checked = notifyTurnCompleted, onCheckedChange = onNotifyTurnCompletedChange)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Approvals & questions alerts", style = DshType.BodySmall.copy(color = DshPalette.Text))
                            Text("High-priority alert when DSH is waiting for your input.", style = DshType.Caption.copy(color = DshPalette.TextMuted))
                        }
                        Switch(checked = notifyNeedsInput, onCheckedChange = onNotifyNeedsInputChange)
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Appearance", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Text(
                        "Follow the phone, or choose Dark or Light for DSH.",
                        Modifier.padding(top = 2.dp),
                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                    )
                    Row(
                        Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        THEME_MODE_CHOICES.forEach { (mode, label) ->
                            val selected = themeMode == mode
                            Surface(
                                shape = RoundedCornerShape(50.dp),
                                color = if (selected) DshPalette.Amber else DshPalette.SurfaceHigh,
                                modifier = Modifier.clip(RoundedCornerShape(50.dp)).clickable {
                                    onSelectThemeMode(mode)
                                },
                            ) {
                                Text(
                                    label,
                                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = DshType.Meta.copy(
                                        color = if (selected) DshPalette.OnAmber else DshPalette.TextSecondary,
                                    ),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                    Text(
                        when (themeMode) {
                            "dark" -> "Always dark."
                            "light" -> "Always light."
                            else -> "Matches the phone's dark/light setting."
                        },
                        Modifier.padding(top = 6.dp),
                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsUpdatesPage(
    installedVersion: String,
    installedVersionCode: Int,
    updateUrl: String,
    onUpdateUrlChange: (String) -> Unit,
    updateBusy: Boolean,
    updateInfo: UpdateInfo?,
    updateStatus: String?,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader(
            "Updates",
            "Installed v$installedVersion · code $installedVersionCode",
            onBack = onBack,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.SurfaceRaised,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("UPDATE SOURCE", style = DshType.SectionTitle.copy(color = DshPalette.Amber))
                    OutlinedTextField(
                        value = updateUrl,
                        onValueChange = onUpdateUrlChange,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        label = { Text("Update manifest URL (optional)", fontSize = 12.sp) },
                        placeholder = { Text("https://your-host/…/latest.json", fontSize = 12.sp) },
                        singleLine = true,
                        enabled = !updateBusy,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = onCheckUpdate, enabled = !updateBusy) { Text("Check for updates") }
                        if (updateInfo != null) {
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = onInstallUpdate, enabled = !updateBusy) {
                                Text("Install v${updateInfo.versionName}")
                            }
                        }
                    }
                    updateStatus?.let {
                        Text(
                            it,
                            Modifier.padding(top = 6.dp),
                            style = DshType.Meta.copy(color = DshPalette.TextSecondary),
                        )
                    }
                }
            }
            Text(
                "The manifest URL is an optional, private update channel for this phone's APK.",
                style = DshType.Caption.copy(color = DshPalette.TextMuted),
            )
        }
    }
}

private enum class AdvancedSettingsFilter { ALL, MODIFIED, STRUCTURED }

@Composable
private fun AdvancedBadge(
    label: String,
    textColor: Color,
    containerColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(50.dp),
        color = containerColor,
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = DshType.Caption.copy(color = textColor, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}

@Composable
private fun AdvancedNamespaceRow(
    ns: SettingsNamespace,
    isStructured: Boolean,
    hasForm: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    friendlyNamespaceTitle(ns.ns),
                    Modifier.weight(1f, fill = false),
                    style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (ns.revision > 0) {
                    AdvancedBadge(
                        label = "Modified",
                        textColor = DshPalette.Amber,
                        containerColor = DshPalette.Amber.copy(alpha = 0.14f),
                    )
                }
                when {
                    isStructured -> AdvancedBadge(
                        label = "Nested",
                        textColor = DshPalette.Tertiary,
                        containerColor = DshPalette.Tertiary.copy(alpha = 0.14f),
                    )
                    hasForm -> AdvancedBadge(
                        label = "Form",
                        textColor = DshPalette.TextSecondary,
                        containerColor = DshPalette.SurfaceHigh,
                    )
                }
            }
            Text(
                settingsNamespacePreview(ns),
                Modifier.padding(top = 2.dp),
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                ns.ns,
                Modifier.padding(top = 2.dp),
                style = DshType.Caption.copy(color = DshPalette.TextMuted.copy(alpha = 0.75f)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = DshPalette.TextMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun SettingsAdvancedPage(
    namespaces: List<SettingsNamespace>,
    loading: Boolean,
    error: String?,
    onOpenDiagnostics: () -> Unit,
    onSelectNamespace: (SettingsNamespace) -> Unit,
    onBack: () -> Unit,
) {
    var advancedQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(AdvancedSettingsFilter.ALL) }
    val modifiedCount = remember(namespaces) { namespaces.count { it.revision > 0 } }
    val structuredSet = remember(namespaces) {
        namespaces.filter(::isStructuredNamespace).mapTo(hashSetOf()) { it.ns }
    }
    val formSet = remember(namespaces) {
        namespaces.filter(::namespaceHasEditableForm).mapTo(hashSetOf()) { it.ns }
    }
    val searchIndex = remember(namespaces) {
        namespaces.associate { it.ns to settingsFieldTitleSearchText(it).lowercase() }
    }
    val terms = advancedQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val shown = namespaces.filter { ns ->
        val matchesFilter = when (selectedFilter) {
            AdvancedSettingsFilter.ALL -> true
            AdvancedSettingsFilter.MODIFIED -> ns.revision > 0
            AdvancedSettingsFilter.STRUCTURED -> ns.ns in structuredSet
        }
        matchesFilter &&
            terms.all { term -> ns.ns.lowercase().contains(term) || searchIndex[ns.ns].orEmpty().contains(term) }
    }
    val grouped = remember(shown) { shown.groupBy { advancedSettingsCategory(it.ns) } }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader(
            "Advanced",
            if (loading) "Loading settings…" else "${namespaces.size} settings groups · interactive forms",
            onBack = onBack,
        )
        when {
            loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            error != null -> Text(
                error,
                Modifier.padding(16.dp),
                color = DshPalette.Danger,
                fontSize = 13.sp,
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                item(key = "advanced-tools") {
                    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        OutlinedTextField(
                            value = advancedQuery,
                            onValueChange = { advancedQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            singleLine = true,
                            textStyle = DshType.BodySmall.copy(color = DshPalette.Text),
                            placeholder = {
                                Text("Search settings…", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = DshPalette.TextMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = {
                                if (advancedQuery.isNotEmpty()) {
                                    IconButton(onClick = { advancedQuery = "" }, modifier = Modifier.size(36.dp)) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Clear settings search",
                                            tint = DshPalette.TextMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                InfoTab("All", selected = selectedFilter == AdvancedSettingsFilter.ALL) {
                                    selectedFilter = AdvancedSettingsFilter.ALL
                                }
                                InfoTab(
                                    "Modified ($modifiedCount)",
                                    selected = selectedFilter == AdvancedSettingsFilter.MODIFIED,
                                ) {
                                    selectedFilter = if (selectedFilter == AdvancedSettingsFilter.MODIFIED) {
                                        AdvancedSettingsFilter.ALL
                                    } else {
                                        AdvancedSettingsFilter.MODIFIED
                                    }
                                }
                                InfoTab("Structured", selected = selectedFilter == AdvancedSettingsFilter.STRUCTURED) {
                                    selectedFilter = if (selectedFilter == AdvancedSettingsFilter.STRUCTURED) {
                                        AdvancedSettingsFilter.ALL
                                    } else {
                                        AdvancedSettingsFilter.STRUCTURED
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${shown.size} of ${namespaces.size}",
                                style = DshType.Caption.copy(color = DshPalette.TextMuted),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DshPalette.SurfaceRaised,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenDiagnostics),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.BugReport, contentDescription = null, tint = DshPalette.Amber)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Diagnostics & Crash log", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                                    Text(
                                        "App info, last-crash.txt and Copy diagnostics",
                                        style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                    )
                                }
                                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = DshPalette.TextMuted)
                            }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item(key = "advanced-empty") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = DshPalette.SurfaceRaised,
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = DshPalette.Amber.copy(alpha = 0.12f),
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Filled.Search,
                                            contentDescription = null,
                                            tint = DshPalette.Amber,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "No matching settings",
                                    style = DshType.TitleSmall.copy(color = DshPalette.Text),
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    if (advancedQuery.isNotBlank()) {
                                        "No settings match \"${advancedQuery.trim()}\"."
                                    } else {
                                        "No settings match the selected filter."
                                    },
                                    style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
                                    textAlign = TextAlign.Center,
                                )
                                if (advancedQuery.isNotBlank() || selectedFilter != AdvancedSettingsFilter.ALL) {
                                    Spacer(Modifier.height(6.dp))
                                    TextButton(
                                        onClick = {
                                            advancedQuery = ""
                                            selectedFilter = AdvancedSettingsFilter.ALL
                                        },
                                    ) {
                                        Text("Reset filters", color = DshPalette.Amber)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    ADVANCED_SETTINGS_CATEGORIES.forEach { category ->
                        val categoryItems = grouped[category].orEmpty()
                        if (categoryItems.isNotEmpty()) {
                            item(key = "cat-$category") {
                                Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            category,
                                            style = DshType.TitleSmall.copy(
                                                color = DshPalette.Amber,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                        )
                                        Text(
                                            "${categoryItems.size}",
                                            style = DshType.Caption.copy(color = DshPalette.TextMuted),
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = DshPalette.SurfaceRaised,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column {
                                            categoryItems.forEachIndexed { index, ns ->
                                                AdvancedNamespaceRow(
                                                    ns = ns,
                                                    isStructured = ns.ns in structuredSet,
                                                    hasForm = ns.ns in formSet,
                                                    onClick = { onSelectNamespace(ns) },
                                                )
                                                if (index != categoryItems.lastIndex) {
                                                    HorizontalDivider(
                                                        Modifier.padding(horizontal = 14.dp),
                                                        color = DshPalette.Divider,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "advanced-bottom-spacer") {
                    Spacer(Modifier.height(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun SettingsDisconnectDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(18.dp)) {
                Text(
                    "Disconnect from this host?",
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "This forgets the saved launch link on this phone and returns to onboarding. Your DSH host and sessions are not changed. The update manifest URL is kept.",
                    Modifier.padding(top = 8.dp),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = onConfirm) { Text("Disconnect") }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSubpageHeader(title: String, subtitle: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to settings", tint = DshPalette.TextSecondary)
        }
        Column(Modifier.weight(1f).padding(start = 2.dp, bottom = 4.dp)) {
            Text(title, style = DshType.ScreenTitle.copy(color = DshPalette.Text))
            Text(
                subtitle,
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal data class SettingsCategory(
    val key: String,
    val title: String,
    val value: String,
    val icon: ImageVector,
    val page: SettingsPage?,
    val keywords: String,
    val section: String = "PREFERENCES",
)

@Composable
internal fun SettingsHubContent(
    active: List<SettingsCategory>,
    upcoming: List<SettingsCategory>,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpen: (SettingsPage) -> Unit,
) {
    val shownActive = active.filter { settingsSearchMatches(it.title, it.value, it.keywords, query) }
    val shownUpcoming = upcoming.filter { settingsSearchMatches(it.title, it.value, it.keywords, query) }
    val isSearching = query.isNotBlank()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 6.dp, bottom = 24.dp),
    ) {
        if (active.size + upcoming.size > 6) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = DshType.BodySmall.copy(color = DshPalette.Text),
                placeholder = {
                    Text("Search settings", style = DshType.BodySmall.copy(color = DshPalette.TextMuted))
                },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = DshPalette.TextMuted,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Clear settings search",
                                tint = DshPalette.TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.height(14.dp))
        }
        if (shownActive.isNotEmpty()) {
            if (isSearching) {
                SettingsCategorySection(label = "RESULTS", categories = shownActive, onOpen = onOpen)
            } else {
                val grouped = shownActive.groupBy { it.section }
                grouped.entries.forEachIndexed { sectionIndex, (label, categories) ->
                    if (sectionIndex > 0) Spacer(Modifier.height(18.dp))
                    SettingsCategorySection(label = label, categories = categories, onOpen = onOpen)
                }
            }
        }
        if (shownUpcoming.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text(
                "COMING SOON",
                Modifier.padding(horizontal = 4.dp),
                style = DshType.SectionTitle.copy(color = DshPalette.TextMuted),
            )
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = DshPalette.Surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    shownUpcoming.forEachIndexed { index, category ->
                        SettingsCategoryRow(category) {}
                        if (index != shownUpcoming.lastIndex) {
                            HorizontalDivider(Modifier.padding(start = 52.dp), color = DshPalette.Divider)
                        }
                    }
                }
            }
        }
        if (shownActive.isEmpty() && shownUpcoming.isEmpty()) {
            Text(
                "No settings match \"${query.trim()}\".",
                Modifier.padding(top = 22.dp, start = 4.dp),
                style = DshType.Meta.copy(color = DshPalette.TextMuted),
            )
        }
    }
}

@Composable
private fun SettingsCategorySection(
    label: String,
    categories: List<SettingsCategory>,
    onOpen: (SettingsPage) -> Unit,
) {
    Text(
        label,
        Modifier.padding(horizontal = 4.dp),
        style = DshType.SectionTitle.copy(color = DshPalette.Amber),
    )
    Spacer(Modifier.height(6.dp))
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = DshPalette.SurfaceRaised,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            categories.forEachIndexed { index, category ->
                SettingsCategoryRow(category) { category.page?.let(onOpen) }
                if (index != categories.lastIndex) {
                    HorizontalDivider(Modifier.padding(start = 52.dp), color = DshPalette.Divider)
                }
            }
        }
    }
}

@Composable
internal fun SettingsEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = DshPalette.Amber.copy(alpha = 0.12f),
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = DshPalette.Amber,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            title,
            style = DshType.TitleSmall.copy(color = DshPalette.Text),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            subtitle,
            style = DshType.BodySmall.copy(color = DshPalette.TextMuted),
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun SettingsCategoryRow(category: SettingsCategory, onClick: () -> Unit) {
    val enabled = category.page != null
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = if (enabled) DshPalette.Amber.copy(alpha = 0.12f) else DshPalette.SurfaceHigh,
        ) {
            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                Icon(
                    category.icon,
                    contentDescription = null,
                    tint = if (enabled) DshPalette.Amber else DshPalette.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            category.title,
            Modifier.weight(1.25f),
            style = DshType.TitleSmall.copy(color = if (enabled) DshPalette.Text else DshPalette.TextSecondary),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            category.value,
            Modifier.weight(1f),
            textAlign = TextAlign.End,
            style = DshType.Meta.copy(
                color = if (enabled) DshPalette.TextMuted else DshPalette.TextMuted.copy(alpha = 0.65f),
            ),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = if (enabled) DshPalette.TextMuted else DshPalette.TextMuted.copy(alpha = 0.35f),
            modifier = Modifier.size(18.dp),
        )
    }
}
