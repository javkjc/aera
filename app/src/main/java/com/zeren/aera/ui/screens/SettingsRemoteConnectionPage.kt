package com.zeren.aera

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeren.aera.data.DshClient
import com.zeren.aera.data.RemoteConnectionInfo
import com.zeren.aera.data.isPublicCleartextHttp
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SettingsRemoteConnectionPage(client: DshClient, onBack: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var info by remember { mutableStateOf<RemoteConnectionInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        copied = false
        try {
            info = withContext(Dispatchers.IO) { client.remoteConnectionInfo() }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            error = t.message ?: t.javaClass.simpleName
        } finally {
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        SettingsSubpageHeader("Remote & devices", "Live host access and pairing requests", onBack)
        Column(Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Surface(shape = RoundedCornerShape(16.dp), color = DshPalette.SurfaceRaised, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Host endpoint", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    Text(
                        client.link.baseUrl,
                        Modifier.padding(top = 4.dp),
                        style = DshType.MonoSmall.copy(color = DshPalette.CodeText),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPublicCleartextHttp(client.link.baseUrl)) {
                        Text(
                            "Warning: this host uses unencrypted HTTP over a public address.",
                            Modifier.padding(top = 6.dp),
                            style = DshType.Meta.copy(color = DshPalette.Warning),
                        )
                    }
                    when {
                        loading -> Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Checking host…", Modifier.padding(start = 8.dp), style = DshType.Meta.copy(color = DshPalette.TextMuted))
                        }
                        error != null -> Column(Modifier.padding(top = 8.dp)) {
                            Text(error ?: "Unavailable", style = DshType.Meta.copy(color = DshPalette.Danger))
                            TextButton(onClick = { reload += 1 }) { Text("Retry") }
                        }
                        else -> {
                            info?.loginUrl?.let { url ->
                                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = DshPalette.Divider)
                                Text("Remote login URL", style = DshType.Meta.copy(color = DshPalette.TextMuted))
                                Text(
                                    url,
                                    Modifier.padding(top = 3.dp),
                                    style = DshType.Meta.copy(fontFamily = FontFamily.Monospace, color = DshPalette.CodeText),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(url))
                                    copied = true
                                }) {
                                    Text(if (copied) "Copied!" else "Copy login URL")
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = { reload += 1 }) { Text("Refresh") }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.padding(top = 12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = DshPalette.SurfaceRaised, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Pending pairing requests", style = DshType.TitleSmall.copy(color = DshPalette.Text))
                    val requests = info?.pairingRequests.orEmpty()
                    if (loading) {
                        Text("Loading…", Modifier.padding(top = 6.dp), style = DshType.Meta.copy(color = DshPalette.TextMuted))
                    } else if (requests.isEmpty()) {
                        Text(
                            "No pending pairing requests reported by this host.",
                            Modifier.padding(top = 6.dp),
                            style = DshType.Meta.copy(color = DshPalette.TextMuted),
                        )
                    } else {
                        requests.forEachIndexed { idx, request ->
                            if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = DshPalette.Divider)
                            Column(Modifier.padding(top = 6.dp)) {
                                Text(
                                    "Code ${request.code.ifBlank { request.id }}",
                                    style = DshType.BodySmall.copy(color = DshPalette.Text, fontWeight = FontWeight.Medium),
                                )
                                Text(
                                    listOfNotNull(request.authority, request.sourceIp).joinToString(" · ").ifBlank { request.id },
                                    style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                request.expiresInMs?.let {
                                    Text(
                                        "Expires in ${it / 1000}s",
                                        style = DshType.Meta.copy(color = DshPalette.TextMuted),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }
}
