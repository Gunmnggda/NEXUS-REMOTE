package com.nexusremote.agent

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusDeviceAdminReceiver
import com.nexusremote.agent.service.NexusForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class AgentMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = AgentSecureStore(applicationContext)
        val hardware = HardwareController(applicationContext)
        val httpClient = OkHttpClient()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var showSplash by remember { mutableStateOf(true) }
                val splashAlpha = remember { Animatable(0f) }

                LaunchedEffect(Unit) {
                    splashAlpha.animateTo(1f, tween(450))
                    delay(850)
                    showSplash = false
                }

                if (showSplash) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0xFF0D2247), Color(0xFF060B18))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.alpha(splashAlpha.value),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = "NEXUS AGENT",
                                tint = Color(0xFF22D3EE),
                                modifier = Modifier.size(56.dp)
                            )
                            Text("NEXUS AGENT", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("Klien Perangkat Target", fontSize = 13.sp, color = Color(0xFF94A3B8))
                        }
                    }
                    return@MaterialTheme
                }

                val scope = rememberCoroutineScope()
                var pairingPin by remember { mutableStateOf("") }
                var deviceName by remember { mutableStateOf(Build.MODEL) }
                var emergencyPin by remember { mutableStateOf("") }
                var isPaired by remember { mutableStateOf(store.deviceId != null) }
                var status by remember {
                    mutableStateOf(if (store.deviceId != null) "Terpasang & Layanan Siap" else "Belum Terhubung")
                }

                val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
                    val raw = result.contents ?: return@rememberLauncherForActivityResult
                    runCatching {
                        val json = JSONObject(raw)
                        val scannedPin = json.optString("pin")
                        if (scannedPin.length == 6) {
                            pairingPin = scannedPin
                            status = "QR Code terbaca · PIN $scannedPin siap dikirim"
                        }
                    }.onFailure {
                        status = "Format QR Code tidak valid"
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF0D2247), Color(0xFF060B18))
                            )
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("NEXUS AGENT", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Status: $status", fontSize = 13.sp, color = Color(0xFF22D3EE))

                    // Izin Transparan Android
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x8A0F172A), RoundedCornerShape(18.dp))
                            .border(1.dp, Color(0x20FFFFFF), RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Izin Perangkat Android (Transparan)", fontWeight = FontWeight.SemiBold, color = Color.White)
                        Text(
                            "Aktifkan izin berikut secara manual di Pengaturan Android agar App Locker dan kendali layar dapat berjalan.",
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Aksesibilitas", maxLines = 1) }

                            OutlinedButton(
                                onClick = {
                                    startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:$packageName")
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Overlay Layar", maxLines = 1) }
                        }

                        OutlinedButton(
                            onClick = {
                                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                    putExtra(
                                        DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                                        ComponentName(this@AgentMainActivity, NexusDeviceAdminReceiver::class.java)
                                    )
                                    putExtra(
                                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                        "Digunakan untuk fitur Kunci Layar jarak jauh dari NEXUS CONTROLLER."
                                    )
                                }
                                startActivity(intent)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Aktifkan Admin Perangkat (Kunci Layar)") }
                    }

                    if (!isPaired) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x8A0F172A), RoundedCornerShape(18.dp))
                                .border(1.dp, Color(0x20FFFFFF), RoundedCornerShape(18.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Hubungkan ke Controller", fontWeight = FontWeight.SemiBold, color = Color.White)
                                TextButton(onClick = {
                                    val opts = ScanOptions().apply {
                                        setPrompt("Pindai QR Code dari NEXUS CONTROLLER")
                                        setBeepEnabled(false)
                                    }
                                    qrLauncher.launch(opts)
                                }) {
                                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pindai QR")
                                }
                            }

                            OutlinedTextField(
                                value = pairingPin,
                                onValueChange = { pairingPin = it.filter(Char::isDigit).take(6) },
                                label = { Text("PIN Pairing 6 Digit") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = deviceName,
                                onValueChange = { deviceName = it },
                                label = { Text("Nama Perangkat") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = emergencyPin,
                                onValueChange = { emergencyPin = it.filter(Char::isDigit).take(8) },
                                label = { Text("PIN Darurat Pemilik (6–8 digit)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    if (pairingPin.length != 6 || emergencyPin.length < 6) {
                                        status = "Masukkan PIN Pairing 6 digit dan PIN Darurat 6–8 digit"
                                        return@Button
                                    }
                                    store.setOfflineEmergencyPin(emergencyPin)
                                    scope.launch {
                                        status = "Mengirim permintaan pairing..."
                                        val result = withContext(Dispatchers.IO) {
                                            val payload = JSONObject()
                                                .put("pin", pairingPin)
                                                .put("deviceName", deviceName)
                                                .put("model", Build.MODEL)
                                                .put("androidVersion", Build.VERSION.RELEASE)
                                                .put("emergencyPin", emergencyPin)
                                                .put("isDeviceOwner", hardware.isDeviceOwner())
                                                .put("apps", hardware.getInstalledAppsJson())
                                                .toString()
                                                .toRequestBody("application/json; charset=utf-8".toMediaType())

                                            val req = Request.Builder()
                                                .url("${BuildConfig.NEXUS_BASE_URL.trimEnd('/')}/api/pairing/agent-request")
                                                .post(payload)
                                                .build()
                                            httpClient.newCall(req).execute().use { res ->
                                                JSONObject(res.body?.string().orEmpty())
                                            }
                                        }
                                        val pId = result.optString("pairingId")
                                        val waitToken = result.optString("waitToken")
                                        if (pId.isBlank()) {
                                            status = result.optString("error", "Permintaan pairing gagal")
                                            return@launch
                                        }
                                        status = "Menunggu persetujuan di NEXUS CONTROLLER..."
                                        repeat(60) {
                                            delay(2000)
                                            val poll = withContext(Dispatchers.IO) {
                                                val req = Request.Builder()
                                                    .url("${BuildConfig.NEXUS_BASE_URL.trimEnd('/')}/api/pairing/status/$pId")
                                                    .header("x-wait-token", waitToken)
                                                    .get()
                                                    .build()
                                                httpClient.newCall(req).execute().use { r ->
                                                    JSONObject(r.body?.string().orEmpty())
                                                }
                                            }
                                            if (poll.optString("status") == "approved") {
                                                store.deviceId = poll.getString("deviceId")
                                                store.agentToken = poll.getString("agentToken")
                                                isPaired = true
                                                ContextCompat.startForegroundService(
                                                    this@AgentMainActivity,
                                                    Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                                                )
                                                status = "Terpasang & Layanan Latar Aktif"
                                                return@launch
                                            }
                                        }
                                        status = "Waktu tunggu pairing habis"
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Hubungkan & Pasangkan Perangkat")
                            }
                        }
                    } else {
                        val locked = store.getLockedPackages()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x8A0F172A), RoundedCornerShape(18.dp))
                                .border(1.dp, Color(0x20FFFFFF), RoundedCornerShape(18.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Aplikasi Terkunci (${locked.size})", fontWeight = FontWeight.SemiBold, color = Color.White)
                            Text(
                                "Aplikasi yang dikunci oleh NEXUS CONTROLLER tidak dapat dibuka kuncinya dari menu ini. Gunakan Controller atau PIN Darurat Pemilik saat membuka aplikasi.",
                                fontSize = 12.sp,
                                color = Color(0xFF94A3B8)
                            )
                            Button(onClick = {
                                ContextCompat.startForegroundService(
                                    this@AgentMainActivity,
                                    Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                                )
                                status = "Layanan Latar Aktif & Terhubung"
                            }) {
                                Text("Aktifkan Layanan Latar")
                            }
                        }
                    }
                }
            }
        }
    }
}
