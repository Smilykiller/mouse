package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ConnectionMode
import com.example.model.DesktopOs
import com.example.model.LaptopTelemetry
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.GrayMuted
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.LocalKineticChroma
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.WhitePrimary

/**
 * Expandable Dynamic Device Capsule showcasing live desktop telemetry (Battery, CPU, RAM),
 * multi-monitor topology, and 1-tap Wi-Fi / Bluetooth transport switching.
 */
@Composable
fun LiveDeviceCapsule(
    hostName: String,
    desktopOs: DesktopOs,
    connectionMode: ConnectionMode,
    isLiveConnected: Boolean,
    packetsSent: Long,
    telemetry: LaptopTelemetry?,
    hostMac: String,
    onSwitchMode: (ConnectionMode) -> Unit,
    onOpenConnections: () -> Unit,
    onOpenMirrorOnDisplay: (Int) -> Unit,
    onWakeDesktop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chroma = LocalKineticChroma.current
    var expanded by rememberSaveable { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, if (isLiveConnected) chroma.primaryAccent.copy(alpha = 0.35f) else ObsidianBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            // Compact Collapsed Capsule Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (isLiveConnected) chroma.primaryAccent else AmberWarn)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (isLiveConnected) hostName else "Not connected · $hostName",
                            color = WhitePrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (desktopOs != DesktopOs.UNKNOWN) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ObsidianElevated
                            ) {
                                Text(
                                    text = desktopOs.code,
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = GraySecondary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Transport Badge
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = chroma.badgeBg,
                    border = BorderStroke(1.dp, chroma.primaryAccent.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onOpenConnections() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (connectionMode == ConnectionMode.BLUETOOTH) Icons.Default.Bluetooth else Icons.Default.Wifi,
                            contentDescription = null,
                            tint = chroma.primaryAccent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (connectionMode == ConnectionMode.BLUETOOTH) "BT" else "Wi-Fi",
                            color = chroma.primaryAccent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Battery micro readout if available
                if (telemetry != null && isLiveConnected) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (telemetry.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                            contentDescription = null,
                            tint = GraySecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${telemetry.batteryPct}%",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = GraySecondary
                        )
                    }
                }

                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse telemetry" else "Expand telemetry",
                    tint = GrayMuted,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Expanded Telemetry & Quick Controls
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1-Tap Wi-Fi / Bluetooth Transport Pill Switcher + Packet Throughput
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TransportSwitchChip(
                            label = "Wi-Fi",
                            selected = connectionMode == ConnectionMode.WIFI_UDP,
                            accent = chroma.primaryAccent,
                            onClick = { onSwitchMode(ConnectionMode.WIFI_UDP) },
                            modifier = Modifier.weight(1f)
                        )
                        TransportSwitchChip(
                            label = "Bluetooth",
                            selected = connectionMode == ConnectionMode.BLUETOOTH,
                            accent = chroma.primaryAccent,
                            onClick = { onSwitchMode(ConnectionMode.BLUETOOTH) },
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianElevated,
                            modifier = Modifier.clickable { onOpenConnections() }
                        ) {
                            Text(
                                text = "Manage · $packetsSent pkts",
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = GraySecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    // Live Desktop System Gauges
                    if (telemetry != null && isLiveConnected) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryGaugeTile("Battery", telemetry.batteryPct, if (telemetry.isCharging) "Charging" else "On battery", chroma.primaryAccent, Modifier.weight(1f))
                            TelemetryGaugeTile("CPU", telemetry.cpuPct, "Load", chroma.secondaryAccent, Modifier.weight(1f))
                            TelemetryGaugeTile("RAM", telemetry.ramPct, "Memory", WhitePrimary, Modifier.weight(1f))
                        }

                        // Visual Multi-Monitor Topology Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val count = telemetry.displayCount.coerceIn(1, 4)
                            for (disp in 1..count) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = ObsidianElevated,
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOpenMirrorOnDisplay(disp) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Default.DesktopWindows, null, tint = chroma.primaryAccent, modifier = Modifier.size(14.dp))
                                        Column {
                                            Text("Display $disp", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = WhitePrimary)
                                            if (disp == 1) {
                                                Text("${telemetry.screenWidth}×${telemetry.screenHeight}", fontSize = 9.5.sp, fontFamily = FontFamily.Monospace, color = GrayMuted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if (hostMac.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianElevated,
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onWakeDesktop() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.PowerSettingsNew, null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                                Text("Desktop offline? Tap to send Wake-on-LAN", fontSize = 11.5.sp, color = WhitePrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransportSwitchChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else ObsidianElevated,
        border = BorderStroke(1.dp, if (selected) accent else ObsidianBorder),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Box(modifier = Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else GraySecondary
            )
        }
    }
}

@Composable
private fun TelemetryGaugeTile(
    label: String,
    percent: Int,
    subtitle: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ObsidianElevated,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, fontSize = 10.sp, color = GraySecondary)
                Text("${percent.coerceIn(0, 100)}%", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = WhitePrimary)
            }
            LinearProgressIndicator(
                progress = { (percent.coerceIn(0, 100) / 100f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = tint,
                trackColor = Color.White.copy(alpha = 0.08f)
            )
            Text(subtitle, fontSize = 9.sp, color = GrayMuted, maxLines = 1)
        }
    }
}
