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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TouchApp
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.nexusremote.agent.service.NexusForegroundService
import com.nexusremote.agent.service.NexusScreenShareService
import org.json.JSONObject

class LiveScreenConsentActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val hardware = HardwareController(applicationContext)
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                val snap by AgentLiveState.snapshot.collectAsState()
                val prompt = snap.pendingPrompt
                val sessionId = prompt?.sessionId ?: intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val requesterName = prompt?.requesterName ?: intent.getStringExtra(EXTRA_REQUESTER_NAME) ?: "Pengendali"
                val requestedControl = prompt?.requestedRemoteControl ?: intent.getBooleanExtra(EXTRA_REQUESTED_CONTROL, false)
                val iceServersJson = prompt?.iceServersJson ?: intent.getStringExtra(EXTRA_ICE_SERVERS_JSON) ?: "[]"

                var allowRemoteControl by remember(sessionId) { mutableStateOf(false) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var accessibilityReady by remember { mutableStateOf(hardware.isAccessibilityServiceReady()) }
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
                        finish()
                    } else {
                        errorMessage = "Izin tangkapan layar Android dibatalkan."
                        NexusForegroundService.sendLiveSignal(
                            JSONObject()
                                .put("type", "live:reject")
                                .put("sessionId", sessionId)
                                .put("reason", "Izin MediaProjection ditolak oleh pemilik perangkat")
                        )
                        AgentLiveState.clearPendingPrompt(sessionId)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.radialGradient(listOf(Color(0xFF0E2954), Color(0xFF040814))))
                        .statusBarsPadding()
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .background(
                                Brush.linearGradient(listOf(Color(0xD90F172A), Color(0xBA070B18))),
                                RoundedCornerShape(24.dp)
                            )
                            .border(
                                1.dp,
                                Brush.linearGradient(listOf(Color(0x6622D3EE), Color(0x33FFFFFF))),
                                RoundedCornerShape(24.dp)
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .background(Color(0x2822D3EE), RoundedCornerShape(14.dp))
                                    .border(1.dp, Color(0x5522D3EE), RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.CastConnected, contentDescription = null, tint = Color(0xFF22D3EE))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Permintaan Live Screen", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("Dari: $requesterName", fontSize = 12.sp, color = Color(0xFF94A3B8))
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x40020617), RoundedCornerShape(14.dp))
                                .border(1.dp, Color(0x2838BDF8), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("1. Tampilan Layar (MediaProjection)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                "Jika Anda setuju, layar perangkat ini akan ditayangkan secara langsung ke pengendali melalui koneksi terenkripsi WebRTC. Anda dapat menghentikannya kapan saja dari notifikasi atau beranda NEXUS.",
                                fontSize = 11.sp,
                                color = Color(0xFFCBD5E1)
                            )
                        }

                        if (requestedControl) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0x40020617), RoundedCornerShape(14.dp))
                                    .border(1.dp, Color(0x33A78BFA), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = Color(0xFFA78BFA), modifier = Modifier.size(16.dp))
                                    Text("2. Izin Kendali Layar Jarak Jauh (Opsional)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                }
                                Text(
                                    "Layanan Aksesibilitas NEXUS dapat melakukan sentuhan, geser, navigasi (Back/Home/Recents), dan input teks atas izin eksplisit Anda. NEXUS tidak membuka layar kunci otomatis dan memblokir pengisian kolom kata sandi.",
                                    fontSize = 11.sp,
                                    color = Color(0xFFCBD5E1)
                                )
                                if (!accessibilityReady) {
                                    Text(
                                        "Catatan: Layanan Aksesibilitas belum aktif. Aktifkan terlebih dahulu bila ingin mengizinkan kendali sentuh.",
                                        fontSize = 11.sp,
                                        color = Color(0xFFFBBF24)
                                    )
                                    TextButton(
                                        onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                    ) {
                                        Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Buka Setelan Aksesibilitas", fontSize = 12.sp, color = Color(0xFF22D3EE))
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
                                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFF22D3EE))
                                        )
                                        Text(
                                            "Izinkan juga kendali sentuh jarak jauh pada sesi ini",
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
                                Icon(Icons.Rounded.Security, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(15.dp))
                                Text("Mode permintaan saat ini: Hanya Lihat Layar (tanpa kendali sentuh).", fontSize = 11.sp, color = Color(0xFF94A3B8))
                            }
                        }

                        if (!errorMessage.isNullOrBlank()) {
                            Text(errorMessage.orEmpty(), fontSize = 12.sp, color = Color(0xFFFDA4AF))
                        }

                        Button(
                            onClick = {
                                if (sessionId.isBlank()) {
                                    finish()
                                    return@Button
                                }
                                captureLauncher.launch(projectionManager.createScreenCaptureIntent())
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF22D3EE),
                                contentColor = Color(0xFF040814)
                            )
                        ) {
                            Text(
                                if (requestedControl && allowRemoteControl && accessibilityReady) {
                                    "Izinkan Live Screen + Kendali"
                                } else {
                                    "Izinkan Live Screen (Hanya Lihat)"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }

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
                                finish()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFFFDA4AF))
                            Spacer(Modifier.width(6.dp))
                            Text("Tolak Permintaan", color = Color(0xFFFDA4AF), fontWeight = FontWeight.SemiBold)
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

        fun createIntent(
            context: Context,
            sessionId: String,
            requesterName: String,
            requestedControl: Boolean,
            iceServersJson: String
        ): Intent {
            return Intent(context, LiveScreenConsentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_REQUESTER_NAME, requesterName)
                putExtra(EXTRA_REQUESTED_CONTROL, requestedControl)
                putExtra(EXTRA_ICE_SERVERS_JSON, iceServersJson)
            }
        }
    }
}
