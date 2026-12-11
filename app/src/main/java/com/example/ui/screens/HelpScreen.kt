package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.components.SectionCard
import com.example.ui.theme.GraySecondary

@Composable
fun HelpScreen(modifier: Modifier = Modifier) {
    val sections = listOf(
        "Connect & first-run setup" to "On first launch, pick Wi-Fi / Hotspot or Bluetooth, or install the Windows/macOS/Linux receiver right from the setup wizard. You can also connect anytime via Settings -> Manage devices, auto-discovery, or pasting an Instant Pair link (airglide://pair?...).",
        "Live Device Capsule & Wake-on-LAN" to "The top capsule on Mousepad and Files shows your active desktop, OS, transport (Wi-Fi Mint or Bluetooth Iris), and battery %. Tap it to expand CPU/RAM gauges, multi-monitor tiles, 1-tap Wi-Fi <-> Bluetooth switching, or Wake-on-LAN. You can toggle this capsule on/off in Settings.",
        "Mousepad, inertial scroll & context strip" to "Slide one finger to move, tap to click, double-tap & hold to drag, two-finger tap to right-click, and slide two fingers for smooth inertial scrolling. When enabled, the App-Aware Context Strip automatically shows Browser, Media, Slides, or Editor shortcuts for your active desktop window.",
        "Two-way files & clipboard" to "On Files, send any photo/document to desktop Downloads/AirGlide_Drop, or check Receive from desktop for files shared from the computer receiver. Clipboard works two-way (Send to laptop & Pull from laptop) over both Wi-Fi and Bluetooth.",
        "Screen mirroring & multi-monitor" to "Tap Mirror on Mousepad to stream any display over Wi-Fi or Bluetooth without cellular data. Switch monitors (M1/M2/All), toggle Drag mode, pinch to zoom up to 5x, scroll with two fingers at 1x, or tap the compact keyboard button.",
        "Tools, customizable gamepad & settings" to "Tools includes Presentation, Customizable Gamepad (Default, WASD FPS, Racing, Custom), Media remote, and custom Macros. Settings puts Connections right at the top and lets you configure HUD toggles, pointers, air mouse, failover, and Walk-Away Lock."
    )
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        sections.forEach { (title, detail) ->
            SectionCard(title, "Tap to read") { Text(detail, color = GraySecondary) }
        }
    }
}
