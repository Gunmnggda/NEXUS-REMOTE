package com.nexusremote.agent

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusAccessibilityService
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
                                contentDescription = "NEXUS AGEN",
                                tint = Color(0xFF22D3EE),
                                modifier = Modifier.size(56.dp)
                            )
                            Text("NEXUS AGEN", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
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

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { /* User choice respected transparently */ }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@AgentMainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    if (store.deviceId != null && store.agentToken != null) {
                        ContextCompat.startForegroundService(
                            this@AgentMainActivity,
                            Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                        )
                    }
                }

                val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
                    val raw = result.contents ?: return@rememberLauncherForActivityResult
                    runCatching {
                        val json = JSONObject(raw)
                        val scannedPin = json.optString("pin")
                        val scannedUrl = json.optString("serverUrl")
                        if (scannedPin.length == 6) {
                            pairingPin = scannedPin
                            if (scannedUrl.startsWith("https://")) {
                                store.serverBaseUrl = scannedUrl
                            }
                            status = "Kode QR terbaca · PIN $scannedPin siap dikirim"
                        } else {
                            status = "Kode QR tidak memiliki PIN 6 digit yang valid"
                        }
                    }.onFailure {
                        status = "Format Kode QR tidak valid"
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                val dpm = remember { getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager }
                var accessibilityActive by remember { mutableStateOf(isAccessibilityEnabled()) }
                var overlayActive by remember { mutableStateOf(Settings.canDrawOverlays(this@AgentMainActivity)) }
                var adminActive by remember {
                    mutableStateOf(
                        dpm.isAdminActive(ComponentName(this@AgentMainActivity, NexusDeviceAdminReceiver::class.java))
                    )
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            accessibilityActive = isAccessibilityEnabled()
                            overlayActive = Settings.canDrawOverlays(this@AgentMainActivity)
                            adminActive = dpm.isAdminActive(
                                ComponentName(this@AgentMainActivity, NexusDeviceAdminReceiver::class.java)
                            )
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                    Text("NEXUS AGEN", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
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
                            "Aksesibilitas: ${if (accessibilityActive) "Aktif" else "Belum Aktif"} · Tampil di Atas: ${if (overlayActive) "Aktif" else "Belum Aktif"} · Admin: ${if (adminActive) "Aktif" else "Belum Aktif"}",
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
                            ) { Text("Tampil di Atas", maxLines = 1) }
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
                                        "Digunakan untuk fitur Kunci Layar jarak jauh dari NEXUS Pengendali."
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
                                Text("Hubungkan ke Pengendali", fontWeight = FontWeight.SemiBold, color = Color.White)
                                TextButton(onClick = {
                                    val opts = ScanOptions().apply {
                                        setPrompt("Pindai Kode QR dari NEXUS Pengendali")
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
                                label = { Text("PIN Pemasangan 6 Digit") },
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
                                        status = "Masukkan PIN Pemasangan 6 digit dan PIN Darurat 6–8 digit"
                                        return@Button
                                    }
                                    store.setOfflineEmergencyPin(emergencyPin)
                                    val activeBaseUrl = (store.serverBaseUrl ?: BuildConfig.NEXUS_BASE_URL).trimEnd('/')
                                    scope.launch {
                                        status = "Mengirim permintaan pemasangan..."
                                        val result = runCatching {
                                            withContext(Dispatchers.IO) {
                                                val payload = JSONObject()
                                                    .put("pin", pairingPin)
                                                    .put("deviceName", deviceName)
                                                    .put("model", Build.MODEL)
                                                    .put("androidVersion", Build.VERSION.RELEASE)
                                                    .put("emergencyPin", emergencyPin)
                                                    .put("isDeviceOwner", hardware.isDeviceOwner())
                                                    .put("hasAccessibilityPermission", accessibilityActive)
                                                    .put("hasOverlayPermission", overlayActive)
                                                    .put("apps", hardware.getInstalledAppsJson())
                                                    .toString()
                                                    .toRequestBody("application/json; charset=utf-8".toMediaType())

                                                val req = Request.Builder()
                                                    .url("$activeBaseUrl/api/pairing/agent-request")
                                                    .post(payload)
                                                    .build()
                                                httpClient.newCall(req).execute().use { res ->
                                                    JSONObject(res.body?.string().orEmpty())
                                                }
                                            }
                                        }.getOrElse {
                                            status = "Gagal menghubungi server: ${it.message}"
                                            return@launch
                                        }

                                        val pId = result.optString("pairingId")
                                        val waitToken = result.optString("waitToken")
                                        if (pId.isBlank()) {
                                            val rawErr = result.optString("error")
                                            status = when (rawErr) {
                                                "Invalid or expired pairing PIN" -> "PIN pemasangan tidak valid atau sudah kedaluwarsa"
                                                "Owner Emergency PIN must be 6 to 8 digits" -> "PIN Darurat Pemilik harus 6 sampai 8 digit angka"
                                                else -> rawErr.ifBlank { "Permintaan pemasangan gagal" }
                                            }
                                            return@launch
                                        }
                                        status = "Menunggu persetujuan di NEXUS Pengendali..."
                                        repeat(60) {
                                            delay(2000)
                                            val poll = runCatching {
                                                withContext(Dispatchers.IO) {
                                                    val req = Request.Builder()
                                                        .url("$activeBaseUrl/api/pairing/status/$pId")
                                                        .header("x-wait-token", waitToken)
                                                        .get()
                                                        .build()
                                                    httpClient.newCall(req).execute().use { r ->
                                                        JSONObject(r.body?.string().orEmpty())
                                                    }
                                                }
                                            }.getOrNull() ?: return@repeat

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
                                            } else if (poll.optString("status") == "rejected") {
                                                status = "Permintaan pemasangan ditolak oleh Pengendali"
                                                return@launch
                                            }
                                        }
                                        status = "Waktu tunggu pemasangan habis"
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
                                "Aplikasi yang dikunci oleh NEXUS Pengendali tidak dapat dibuka kuncinya dari menu ini. Gunakan Pengendali atau PIN Darurat Pemilik saat membuka aplikasi.",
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

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, NexusAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }
}
