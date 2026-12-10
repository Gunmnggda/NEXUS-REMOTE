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
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusDeviceAdminReceiver
import com.nexusremote.agent.service.NexusForegroundService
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

        fun isNotificationReady(): Boolean {
            val enabledInOs = NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                enabledInOs && ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                enabledInOs
            }
        }

        fun openNotificationSettings() {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            runCatching { startActivity(intent) }.onFailure {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var showSplash by remember { mutableStateOf(true) }
                val splashAlpha = remember { Animatable(0f) }

                LaunchedEffect(Unit) {
                    splashAlpha.animateTo(1f, tween(380))
                    delay(750)
                    showSplash = false
                }

                if (showSplash) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0xFF0E2A5C), Color(0xFF040814))
                                )
                            ),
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
                                    contentDescription = "NEXUS AGEN",
                                    tint = Color(0xFF22D3EE),
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                            Text("NEXUS AGEN", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("Agen Perangkat Target · Liquid Glass", fontSize = 13.sp, color = Color(0xFF94A3B8))
                        }
                    }
                    return@MaterialTheme
                }

                val scope = rememberCoroutineScope()
                var serverUrlDraft by remember {
                    mutableStateOf((store.serverBaseUrl ?: BuildConfig.NEXUS_BASE_URL).trimEnd('/'))
                }
                var pairingPin by remember { mutableStateOf("") }
                var deviceName by remember { mutableStateOf(Build.MODEL) }
                var emergencyPin by remember { mutableStateOf("") }
                var isPaired by remember { mutableStateOf(store.deviceId != null) }
                var status by remember {
                    mutableStateOf(if (store.deviceId != null) "Terpasang & Layanan Siap" else "Belum Terhubung ke Pengendali")
                }

                var accessibilityReady by remember { mutableStateOf(hardware.isAccessibilityServiceReady()) }
                var accessibilityInSettings by remember { mutableStateOf(hardware.isAccessibilityEnabledInSettings()) }
                var overlayActive by remember { mutableStateOf(hardware.canDrawOverlays()) }
                var adminActive by remember { mutableStateOf(hardware.isAdminActive()) }
                var isDeviceOwner by remember { mutableStateOf(hardware.isDeviceOwner()) }
                var notificationsReady by remember { mutableStateOf(isNotificationReady()) }
                var socketConnected by remember { mutableStateOf(NexusForegroundService.isSocketConnected) }
                var lockedCount by remember { mutableIntStateOf(store.getLockedPackages().size) }
                var enforcementMode by remember { mutableStateOf(hardware.getEnforcementMode()) }
                var activityLogs by remember { mutableStateOf(store.getActivityLogs()) }

                var showModeDetails by remember { mutableStateOf(false) }
                var showPermissionsPanel by remember { mutableStateOf(true) }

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
                                        updateStatusText = "NEXUS AGEN sudah menggunakan versi terbaru (${BuildConfig.VERSION_NAME})."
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

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    notificationsReady = isNotificationReady()
                }

                LaunchedEffect(Unit) {
                    runUpdateCheck(autoDownload = true)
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
                    while (isActive) {
                        accessibilityReady = hardware.isAccessibilityServiceReady()
                        accessibilityInSettings = hardware.isAccessibilityEnabledInSettings()
                        overlayActive = hardware.canDrawOverlays()
                        adminActive = hardware.isAdminActive()
                        isDeviceOwner = hardware.isDeviceOwner()
                        notificationsReady = isNotificationReady()
                        socketConnected = NexusForegroundService.isSocketConnected
                        lockedCount = store.getLockedPackages().size
                        enforcementMode = hardware.getEnforcementMode()
                        isPaired = store.deviceId != null
                        activityLogs = store.getActivityLogs()
                        delay(1500)
                    }
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            accessibilityReady = hardware.isAccessibilityServiceReady()
                            accessibilityInSettings = hardware.isAccessibilityEnabledInSettings()
                            overlayActive = hardware.canDrawOverlays()
                            adminActive = hardware.isAdminActive()
                            isDeviceOwner = hardware.isDeviceOwner()
                            notificationsReady = isNotificationReady()
                            socketConnected = NexusForegroundService.isSocketConnected
                            lockedCount = store.getLockedPackages().size
                            enforcementMode = hardware.getEnforcementMode()
                            activityLogs = store.getActivityLogs()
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

                val requiredReadyCount = (if (accessibilityReady || isDeviceOwner) 1 else 0) +
                    (if (overlayActive || isDeviceOwner) 1 else 0)
                val readinessProgress by animateFloatAsState(
                    targetValue = (requiredReadyCount / 2f).coerceIn(0f, 1f),
                    animationSpec = tween(420),
                    label = "readiness"
                )
                val lockerFullyReady = isDeviceOwner || (accessibilityReady && overlayActive)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF0E2954), Color(0xFF060B18), Color(0xFF03060E))
                            )
                        )
                ) {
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

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // 1. Floating Liquid Glass Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.linearGradient(listOf(Color(0xC00F172A), Color(0x94070B18))),
                                    RoundedCornerShape(22.dp)
                                )
                                .border(
                                    1.dp,
                                    Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x3338BDF8))),
                                    RoundedCornerShape(22.dp)
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                                        .size(40.dp)
                                        .background(Color(0x2838BDF8), RoundedCornerShape(12.dp))
                                        .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = Color(0xFF22D3EE))
                                }
                                Column {
                                    Text("NEXUS AGEN", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    Text(status, fontSize = 11.sp, color = Color(0xFF94A3B8))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (socketConnected) Color(0x2810B981) else Color(0x28F59E0B),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (socketConnected) Color(0x6610B981) else Color(0x66F59E0B),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = if (socketConnected) "Terhubung" else if (isPaired) "Menyambung" else "Siaga",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (socketConnected) Color(0xFF34D399) else Color(0xFFFBBF24)
                                )
                            }
                        }

                        // Banner Pembaruan Otomatis jika versi baru tersedia
                        AnimatedVisibility(
                            visible = availableUpdate != null,
                            enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                            exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                        ) {
                            val info = availableUpdate
                            if (info != null) {
                                AgentGlassCard(accent = Color(0xFF10B981)) {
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

                        // 2. Ringkasan Kesiapan Agen
                        AgentGlassCard(
                            accent = if (lockerFullyReady) Color(0xFF10B981) else Color(0xFFF59E0B)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (lockerFullyReady) {
                                            "Perangkat Siap Dikendalikan"
                                        } else {
                                            "Lengkapi Izin Wajib ($requiredReadyCount/2)"
                                        },
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = if (lockerFullyReady) {
                                            "Pengunci Aplikasi & kendali jarak jauh siap digunakan."
                                        } else {
                                            "Aktifkan 2 izin WAJIB di bawah agar pengunci aplikasi bekerja sempurna."
                                        },
                                        fontSize = 11.sp,
                                        color = Color(0xFFCBD5E1)
                                    )
                                }
                                StatusChipBadge(
                                    text = when (enforcementMode) {
                                        "DEVICE_OWNER_SUSPEND" -> "Device Owner"
                                        "ACCESSIBILITY_OVERLAY" -> "Mode Normal Aktif"
                                        else -> "Perlu Izin"
                                    },
                                    bgColor = if (lockerFullyReady) Color(0x2410B981) else Color(0x24F59E0B),
                                    textColor = if (lockerFullyReady) Color(0xFF34D399) else Color(0xFFFBBF24)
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
                                                if (lockerFullyReady) {
                                                    listOf(Color(0xFF22D3EE), Color(0xFF10B981))
                                                } else {
                                                    listOf(Color(0xFFF59E0B), Color(0xFF38BDF8))
                                                }
                                            )
                                        )
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuickMiniStat(
                                    label = "Izin Wajib",
                                    value = "$requiredReadyCount / 2 Siap",
                                    color = if (lockerFullyReady) Color(0xFF34D399) else Color(0xFFFBBF24),
                                    modifier = Modifier.weight(1f)
                                )
                                QuickMiniStat(
                                    label = "Notifikasi",
                                    value = if (notificationsReady) "Aktif" else "Nonaktif",
                                    color = if (notificationsReady) Color(0xFF22D3EE) else Color(0xFF94A3B8),
                                    modifier = Modifier.weight(1f)
                                )
                                QuickMiniStat(
                                    label = "App Terkunci",
                                    value = "$lockedCount Aplikasi",
                                    color = Color(0xFFA78BFA),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = !isDeviceOwner && !accessibilityReady,
                            enter = fadeIn(tween(240)) + expandVertically(tween(240)),
                            exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                        ) {
                            AgentGlassCard(accent = Color(0xFFFB7185)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFFB7185))
                                    Text(
                                        "Penjaga Kunci Aplikasi Belum Aktif",
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFDA4AF),
                                        fontSize = 14.sp
                                    )
                                }
                                Text(
                                    text = if (accessibilityInSettings) {
                                        "Izin Aksesibilitas terlihat menyala di Setelan, namun layanan sistem belum merespons. Matikan lalu nyalakan kembali sakelar 'NEXUS Penjaga Kunci Aplikasi' di Setelan Aksesibilitas."
                                    } else {
                                        "Tanpa izin Aksesibilitas, perintah penguncian dari Pengendali tidak dapat memblokir aplikasi dan akan dilaporkan sebagai GAGAL MENGUNCI."
                                    },
                                    fontSize = 12.sp,
                                    color = Color(0xFFE2E8F0)
                                )
                            }
                        }

                        // 3. Pusat Izin & Panduan Aktivasi
                        AgentGlassCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showPermissionsPanel = !showPermissionsPanel },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Pusat Izin & Panduan Aktivasi", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                                    Text("Setiap izin diberi label fungsi agar mudah dipahami", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                }
                                Icon(
                                    imageVector = if (showPermissionsPanel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = Color(0xFF22D3EE)
                                )
                            }

                            AnimatedVisibility(
                                visible = showPermissionsPanel,
                                enter = fadeIn(tween(250)) + expandVertically(tween(260)),
                                exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PermissionGuideCard(
                                        icon = Icons.Rounded.AccessibilityNew,
                                        title = "1. Layanan Aksesibilitas",
                                        priorityLabel = "WAJIB",
                                        priorityColor = Color(0xFFFB7185),
                                        granted = accessibilityReady,
                                        description = "Mendeteksi saat aplikasi yang dikunci dibuka atau dipindahkan dari Recent Apps.",
                                        howToEnable = "Ketuk tombol -> Aplikasi Terpasang / Unduhan -> NEXUS Penjaga Kunci Aplikasi -> Aktifkan.",
                                        actionLabel = if (accessibilityReady) "Cek Setelan Aksesibilitas" else "Aktifkan Aksesibilitas",
                                        onAction = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                    )

                                    PermissionGuideCard(
                                        icon = Icons.Rounded.Layers,
                                        title = "2. Tampil di Atas Aplikasi Lain",
                                        priorityLabel = "WAJIB",
                                        priorityColor = Color(0xFFFB7185),
                                        granted = overlayActive,
                                        description = "Menampilkan layar penghalang kaca + input PIN Darurat di atas aplikasi yang terkunci.",
                                        howToEnable = "Ketuk tombol -> Cari NEXUS AGEN -> Aktifkan 'Izinkan tampil di atas aplikasi lain'.",
                                        actionLabel = if (overlayActive) "Cek Izin Tampil di Atas" else "Izinkan Tampil di Atas",
                                        onAction = {
                                            startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:$packageName")
                                                )
                                            )
                                        }
                                    )

                                    PermissionGuideCard(
                                        icon = Icons.Rounded.NotificationsActive,
                                        title = "3. Notifikasi Aktivitas Sistem",
                                        priorityLabel = "DISARANKAN",
                                        priorityColor = Color(0xFF22D3EE),
                                        granted = notificationsReady,
                                        description = "Menampilkan pemberitahuan langsung di bilah status setiap kali aplikasi dikunci/dibuka atau ada perintah jarak jauh.",
                                        howToEnable = "Ketuk tombol lalu pilih Izinkan agar semua aktivitas tercatat secara transparan.",
                                        actionLabel = if (notificationsReady) "Atur Notifikasi" else "Izinkan Notifikasi",
                                        onAction = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                ContextCompat.checkSelfPermission(
                                                    this@AgentMainActivity,
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                ) != PackageManager.PERMISSION_GRANTED
                                            ) {
                                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                openNotificationSettings()
                                            }
                                        }
                                    )

                                    PermissionGuideCard(
                                        icon = Icons.Rounded.AdminPanelSettings,
                                        title = "4. Admin Perangkat (Kunci Layar)",
                                        priorityLabel = "OPSIONAL",
                                        priorityColor = Color(0xFFA78BFA),
                                        granted = adminActive,
                                        description = "Diperlukan hanya agar NEXUS Pengendali bisa mengunci layar HP ini dari jarak jauh.",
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
                                                    "Digunakan untuk fitur Kunci Layar jarak jauh dari NEXUS Pengendali."
                                                )
                                            }
                                            startActivity(intent)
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
                                                    "Mode Sistem: Pemilik Perangkat (Device Owner Aktif)"
                                                } else {
                                                    "Mode Sistem: Normal (Klik untuk lihat detail keamanan)"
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
                                                    "• Mode Normal (Aksesibilitas + Overlay): Mudah dipasang di HP biasa tanpa reset pabrik. Keterbatasan: pemilik HP tetap bisa mematikan izin Aksesibilitas di Setelan Android (Controller langsung mendapat peringatan jika dicabut).",
                                                    fontSize = 11.sp,
                                                    color = Color(0xFFCBD5E1)
                                                )
                                                Text(
                                                    "• Mode Pemilik Perangkat (Device Owner): Membekukan aplikasi di tingkat sistem OS (setPackagesSuspended). Hanya aktif jika perangkat di-provision melalui ADB sebelum ada akun Google.",
                                                    fontSize = 11.sp,
                                                    color = Color(0xFFCBD5E1)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Pemasangan atau Kontrol Agen Terpasang
                        if (!isPaired) {
                            AgentGlassCard(accent = Color(0xFF22D3EE)) {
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
                                            setPrompt("Pindai Kode QR dari NEXUS Pengendali")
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
                                    label = { Text("PIN Darurat Pemilik (6–8 digit, untuk buka luring)") },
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
                            AgentGlassCard(accent = Color(0xFF38BDF8)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color(0xFF38BDF8))
                                    Text("Status Penguncian & Sinkronisasi ($lockedCount Terkunci)", fontWeight = FontWeight.SemiBold, color = Color.White)
                                }
                                Text(
                                    "Aplikasi yang dikunci oleh NEXUS Pengendali hanya dapat dibuka kembali dari Pengendali atau menggunakan PIN Darurat Pemilik saat aplikasi target dibuka.",
                                    fontSize = 12.sp,
                                    color = Color(0xFFCBD5E1)
                                )
                                OutlinedTextField(
                                    value = serverUrlDraft,
                                    onValueChange = { serverUrlDraft = it },
                                    label = { Text("Alamat Server Backend") },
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
                                        val normalized = normalizeServerUrl(serverUrlDraft)
                                        if (normalized.isNotBlank()) {
                                            store.serverBaseUrl = normalized
                                            serverUrlDraft = normalized
                                        }
                                        ContextCompat.startForegroundService(
                                            this@AgentMainActivity,
                                            Intent(this@AgentMainActivity, NexusForegroundService::class.java)
                                        )
                                        NexusForegroundService.notifyEnforcementStateChanged()
                                        store.addActivityLog(
                                            "Sinkronisasi Manual",
                                            "Memastikan layanan latar & aturan App Locker terbaru aktif",
                                            false
                                        )
                                        activityLogs = store.getActivityLogs()
                                        status = "Layanan Latar Aktif & Sinkronisasi Dikirim"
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
                                    Text("Sinkronkan & Aktifkan Layanan Latar", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // 5. Log Aktivitas Terbaru di HP Ini
                        AgentGlassCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, tint = Color(0xFF22D3EE), modifier = Modifier.size(18.dp))
                                Text("Aktivitas Terbaru di HP Ini", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp)
                            }
                            if (activityLogs.isEmpty()) {
                                Text(
                                    "Belum ada catatan perintah atau perubahan penguncian.",
                                    fontSize = 12.sp,
                                    color = Color(0xFF94A3B8)
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    activityLogs.take(8).forEach { log ->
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

                        // 6. Versi APK & Cek Pembaruan di bagian paling bawah
                        AgentGlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "NEXUS AGEN · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = updateStatusText ?: "Pembaruan otomatis akan mempertahankan data & izin yang terpasang.",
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

                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentGlassCard(
    accent: Color = Color(0x33FFFFFF),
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
            .padding(16.dp),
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
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.sp, color = Color(0xFF94A3B8))
    }
}
