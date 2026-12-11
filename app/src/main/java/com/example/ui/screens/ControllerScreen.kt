package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConnectionMode
import com.example.model.TouchpadLayout
import com.example.ui.components.AppContextStrip
import com.example.ui.components.HelpButton
import com.example.ui.components.LiveDeviceCapsule
import com.example.ui.components.RemoteKeyboardBar
import com.example.ui.components.ScrollStrip
import com.example.ui.components.TrackpadSurface
import com.example.ui.theme.CoralActive
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.LocalKineticChroma
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.WhitePrimary
import com.example.viewmodel.AirGlideUiState

@Composable
fun ControllerScreen(
    state: AirGlideUiState,
    onBackToHub: () -> Unit,
    onPointerMove: (Float, Float) -> Unit,
    onScroll: (Float) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onMiddleClick: () -> Unit,
    onToggleDragLock: () -> Unit,
    onKeyPress: (String) -> Unit,
    onSendText: (String) -> Unit,
    onKeyboardTextChange: (String) -> Unit,
    onToggleKeyboard: () -> Unit,
    onDisconnect: () -> Unit,
    onLeftDown: () -> Unit = {},
    onLeftUp: () -> Unit = {},
    onZoom: (Boolean) -> Unit = {},
    onWinTab: () -> Unit = {},
    onWinD: () -> Unit = {},
    onAltTab: () -> Unit = {},
    onWinA: () -> Unit = {},
    onOpenPresenter: () -> Unit = {},
    onOpenGamepad: () -> Unit = {},
    onOpenMediaRemote: () -> Unit = {},
    onToggleAirMotion: () -> Unit = {},
    onJumpDisplay: () -> Unit = {},
    onSwitchTab: (Int) -> Unit = {},
    onSetAutoScrollSpeed: (Float) -> Unit = {},
    onStopAutoScroll: () -> Unit = {},
    onUpdateQuickKeys: (List<String>) -> Unit = {},
    onResetQuickKeys: () -> Unit = {},
    onOpenFullHelp: () -> Unit = {},
    onTriggerAction: (String) -> Unit = {},
    onOpenScreenDigitizer: () -> Unit = {},
    onOpenConnections: () -> Unit = {},
    onSwitchConnectionMode: (ConnectionMode) -> Unit = {},
    onOpenMirrorOnDisplay: (Int) -> Unit = {},
    onWakeDesktop: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { if (state.isKeyboardOpen) onToggleKeyboard() else onBackToHub() }
    val focusRequester = remember { FocusRequester() }
    val chroma = LocalKineticChroma.current
    var more by remember { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top Header + Optional Expandable Live Device Capsule
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.showTelemetryCapsule) {
                LiveDeviceCapsule(
                    hostName = state.activeHostName,
                    desktopOs = state.activeDesktopOs,
                    connectionMode = state.connectionMode,
                    isLiveConnected = state.isLiveConnected,
                    packetsSent = state.packetsSent,
                    telemetry = state.laptopTelemetry,
                    hostMac = state.activeHostMac,
                    onSwitchMode = onSwitchConnectionMode,
                    onOpenConnections = onOpenConnections,
                    onOpenMirrorOnDisplay = onOpenMirrorOnDisplay,
                    onWakeDesktop = onWakeDesktop,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenConnections() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(chroma.statusDot))
                        Text(
                            text = if (state.isLiveConnected) state.activeHostName else "Tap to connect",
                            color = WhitePrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.Router, null, tint = chroma.primaryAccent, modifier = Modifier.size(16.dp))
                    }
                }
            }

            HelpButton(
                "Mousepad",
                "Slide one finger to move, tap to click, double-tap and hold to drag, two-finger tap to right-click, two-finger slide for inertial scroll, pinch to zoom, and three-finger swipe for desktop tasks. Tap the top device capsule for live Battery/CPU/Monitor stats and instant Wi-Fi <-> Bluetooth switching."
            )

            Box {
                IconButton(onClick = { more = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoreVert, "More controls", tint = WhitePrimary)
                }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    DropdownMenuItem(text = { Text("Manage connections") }, onClick = { more = false; onOpenConnections() })
                    DropdownMenuItem(text = { Text("Presentation") }, onClick = { more = false; onOpenPresenter() })
                    DropdownMenuItem(text = { Text("Media remote") }, onClick = { more = false; onOpenMediaRemote() })
                    DropdownMenuItem(text = { Text("Gamepad") }, onClick = { more = false; onOpenGamepad() })
                    DropdownMenuItem(text = { Text("Switch display") }, onClick = { more = false; onJumpDisplay() })
                    DropdownMenuItem(text = { Text(if (state.isAirMotionActive) "Stop air mouse" else "Start air mouse") }, onClick = { more = false; onToggleAirMotion() })
                    DropdownMenuItem(text = { Text("Complete guide") }, onClick = { more = false; onOpenFullHelp() })
                }
            }
        }

        // Dynamic App-Aware Context Strip (Browser / Media / Slides / Editor)
        if (state.showContextStrip && state.isLiveConnected) {
            AppContextStrip(
                context = state.activeAppContext,
                onAction = onTriggerAction,
                onKeyPress = onKeyPress,
                onSwitchTab = onSwitchTab
            )
        }

        // Touchpad + Optional Dedicated Scroll Strip
        Row(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrackpadSurface(
                onPointerMove = onPointerMove,
                onTap = onLeftClick,
                onLongPress = onRightClick,
                onScroll = onScroll,
                onLeftDown = onLeftDown,
                onLeftUp = onLeftUp,
                onZoom = onZoom,
                onWinTab = onWinTab,
                onWinD = onWinD,
                onAltTab = onAltTab,
                onWinA = onWinA,
                theme = state.selectedTheme,
                customImagePath = state.customImagePath,
                dragLockActive = state.dragLockActive,
                inertialScrollEnabled = state.inertialScrollEnabled,
                onToggleDragLock = onToggleDragLock,
                hapticsEnabled = state.settings.hapticFeedback,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            if (state.layout == TouchpadLayout.SPLIT) {
                ScrollStrip(onScroll = onScroll, label = "Scroll")
            }
        }

        // Thumb-Zone Action Bar (Keyboard, Mirror Screen, Drag Lock, Middle Click)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TactilePillButton(
                label = if (state.isKeyboardOpen) "Hide Keys" else "Keyboard",
                icon = Icons.Default.Keyboard,
                highlighted = state.isKeyboardOpen,
                accent = chroma.primaryAccent,
                onClick = onToggleKeyboard,
                modifier = Modifier.weight(1f)
            )
            TactilePillButton(
                label = "Mirror",
                icon = Icons.Default.DesktopWindows,
                highlighted = false,
                accent = chroma.primaryAccent,
                onClick = onOpenScreenDigitizer,
                modifier = Modifier.weight(1f)
            )
            TactilePillButton(
                label = if (state.dragLockActive) "Drop" else "Drag",
                icon = Icons.Default.Lock,
                highlighted = state.dragLockActive,
                accent = CoralActive,
                onClick = onToggleDragLock,
                modifier = Modifier.weight(0.85f)
            )
        }

        // Primary Twin Mouse Clicks (Classic & Split Layouts)
        if (state.layout != TouchpadLayout.GESTURE) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onLeftClick() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Left Click", color = WhitePrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianElevated,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .width(66.dp)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onMiddleClick() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Mid", color = GraySecondary, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onRightClick() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Right Click", color = WhitePrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }

        RemoteKeyboardBar(
            isOpen = state.isKeyboardOpen,
            customKeyCodes = state.customQuickKeys,
            focusRequester = focusRequester,
            onSendText = onSendText,
            onKeyPress = onKeyPress,
            onUpdateQuickKeys = onUpdateQuickKeys,
            onResetQuickKeys = onResetQuickKeys,
            onClose = onToggleKeyboard
        )
    }
}

@Composable
private fun TactilePillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = if (highlighted) accent.copy(alpha = 0.16f) else ObsidianCard,
        border = BorderStroke(1.dp, if (highlighted) accent else ObsidianBorder),
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, null, tint = if (highlighted) accent else GraySecondary, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                color = if (highlighted) accent else WhitePrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
