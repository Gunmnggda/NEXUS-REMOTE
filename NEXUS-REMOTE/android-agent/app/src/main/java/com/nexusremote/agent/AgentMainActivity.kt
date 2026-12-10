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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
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
import com.nexusremote.agent.service.NexusKeepAliveReceiver
import com.nexusremote.agent.update.AgentAppUpdater
import com.nexusremote.agent.update.AgentUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AgentNavTab(val label: String, val icon: ImageVector) {
    HOME("Beranda", Icons.Rounded.Home),
    PERMISSIONS("Izin", Icons.Rounded.VerifiedUser),
    SECURITY("Keamanan", Icons.Rounded.Security),
    HISTORY("Riwayat", Icons.Rounded.History)
}

class AgentMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = AgentSecureStore(applicationContext)
        val hardware = HardwareController(applicationContext)
        val updater = AgentAppUpdater(applicationContext)
        val httpClient = OkHttpClient()

        fun normalizeServerUrl(input: String): String {
            var cleaned = input.trim().trimEnd('/')
            if (cleaned.isBlank()) return ""
            if (!cleaned.startsWith("http://", ignoreCase = true) && !cleaned.startsWith("https://", ignoreCase = true)) {
                cleaned = if (cleaned.contains(":") && cleaned.first().isDigit()) {
                    "http://$cleaned"
                } else {
                    "https://$cleaned"
                }
            }
            return cleaned.trimEnd('/')
        }

        fun requestBatteryOptimizationExemption() {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            runCatching { startActivity(intent) }.onFailure {
                runCatching {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var showSplash by remember { mutableStateOf(true) }
                val splashAlpha = remember { Animatable(0f) }

                LaunchedEffect(Unit) {
                    splashAlpha.animateTo(1f, tween(340))
                    delay(650)
                    showSplash = false
                }

                if (showSplash) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.radialGradient(listOf(Color(0xFF0E2A5C), Color(0xFF040814)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(240.dp)
                                .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(50.dp) else Modifier)
                                .background(Color(0x3322D3EE), CircleShape)
                        )
                        Column(
                            modifier = Modifier.alpha(splashAlpha.value),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .background(Color(0x2838BDF8), RoundedCornerShape(22.dp))
                                    .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(22.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "NEXUS",
                                    tint = Color(0xFF22D3EE),
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                            Text("NEXUS", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("Layanan Latar & Force Close Otomatis", fontSize = 12.sp, color = Color(0xFF94A3B8))
                        }
                    }
                    return@MaterialTheme
                }

                val scope = rememberCoroutineScope()
                var activeTab by remember { mutableStateOf(AgentNavTab.HOME) }
                var serverUrlDraft by remember {
                    mutableStateOf((store.serverBaseUrl ?: BuildConfig.NEXUS_BASE_URL).trimEnd('/'))
                }
                var pairingPin by remember { mutableStateOf("") }
                var deviceName by remember { mutableStateOf(Build.MODEL) }
                var emergencyPin by remember { mutableStateOf("") }
                var isPaired by remember { mutableStateOf(store.deviceId != null) }
                var status by remember {
                    mutableStateOf(if (store.deviceId != null) "Terpasang & Berjalan di Latar" else "Siap Dipasangkan ke Pengendali")
                }

                var accessibilityReady by remember { mutableStateOf(hardware.isAccessibilityServiceReady()) }
                var accessibilityInSettings by remember { mutableStateOf(hardware.isAccessibilityEnabledInSettings()) }
                var batteryExempted by remember { mutableStateOf(hardware.isIgnoringBatteryOptimizations()) }
                var overlayActive by remember { mutableStateOf(hardware.canDrawOverlays()) }
                var adminActive by remember { mutableStateOf(hardware.isAdminActive()) }
                var isDeviceOwner by remember { mutableStateOf(hardware.isDeviceOwner()) }
                var socketConnected by remember { mutableStateOf(NexusForegroundService.isSocketConnected) }
                var lockedPackages by remember { mutableStateOf(store.getLockedPackages().toList()) }
                var enforcementMode by remember { mutableStateOf(hardware.getEnforcementMode()) }
                var activityLogs by remember { mutableStateOf(store.getActivityLogs()) }

                var showModeDetails by remember { mutableStateOf(false) }

                // Buka Kunci Darurat Luring langsung dari tab Keamanan
                var emergencyUnlockPinInput by remember { mutableStateOf("") }
                var emergencyUnlockStatus by remember { mutableStateOf<String?>(null) }

                // State Auto-Updater
                var updateChecking by remember { mutableStateOf(false) }
                var availableUpdate by remember { mutableStateOf<AgentUpdateInfo?>(null) }
                var updateDownloadPct by remember { mutableStateOf<Int?>(null) }
                var readyUpdateApk by remember { mutableStateOf<File?>(null) }
                var needsInstallPermission by remember { mutableStateOf(false) }
                var updateStatusText by remember { mutableStateOf<String?>(null) }

                fun startDownloadAndInstall(info: AgentUpdateInfo, autoLaunch: Boolean) {
                    val existing = readyUpdateApk
                    if (existing != null && updater.isValidApkArchive(existing)) {
                        if (!updater.canInstallPackages()) {
                            needsInstallPermission = true
                            updateStatusText = "Pembaruan v${info.versionName} siap. Izinkan pemasangan aplikasi terlebih dahulu."
                        } else {
                            needsInstallPermission = false
                            updater.launchInstaller(existing)
                            updateStatusText = "Pemasang dibuka untuk memperbarui ke v${info.versionName}."
                        }
                        return
                    }
                    scope.launch {
                        updateDownloadPct = 0
                        updateStatusText = "Mengunduh pembaruan v${info.versionName}..."
                        updater.downloadApk(info.downloadUrl) { pct ->
                            updateDownloadPct = pct
                            updateStatusText = "Mengunduh pembaruan v${info.versionName} ($pct%)..."
                        }.onSuccess { apk ->
                            updateDownloadPct = null
                            readyUpdateApk = apk
                            if (!updater.canInstallPackages()) {
                                needsInstallPermission = true
                                updateStatusText = "Pembaruan v${info.versionName} siap. Izinkan pemasangan aplikasi agar tidak gagal pasang."
                            } else {
                                needsInstallPermission = false
                                if (autoLaunch) {
                                    updater.launchInstaller(apk)
                                    updateStatusText = "Pemasang dibuka untuk memperbarui ke v${info.versionName}."
                                }
                            }
                        }.onFailure { err ->
                            updateDownloadPct = null
                            updateStatusText = err.message ?: "Gagal mengunduh pembaruan."
                        }
                    }
                }

                fun runUpdateCheck(autoDownload: Boolean) {
                    scope.launch {
                        updateChecking = true
                        if (!autoDownload) updateStatusText = "Memeriksa versi APK terbaru..."
                        updater.checkForUpdate()
                            .onSuccess { info ->
                                updateChecking = false
                                availableUpdate = info
                                if (info == null) {
                                    if (!autoDownload) {
                                        updateStatusText = "NEXUS sudah menggunakan versi terbaru (${BuildConfig.VERSION_NAME})."
                                    }
                                } else {
                                    updateStatusText = "Pembaruan otomatis tersedia: v${info.versionName} (Build ${info.versionCode})"
                                    if (autoDownload) {
                                        startDownloadAndInstall(info, autoLaunch = true)
                                    }
                                }
                            }
                            .onFailure { err ->
                                updateChecking = false
                                if (!autoDownload) {
                                    updateStatusText = err.message ?: "Gagal memeriksa pembaruan."
                                }
                            }
                    }
                }

                fun refreshAgentState() {
                    accessibilityReady = hardware.isAccessibilityServiceReady()
                    accessibilityInSettings = hardware.isAccessibilityEnabledInSettings()
                    batteryExempted = hardware.isIgnoringBatteryOptimizations()
                    overlayActive = hardware.canDrawOverlays()
                    adminActive = hardware.isAdminActive()
                    isDeviceOwner = hardware.isDeviceOwner()
                    socketConnected = NexusForegroundService.isSocketConnected
                    lockedPackages = store.getLockedPackages().toList()
                    enforcementMode = hardware.getEnforcementMode()
                    isPaired = store.deviceId != null
                    activityLogs = store.getActivityLogs()
                }

                LaunchedEffect(Unit) {
                    runUpdateCheck(autoDownload = true)
                    if (store.deviceId != null && store.agentToken != null) {
                        ContextCompat.startForegroundService(
                            this@AgentMainActivity,
                            Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                        )
                        NexusKeepAliveReceiver.scheduleNextCheck(applicationContext)
                    }
                    while (isActive) {
                        refreshAgentState()
                        delay(1500)
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            refreshAgentState()
                            NexusForegroundService.notifyEnforcementStateChanged()

                            val apk = readyUpdateApk
                            val info = availableUpdate
                            if (needsInstallPermission && apk != null && info != null && updater.canInstallPackages()) {
                                needsInstallPermission = false
                                updater.launchInstaller(apk)
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
                    val raw = result.contents ?: return@rememberLauncherForActivityResult
                    runCatching {
                        val json = JSONObject(raw)
                        val scannedPin = json.optString("pin")
                        val scannedUrl = json.optString("serverUrl")
                        if (scannedPin.length == 6) {
                            pairingPin = scannedPin
                            if (scannedUrl.startsWith("http://") || scannedUrl.startsWith("https://")) {
                                val normalized = scannedUrl.trimEnd('/')
                                store.serverBaseUrl = normalized
                                serverUrlDraft = normalized
                            }
                            status = "Kode QR terbaca · PIN $scannedPin siap dikirim"
                        } else {
                            status = "Kode QR tidak memiliki PIN 6 digit yang valid"
                        }
                    }.onFailure {
                        status = "Format Kode QR tidak valid"
                    }
                }

                val coreReadyCount = (if (accessibilityReady || isDeviceOwner) 1 else 0) +
                    (if (batteryExempted) 1 else 0)
                val readinessProgress by animateFloatAsState(
                    targetValue = (coreReadyCount / 2f).coerceIn(0f, 1f),
                    animationSpec = tween(400),
                    label = "readiness"
                )
                val lockerReady = isDeviceOwner || accessibilityReady
                val fullyOptimized = lockerReady && batteryExempted

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF0E2954), Color(0xFF060B18), Color(0xFF03060E))
                            )
                        )
                ) {
                    val compactScreen = maxWidth < 360.dp
                    val horizontalPad = if (compactScreen) 12.dp else 16.dp
                    val cardPad = if (compactScreen) 13.dp else 16.dp

                    Box(
                        modifier = Modifier
                            .size(260.dp)
                            .align(Alignment.TopEnd)
                            .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(64.dp) else Modifier)
                            .background(Color(0x2822D3EE), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(240.dp)
                            .align(Alignment.BottomStart)
                            .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(64.dp) else Modifier)
                            .background(Color(0x228B5CF6), CircleShape)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .imePadding(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 580.dp)
                        ) {
                            // 1. Floating Liquid Glass Header
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPad, vertical = 10.dp)
                                    .background(
                                        Brush.linearGradient(listOf(Color(0xCC0F172A), Color(0x9E070B18))),
                                        RoundedCornerShape(22.dp)
                                    )
                                    .border(
                                        1.dp,
                                        Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x3338BDF8))),
                                        RoundedCornerShape(22.dp)
                                    )
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .background(Color(0x2838BDF8), RoundedCornerShape(12.dp))
                                            .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFF22D3EE), modifier = Modifier.size(20.dp))
                                    }
                                    Column {
                                        Text(
                                            text = if (fullyOptimized) "NEXUS · ${activeTab.label}" else "NEXUS · Aktivasi Izin Wajib",
                                            fontSize = if (compactScreen) 15.sp else 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (fullyOptimized) status else "Aktifkan 2 izin wajib sebelum masuk ke NEXUS",
                                            fontSize = 11.sp,
                                            color = Color(0xFF94A3B8),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .background(
                                            if (!fullyOptimized) Color(0x28FB7185) else if (socketConnected) Color(0x2810B981) else Color(0x28F59E0B),
                                            RoundedCornerShape(999.dp)
                                        )
                                        .border(
                                            1.dp,
                                            if (!fullyOptimized) Color(0x66FB7185) else if (socketConnected) Color(0x6610B981) else Color(0x66F59E0B),
                                            RoundedCornerShape(999.dp)
                                        )
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = if (!fullyOptimized) {
                                            "Izin $coreReadyCount/2"
                                        } else if (socketConnected) {
                                            "Terhubung"
                                        } else if (isPaired) {
                                            "Menyambung"
                                        } else {
                                            "Siaga"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (!fullyOptimized) Color(0xFFFDA4AF) else if (socketConnected) Color(0xFF34D399) else Color(0xFFFBBF24)
                                    )
                                }
                            }

                            if (!fullyOptimized) {
                                // Gerbang Izin Wajib sebelum masuk ke dashboard utama NEXUS
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState())
                                        .padding(start = horizontalPad, end = horizontalPad, top = 4.dp, bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    AgentGlassCard(accent = Color(0xFFFB7185), cardPadding = cardPad) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = Color(0xFF22D3EE))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    "Wajib Aktifkan Izin Terlebih Dahulu",
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                                Text(
                                                    "Agar fitur pengunci otomatis (Force Close) dan layanan latar NEXUS bekerja penuh, aktifkan 2 izin di bawah sebelum masuk.",
                                                    fontSize = 12.sp,
                                                    color = Color(0xFFCBD5E1)
                                                )
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(8.dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(Color(0x22FFFFFF))
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(readinessProgress)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(
                                                        Brush.horizontalGradient(listOf(Color(0xFFFB7185), Color(0xFF22D3EE)))
                                                    )
                                            )
                                        }

                                        Text(
                                            text = "Progres aktivasi: $coreReadyCount dari 2 izin wajib aktif",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF22D3EE)
                                        )
                                    }

                                    AgentGlassCard(cardPadding = cardPad) {
                                        PermissionGuideCard(
                                            icon = Icons.Rounded.AccessibilityNew,
                                            title = "1. Layanan Aksesibilitas (Force Close)",
                                            priorityLabel = "WAJIB MASUK",
                                            priorityColor = Color(0xFFFB7185),
                                            granted = lockerReady,
                                            description = if (accessibilityInSettings && !lockerReady) {
                                                "Sakelar aktif di setelan tetapi layanan sistem belum merespons. Matikan lalu aktifkan ulang layanan NEXUS."
                                            } else {
                                                "Mendeteksi aplikasi terkunci yang dibuka lalu otomatis menutupnya kembali ke layar utama."
                                            },
                                            howToEnable = "Ketuk tombol -> Aplikasi Terpasang / Unduhan -> NEXUS Penjaga Kunci Aplikasi -> Aktifkan.",
                                            actionLabel = if (lockerReady) "Aksesibilitas Sudah Aktif" else "Aktifkan Aksesibilitas Sekarang",
                                            onAction = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                        )

                                        PermissionGuideCard(
                                            icon = Icons.Rounded.BatterySaver,
                                            title = "2. Berjalan Terus di Latar Belakang",
                                            priorityLabel = "WAJIB MASUK",
                                            priorityColor = Color(0xFF22D3EE),
                                            granted = batteryExempted,
                                            description = "Membebaskan NEXUS dari pembatasan hemat baterai agar tetap terhubung ke NEXUS REMOTE secara persisten.",
                                            howToEnable = "Ketuk tombol lalu pilih 'Izinkan' pada dialog sistem Android.",
                                            actionLabel = if (batteryExempted) "Latar Belakang Sudah Aktif" else "Izinkan Berjalan di Latar Belakang",
                                            onAction = { requestBatteryOptimizationExemption() }
                                        )

                                        Button(
                                            onClick = { refreshAgentState() },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF22D3EE),
                                                contentColor = Color(0xFF040814)
                                            )
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Periksa & Lanjutkan ke NEXUS", fontWeight = FontWeight.Bold)
                                        }
                                    }

                                    AgentGlassCard(cardPadding = cardPad) {
                                        Text(
                                            text = "NEXUS · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "Dikembangkan oleh Gunn Manggda · Halaman utama otomatis terbuka setelah 2 izin wajib di atas berstatus AKTIF.",
                                            fontSize = 11.sp,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                }
                            } else {
                            // 2. Konten Tab Utama (Rapi, Terpisah per Panel, Tidak Menumpuk)
                            AnimatedContent(
                                targetState = activeTab,
                                transitionSpec = {
                                    val ease = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                                    fadeIn(tween(220, easing = ease)).togetherWith(fadeOut(tween(150)))
                                },
                                label = "agent_tab_content",
                                modifier = Modifier.weight(1f)
                            ) { tab ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(start = horizontalPad, end = horizontalPad, top = 4.dp, bottom = 108.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Banner Pembaruan Otomatis jika tersedia
                                    AnimatedVisibility(
                                        visible = availableUpdate != null,
                                        enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                                        exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                                    ) {
                                        val info = availableUpdate
                                        if (info != null) {
                                            AgentGlassCard(accent = Color(0xFF10B981), cardPadding = cardPad) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = Color(0xFF34D399))
                                                    Text(
                                                        text = "Pembaruan APK Tersedia: v${info.versionName}",
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        fontSize = 14.sp
                                                    )
                                                }
                                                if (!updateStatusText.isNullOrBlank()) {
                                                    Text(updateStatusText.orEmpty(), fontSize = 11.sp, color = Color(0xFFCBD5E1))
                                                }
                                                Button(
                                                    onClick = {
                                                        if (needsInstallPermission) {
                                                            updater.openInstallPermissionSettings()
                                                        } else {
                                                            startDownloadAndInstall(info, autoLaunch = true)
                                                        }
                                                    },
                                                    enabled = updateDownloadPct == null,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = if (needsInstallPermission) Color(0xFFFBBF24) else Color(0xFF34D399),
                                                        contentColor = Color(0xFF040814)
                                                    )
                                                ) {
                                                    Text(
                                                        text = when {
                                                            needsInstallPermission -> "Izinkan Pemasangan Aplikasi"
                                                            updateDownloadPct != null -> "Mengunduh $updateDownloadPct%"
                                                            else -> "Pasang Pembaruan v${info.versionName}"
                                                        },
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    when (tab) {
                                        AgentNavTab.HOME -> {
                                            // Ringkasan Status Agen & Latar Belakang
                                            AgentGlassCard(
                                                accent = if (fullyOptimized) Color(0xFF10B981) else Color(0xFFF59E0B),
                                                cardPadding = cardPad
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = if (fullyOptimized) {
                                                                "Agen Siap & Tetap Aktif di Latar"
                                                            } else if (lockerReady) {
                                                                "Force Close Aktif · Optimalkan Latar"
                                                            } else {
                                                                "Lengkapi Izin Agen ($coreReadyCount/2)"
                                                            },
                                                            fontSize = 15.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White
                                                        )
                                                        Text(
                                                            text = if (fullyOptimized) {
                                                                "Kunci otomatis menutup paksa aplikasi & layanan latar terlindungi."
                                                            } else {
                                                                "Buka tab Izin untuk mengaktifkan Aksesibilitas & Bebas Penghemat Baterai."
                                                            },
                                                            fontSize = 11.sp,
                                                            color = Color(0xFFCBD5E1)
                                                        )
                                                    }
                                                    StatusChipBadge(
                                                        text = when (enforcementMode) {
                                                            "DEVICE_OWNER_SUSPEND" -> "Device Owner"
                                                            "ACCESSIBILITY_OVERLAY" -> "Force Close"
                                                            else -> "Perlu Izin"
                                                        },
                                                        bgColor = if (lockerReady) Color(0x2410B981) else Color(0x24F59E0B),
                                                        textColor = if (lockerReady) Color(0xFF34D399) else Color(0xFFFBBF24)
                                                    )
                                                }

                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(8.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .background(Color(0x22FFFFFF))
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxHeight()
                                                            .fillMaxWidth(readinessProgress)
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(
                                                                Brush.horizontalGradient(
                                                                    if (fullyOptimized) {
                                                                        listOf(Color(0xFF22D3EE), Color(0xFF10B981))
                                                                    } else {
                                                                        listOf(Color(0xFFF59E0B), Color(0xFF38BDF8))
                                                                    }
                                                                )
                                                            )
                                                    )
                                                }

                                                if (compactScreen) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        QuickMiniStat(
                                                            label = "Force Close",
                                                            value = if (lockerReady) "Siap" else "Belum Aktif",
                                                            color = if (lockerReady) Color(0xFF34D399) else Color(0xFFFBBF24),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                        QuickMiniStat(
                                                            label = "Layanan Latar",
                                                            value = if (batteryExempted) "Bebas Hemat Daya" else "Bisa Terhenti",
                                                            color = if (batteryExempted) Color(0xFF22D3EE) else Color(0xFFFBBF24),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                        QuickMiniStat(
                                                            label = "Aplikasi Terkunci",
                                                            value = "${lockedPackages.size} Aplikasi",
                                                            color = Color(0xFFA78BFA),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                } else {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        QuickMiniStat(
                                                            label = "Force Close",
                                                            value = if (lockerReady) "Siap" else "Nonaktif",
                                                            color = if (lockerReady) Color(0xFF34D399) else Color(0xFFFBBF24),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        QuickMiniStat(
                                                            label = "Latar Belakang",
                                                            value = if (batteryExempted) "Terlindungi" else "Terbatas",
                                                            color = if (batteryExempted) Color(0xFF22D3EE) else Color(0xFFFBBF24),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        QuickMiniStat(
                                                            label = "Terkunci",
                                                            value = "${lockedPackages.size} App",
                                                            color = Color(0xFFA78BFA),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                }

                                                if (!fullyOptimized) {
                                                    OutlinedButton(
                                                        onClick = { activeTab = AgentNavTab.PERMISSIONS },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(12.dp)
                                                    ) {
                                                        Text("Atur Izin Wajib & Latar Belakang", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                                    }
                                                }
                                            }

                                            // Kartu Hubungkan ke Pengendali atau Status Koneksi Perangkat
                                            if (!isPaired) {
                                                AgentGlassCard(accent = Color(0xFF22D3EE), cardPadding = cardPad) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text("Hubungkan ke Pengendali", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                            Text("Isi Alamat Server + Scan QR atau ketik PIN 6 digit", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                                        }
                                                        TextButton(onClick = {
                                                            val opts = ScanOptions().apply {
                                                                setPrompt("Pindai Kode QR dari NEXUS REMOTE")
                                                                setBeepEnabled(false)
                                                            }
                                                            qrLauncher.launch(opts)
                                                        }) {
                                                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Pindai QR", color = Color(0xFF22D3EE))
                                                        }
                                                    }

                                                    OutlinedTextField(
                                                        value = serverUrlDraft,
                                                        onValueChange = { serverUrlDraft = it },
                                                        label = { Text("Alamat Server Backend (Wispbyte/VPS)") },
                                                        leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null, tint = Color(0xFF22D3EE)) },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = Color(0xFF38BDF8),
                                                            unfocusedBorderColor = Color(0x33FFFFFF)
                                                        )
                                                    )
                                                    OutlinedTextField(
                                                        value = pairingPin,
                                                        onValueChange = { pairingPin = it.filter(Char::isDigit).take(6) },
                                                        label = { Text("PIN Pemasangan 6 Digit") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = Color(0xFF38BDF8),
                                                            unfocusedBorderColor = Color(0x33FFFFFF)
                                                        )
                                                    )
                                                    OutlinedTextField(
                                                        value = deviceName,
                                                        onValueChange = { deviceName = it },
                                                        label = { Text("Nama Perangkat") },
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = Color(0xFF38BDF8),
                                                            unfocusedBorderColor = Color(0x33FFFFFF)
                                                        )
                                                    )
                                                    OutlinedTextField(
                                                        value = emergencyPin,
                                                        onValueChange = { emergencyPin = it.filter(Char::isDigit).take(8) },
                                                        label = { Text("PIN Darurat Pemilik (6–8 digit)") },
                                                        visualTransformation = PasswordVisualTransformation(),
                                                        singleLine = true,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = Color(0xFF38BDF8),
                                                            unfocusedBorderColor = Color(0x33FFFFFF)
                                                        )
                                                    )
                                                    Button(
                                                        onClick = {
                                                            if (pairingPin.length != 6 || emergencyPin.length < 6) {
                                                                status = "Masukkan PIN Pemasangan 6 digit dan PIN Darurat 6–8 digit"
                                                                return@Button
                                                            }
                                                            val activeBaseUrl = normalizeServerUrl(serverUrlDraft)
                                                            if (activeBaseUrl.isBlank() || activeBaseUrl.contains("your-nexus-server.example.com", ignoreCase = true)) {
                                                                status = "Masukkan Alamat Server Backend NEXUS yang aktif terlebih dahulu."
                                                                return@Button
                                                            }
                                                            store.serverBaseUrl = activeBaseUrl
                                                            serverUrlDraft = activeBaseUrl
                                                            store.setOfflineEmergencyPin(emergencyPin)
                                                            scope.launch {
                                                                status = "Mengirim permintaan pemasangan..."
                                                                val result = runCatching {
                                                                    withContext(Dispatchers.IO) {
                                                                        val payload = JSONObject()
                                                                            .put("pin", pairingPin)
                                                                            .put("deviceName", deviceName)
                                                                            .put("manufacturer", Build.MANUFACTURER)
                                                                            .put("model", Build.MODEL)
                                                                            .put("androidVersion", Build.VERSION.RELEASE)
                                                                            .put("sdkVersion", Build.VERSION.SDK_INT)
                                                                            .put("agentVersion", BuildConfig.VERSION_NAME)
                                                                            .put("emergencyPin", emergencyPin)
                                                                            .put("isDeviceOwner", hardware.isDeviceOwner())
                                                                            .put("hasAccessibilityPermission", accessibilityReady)
                                                                            .put("hasOverlayPermission", overlayActive)
                                                                            .put("apps", hardware.getInstalledAppsJson())
                                                                            .toString()
                                                                            .toRequestBody("application/json; charset=utf-8".toMediaType())

                                                                        val req = Request.Builder()
                                                                            .url("$activeBaseUrl/api/pairing/agent-request")
                                                                            .post(payload)
                                                                            .build()
                                                                        httpClient.newCall(req).execute().use { res ->
                                                                            val raw = res.body?.string().orEmpty().trim()
                                                                            if (raw.startsWith("<")) {
                                                                                throw IllegalStateException("Server mengembalikan halaman HTML bukan JSON API NEXUS. Periksa Alamat Server Backend.")
                                                                            }
                                                                            JSONObject(raw)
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
                                                                status = "Menunggu persetujuan di NEXUS REMOTE..."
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
                                                                                val rawPoll = r.body?.string().orEmpty().trim()
                                                                                if (rawPoll.startsWith("{")) JSONObject(rawPoll) else null
                                                                            }
                                                                        }
                                                                    }.getOrNull() ?: return@repeat

                                                                    if (poll.optString("status") == "approved") {
                                                                        store.deviceId = poll.getString("deviceId")
                                                                        store.agentToken = poll.getString("agentToken")
                                                                        isPaired = true
                                                                        store.addActivityLog(
                                                                            "Perangkat Terpasang",
                                                                            "Berhasil terhubung ke Pengendali sebagai $deviceName",
                                                                            false
                                                                        )
                                                                        ContextCompat.startForegroundService(
                                                                            this@AgentMainActivity,
                                                                            Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                                                                        )
                                                                        NexusKeepAliveReceiver.scheduleNextCheck(applicationContext)
                                                                        status = "Terpasang & Berjalan di Latar Belakang"
                                                                        return@launch
                                                                    } else if (poll.optString("status") == "rejected") {
                                                                        status = "Permintaan pemasangan ditolak oleh Pengendali"
                                                                        return@launch
                                                                    }
                                                                }
                                                                status = "Waktu tunggu pemasangan habis"
                                                            }
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = Color(0xFF22D3EE),
                                                            contentColor = Color(0xFF040814)
                                                        )
                                                    ) {
                                                        Text("Hubungkan & Pasangkan Perangkat", fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            } else {
                                                AgentGlassCard(accent = Color(0xFF38BDF8), cardPadding = cardPad) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.Smartphone, contentDescription = null, tint = Color(0xFF38BDF8))
                                                        Text("Perangkat Terhubung ke Pengendali", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                                                    }
                                                    Text(
                                                        text = "Model: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                                                        fontSize = 12.sp,
                                                        color = Color(0xFFCBD5E1)
                                                    )
                                                    Text(
                                                        text = "Mekanisme kunci aktif: Aplikasi terkunci akan langsung keluar otomatis (Force Close) setiap kali dibuka di perangkat ini.",
                                                        fontSize = 11.sp,
                                                        color = Color(0xFF94A3B8)
                                                    )
                                                    Button(
                                                        onClick = {
                                                            ContextCompat.startForegroundService(
                                                                this@AgentMainActivity,
                                                                Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                                                            )
                                                            NexusKeepAliveReceiver.scheduleNextCheck(applicationContext)
                                                            NexusForegroundService.notifyEnforcementStateChanged()
                                                            store.addActivityLog(
                                                                "Sinkronisasi Latar",
                                                                "Koneksi latar belakang & aturan Force Close disegarkan",
                                                                false
                                                            )
                                                            activityLogs = store.getActivityLogs()
                                                            status = "Terhubung & Layanan Latar Disegarkan"
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = Color(0xFF38BDF8),
                                                            contentColor = Color(0xFF040814)
                                                        )
                                                    ) {
                                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Spacer(Modifier.width(8.dp))
                                                        Text("Segarkan Koneksi Latar Belakang", fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }

                                        AgentNavTab.PERMISSIONS -> {
                                            AnimatedVisibility(
                                                visible = !isDeviceOwner && !accessibilityReady,
                                                enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                                                exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                                            ) {
                                                AgentGlassCard(accent = Color(0xFFFB7185), cardPadding = cardPad) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFFB7185))
                                                        Text(
                                                            "Penjaga Force Close Belum Aktif",
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color(0xFFFDA4AF),
                                                            fontSize = 14.sp
                                                        )
                                                    }
                                                    Text(
                                                        text = if (accessibilityInSettings) {
                                                            "Sakelar Aksesibilitas terlihat aktif di Setelan, namun layanan sistem belum merespons. Matikan lalu aktifkan ulang 'NEXUS Penjaga Kunci Aplikasi'."
                                                        } else {
                                                            "Aktifkan Layanan Aksesibilitas agar setiap aplikasi terkunci yang dibuka langsung ditutup otomatis."
                                                        },
                                                        fontSize = 12.sp,
                                                        color = Color(0xFFE2E8F0)
                                                    )
                                                }
                                            }

                                            AgentGlassCard(cardPadding = cardPad) {
                                                Text("Izin Agen & Keandalan Latar Belakang", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                Text(
                                                    "Izin notifikasi telah dinonaktifkan pada Agen. Cukup aktifkan izin inti berikut agar pengunci Force Close dan koneksi latar berjalan stabil:",
                                                    fontSize = 11.sp,
                                                    color = Color(0xFF94A3B8)
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.AccessibilityNew,
                                                    title = "1. Layanan Aksesibilitas (Auto Force Close)",
                                                    priorityLabel = "WAJIB",
                                                    priorityColor = Color(0xFFFB7185),
                                                    granted = accessibilityReady,
                                                    description = "Mendeteksi saat aplikasi terkunci dibuka lalu langsung mengembalikannya ke layar utama dan menutup prosesnya otomatis.",
                                                    howToEnable = "Ketuk tombol -> Aplikasi Terpasang / Unduhan -> NEXUS Penjaga Kunci Aplikasi -> Aktifkan.",
                                                    actionLabel = if (accessibilityReady) "Cek Setelan Aksesibilitas" else "Aktifkan Aksesibilitas",
                                                    onAction = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.BatterySaver,
                                                    title = "2. Berjalan Terus di Latar Belakang",
                                                    priorityLabel = "WAJIB LATAR",
                                                    priorityColor = Color(0xFF22D3EE),
                                                    granted = batteryExempted,
                                                    description = "Membebaskan NEXUS dari penghemat baterai/Doze Android agar selalu terhubung ke NEXUS REMOTE meski aplikasi ditutup.",
                                                    howToEnable = "Ketuk tombol -> Pilih 'Izinkan' agar sistem tidak menghentikan layanan latar belakang.",
                                                    actionLabel = if (batteryExempted) "Bebas Penghemat Baterai Aktif" else "Izinkan Berjalan di Latar Belakang",
                                                    onAction = { requestBatteryOptimizationExemption() }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.AdminPanelSettings,
                                                    title = "3. Admin Perangkat (Kunci Layar)",
                                                    priorityLabel = "OPSIONAL",
                                                    priorityColor = Color(0xFFA78BFA),
                                                    granted = adminActive,
                                                    description = "Hanya diperlukan bila Pengendali mengirim perintah Kunci Layar jarak jauh.",
                                                    howToEnable = "Ketuk tombol lalu pilih 'Aktifkan aplikasi admin perangkat ini'.",
                                                    actionLabel = if (adminActive) "Admin Perangkat Aktif" else "Aktifkan Admin Perangkat",
                                                    onAction = {
                                                        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                                                            putExtra(
                                                                DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                                                                ComponentName(this@AgentMainActivity, NexusDeviceAdminReceiver::class.java)
                                                            )
                                                            putExtra(
                                                                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                                                                "Digunakan untuk fitur Kunci Layar jarak jauh dari NEXUS REMOTE."
                                                            )
                                                        }
                                                        startActivity(intent)
                                                    }
                                                )

                                                PermissionGuideCard(
                                                    icon = Icons.Rounded.Layers,
                                                    title = "4. Tampil di Atas Aplikasi Lain",
                                                    priorityLabel = "OPSIONAL",
                                                    priorityColor = Color(0xFF94A3B8),
                                                    granted = overlayActive,
                                                    description = "Opsional pada mode Force Close otomatis. Tidak wajib kecuali dibutuhkan di tipe perangkat tertentu.",
                                                    howToEnable = "Ketuk tombol -> Cari NEXUS -> Aktifkan jika diperlukan.",
                                                    actionLabel = if (overlayActive) "Izin Overlay Aktif" else "Atur Izin Overlay",
                                                    onAction = {
                                                        startActivity(
                                                            Intent(
                                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                                Uri.parse("package:$packageName")
                                                            )
                                                        )
                                                    }
                                                )

                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(Color(0x38020617), RoundedCornerShape(14.dp))
                                                        .border(1.dp, Color(0x2838BDF8), RoundedCornerShape(14.dp))
                                                        .clickable { showModeDetails = !showModeDetails }
                                                        .padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = if (isDeviceOwner) {
                                                                "Mode Sistem: Pemilik Perangkat Aktif"
                                                            } else {
                                                                "Info Mode Penguncian & Keamanan"
                                                            },
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = Color(0xFF22D3EE)
                                                        )
                                                        Icon(
                                                            imageVector = if (showModeDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                            contentDescription = null,
                                                            tint = Color(0xFF22D3EE),
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                    AnimatedVisibility(
                                                        visible = showModeDetails,
                                                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                                                        exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                                                    ) {
                                                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                                            Text(
                                                                "• Mode Normal (Auto Force Close): Saat aplikasi target dibuka, Aksesibilitas langsung menutupnya otomatis kembali ke layar utama & menghentikan proses latarnya.",
                                                                fontSize = 11.sp,
                                                                color = Color(0xFFCBD5E1)
                                                            )
                                                            Text(
                                                                "• Mode Pemilik Perangkat (Device Owner): Membekukan aplikasi penuh di tingkat sistem Android.",
                                                                fontSize = 11.sp,
                                                                color = Color(0xFFCBD5E1)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        AgentNavTab.SECURITY -> {
                                            // 1. Daftar Aplikasi Terkunci + Buka Darurat Offline
                                            AgentGlassCard(accent = Color(0xFF38BDF8), cardPadding = cardPad) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color(0xFF38BDF8))
                                                    Text(
                                                        text = "Aplikasi Terkunci Saat Ini (${lockedPackages.size})",
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        fontSize = 15.sp
                                                    )
                                                }
                                                if (lockedPackages.isEmpty()) {
                                                    Text(
                                                        "Belum ada aplikasi yang dikunci dari NEXUS REMOTE.",
                                                        fontSize = 12.sp,
                                                        color = Color(0xFF94A3B8)
                                                    )
                                                } else {
                                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        lockedPackages.forEach { pkg ->
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .background(Color(0x36020617), RoundedCornerShape(12.dp))
                                                                    .border(1.dp, Color(0x2838BDF8), RoundedCornerShape(12.dp))
                                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Column(modifier = Modifier.weight(1f)) {
                                                                    Text(hardware.getAppLabel(pkg), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                                                    Text(pkg, fontSize = 10.sp, color = Color(0xFF94A3B8))
                                                                }
                                                                StatusChipBadge(
                                                                    text = "FORCE CLOSE",
                                                                    bgColor = Color(0x24FB7185),
                                                                    textColor = Color(0xFFFDA4AF)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            // 2. Buka Kunci Darurat (Luring)
                                            AgentGlassCard(accent = Color(0xFF22D3EE), cardPadding = cardPad) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Icon(Icons.Rounded.Key, contentDescription = null, tint = Color(0xFF22D3EE))
                                                    Text("Buka Kunci Darurat (Luring)", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                }
                                                Text(
                                                    "Cara kerja PIN Darurat: PIN 6–8 digit dibuat saat pemasangan perangkat (atau diubah dari NEXUS REMOTE -> Setelan) lalu disimpan aman sebagai hash PBKDF2-SHA256 di HP ini. Jika internet terputus, masukkan PIN di bawah untuk membuka semua aplikasi terkunci secara lokal (dibatasi 5x salah), dan riwayatnya otomatis tersinkron ke NEXUS REMOTE saat internet aktif kembali.",
                                                    fontSize = 11.sp,
                                                    color = Color(0xFFCBD5E1)
                                                )
                                                OutlinedTextField(
                                                    value = emergencyUnlockPinInput,
                                                    onValueChange = { emergencyUnlockPinInput = it.filter(Char::isDigit).take(8) },
                                                    label = { Text("PIN Darurat Pemilik") },
                                                    visualTransformation = PasswordVisualTransformation(),
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedBorderColor = Color(0xFF38BDF8),
                                                        unfocusedBorderColor = Color(0x33FFFFFF)
                                                    )
                                                )
                                                if (!emergencyUnlockStatus.isNullOrBlank()) {
                                                    Text(
                                                        text = emergencyUnlockStatus.orEmpty(),
                                                        fontSize = 12.sp,
                                                        color = if (emergencyUnlockStatus!!.contains("berhasil", ignoreCase = true)) Color(0xFF34D399) else Color(0xFFFDA4AF)
                                                    )
                                                }
                                                Button(
                                                    onClick = {
                                                        when (val res = store.verifyEmergencyPinOffline(emergencyUnlockPinInput)) {
                                                            is AgentSecureStore.PinCheckResult.Success -> {
                                                                val unlockedList = store.getLockedPackages().toList()
                                                                store.unlockPackages(unlockedList)
                                                                hardware.setPackagesSuspendedIfDeviceOwner(unlockedList, false)
                                                                unlockedList.forEach { pkg ->
                                                                    store.queuePendingOfflineUnlock(pkg)
                                                                    store.appendOfflineAudit("EMERGENCY_PIN_UNLOCK", pkg)
                                                                }
                                                                NexusForegroundService.flushPendingOfflineState()
                                                                NexusForegroundService.sendConfirmationUpdate(unlockedList)
                                                                lockedPackages = emptyList()
                                                                emergencyUnlockPinInput = ""
                                                                emergencyUnlockStatus = "Berhasil membuka ${unlockedList.size} aplikasi terkunci."
                                                            }
                                                            is AgentSecureStore.PinCheckResult.Invalid -> {
                                                                store.appendOfflineAudit("EMERGENCY_PIN_FAILED", "ALL")
                                                                emergencyUnlockStatus = "PIN salah (${res.remainingAttempts} percobaan tersisa)"
                                                            }
                                                            is AgentSecureStore.PinCheckResult.LockedOut -> {
                                                                emergencyUnlockStatus = "Terlalu banyak percobaan salah. Coba lagi dalam ${res.secondsRemaining} detik."
                                                            }
                                                            is AgentSecureStore.PinCheckResult.NotConfigured -> {
                                                                emergencyUnlockStatus = "PIN Darurat Pemilik belum dikonfigurasi."
                                                            }
                                                        }
                                                    },
                                                    enabled = lockedPackages.isNotEmpty() && emergencyUnlockPinInput.length >= 6,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = Color(0xFF22D3EE),
                                                        contentColor = Color(0xFF040814)
                                                    )
                                                ) {
                                                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Buka Semua Kunci Darurat", fontWeight = FontWeight.Bold)
                                                }
                                            }

                                            // 3. Pengaturan Server Backend
                                            AgentGlassCard(cardPadding = cardPad) {
                                                Text("Koneksi Server Backend", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                                                OutlinedTextField(
                                                    value = serverUrlDraft,
                                                    onValueChange = { serverUrlDraft = it },
                                                    label = { Text("Alamat Server Backend") },
                                                    leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null, tint = Color(0xFF22D3EE)) },
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        focusedBorderColor = Color(0xFF38BDF8),
                                                        unfocusedBorderColor = Color(0x33FFFFFF)
                                                    )
                                                )
                                                OutlinedButton(
                                                    onClick = {
                                                        val normalized = normalizeServerUrl(serverUrlDraft)
                                                        if (normalized.isNotBlank()) {
                                                            store.serverBaseUrl = normalized
                                                            serverUrlDraft = normalized
                                                            if (isPaired) {
                                                                ContextCompat.startForegroundService(
                                                                    this@AgentMainActivity,
                                                                    Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                                                                )
                                                            }
                                                            status = "Alamat server diperbarui"
                                                        }
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Text("Simpan Alamat Server")
                                                }
                                            }
                                        }

                                        AgentNavTab.HISTORY -> {
                                            AgentGlassCard(cardPadding = cardPad) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(Icons.Rounded.History, contentDescription = null, tint = Color(0xFF22D3EE), modifier = Modifier.size(18.dp))
                                                        Text("Riwayat Aktivitas HP Ini", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                                    }
                                                    Text("${activityLogs.size} catatan", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                                }

                                                if (activityLogs.isEmpty()) {
                                                    Text(
                                                        "Belum ada aktivitas Force Close atau perintah dari Pengendali.",
                                                        fontSize = 12.sp,
                                                        color = Color(0xFF94A3B8)
                                                    )
                                                } else {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        activityLogs.forEach { log ->
                                                            val timeText = remember(log.timestamp) {
                                                                SimpleDateFormat("HH:mm:ss", Locale("id", "ID")).format(Date(log.timestamp))
                                                            }
                                                            Column(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .background(
                                                                        if (log.isAlert) Color(0x1EF43F5E) else Color(0x36020617),
                                                                        RoundedCornerShape(12.dp)
                                                                    )
                                                                    .border(
                                                                        1.dp,
                                                                        if (log.isAlert) Color(0x44FB7185) else Color(0x1EFFFFFF),
                                                                        RoundedCornerShape(12.dp)
                                                                    )
                                                                    .padding(10.dp),
                                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                                ) {
                                                                    Text(
                                                                        text = log.title,
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = if (log.isAlert) Color(0xFFFDA4AF) else Color(0xFF22D3EE)
                                                                    )
                                                                    Text(
                                                                        text = timeText,
                                                                        fontSize = 10.sp,
                                                                        color = Color(0xFF94A3B8)
                                                                    )
                                                                }
                                                                Text(
                                                                    text = log.details,
                                                                    fontSize = 11.sp,
                                                                    color = Color(0xFFE2E8F0)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Kartu Versi APK & Update selalu rapi di bagian paling bawah setiap tab
                                    AgentGlassCard(cardPadding = cardPad) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "NEXUS · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color.White
                                                )
                                                Text(
                                                    text = updateStatusText ?: "Dikembangkan oleh Gunn Manggda · Update otomatis siap.",
                                                    fontSize = 10.sp,
                                                    color = Color(0xFF94A3B8)
                                                )
                                            }
                                            TextButton(
                                                onClick = { runUpdateCheck(autoDownload = true) },
                                                enabled = !updateChecking && updateDownloadPct == null
                                            ) {
                                                Text(if (updateChecking) "Memeriksa..." else "Cek Update", color = Color(0xFF22D3EE), fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Floating Liquid Glass Bottom Navigation Dock untuk Agen
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 580.dp)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = horizontalPad, vertical = 10.dp)
                            ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.linearGradient(listOf(Color(0xD90F172A), Color(0xC4070B18))),
                                        RoundedCornerShape(26.dp)
                                    )
                                    .border(
                                        1.dp,
                                        Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x4438BDF8))),
                                        RoundedCornerShape(26.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AgentNavTab.entries.forEach { navTab ->
                                    val selected = activeTab == navTab
                                    val pillBg by animateColorAsState(
                                        targetValue = if (selected) Color(0x3638BDF8) else Color.Transparent,
                                        animationSpec = tween(220),
                                        label = "agent_dock_bg"
                                    )
                                    val fgColor by animateColorAsState(
                                        targetValue = if (selected) Color(0xFF22D3EE) else Color(0xFF94A3B8),
                                        animationSpec = tween(220),
                                        label = "agent_dock_fg"
                                    )
                                    val scale by animateFloatAsState(
                                        targetValue = if (selected) 1.04f else 0.97f,
                                        animationSpec = tween(220),
                                        label = "agent_dock_scale"
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .graphicsLayer {
                                                scaleX = scale
                                                scaleY = scale
                                            }
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(pillBg)
                                            .then(
                                                if (selected) {
                                                    Modifier.border(1.dp, Color(0x6638BDF8), RoundedCornerShape(20.dp))
                                                } else Modifier
                                            )
                                            .clickable { activeTab = navTab }
                                            .padding(vertical = 8.dp, horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(
                                            imageVector = navTab.icon,
                                            contentDescription = navTab.label,
                                            tint = fgColor,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Text(
                                            text = navTab.label,
                                            fontSize = if (compactScreen) 9.sp else 10.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = fgColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}
}

@Composable
private fun AgentGlassCard(
    accent: Color = Color(0x33FFFFFF),
    cardPadding: androidx.compose.ui.unit.Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .background(
                Brush.linearGradient(listOf(Color(0xB80F172A), Color(0x8E070B18))),
                RoundedCornerShape(22.dp)
            )
            .border(
                1.dp,
                Brush.linearGradient(listOf(accent.copy(alpha = 0.65f), Color(0x1CFFFFFF))),
                RoundedCornerShape(22.dp)
            )
            .padding(cardPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
private fun PermissionGuideCard(
    icon: ImageVector,
    title: String,
    priorityLabel: String,
    priorityColor: Color,
    granted: Boolean,
    description: String,
    howToEnable: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x42020617), RoundedCornerShape(16.dp))
            .border(
                1.dp,
                if (granted) Color(0x4410B981) else priorityColor.copy(alpha = 0.42f),
                RoundedCornerShape(16.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(
                            if (granted) Color(0x2210B981) else priorityColor.copy(alpha = 0.16f),
                            RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (granted) Color(0xFF34D399) else priorityColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Column {
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusChipBadge(
                            text = priorityLabel,
                            bgColor = priorityColor.copy(alpha = 0.16f),
                            textColor = priorityColor
                        )
                        StatusChipBadge(
                            text = if (granted) "AKTIF" else "PERLU DIAKTIFKAN",
                            bgColor = if (granted) Color(0x2410B981) else Color(0x24F59E0B),
                            textColor = if (granted) Color(0xFF34D399) else Color(0xFFFBBF24)
                        )
                    }
                }
            }
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) Color(0xFF34D399) else Color(0xFFFBBF24),
                modifier = Modifier.size(18.dp)
            )
        }

        Text(description, fontSize = 11.sp, color = Color(0xFFCBD5E1))

        if (!granted) {
            Text(
                text = "Cara mengaktifkan: $howToEnable",
                fontSize = 11.sp,
                color = Color(0xFF93C5FD)
            )
        }

        OutlinedButton(
            onClick = onAction,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(actionLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun StatusChipBadge(
    text: String,
    bgColor: Color,
    textColor: Color
) {
    Box(
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(999.dp))
            .border(1.dp, textColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(text, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = textColor)
    }
}

@Composable
private fun QuickMiniStat(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(Color(0x40020617), RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, fontSize = 10.sp, color = Color(0xFF94A3B8), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
