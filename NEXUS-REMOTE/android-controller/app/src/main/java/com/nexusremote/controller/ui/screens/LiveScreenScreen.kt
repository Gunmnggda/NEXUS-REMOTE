package com.nexusremote.controller.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nexusremote.controller.data.model.ConnectionPathMode
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.LiveSessionState
import com.nexusremote.controller.data.model.LiveSessionStatus
import com.nexusremote.controller.data.model.QualityTier
import com.nexusremote.controller.data.model.RemoteInputMode
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.webrtc.SurfaceViewRenderer
import kotlin.math.hypot

@Composable
fun LiveScreenScreen(
    device: DeviceTelemetry?,
    liveState: LiveSessionState,
    reconnectingDeviceId: String? = null,
    onReconnectDevice: (deviceId: String) -> Unit = {},
    onStartLiveScreen: (deviceId: String, requestRemoteControl: Boolean) -> Unit,
    onStopLiveScreen: () -> Unit,
    onAttachRenderer: (SurfaceViewRenderer) -> Unit,
    onDetachRenderer: (SurfaceViewRenderer) -> Unit,
    onSelectInputMode: (RemoteInputMode) -> Unit,
    onSelectQuality: (QualityTier) -> Unit,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onSendTap: (nx: Double, ny: Double) -> Unit,
    onSendDoubleTap: (nx: Double, ny: Double) -> Unit,
    onSendLongPress: (nx: Double, ny: Double) -> Unit,
    onSendSwipe: (x1: Double, y1: Double, x2: Double, y2: Double, durationMs: Long) -> Unit,
    onSendNavigation: (command: String) -> Unit,
    onSendTextInput: (text: String) -> Unit
) {
    val context = LocalContext.current
    var requestControlToggle by remember { mutableStateOf(true) }
    var showTextDialog by remember { mutableStateOf(false) }
    var remoteTextInput by remember { mutableStateOf("") }
    var lastTouchMarker by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var localHint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lastTouchMarker) {
        if (lastTouchMarker != null) {
            delay(520)
            lastTouchMarker = null
        }
    }
    LaunchedEffect(localHint) {
        if (localHint != null) {
            delay(2800)
            localHint = null
        }
    }

    // Unlock orientation cleanup when leaving fullscreen
    DisposableEffect(liveState.isFullscreen) {
        val activity = context as? Activity
        if (liveState.isFullscreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        }
        onDispose {
            if (liveState.isFullscreen) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    val sessionActive = liveState.status == LiveSessionStatus.WAITING_APPROVAL ||
        liveState.status == LiveSessionStatus.CONNECTING ||
        liveState.status == LiveSessionStatus.CONNECTED ||
        liveState.status == LiveSessionStatus.STREAMING ||
        liveState.status == LiveSessionStatus.RECONNECTING

    if (showTextDialog) {
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            containerColor = if (NexusColors.IsPureClear) Color(0xEC090A0D) else Color(0xF00B1222),
            title = { Text("Ketik Teks ke Perangkat Target", color = NexusColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Ketuk kolom teks biasa pada layar target terlebih dahulu. Demi keamanan, input ke kolom kata sandi diblokir otomatis.",
                        fontSize = 12.sp,
                        color = NexusColors.TextMuted
                    )
                    OutlinedTextField(
                        value = remoteTextInput,
                        onValueChange = { remoteTextInput = it.take(300) },
                        label = { Text("Teks yang dikirim") },
                        singleLine = false,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = remoteTextInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onSendTextInput(trimmed)
                            remoteTextInput = ""
                        }
                        showTextDialog = false
                    },
                    enabled = remoteTextInput.isNotBlank()
                ) {
                    Text("Kirim Teks")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTextDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    // Mode Layar Penuh
    if (liveState.isFullscreen && sessionActive) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF02040A))
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
        ) {
            LiveVideoInteractiveViewport(
                liveState = liveState,
                touchMarker = lastTouchMarker,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 48.dp, horizontal = 8.dp),
                onAttachRenderer = onAttachRenderer,
                onDetachRenderer = onDetachRenderer,
                onTap = { nx, ny ->
                    if (liveState.controlApproved) {
                        lastTouchMarker = nx.toFloat() to ny.toFloat()
                        onSendTap(nx, ny)
                    } else {
                        localHint = "Mode Hanya-Lihat aktif (kendali sentuh belum diizinkan target)"
                    }
                },
                onDoubleTap = { nx, ny ->
                    if (liveState.controlApproved) {
                        lastTouchMarker = nx.toFloat() to ny.toFloat()
                        onSendDoubleTap(nx, ny)
                    } else {
                        localHint = "Mode Hanya-Lihat aktif (kendali sentuh belum diizinkan target)"
                    }
                },
                onLongPress = { nx, ny ->
                    if (liveState.controlApproved) {
                        lastTouchMarker = nx.toFloat() to ny.toFloat()
                        onSendLongPress(nx, ny)
                    }
                },
                onSwipe = { x1, y1, x2, y2, dur ->
                    if (liveState.controlApproved) {
                        onSendSwipe(x1, y1, x2, y2, dur)
                    } else {
                        localHint = "Mode Hanya-Lihat aktif (kendali sentuh belum diizinkan target)"
                    }
                }
            )

            // HUD Atas Layar Penuh
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .background(Color(0xB8090F1E), RoundedCornerShape(16.dp))
                    .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusDotPill(status = liveState.status)
                    Text(
                        text = "${liveState.stats.fps} fps · ${liveState.stats.rttMs} ms · ${liveState.activeQualityTier.name}",
                        fontSize = 11.sp,
                        color = NexusColors.TextPrimary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onExitFullscreen, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.FullscreenExit, contentDescription = "Keluar Layar Penuh", tint = NexusColors.CyanAccent)
                    }
                    IconButton(onClick = onStopLiveScreen, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.StopCircle, contentDescription = "Hentikan", tint = NexusColors.RoseAlert)
                    }
                }
            }

            // Toolbar Bawah Layar Penuh
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                LiveControlToolbar(
                    liveState = liveState,
                    onSelectInputMode = onSelectInputMode,
                    onSendNavigation = onSendNavigation,
                    onOpenTextDialog = { showTextDialog = true },
                    onToggleFullscreen = onToggleFullscreen,
                    onStopLiveScreen = onStopLiveScreen
                )
            }
        }
        return
    }

    // Mode Standar
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sidePad = if (maxWidth < 360.dp) 12.dp else 16.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        // 1. Header Sesi & Status
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accent = if (liveState.status == LiveSessionStatus.STREAMING) NexusColors.EmeraldOk else NexusColors.CyanAccent
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(NexusColors.CyanAccent.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                                    .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.CastConnected, contentDescription = null, tint = NexusColors.CyanAccent)
                            }
                            Column {
                                Text(
                                    text = "Live Screen — ${device?.name ?: "Belum Pilih Perangkat"}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = liveState.statusDetail ?: if (device?.online == true) "Siap memulai streaming WebRTC real-time" else "Perangkat target terputus",
                                    fontSize = 11.sp,
                                    color = NexusColors.TextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        StatusDotPill(status = liveState.status)
                    }

                    if (sessionActive) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MiniInfoBadge(
                                text = liveState.connectionMode.label,
                                color = when (liveState.connectionMode) {
                                    ConnectionPathMode.DIRECT_LAN -> NexusColors.EmeraldOk
                                    ConnectionPathMode.DIRECT_P2P -> NexusColors.CyanAccent
                                    ConnectionPathMode.TURN_RELAY -> NexusColors.AmberWarn
                                    ConnectionPathMode.RELAY_WS -> NexusColors.CyanAccent
                                    ConnectionPathMode.DETECTING -> NexusColors.TextMuted
                                }
                            )
                            MiniInfoBadge(
                                text = if (liveState.controlApproved) "Kendali Diizinkan" else "Hanya Lihat Layar",
                                color = if (liveState.controlApproved) NexusColors.VioletAccent else NexusColors.CyanAccent
                            )
                            MiniInfoBadge(
                                text = "Adaptif: ${liveState.activeQualityTier.name}",
                                color = NexusColors.EmeraldOk
                            )
                        }
                    }
                }
            }
        }

        // 2. Panel Kontrol Mulai Sesi jika belum aktif
        if (!sessionActive) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Konfigurasi Sesi Live Screen", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                        Text(
                            "Streaming menggunakan Android MediaProjection & WebRTC (DTLS-SRTP). Pemilik HP target wajib menyetujui permintaan secara langsung di layarnya sebelum video atau kendali berjalan.",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NexusColors.InnerSurface, RoundedCornerShape(14.dp))
                                .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Sertakan Izin Kendali Sentuh", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                                Text(
                                    if (requestControlToggle) {
                                        "Meminta izin Tap, Swipe, Scroll, Navigasi & Ketik Teks (opsional di target)"
                                    } else {
                                        "Mode Hanya-Lihat layar tanpa meminta kendali sentuh"
                                    },
                                    fontSize = 11.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                            Switch(
                                checked = requestControlToggle,
                                onCheckedChange = { requestControlToggle = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = NexusColors.CyanAccent)
                            )
                        }

                        if (device != null && !device.online) {
                            val isReconnecting = reconnectingDeviceId == device.id
                            Text(
                                text = "Perangkat sedang offline atau sinyal terputus. Ketuk tombol di bawah untuk menghubungkan kembali tanpa memasukkan kode pairing.",
                                fontSize = 11.sp,
                                color = NexusColors.AmberWarn
                            )
                            Button(
                                onClick = { onReconnectDevice(device.id) },
                                enabled = !isReconnecting,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.AmberWarn,
                                    contentColor = NexusColors.CanvasDeep
                                )
                            ) {
                                if (isReconnecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = NexusColors.CanvasDeep
                                    )
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isReconnecting) "Menghubungkan Kembali..." else "Hubungkan Kembali",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (device != null) {
                                        onStartLiveScreen(device.id, requestControlToggle)
                                    }
                                },
                                enabled = device != null && device.online,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.CyanAccent,
                                    contentColor = NexusColors.CanvasDeep
                                )
                            ) {
                                Icon(Icons.Rounded.CastConnected, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (device?.online == true) "Minta Mulai Live Screen" else "Pilih Perangkat Target",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. A. SCREEN VIEWER (ketika aktif / menunggu)
        if (sessionActive) {
            item {
                val resW = liveState.stats.width
                val resH = liveState.stats.height
                val ratio = if (resW > 0 && resH > 0) (resW.toFloat() / resH.toFloat()).coerceIn(0.42f, 2.2f) else 9f / 16f

                GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 260.dp, max = 560.dp)
                                .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (liveState.webrtcVideoActive) Color.Transparent else Color(0xFF030712)
                                )
                                .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.22f), RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            LiveVideoInteractiveViewport(
                                liveState = liveState,
                                touchMarker = lastTouchMarker,
                                modifier = Modifier.fillMaxSize(),
                                onAttachRenderer = onAttachRenderer,
                                onDetachRenderer = onDetachRenderer,
                                onTap = { nx, ny ->
                                    if (liveState.controlApproved) {
                                        lastTouchMarker = nx.toFloat() to ny.toFloat()
                                        onSendTap(nx, ny)
                                    } else {
                                        localHint = "Mode Hanya-Lihat aktif (kendali sentuh belum diizinkan target)"
                                    }
                                },
                                onDoubleTap = { nx, ny ->
                                    if (liveState.controlApproved) {
                                        lastTouchMarker = nx.toFloat() to ny.toFloat()
                                        onSendDoubleTap(nx, ny)
                                    } else {
                                        localHint = "Mode Hanya-Lihat aktif (kendali sentuh belum diizinkan target)"
                                    }
                                },
                                onLongPress = { nx, ny ->
                                    if (liveState.controlApproved) {
                                        lastTouchMarker = nx.toFloat() to ny.toFloat()
                                        onSendLongPress(nx, ny)
                                    }
                                },
                                onSwipe = { x1, y1, x2, y2, dur ->
                                    if (liveState.controlApproved) {
                                        onSendSwipe(x1, y1, x2, y2, dur)
                                    } else {
                                        localHint = "Mode Hanya-Lihat aktif (kendali sentuh belum diizinkan target)"
                                    }
                                }
                            )

                            val hasVisibleFrame = liveState.webrtcVideoActive || liveState.relayFrame != null
                            if (!hasVisibleFrame &&
                                (liveState.status == LiveSessionStatus.WAITING_APPROVAL ||
                                    liveState.status == LiveSessionStatus.CONNECTING ||
                                    liveState.status == LiveSessionStatus.RECONNECTING)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .background(Color(0xCC060B18), RoundedCornerShape(16.dp))
                                        .padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(color = NexusColors.CyanAccent, modifier = Modifier.size(28.dp))
                                    Text(
                                        text = if (liveState.status == LiveSessionStatus.WAITING_APPROVAL) {
                                            "Menunggu persetujuan di HP Target..."
                                        } else {
                                            "Menyiapkan tayangan layar langsung..."
                                        },
                                        fontSize = 12.sp,
                                        color = NexusColors.TextPrimary
                                    )
                                }
                            }
                        }

                        val feedbackText = localHint ?: liveState.lastControlFeedback
                        if (!feedbackText.isNullOrBlank()) {
                            Text(
                                text = feedbackText,
                                fontSize = 11.sp,
                                color = NexusColors.CyanAccent,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }

            // 4. B. CONTROL TOOLBAR
            item {
                LiveControlToolbar(
                    liveState = liveState,
                    onSelectInputMode = onSelectInputMode,
                    onSendNavigation = onSendNavigation,
                    onOpenTextDialog = { showTextDialog = true },
                    onToggleFullscreen = onToggleFullscreen,
                    onStopLiveScreen = onStopLiveScreen
                )
            }

            // 5. C. STREAM INFO & ADAPTIVE QUALITY ENGINE HUD
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(18.dp))
                                Text("Kualitas Koneksi & Stream Real-Time", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                            }
                            Text(
                                text = liveState.stats.connectionQuality,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    liveState.stats.connectionQuality.startsWith("Sangat Baik") ||
                                        liveState.stats.connectionQuality.startsWith("Baik") -> NexusColors.EmeraldOk
                                    liveState.stats.connectionQuality.startsWith("Sedang") -> NexusColors.AmberWarn
                                    else -> NexusColors.RoseAlert
                                }
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HudMetricBox(
                                label = "Resolusi",
                                value = if (liveState.stats.width > 0) "${liveState.stats.width}×${liveState.stats.height}" else "—",
                                modifier = Modifier.weight(1f)
                            )
                            HudMetricBox(
                                label = "FPS",
                                value = "${liveState.stats.fps} fps",
                                modifier = Modifier.weight(1f)
                            )
                            HudMetricBox(
                                label = "Bitrate",
                                value = "${liveState.stats.bitrateKbps} kbps",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HudMetricBox(
                                label = "Latensi RTT",
                                value = "${liveState.stats.rttMs} ms",
                                modifier = Modifier.weight(1f)
                            )
                            HudMetricBox(
                                label = "Packet Loss",
                                value = "${liveState.stats.packetLossPct}%",
                                modifier = Modifier.weight(1f)
                            )
                            HudMetricBox(
                                label = "Jitter / Drop",
                                value = "${liveState.stats.jitterMs}ms · ${liveState.stats.framesDropped}",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Text("Tingkat Kualitas Stream (Adaptive Engine)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextMuted)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QualityTier.entries.forEach { tier ->
                                FilterChip(
                                    selected = liveState.qualityPreference == tier,
                                    onClick = { onSelectQuality(tier) },
                                    label = {
                                        Text(
                                            text = if (tier == QualityTier.AUTO) "Otomatis (${liveState.activeQualityTier.name})" else tier.name,
                                            fontSize = 11.sp
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(
                modifier = Modifier
                    .navigationBarsPadding()
                    .height(136.dp)
            )
        }
    }
    }
}

@Composable
private fun LiveVideoInteractiveViewport(
    liveState: LiveSessionState,
    touchMarker: Pair<Float, Float>?,
    modifier: Modifier = Modifier,
    onAttachRenderer: (SurfaceViewRenderer) -> Unit,
    onDetachRenderer: (SurfaceViewRenderer) -> Unit,
    onTap: (Double, Double) -> Unit,
    onDoubleTap: (Double, Double) -> Unit,
    onLongPress: (Double, Double) -> Unit,
    onSwipe: (Double, Double, Double, Double, Long) -> Unit
) {
    val scope = rememberCoroutineScope()
    val viewConfig = LocalViewConfiguration.current
    val currentInputMode by rememberUpdatedState(liveState.inputMode)
    val currentVideoWidth by rememberUpdatedState(liveState.stats.width)
    val currentVideoHeight by rememberUpdatedState(liveState.stats.height)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnDoubleTap by rememberUpdatedState(onDoubleTap)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnSwipe by rememberUpdatedState(onSwipe)

    var rendererRef by remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            rendererRef?.let { onDetachRenderer(it) }
        }
    }

    fun computeAspectFitRect(containerW: Double, containerH: Double, videoW: Int, videoH: Int): DoubleArray {
        if (videoW <= 0 || videoH <= 0 || containerW <= 0.0 || containerH <= 0.0) {
            return doubleArrayOf(0.0, 0.0, containerW.coerceAtLeast(1.0), containerH.coerceAtLeast(1.0))
        }
        val containerRatio = containerW / containerH
        val videoRatio = videoW.toDouble() / videoH.toDouble()
        return if (containerRatio > videoRatio) {
            val contentH = containerH
            val contentW = contentH * videoRatio
            val offsetX = (containerW - contentW) / 2.0
            doubleArrayOf(offsetX, 0.0, contentW.coerceAtLeast(1.0), contentH.coerceAtLeast(1.0))
        } else {
            val contentW = containerW
            val contentH = contentW / videoRatio
            val offsetY = (containerH - contentH) / 2.0
            doubleArrayOf(0.0, offsetY, contentW.coerceAtLeast(1.0), contentH.coerceAtLeast(1.0))
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                SurfaceViewRenderer(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    rendererRef = this
                    onAttachRenderer(this)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        val relayBitmap = liveState.relayFrame
        if (!liveState.webrtcVideoActive && relayBitmap != null) {
            Image(
                bitmap = relayBitmap,
                contentDescription = "Tayangan Layar Target",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Overlay penangkap sentuhan, ketuk ganda, tekan tahan, geser & gulir (memetakan ke area aspect-fit video)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(liveState.sessionId) {
                    var pendingTapJob: Job? = null
                    var lastTapTime = 0L
                    var lastTapPos = Offset.Zero

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        val downTime = System.currentTimeMillis()
                        var lastPos = downPos
                        var movedPastSlop = false
                        val slop = viewConfig.touchSlop

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (change.pressed) {
                                val dist = hypot(
                                    (change.position.x - downPos.x).toDouble(),
                                    (change.position.y - downPos.y).toDouble()
                                ).toFloat()
                                if (dist > slop) movedPastSlop = true
                                lastPos = change.position
                            } else {
                                lastPos = change.position
                                break
                            }
                        }

                        val w = size.width.coerceAtLeast(1).toDouble()
                        val h = size.height.coerceAtLeast(1).toDouble()
                        val rect = computeAspectFitRect(w, h, currentVideoWidth, currentVideoHeight)
                        val offsetX = rect[0]
                        val offsetY = rect[1]
                        val contentW = rect[2]
                        val contentH = rect[3]
                        val elapsed = System.currentTimeMillis() - downTime
                        val nx1 = ((downPos.x - offsetX) / contentW).coerceIn(0.0, 1.0)
                        val ny1 = ((downPos.y - offsetY) / contentH).coerceIn(0.0, 1.0)
                        val nx2 = ((lastPos.x - offsetX) / contentW).coerceIn(0.0, 1.0)
                        val ny2 = ((lastPos.y - offsetY) / contentH).coerceIn(0.0, 1.0)

                        if (movedPastSlop || currentInputMode == RemoteInputMode.SWIPE) {
                            val dragDist = hypot((lastPos.x - downPos.x).toDouble(), (lastPos.y - downPos.y).toDouble())
                            if (dragDist > slop) {
                                pendingTapJob?.cancel()
                                currentOnSwipe(nx1, ny1, nx2, ny2, elapsed.coerceIn(140L, 950L))
                            } else {
                                currentOnTap(nx1, ny1)
                            }
                        } else if (elapsed >= 480L) {
                            pendingTapJob?.cancel()
                            currentOnLongPress(nx1, ny1)
                        } else {
                            val now = System.currentTimeMillis()
                            val nearPrev = hypot(
                                (downPos.x - lastTapPos.x).toDouble(),
                                (downPos.y - lastTapPos.y).toDouble()
                            ) < slop * 2.5
                            if (now - lastTapTime <= 260L && nearPrev) {
                                pendingTapJob?.cancel()
                                lastTapTime = 0L
                                currentOnDoubleTap(nx1, ny1)
                            } else {
                                lastTapTime = now
                                lastTapPos = downPos
                                pendingTapJob?.cancel()
                                pendingTapJob = scope.launch {
                                    delay(220L)
                                    currentOnTap(nx1, ny1)
                                }
                            }
                        }
                    }
                }
        )

        if (touchMarker != null) {
            val cyanAccent = NexusColors.CyanAccent
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rect = computeAspectFitRect(
                    size.width.toDouble(),
                    size.height.toDouble(),
                    currentVideoWidth,
                    currentVideoHeight
                )
                val cx = (rect[0] + touchMarker.first * rect[2]).toFloat()
                val cy = (rect[1] + touchMarker.second * rect[3]).toFloat()
                drawCircle(
                    color = cyanAccent.copy(alpha = 0.35f),
                    radius = 28f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = cyanAccent,
                    radius = 28f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3f)
                )
            }
        }
    }
}

@Composable
private fun LiveControlToolbar(
    liveState: LiveSessionState,
    onSelectInputMode: (RemoteInputMode) -> Unit,
    onSendNavigation: (String) -> Unit,
    onOpenTextDialog: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onStopLiveScreen: () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolbarIconButton(
                    icon = if (liveState.inputMode == RemoteInputMode.TAP) Icons.Rounded.TouchApp else Icons.Rounded.Swipe,
                    label = liveState.inputMode.label,
                    active = true,
                    enabled = true,
                    onClick = {
                        val next = if (liveState.inputMode == RemoteInputMode.TAP) RemoteInputMode.SWIPE else RemoteInputMode.TAP
                        onSelectInputMode(next)
                    }
                )
                ToolbarIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    label = "Back",
                    active = false,
                    enabled = liveState.controlApproved,
                    onClick = { onSendNavigation("BACK") }
                )
                ToolbarIconButton(
                    icon = Icons.Rounded.Home,
                    label = "Home",
                    active = false,
                    enabled = liveState.controlApproved,
                    onClick = { onSendNavigation("HOME") }
                )
                ToolbarIconButton(
                    icon = Icons.Rounded.Apps,
                    label = "Recents",
                    active = false,
                    enabled = liveState.controlApproved,
                    onClick = { onSendNavigation("RECENTS") }
                )
                ToolbarIconButton(
                    icon = Icons.Rounded.Keyboard,
                    label = "Teks",
                    active = false,
                    enabled = liveState.controlApproved,
                    onClick = onOpenTextDialog
                )
                ToolbarIconButton(
                    icon = if (liveState.isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    label = if (liveState.isFullscreen) "Normal" else "Penuh",
                    active = liveState.isFullscreen,
                    enabled = true,
                    onClick = onToggleFullscreen
                )
            }

            Button(
                onClick = onStopLiveScreen,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NexusColors.RoseAlert,
                    contentColor = Color.White
                )
            ) {
                Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Hentikan Sesi Live Screen", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) NexusColors.CyanAccent.copy(alpha = 0.2f) else NexusColors.InnerSurface
            )
            .border(
                1.dp,
                if (active) NexusColors.CyanAccent.copy(alpha = 0.55f) else Color(0x22FFFFFF),
                RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = when {
                !enabled -> NexusColors.TextMuted.copy(alpha = 0.45f)
                active -> NexusColors.CyanAccent
                else -> NexusColors.TextPrimary
            },
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = when {
                !enabled -> NexusColors.TextMuted.copy(alpha = 0.45f)
                active -> NexusColors.CyanAccent
                else -> NexusColors.TextMuted
            },
            maxLines = 1
        )
    }
}

@Composable
private fun StatusDotPill(status: LiveSessionStatus) {
    val color = when (status) {
        LiveSessionStatus.STREAMING, LiveSessionStatus.CONNECTED -> NexusColors.EmeraldOk
        LiveSessionStatus.WAITING_APPROVAL, LiveSessionStatus.CONNECTING, LiveSessionStatus.RECONNECTING -> NexusColors.AmberWarn
        LiveSessionStatus.REJECTED, LiveSessionStatus.ERROR, LiveSessionStatus.DISCONNECTED -> NexusColors.RoseAlert
        LiveSessionStatus.IDLE, LiveSessionStatus.STOPPED -> NexusColors.TextMuted
    }
    Row(
        modifier = Modifier
            .background(color.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(modifier = Modifier.size(7.dp).background(color, CircleShape))
        Text(status.label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun MiniInfoBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(999.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

@Composable
private fun HudMetricBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(NexusColors.InnerSurface, RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, fontSize = 10.sp, color = NexusColors.TextMuted, maxLines = 1)
    }
}
