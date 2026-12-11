package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.viewmodel.AirGlideUiState

@Composable
fun EcosystemScreen(
    state: AirGlideUiState,
    onSyncClipboard: (String) -> Unit,
    onPullClipboard: (android.content.Context) -> Unit = {},
    onUploadFile: (Uri) -> Unit,
    onRefreshIncomingFiles: () -> Unit = {},
    onDownloadIncomingFile: (com.example.model.OutgoingDesktopFile) -> Unit = {},
    onOpenMousepad: () -> Unit,
    onConnect: () -> Unit,
    onSwitchMode: (com.example.model.ConnectionMode) -> Unit = {},
    onOpenMirrorOnDisplay: (Int) -> Unit = {},
    onWakeDesktop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedUri by rememberSaveable { mutableStateOf<String?>(null) }
    var sentSelection by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedName by rememberSaveable { mutableStateOf("") }
    var clipText by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            selectedUri = uri.toString()
            sentSelection = null
            selectedName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull() ?: "Selected file"
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeading("Files & sync", "Connect over Wi-Fi, hotspot, or offline Bluetooth. Send files either direction between phone and desktop, or sync clipboard text two ways.")
        if (state.showTelemetryCapsule) {
            LiveDeviceCapsule(
                hostName = state.activeHostName,
                desktopOs = state.activeDesktopOs,
                connectionMode = state.connectionMode,
                isLiveConnected = state.isLiveConnected,
                packetsSent = state.packetsSent,
                telemetry = state.laptopTelemetry,
                hostMac = state.activeHostMac,
                onSwitchMode = onSwitchMode,
                onOpenConnections = onConnect,
                onOpenMirrorOnDisplay = onOpenMirrorOnDisplay,
                onWakeDesktop = onWakeDesktop
            )
        } else {
            Surface(color = CardDark, shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Computer, null, tint = WhitePrimary)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(if (state.isLiveConnected) state.activeHostName else "Connect your laptop", color = WhitePrimary)
                        Text(if (state.isLiveConnected) "Ready for remote control" else "Same Wi-Fi, hotspot, or Bluetooth", color = GraySecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = onConnect) { Text(if (state.isLiveConnected) "Change" else "Connect") }
                }
            }
        }
        state.wolStatus?.let { wolMsg ->
            Text(wolMsg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = onOpenMousepad, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Mouse, null)
            Spacer(Modifier.width(8.dp))
            Text("Open mousepad")
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = CardDark, shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Default.UploadFile, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(selectedUri?.let { selectedName } ?: "Photos, videos and documents", color = WhitePrimary, style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !state.isFileTransferring) {
                        Text(if (selectedUri == null) "Choose a file" else "Change file")
                    }
                }
            }
            SectionCard("Receive from desktop", "${state.outgoingDesktopFiles.size} file(s) queued on computer") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onRefreshIncomingFiles,
                        enabled = state.isLiveConnected && !state.isRefreshingIncomingFiles,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isRefreshingIncomingFiles) "Checking…" else "Check desktop files", maxLines = 1)
                    }
                }
                state.incomingFileStatus?.let {
                    Text(it, color = GraySecondary, style = MaterialTheme.typography.bodySmall)
                }
                state.outgoingDesktopFiles.forEach { desktopFile ->
                    Surface(color = ElevatedSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(desktopFile.name, color = WhitePrimary, maxLines = 1)
                                Text("${(desktopFile.size / 1024L).coerceAtLeast(1L)} KB", color = GraySecondary, style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = { onDownloadIncomingFile(desktopFile) },
                                enabled = !state.isFileTransferring && state.isLiveConnected
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }
            SectionCard("Clipboard (two-way)", "Sync text between phone & desktop") {
                OutlinedTextField(value = clipText, onValueChange = { clipText = it }, label = { Text("Text to copy") }, modifier = Modifier.fillMaxWidth(), maxLines = 5)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSyncClipboard(clipText) },
                        enabled = clipText.isNotBlank() && state.isLiveConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Send to laptop", maxLines = 1) }
                    OutlinedButton(
                        onClick = { onPullClipboard(context) },
                        enabled = state.isLiveConnected,
                        modifier = Modifier.weight(1f)
                    ) { Text("Pull from laptop", maxLines = 1) }
                }
                if (state.pulledClipboardText.isNotBlank()) {
                    LaunchedEffect(state.pulledClipboardText) {
                        clipText = state.pulledClipboardText
                    }
                }
                state.clipboardStatus?.let { Text(it, color = GraySecondary, style = MaterialTheme.typography.bodySmall) }
                HelpButton("Clipboard", "Send text directly to the desktop clipboard, or tap Pull from laptop to copy the desktop clipboard onto your phone.")
            }
        }
        val canTransfer = state.isLiveConnected || state.settings.targetHostIp.isNotBlank()
        // The action stays above navigation even on small screens or after scrolling.
        if (selectedUri != null || state.isFileTransferring || state.fileTransferStatus != null) {
            Surface(color = CardDark, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.fileTransferStatus?.takeIf { sentSelection == selectedUri || state.isFileTransferring }?.let { Text(it, color = GraySecondary, style = MaterialTheme.typography.bodySmall) }
                    if (state.isFileTransferring) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { sentSelection = selectedUri; selectedUri?.let { onUploadFile(Uri.parse(it)) } },
                        enabled = selectedUri != null && !state.isFileTransferring && canTransfer,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (state.isFileTransferring) "Sending…" else "Send to laptop") }
                }
            }
        }
    }
}
