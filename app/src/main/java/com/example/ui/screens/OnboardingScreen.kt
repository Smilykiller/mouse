package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BluetoothDeviceInfo
import com.example.model.ConnectionMode
import com.example.model.DiscoveredHost
import com.example.ui.theme.CobaltBluetooth
import com.example.ui.theme.GrayMuted
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.MintWiFi
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.WhitePrimary
import com.example.viewmodel.AirGlideUiState

/**
 * First-launch onboarding experience guiding the user to connect via Wi-Fi or Bluetooth,
 * optionally install the cross-platform desktop receiver, and enter Mousepad directly.
 */
@Composable
fun OnboardingScreen(
    state: AirGlideUiState,
    onSelectMode: (ConnectionMode) -> Unit,
    onScanBluetooth: () -> Unit,
    onSelectDiscoveredHost: (DiscoveredHost) -> Unit,
    onConnectBluetooth: (BluetoothDeviceInfo) -> Unit,
    onPairLink: (String) -> Boolean,
    onOpenInstallReceiver: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onContinueToMousepad: (ConnectionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    var pairInput by remember { mutableStateOf("") }
    var pairError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Header
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MintWiFi.copy(alpha = 0.14f),
                                CobaltBluetooth.copy(alpha = 0.12f),
                                ObsidianCard
                            )
                        )
                    )
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Mouse, null, tint = MintWiFi, modifier = Modifier.size(22.dp))
                        Text("Welcome to AirGlide", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = WhitePrimary)
                    }
                    Text(
                        text = "Turn your phone into a precision wireless trackpad, live screen mirror, and two-way file bridge for Windows, macOS, and Linux.",
                        fontSize = 13.sp,
                        color = GraySecondary,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Step 1: Install Desktop Receiver
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = ObsidianElevated, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Download, null, tint = MintWiFi)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("1. Need the desktop receiver?", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = WhitePrimary)
                    Text("Install Windows EXE or macOS / Linux receiver in one step", fontSize = 11.5.sp, color = GraySecondary)
                }
                OutlinedButton(onClick = onOpenInstallReceiver, shape = RoundedCornerShape(10.dp)) {
                    Text("Install", fontSize = 12.sp)
                }
            }
        }

        // Step 2: Choose Connection Mode
        Text("2. Choose how to connect", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = WhitePrimary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeChoiceCard(
                title = "Wi-Fi / Hotspot",
                subtitle = "Fastest · Live Mirror",
                icon = Icons.Default.Wifi,
                accent = MintWiFi,
                selected = state.connectionMode == ConnectionMode.WIFI_UDP,
                onClick = {
                    onSelectMode(ConnectionMode.WIFI_UDP)
                    onRefreshDiscovery()
                },
                modifier = Modifier.weight(1f)
            )
            ModeChoiceCard(
                title = "Bluetooth",
                subtitle = "Zero Wi-Fi · Direct",
                icon = Icons.Default.Bluetooth,
                accent = CobaltBluetooth,
                selected = state.connectionMode == ConnectionMode.BLUETOOTH,
                onClick = {
                    onSelectMode(ConnectionMode.BLUETOOTH)
                    onScanBluetooth()
                },
                modifier = Modifier.weight(1f)
            )
        }

        // Step 3: Available Computers / Pair Link
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ObsidianCard,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.connectionMode == ConnectionMode.BLUETOOTH) "Paired computers" else "Discovered computers",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WhitePrimary
                    )
                    IconButton(
                        onClick = {
                            if (state.connectionMode == ConnectionMode.BLUETOOTH) onScanBluetooth() else onRefreshDiscovery()
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = GraySecondary, modifier = Modifier.size(18.dp))
                    }
                }

                if (state.connectionMode == ConnectionMode.BLUETOOTH) {
                    if (state.bluetoothDevices.isEmpty()) {
                        Text(
                            "Pair your computer in Android Bluetooth Settings, then tap Refresh above.",
                            fontSize = 12.sp,
                            color = GraySecondary
                        )
                    } else {
                        state.bluetoothDevices.take(4).forEach { dev ->
                            val isConnected = state.isLiveConnected && state.activeHostName.equals(dev.name, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianElevated)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = WhitePrimary)
                                    Text(dev.address, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = GrayMuted)
                                }
                                Button(
                                    onClick = { onConnectBluetooth(dev) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isConnected) MintWiFi else CobaltBluetooth,
                                        contentColor = ObsidianBg
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(if (isConnected) "Linked" else "Connect", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    if (state.discoveredHosts.isEmpty()) {
                        Text(
                            "Searching local Wi-Fi or Hotspot… Open AirGlide on your PC, or paste its Pair Link / IP below.",
                            fontSize = 12.sp,
                            color = GraySecondary
                        )
                    } else {
                        state.discoveredHosts.forEach { host ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ObsidianElevated)
                                    .clickable {
                                        onSelectDiscoveredHost(host)
                                        onContinueToMousepad(ConnectionMode.WIFI_UDP)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Default.Computer, null, tint = MintWiFi, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text("${host.hostName} (${host.os.label})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = WhitePrimary)
                                        Text("${host.ipAddress}:${host.port}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = GrayMuted)
                                    }
                                }
                                Text("Use", color = MintWiFi, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = pairInput,
                            onValueChange = { pairInput = it; pairError = null },
                            label = { Text("Pair link or IP (e.g. 192.168.1.5)", fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.QrCode2, null, modifier = Modifier.size(18.dp)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (onPairLink(pairInput)) {
                                    onContinueToMousepad(ConnectionMode.WIFI_UDP)
                                } else {
                                    pairError = "Enter a valid local IP or airglide://pair link"
                                }
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Pair")
                        }
                    }
                    pairError?.let { Text(it, color = Color(0xFFFB7185), fontSize = 11.sp) }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Button(
            onClick = { onContinueToMousepad(state.connectionMode) },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.connectionMode == ConnectionMode.BLUETOOTH) CobaltBluetooth else MintWiFi,
                contentColor = ObsidianBg
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text(
                text = if (state.isLiveConnected) "Start using Mousepad" else "Continue to Mousepad",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }

        TextButton(
            onClick = { onContinueToMousepad(state.connectionMode) },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Configure later in Settings → Connections", color = GraySecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ModeChoiceCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else ObsidianCard,
        border = BorderStroke(1.5.dp, if (selected) accent else ObsidianBorder),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = if (selected) accent else GraySecondary, modifier = Modifier.size(22.dp))
            Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = WhitePrimary)
            Text(subtitle, fontSize = 10.5.sp, color = GraySecondary)
        }
    }
}
