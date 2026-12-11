package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppContextCategory
import com.example.ui.theme.LocalKineticChroma
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.WhitePrimary

/**
 * Dynamically surfaces context-sensitive shortcuts when the user focuses
 * a Browser, Media player, Presentation, or Code/Docs window on the desktop.
 */
@Composable
fun AppContextStrip(
    context: AppContextCategory,
    onAction: (String) -> Unit,
    onKeyPress: (String) -> Unit,
    onSwitchTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (context == AppContextCategory.GENERAL) return
    val chroma = LocalKineticChroma.current

    val chips: List<Pair<String, () -> Unit>> = when (context) {
        AppContextCategory.BROWSER -> listOf(
            "Prev Tab" to { onSwitchTab(-1) },
            "Next Tab" to { onSwitchTab(1) },
            "Refresh" to { onKeyPress("F5") },
            "Close Tab" to { onAction("HOTKEY:CTRL+W") }
        )
        AppContextCategory.MEDIA -> listOf(
            "Play / Pause" to { onAction("MEDIA_PLAY_PAUSE") },
            "Rewind" to { onAction("MEDIA_REWIND") },
            "Forward" to { onAction("MEDIA_FORWARD") },
            "Mute" to { onAction("VOLUME_MUTE") }
        )
        AppContextCategory.SLIDES -> listOf(
            "Prev Slide" to { onAction("SLIDE_PREV") },
            "Next Slide" to { onAction("SLIDE_NEXT") },
            "Start" to { onAction("SLIDE_START") },
            "Blackout" to { onAction("SLIDE_BLANK_B") }
        )
        AppContextCategory.EDITOR -> listOf(
            "Undo" to { onAction("HOTKEY:CTRL+Z") },
            "Redo" to { onAction("HOTKEY:CTRL+Y") },
            "Save" to { onAction("HOTKEY:CTRL+S") },
            "Find" to { onAction("HOTKEY:CTRL+F") }
        )
        AppContextCategory.GENERAL -> emptyList()
    }

    if (chips.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = chroma.badgeBg,
            border = BorderStroke(1.dp, chroma.primaryAccent.copy(alpha = 0.45f))
        ) {
            Text(
                text = context.label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = chroma.primaryAccent,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
            )
        }

        chips.forEach { (label, handler) ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { handler() }
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = WhitePrimary,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}
