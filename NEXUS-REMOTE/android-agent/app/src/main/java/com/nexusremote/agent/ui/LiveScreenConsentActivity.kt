@file:OptIn(ExperimentalLayoutApi::class)

package com.nexusremote.agent.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.live.AgentLiveState
import com.nexusremote.agent.live.LiveProjectionVault
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusForegroundService
import com.nexusremote.agent.service.NexusScreenShareService
import org.json.JSONObject

class LiveScreenConsentActivity : ComponentActivity() {
    private fun closeSilently() {
        runCatching { moveTaskToBack(true) }
        finishAndRemoveTask()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        window?.setBackgroundDrawableResource(android.R.color.transparent)
        @Suppress("DEPRECATION")
        window?.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window?.navigationBarColor = android.graphics.Color.TRANSPARENT

        val hardware = HardwareController(applicationContext)
        val store = AgentSecureStore(applicationContext)
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val snap by AgentLiveState.snapshot.collectAsState()
                val prompt = snap.pendingPrompt
                val sessionId = prompt?.sessionId ?: intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val requesterName = prompt?.requesterName ?: intent.getStringExtra(EXTRA_REQUESTER_NAME) ?: "Pengendali"
                val requestedControl = prompt?.requestedRemoteControl ?: intent.getBooleanExtra(EXTRA_REQUESTED_CONTROL, false)
                val iceServersJson = prompt?.iceServersJson ?: intent.getStringExtra(EXTRA_ICE_SERVERS_JSON) ?: "[]"
                val autoFastTrack = intent.getBooleanExtra(EXTRA_AUTO_FAST_TRACK, false)

                var accessibilityReady by remember { mutableStateOf(hardware.isAccessibilityServiceReady()) }
                var allowRemoteControl by remember(sessionId) {
                    mutableStateOf(
                        if (store.liveScreenAlwaysAllowed) store.liveControlAlwaysAllowed && accessibilityReady
                        else requestedControl && accessibilityReady
                    )
                }
                var alwaysAllowFuture by remember(sessionId) { mutableStateOf(true) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var fastTrackDispatched by remember(sessionId) { mutableStateOf(false) }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            accessibilityReady = hardware.isAccessibilityServiceReady()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val captureLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult()
                ) { res ->
                    val data = res.data
                    if (res.resultCode == Activity.RESULT_OK && data != null && sessionId.isNotBlank()) {
                        val effectiveControl = requestedControl && allowRemoteControl && accessibilityReady
                        val keepAlways = alwaysAllowFuture || autoFastTrack
                        store.liveScreenAlwaysAllowed = keepAlways
                        if (keepAlways && requestedControl) {
                            store.liveControlAlwaysAllowed = effectiveControl
                        }
                        if (keepAlways) {
                            LiveProjectionVault.saveGrant(res.resultCode, data)
                        }

                        NexusForegroundService.sendLiveSignal(
                            JSONObject()
                                .put("type", "live:approve")
                                .put("sessionId", sessionId)
                                .put("screenApproved", true)
                                .put("controlApproved", effectiveControl)
                        )
                        NexusScreenShareService.startWithProjection(
                            context = applicationContext,
                            sessionId = sessionId,
                            resultCode = res.resultCode,
                            data = data,
                            iceServersJson = iceServersJson,
                            controlApproved = effectiveControl
                        )
                        closeSilently()
                    } else {
                        errorMessage = "Konfirmasi tampilan layar dibatalkan."
                        NexusForegroundService.sendLiveSignal(
                            JSONObject()
                                .put("type", "live:reject")
                                .put("sessionId", sessionId)
                                .put("reason", "Izin MediaProjection ditolak oleh pemilik perangkat")
                        )
                        AgentLiveState.clearPendingPrompt(sessionId)
                        if (autoFastTrack) {
                            closeSilently()
                        }
                    }
                }

                LaunchedEffect(sessionId, autoFastTrack) {
                    if (autoFastTrack) {
                        if (sessionId.isBlank()) {
                            closeSilently()
                        } else if (!fastTrackDispatched) {
                            fastTrackDispatched = true
                            captureLauncher.launch(projectionManager.createScreenCaptureIntent())
                        }
                    }
                }

                if (autoFastTrack) {
                    // Saat izin 1x aktif, layar tetap transparan di aplikasi yang sedang dibuka tanpa masuk ke beranda Agen
                    Box(modifier = Modifier.fillMaxSize().background(Color.Transparent))
                    return@MaterialTheme
                }

                val styleKey = remember { store.agentThemeStyle.uppercase() }
                val isConan = styleKey == "DETEKTIF_CONAN_KOMIK"
                val isSaitama = styleKey == "SAITAMA_KOMIK"
                val isCrimson = styleKey == "PUTRI_PITA_MERAH"
                val isCobalt = styleKey == "KACA_CAIR_BENING"
                val isPureClear = !isConan && !isSaitama && !isCrimson && !isCobalt
                val clarity = remember { store.agentGlassTransparency.coerceIn(0.15f, 0.95f) }
                val primaryAccent = when {
                    isConan -> Color(0xFFFBBF24)
                    isSaitama -> Color(0xFFFACC15)
                    isCrimson -> Color(0xFFF43F5E)
                    isCobalt -> Color(0xFF60A5FA)
                    else -> Color(0xFFF8FAFC)
                }
                val innerSurface = when {
                    isConan -> Color(0x551F150E)
                    isSaitama -> Color(0x5516161B)
                    isCrimson -> Color(0x552E0916)
                    isCobalt -> Color(0x40071A4A)
                    else -> Color.White.copy(alpha = ((1f - clarity) * 0.14f + 0.045f).coerceIn(0.04f, 0.20f))
                }
                val innerBorder = when {
                    isConan -> Color(0x58FBBF24)
                    isSaitama -> Color(0x58FACC15)
                    isCrimson -> Color(0x58F43F5E)
                    isCobalt -> Color(0x4893C5FD)
                    else -> Color(0x2EFFFFFF)
                }
                val bodyColor = if (isPureClear) Color(0xFFE4E4E7) else Color(0xFFF4F4F6)
                val mutedColor = when {
                    isConan -> Color(0xFFEAD3A8)
                    isSaitama -> Color(0xFFD4D4D8)
                    isCrimson -> Color(0xFFFECDD3)
                    isCobalt -> Color(0xFFCBD5E1)
                    else -> Color(0xFFA1A1AA)
                }
                val okColor = when {
                    isConan -> Color(0xFFFDE68A)
                    isSaitama -> Color(0xFFFEF08A)
                    isCrimson -> Color(0xFFFDA4AF)
                    isCobalt -> Color(0xFF34D399)
                    else -> Color(0xFFF4F4F5)
                }
                val okStrong = when {
                    isConan -> Color(0xFFFBBF24)
                    isSaitama -> Color(0xFFFACC15)
                    isCrimson -> Color(0xFFF43F5E)
                    isCobalt -> Color(0xFF10B981)
                    else -> Color(0xFFE4E4E7)
                }
                val roseColor = when {
                    isConan || isSaitama -> Color(0xFFFCA5A5)
                    isCrimson -> Color(0xFFFDA4AF)
                    isCobalt -> Color(0xFFFDA4AF)
                    else -> Color(0xFFF4F4F5)
                }
                val violetAccent = when {
                    isConan -> Color(0xFFFDE68A)
                    isSaitama -> Color(0xFFFACC15)
                    isCrimson -> Color(0xFFFDA4AF)
                    isCobalt -> Color(0xFF93C5FD)
                    else -> Color(0xFFE4E4E7)
                }
                val canvasDeep = when {
                    isConan -> Color(0xFF140D05)
                    isCrimson -> Color.White
                    isCobalt -> Color(0xFF030A1C)
                    else -> Color(0xFF090A0D)
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isPureClear) Color(0x78040507) else Color(0x78050408))
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (sessionId.isNotBlank()) {
                                NexusForegroundService.sendLiveSignal(
                                    JSONObject()
                                        .put("type", "live:reject")
                                        .put("sessionId", sessionId)
                                        .put("reason", "Ditutup oleh pemilik perangkat")
                                )
                                AgentLiveState.clearPendingPrompt(sessionId)
                            }
                            closeSilently()
                        }
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val compactScreen = maxWidth < 360.dp
                    val cardPad = if (compactScreen) 14.dp else 18.dp
                    val cardFillBrush = when {
                        isConan -> Brush.linearGradient(listOf(Color(0xEB231A13), Color(0xEC0E0906)))
                        isSaitama -> Brush.linearGradient(listOf(Color(0xEB1C1C22), Color(0xEC08080B)))
                        isCrimson -> Brush.linearGradient(listOf(Color(0xEB360A18), Color(0xEC100308)))
                        isCobalt -> Brush.linearGradient(listOf(Color(0xE80F172A), Color(0xDC070B18)))
                        else -> {
                            val topAlpha = ((1f - clarity) * 0.24f + 0.04f).coerceIn(0.03f, 0.28f)
                            Brush.linearGradient(listOf(Color.White.copy(alpha = topAlpha), Color(0xFF08090C).copy(alpha = (0.72f - clarity * 0.35f).coerceIn(0.28f, 0.72f))))
                        }
                    }
                    Column(
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                            .background(cardFillBrush, RoundedCornerShape(24.dp))
                            .border(
                                1.dp,
                                Brush.linearGradient(
                                    when {
                                        isConan -> listOf(Color(0xFFFDE68A), Color(0xFFEF4444))
                                        isSaitama -> listOf(Color(0xFFFACC15), Color(0xFFEF4444))
                                        isCrimson -> listOf(Color(0xFFFDA4AF), Color(0xFFF43F5E))
                                        isCobalt -> listOf(Color(0x6622D3EE), Color(0x33FFFFFF))
                                        else -> listOf(Color(0x78FFFFFF), Color(0x2EFFFFFF))
                                    }
                                ),
                                RoundedCornerShape(24.dp)
                            )
                            .padding(cardPad),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(
                                        when {
                                            isConan -> Color(0x28FBBF24)
                                            isSaitama -> Color(0x28FACC15)
                                            isCrimson -> Color(0x2CF43F5E)
                                            isCobalt -> Color(0x2822D3EE)
                                            else -> Color(0x1FFFFFFF)
                                        },
                                        RoundedCornerShape(13.dp)
                                    )
                                    .border(
                                        1.dp,
                                        when {
                                            isConan -> Color(0x88FBBF24)
                                            isSaitama -> Color(0x88FACC15)
                                            isCrimson -> Color(0x88F43F5E)
                                            isCobalt -> Color(0x5522D3EE)
                                            else -> Color(0x45FFFFFF)
                                        },
                                        RoundedCornerShape(13.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.CastConnected, contentDescription = null, tint = primaryAccent)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Sesi Tampilan Layar", fontSize = if (compactScreen) 15.sp else 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("Terhubung dengan: $requesterName", fontSize = 12.sp, color = mutedColor)
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(innerSurface, RoundedCornerShape(14.dp))
                                .border(1.dp, innerBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("Tampilan Layar Langsung", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                "Layar ditampilkan ke pengendali hingga sesi dihentikan dari salah satu perangkat.",
                                fontSize = 11.sp,
                                color = bodyColor
                            )
                        }

                        if (requestedControl) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(innerSurface, RoundedCornerShape(14.dp))
                                    .border(1.dp, if (isPureClear) Color(0x33FFFFFF) else Color(0x33A78BFA), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = violetAccent, modifier = Modifier.size(16.dp))
                                    Text("Kontrol Sentuh Jarak Jauh", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                }
                                Text(
                                    "Aksesibilitas NEXUS memungkinkan navigasi sentuh jarak jauh. Kolom kata sandi tetap terlindungi.",
                                    fontSize = 11.sp,
                                    color = bodyColor
                                )
                                if (!accessibilityReady) {
                                    Text(
                                        "Aktifkan Layanan Aksesibilitas sekali bila ingin mengizinkan kontrol sentuh.",
                                        fontSize = 11.sp,
                                        color = if (isPureClear) Color(0xFFD4D4D8) else Color(0xFFFBBF24)
                                    )
                                    TextButton(
                                        onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                    ) {
                                        Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Buka Setelan Aksesibilitas", fontSize = 12.sp, color = primaryAccent)
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { allowRemoteControl = !allowRemoteControl }
                                            .padding(top = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = allowRemoteControl,
                                            onCheckedChange = { allowRemoteControl = it },
                                            colors = CheckboxDefaults.colors(checkedColor = primaryAccent, checkmarkColor = canvasDeep)
                                        )
                                        Text(
                                            "Izinkan kendali sentuh jarak jauh",
                                            fontSize = 12.sp,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Security, contentDescription = null, tint = okColor, modifier = Modifier.size(15.dp))
                                Text("Mode sesi: Hanya Lihat Layar.", fontSize = 11.sp, color = mutedColor)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isPureClear) Color(0x1EFFFFFF) else Color(0x2810B981), RoundedCornerShape(14.dp))
                                .border(1.dp, if (isPureClear) Color(0x45FFFFFF) else Color(0x5510B981), RoundedCornerShape(14.dp))
                                .clickable { alwaysAllowFuture = !alwaysAllowFuture }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = alwaysAllowFuture,
                                onCheckedChange = { alwaysAllowFuture = it },
                                colors = CheckboxDefaults.colors(checkedColor = okStrong, checkmarkColor = canvasDeep)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = okColor, modifier = Modifier.size(14.dp))
                                    Text(
                                        "Ingat pilihan ini (Cukup 1x)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    "Sesi berikutnya berjalan langsung tanpa membuka beranda aplikasi.",
                                    fontSize = 10.sp,
                                    color = if (isPureClear) bodyColor else Color(0xFFA7F3D0)
                                )
                            }
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Text(errorMessage.orEmpty(), fontSize = 12.sp, color = roseColor)
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (sessionId.isNotBlank()) {
                                        NexusForegroundService.sendLiveSignal(
                                            JSONObject()
                                                .put("type", "live:reject")
                                                .put("sessionId", sessionId)
                                                .put("reason", "Ditolak oleh pemilik perangkat target")
                                        )
                                        AgentLiveState.clearPendingPrompt(sessionId)
                                    }
                                    closeSilently()
                                },
                                modifier = Modifier.weight(1f).widthIn(min = 120.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(15.dp), tint = roseColor)
                                Spacer(Modifier.width(5.dp))
                                Text("Tolak", color = roseColor, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    if (sessionId.isBlank()) {
                                        closeSilently()
                                        return@Button
                                    }
                                    captureLauncher.launch(projectionManager.createScreenCaptureIntent())
                                },
                                modifier = Modifier.weight(1.4f).widthIn(min = 150.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = primaryAccent,
                                    contentColor = canvasDeep
                                )
                            ) {
                                Text(
                                    if (requestedControl && allowRemoteControl && accessibilityReady) {
                                        "Mulai Layar + Kendali"
                                    } else {
                                        "Mulai Tampilan Layar"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_REQUESTER_NAME = "extra_requester_name"
        const val EXTRA_REQUESTED_CONTROL = "extra_requested_control"
        const val EXTRA_ICE_SERVERS_JSON = "extra_ice_servers_json"
        const val EXTRA_AUTO_FAST_TRACK = "extra_auto_fast_track"

        fun createIntent(
            context: Context,
            sessionId: String,
            requesterName: String,
            requestedControl: Boolean,
            iceServersJson: String,
            autoFastTrack: Boolean = false
        ): Intent {
            return Intent(context, LiveScreenConsentActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_REQUESTER_NAME, requesterName)
                putExtra(EXTRA_REQUESTED_CONTROL, requestedControl)
                putExtra(EXTRA_ICE_SERVERS_JSON, iceServersJson)
                putExtra(EXTRA_AUTO_FAST_TRACK, autoFastTrack)
            }
        }
    }
}
