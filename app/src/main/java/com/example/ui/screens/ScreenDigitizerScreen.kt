package com.example.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.repeatOnLifecycle
import com.example.model.ConnectionMode
import com.example.network.NetworkUtils
import com.example.ui.theme.BorderDark
import com.example.ui.theme.CardDark
import com.example.ui.theme.GraySecondary
import com.example.ui.theme.TrueBlack
import com.example.ui.theme.WhitePrimary
import com.example.viewmodel.AirGlideUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Composable
fun ScreenDigitizerScreen(
    state: AirGlideUiState,
    onBack: () -> Unit,
    onAbsoluteMove: (Float, Float, Int) -> Unit,
    onAbsoluteClick: (Float, Float, String, Int) -> Unit,
    onMirrorScroll: (Float) -> Unit = {},
    onLeftDown: () -> Unit = {},
    onLeftUp: () -> Unit = {},
    onSafetyClear: () -> Unit,
    onToggleLiveMirror: () -> Unit,
    onSelectDisplay: (Int) -> Unit = {},
    onKeyPress: (String) -> Unit = {},
    onSendText: (String) -> Unit = {},
    onUpdateQuickKeys: (List<String>) -> Unit = {},
    onResetQuickKeys: () -> Unit = {},
    bluetoothMirrorFrames: StateFlow<Pair<Long, ByteArray>?>? = null,
    onRequestBluetoothMirrorFrame: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current

    var touchPosNorm by remember { mutableStateOf<Offset?>(null) }
    var mirroredBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var isStreamStalled by remember { mutableStateOf(false) }
    var mirrorError by remember { mutableStateOf<String?>(null) }
    var isKeyboardOpen by remember { mutableStateOf(false) }
    var isDragMode by remember { mutableStateOf(false) }
    val keyboardFocusRequester = remember { FocusRequester() }
    val selectedDisplay = state.selectedMirrorDisplay
    val displayCount = state.connectedDisplaysCount.coerceAtLeast(1)

    // 1. Force Landscape Orientation, Immersive Full-Display Mode & FLAG_SECURE Protection
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val window = activity?.window

        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        try {
            window?.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Exception) { }

        onDispose {
            mirroredBitmap = null
            try {
                if (window != null) {
                    WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            } catch (_: Exception) { }
            activity?.requestedOrientation = prevOrientation
            onSafetyClear()
        }
    }

    BackHandler {
        if (isKeyboardOpen) {
            isKeyboardOpen = false
        } else {
            onSafetyClear()
            onBack()
        }
    }

    val hostW = state.laptopTelemetry?.screenWidth?.takeIf { it > 0 } ?: 1920
    val hostH = state.laptopTelemetry?.screenHeight?.takeIf { it > 0 } ?: 1080

    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val displayAspectRatio = mirroredBitmap?.let { it.width.toFloat() / it.height }
        ?: (hostW.toFloat() / hostH.toFloat())
    val frameDecodeOptions = remember {
        BitmapFactory.Options().apply {
            // RGB_565 halves decoded pixel RAM compared to ARGB_8888 for JPEG mirror frames.
            inPreferredConfig = Bitmap.Config.RGB_565
        }
    }
    LaunchedEffect(state.isLiveMirrorActive, state.connectionMode, state.settings.targetHostIp, selectedDisplay, lifecycleOwner) {
        mirroredBitmap = null
        isStreamStalled = false
        mirrorError = null
        if (!state.isLiveMirrorActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            if (state.connectionMode == ConnectionMode.BLUETOOTH) {
                var lastSeq = -1L
                while (isActive) {
                    onRequestBluetoothMirrorFrame(selectedDisplay)
                    val deadline = android.os.SystemClock.uptimeMillis() + 1400L
                    var gotFrame = false
                    while (isActive && android.os.SystemClock.uptimeMillis() < deadline) {
                        val incoming = bluetoothMirrorFrames?.value
                        if (incoming != null && incoming.first != lastSeq) {
                            lastSeq = incoming.first
                            val bmp = withContext(Dispatchers.Default) {
                                BitmapFactory.decodeByteArray(incoming.second, 0, incoming.second.size, frameDecodeOptions)
                            }
                            if (bmp != null) {
                                mirroredBitmap = bmp.asImageBitmap()
                                isStreamStalled = false
                                mirrorError = null
                            }
                            gotFrame = true
                            break
                        }
                        kotlinx.coroutines.delay(15L)
                    }
                    if (!gotFrame) {
                        isStreamStalled = true
                        mirrorError = "Waiting for Bluetooth screen frame…"
                        kotlinx.coroutines.delay(400L)
                    }
                }
                return@repeatOnLifecycle
            }

            val targetHost = state.settings.targetHostIp
            if (targetHost.isBlank() || !NetworkUtils.isPrivateLocalIp(targetHost)) {
                mirrorError = "Connect a laptop on your local Wi-Fi / hotspot to mirror its screen."
                isStreamStalled = true
                return@repeatOnLifecycle
            }

            while (isActive) {
                try {
                    withContext(Dispatchers.IO) {
                        val connection = NetworkUtils.openLocalConnection(
                            context,
                            URL("http://$targetHost:5056/screen/stream?display=$selectedDisplay")
                        )
                        val cancelHandle = coroutineContext.job.invokeOnCompletion {
                            try { connection.disconnect() } catch (_: Exception) {}
                        }
                        try {
                            connection.connectTimeout = 2500
                            connection.readTimeout = 4000
                            connection.useCaches = false
                            val code = connection.responseCode
                            if (code == 403) error("Select this phone in the laptop receiver, then retry.")
                            val contentType = connection.contentType ?: ""
                            if (code == 200 && contentType.contains("multipart/x-mixed-replace", ignoreCase = true)) {
                                streamMjpegFrames(
                                    stream = connection.inputStream,
                                    decodeOptions = frameDecodeOptions,
                                    isActiveCheck = { isActive },
                                    onBitmap = { bmp ->
                                        withContext(Dispatchers.Main) {
                                            mirroredBitmap = bmp.asImageBitmap()
                                            isStreamStalled = false
                                            mirrorError = null
                                        }
                                    }
                                )
                            } else {
                                // Compatibility fallback to single-frame /screen endpoint
                                connection.disconnect()
                                val singleConn = NetworkUtils.openLocalConnection(
                                    context,
                                    URL("http://$targetHost:5056/screen?display=$selectedDisplay")
                                )
                                try {
                                    singleConn.connectTimeout = 2500
                                    singleConn.readTimeout = 2500
                                    singleConn.useCaches = false
                                    val singleCode = singleConn.responseCode
                                    if (singleCode == 403) error("Select this phone in the laptop receiver, then retry.")
                                    if (singleCode != 200) error("Screen unavailable (HTTP $singleCode).")
                                    val bmp = singleConn.inputStream.use {
                                        BitmapFactory.decodeStream(it, null, frameDecodeOptions)
                                    } ?: error("The laptop returned an unreadable frame.")
                                    withContext(Dispatchers.Main) {
                                        mirroredBitmap = bmp.asImageBitmap()
                                        isStreamStalled = false
                                        mirrorError = null
                                    }
                                } finally {
                                    singleConn.disconnect()
                                }
                            }
                        } finally {
                            cancelHandle.dispose()
                            connection.disconnect()
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    isStreamStalled = true
                    mirrorError = e.message ?: "Check the laptop receiver and Wi-Fi connection."
                }
                kotlinx.coroutines.delay(if (isStreamStalled) 800L else 16L)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TrueBlack)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Slim landscape header so the mirrored display fills almost the entire phone screen.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MirrorHeaderChip(label = "Back", onClick = onBack)

            Text(
                text = "Screen mirror",
                color = WhitePrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )

            if (zoom > 1.01f) {
                Text(
                    text = String.format(Locale.US, "%.1f×", zoom),
                    color = Color(0xFF38BDF8),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            val isZoomedOrPanned = zoom > 1.01f || pan != Offset.Zero
            if (displayCount > 1) {
                val monLabel = if (selectedDisplay == 0) "All" else "M$selectedDisplay"
                MirrorHeaderChip(
                    label = monLabel,
                    highlighted = selectedDisplay != 1,
                    onClick = {
                        val next = if (selectedDisplay == 0) 1 else if (selectedDisplay < displayCount) selectedDisplay + 1 else 0
                        onSelectDisplay(next)
                        zoom = 1f
                        pan = Offset.Zero
                    }
                )
            }

            MirrorHeaderChip(
                label = "Drag",
                highlighted = isDragMode,
                onClick = {
                    isDragMode = !isDragMode
                    if (!isDragMode) onSafetyClear()
                }
            )

            MirrorHeaderChip(
                label = "Default",
                highlighted = isZoomedOrPanned,
                onClick = {
                    zoom = 1f
                    pan = Offset.Zero
                }
            )

            MirrorKeyboardMiniButton(
                active = isKeyboardOpen,
                onClick = { isKeyboardOpen = !isKeyboardOpen }
            )

            MirrorHeaderChip(
                label = if (state.isLiveMirrorActive) "Pause" else "Resume",
                onClick = onToggleLiveMirror
            )

            com.example.ui.components.HelpButton(
                "Screen mirror",
                "Start the receiver and connect both devices over Wi-Fi. Pinch with two fingers to zoom in up to 5×, drag with two fingers to pan, and tap Default to reset back to normal size. Tap to click, double-tap to open, hold to right-click, or slide one finger to move the pointer."
            )
        }

        mirrorError?.let {
            Text(it, color = Color(0xFFFBBF24), fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 10.dp))
        }

        // --- Full-Viewport Mirror Canvas with Two-Finger Pinch Zoom & Exact Touch Mapping ---
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            val vw = constraints.maxWidth.toFloat()
            val vh = constraints.maxHeight.toFloat()
            val (baseW, baseH) = remember(vw, vh, displayAspectRatio) {
                if (vw <= 0f || vh <= 0f) {
                    0f to 0f
                } else if (vw / vh > displayAspectRatio) {
                    (vh * displayAspectRatio) to vh
                } else {
                    vw to (vw / displayAspectRatio)
                }
            }

            val latestVw by rememberUpdatedState(vw)
            val latestVh by rememberUpdatedState(vh)
            val latestBaseW by rememberUpdatedState(baseW)
            val latestBaseH by rememberUpdatedState(baseH)

            fun clampPan(rawPan: Offset, z: Float, bw: Float, bh: Float, curVw: Float, curVh: Float): Offset {
                if (z <= 1.01f || bw <= 0f || bh <= 0f) return Offset.Zero
                val maxX = ((bw * z) - curVw).coerceAtLeast(0f) / 2f
                val maxY = ((bh * z) - curVh).coerceAtLeast(0f) / 2f
                return Offset(
                    x = rawPan.x.coerceIn(-maxX, maxX),
                    y = rawPan.y.coerceIn(-maxY, maxY)
                )
            }

            fun mapViewportToNormalized(pos: Offset): Offset {
                val bw = latestBaseW
                val bh = latestBaseH
                if (bw <= 0f || bh <= 0f) return Offset(0.5f, 0.5f)
                val scaledW = bw * zoom
                val scaledH = bh * zoom
                val left = latestVw / 2f + pan.x - scaledW / 2f
                val top = latestVh / 2f + pan.y - scaledH / 2f
                return Offset(
                    x = ((pos.x - left) / scaledW).coerceIn(0f, 1f),
                    y = ((pos.y - top) / scaledH).coerceIn(0f, 1f)
                )
            }

            val canInteract = state.isLiveMirrorActive && !isStreamStalled && mirroredBitmap != null
            val latestDragMode by rememberUpdatedState(isDragMode)
            val latestSelectedDisplay by rememberUpdatedState(selectedDisplay)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(canInteract) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downTime = System.currentTimeMillis()
                            val downPos = down.position
                            val touchSlop = viewConfiguration.touchSlop
                            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                            var wasMultiTouch = false
                            var isSingleDrag = false
                            var isButtonHeld = false
                            var longPressTriggered = false
                            var isTwoFingerScrolling = false
                            var isPinchZooming = false
                            var twoFingerSpanDelta = 0f

                            while (true) {
                                val remainingMs = if (canInteract && !wasMultiTouch && !isSingleDrag && !longPressTriggered) {
                                    (longPressTimeout - (System.currentTimeMillis() - downTime)).coerceAtLeast(1L)
                                } else {
                                    Long.MAX_VALUE
                                }
                                val event = if (remainingMs < Long.MAX_VALUE) {
                                    withTimeoutOrNull(remainingMs) { awaitPointerEvent() }
                                } else {
                                    awaitPointerEvent()
                                }

                                if (event == null) {
                                    if (canInteract && !wasMultiTouch && !isSingleDrag && !longPressTriggered) {
                                        longPressTriggered = true
                                        val norm = mapViewportToNormalized(downPos)
                                        touchPosNorm = norm
                                        onAbsoluteClick(norm.x, norm.y, "R", latestSelectedDisplay)
                                    }
                                    continue
                                }

                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    if (canInteract) {
                                        if (isButtonHeld) {
                                            onLeftUp()
                                            onSafetyClear()
                                        } else if (isSingleDrag) {
                                            onSafetyClear()
                                        } else if (!wasMultiTouch && !longPressTriggered) {
                                            val upPos = event.changes.firstOrNull()?.position ?: downPos
                                            val norm = mapViewportToNormalized(upPos)
                                            touchPosNorm = norm
                                            onAbsoluteClick(norm.x, norm.y, "L", latestSelectedDisplay)
                                        }
                                    }
                                    break
                                }

                                if (pressed.size >= 2) {
                                    if (!wasMultiTouch) {
                                        wasMultiTouch = true
                                        twoFingerSpanDelta = 0f
                                        isTwoFingerScrolling = false
                                        isPinchZooming = zoom > 1.01f
                                        if (isButtonHeld) {
                                            onLeftUp()
                                            isButtonHeld = false
                                        }
                                        if (isSingleDrag) {
                                            onSafetyClear()
                                            isSingleDrag = false
                                        }
                                    }
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    twoFingerSpanDelta += Math.abs((zoomChange - 1f) * 180f)

                                    if (!isPinchZooming && !isTwoFingerScrolling) {
                                        if (twoFingerSpanDelta > 22f || zoomChange > 1.04f || zoomChange < 0.96f) {
                                            isPinchZooming = true
                                        } else if (Math.abs(panChange.y) > 4f) {
                                            isTwoFingerScrolling = true
                                        }
                                    }

                                    if (isTwoFingerScrolling) {
                                        if (Math.abs(panChange.y) > 2f) {
                                            onMirrorScroll(-panChange.y)
                                        }
                                    } else if (isPinchZooming) {
                                        val oldZoom = zoom
                                        val newZoom = (oldZoom * zoomChange).coerceIn(1f, 5f)
                                        val factor = if (oldZoom > 0f) newZoom / oldZoom else 1f
                                        val center = Offset(latestVw / 2f, latestVh / 2f)
                                        val rawPan = if (newZoom <= 1.01f) {
                                            Offset.Zero
                                        } else {
                                            pan + panChange + (centroid - center - pan) * (1f - factor)
                                        }
                                        zoom = if (newZoom <= 1.01f) 1f else newZoom
                                        pan = clampPan(rawPan, zoom, latestBaseW, latestBaseH, latestVw, latestVh)
                                    }
                                    event.changes.forEach { it.consume() }
                                } else if (canInteract && !wasMultiTouch) {
                                    val ch = pressed.first()
                                    if (!isSingleDrag && (ch.position - downPos).getDistance() > touchSlop) {
                                        isSingleDrag = true
                                        if (latestDragMode && !isButtonHeld) {
                                            val startNorm = mapViewportToNormalized(downPos)
                                            onAbsoluteMove(startNorm.x, startNorm.y, latestSelectedDisplay)
                                            onLeftDown()
                                            isButtonHeld = true
                                        }
                                    }
                                    if (isSingleDrag) {
                                        val norm = mapViewportToNormalized(ch.position)
                                        touchPosNorm = norm
                                        onAbsoluteMove(norm.x, norm.y, latestSelectedDisplay)
                                        ch.consume()
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val density = LocalDensity.current
                val frameModifier = with(density) {
                    Modifier.size(width = baseW.toDp(), height = baseH.toDp())
                }

                Box(
                    modifier = frameModifier
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = pan.x
                            translationY = pan.y
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF111827), Color(0xFF030712))
                            )
                        )
                        .border(BorderStroke(1.5.dp, Color(0xFF1E293B)), RoundedCornerShape(10.dp))
                ) {
                    // Layer A: Live Mirroring Frame (If active and available)
                    if (state.isLiveMirrorActive && mirroredBitmap != null) {
                        Image(
                            bitmap = mirroredBitmap!!,
                            contentDescription = "Desktop Mirror",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Layer B: Minimalist Coordinate Grid & Touch Feedback Canvas
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height

                        // If in Blind Digitizer mode: draw subtle quadrant divisions
                        if (!state.isLiveMirrorActive || mirroredBitmap == null) {
                            val gridColor = Color(0xFF38BDF8).copy(alpha = 0.12f)
                            drawLine(gridColor, Offset(w / 2f, 0f), Offset(w / 2f, h), 1.2f)
                            drawLine(gridColor, Offset(0f, h / 2f), Offset(w, h / 2f), 1.2f)
                        }

                        // Tactile Touch Indicator Bloom
                        touchPosNorm?.let { posNorm ->
                            val px = posNorm.x * w
                            val py = posNorm.y * h
                            val touchCenter = Offset(px, py)

                            // Ambient glow
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF38BDF8).copy(alpha = 0.35f), Color.Transparent),
                                    center = touchCenter,
                                    radius = 28.dp.toPx()
                                ),
                                radius = 28.dp.toPx(),
                                center = touchCenter
                            )
                            // Precision pip
                            drawCircle(
                                color = Color(0xFF38BDF8),
                                radius = 4.dp.toPx(),
                                center = touchCenter
                            )
                        }
                    }

                    // Layer C: Fallback / Guidance Text if no mirror frame is active
                    if (!state.isLiveMirrorActive || mirroredBitmap == null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.Black.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
                            ) {
                                Text(
                                    text = if (state.isLiveMirrorActive) "Connecting to the laptop…" else "Mirror paused",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = GraySecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (isKeyboardOpen) {
                com.example.ui.components.RemoteKeyboardBar(
                    isOpen = true,
                    customKeyCodes = state.customQuickKeys,
                    focusRequester = keyboardFocusRequester,
                    onSendText = onSendText,
                    onKeyPress = onKeyPress,
                    onUpdateQuickKeys = onUpdateQuickKeys,
                    onResetQuickKeys = onResetQuickKeys,
                    onClose = { isKeyboardOpen = false },
                    compact = true,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = 580.dp)
                        .imePadding()
                )
            }
        }
    }
}

@Composable
private fun MirrorKeyboardMiniButton(
    active: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = if (active) Color(0xFF0284C7).copy(alpha = 0.28f) else CardDark,
        border = BorderStroke(1.dp, if (active) Color(0xFF38BDF8) else BorderDark),
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .clickable { onClick() }
            .testTag("mirror_keyboard_button")
    ) {
        Icon(
            imageVector = Icons.Default.Keyboard,
            contentDescription = if (active) "Hide keyboard" else "Open keyboard",
            tint = if (active) Color(0xFF38BDF8) else WhitePrimary,
            modifier = Modifier
                .padding(horizontal = 7.dp, vertical = 4.dp)
                .size(14.dp)
        )
    }
}

/**
 * Reads persistent `multipart/x-mixed-replace` JPEG frames into a single reusable byte buffer
 * so continuous streaming avoids per-frame TCP handshakes and buffer reallocation churn.
 */
private suspend fun streamMjpegFrames(
    stream: InputStream,
    decodeOptions: BitmapFactory.Options,
    isActiveCheck: () -> Boolean,
    onBitmap: suspend (Bitmap) -> Unit
) {
    val buffered = BufferedInputStream(stream, 65536)
    var frameBuffer = ByteArray(131072)
    while (isActiveCheck()) {
        var contentLength = -1
        while (true) {
            val line = readAsciiLine(buffered) ?: return
            if (line.isEmpty()) {
                if (contentLength > 0) break
                continue
            }
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substring(15).trim().toIntOrNull() ?: -1
            }
        }
        if (contentLength <= 0 || contentLength > 4 * 1024 * 1024) continue
        if (frameBuffer.size < contentLength) {
            frameBuffer = ByteArray(contentLength)
        }
        var offset = 0
        while (offset < contentLength) {
            val read = buffered.read(frameBuffer, offset, contentLength - offset)
            if (read < 0) return
            offset += read
        }
        val bmp = BitmapFactory.decodeByteArray(frameBuffer, 0, contentLength, decodeOptions) ?: continue
        onBitmap(bmp)
    }
}

private fun readAsciiLine(input: BufferedInputStream): String? {
    val sb = StringBuilder(64)
    while (true) {
        val b = input.read()
        if (b < 0) return if (sb.isEmpty()) null else sb.toString()
        if (b == '\n'.code) return sb.toString()
        if (b != '\r'.code) sb.append(b.toChar())
    }
}

@Composable
private fun MirrorHeaderChip(
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) Color(0xFF0284C7).copy(alpha = 0.25f) else CardDark,
        border = BorderStroke(1.dp, if (highlighted) Color(0xFF38BDF8) else BorderDark),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        Text(
            text = label,
            color = if (highlighted) Color(0xFF38BDF8) else WhitePrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
