package com.example.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesRepository
import com.example.domain.TrackpadPhysics
import com.example.installer.AssetInstallerManager
import com.example.installer.BluetoothDropManager
import com.example.installer.WifiDropServer
import com.example.model.AppContextCategory
import com.example.model.AppNavTab
import com.example.model.AppScreen
import com.example.model.AppSettings
import com.example.model.BluetoothDeviceInfo
import com.example.model.ClickButton
import com.example.model.ConnectionMode
import com.example.model.CustomMacroTile
import com.example.model.DesktopOs
import com.example.model.DeviceHistoryItem
import com.example.model.DiscoveredHost
import com.example.model.GamepadPresets
import com.example.model.InstallTargetType
import com.example.model.KeyboardCatalog
import com.example.model.LaptopTelemetry
import com.example.model.MousePadTheme
import com.example.model.OutgoingDesktopFile
import com.example.model.RemoteCommand
import com.example.model.TouchpadLayout
import com.example.network.BluetoothClient
import com.example.network.ConnectionCoordinator
import com.example.network.NetworkDiscoveryManager
import com.example.network.NetworkUtils
import com.example.network.PairAndWolUtils
import com.example.network.TransportSnapshot
import com.example.network.UdpClient
import com.example.sensor.AirMotionSensorManager
import com.example.util.HapticFeedbackHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.URL
import java.net.URLEncoder

data class AirGlideUiState(
    val currentScreen: AppScreen = AppScreen.TRACKPAD,
    val activeTab: AppNavTab = AppNavTab.TRACKPAD,
    val hasCompletedOnboarding: Boolean = false,
    val showTelemetryCapsule: Boolean = true,
    val showContextStrip: Boolean = true,
    val inertialScrollEnabled: Boolean = true,
    val selectedTheme: MousePadTheme = MousePadTheme.STEALTH,
    val customImagePath: String? = null,
    val layout: TouchpadLayout = TouchpadLayout.SPLIT,
    val connectionMode: ConnectionMode = ConnectionMode.WIFI_UDP,
    val settings: AppSettings = AppSettings(),
    val localIp: String = "127.0.0.1",
    val packetsSent: Long = 0L,
    val statusMessage: String = "Ready to stream",
    val isKeyboardOpen: Boolean = false,
    val keyboardInputText: String = "",
    val dragLockActive: Boolean = false,
    val isConnected: Boolean = true,
    val isLiveConnected: Boolean = false,
    val activeHostName: String = "Laptop",
    val activeDesktopOs: DesktopOs = DesktopOs.UNKNOWN,
    val activeHostMac: String = "",
    val activeAppContext: AppContextCategory = AppContextCategory.GENERAL,
    val isAirMotionActive: Boolean = false,
    val useVolumeButtonsForNavigation: Boolean = true,
    val airMotionSensitivity: Float = 2.8f,
    // Ecosystem, Deck & Utilities State
    val autoScrollSpeed: Float = 0f,
    val isAutoScrolling: Boolean = false,
    val lastCopiedText: String = "",
    val pulledClipboardText: String = "",
    val clipboardStatus: String? = null,
    val outgoingDesktopFiles: List<OutgoingDesktopFile> = emptyList(),
    val isRefreshingIncomingFiles: Boolean = false,
    val incomingFileStatus: String? = null,
    val fileTransferStatus: String? = null,
    val isFileTransferring: Boolean = false,
    val wolStatus: String? = null,
    val autoFailoverEnabled: Boolean = true,
    val walkAwayLockEnabled: Boolean = false,
    val connectedDisplaysCount: Int = 1,
    val activeDisplayIndex: Int = 1,
    val selectedMirrorDisplay: Int = 1,
    val gamepadKeyMap: Map<String, String> = GamepadPresets.DEFAULT_MAP,
    val activeGamepadPreset: String = "Default",
    // Laptop Receiver Installer & Drop State
    val isWifiDropServerRunning: Boolean = false,
    val wifiDropServerUrl: String = "",
    val wifiDropDownloadCount: Int = 0,
    val wifiDropStatus: String? = null,
    val installTargetType: InstallTargetType = InstallTargetType.BLUETOOTH,
    val selectedInstallBluetoothDevice: BluetoothDeviceInfo? = null,
    val selectedInstallWifiHost: DiscoveredHost? = null,
    val isInstallRequestSent: Boolean = false,
    // Device Connectivity & History
    val isWifiEnabled: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val isLocalNetworkActive: Boolean = true,
    val bluetoothDevices: List<BluetoothDeviceInfo> = emptyList(),
    val selectedBluetoothDevice: BluetoothDeviceInfo? = null,
    val bluetoothStatus: String = "Disconnected",
    val bluetoothError: String? = null,
    val discoveredHosts: List<DiscoveredHost> = emptyList(),
    val deviceHistory: List<DeviceHistoryItem> = emptyList(),
    val customQuickKeys: List<String> = KeyboardCatalog.DEFAULT_KEY_CODES,
    // Real-Time Laptop Telemetry
    val laptopTelemetry: LaptopTelemetry? = null,
    // Custom Stream Deck Macros & Sub-modes
    val customMacroTiles: List<CustomMacroTile> = emptyList(),
    val deckActiveSubTab: String = "DECK",
    // Absolute Coordinate Digitizer & Screen Mirroring State
    val isLiveMirrorActive: Boolean = false,
    val showScreenDigitizer: Boolean = false
)

private const val LIVE_WINDOW_MS = 6000L

class AirGlideViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AppPreferencesRepository(application)
    private val physics = TrackpadPhysics()
    private val haptics = HapticFeedbackHelper(application)
    val airMotionSensor = AirMotionSensorManager(application)

    private val deviceId: String = prefs.getOrCreateDeviceId()
    private val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    private val discoveryManager = NetworkDiscoveryManager(application, viewModelScope)
    private val udpClient = UdpClient(deviceId, deviceName, viewModelScope)
    val bluetoothClient = BluetoothClient(deviceId, deviceName, viewModelScope)
    val wifiDropServer = WifiDropServer(viewModelScope)
    private val coordinator = ConnectionCoordinator(
        application,
        deviceId,
        deviceName,
        udpClient,
        bluetoothClient,
        discoveryManager
    )

    private var manualTarget: Boolean = prefs.manualTarget
    private var manualDisconnect: Boolean = false
    private var manualBluetoothPreferred: Boolean = false
    private var failedOverToBluetooth: Boolean = false
    private var lastFailoverSwitchMs: Long = 0L
    private var lastBtAutoAttemptMs: Long = 0L
    private var autoScrollJob: Job? = null

    private val _uiState = MutableStateFlow(AirGlideUiState())
    val uiState: StateFlow<AirGlideUiState> = _uiState.asStateFlow()

    private val _transportState = MutableStateFlow(TransportSnapshot())
    val transportState: StateFlow<TransportSnapshot> = _transportState.asStateFlow()

    val bluetoothMirrorFrames: StateFlow<Pair<Long, ByteArray>?> get() = bluetoothClient.mirrorFrame

    init {
        val localIp = NetworkUtils.getLocalIpAddress()
        val suggestedIp = NetworkUtils.suggestSubnetHostIp(localIp)
        val initialSettings = prefs.loadAppSettings(suggestedIp)
        val initialMode = prefs.loadConnectionMode()
        val presetName = prefs.loadGamepadPresetName()
        val (lastBtAddr, lastBtName) = prefs.loadLastBluetoothDevice()
        val wifiOn = NetworkUtils.isWifiHardwareEnabled(application)
        val btOn = NetworkUtils.isBluetoothHardwareEnabled(application)
        val netConnected = NetworkUtils.isWifiOrHotspotConnected(application)
        val history = prefs.loadDeviceHistory(initialSettings.targetHostIp, initialSettings.targetPort)
        val onboarded = prefs.hasCompletedOnboarding ||
            initialSettings.targetHostIp.isNotBlank() && prefs.manualTarget ||
            !lastBtAddr.isNullOrBlank()

        _uiState.update {
            it.copy(
                activeTab = AppNavTab.TRACKPAD,
                hasCompletedOnboarding = onboarded,
                showTelemetryCapsule = prefs.showTelemetryCapsule,
                showContextStrip = prefs.showContextStrip,
                inertialScrollEnabled = prefs.inertialScrollEnabled,
                settings = initialSettings,
                autoFailoverEnabled = prefs.autoFailoverEnabled,
                gamepadKeyMap = prefs.loadGamepadKeyMap(presetName),
                activeGamepadPreset = presetName,
                walkAwayLockEnabled = prefs.walkAwayLockEnabled,
                useVolumeButtonsForNavigation = prefs.useVolumeNavigation,
                layout = prefs.loadLayout(),
                selectedTheme = prefs.loadTheme(),
                customImagePath = prefs.loadCustomImagePath(),
                localIp = localIp,
                deviceHistory = history,
                isWifiEnabled = wifiOn,
                isBluetoothEnabled = btOn,
                isLocalNetworkActive = netConnected,
                customQuickKeys = prefs.loadQuickKeys(),
                customMacroTiles = prefs.loadCustomMacroTiles(),
                connectionMode = initialMode,
                activeHostName = if (initialMode == ConnectionMode.BLUETOOTH) (lastBtName ?: "Bluetooth Host")
                else history.firstOrNull { h -> h.ipAddress == initialSettings.targetHostIp }?.name
                    ?: initialSettings.targetHostIp.ifBlank { "PC Receiver" }
            )
        }

        if (initialMode == ConnectionMode.BLUETOOTH) {
            manualBluetoothPreferred = true
            connectPreferredBluetoothDevice(force = true)
        }

        udpClient.configureTarget(initialSettings.targetHostIp, initialSettings.targetPort)
        discoveryManager.start()
        observeFlows()

        airMotionSensor.onMotionDelta = { dx, dy ->
            if (_uiState.value.isAirMotionActive) onPointerMove(dx, dy)
        }
    }

    private fun observeFlows() {
        viewModelScope.launch {
            discoveryManager.discoveredHosts.collect { hosts ->
                if (!manualTarget && hosts.isNotEmpty()) {
                    val currentTarget = _uiState.value.settings.targetHostIp
                    val matched = hosts.firstOrNull { it.ipAddress == currentTarget }
                    if (matched == null) {
                        val first = hosts.first()
                        applyTarget(first.ipAddress, first.port, first.hostName, manual = false, os = first.os, mac = first.macAddress)
                    } else if (matched.macAddress.isNotBlank() || matched.os != DesktopOs.UNKNOWN) {
                        applyTarget(matched.ipAddress, matched.port, matched.hostName, manual = manualTarget, os = matched.os, mac = matched.macAddress, reconnectClient = false)
                    }
                }
                _uiState.update { it.copy(discoveredHosts = hosts) }
                refreshLiveStatus()
            }
        }

        viewModelScope.launch {
            while (true) {
                refreshHardwareStatus()
                evaluateAutoFailover()
                refreshLiveStatus()
                if (_uiState.value.isLiveConnected) {
                    dispatchCommand(RemoteCommand.Action(if (_uiState.value.walkAwayLockEnabled) "GUARD_ON" else "GUARD_OFF"))
                }
                delay(1000)
            }
        }

        viewModelScope.launch {
            udpClient.packetsSent.collect { count ->
                if (_uiState.value.connectionMode == ConnectionMode.WIFI_UDP) {
                    _uiState.update { it.copy(packetsSent = count) }
                    _transportState.update { it.copy(packetsSent = count) }
                }
            }
        }
        viewModelScope.launch {
            bluetoothClient.isConnected.collect { connected ->
                if (_uiState.value.connectionMode == ConnectionMode.BLUETOOTH) {
                    _uiState.update { it.copy(isLiveConnected = connected) }
                    _transportState.update { it.copy(isLive = connected) }
                }
            }
        }
        viewModelScope.launch {
            bluetoothClient.connectionStatus.collect { status ->
                _uiState.update { it.copy(bluetoothStatus = status) }
                _transportState.update { it.copy(bluetoothStatus = status) }
            }
        }
        viewModelScope.launch {
            bluetoothClient.lastError.collect { err ->
                _uiState.update { it.copy(bluetoothError = err) }
                _transportState.update { it.copy(bluetoothError = err) }
            }
        }
        viewModelScope.launch {
            bluetoothClient.connectedDeviceName.collect { name ->
                if (_uiState.value.connectionMode == ConnectionMode.BLUETOOTH && name != null) {
                    _uiState.update { it.copy(activeHostName = name) }
                    _transportState.update { it.copy(hostName = name) }
                }
            }
        }
        viewModelScope.launch {
            bluetoothClient.packetsSent.collect { count ->
                if (_uiState.value.connectionMode == ConnectionMode.BLUETOOTH) {
                    _uiState.update { it.copy(packetsSent = count) }
                    _transportState.update { it.copy(packetsSent = count) }
                }
            }
        }
        viewModelScope.launch {
            wifiDropServer.isRunning.collect { r -> _uiState.update { it.copy(isWifiDropServerRunning = r) } }
        }
        viewModelScope.launch {
            wifiDropServer.serverUrl.collect { u -> _uiState.update { it.copy(wifiDropServerUrl = u) } }
        }
        viewModelScope.launch {
            wifiDropServer.downloadCount.collect { c -> _uiState.update { it.copy(wifiDropDownloadCount = c) } }
        }
        viewModelScope.launch {
            wifiDropServer.lastDownloadStatus.collect { s -> _uiState.update { it.copy(wifiDropStatus = s) } }
        }
        viewModelScope.launch {
            udpClient.telemetry.collect { telem -> if (telem != null) applyTelemetry(telem) }
        }
        viewModelScope.launch {
            bluetoothClient.telemetry.collect { telem -> if (telem != null) applyTelemetry(telem) }
        }
    }

    private fun applyTelemetry(telem: LaptopTelemetry) {
        _uiState.update { state ->
            val nextMac = telem.macAddress.ifBlank { state.activeHostMac }
            val nextOs = if (telem.desktopOs != DesktopOs.UNKNOWN) telem.desktopOs else state.activeDesktopOs
            state.copy(
                laptopTelemetry = telem,
                connectedDisplaysCount = telem.displayCount,
                activeAppContext = telem.activeContext,
                activeDesktopOs = nextOs,
                activeHostMac = nextMac
            )
        }
        _transportState.update { it.copy(telemetry = telem, desktopOs = telem.desktopOs) }
    }

    // =========================================================================
    // Unidirectional Intent Entrypoints
    // =========================================================================

    fun handleTrackpadIntent(intent: TrackpadIntent) {
        when (intent) {
            is TrackpadIntent.Move -> onPointerMove(intent.dx, intent.dy)
            is TrackpadIntent.Scroll -> onScroll(intent.delta)
            TrackpadIntent.LeftClick -> onLeftClick()
            TrackpadIntent.RightClick -> onRightClick()
            TrackpadIntent.MiddleClick -> onMiddleClick()
            TrackpadIntent.LeftDown -> onLeftDown()
            TrackpadIntent.LeftUp -> onLeftUp()
            TrackpadIntent.ToggleDragLock -> toggleDragLock()
            is TrackpadIntent.KeyPress -> onKeyPress(intent.key)
            is TrackpadIntent.SendText -> onTextEntered(intent.text)
            is TrackpadIntent.KeyboardTextChanged -> setKeyboardText(intent.text)
            TrackpadIntent.ToggleKeyboard -> toggleKeyboard()
            is TrackpadIntent.Zoom -> onZoom(intent.zoomIn)
            is TrackpadIntent.Action -> triggerAction(intent.actionId)
            TrackpadIntent.JumpDisplay -> jumpDisplay()
            is TrackpadIntent.SwitchTab -> switchTab(intent.direction)
            TrackpadIntent.ToggleAirMotion -> toggleAirMotion()
            is TrackpadIntent.OpenMirror -> openScreenDigitizer(intent.open)
            is TrackpadIntent.UpdateQuickKeys -> updateQuickKeys(intent.keys)
            TrackpadIntent.ResetQuickKeys -> resetQuickKeys()
        }
    }

    fun handleConnectivityIntent(intent: ConnectivityIntent) {
        when (intent) {
            is ConnectivityIntent.SelectMode -> setConnectionMode(intent.mode)
            is ConnectivityIntent.ConnectIp -> {
                setTargetHostIp(intent.ip)
                setTargetPort(intent.port)
                navigateTo(AppScreen.TRACKPAD)
            }
            is ConnectivityIntent.ConnectDiscovered -> {
                connectToDiscoveredHost(intent.host)
                navigateTo(AppScreen.TRACKPAD)
            }
            is ConnectivityIntent.PairFromDeepLink -> connectFromPairingInput(intent.uriOrCode)
            is ConnectivityIntent.SelectHistory -> {
                setTargetHostIp(intent.item.ipAddress, intent.item.name)
                setTargetPort(intent.item.port)
            }
            is ConnectivityIntent.DeleteHistory -> removeHistoryItem(intent.item)
            is ConnectivityIntent.WakeDesktop -> wakeDesktop(intent.macAddress, intent.targetIp)
            is ConnectivityIntent.ConnectBluetooth -> connectBluetooth(intent.device)
            ConnectivityIntent.DisconnectBluetooth -> disconnectBluetooth()
            ConnectivityIntent.DisconnectAll -> disconnectFromDevice()
            ConnectivityIntent.RefreshAll -> {
                refreshHardwareStatus()
                triggerDiscoveryScan()
            }
        }
    }

    fun handleEcosystemIntent(intent: EcosystemIntent) {
        when (intent) {
            is EcosystemIntent.SyncClipboard -> syncClipboardToPc(intent.text)
            is EcosystemIntent.PullClipboard -> pullClipboardFromLaptop(intent.context)
            is EcosystemIntent.UploadFile -> uploadFileToPc(intent.uri, getApplication<Application>().contentResolver)
            EcosystemIntent.RefreshIncomingFiles -> refreshIncomingFilesFromLaptop()
            is EcosystemIntent.DownloadIncomingFile -> downloadFileFromLaptop(intent.file)
        }
    }

    // =========================================================================
    // Onboarding, Navigation & Preferences
    // =========================================================================

    fun completeOnboarding(mode: ConnectionMode? = null) {
        prefs.hasCompletedOnboarding = true
        _uiState.update { it.copy(hasCompletedOnboarding = true, activeTab = AppNavTab.TRACKPAD, currentScreen = AppScreen.TRACKPAD) }
        if (mode != null) setConnectionMode(mode)
    }

    fun reopenOnboarding() {
        _uiState.update { it.copy(hasCompletedOnboarding = false) }
    }

    fun toggleTelemetryCapsule() {
        val next = !_uiState.value.showTelemetryCapsule
        _uiState.update { it.copy(showTelemetryCapsule = next) }
        prefs.showTelemetryCapsule = next
    }

    fun toggleContextStrip() {
        val next = !_uiState.value.showContextStrip
        _uiState.update { it.copy(showContextStrip = next) }
        prefs.showContextStrip = next
    }

    fun toggleInertialScroll() {
        val next = !_uiState.value.inertialScrollEnabled
        _uiState.update { it.copy(inertialScrollEnabled = next) }
        prefs.inertialScrollEnabled = next
    }

    fun selectTab(tab: AppNavTab) {
        if (tab != AppNavTab.TRACKPAD) releaseRemoteInputs()
        _uiState.update { it.copy(activeTab = tab, currentScreen = AppScreen.TRACKPAD, isKeyboardOpen = false, dragLockActive = false) }
        refreshHardwareStatus()
        discoveryManager.triggerScan()
    }

    fun selectTheme(theme: MousePadTheme) {
        _uiState.update { it.copy(selectedTheme = theme) }
        prefs.saveTheme(theme)
    }

    fun setCustomTrackpadImage(path: String?) {
        val oldPath = _uiState.value.customImagePath
        if (path == null && !oldPath.isNullOrBlank()) {
            runCatching { File(oldPath).takeIf { it.exists() }?.delete() }
        }
        val theme = if (path != null) MousePadTheme.CUSTOM_PHOTO else MousePadTheme.STEALTH
        _uiState.update { it.copy(customImagePath = path, selectedTheme = theme) }
        prefs.saveCustomImagePath(path, theme)
    }

    fun navigateTo(screen: AppScreen) {
        _uiState.update { it.copy(currentScreen = screen) }
        refreshHardwareStatus()
        discoveryManager.triggerScan()
    }

    // =========================================================================
    // Transport, Bluetooth, Pairing & Wake-on-LAN
    // =========================================================================

    private fun dispatchCommand(command: RemoteCommand) {
        coordinator.activeTransport(_uiState.value.connectionMode).send(command)
    }

    fun connectFromPairingInput(rawInput: String): Boolean {
        val parsed = PairAndWolUtils.parsePairingInput(rawInput)
        if (parsed == null) {
            _uiState.update { it.copy(statusMessage = "Invalid local pair code or link") }
            return false
        }
        manualDisconnect = false
        manualBluetoothPreferred = false
        failedOverToBluetooth = false
        applyTarget(parsed.ip, parsed.port, parsed.hostName, manual = true, os = parsed.os, mac = parsed.macAddress)
        if (_uiState.value.connectionMode != ConnectionMode.WIFI_UDP) {
            setConnectionMode(ConnectionMode.WIFI_UDP)
        }
        if (_uiState.value.settings.hapticFeedback) haptics.click()
        return true
    }

    fun wakeDesktop(macAddress: String = _uiState.value.activeHostMac, targetIp: String? = _uiState.value.settings.targetHostIp) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = PairAndWolUtils.sendWakeOnLan(macAddress, targetIp)
            _uiState.update {
                it.copy(wolStatus = res.getOrElse { err -> err.message ?: "Could not wake desktop" })
            }
        }
    }

    fun scanBluetoothDevices() {
        val devices = bluetoothClient.getPairedDevices()
        _uiState.update { it.copy(bluetoothDevices = devices) }
    }

    fun onBluetoothPermissionsGranted() {
        scanBluetoothDevices()
        if (_uiState.value.connectionMode == ConnectionMode.BLUETOOTH &&
            !bluetoothClient.isConnected.value &&
            !bluetoothClient.isConnecting
        ) {
            connectPreferredBluetoothDevice(force = true)
        }
    }

    private fun connectPreferredBluetoothDevice(force: Boolean = false) {
        if (bluetoothClient.isConnected.value || bluetoothClient.isConnecting) return
        val now = System.currentTimeMillis()
        if (!force && now - lastBtAutoAttemptMs < 10000L) return
        val state = _uiState.value
        val (lastAddr, lastName) = prefs.loadLastBluetoothDevice()
        val (paired, target) = coordinator.resolvePreferredBluetoothTarget(
            state.activeHostName,
            state.discoveredHosts,
            lastAddr,
            lastName
        )
        if (paired != state.bluetoothDevices) {
            _uiState.update { it.copy(bluetoothDevices = paired) }
        }
        target ?: return
        lastBtAutoAttemptMs = now
        prefs.saveLastBluetoothDevice(target.address, target.name)
        _uiState.update { it.copy(selectedBluetoothDevice = target, activeHostName = target.name) }
        bluetoothClient.connect(target.address, target.name)
    }

    fun connectBluetooth(device: BluetoothDeviceInfo) {
        manualDisconnect = false
        manualBluetoothPreferred = true
        failedOverToBluetooth = false
        prefs.saveConnectionMode(ConnectionMode.BLUETOOTH)
        prefs.saveLastBluetoothDevice(device.address, device.name)

        _uiState.update {
            it.copy(
                selectedBluetoothDevice = device,
                connectionMode = ConnectionMode.BLUETOOTH,
                activeHostName = device.name,
                bluetoothError = null
            )
        }
        bluetoothClient.connect(device.address, device.name)
    }

    fun disconnectBluetooth() {
        manualDisconnect = true
        bluetoothClient.disconnect()
        _uiState.update { it.copy(selectedBluetoothDevice = null, isLiveConnected = false) }
    }

    fun setConnectionMode(mode: ConnectionMode, fromFailover: Boolean = false) {
        if (!fromFailover) {
            manualDisconnect = false
            manualBluetoothPreferred = (mode == ConnectionMode.BLUETOOTH)
            failedOverToBluetooth = false
        }
        prefs.saveConnectionMode(mode)
        _uiState.update { it.copy(connectionMode = mode) }
        _transportState.update { it.copy(mode = mode) }

        if (mode == ConnectionMode.BLUETOOTH) {
            connectPreferredBluetoothDevice(force = !fromFailover)
            val (_, lastName) = prefs.loadLastBluetoothDevice()
            val targetName = bluetoothClient.connectedDeviceName.value
                ?: _uiState.value.selectedBluetoothDevice?.name
                ?: lastName
                ?: "Bluetooth Host"
            _uiState.update { it.copy(isLiveConnected = bluetoothClient.isConnected.value, activeHostName = targetName) }
        } else {
            val state = _uiState.value
            val live = coordinator.isWifiLive(state.settings.targetHostIp, LIVE_WINDOW_MS)
            _uiState.update {
                it.copy(
                    isLiveConnected = live,
                    activeHostName = state.settings.targetHostIp.ifBlank { "Laptop" }
                )
            }
        }
    }

    private fun evaluateAutoFailover() {
        val state = _uiState.value
        if (!state.autoFailoverEnabled || manualDisconnect) return
        val now = System.currentTimeMillis()
        if (now - lastFailoverSwitchMs < 4000L) return

        val wifiLive = coordinator.isWifiLive(state.settings.targetHostIp, LIVE_WINDOW_MS)
        val btConnected = bluetoothClient.isConnected.value

        if (state.connectionMode == ConnectionMode.WIFI_UDP && !wifiLive) {
            if (btConnected) {
                lastFailoverSwitchMs = now
                failedOverToBluetooth = true
                setConnectionMode(ConnectionMode.BLUETOOTH, fromFailover = true)
            } else if (state.isBluetoothEnabled) {
                connectPreferredBluetoothDevice(force = false)
                if (bluetoothClient.isConnecting || bluetoothClient.isConnected.value) {
                    lastFailoverSwitchMs = now
                    failedOverToBluetooth = true
                    setConnectionMode(ConnectionMode.BLUETOOTH, fromFailover = true)
                }
            }
        } else if (state.connectionMode == ConnectionMode.BLUETOOTH) {
            if (!btConnected && state.isBluetoothEnabled && !bluetoothClient.isConnecting) {
                connectPreferredBluetoothDevice(force = false)
            }
            if (wifiLive && failedOverToBluetooth && !manualBluetoothPreferred) {
                lastFailoverSwitchMs = now
                failedOverToBluetooth = false
                setConnectionMode(ConnectionMode.WIFI_UDP, fromFailover = true)
            }
        }
    }

    private fun refreshLiveStatus() {
        val state = _uiState.value
        if (state.connectionMode == ConnectionMode.BLUETOOTH) {
            val connected = bluetoothClient.isConnected.value
            val name = bluetoothClient.connectedDeviceName.value ?: state.activeHostName
            if (state.isLiveConnected != connected || state.activeHostName != name) {
                _uiState.update { it.copy(isLiveConnected = connected, activeHostName = name) }
                _transportState.update { it.copy(isLive = connected, hostName = name) }
            }
            return
        }
        val target = state.settings.targetHostIp
        val seenHost = state.discoveredHosts.firstOrNull { it.ipAddress == target }
        val live = coordinator.isWifiLive(target, LIVE_WINDOW_MS)
        val name = seenHost?.hostName ?: state.activeHostName
        if (state.isLiveConnected != live || state.activeHostName != name) {
            _uiState.update { it.copy(isLiveConnected = live, activeHostName = name) }
            _transportState.update { it.copy(isLive = live, hostName = name) }
        }
    }

    fun connectToDiscoveredHost(host: DiscoveredHost) {
        manualDisconnect = false
        manualBluetoothPreferred = false
        failedOverToBluetooth = false
        applyTarget(host.ipAddress, host.port, host.hostName, manual = false, os = host.os, mac = host.macAddress)
        if (_uiState.value.connectionMode != ConnectionMode.WIFI_UDP) {
            setConnectionMode(ConnectionMode.WIFI_UDP)
        }
        if (_uiState.value.settings.hapticFeedback) haptics.click()
    }

    private fun applyTarget(
        ip: String,
        port: Int,
        name: String?,
        manual: Boolean,
        os: DesktopOs = DesktopOs.UNKNOWN,
        mac: String = "",
        reconnectClient: Boolean = true
    ) {
        val cleanIp = ip.trim()
        val hosts = _uiState.value.discoveredHosts
        val discovered = hosts.find { it.ipAddress == cleanIp }
        val matchedName = name ?: discovered?.hostName ?: "Laptop"
        val resolvedOs = if (os != DesktopOs.UNKNOWN) os else (discovered?.os ?: _uiState.value.activeDesktopOs)
        val resolvedMac = mac.ifBlank { discovered?.macAddress ?: _uiState.value.activeHostMac }

        manualTarget = manual
        _uiState.update {
            it.copy(
                settings = it.settings.copy(targetHostIp = cleanIp, targetPort = port),
                activeHostName = matchedName,
                activeDesktopOs = resolvedOs,
                activeHostMac = resolvedMac,
                isLiveConnected = if (reconnectClient) false else it.isLiveConnected
            )
        }
        prefs.saveTarget(cleanIp, port, manual)
        if (reconnectClient) udpClient.configureTarget(cleanIp, port)
        saveToDeviceHistory(cleanIp, port, matchedName, resolvedOs, resolvedMac)
    }

    fun setTargetHostIp(ip: String, optionalName: String? = null, manual: Boolean = true) {
        applyTarget(ip, _uiState.value.settings.targetPort, optionalName, manual)
    }

    fun setTargetPort(port: Int) {
        val state = _uiState.value
        applyTarget(state.settings.targetHostIp, port, state.activeHostName, manualTarget)
    }

    fun disconnectFromDevice() {
        manualDisconnect = true
        if (_uiState.value.settings.hapticFeedback) haptics.heavyClick()
        dispatchCommand(RemoteCommand.Disconnect)
        if (_uiState.value.connectionMode == ConnectionMode.BLUETOOTH) bluetoothClient.disconnect()
        manualTarget = true
        prefs.saveTarget("", _uiState.value.settings.targetPort, true)
        _uiState.update {
            it.copy(
                isLiveConnected = false,
                activeHostName = "Disconnected",
                selectedBluetoothDevice = null,
                settings = it.settings.copy(targetHostIp = "")
            )
        }
        udpClient.clearTarget()
        navigateTo(AppScreen.HUB_SETTINGS)
    }

    fun triggerDiscoveryScan() = discoveryManager.triggerScan()

    // =========================================================================
    // Pointer, Scroll, Keys & Digitizer
    // =========================================================================

    fun onPointerMove(rawDx: Float, rawDy: Float) {
        val delta = physics.accumulateMove(rawDx, rawDy, _uiState.value.settings.sensitivity) ?: return
        dispatchCommand(RemoteCommand.Move(delta.first.toFloat(), delta.second.toFloat()))
    }

    fun onScroll(rawDy: Float) {
        val settings = _uiState.value.settings
        val steps = physics.accumulateScroll(rawDy, settings.scrollSensitivity, settings.invertScroll)
        if (steps != 0) {
            if (settings.hapticFeedback) haptics.scrollTick()
            dispatchCommand(RemoteCommand.Scroll(steps.toFloat()))
        }
    }

    fun onLeftClick() {
        if (_uiState.value.dragLockActive) {
            _uiState.update { it.copy(dragLockActive = false) }
            if (_uiState.value.settings.hapticFeedback) haptics.heavyClick()
            dispatchCommand(RemoteCommand.MouseUp(ClickButton.LEFT))
        } else {
            if (_uiState.value.settings.hapticFeedback) haptics.click()
            dispatchCommand(RemoteCommand.Click(ClickButton.LEFT))
        }
    }

    fun onLeftDown() {
        if (_uiState.value.settings.hapticFeedback) haptics.heavyClick()
        dispatchCommand(RemoteCommand.MouseDown(ClickButton.LEFT))
    }

    fun onLeftUp() = dispatchCommand(RemoteCommand.MouseUp(ClickButton.LEFT))

    fun onRightClick() {
        if (_uiState.value.settings.hapticFeedback) haptics.heavyClick()
        dispatchCommand(RemoteCommand.Click(ClickButton.RIGHT))
    }

    fun onMiddleClick() {
        if (_uiState.value.settings.hapticFeedback) haptics.click()
        dispatchCommand(RemoteCommand.Click(ClickButton.MIDDLE))
    }

    fun toggleDragLock() {
        val newLock = !_uiState.value.dragLockActive
        _uiState.update { it.copy(dragLockActive = newLock) }
        if (_uiState.value.settings.hapticFeedback) haptics.heavyClick()
        dispatchCommand(if (newLock) RemoteCommand.MouseDown(ClickButton.LEFT) else RemoteCommand.MouseUp(ClickButton.LEFT))
    }

    fun onKeyPress(key: String) {
        if (_uiState.value.settings.hapticFeedback) haptics.click()
        dispatchCommand(RemoteCommand.Key(key))
    }

    fun onTextEntered(text: String) {
        if (text.isNotEmpty()) {
            dispatchCommand(RemoteCommand.Text(text))
            _uiState.update { it.copy(keyboardInputText = "") }
        }
    }

    fun setKeyboardText(text: String) = _uiState.update { it.copy(keyboardInputText = text) }

    fun updateQuickKeys(keys: List<String>) {
        val trimmed = keys.take(8)
        _uiState.update { it.copy(customQuickKeys = trimmed) }
        prefs.saveQuickKeys(trimmed)
    }

    fun resetQuickKeys() {
        val defaults = KeyboardCatalog.DEFAULT_KEY_CODES
        _uiState.update { it.copy(customQuickKeys = defaults) }
        prefs.saveQuickKeys(defaults)
    }

    fun toggleKeyboard() = _uiState.update { it.copy(isKeyboardOpen = !it.isKeyboardOpen) }

    fun triggerAction(actionId: String) {
        if (_uiState.value.settings.hapticFeedback) haptics.click()
        dispatchCommand(RemoteCommand.Action(actionId))
    }

    fun onAbsoluteMove(u: Float, v: Float, displayIndex: Int = _uiState.value.selectedMirrorDisplay) =
        dispatchCommand(RemoteCommand.AbsoluteMove(u, v, displayIndex))

    fun onAbsoluteClick(u: Float, v: Float, button: String = "L", displayIndex: Int = _uiState.value.selectedMirrorDisplay) {
        if (_uiState.value.settings.hapticFeedback) haptics.click()
        dispatchCommand(RemoteCommand.AbsoluteClick(u, v, button, displayIndex))
    }

    fun selectMirrorDisplay(displayIndex: Int) = _uiState.update { it.copy(selectedMirrorDisplay = displayIndex) }
    fun requestBluetoothMirrorFrame(displayIndex: Int = _uiState.value.selectedMirrorDisplay) = bluetoothClient.requestMirrorFrame(displayIndex)
    fun sendSafetyClear() = dispatchCommand(RemoteCommand.SafetyClear)
    fun toggleLiveMirror() = _uiState.update { it.copy(isLiveMirrorActive = !it.isLiveMirrorActive) }

    fun openScreenDigitizer(open: Boolean) {
        releaseRemoteInputs()
        _uiState.update { it.copy(showScreenDigitizer = open, isLiveMirrorActive = open) }
    }

    fun jumpDisplay() {
        if (_uiState.value.settings.hapticFeedback) haptics.heavyClick()
        dispatchCommand(RemoteCommand.DisplayJump("next"))
    }

    fun switchTab(direction: Int) {
        if (_uiState.value.settings.hapticFeedback) haptics.scrollTick()
        dispatchCommand(RemoteCommand.TabSwitch(direction))
    }

    // =========================================================================
    // Two-Way Clipboard & File Transfers
    // =========================================================================

    fun syncClipboardToPc(text: String) {
        if (text.isNotBlank()) {
            val base64 = android.util.Base64.encodeToString(text.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
            dispatchCommand(RemoteCommand.ClipboardSync(base64))
            _uiState.update { it.copy(lastCopiedText = text, clipboardStatus = "Sent to desktop clipboard") }
            if (_uiState.value.settings.hapticFeedback) haptics.click()
        }
    }

    fun pullClipboardFromLaptop(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            var pulled: String? = null
            coordinator.pullClipboard(state.connectionMode, state.settings.targetHostIp, state.settings.targetPort) { res ->
                pulled = res.getOrNull()
            }
            if (pulled != null) {
                val value = pulled!!
                if (value.isNotEmpty()) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("AirGlide", value))
                }
                _uiState.update {
                    it.copy(
                        pulledClipboardText = value,
                        clipboardStatus = if (value.isEmpty()) "Desktop clipboard is empty" else "Pulled & copied to phone"
                    )
                }
            } else {
                _uiState.update { it.copy(clipboardStatus = "Could not read desktop clipboard") }
            }
        }
    }

    fun refreshIncomingFilesFromLaptop() {
        val state = _uiState.value
        _uiState.update { it.copy(isRefreshingIncomingFiles = true, incomingFileStatus = "Checking desktop outbox…") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val files = if (state.connectionMode == ConnectionMode.BLUETOOTH && bluetoothClient.isConnected.value) {
                    bluetoothClient.fetchOutgoingFiles().getOrThrow()
                } else {
                    require(state.settings.targetHostIp.isNotBlank()) { "Connect to a desktop first" }
                    coordinator.fetchOutgoingFilesWifi(state.settings.targetHostIp, state.settings.targetPort).getOrThrow()
                }
                _uiState.update {
                    it.copy(
                        outgoingDesktopFiles = files,
                        incomingFileStatus = if (files.isEmpty()) "No files queued on desktop yet" else "${files.size} file(s) ready"
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(incomingFileStatus = "Refresh failed: ${e.message}") }
            } finally {
                _uiState.update { it.copy(isRefreshingIncomingFiles = false) }
            }
        }
    }

    fun downloadFileFromLaptop(file: OutgoingDesktopFile) {
        val state = _uiState.value
        _uiState.update { it.copy(isFileTransferring = true, incomingFileStatus = "Downloading ${file.name}…") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val savedName = if (state.connectionMode == ConnectionMode.BLUETOOTH && bluetoothClient.isConnected.value) {
                    bluetoothClient.downloadOutgoingFile(getApplication(), file.id, file.name).getOrThrow()
                } else {
                    require(state.settings.targetHostIp.isNotBlank()) { "Connect to a desktop first" }
                    coordinator.downloadOutgoingFileWifi(state.settings.targetHostIp, state.settings.targetPort, file).getOrThrow()
                }
                _uiState.update { it.copy(incomingFileStatus = "Saved $savedName in Downloads/AirGlide") }
            } catch (e: Exception) {
                _uiState.update { it.copy(incomingFileStatus = "Download failed: ${e.message}") }
            } finally {
                _uiState.update { it.copy(isFileTransferring = false) }
            }
        }
    }

    fun uploadFileToPc(uri: Uri, contentResolver: ContentResolver) {
        if (_uiState.value.isFileTransferring) return
        val state = _uiState.value
        val useBluetooth = state.connectionMode == ConnectionMode.BLUETOOTH && bluetoothClient.isConnected.value
        val targetIp = state.settings.targetHostIp
        if (!useBluetooth && targetIp.isBlank()) {
            _uiState.update { it.copy(fileTransferStatus = "Connect over Wi-Fi or Bluetooth first.") }
            return
        }
        _uiState.update { it.copy(isFileTransferring = true, fileTransferStatus = "Preparing file…") }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                var fileName = "shared_file.bin"
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) fileName = c.getString(0) ?: fileName
                }
                if (useBluetooth) {
                    _uiState.update { it.copy(fileTransferStatus = "Sending $fileName via Bluetooth…") }
                    val msg = bluetoothClient.sendFile(contentResolver, uri, fileName).getOrThrow()
                    _uiState.update { it.copy(fileTransferStatus = msg) }
                } else {
                    _uiState.update { it.copy(fileTransferStatus = "Sending $fileName…") }
                    val msg = coordinator.uploadFileWifi(targetIp, state.settings.targetPort, contentResolver, uri, fileName).getOrThrow()
                    _uiState.update { it.copy(fileTransferStatus = msg) }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(fileTransferStatus = "Could not send file: ${e.message}") }
            } finally {
                _uiState.update { it.copy(isFileTransferring = false) }
            }
        }
    }

    // =========================================================================
    // Auto-Scroll, Gestures, Installer, Deck & Settings
    // =========================================================================

    fun setAutoScrollSpeed(speed: Float) {
        _uiState.update { it.copy(autoScrollSpeed = speed, isAutoScrolling = speed != 0f) }
        autoScrollJob?.cancel()
        if (speed != 0f) {
            autoScrollJob = viewModelScope.launch(Dispatchers.IO) {
                while (isActive) {
                    dispatchCommand(RemoteCommand.Scroll(speed))
                    delay(55L)
                }
            }
        }
    }

    fun stopAutoScroll() {
        autoScrollJob?.cancel()
        autoScrollJob = null
        _uiState.update { it.copy(autoScrollSpeed = 0f, isAutoScrolling = false) }
    }

    fun toggleAutoFailover() {
        val next = !_uiState.value.autoFailoverEnabled
        _uiState.update { it.copy(autoFailoverEnabled = next) }
        prefs.autoFailoverEnabled = next
    }

    fun toggleWalkAwayLock() {
        val next = !_uiState.value.walkAwayLockEnabled
        _uiState.update { it.copy(walkAwayLockEnabled = next) }
        prefs.walkAwayLockEnabled = next
        dispatchCommand(RemoteCommand.Action(if (next) "GUARD_ON" else "GUARD_OFF"))
    }

    fun setInstallTargetType(type: InstallTargetType) = _uiState.update { it.copy(installTargetType = type, isInstallRequestSent = false) }
    fun selectInstallBluetoothDevice(device: BluetoothDeviceInfo) = _uiState.update { it.copy(selectedInstallBluetoothDevice = device, isInstallRequestSent = false) }
    fun selectInstallWifiHost(host: DiscoveredHost?) = _uiState.update { it.copy(selectedInstallWifiHost = host, isInstallRequestSent = false) }
    fun startWifiDropServer(context: Context) = wifiDropServer.start(context, preferredPort = 8080, senderName = deviceName)
    fun stopWifiDropServer() = wifiDropServer.stop()

    fun sendInstallRequest(context: Context) {
        val state = _uiState.value
        if (state.installTargetType == InstallTargetType.BLUETOOTH) {
            val target = state.selectedInstallBluetoothDevice
            val targetName = target?.name ?: "Paired Laptop"
            viewModelScope.launch {
                _uiState.update { it.copy(isInstallRequestSent = true, wifiDropStatus = "Sending installer to $targetName over Bluetooth…") }
                val ok = BluetoothDropManager.beamReceiverViaBluetooth(context, target?.address)
                _uiState.update {
                    it.copy(wifiDropStatus = if (ok) "Request sent! Tap Accept on $targetName." else "Could not beam to $targetName.")
                }
            }
        } else {
            startWifiDropServer(context)
            _uiState.update { it.copy(isInstallRequestSent = true, wifiDropStatus = "Wi-Fi drop active! Open the link on your computer.") }
        }
    }

    fun beamReceiverViaBluetooth(context: Context, targetAddress: String? = null) {
        val target = targetAddress ?: _uiState.value.selectedInstallBluetoothDevice?.address
        viewModelScope.launch {
            _uiState.update { it.copy(wifiDropStatus = "Preparing Bluetooth transfer…", isInstallRequestSent = true) }
            val ok = BluetoothDropManager.beamReceiverViaBluetooth(context, target)
            _uiState.update {
                it.copy(wifiDropStatus = if (ok) "Bluetooth beam started! Accept on desktop." else "Ensure devices are paired first.")
            }
        }
    }

    fun saveReceiverToPhoneDownloads(context: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(wifiDropStatus = "Saving receiver to Downloads…") }
            val result = AssetInstallerManager.saveToPhoneDownloads(context)
            _uiState.update { it.copy(wifiDropStatus = result) }
        }
    }

    fun shareReceiverGeneric(context: Context) {
        viewModelScope.launch { BluetoothDropManager.shareReceiverGeneric(context) }
    }

    fun onZoom(zoomIn: Boolean) { haptics.scrollTick(); dispatchCommand(RemoteCommand.Action(if (zoomIn) "ZOOM_IN" else "ZOOM_OUT")) }
    fun onWinTab() { haptics.click(); dispatchCommand(RemoteCommand.Action("WIN_TAB")) }
    fun onWinD() { haptics.click(); dispatchCommand(RemoteCommand.Action("WIN_D")) }
    fun onAltTab() { haptics.click(); dispatchCommand(RemoteCommand.Action("ALT_TAB")) }
    fun onWinA() { haptics.heavyClick(); dispatchCommand(RemoteCommand.Action("WIN_A")) }

    fun slideNext() { haptics.click(); dispatchCommand(RemoteCommand.Action("SLIDE_NEXT")) }
    fun slidePrev() { haptics.click(); dispatchCommand(RemoteCommand.Action("SLIDE_PREV")) }
    fun slideStart() { haptics.heavyClick(); dispatchCommand(RemoteCommand.Action("SLIDE_START")) }
    fun slideEnd() { haptics.click(); dispatchCommand(RemoteCommand.Action("SLIDE_END")) }
    fun slideBlankB() { haptics.click(); dispatchCommand(RemoteCommand.Action("SLIDE_BLANK_B")) }
    fun slideBlankW() { haptics.click(); dispatchCommand(RemoteCommand.Action("SLIDE_BLANK_W")) }

    fun sendGamepadInput(btnCode: String) {
        haptics.click()
        val keyId = btnCode.removePrefix("GP_")
        val boundKey = _uiState.value.gamepadKeyMap[keyId]
        if (!boundKey.isNullOrBlank()) dispatchCommand(RemoteCommand.Key(boundKey))
        else dispatchCommand(RemoteCommand.Action(btnCode))
    }

    fun selectGamepadPreset(presetName: String) {
        val map = GamepadPresets.PRESETS[presetName] ?: return
        _uiState.update { it.copy(activeGamepadPreset = presetName, gamepadKeyMap = map) }
        prefs.saveGamepadPreset(presetName)
    }

    fun updateGamepadButtonBinding(buttonId: String, keyCode: String) {
        val updated = _uiState.value.gamepadKeyMap.toMutableMap().apply { put(buttonId, keyCode) }
        _uiState.update { it.copy(activeGamepadPreset = "Custom", gamepadKeyMap = updated) }
        prefs.saveCustomGamepadMap(updated)
    }

    fun mediaPlayPause() { haptics.click(); dispatchCommand(RemoteCommand.Action("MEDIA_PLAY_PAUSE")) }
    fun mediaNext() { haptics.click(); dispatchCommand(RemoteCommand.Action("MEDIA_NEXT")) }
    fun mediaPrev() { haptics.click(); dispatchCommand(RemoteCommand.Action("MEDIA_PREV")) }
    fun mediaMute() { haptics.click(); dispatchCommand(RemoteCommand.Action("VOLUME_MUTE")) }
    fun volumeUp() { haptics.scrollTick(); dispatchCommand(RemoteCommand.Action("VOLUME_UP")) }
    fun volumeDown() { haptics.scrollTick(); dispatchCommand(RemoteCommand.Action("VOLUME_DOWN")) }
    fun mediaRewind() { haptics.click(); dispatchCommand(RemoteCommand.Action("MEDIA_REWIND")) }
    fun mediaForward() { haptics.click(); dispatchCommand(RemoteCommand.Action("MEDIA_FORWARD")) }

    fun setDeckSubTab(tab: String) = _uiState.update { it.copy(deckActiveSubTab = tab) }

    fun triggerCustomMacro(tile: CustomMacroTile) {
        haptics.click()
        when (tile.actionType.uppercase()) {
            "HOTKEY" -> dispatchCommand(RemoteCommand.Action("HOTKEY:${tile.actionPayload}"))
            "URL" -> dispatchCommand(RemoteCommand.Text(tile.actionPayload))
            else -> dispatchCommand(RemoteCommand.Action(tile.actionPayload.ifBlank { tile.title }))
        }
    }

    fun addCustomMacroTile(tile: CustomMacroTile) {
        val current = _uiState.value.customMacroTiles + tile
        _uiState.update { it.copy(customMacroTiles = current) }
        prefs.saveCustomMacroTiles(current)
    }

    fun removeCustomMacroTile(id: String) {
        val current = _uiState.value.customMacroTiles.filter { it.id != id }
        _uiState.update { it.copy(customMacroTiles = current) }
        prefs.saveCustomMacroTiles(current)
    }

    fun setLayout(layout: TouchpadLayout) {
        _uiState.update { it.copy(layout = layout) }
        prefs.saveLayout(layout)
    }

    fun updateSensitivity(value: Float) {
        _uiState.update { it.copy(settings = it.settings.copy(sensitivity = value)) }
        prefs.saveSensitivity(value)
    }

    fun updateScrollSensitivity(value: Float) {
        _uiState.update { it.copy(settings = it.settings.copy(scrollSensitivity = value)) }
        prefs.saveScrollSensitivity(value)
    }

    fun toggleInvertScroll() {
        val next = !_uiState.value.settings.invertScroll
        _uiState.update { it.copy(settings = it.settings.copy(invertScroll = next)) }
        prefs.saveInvertScroll(next)
    }

    fun toggleHaptics() {
        val next = !_uiState.value.settings.hapticFeedback
        _uiState.update { it.copy(settings = it.settings.copy(hapticFeedback = next)) }
        prefs.saveHaptics(next)
    }

    fun toggleAirMotion() {
        val active = airMotionSensor.toggle()
        _uiState.update { it.copy(isAirMotionActive = active) }
        if (_uiState.value.settings.hapticFeedback) haptics.click()
    }

    fun calibrateAirMotionCenter() {
        airMotionSensor.calibrateCenter()
        if (_uiState.value.settings.hapticFeedback) haptics.heavyClick()
    }

    fun updateAirMotionSensitivity(value: Float) {
        airMotionSensor.motionSensitivity = value
        _uiState.update { it.copy(airMotionSensitivity = value) }
    }

    fun toggleVolumeButtons() {
        val next = !_uiState.value.useVolumeButtonsForNavigation
        _uiState.update { it.copy(useVolumeButtonsForNavigation = next) }
        prefs.useVolumeNavigation = next
    }

    fun shouldHandleVolumeButtons(): Boolean {
        val state = _uiState.value
        return state.useVolumeButtonsForNavigation && state.isLiveConnected &&
            state.currentScreen != AppScreen.DEVICE_CONNECTION &&
            (state.activeTab == AppNavTab.TRACKPAD ||
                (state.activeTab == AppNavTab.DECK && state.deckActiveSubTab == "PRESENT"))
    }

    fun releaseRemoteInputs() {
        sendSafetyClear()
        stopAutoScroll()
        physics.reset()
        if (_uiState.value.isAirMotionActive) toggleAirMotion()
        _uiState.update { it.copy(dragLockActive = false) }
    }

    fun onVolumeUp(): Boolean {
        if (!shouldHandleVolumeButtons()) return false
        if (_uiState.value.settings.hapticFeedback) haptics.click()
        dispatchCommand(RemoteCommand.Key("PAGE_UP"))
        return true
    }

    fun onVolumeDown(): Boolean {
        if (!shouldHandleVolumeButtons()) return false
        if (_uiState.value.settings.hapticFeedback) haptics.click()
        dispatchCommand(RemoteCommand.Key("PAGE_DOWN"))
        return true
    }

    fun refreshHardwareStatus() {
        val app = getApplication<Application>()
        val wifiOn = NetworkUtils.isWifiHardwareEnabled(app)
        val btOn = NetworkUtils.isBluetoothHardwareEnabled(app)
        val netConnected = NetworkUtils.isWifiOrHotspotConnected(app)
        val localIp = NetworkUtils.getLocalIpAddress()

        val current = _uiState.value
        val paired = if (btOn && (!current.isBluetoothEnabled || current.bluetoothDevices.isEmpty())) {
            bluetoothClient.getPairedDevices()
        } else if (!btOn) emptyList() else current.bluetoothDevices

        _uiState.update {
            it.copy(
                isWifiEnabled = wifiOn,
                isBluetoothEnabled = btOn,
                isLocalNetworkActive = netConnected,
                localIp = localIp,
                bluetoothDevices = paired
            )
        }
    }

    fun saveToDeviceHistory(
        ip: String,
        port: Int,
        customName: String? = null,
        os: DesktopOs = DesktopOs.UNKNOWN,
        mac: String = ""
    ) {
        val current = _uiState.value.deviceHistory.toMutableList()
        val idx = current.indexOfFirst { it.ipAddress == ip && it.port == port }
        val prev = if (idx >= 0) current[idx] else null
        val name = customName ?: prev?.name ?: "Laptop (${ip.takeLast(6)})"
        val resolvedOs = if (os != DesktopOs.UNKNOWN) os else (prev?.os ?: DesktopOs.UNKNOWN)
        val resolvedMac = mac.ifBlank { prev?.macAddress ?: "" }
        if (idx >= 0) current.removeAt(idx)
        current.add(0, DeviceHistoryItem(name, ip, port, System.currentTimeMillis(), resolvedOs, resolvedMac))
        if (current.size > 8) current.removeAt(current.size - 1)
        _uiState.update { it.copy(deviceHistory = current) }
        prefs.saveHistorySet(current)
    }

    fun removeHistoryItem(item: DeviceHistoryItem) {
        val current = _uiState.value.deviceHistory.filterNot { it.ipAddress == item.ipAddress && it.port == item.port }
        _uiState.update { it.copy(deviceHistory = current) }
        prefs.saveHistorySet(current)
    }

    override fun onCleared() {
        super.onCleared()
        stopAutoScroll()
        airMotionSensor.stop()
        discoveryManager.stop()
        udpClient.close()
        bluetoothClient.disconnect()
        wifiDropServer.stop()
    }
}
