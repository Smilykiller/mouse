package com.example.viewmodel

import android.content.Context
import android.net.Uri
import com.example.model.AppNavTab
import com.example.model.AppScreen
import com.example.model.BluetoothDeviceInfo
import com.example.model.ConnectionMode
import com.example.model.CustomMacroTile
import com.example.model.DeviceHistoryItem
import com.example.model.DiscoveredHost
import com.example.model.InstallTargetType
import com.example.model.MousePadTheme
import com.example.model.OutgoingDesktopFile
import com.example.model.TouchpadLayout

/** Unidirectional intents for primary trackpad & context strip gestures. */
sealed interface TrackpadIntent {
    data class Move(val dx: Float, val dy: Float) : TrackpadIntent
    data class Scroll(val delta: Float) : TrackpadIntent
    data object LeftClick : TrackpadIntent
    data object RightClick : TrackpadIntent
    data object MiddleClick : TrackpadIntent
    data object LeftDown : TrackpadIntent
    data object LeftUp : TrackpadIntent
    data object ToggleDragLock : TrackpadIntent
    data class KeyPress(val key: String) : TrackpadIntent
    data class SendText(val text: String) : TrackpadIntent
    data class KeyboardTextChanged(val text: String) : TrackpadIntent
    data object ToggleKeyboard : TrackpadIntent
    data class Zoom(val zoomIn: Boolean) : TrackpadIntent
    data class Action(val actionId: String) : TrackpadIntent
    data object JumpDisplay : TrackpadIntent
    data class SwitchTab(val direction: Int) : TrackpadIntent
    data object ToggleAirMotion : TrackpadIntent
    data class OpenMirror(val open: Boolean) : TrackpadIntent
    data class UpdateQuickKeys(val keys: List<String>) : TrackpadIntent
    data object ResetQuickKeys : TrackpadIntent
}

/** Unidirectional intents for Wi-Fi / Bluetooth connection & Wake-on-LAN actions. */
sealed interface ConnectivityIntent {
    data class SelectMode(val mode: ConnectionMode) : ConnectivityIntent
    data class ConnectIp(val ip: String, val port: Int) : ConnectivityIntent
    data class ConnectDiscovered(val host: DiscoveredHost) : ConnectivityIntent
    data class PairFromDeepLink(val uriOrCode: String) : ConnectivityIntent
    data class SelectHistory(val item: DeviceHistoryItem) : ConnectivityIntent
    data class DeleteHistory(val item: DeviceHistoryItem) : ConnectivityIntent
    data class WakeDesktop(val macAddress: String, val targetIp: String?) : ConnectivityIntent
    data class ConnectBluetooth(val device: BluetoothDeviceInfo) : ConnectivityIntent
    data object DisconnectBluetooth : ConnectivityIntent
    data object DisconnectAll : ConnectivityIntent
    data object RefreshAll : ConnectivityIntent
}

/** Unidirectional intents for two-way clipboard & file sharing. */
sealed interface EcosystemIntent {
    data class SyncClipboard(val text: String) : EcosystemIntent
    data class PullClipboard(val context: Context) : EcosystemIntent
    data class UploadFile(val uri: Uri) : EcosystemIntent
    data object RefreshIncomingFiles : EcosystemIntent
    data class DownloadIncomingFile(val file: OutgoingDesktopFile) : EcosystemIntent
}
