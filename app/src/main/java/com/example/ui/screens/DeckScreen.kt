package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.CustomMacroTile
import com.example.ui.dialogs.AddMacroDialog
import com.example.ui.theme.BorderDark
import com.example.ui.theme.CardDark
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DotGreenMild
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GrayMuted
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.TrueBlack
import com.example.ui.theme.WhitePrimary
import com.example.viewmodel.AirGlideUiState

@Composable
fun DeckScreen(
    state: AirGlideUiState,
    onTriggerAction: (String) -> Unit,
    onJumpDisplay: () -> Unit,
    onSwitchTab: (Int) -> Unit,
    onSetAutoScrollSpeed: (Float) -> Unit,
    onStopAutoScroll: () -> Unit,
    onOpenScreenDigitizer: () -> Unit = {},
    onSetSubTab: (String) -> Unit = {},
    onTriggerCustomMacro: (CustomMacroTile) -> Unit = {},
    onAddCustomMacro: (CustomMacroTile) -> Unit = {},
    onDeleteCustomMacro: (String) -> Unit = {},
    // Presenter & Gamepad callbacks
    onNextSlide: () -> Unit = {},
    onPrevSlide: () -> Unit = {},
    onStartSlideshow: () -> Unit = {},
    onEndSlideshow: () -> Unit = {},
    onBlankB: () -> Unit = {},
    onBlankW: () -> Unit = {},
    onToggleLaserPointer: (Boolean) -> Unit = {},
    onGamepadButton: (String) -> Unit = {},
    onSelectGamepadPreset: (String) -> Unit = {},
    onBindGamepadButton: (String, String) -> Unit = { _, _ -> },
    // Media callbacks
    onMediaPlayPause: () -> Unit = {},
    onMediaNext: () -> Unit = {},
    onMediaPrev: () -> Unit = {},
    onMediaMute: () -> Unit = {},
    onMediaVolumeUp: () -> Unit = {},
    onMediaVolumeDown: () -> Unit = {},
    onMediaRewind: () -> Unit = {},
    onMediaForward: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showAddMacroDialog by remember { mutableStateOf(false) }

    if (showAddMacroDialog) {
        AddMacroDialog(
            onDismiss = { showAddMacroDialog = false },
            onSaveTile = { tile -> onAddCustomMacro(tile) }
        )
    }

    // Switch between Sub-Tabs seamlessly
    when (state.deckActiveSubTab) {
        "PRESENT" -> {
            PresentationScreen(
                state = state,
                onBack = { onSetSubTab("DECK") },
                onNextSlide = onNextSlide,
                onPrevSlide = onPrevSlide,
                onStartSlideshow = onStartSlideshow,
                onEndSlideshow = onEndSlideshow,
                onBlankB = onBlankB,
                onBlankW = onBlankW,
                onToggleLaserPointer = onToggleLaserPointer
            )
            return
        }
        "GAMEPAD" -> {
            GamepadScreen(
                state = state,
                onBack = { onSetSubTab("DECK") },
                onButtonPress = onGamepadButton,
                onSelectPreset = onSelectGamepadPreset,
                onBindButton = onBindGamepadButton
            )
            return
        }
        "MEDIA" -> {
            MediaRemoteScreen(
                state = state,
                onBack = { onSetSubTab("DECK") },
                onPlayPause = onMediaPlayPause,
                onNext = onMediaNext,
                onPrev = onMediaPrev,
                onMute = onMediaMute,
                onVolumeUp = onMediaVolumeUp,
                onVolumeDown = onMediaVolumeDown,
                onRewind = onMediaRewind,
                onForward = onMediaForward,
                onLaunchSpotify = { onTriggerAction("SPOTIFY") }
            )
            return
        }
    }

    // Default: Stream Deck & Productivity Tools
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TrueBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        com.example.ui.components.PageHeading("Tools", "Choose Presentation, Gamepad or Media for dedicated controls. Expand a category for display controls, scrolling, shortcuts or your own macros.")        // --- Sub-Mode Selector Tabs ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DeckSubModePill("Shortcuts", state.deckActiveSubTab == "DECK", Modifier.weight(1f)) { onSetSubTab("DECK") }
            DeckSubModePill("Present", state.deckActiveSubTab == "PRESENT", Modifier.weight(1.1f)) { onSetSubTab("PRESENT") }
            DeckSubModePill("Gamepad", state.deckActiveSubTab == "GAMEPAD", Modifier.weight(1f)) { onSetSubTab("GAMEPAD") }
            DeckSubModePill("Media", state.deckActiveSubTab == "MEDIA", Modifier.weight(1f)) { onSetSubTab("MEDIA") }
        }

        com.example.ui.components.SectionCard("Displays & mirroring", "Screen access and display selection") {
        // ==============================================================
        // 1. MULTI-MONITOR DISPLAY JUMP & SCREEN MIRRORING
        // ==============================================================
        DisplayControlCard(
            title = "Multi-Monitor Snap",
            subtitle = "Snap cursor instantly across displays",
            actionLabel = "Snap ➔",
            iconTintBg = Color(0xFF0284C7).copy(alpha = 0.2f),
            leadingContent = {
                Icon(
                    imageVector = Icons.Default.DesktopWindows,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(20.dp)
                )
            },
            onClick = onJumpDisplay
        )

        DisplayControlCard(
            title = "Screen Mirror & Digitizer",
            subtitle = "Full-screen landscape mirror & coordinate map",
            actionLabel = "Open ➔",
            iconTintBg = Color(0xFF38BDF8).copy(alpha = 0.2f),
            leadingContent = { Text("🎯", fontSize = 18.sp) },
            onClick = onOpenScreenDigitizer
        )

        }
        com.example.ui.components.SectionCard("Browser & scrolling", "Tabs and automatic scrolling") {
        // ==============================================================
        // 2. BROWSER TAB ROTARY WHEEL
        // ==============================================================
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Tab, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "BROWSER TAB ROTARY WHEEL",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = GrayMuted,
                        letterSpacing = 1.sp
                    )
                }

                var dialOffset by remember { mutableFloatStateOf(0f) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ElevatedSurface)
                        .border(BorderStroke(1.dp, Color(0xFF1E293B)), RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectDragGestures { _, dragAmount ->
                                dialOffset += dragAmount.x
                                if (dialOffset > 40f) {
                                    onSwitchTab(1)
                                    dialOffset = 0f
                                } else if (dialOffset < -40f) {
                                    onSwitchTab(-1)
                                    dialOffset = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text("◀ Previous", fontSize = 12.sp, color = GraySecondary)
                        Spacer(modifier = Modifier.width(16.dp))
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Brush.radialGradient(listOf(Color(0xFF0284C7), Color(0xFF0F172A)))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Tab, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("Next ▶", fontSize = 12.sp, color = GraySecondary)
                    }
                }
            }
        }

        // ==============================================================
        // 3. AUTO-SCROLLER / TELEPROMPTER
        // ==============================================================
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TELEPROMPTER AUTO-SCROLLER",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = GrayMuted,
                            letterSpacing = 1.sp
                        )
                    }

                    if (state.isAutoScrolling) {
                        Text(
                            text = "● RUNNING",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = DotGreenMild
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AutoScrollSpeedButton(
                        label = "Slow (1x)",
                        isSelected = state.isAutoScrolling && state.autoScrollSpeed == 1.0f,
                        modifier = Modifier.weight(1f),
                        onClick = { onSetAutoScrollSpeed(1.0f) }
                    )
                    AutoScrollSpeedButton(
                        label = "Med (2x)",
                        isSelected = state.isAutoScrolling && state.autoScrollSpeed == 2.5f,
                        modifier = Modifier.weight(1f),
                        onClick = { onSetAutoScrollSpeed(2.5f) }
                    )
                    AutoScrollSpeedButton(
                        label = "Fast (3x)",
                        isSelected = state.isAutoScrolling && state.autoScrollSpeed == 5.0f,
                        modifier = Modifier.weight(1f),
                        onClick = { onSetAutoScrollSpeed(5.0f) }
                    )

                    Button(
                        onClick = onStopAutoScroll,
                        enabled = state.isAutoScrolling,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFEF4444),
                            contentColor = Color.White,
                            disabledContainerColor = DarkSurface,
                            disabledContentColor = GrayMuted
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (state.isAutoScrolling) Color(0xFFF87171) else BorderDark
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .width(46.dp)
                            .height(42.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        }
        com.example.ui.components.SectionCard("Custom shortcuts", "Create and run your macros") {
        // ==============================================================
        // 4. USER CUSTOM MACRO TILES
        // ==============================================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Icon(Icons.Default.Bolt, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("CUSTOM MACROS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GrayMuted, letterSpacing = 1.sp)
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF0284C7),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showAddMacroDialog = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Tile", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                }
            }
        }

        // Grid of Custom Macro Tiles
        val customTiles = state.customMacroTiles
        if (customTiles.isNotEmpty()) {
            for (chunk in customTiles.chunked(3)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    chunk.forEach { tile ->
                        CustomDeckButton(
                            tile = tile,
                            modifier = Modifier.weight(1f),
                            onClick = { onTriggerCustomMacro(tile) }
                        )
                    }
                    if (chunk.size < 3) {
                        for (i in 0 until (3 - chunk.size)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        }
        com.example.ui.components.SectionCard("Apps & system", "Launch apps and control windows") {
        // ==============================================================
        // 5. STANDARD STREAM DECK GRID
        // ==============================================================
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Dashboard, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("STANDARD SHORTCUTS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GrayMuted, letterSpacing = 1.sp)
        }

        // Category A: Quick Apps
        DeckSectionHeader("🚀 FAST APP LAUNCHERS")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeckActionButton("Browser", Icons.Default.Language, Color(0xFF38BDF8), Modifier.weight(1f)) { onTriggerAction("BROWSER") }
            DeckActionButton("VS Code", Icons.Default.Code, Color(0xFF60A5FA), Modifier.weight(1f)) { onTriggerAction("VSCODE") }
            DeckActionButton("Spotify", Icons.Default.MusicNote, Color(0xFF10B981), Modifier.weight(1f)) { onTriggerAction("SPOTIFY") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeckActionButton("Terminal", Icons.Default.Terminal, Color(0xFFFBBF24), Modifier.weight(1f)) { onTriggerAction("TERMINAL") }
            DeckActionButton("Explorer", Icons.Default.Folder, Color(0xFFF59E0B), Modifier.weight(1f)) { onTriggerAction("EXPLORER") }
            DeckActionButton("Task Mgr", Icons.Default.Speed, Color(0xFFEC4899), Modifier.weight(1f)) { onTriggerAction("TASKMGR") }
        }

        // Screen Magnifier & Zoom Controller (Zoom In, Zoom Out, Reset)
        Spacer(modifier = Modifier.height(4.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ScreenShare, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SCREEN MAGNIFIER (ZOOM IN & OUT)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = GrayMuted,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Text(
                    text = "Zoom in/out entire Windows screen or reset back to 100%",
                    fontSize = 11.5.sp,
                    color = GraySecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Zoom Out Button
                    Button(
                        onClick = { onTriggerAction("MAGNIFIER_OUT") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElevatedSurface,
                            contentColor = Color(0xFF38BDF8)
                        ),
                        border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text(
                            text = "🔍 Zoom -",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF38BDF8),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Zoom In Button
                    Button(
                        onClick = { onTriggerAction("MAGNIFIER_IN") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF0284C7),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text(
                            text = "🔍 Zoom +",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Reset / Exit Magnifier Button
                    Button(
                        onClick = { onTriggerAction("MAGNIFIER_CLOSE") },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF334155),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text(
                            text = "✕ Reset",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Category B: System & Window Controls
        Spacer(modifier = Modifier.height(4.dp))
        DeckSectionHeader("⚡ WINDOWS POWER & PRODUCTIVITY")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeckActionButton("Lock PC", Icons.Default.Lock, Color(0xFFEF4444), Modifier.weight(1f)) { onTriggerAction("LOCK") }
            DeckActionButton("Desktop", Icons.Default.DesktopWindows, Color(0xFF38BDF8), Modifier.weight(1f)) { onTriggerAction("DESKTOP") }
            DeckActionButton("Snip Tool", Icons.Default.Crop, Color(0xFFA78BFA), Modifier.weight(1f)) { onTriggerAction("SCREENSHOT") }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeckActionButton("Close App", Icons.Default.Close, Color(0xFFF87171), Modifier.weight(1f)) { onTriggerAction("CLOSE_APP") }
            DeckActionButton("Format Code", Icons.Default.FormatPaint, Color(0xFF60A5FA), Modifier.weight(1f)) { onTriggerAction("FORMAT_CODE") }
            DeckActionButton("Action Center", Icons.Default.Dashboard, Color(0xFF818CF8), Modifier.weight(1f)) { onTriggerAction("WIN_A") }
        }

        Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/** Shared action card used in Displays & mirroring so text never squeezes the trailing button. */
@Composable
private fun DisplayControlCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    iconTintBg: Color,
    leadingContent: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardDark,
        border = BorderStroke(1.dp, BorderDark),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(iconTintBg),
                    contentAlignment = Alignment.Center
                ) {
                    leadingContent()
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = WhitePrimary
                    )
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = GraySecondary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0284C7),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onClick() }
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/** Fixed-size speed button for the auto-scroller with high-contrast white text and stable shape. */
@Composable
private fun AutoScrollSpeedButton(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isSelected) Color(0xFF0284C7) else DarkSurface,
            contentColor = Color.White
        ),
        border = BorderStroke(1.dp, if (isSelected) Color(0xFF38BDF8) else BorderDark),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        modifier = modifier.height(42.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeckSubModePill(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) Color(0xFF0284C7) else CardDark,
        border = BorderStroke(1.dp, if (isSelected) Color(0xFF38BDF8) else BorderDark),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                color = if (isSelected) Color.White else GraySecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CustomDeckButton(
    tile: CustomMacroTile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val accent = Color(tile.colorHex)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = modifier
            .heightIn(min = 82.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.Bolt, null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = tile.title,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = WhitePrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (tile.subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tile.subtitle,
                    fontSize = 9.sp,
                    color = GraySecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DeckSectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = GrayMuted,
        letterSpacing = 0.5.sp,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
}

@Composable
private fun DeckActionButton(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, BorderDark),
        modifier = modifier
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = WhitePrimary,
                textAlign = TextAlign.Center,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
