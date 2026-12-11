package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.example.model.ConnectionMode
import com.example.model.MousePadTheme

@Immutable
data class KineticChroma(
    val primaryAccent: Color = MintWiFi,
    val secondaryAccent: Color = SkyWiFi,
    val badgeBg: Color = Color(0xFF0F2924),
    val statusDot: Color = MintWiFi
)

val LocalKineticChroma = compositionLocalOf { KineticChroma() }

private fun targetChroma(
    mode: ConnectionMode,
    isLive: Boolean,
    isDragOrMirror: Boolean,
    padTheme: MousePadTheme
): KineticChroma {
    if (isDragOrMirror) {
        return KineticChroma(
            primaryAccent = CoralActive,
            secondaryAccent = AmberWarn,
            badgeBg = Color(0xFF2B131D),
            statusDot = CoralActive
        )
    }
    if (mode == ConnectionMode.BLUETOOTH) {
        return KineticChroma(
            primaryAccent = CobaltBluetooth,
            secondaryAccent = IrisBluetooth,
            badgeBg = Color(0xFF131B33),
            statusDot = if (isLive) CobaltBluetooth else AmberWarn
        )
    }
    val themeTint = when (padTheme) {
        MousePadTheme.CYBER_NEON -> Color(0xFF22D3EE)
        MousePadTheme.SUNSET_AURA, MousePadTheme.RETRO_SYNTHWAVE, MousePadTheme.TOKYO_MIDNIGHT -> Color(0xFFF472B6)
        MousePadTheme.AURORA_BOREALIS -> Color(0xFF34D399)
        else -> MintWiFi
    }
    return KineticChroma(
        primaryAccent = if (isLive) themeTint else SkyWiFi,
        secondaryAccent = SkyWiFi,
        badgeBg = Color(0xFF0F2422),
        statusDot = if (isLive) MintWiFi else AmberWarn
    )
}

@Composable
fun AirGlideTheme(
    darkTheme: Boolean = true,
    connectionMode: ConnectionMode = ConnectionMode.WIFI_UDP,
    isLiveConnected: Boolean = false,
    isActionActive: Boolean = false,
    selectedTheme: MousePadTheme = MousePadTheme.STEALTH,
    content: @Composable () -> Unit,
) {
    val target = targetChroma(connectionMode, isLiveConnected, isActionActive, selectedTheme)
    val animPrimary by animateColorAsState(target.primaryAccent, tween(350), label = "chromaPrimary")
    val animSecondary by animateColorAsState(target.secondaryAccent, tween(350), label = "chromaSecondary")
    val animBadge by animateColorAsState(target.badgeBg, tween(350), label = "chromaBadge")
    val animDot by animateColorAsState(target.statusDot, tween(350), label = "chromaDot")

    val chroma = KineticChroma(animPrimary, animSecondary, animBadge, animDot)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = animPrimary,
            onPrimary = ObsidianBg,
            primaryContainer = ObsidianElevated,
            onPrimaryContainer = WhitePrimary,
            secondary = animSecondary,
            onSecondary = ObsidianBg,
            secondaryContainer = ObsidianCard,
            onSecondaryContainer = WhitePrimary,
            tertiary = CoralActive,
            onTertiary = ObsidianBg,
            background = ObsidianBg,
            onBackground = WhitePrimary,
            surface = ObsidianSurface,
            onSurface = WhitePrimary,
            surfaceVariant = ObsidianCard,
            onSurfaceVariant = GraySecondary,
            outline = ObsidianBorder,
            outlineVariant = ObsidianBorderStrong,
            error = CoralActive,
            onError = ObsidianBg
        )
    } else {
        lightColorScheme(
            primary = LightTextPrimary,
            onPrimary = WhitePrimary,
            background = LightBg,
            onBackground = LightTextPrimary,
            surface = LightSurf,
            onSurface = LightTextPrimary,
            outline = LightBorderColor,
            error = CoralActive,
            onError = WhitePrimary
        )
    }

    CompositionLocalProvider(LocalKineticChroma provides chroma) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
