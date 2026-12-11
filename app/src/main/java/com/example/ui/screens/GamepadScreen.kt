package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GamepadPresets
import com.example.ui.theme.BorderDark
import com.example.ui.theme.CardDark
import com.example.ui.theme.DotGreenMild
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.TrueBlack
import com.example.ui.theme.WhitePrimary
import com.example.viewmodel.AirGlideUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GamepadScreen(
    state: AirGlideUiState,
    onBack: () -> Unit,
    onButtonPress: (String) -> Unit,
    onSelectPreset: (String) -> Unit = {},
    onBindButton: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isBindingMode by remember { mutableStateOf(false) }
    var editingButtonId by remember { mutableStateOf<String?>(null) }

    fun keyLabel(btnId: String): String = state.gamepadKeyMap[btnId] ?: (GamepadPresets.DEFAULT_MAP[btnId] ?: btnId)

    fun handlePadTap(btnId: String) {
        if (isBindingMode) editingButtonId = btnId else onButtonPress("GP_$btnId")
    }

    editingButtonId?.let { targetBtn ->
        AlertDialog(
            onDismissRequest = { editingButtonId = null },
            containerColor = CardDark,
            title = { Text("Bind $targetBtn button", color = WhitePrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GamepadPresets.AVAILABLE_KEY_BINDINGS.forEach { keyOption ->
                        val selected = keyLabel(targetBtn).equals(keyOption, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) Color(0xFF0284C7) else ElevatedSurface,
                            border = BorderStroke(1.dp, if (selected) Color(0xFF38BDF8) else BorderDark),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onBindButton(targetBtn, keyOption)
                                    editingButtonId = null
                                }
                        ) {
                            Text(keyOption, color = WhitePrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingButtonId = null }) { Text("Done") }
            }
        )
    }

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            activity?.requestedOrientation = prevOrientation
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TrueBlack)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // --- Top Bar ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardDark)
                    .border(BorderStroke(1.dp, BorderDark), RoundedCornerShape(10.dp))
                    .clickable { onBack() }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = WhitePrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Back", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = WhitePrimary)
            }

            GamepadPresets.PRESETS.keys.forEach { preset ->
                val active = state.activeGamepadPreset == preset
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) Color(0xFF0284C7) else CardDark,
                    border = BorderStroke(1.dp, if (active) Color(0xFF38BDF8) else BorderDark),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onSelectPreset(preset) }
                ) {
                    Text(preset, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = WhitePrimary, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isBindingMode) Color(0xFFF59E0B).copy(alpha = 0.25f) else CardDark,
                border = BorderStroke(1.dp, if (isBindingMode) Color(0xFFF59E0B) else BorderDark),
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { isBindingMode = !isBindingMode }
            ) {
                Text(
                    text = if (isBindingMode) "Editing Keys ✓" else "Edit Keys",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isBindingMode) Color(0xFFFBBF24) else GraySecondary,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }

            Spacer(Modifier.weight(1f))

            com.example.ui.components.HelpButton("Gamepad", "Pick a preset (Default, WASD FPS, Racing) or tap Edit Keys to customize any button binding for Windows, Linux, or macOS.")
            val telem = state.laptopTelemetry
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardDark,
                border = BorderStroke(1.dp, BorderDark)
            ) {
                Text(
                    text = if (telem != null) "🔋 ${telem.batteryPct}%" else "🎮 Active",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = DotGreenMild,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // --- Shoulder Bumpers (LB & RB) ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GamepadTriggerButton(
                label = "LB",
                subtitle = keyLabel("LB"),
                color = Color(0xFF0284C7),
                onClick = { handlePadTap("LB") },
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(16.dp))
            GamepadTriggerButton(
                label = "RB",
                subtitle = keyLabel("RB"),
                color = Color(0xFF0284C7),
                onClick = { handlePadTap("RB") },
                modifier = Modifier.weight(1f)
            )
        }

        // --- Main Controls: D-Pad on Left, Center Options, Action Buttons on Right ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // --- Left: D-Pad ---
            Box(
                modifier = Modifier.size(190.dp),
                contentAlignment = Alignment.Center
            ) {
                // Up
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .size(60.dp)
                        .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                        .background(Color(0xFF1E293B))
                        .border(BorderStroke(1.5.dp, Color(0xFF334155)), RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                        .clickable { handlePadTap("UP") },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("▲", fontSize = 18.sp, color = Color(0xFF38BDF8))
                        Text(keyLabel("UP"), fontSize = 8.5.sp, color = GraySecondary)
                    }
                }

                // Down
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .size(60.dp)
                        .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                        .background(Color(0xFF1E293B))
                        .border(BorderStroke(1.5.dp, Color(0xFF334155)), RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                        .clickable { handlePadTap("DOWN") },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(keyLabel("DOWN"), fontSize = 8.5.sp, color = GraySecondary)
                        Text("▼", fontSize = 18.sp, color = Color(0xFF38BDF8))
                    }
                }

                // Left
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(60.dp)
                        .clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
                        .background(Color(0xFF1E293B))
                        .border(BorderStroke(1.5.dp, Color(0xFF334155)), RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
                        .clickable { handlePadTap("LEFT") },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("◀", fontSize = 18.sp, color = Color(0xFF38BDF8))
                        Text(keyLabel("LEFT"), fontSize = 8.5.sp, color = GraySecondary)
                    }
                }

                // Right
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(60.dp)
                        .clip(RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                        .background(Color(0xFF1E293B))
                        .border(BorderStroke(1.5.dp, Color(0xFF334155)), RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp))
                        .clickable { handlePadTap("RIGHT") },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("▶", fontSize = 18.sp, color = Color(0xFF38BDF8))
                        Text(keyLabel("RIGHT"), fontSize = 8.5.sp, color = GraySecondary)
                    }
                }

                // Center pivot
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0F172A))
                )
            }

            // --- Center: SELECT & START ---
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF1E293B),
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { handlePadTap("SELECT") }
                ) {
                    Text(
                        text = "SELECT (${keyLabel("SELECT")})",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = GraySecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF1E293B),
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { handlePadTap("START") }
                ) {
                    Text(
                        text = "START (${keyLabel("START")})",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = WhitePrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // --- Right: Action Diamond (A, B, X, Y) ---
            Box(
                modifier = Modifier.size(190.dp),
                contentAlignment = Alignment.Center
            ) {
                GamepadActionButton(
                    label = "Y",
                    keyTag = keyLabel("Y"),
                    color = Color(0xFFF59E0B),
                    onClick = { handlePadTap("Y") },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                GamepadActionButton(
                    label = "A",
                    keyTag = keyLabel("A"),
                    color = Color(0xFF10B981),
                    onClick = { handlePadTap("A") },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
                GamepadActionButton(
                    label = "X",
                    keyTag = keyLabel("X"),
                    color = Color(0xFF3B82F6),
                    onClick = { handlePadTap("X") },
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                GamepadActionButton(
                    label = "B",
                    keyTag = keyLabel("B"),
                    color = Color(0xFFEF4444),
                    onClick = { handlePadTap("B") },
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }

        // --- Bottom Hint ---
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isBindingMode) "Tap any button to rebind its desktop key" else "Preset: ${state.activeGamepadPreset} • Tap Edit Keys to customize any button",
                fontSize = 11.sp,
                color = GraySecondary
            )
        }
    }
}

@Composable
private fun GamepadTriggerButton(
    label: String,
    subtitle: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.verticalGradient(
                    listOf(color.copy(alpha = 0.35f), Color(0xFF0F172A))
                )
            )
            .border(BorderStroke(1.5.dp, color.copy(alpha = 0.8f)), RoundedCornerShape(12.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = WhitePrimary)
            Text(subtitle, fontSize = 10.sp, color = GraySecondary)
        }
    }
}

@Composable
private fun GamepadActionButton(
    label: String,
    keyTag: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(58.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(color.copy(alpha = 0.85f), color.copy(alpha = 0.3f), Color(0xFF0F172A))
                )
            )
            .border(BorderStroke(2.dp, color), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Text(
                text = keyTag,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
    }
}
