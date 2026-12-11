package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AppNavTab
import com.example.model.AppScreen
import com.example.ui.dialogs.DesktopScriptDialog
import com.example.ui.dialogs.InstallOnLaptopDialog
import com.example.ui.dialogs.PermissionsAndSecurityDialog
import com.example.ui.screens.ControllerScreen
import com.example.ui.screens.DeckScreen
import com.example.ui.screens.DeviceConnectivityScreen
import com.example.ui.screens.EcosystemScreen
import com.example.ui.screens.HelpScreen
import com.example.ui.screens.HubSettingsScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ScreenDigitizerScreen
import com.example.ui.screens.ThemesScreen
import com.example.ui.theme.AirGlideTheme
import com.example.ui.theme.BorderDark
import com.example.ui.theme.GrayMuted
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.LocalKineticChroma
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TrueBlack
import com.example.ui.theme.WhitePrimary
import com.example.viewmodel.AirGlideViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: AirGlideViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Keep screen awake while mouse controller is in use
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        handleDeepLinkIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            AirGlideTheme(
                darkTheme = true,
                connectionMode = state.connectionMode,
                isLiveConnected = state.isLiveConnected,
                isActionActive = state.dragLockActive || state.showScreenDigitizer || state.isAirMotionActive,
                selectedTheme = state.selectedTheme
            ) {
                AirGlideApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (data.startsWith("airglide://pair", ignoreCase = true)) {
            if (viewModel.connectFromPairingInput(data)) {
                viewModel.completeOnboarding()
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (viewModel.shouldHandleVolumeButtons()) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                if (event?.repeatCount == 0) {
                    if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) viewModel.onVolumeUp()
                    else viewModel.onVolumeDown()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (viewModel.shouldHandleVolumeButtons() &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onPause() {
        viewModel.releaseRemoteInputs()
        super.onPause()
    }
    override fun onResume() {
        super.onResume()
        viewModel.refreshHardwareStatus()
        viewModel.triggerDiscoveryScan()
    }
}

@Composable
fun AirGlideApp(viewModel: AirGlideViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tabStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    var showScriptDialog by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showFullHelpDialog by remember { mutableStateOf(false) }
    var showInstallOnLaptopDialog by remember { mutableStateOf(false) }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted) {
            viewModel.onBluetoothPermissionsGranted()
        }
    }

    androidx.activity.compose.BackHandler(enabled = uiState.showScreenDigitizer || uiState.currentScreen == AppScreen.DEVICE_CONNECTION || uiState.activeTab != AppNavTab.ECOSYSTEM) {
        when {
            uiState.showScreenDigitizer -> viewModel.openScreenDigitizer(false)
            uiState.currentScreen == AppScreen.DEVICE_CONNECTION -> viewModel.navigateTo(AppScreen.TRACKPAD)
            else -> viewModel.selectTab(AppNavTab.ECOSYSTEM)
        }
    }
    val cyanAccent = Color(0xFF06B6D4)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = TrueBlack,
        bottomBar = {
            // Keep Files and Mousepad tabs directly accessible; hide during onboarding, keyboard, mirror, or connection modal.
            if (uiState.hasCompletedOnboarding &&
                !uiState.isKeyboardOpen &&
                uiState.currentScreen != AppScreen.DEVICE_CONNECTION &&
                !uiState.showScreenDigitizer
            ) {
                val chroma = LocalKineticChroma.current
                NavigationBar(
                    containerColor = ObsidianSurface,
                    tonalElevation = 0.dp
                ) {
                    val destinations = listOf(
                        Triple(AppNavTab.TRACKPAD, "Mousepad", Icons.Default.Mouse),
                        Triple(AppNavTab.ECOSYSTEM, "Files", Icons.Default.Sync),
                        Triple(AppNavTab.DECK, "Tools", Icons.Default.Dashboard),
                        Triple(AppNavTab.THEMES, "Themes", Icons.Default.Palette),
                        Triple(AppNavTab.SETTINGS, "Settings", Icons.Default.Settings)
                    )
                    destinations.forEach { (tab, title, icon) ->
                        NavigationBarItem(
                            selected = uiState.activeTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            icon = {
                                if (tab == AppNavTab.ECOSYSTEM && uiState.outgoingDesktopFiles.isNotEmpty()) {
                                    BadgedBox(badge = { Badge { Text("${uiState.outgoingDesktopFiles.size}") } }) {
                                        Icon(icon, contentDescription = title)
                                    }
                                } else {
                                    Icon(icon, contentDescription = title)
                                }
                            },
                            label = { Text(title, maxLines = 1, softWrap = false, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = chroma.primaryAccent,
                                selectedTextColor = chroma.primaryAccent,
                                indicatorColor = chroma.badgeBg,
                                unselectedIconColor = GraySecondary,
                                unselectedTextColor = GraySecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = (if (uiState.showScreenDigitizer) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            }).background(ObsidianBg)
        ) {
            if (!uiState.hasCompletedOnboarding) {
                OnboardingScreen(
                    state = uiState,
                    onSelectMode = { mode -> viewModel.setConnectionMode(mode) },
                    onScanBluetooth = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btPermissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                        } else {
                            viewModel.scanBluetoothDevices()
                        }
                    },
                    onSelectDiscoveredHost = { host -> viewModel.connectToDiscoveredHost(host) },
                    onConnectBluetooth = { device -> viewModel.connectBluetooth(device) },
                    onPairLink = { raw -> viewModel.connectFromPairingInput(raw) },
                    onOpenInstallReceiver = { showInstallOnLaptopDialog = true },
                    onRefreshDiscovery = {
                        viewModel.refreshHardwareStatus()
                        viewModel.triggerDiscoveryScan()
                    },
                    onContinueToMousepad = { mode -> viewModel.completeOnboarding(mode) }
                )
            } else if (uiState.showScreenDigitizer) {
                ScreenDigitizerScreen(
                    state = uiState,
                    onBack = { viewModel.openScreenDigitizer(false) },
                    onAbsoluteMove = { u, v, disp -> viewModel.onAbsoluteMove(u, v, disp) },
                    onAbsoluteClick = { u, v, btn, disp -> viewModel.onAbsoluteClick(u, v, btn, disp) },
                    onMirrorScroll = { delta -> viewModel.onScroll(delta) },
                    onLeftDown = { viewModel.onLeftDown() },
                    onLeftUp = { viewModel.onLeftUp() },
                    onSafetyClear = { viewModel.sendSafetyClear() },
                    onToggleLiveMirror = { viewModel.toggleLiveMirror() },
                    onSelectDisplay = { disp -> viewModel.selectMirrorDisplay(disp) },
                    onKeyPress = { key -> viewModel.onKeyPress(key) },
                    onSendText = { text -> viewModel.onTextEntered(text) },
                    onUpdateQuickKeys = { keys -> viewModel.updateQuickKeys(keys) },
                    onResetQuickKeys = { viewModel.resetQuickKeys() },
                    bluetoothMirrorFrames = viewModel.bluetoothMirrorFrames,
                    onRequestBluetoothMirrorFrame = { disp -> viewModel.requestBluetoothMirrorFrame(disp) }
                )
            } else if (uiState.currentScreen == AppScreen.DEVICE_CONNECTION) {
                DeviceConnectivityScreen(
                    state = uiState,
                    onBack = { viewModel.navigateTo(AppScreen.TRACKPAD) },
                    onConnectToIp = { ip, port ->
                        viewModel.setTargetHostIp(ip)
                        viewModel.setTargetPort(port)
                        viewModel.navigateTo(AppScreen.TRACKPAD)
                    },
                    onSelectDiscoveredHost = { host ->
                        viewModel.connectToDiscoveredHost(host)
                        viewModel.navigateTo(AppScreen.TRACKPAD)
                    },
                    onDisconnect = { viewModel.disconnectFromDevice() },
                    onSelectHistoryDevice = { historyItem ->
                        viewModel.setTargetHostIp(historyItem.ipAddress, historyItem.name)
                        viewModel.setTargetPort(historyItem.port)
                    },
                    onDeleteHistoryItem = { item -> viewModel.removeHistoryItem(item) },
                    onOpenCompanionScript = { showScriptDialog = true },
                    onRefreshHardware = {
                        viewModel.refreshHardwareStatus()
                        viewModel.triggerDiscoveryScan()
                    },
                    onSelectConnectionMode = { mode -> viewModel.setConnectionMode(mode) },
                    onScanBluetooth = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btPermissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                        } else {
                            viewModel.scanBluetoothDevices()
                        }
                    },
                    onConnectBluetooth = { device -> viewModel.connectBluetooth(device) },
                    onDisconnectBluetooth = { viewModel.disconnectBluetooth() },
                    onOpenInstallOnLaptop = { showInstallOnLaptopDialog = true },
                    onPairDeepLink = { raw ->
                        val ok = viewModel.connectFromPairingInput(raw)
                        if (ok) viewModel.navigateTo(AppScreen.TRACKPAD)
                        ok
                    },
                    onWakeDesktop = { mac, ip -> viewModel.wakeDesktop(mac, ip) }
                )
            } else {
                // Preserve selections and expanded sections while visiting other screens.
                tabStateHolder.SaveableStateProvider(uiState.activeTab.name) {
                when (uiState.activeTab) {
                    AppNavTab.TRACKPAD -> {
                        ControllerScreen(
                            state = uiState,
                            onBackToHub = { viewModel.selectTab(AppNavTab.ECOSYSTEM) },
                            onPointerMove = { dx, dy -> viewModel.onPointerMove(dx, dy) },
                            onScroll = { delta -> viewModel.onScroll(delta) },
                            onLeftClick = { viewModel.onLeftClick() },
                            onRightClick = { viewModel.onRightClick() },
                            onMiddleClick = { viewModel.onMiddleClick() },
                            onToggleDragLock = { viewModel.toggleDragLock() },
                            onKeyPress = { key -> viewModel.onKeyPress(key) },
                            onSendText = { text -> viewModel.onTextEntered(text) },
                            onKeyboardTextChange = { text -> viewModel.setKeyboardText(text) },
                            onToggleKeyboard = { viewModel.toggleKeyboard() },
                            onDisconnect = { viewModel.disconnectFromDevice() },
                            onLeftDown = { viewModel.onLeftDown() },
                            onLeftUp = { viewModel.onLeftUp() },
                            onZoom = { zoomIn -> viewModel.onZoom(zoomIn) },
                            onWinTab = { viewModel.onWinTab() },
                            onWinD = { viewModel.onWinD() },
                            onAltTab = { viewModel.onAltTab() },
                            onWinA = { viewModel.onWinA() },
                            onOpenPresenter = {
                                viewModel.setDeckSubTab("PRESENT")
                                viewModel.selectTab(AppNavTab.DECK)
                            },
                            onOpenGamepad = {
                                viewModel.setDeckSubTab("GAMEPAD")
                                viewModel.selectTab(AppNavTab.DECK)
                            },
                            onOpenMediaRemote = {
                                viewModel.setDeckSubTab("MEDIA")
                                viewModel.selectTab(AppNavTab.DECK)
                            },
                            onToggleAirMotion = { viewModel.toggleAirMotion() },
                            onJumpDisplay = { viewModel.jumpDisplay() },
                            onSwitchTab = { dir -> viewModel.switchTab(dir) },
                            onSetAutoScrollSpeed = { spd -> viewModel.setAutoScrollSpeed(spd) },
                            onStopAutoScroll = { viewModel.stopAutoScroll() },
                            onUpdateQuickKeys = { keys -> viewModel.updateQuickKeys(keys) },
                            onResetQuickKeys = { viewModel.resetQuickKeys() },
                            onOpenFullHelp = { showFullHelpDialog = true },
                            onTriggerAction = { act -> viewModel.triggerAction(act) },
                            onOpenScreenDigitizer = { viewModel.openScreenDigitizer(true) },
                            onOpenConnections = { viewModel.navigateTo(AppScreen.DEVICE_CONNECTION) },
                            onSwitchConnectionMode = { mode -> viewModel.setConnectionMode(mode) },
                            onOpenMirrorOnDisplay = { disp ->
                                viewModel.selectMirrorDisplay(disp)
                                viewModel.openScreenDigitizer(true)
                            },
                            onWakeDesktop = { viewModel.wakeDesktop() }
                        )
                    }

                    AppNavTab.DECK -> {
                        DeckScreen(
                            state = uiState,
                            onTriggerAction = { act -> viewModel.triggerAction(act) },
                            onJumpDisplay = { viewModel.jumpDisplay() },
                            onSwitchTab = { dir -> viewModel.switchTab(dir) },
                            onSetAutoScrollSpeed = { spd -> viewModel.setAutoScrollSpeed(spd) },
                            onStopAutoScroll = { viewModel.stopAutoScroll() },
                            onOpenScreenDigitizer = { viewModel.openScreenDigitizer(true) },
                            onSetSubTab = { tab -> viewModel.setDeckSubTab(tab) },
                            onTriggerCustomMacro = { tile -> viewModel.triggerCustomMacro(tile) },
                            onAddCustomMacro = { tile -> viewModel.addCustomMacroTile(tile) },
                            onDeleteCustomMacro = { id -> viewModel.removeCustomMacroTile(id) },
                            onNextSlide = { viewModel.slideNext() },
                            onPrevSlide = { viewModel.slidePrev() },
                            onStartSlideshow = { viewModel.slideStart() },
                            onEndSlideshow = { viewModel.slideEnd() },
                            onBlankB = { viewModel.slideBlankB() },
                            onBlankW = { viewModel.slideBlankW() },
                            onToggleLaserPointer = { active ->
                                if (active != uiState.isAirMotionActive) viewModel.toggleAirMotion()
                            },
                            onGamepadButton = { btn -> viewModel.sendGamepadInput(btn) },
                            onSelectGamepadPreset = { preset -> viewModel.selectGamepadPreset(preset) },
                            onBindGamepadButton = { btnId, keyCode -> viewModel.updateGamepadButtonBinding(btnId, keyCode) },
                            onMediaPlayPause = { viewModel.mediaPlayPause() },
                            onMediaNext = { viewModel.mediaNext() },
                            onMediaPrev = { viewModel.mediaPrev() },
                            onMediaMute = { viewModel.mediaMute() },
                            onMediaVolumeUp = { viewModel.volumeUp() },
                            onMediaVolumeDown = { viewModel.volumeDown() },
                            onMediaRewind = { viewModel.mediaRewind() },
                            onMediaForward = { viewModel.mediaForward() }
                        )
                    }

                    AppNavTab.ECOSYSTEM -> {
                        val context = LocalContext.current
                        EcosystemScreen(
                            state = uiState,
                            onSyncClipboard = { text -> viewModel.syncClipboardToPc(text) },
                            onPullClipboard = { viewModel.pullClipboardFromLaptop(context) },
                            onUploadFile = { uri -> viewModel.uploadFileToPc(uri, context.contentResolver) },
                            onRefreshIncomingFiles = { viewModel.refreshIncomingFilesFromLaptop() },
                            onDownloadIncomingFile = { file -> viewModel.downloadFileFromLaptop(file) },
                            onOpenMousepad = { viewModel.selectTab(AppNavTab.TRACKPAD) },
                            onConnect = { viewModel.navigateTo(AppScreen.DEVICE_CONNECTION) },
                            onSwitchMode = { mode -> viewModel.setConnectionMode(mode) },
                            onOpenMirrorOnDisplay = { disp ->
                                viewModel.selectMirrorDisplay(disp)
                                viewModel.openScreenDigitizer(true)
                            },
                            onWakeDesktop = { viewModel.wakeDesktop() }
                        )
                    }

                    AppNavTab.THEMES -> {
                        ThemesScreen(
                            currentTheme = uiState.selectedTheme,
                            customImagePath = uiState.customImagePath,
                            currentLayout = uiState.layout,
                            onSelectTheme = { theme -> viewModel.selectTheme(theme) },
                            onSetCustomImage = { path -> viewModel.setCustomTrackpadImage(path) },
                            onSelectLayout = { layout -> viewModel.setLayout(layout) }
                        )
                    }

                    AppNavTab.SETTINGS -> {
                        HubSettingsScreen(
                            state = uiState,
                            onNavigate = { screen -> viewModel.navigateTo(screen) },
                            onUpdateSensitivity = { s -> viewModel.updateSensitivity(s) },
                            onUpdateScrollSensitivity = { s -> viewModel.updateScrollSensitivity(s) },
                            onToggleInvertScroll = { viewModel.toggleInvertScroll() },
                            onToggleHaptics = { viewModel.toggleHaptics() },
                            onToggleAirMotion = { viewModel.toggleAirMotion() },
                            onCalibrateAirMotion = { viewModel.calibrateAirMotionCenter() },
                            onUpdateAirMotionSensitivity = { s -> viewModel.updateAirMotionSensitivity(s) },
                            onToggleVolumeButtons = { viewModel.toggleVolumeButtons() },
                            onConnectToDiscoveredHost = { host -> viewModel.connectToDiscoveredHost(host) },
                            onDisconnect = { viewModel.disconnectFromDevice() },
                            onLayoutChange = { l -> viewModel.setLayout(l) },
                            onSelectConnectionMode = { mode -> viewModel.setConnectionMode(mode) },
                            onScanBluetooth = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btPermissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                        } else {
                            viewModel.scanBluetoothDevices()
                        }
                    },
                            onConnectBluetooth = { device -> viewModel.connectBluetooth(device) },
                            onDisconnectBluetooth = { viewModel.disconnectBluetooth() },
                            onOpenMousepad = { viewModel.selectTab(AppNavTab.TRACKPAD) },
                            onOpenInstallOnLaptop = { showInstallOnLaptopDialog = true },
                            onToggleWalkAwayLock = { viewModel.toggleWalkAwayLock() },
                            onToggleAutoFailover = { viewModel.toggleAutoFailover() },
                            onToggleTelemetryCapsule = { viewModel.toggleTelemetryCapsule() },
                            onToggleContextStrip = { viewModel.toggleContextStrip() },
                            onToggleInertialScroll = { viewModel.toggleInertialScroll() },
                            onReopenOnboarding = { viewModel.reopenOnboarding() },
                            onOpenHelp = { showFullHelpDialog = true }
                        )
                    }
                }
                }
            }
        }
    }

    if (showFullHelpDialog) {
        Dialog(onDismissRequest = { showFullHelpDialog = false }) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 24.dp),
                shape = RoundedCornerShape(16.dp),
                color = TrueBlack,
                border = BorderStroke(1.dp, BorderDark)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AirGlide guide",
                            fontWeight = FontWeight.Bold,
                            color = WhitePrimary,
                            fontSize = 16.sp
                        )
                        IconButton(onClick = { showFullHelpDialog = false }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = WhitePrimary
                            )
                        }
                    }
                    HelpScreen(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (showInstallOnLaptopDialog) {
        val context = LocalContext.current
        InstallOnLaptopDialog(
            state = uiState,
            onSelectTargetType = { type -> viewModel.setInstallTargetType(type) },
            onSelectBluetoothDevice = { dev -> viewModel.selectInstallBluetoothDevice(dev) },
            onSelectWifiHost = { host -> viewModel.selectInstallWifiHost(host) },
            onSendInstallRequest = { ctx -> viewModel.sendInstallRequest(ctx) },
            onStartWifiDrop = { ctx -> viewModel.startWifiDropServer(ctx) },
            onStopWifiDrop = { viewModel.stopWifiDropServer() },
            onBeamBluetooth = { ctx -> viewModel.beamReceiverViaBluetooth(ctx) },
            onSaveToDownloads = { ctx -> viewModel.saveReceiverToPhoneDownloads(ctx) },
            onShareGeneric = { ctx -> viewModel.shareReceiverGeneric(ctx) },
            onScanBluetooth = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btPermissionLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                        } else {
                            viewModel.scanBluetoothDevices()
                        }
                    },
            onOpenTrackpad = {
                viewModel.stopWifiDropServer()
                showInstallOnLaptopDialog = false
                viewModel.selectTab(AppNavTab.TRACKPAD)
            },
            onDismiss = {
                viewModel.stopWifiDropServer()
                showInstallOnLaptopDialog = false
            }
        )
    }

    if (showScriptDialog) {
        DesktopScriptDialog(
            onDismiss = { showScriptDialog = false }
        )
    }

    if (showSecurityDialog) {
        PermissionsAndSecurityDialog(
            onDismiss = { showSecurityDialog = false }
        )
    }
}
