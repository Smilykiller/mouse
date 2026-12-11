package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.AppScreen
import com.example.model.BluetoothDeviceInfo
import com.example.model.ConnectionMode
import com.example.model.DiscoveredHost
import com.example.model.TouchpadLayout
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.WhitePrimary
import com.example.viewmodel.AirGlideUiState

@Composable
fun HubSettingsScreen(
    state: AirGlideUiState,
    onNavigate: (AppScreen) -> Unit,
    onUpdateSensitivity: (Float) -> Unit,
    onUpdateScrollSensitivity: (Float) -> Unit,
    onToggleInvertScroll: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleAirMotion: () -> Unit,
    onCalibrateAirMotion: () -> Unit,
    onUpdateAirMotionSensitivity: (Float) -> Unit,
    onToggleVolumeButtons: () -> Unit,
    onConnectToDiscoveredHost: (DiscoveredHost) -> Unit,
    onDisconnect: () -> Unit = {},
    onLayoutChange: (TouchpadLayout) -> Unit,
    onSelectConnectionMode: (ConnectionMode) -> Unit = {},
    onScanBluetooth: () -> Unit = {},
    onConnectBluetooth: (BluetoothDeviceInfo) -> Unit = {},
    onDisconnectBluetooth: () -> Unit = {},
    onOpenMousepad: () -> Unit = {},
    onOpenInstallOnLaptop: () -> Unit = {},
    onToggleWalkAwayLock: () -> Unit = {},
    onToggleAutoFailover: () -> Unit = {},
    onToggleTelemetryCapsule: () -> Unit = {},
    onToggleContextStrip: () -> Unit = {},
    onToggleInertialScroll: () -> Unit = {},
    onReopenOnboarding: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        com.example.ui.components.PageHeading(
            "Settings",
            "Quickly switch Wi-Fi or Bluetooth in Manage devices, customize telemetry HUD visibility, or adjust pointer and security behavior."
        )

        // Connections kept open by default for fast one-tap user access
        com.example.ui.components.SectionCard(
            "Connection",
            if (state.isLiveConnected) "${state.activeHostName} · ${state.connectionMode.label}" else "Manage Wi-Fi & Bluetooth links",
            initiallyExpanded = true
        ) {
            Button(onClick = { onNavigate(AppScreen.DEVICE_CONNECTION) }, modifier = Modifier.fillMaxWidth()) {
                Text("Manage devices (Wi-Fi / Bluetooth)")
            }
            OutlinedButton(onClick = onOpenInstallOnLaptop, modifier = Modifier.fillMaxWidth()) {
                Text("Install desktop receiver")
            }
            SettingSwitch("Auto Wi-Fi <-> Bluetooth failover", state.autoFailoverEnabled, onToggleAutoFailover)
            if (state.isLiveConnected) {
                TextButton(onClick = onDisconnect) { Text("Disconnect current device") }
            }
        }

        com.example.ui.components.SectionCard("Interface & smart HUD", "Live telemetry capsule & app-aware strip") {
            SettingSwitch("Show live telemetry capsule", state.showTelemetryCapsule, onToggleTelemetryCapsule)
            SettingSwitch("App-aware context strip", state.showContextStrip, onToggleContextStrip)
            SettingSwitch("Inertial trackpad scrolling", state.inertialScrollEnabled, onToggleInertialScroll)
            OutlinedButton(onClick = onReopenOnboarding, modifier = Modifier.fillMaxWidth()) {
                Text("Open setup & pairing guide")
            }
        }

        com.example.ui.components.SectionCard("Pointer & scrolling", "Speed and scroll direction") {
            Text("Pointer speed · " + "%.1f".format(state.settings.sensitivity) + "×", color = WhitePrimary)
            Slider(value = state.settings.sensitivity, onValueChange = onUpdateSensitivity, valueRange = 0.5f..3f)
            Text("Scroll speed · " + "%.1f".format(state.settings.scrollSensitivity) + "×", color = WhitePrimary)
            Slider(value = state.settings.scrollSensitivity, onValueChange = onUpdateScrollSensitivity, valueRange = 0.5f..3f)
            SettingSwitch("Reverse scroll direction", state.settings.invertScroll, onToggleInvertScroll)
        }

        com.example.ui.components.SectionCard("Buttons & feedback", "Volume shortcuts and vibration") {
            SettingSwitch("Volume keys change pages", state.useVolumeButtonsForNavigation, onToggleVolumeButtons)
            SettingSwitch("Haptic feedback", state.settings.hapticFeedback, onToggleHaptics)
        }

        com.example.ui.components.SectionCard("Air mouse", "Tilt your phone to move the pointer") {
            SettingSwitch("Enable air mouse", state.isAirMotionActive, onToggleAirMotion)
            Text("Motion sensitivity", color = WhitePrimary)
            Slider(value = state.airMotionSensitivity, onValueChange = onUpdateAirMotionSensitivity, valueRange = 0.5f..6f)
            OutlinedButton(onClick = onCalibrateAirMotion) { Text("Recenter pointer") }
            com.example.ui.components.HelpButton("Air mouse", "Enable air mouse and hold your phone at a comfortable angle. Tap Recenter pointer to set the neutral position. Tilt gently to move the pointer.")
        }

        com.example.ui.components.SectionCard("Security", "Connection and lock behavior") {
            SettingSwitch("Lock desktop when disconnected", state.walkAwayLockEnabled, onToggleWalkAwayLock)
            com.example.ui.components.HelpButton("Automatic lock", "When enabled, AirGlide sends the desktop lock command when the connection drops or disconnects.")
        }

        OutlinedButton(onClick = onOpenHelp, modifier = Modifier.fillMaxWidth()) { Text("Help & complete guide") }
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = WhitePrimary)
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}
