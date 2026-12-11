package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppScreen
import com.example.model.TouchpadLayout
import com.example.ui.theme.BorderDark
import com.example.ui.theme.CardDark
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DotGreenMild
import com.example.ui.theme.DotRedMild
import com.example.ui.theme.GrayMuted
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.TrueBlack
import com.example.ui.theme.WhitePrimary

@Composable
fun AirGlideTopBar(
    currentScreen: AppScreen,
    layout: TouchpadLayout,
    targetIp: String,
    targetPort: Int,
    localIp: String,
    packetsSent: Long,
    isKeyboardOpen: Boolean,
    isNetworkConnected: Boolean,
    onNavigateBackToHub: () -> Unit,
    onOpenConnectivity: () -> Unit,
    onLayoutChange: (TouchpadLayout) -> Unit,
    onToggleKeyboard: () -> Unit,
    onOpenScriptModal: () -> Unit,
    onOpenSecurityModal: () -> Unit,
    modifier: Modifier = Modifier
) {
    var layoutMenuExpanded by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = DarkSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderDark),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Back button (if inside Trackpad/Host) or Logo Title
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentScreen != AppScreen.HUB_SETTINGS) {
                        IconButton(
                            onClick = onNavigateBackToHub,
                            modifier = Modifier.size(34.dp).testTag("topbar_back_to_hub")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Settings Hub",
                                tint = WhitePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                    } else {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isNetworkConnected) DotGreenMild else DotRedMild)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    Text(
                        text = "AirGlide",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = WhitePrimary
                    )
                }

                // Action Buttons: compact row with overflow dropdown menu to prevent any screen overlap
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (currentScreen == AppScreen.TRACKPAD) {
                        // Layout Switcher Dropdown
                        Box {
                            IconButton(
                                onClick = { layoutMenuExpanded = true },
                                modifier = Modifier.size(34.dp).testTag("layout_selector_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ViewAgenda,
                                    contentDescription = "Switch Layout",
                                    tint = WhitePrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = layoutMenuExpanded,
                                onDismissRequest = { layoutMenuExpanded = false },
                                modifier = Modifier.background(DarkSurface)
                            ) {
                                TouchpadLayout.values().forEach { item ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(
                                                    text = item.label,
                                                    fontWeight = if (item == layout) FontWeight.Bold else FontWeight.Normal,
                                                    color = WhitePrimary
                                                )
                                                Text(
                                                    text = item.description,
                                                    fontSize = 11.sp,
                                                    color = GraySecondary
                                                )
                                            }
                                        },
                                        onClick = {
                                            onLayoutChange(item)
                                            layoutMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Remote Keyboard Toggle
                        IconButton(
                            onClick = onToggleKeyboard,
                            modifier = Modifier.size(34.dp).testTag("keyboard_toggle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Keyboard,
                                contentDescription = "Toggle Keyboard",
                                tint = if (isKeyboardOpen) Color(0xFF38BDF8) else GraySecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Connectivity Shortcut Button
                    IconButton(
                        onClick = onOpenConnectivity,
                        modifier = Modifier.size(34.dp).testTag("topbar_connectivity_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Wifi,
                            contentDescription = "Device Connectivity",
                            tint = if (isNetworkConnected) DotGreenMild else GrayMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // More Options Dropdown Menu Button (Groups Laptop Script, Security, Settings)
                    Box {
                        IconButton(
                            onClick = { moreMenuExpanded = true },
                            modifier = Modifier.size(34.dp).testTag("topbar_more_options_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More Options",
                                tint = WhitePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = moreMenuExpanded,
                            onDismissRequest = { moreMenuExpanded = false },
                            modifier = Modifier.background(Color(0xFF161A24))
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Code, contentDescription = null, tint = GraySecondary) },
                                text = { Text("Laptop Receiver Script", color = WhitePrimary, fontSize = 13.sp) },
                                onClick = {
                                    moreMenuExpanded = false
                                    onOpenScriptModal()
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Default.Security, contentDescription = null, tint = GraySecondary) },
                                text = { Text("Security & Permissions", color = WhitePrimary, fontSize = 13.sp) },
                                onClick = {
                                    moreMenuExpanded = false
                                    onOpenSecurityModal()
                                }
                            )
                        }
                    }
                }
            }

            // Subtitle status row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isNetworkConnected) "Target: $targetIp:$targetPort (Local: $localIp)" else "Local Wi-Fi / Hotspot needed",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = GraySecondary
                )
                Text(
                    text = "Packets: $packetsSent",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = WhitePrimary
                )
            }
        }
    }
}
