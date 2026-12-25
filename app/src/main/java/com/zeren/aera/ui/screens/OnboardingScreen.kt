package com.zeren.aera

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.zeren.aera.data.DshLink
import com.zeren.aera.data.SessionRow
import com.zeren.aera.data.isPublicCleartextHttp
import com.zeren.aera.ui.DshPalette
import com.zeren.aera.ui.DshType
import com.zeren.aera.ui.QrScannerScreen
import com.zeren.aera.ui.decodeQrFromImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun OnboardingScreen(
    linkInput: String,
    onLinkChange: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onConnect: () -> Unit,
    onQrDecoded: (String) -> Unit,
    cachedSessions: List<SessionRow> = emptyList(),
    onOpenCachedChats: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var qrError by remember { mutableStateOf<String?>(null) }
    var qrDecoding by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    val qrPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            qrDecoding = true
            qrError = null
            scope.launch {
                try {
                    val decoded = withContext(Dispatchers.IO) { decodeQrFromImage(context, uri) }
                    if (decoded == null) {
                        qrError = "No QR code found in that image — use a screenshot where the QR is clear."
                    } else {
                        onQrDecoded(decoded)
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    qrError = "Could not read the image: ${t.message ?: t.javaClass.simpleName}"
                } finally {
                    qrDecoding = false
                }
            }
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            qrError = null
            showQrScanner = true
        } else {
            qrError = "Camera permission is required to scan a QR code. You can still upload a QR screenshot."
        }
    }
    if (showQrScanner) {
        QrScannerScreen(
            onDecoded = { decoded ->
                showQrScanner = false
                qrError = null
                onQrDecoded(decoded)
            },
            onCancel = { showQrScanner = false },
        )
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Aera", fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            "Connect to any DSH Web you can reach — LAN, Tailscale, another VPN, or a cloud VM. Paste its launch link, or scan or upload DSH's built-in QR code.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = linkInput,
            onValueChange = onLinkChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
            label = { Text("Launch link") },
            placeholder = { Text("https://your-host/?token=…") },
            singleLine = false,
            enabled = !busy,
        )
        val publicHttpWarning = remember(linkInput) {
            val trimmed = linkInput.trim()
            if (trimmed.isEmpty()) false
            else isPublicCleartextHttp(trimmed) ||
                DshLink.parse(trimmed)?.baseUrl?.let(::isPublicCleartextHttp) == true
        }
        if (publicHttpWarning) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Warning: this host uses unencrypted HTTP over a public address.",
                style = DshType.Meta.copy(color = DshPalette.Warning),
            )
        }
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(error, color = DshPalette.Danger, fontSize = 13.sp)
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = onConnect, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(10.dp))
                Text("Connecting…")
            } else {
                Text("Connect", fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    qrError = null
                    showQrScanner = true
                } else {
                    cameraPermission.launch(Manifest.permission.CAMERA)
                }
            },
            enabled = !busy && !qrDecoding,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text("Scan QR code")
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { qrPicker.launch("image/*") },
            enabled = !busy && !qrDecoding,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(if (qrDecoding) "Reading QR…" else "Upload QR screenshot")
        }
        qrError?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = DshPalette.Danger, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "QR: in DSH Web open Settings → Remote connection → QR code login → Create QR code, then scan it or upload a screenshot of it here. One-use; expires in ~2 minutes.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Text("Tunnel: Tailscale must be on. Traffic stays on your tailnet.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (cachedSessions.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            OutlinedButton(
                onClick = onOpenCachedChats,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text("View saved chats · ${cachedSessions.size}")
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Read-only copies from your last connection. Connect to refresh.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
