package com.nexusremote.controller.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.MotionEvent
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.DeviceLocationInfo
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.GeofenceZone
import com.nexusremote.controller.data.model.LocationHistoryPoint
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.TelemetryHistoryPoint
import com.nexusremote.controller.location.ControllerLocationSnapshot
import com.nexusremote.controller.location.ControllerLocationTracker
import com.nexusremote.controller.location.TargetDistanceMetrics
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceMonitorScreen(
    device: DeviceTelemetry?,
    wsConnected: Boolean,
    isRefreshing: Boolean,
    reconnectingDeviceId: String? = null,
    onRefreshTelemetry: (deviceId: String, showToast: Boolean) -> Unit,
    onUpdateConfig: ((com.nexusremote.controller.ui.theme.NexusGlassConfig) -> com.nexusremote.controller.ui.theme.NexusGlassConfig) -> Unit,
    onReconnectDevice: (deviceId: String) -> Unit = {},
    onRequestGpsLocation: (deviceId: String) -> Unit = {},
    onOpenLocationSettings: (deviceId: String) -> Unit = {},
    onCreateGeofence: (
        deviceId: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int,
        alertOnEnter: Boolean,
        alertOnExit: Boolean
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onToggleGeofence: (deviceId: String, fenceId: String, enabled: Boolean) -> Unit = { _, _, _ -> },
    onDeleteGeofence: (deviceId: String, fenceId: String) -> Unit = { _, _ -> }
) {
    val cfg = LocalGlassConfig.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var activePanel by remember { mutableStateOf("overview") }
    var showCreateGeofenceDialog by remember { mutableStateOf(false) }

    val locationTracker = remember(context) { ControllerLocationTracker(context) }
    var myLocation by remember { mutableStateOf(locationTracker.getCurrentSnapshot()) }
    var requestedLocationPermOnce by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        myLocation = locationTracker.getCurrentSnapshot()
        if (locationTracker.hasLocationPermission()) {
            locationTracker.startTracking { snap -> myLocation = snap }
        }
    }

    val gpsTabActive = activePanel == "gps" || activePanel == "all"
    LaunchedEffect(gpsTabActive) {
        if (gpsTabActive && !locationTracker.hasLocationPermission() && !requestedLocationPermOnce) {
            requestedLocationPermOnce = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    DisposableEffect(gpsTabActive, lifecycleOwner) {
        if (gpsTabActive) {
            if (locationTracker.hasLocationPermission()) {
                locationTracker.startTracking { snap -> myLocation = snap }
            } else {
                myLocation = locationTracker.getCurrentSnapshot()
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && gpsTabActive) {
                if (locationTracker.hasLocationPermission()) {
                    locationTracker.startTracking { snap -> myLocation = snap }
                } else {
                    myLocation = locationTracker.getCurrentSnapshot()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            locationTracker.stopTracking()
        }
    }

    if (device == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Pilih perangkat target terlebih dahulu.", color = NexusColors.TextMuted)
        }
        return
    }

    LaunchedEffect(device.id, device.online, cfg.autoRefreshEnabled, cfg.autoRefreshIntervalSec) {
        if (!cfg.autoRefreshEnabled || !device.online) return@LaunchedEffect
        while (isActive) {
            delay(cfg.autoRefreshIntervalSec * 1000L)
            if (device.online) {
                onRefreshTelemetry(device.id, false)
            }
        }
    }

    val history = device.monitoringHistory.takeLast(cfg.monitoringRetentionCap.coerceIn(10, 60))
    val storagePct = if (device.storageTotalGb > 0) {
        ((device.storageUsedGb / device.storageTotalGb) * 100.0).coerceIn(0.0, 100.0)
    } else 0.0
    val ramPct = if (device.ramTotalMb > 0) {
        ((device.ramUsedMb * 100f) / device.ramTotalMb).coerceIn(0f, 100f)
    } else 0f

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassSubNavBar(
                tabs = listOf(
                    SubPanelTab("overview", "Ringkasan & Baterai"),
                    SubPanelTab("memory", "RAM & Storage"),
                    SubPanelTab("network", "Jaringan & Layanan"),
                    SubPanelTab("gps", "Lokasi & Geofence"),
                    SubPanelTab("all", "Semua")
                ),
                selectedKey = activePanel,
                onSelect = { activePanel = it }
            )
        }

        // Kontrol Live Monitoring selalu tampil di atas sebagai ringkasan kontrol
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), accent = cfg.backgroundStyle.primaryGlow) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Monitor Perangkat — ${device.name}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                            Text(
                                text = "Sinkron terakhir: ${device.lastSyncAt ?: "Menunggu data Agen"}",
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                        Box(
                            modifier = Modifier
                                .background(
                                    if (device.online && wsConnected) NexusColors.EmeraldOk.copy(alpha = 0.16f) else NexusColors.AmberWarn.copy(alpha = 0.16f),
                                    RoundedCornerShape(999.dp)
                                )
                                .border(
                                    1.dp,
                                    if (device.online && wsConnected) NexusColors.EmeraldOk.copy(alpha = 0.45f) else NexusColors.AmberWarn.copy(alpha = 0.45f),
                                    RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (device.online && wsConnected) "Live Aktif" else "Agen Terputus",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (device.online && wsConnected) NexusColors.EmeraldOk else NexusColors.AmberWarn
                            )
                        }
                    }

                    if (!device.online) {
                        val isReconnecting = reconnectingDeviceId == device.id
                        Text(
                            text = "Perangkat sedang luring (offline). Menampilkan data telemetri terakhir yang tersimpan di server.",
                            fontSize = 12.sp,
                            color = NexusColors.AmberWarn
                        )
                        Button(
                            onClick = { onReconnectDevice(device.id) },
                            enabled = !isReconnecting,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NexusColors.AmberWarn,
                                contentColor = Color(0xFF040814)
                            )
                        ) {
                            if (isReconnecting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF040814))
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isReconnecting) "Menghubungkan Kembali..." else "Hubungkan Kembali",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Pembaruan Otomatis Hemat Baterai", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = NexusColors.TextPrimary)
                            Text("Interval aktif: setiap ${cfg.autoRefreshIntervalSec} detik", fontSize = 11.sp, color = NexusColors.TextMuted)
                        }
                        Switch(
                            checked = cfg.autoRefreshEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateConfig { it.copy(autoRefreshEnabled = enabled) }
                            }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 20, 30).forEach { sec ->
                            FilterChip(
                                selected = cfg.autoRefreshIntervalSec == sec,
                                onClick = { onUpdateConfig { it.copy(autoRefreshIntervalSec = sec) } },
                                label = { Text("${sec}d") }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = { onRefreshTelemetry(device.id, true) },
                            enabled = device.online && !isRefreshing,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NexusColors.CyanAccent,
                                contentColor = Color(0xFF040814)
                            )
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF040814))
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(5.dp))
                            Text("Segarkan", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (activePanel == "overview" || activePanel == "all") {
            item {
                MonitorSectionCard(title = "Info Perangkat", icon = Icons.Rounded.Smartphone, accent = NexusColors.BlueAccent) {
                    MonitorKeyValue("Nama Perangkat", device.name)
                    MonitorKeyValue("Pabrikan & Model", "${device.manufacturer} ${device.model}")
                    MonitorKeyValue("Versi Android & SDK", "Android ${device.androidVersion} (API ${device.sdkVersion})")
                    MonitorKeyValue("Waktu Aktif (Uptime)", formatUptime(device.uptimeMs))
                    MonitorKeyValue("Versi Aplikasi Agen", device.agentVersion)
                    MonitorKeyValue("ID Perangkat", device.id)
                }
            }

            item {
                MonitorSectionCard(title = "Monitor Baterai", icon = Icons.Rounded.BatteryChargingFull, accent = NexusColors.EmeraldOk) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text("${device.batteryLevel}%", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = NexusColors.EmeraldOk)
                        Text(
                            text = if (device.isCharging) "Sedang Mengisi (${device.chargingSource})" else "Tidak Mengisi",
                            fontSize = 12.sp,
                            color = NexusColors.TextPrimary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (device.batteryLevel / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = NexusColors.EmeraldOk,
                        trackColor = Color(0x28FFFFFF)
                    )
                    MonitorKeyValue("Kesehatan Baterai", device.batteryHealth)
                    MonitorKeyValue("Suhu Baterai", device.batteryTempC?.let { "$it °C" } ?: "Tidak tersedia")
                    MonitorKeyValue("Sumber Pengisian", device.chargingSource)

                    if (history.size >= 2) {
                        Spacer(Modifier.height(4.dp))
                        Text("Riwayat Baterai (${history.size} titik)", fontSize = 11.sp, color = NexusColors.TextMuted)
                        SparklineChart(
                            values = history.map { it.batteryLevel.toFloat() },
                            maxValue = 100f,
                            lineColor = NexusColors.EmeraldOk
                        )
                    }
                }
            }
        }

        if (activePanel == "memory" || activePanel == "all") {
            item {
                MonitorSectionCard(title = "Monitor Penyimpanan", icon = Icons.Rounded.Storage, accent = NexusColors.CyanAccent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "${String.format(Locale.US, "%.1f", device.storageUsedGb)} / ${String.format(Locale.US, "%.1f", device.storageTotalGb)} GB",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexusColors.CyanAccent
                        )
                        Text("${storagePct.toInt()}% Terpakai", fontSize = 12.sp, color = NexusColors.TextPrimary)
                    }
                    LinearProgressIndicator(
                        progress = { (storagePct / 100.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = NexusColors.CyanAccent,
                        trackColor = Color(0x28FFFFFF)
                    )
                    MonitorKeyValue("Ruang Tersedia", "${String.format(Locale.US, "%.1f", device.storageAvailableGb)} GB")
                    if (history.size >= 2) {
                        Spacer(Modifier.height(4.dp))
                        Text("Tren Penggunaan Penyimpanan", fontSize = 11.sp, color = NexusColors.TextMuted)
                        SparklineChart(
                            values = history.map { pt ->
                                if (pt.storageTotalGb > 0) ((pt.storageUsedGb / pt.storageTotalGb) * 100.0).toFloat() else 0f
                            },
                            maxValue = 100f,
                            lineColor = NexusColors.CyanAccent
                        )
                    }
                }
            }

            item {
                MonitorSectionCard(title = "Monitor Memori (RAM)", icon = Icons.Rounded.Memory, accent = NexusColors.VioletAccent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "${device.ramUsedMb} / ${device.ramTotalMb} MB",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexusColors.VioletAccent
                        )
                        Text("${ramPct.toInt()}% Estimasi Terpakai", fontSize = 12.sp, color = NexusColors.TextPrimary)
                    }
                    LinearProgressIndicator(
                        progress = { (ramPct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = NexusColors.VioletAccent,
                        trackColor = Color(0x28FFFFFF)
                    )
                    MonitorKeyValue("RAM Tersedia", "${device.ramAvailableMb} MB")
                    Text(
                        text = "Info: Data memori diambil dari ActivityManager.MemoryInfo Android yang tersedia untuk aplikasi.",
                        fontSize = 11.sp,
                        color = NexusColors.TextMuted
                    )
                    if (history.size >= 2) {
                        Spacer(Modifier.height(4.dp))
                        Text("Riwayat Penggunaan RAM", fontSize = 11.sp, color = NexusColors.TextMuted)
                        SparklineChart(
                            values = history.map { pt ->
                                if (pt.ramTotalMb > 0) ((pt.ramUsedMb * 100f) / pt.ramTotalMb) else 0f
                            },
                            maxValue = 100f,
                            lineColor = NexusColors.VioletAccent
                        )
                    }
                }
            }
        }

        if (activePanel == "network" || activePanel == "all") {
            item {
                MonitorSectionCard(title = "Monitor Jaringan", icon = Icons.Rounded.Wifi, accent = NexusColors.CyanAccent) {
                    MonitorKeyValue("Status Koneksi", if (device.online) "Online (Terhubung)" else "Offline (Terputus)")
                    MonitorKeyValue("Ketersediaan Internet", if (device.networkAvailable) "Tersedia" else "Tidak Tersedia")
                    MonitorKeyValue("Wi-Fi", if (device.wifiConnected) "Terhubung" else "Terputus")
                    MonitorKeyValue("Data Seluler", if (device.mobileDataActive) "Aktif" else "Tidak Aktif")
                    MonitorKeyValue("Jenis Jaringan", NexusIdText.networkTypeLabel(device.networkType))
                    MonitorKeyValue(
                        "Kekuatan Sinyal",
                        device.signalStrengthLevel?.let { "$it / 4 bar" } ?: "Tidak tersedia oleh sistem"
                    )
                    MonitorKeyValue("Koneksi Terakhir", device.lastConnectedAt ?: "-")
                    MonitorKeyValue("Sinkronisasi Terakhir", device.lastSyncAt ?: "-")
                }
            }

            item {
                MonitorSectionCard(title = "Status Layanan & Keamanan", icon = Icons.Rounded.Shield, accent = NexusColors.EmeraldOk) {
                    ServiceStatusRow("Layanan Latar Agen", device.online)
                    ServiceStatusRow("Izin Aksesibilitas", device.hasAccessibilityPermission)
                    ServiceStatusRow("Admin Perangkat", device.hasAdminPermission)
                    ServiceStatusRow("Pengunci Aplikasi Aktif", device.appLockerActive)
                    MonitorKeyValue("Mode Penegakan", NexusIdText.lockModeLabel(device.enforcementMode))
                    MonitorKeyValue("Aplikasi Aktif Saat Ini", device.activeForegroundApp ?: "Layar Utama")
                    MonitorKeyValue("Heartbeat Terakhir", device.lastHeartbeatAt ?: "-")
                    if (!device.accessibilityStatusReason.isNullOrBlank()) {
                        Text(
                            text = device.accessibilityStatusReason,
                            fontSize = 11.sp,
                            color = if (device.appLockerActive) NexusColors.TextMuted else NexusColors.RoseAlert
                        )
                    }
                }
            }

            item {
                MonitorSectionCard(title = "Riwayat Koneksi & Retensi", icon = Icons.Rounded.Refresh, accent = NexusColors.BlueAccent) {
                    Text(
                        text = "Linimasa Koneksi (${history.size} rekaman terakhir):",
                        fontSize = 12.sp,
                        color = NexusColors.TextPrimary
                    )
                    if (history.isEmpty()) {
                        Text("Belum ada titik riwayat tersimpan.", fontSize = 11.sp, color = NexusColors.TextMuted)
                    } else {
                        ConnectionTimelineBar(history)
                    }
                    Text("Batas Riwayat Ditampilkan", fontSize = 12.sp, color = NexusColors.TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 30, 60).forEach { cap ->
                            FilterChip(
                                selected = cfg.monitoringRetentionCap == cap,
                                onClick = { onUpdateConfig { it.copy(monitoringRetentionCap = cap) } },
                                label = { Text("$cap titik") }
                            )
                        }
                    }
                }
            }
        }

        if (activePanel == "gps" || activePanel == "all") {
            item {
                val loc = device.location
                val distanceMetrics: TargetDistanceMetrics? = remember(loc, myLocation) {
                    val myLat = myLocation.latitude
                    val myLng = myLocation.longitude
                    if (loc != null && myLat != null && myLng != null) {
                        ControllerLocationTracker.calculateDistanceMetrics(
                            myLat = myLat,
                            myLng = myLng,
                            targetLat = loc.latitude,
                            targetLng = loc.longitude
                        )
                    } else {
                        null
                    }
                }

                MonitorSectionCard(title = "Peta & Lokasi GPS Real-Time", icon = Icons.Rounded.LocationOn, accent = NexusColors.CyanAccent) {
                    ServiceStatusRow("Izin Lokasi Target", device.hasLocationPermission)
                    ServiceStatusRow("Lokasi Latar Belakang", device.hasBackgroundLocationPermission)
                    ServiceStatusRow("Sensor GPS Target", device.gpsEnabled)
                    ServiceStatusRow("Lokasi HP Saya (Pengendali)", myLocation.hasPermission && myLocation.providerEnabled)

                    if (distanceMetrics != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x2622D3EE), RoundedCornerShape(14.dp))
                                .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Jarak Anda ke ${device.name}: ${distanceMetrics.formattedDistance}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.CyanAccent
                                )
                                Text(
                                    text = "Arah ${distanceMetrics.compassLabel} (${distanceMetrics.bearingDegrees.roundToInt()}°) · Akurasi Anda ±${myLocation.accuracyMeters?.roundToInt() ?: "-"} m · Target ±${loc?.accuracyMeters?.roundToInt() ?: "-"} m",
                                    fontSize = 11.sp,
                                    color = NexusColors.TextPrimary
                                )
                            }
                        }
                    } else if (!myLocation.hasPermission) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x22F59E0B), RoundedCornerShape(14.dp))
                                .border(1.dp, NexusColors.AmberWarn.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Aktifkan izin lokasi di HP Anda agar jarak akurat antara Anda dan HP Target tampil di peta.",
                                    fontSize = 11.sp,
                                    color = NexusColors.AmberWarn
                                )
                                Button(
                                    onClick = {
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NexusColors.AmberWarn,
                                        contentColor = Color(0xFF040814)
                                    )
                                ) {
                                    Icon(Icons.Rounded.NearMe, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Aktifkan Lokasi Saya", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        }
                    } else if (!myLocation.providerEnabled) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x22F59E0B), RoundedCornerShape(14.dp))
                                .border(1.dp, NexusColors.AmberWarn.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "GPS di HP Anda sedang nonaktif. Aktifkan lokasi agar jarak ke HP Target dapat dihitung.",
                                    fontSize = 11.sp,
                                    color = NexusColors.AmberWarn
                                )
                                Button(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NexusColors.AmberWarn,
                                        contentColor = Color(0xFF040814)
                                    )
                                ) {
                                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Aktifkan GPS HP Saya", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        }
                    } else if (myLocation.latitude == null) {
                        Text(
                            text = "Sedang mengunci posisi GPS HP Saya...",
                            fontSize = 11.sp,
                            color = NexusColors.TextMuted
                        )
                    } else if (loc == null) {
                        Text(
                            text = "Posisi HP Saya aktif (±${myLocation.accuracyMeters?.roundToInt() ?: "-"} m). Menunggu koordinat GPS HP Target...",
                            fontSize = 11.sp,
                            color = NexusColors.CyanAccent
                        )
                    }

                    LiveGpsMapView(
                        deviceName = device.name,
                        location = loc,
                        myLocation = myLocation,
                        distanceLabel = distanceMetrics?.formattedDistance,
                        history = device.locationHistory,
                        geofences = device.geofences
                    )

                    if (loc != null) {
                        MonitorKeyValue(
                            "Koordinat Target",
                            "${String.format(Locale.US, "%.6f", loc.latitude)}, ${String.format(Locale.US, "%.6f", loc.longitude)}"
                        )
                        MonitorKeyValue(
                            "Akurasi & Provider Target",
                            "${loc.accuracyMeters?.let { "${it.roundToInt()} m" } ?: "-"} · ${loc.provider.uppercase()}"
                        )
                        MonitorKeyValue(
                            "Kecepatan Target",
                            loc.speedMps?.let { "${String.format(Locale.US, "%.1f", it * 3.6)} km/j" } ?: "0.0 km/j"
                        )
                        MonitorKeyValue("Jejak Tersimpan", "${device.locationHistory.size} titik posisi")
                        MonitorKeyValue("Pembaruan Lokasi Target", loc.updatedAt.ifBlank { "-" })
                    } else {
                        Text(
                            text = "Koordinat GPS target belum tersedia. Pastikan izin lokasi Agen aktif dan tekan Segarkan GPS.",
                            fontSize = 12.sp,
                            color = NexusColors.AmberWarn
                        )
                    }

                    if (myLocation.latitude != null && myLocation.longitude != null) {
                        MonitorKeyValue(
                            "Koordinat HP Saya",
                            "${String.format(Locale.US, "%.6f", myLocation.latitude)}, ${String.format(Locale.US, "%.6f", myLocation.longitude)} (±${myLocation.accuracyMeters?.roundToInt() ?: "-"} m)"
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onRequestGpsLocation(device.id)
                                if (locationTracker.hasLocationPermission()) {
                                    locationTracker.requestSingleRefresh { snap -> myLocation = snap }
                                }
                            },
                            enabled = device.online,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NexusColors.CyanAccent,
                                contentColor = Color(0xFF040814)
                            )
                        ) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Segarkan GPS", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                if (!locationTracker.hasLocationPermission()) {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else if (!locationTracker.isLocationEnabled()) {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                    }
                                } else {
                                    locationTracker.requestSingleRefresh { snap -> myLocation = snap }
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.NearMe, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Posisi Saya", fontSize = 12.sp)
                        }

                        if (loc != null && myLocation.latitude != null && myLocation.longitude != null) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val dirUri = Uri.parse(
                                            "https://www.google.com/maps/dir/?api=1&origin=${myLocation.latitude},${myLocation.longitude}&destination=${loc.latitude},${loc.longitude}&travelmode=driving"
                                        )
                                        context.startActivity(Intent(Intent.ACTION_VIEW, dirUri))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Rute ke Target", fontSize = 12.sp)
                            }
                        }

                        if (loc != null) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val label = Uri.encode(device.name)
                                        val geoUri = Uri.parse("geo:${loc.latitude},${loc.longitude}?q=${loc.latitude},${loc.longitude}($label)")
                                        context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Buka di Peta", fontSize = 12.sp)
                            }
                        }

                        OutlinedButton(
                            onClick = { onOpenLocationSettings(device.id) },
                            enabled = device.online,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Setelan Lokasi", fontSize = 12.sp)
                        }
                    }
                }
            }

            item {
                MonitorSectionCard(title = "Zona Geofencing (${device.geofences.size})", icon = Icons.Rounded.Radar, accent = NexusColors.EmeraldOk) {
                    Text(
                        text = "Terima peringatan otomatis saat perangkat target memasuki atau meninggalkan radius zona aman.",
                        fontSize = 11.sp,
                        color = NexusColors.TextMuted
                    )

                    Button(
                        onClick = { showCreateGeofenceDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NexusColors.EmeraldOk,
                            contentColor = Color(0xFF040814)
                        )
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tambah Zona Geofence", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    if (device.geofences.isEmpty()) {
                        Text(
                            text = "Belum ada zona geofence untuk perangkat ini.",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            device.geofences.forEach { fence ->
                                val loc = device.location
                                val distMeters = if (loc != null) {
                                    haversineMeters(loc.latitude, loc.longitude, fence.latitude, fence.longitude).roundToInt()
                                } else null
                                GeofenceZoneCard(
                                    fence = fence,
                                    distanceMeters = distMeters,
                                    onToggle = { enabled -> onToggleGeofence(device.id, fence.id, enabled) },
                                    onDelete = { onDeleteGeofence(device.id, fence.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "NEXUS REMOTE · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    fontSize = 11.sp,
                    color = NexusColors.TextMuted
                )
            }
        }
    }

    if (showCreateGeofenceDialog) {
        CreateGeofenceDialog(
            initialLat = device.location?.latitude,
            initialLng = device.location?.longitude,
            onDismiss = { showCreateGeofenceDialog = false },
            onConfirm = { name, lat, lng, radius, onEnter, onExit ->
                showCreateGeofenceDialog = false
                onCreateGeofence(device.id, name, lat, lng, radius, onEnter, onExit)
            }
        )
    }
}

@Composable
private fun MonitorSectionCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    content: @Composable () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), accent = accent) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .background(accent.copy(alpha = 0.18f), RoundedCornerShape(9.dp))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                }
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
            }
            content()
        }
    }
}

@Composable
private fun MonitorKeyValue(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = NexusColors.TextMuted)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = NexusColors.TextPrimary)
    }
}

@Composable
private fun ServiceStatusRow(label: String, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 12.sp, color = NexusColors.TextMuted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                imageVector = if (active) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (active) NexusColors.EmeraldOk else NexusColors.AmberWarn,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (active) "Aktif" else "Nonaktif",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) NexusColors.EmeraldOk else NexusColors.AmberWarn
            )
        }
    }
}

@Composable
private fun SparklineChart(
    values: List<Float>,
    maxValue: Float,
    lineColor: Color
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(68.dp)
            .background(Color(0x38020617), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        if (values.size < 2) return@Canvas
        val path = Path()
        val safeMax = maxValue.coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)

        values.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalized = (value / safeMax).coerceIn(0f, 1f)
            val y = size.height - (normalized * size.height)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            brush = Brush.horizontalGradient(listOf(lineColor.copy(alpha = 0.7f), lineColor)),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )

        val lastVal = values.last()
        val lastY = size.height - ((lastVal / safeMax).coerceIn(0f, 1f) * size.height)
        drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(size.width, lastY))
    }
}

@Composable
private fun ConnectionTimelineBar(history: List<TelemetryHistoryPoint>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .background(Color(0x33020617), RoundedCornerShape(999.dp))
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        history.forEach { point ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .background(
                        if (point.online) NexusColors.EmeraldOk else NexusColors.RoseAlert.copy(alpha = 0.75f),
                        CircleShape
                    )
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveGpsMapView(
    deviceName: String,
    location: DeviceLocationInfo?,
    myLocation: ControllerLocationSnapshot,
    distanceLabel: String?,
    history: List<LocationHistoryPoint>,
    geofences: List<GeofenceZone>
) {
    var mapStyle by remember { mutableStateOf("street") }
    var recenterTrigger by remember { mutableStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }

    val hasMyCoords = myLocation.latitude != null && myLocation.longitude != null

    val mapPayloadJson = remember(deviceName, location, myLocation, distanceLabel, history, geofences, mapStyle, recenterTrigger) {
        val histArr = JSONArray()
        history.forEach { pt ->
            histArr.put(
                JSONObject()
                    .put("lat", pt.latitude)
                    .put("lng", pt.longitude)
            )
        }
        val fenceArr = JSONArray()
        geofences.forEach { f ->
            fenceArr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("name", f.name)
                    .put("lat", f.latitude)
                    .put("lng", f.longitude)
                    .put("radius", f.radiusMeters)
                    .put("enabled", f.enabled)
                    .put("status", f.lastStatus)
            )
        }
        JSONObject()
            .put("style", mapStyle)
            .put("deviceName", deviceName)
            .put("hasLocation", location != null)
            .put("lat", location?.latitude ?: JSONObject.NULL)
            .put("lng", location?.longitude ?: JSONObject.NULL)
            .put("accuracy", location?.accuracyMeters ?: 25.0)
            .put("hasMyLocation", hasMyCoords)
            .put("myLat", myLocation.latitude ?: JSONObject.NULL)
            .put("myLng", myLocation.longitude ?: JSONObject.NULL)
            .put("myAccuracy", myLocation.accuracyMeters?.toDouble() ?: 25.0)
            .put("distanceLabel", distanceLabel ?: "")
            .put("history", histArr)
            .put("geofences", fenceArr)
            .put("recenterToken", recenterTrigger)
            .toString()
    }

    LaunchedEffect(pageLoaded, mapPayloadJson) {
        if (pageLoaded) {
            webViewRef?.evaluateJavascript("if (window.updateNexusMap) window.updateNexusMap($mapPayloadJson);", null)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                "street" to "Peta Jalan",
                "satellite" to "Satelit",
                "dark" to "Mode Gelap"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = mapStyle == key,
                    onClick = { mapStyle = key },
                    label = { Text(label, fontSize = 11.sp) }
                )
            }
            Spacer(Modifier.weight(1f))
            if (location != null || hasMyCoords || geofences.isNotEmpty()) {
                OutlinedButton(
                    onClick = { recenterTrigger++ },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = "Pusatkan Peta", modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pusatkan", fontSize = 11.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = Modifier.size(9.dp).background(NexusColors.EmeraldOk, CircleShape))
                Text("HP Target", fontSize = 11.sp, color = NexusColors.TextMuted)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = Modifier.size(9.dp).background(NexusColors.CyanAccent, CircleShape))
                Text("Posisi Saya", fontSize = 11.sp, color = NexusColors.TextMuted)
            }
            if (distanceLabel != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.width(12.dp).height(2.dp).background(NexusColors.AmberWarn))
                    Text("Jarak: $distanceLabel", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.AmberWarn)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A1428))
                .border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(14.dp))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        settings.userAgentString = "NexusRemoteController/1.1 (Android)"
                        setBackgroundColor(android.graphics.Color.parseColor("#0A1428"))
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                pageLoaded = true
                                view?.evaluateJavascript(
                                    "if (window.updateNexusMap) window.updateNexusMap($mapPayloadJson);",
                                    null
                                )
                            }
                        }
                        setOnTouchListener { v, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN,
                                MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                                MotionEvent.ACTION_UP,
                                MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                            false
                        }
                        loadDataWithBaseURL(
                            "https://nexus-map.local/",
                            NEXUS_LEAFLET_MAP_HTML,
                            "text/html",
                            "utf-8",
                            null
                        )
                    }
                },
                onRelease = { view ->
                    if (webViewRef === view) webViewRef = null
                    runCatching {
                        view.stopLoading()
                        view.destroy()
                    }
                }
            )

            if (location == null && !hasMyCoords) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp, start = 12.dp, end = 12.dp)
                        .background(Color(0xD9020617), RoundedCornerShape(999.dp))
                        .border(1.dp, NexusColors.AmberWarn.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Menunggu koordinat GPS...",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NexusColors.AmberWarn
                    )
                }
            }
        }
    }
}

private val NEXUS_LEAFLET_MAP_HTML = """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
<style>
  html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: #0a1428; overflow: hidden; font-family: sans-serif; }
  .nexus-pin {
    width: 18px; height: 18px; border-radius: 50%;
    background: #10b981; border: 3px solid #ffffff;
    box-shadow: 0 0 14px rgba(16, 185, 129, 0.9);
  }
  .nexus-me-pin {
    width: 16px; height: 16px; border-radius: 50%;
    background: #38bdf8; border: 3px solid #ffffff;
    box-shadow: 0 0 14px rgba(56, 189, 248, 0.95);
  }
  .nexus-dist-badge {
    display: inline-block;
    padding: 3px 8px;
    border-radius: 999px;
    background: rgba(4, 8, 20, 0.9);
    border: 1.5px solid #fbbf24;
    color: #fde68a;
    font-size: 11px;
    font-weight: 700;
    white-space: nowrap;
    box-shadow: 0 2px 8px rgba(0, 0, 0, 0.45);
    transform: translate(-50%, -50%);
  }
  .fallback-wrap {
    position: relative; width: 100%; height: 100%; overflow: hidden;
    background: #0f172a; touch-action: none; user-select: none;
  }
  .fallback-tiles, .fallback-overlay { position: absolute; inset: 0; }
  .fallback-tile { position: absolute; width: 256px; height: 256px; pointer-events: none; }
  .fallback-zoom {
    position: absolute; right: 10px; top: 10px; z-index: 20;
    display: flex; flex-direction: column; gap: 6px;
  }
  .fallback-btn {
    width: 32px; height: 32px; border-radius: 8px; border: 1px solid rgba(255,255,255,0.25);
    background: rgba(10, 20, 40, 0.88); color: #f8fafc; font-size: 18px; font-weight: bold;
  }
</style>
</head>
<body>
<div id="map"></div>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<script>
(function() {
  var state = {
    style: 'street',
    deviceName: 'Target',
    hasLocation: false,
    lat: -2.5,
    lng: 118.0,
    accuracy: 25,
    hasMyLocation: false,
    myLat: null,
    myLng: null,
    myAccuracy: 25,
    distanceLabel: '',
    history: [],
    geofences: [],
    recenterToken: 0
  };
  var lastRecenterToken = -1;
  var hadAnyLocationBefore = false;
  var hadBothLocationsBefore = false;

  var tileUrls = {
    street: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
    satellite: 'https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}',
    dark: 'https://a.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}.png'
  };

  // --- Mode 1: Leaflet full interactive map ---
  var map = null;
  var activeTileLayer = null;
  var currentStyle = '';
  var overlayGroup = null;

  function initLeaflet() {
    if (typeof L === 'undefined' || map) return false;
    map = L.map('map', { zoomControl: true, attributionControl: false }).setView([-2.5, 118.0], 4);
    overlayGroup = L.layerGroup().addTo(map);
    setLeafletTile(state.style);
    return true;
  }

  function setLeafletTile(style) {
    if (!map || currentStyle === style) return;
    currentStyle = style;
    if (activeTileLayer) map.removeLayer(activeTileLayer);
    var url = tileUrls[style] || tileUrls.street;
    activeTileLayer = L.tileLayer(url, { maxZoom: 19, crossOrigin: true }).addTo(map);
  }

  function renderLeaflet(data) {
    if (!initLeaflet()) return false;
    setLeafletTile(data.style || 'street');
    overlayGroup.clearLayers();

    if (Array.isArray(data.geofences)) {
      data.geofences.forEach(function(f) {
        var color = !f.enabled ? '#94a3b8' : (f.status === 'INSIDE' ? '#10b981' : '#38bdf8');
        L.circle([f.lat, f.lng], {
          radius: f.radius || 200,
          color: color,
          weight: 2,
          fillColor: color,
          fillOpacity: f.enabled ? 0.18 : 0.06
        }).bindPopup(f.name + ' (' + f.radius + 'm)').addTo(overlayGroup);
      });
    }

    if (Array.isArray(data.history) && data.history.length >= 2) {
      var pts = data.history.map(function(p) { return [p.lat, p.lng]; });
      L.polyline(pts, { color: '#38bdf8', weight: 3, opacity: 0.72 }).addTo(overlayGroup);
    }

    var hasTarget = data.hasLocation && typeof data.lat === 'number' && typeof data.lng === 'number';
    var hasMe = data.hasMyLocation && typeof data.myLat === 'number' && typeof data.myLng === 'number';

    if (hasMe && hasTarget) {
      L.polyline([[data.myLat, data.myLng], [data.lat, data.lng]], {
        color: '#fbbf24',
        weight: 2.5,
        dashArray: '7, 6',
        opacity: 0.92
      }).addTo(overlayGroup);

      if (data.distanceLabel) {
        var midLat = (data.myLat + data.lat) / 2;
        var midLng = (data.myLng + data.lng) / 2;
        var distIcon = L.divIcon({
          className: '',
          html: '<div class="nexus-dist-badge">' + data.distanceLabel + '</div>',
          iconSize: [0, 0]
        });
        L.marker([midLat, midLng], { icon: distIcon, interactive: false }).addTo(overlayGroup);
      }
    }

    if (hasMe) {
      L.circle([data.myLat, data.myLng], {
        radius: Math.max(8, data.myAccuracy || 25),
        color: '#38bdf8',
        weight: 1,
        fillColor: '#38bdf8',
        fillOpacity: 0.15
      }).addTo(overlayGroup);

      var meIcon = L.divIcon({ className: '', html: '<div class="nexus-me-pin"></div>', iconSize: [16, 16], iconAnchor: [8, 8] });
      L.marker([data.myLat, data.myLng], { icon: meIcon }).bindPopup('Posisi Saya').addTo(overlayGroup);
    }

    if (hasTarget) {
      L.circle([data.lat, data.lng], {
        radius: Math.max(10, data.accuracy || 25),
        color: '#10b981',
        weight: 1,
        fillColor: '#10b981',
        fillOpacity: 0.16
      }).addTo(overlayGroup);

      var icon = L.divIcon({ className: '', html: '<div class="nexus-pin"></div>', iconSize: [18, 18], iconAnchor: [9, 9] });
      var targetPopup = (data.deviceName || 'HP Target') + (data.distanceLabel ? ' · ' + data.distanceLabel : '');
      L.marker([data.lat, data.lng], { icon: icon }).bindPopup(targetPopup).addTo(overlayGroup);
    }

    var shouldFocus = (data.recenterToken !== lastRecenterToken) ||
      ((hasTarget || hasMe) && !hadAnyLocationBefore) ||
      (hasTarget && hasMe && !hadBothLocationsBefore);

    if (shouldFocus) {
      if (hasTarget && hasMe) {
        var bounds = L.latLngBounds([[data.myLat, data.myLng], [data.lat, data.lng]]);
        map.fitBounds(bounds, { padding: [46, 46], maxZoom: 17, animate: true });
      } else if (hasTarget) {
        map.setView([data.lat, data.lng], Math.max(map.getZoom(), 16), { animate: true });
      } else if (hasMe) {
        map.setView([data.myLat, data.myLng], Math.max(map.getZoom(), 16), { animate: true });
      } else if (Array.isArray(data.geofences) && data.geofences.length > 0) {
        map.setView([data.geofences[0].lat, data.geofences[0].lng], 15, { animate: true });
      }
    }

    if (hasTarget || hasMe) hadAnyLocationBefore = true;
    if (hasTarget && hasMe) hadBothLocationsBefore = true;
    lastRecenterToken = data.recenterToken;
    return true;
  }

  // --- Mode 2: Zero-dependency slippy tile fallback if CDN fails ---
  var fb = { inited: false, centerLat: -2.5, centerLng: 118.0, zoom: 4, tilesDiv: null, svg: null, dragging: false, lastX: 0, lastY: 0 };

  function latLngToWorldPx(lat, lng, zoom) {
    var scale = 256 * Math.pow(2, zoom);
    var x = (lng + 180) / 360 * scale;
    var sinLat = Math.sin(lat * Math.PI / 180);
    var y = (0.5 - Math.log((1 + sinLat) / (1 - sinLat)) / (4 * Math.PI)) * scale;
    return { x: x, y: y };
  }

  function initFallback() {
    if (fb.inited) return;
    fb.inited = true;
    var host = document.getElementById('map');
    host.innerHTML = '';
    var wrap = document.createElement('div');
    wrap.className = 'fallback-wrap';
    fb.tilesDiv = document.createElement('div');
    fb.tilesDiv.className = 'fallback-tiles';
    var svgNS = 'http://www.w3.org/2000/svg';
    fb.svg = document.createElementNS(svgNS, 'svg');
    fb.svg.setAttribute('class', 'fallback-overlay');
    fb.svg.setAttribute('width', '100%');
    fb.svg.setAttribute('height', '100%');
    var zoomBox = document.createElement('div');
    zoomBox.className = 'fallback-zoom';
    var btnIn = document.createElement('button');
    btnIn.className = 'fallback-btn';
    btnIn.textContent = '+';
    btnIn.onclick = function() { fb.zoom = Math.min(18, fb.zoom + 1); drawFallback(); };
    var btnOut = document.createElement('button');
    btnOut.className = 'fallback-btn';
    btnOut.textContent = '-';
    btnOut.onclick = function() { fb.zoom = Math.max(3, fb.zoom - 1); drawFallback(); };
    zoomBox.appendChild(btnIn);
    zoomBox.appendChild(btnOut);
    wrap.appendChild(fb.tilesDiv);
    wrap.appendChild(fb.svg);
    wrap.appendChild(zoomBox);
    host.appendChild(wrap);

    wrap.addEventListener('pointerdown', function(e) { fb.dragging = true; fb.lastX = e.clientX; fb.lastY = e.clientY; });
    window.addEventListener('pointerup', function() { fb.dragging = false; });
    wrap.addEventListener('pointermove', function(e) {
      if (!fb.dragging) return;
      var dx = e.clientX - fb.lastX;
      var dy = e.clientY - fb.lastY;
      fb.lastX = e.clientX; fb.lastY = e.clientY;
      var scale = 256 * Math.pow(2, fb.zoom);
      fb.centerLng -= (dx / scale) * 360;
      var w = latLngToWorldPx(fb.centerLat, fb.centerLng, fb.zoom);
      var ny = Math.max(0, Math.min(scale, w.y - dy));
      var n = Math.PI - 2 * Math.PI * ny / scale;
      fb.centerLat = (180 / Math.PI) * Math.atan(0.5 * (Math.exp(n) - Math.exp(-n)));
      drawFallback();
    });
  }

  function drawFallback() {
    initFallback();
    var host = document.getElementById('map');
    var w = host.clientWidth || 320;
    var h = host.clientHeight || 280;
    var z = fb.zoom;
    var maxTile = Math.pow(2, z);
    var centerPx = latLngToWorldPx(fb.centerLat, fb.centerLng, z);
    var startX = centerPx.x - w / 2;
    var startY = centerPx.y - h / 2;
    var minTx = Math.floor(startX / 256);
    var maxTx = Math.floor((startX + w) / 256);
    var minTy = Math.floor(startY / 256);
    var maxTy = Math.floor((startY + h) / 256);

    fb.tilesDiv.innerHTML = '';
    var tpl = tileUrls[state.style] || tileUrls.street;
    for (var tx = minTx; tx <= maxTx; tx++) {
      for (var ty = minTy; ty <= maxTy; ty++) {
        if (ty < 0 || ty >= maxTile) continue;
        var wrapTx = ((tx % maxTile) + maxTile) % maxTile;
        var img = document.createElement('img');
        img.className = 'fallback-tile';
        img.style.left = Math.round(tx * 256 - startX) + 'px';
        img.style.top = Math.round(ty * 256 - startY) + 'px';
        img.src = tpl.replace('{z}', z).replace('{x}', wrapTx).replace('{y}', ty);
        fb.tilesDiv.appendChild(img);
      }
    }

    var svgNS = 'http://www.w3.org/2000/svg';
    fb.svg.innerHTML = '';
    var metersPerPx = 156543.03392 * Math.cos(fb.centerLat * Math.PI / 180) / Math.pow(2, z);

    if (Array.isArray(state.geofences)) {
      state.geofences.forEach(function(f) {
        var gp = latLngToWorldPx(f.lat, f.lng, z);
        var cx = gp.x - startX;
        var cy = gp.y - startY;
        var rPx = Math.max(8, (f.radius || 200) / metersPerPx);
        var color = !f.enabled ? '#94a3b8' : (f.status === 'INSIDE' ? '#10b981' : '#38bdf8');
        var c = document.createElementNS(svgNS, 'circle');
        c.setAttribute('cx', cx); c.setAttribute('cy', cy); c.setAttribute('r', rPx);
        c.setAttribute('stroke', color); c.setAttribute('stroke-width', '2');
        c.setAttribute('fill', color); c.setAttribute('fill-opacity', f.enabled ? '0.18' : '0.06');
        fb.svg.appendChild(c);
      });
    }

    if (Array.isArray(state.history) && state.history.length >= 2) {
      var ptsStr = state.history.map(function(p) {
        var hp = latLngToWorldPx(p.lat, p.lng, z);
        return (hp.x - startX) + ',' + (hp.y - startY);
      }).join(' ');
      var pl = document.createElementNS(svgNS, 'polyline');
      pl.setAttribute('points', ptsStr);
      pl.setAttribute('fill', 'none');
      pl.setAttribute('stroke', '#38bdf8');
      pl.setAttribute('stroke-width', '3');
      fb.svg.appendChild(pl);
    }

    var hasTarget = state.hasLocation && typeof state.lat === 'number' && typeof state.lng === 'number';
    var hasMe = state.hasMyLocation && typeof state.myLat === 'number' && typeof state.myLng === 'number';

    if (hasMe && hasTarget) {
      var pMe = latLngToWorldPx(state.myLat, state.myLng, z);
      var pT = latLngToWorldPx(state.lat, state.lng, z);
      var line = document.createElementNS(svgNS, 'line');
      line.setAttribute('x1', pMe.x - startX);
      line.setAttribute('y1', pMe.y - startY);
      line.setAttribute('x2', pT.x - startX);
      line.setAttribute('y2', pT.y - startY);
      line.setAttribute('stroke', '#fbbf24');
      line.setAttribute('stroke-width', '2.5');
      line.setAttribute('stroke-dasharray', '7,6');
      fb.svg.appendChild(line);

      if (state.distanceLabel) {
        var midX = (pMe.x + pT.x) / 2 - startX;
        var midY = (pMe.y + pT.y) / 2 - startY;
        var boxW = Math.max(54, state.distanceLabel.length * 7 + 16);
        var rect = document.createElementNS(svgNS, 'rect');
        rect.setAttribute('x', midX - boxW / 2);
        rect.setAttribute('y', midY - 11);
        rect.setAttribute('width', boxW);
        rect.setAttribute('height', 22);
        rect.setAttribute('rx', 11);
        rect.setAttribute('fill', 'rgba(4,8,20,0.9)');
        rect.setAttribute('stroke', '#fbbf24');
        rect.setAttribute('stroke-width', '1.5');
        fb.svg.appendChild(rect);

        var txt = document.createElementNS(svgNS, 'text');
        txt.setAttribute('x', midX);
        txt.setAttribute('y', midY + 4);
        txt.setAttribute('text-anchor', 'middle');
        txt.setAttribute('fill', '#fde68a');
        txt.setAttribute('font-size', '11');
        txt.setAttribute('font-weight', '700');
        txt.textContent = state.distanceLabel;
        fb.svg.appendChild(txt);
      }
    }

    if (hasMe) {
      var mePx = latLngToWorldPx(state.myLat, state.myLng, z);
      var meDot = document.createElementNS(svgNS, 'circle');
      meDot.setAttribute('cx', mePx.x - startX); meDot.setAttribute('cy', mePx.y - startY); meDot.setAttribute('r', '7');
      meDot.setAttribute('fill', '#38bdf8'); meDot.setAttribute('stroke', '#ffffff'); meDot.setAttribute('stroke-width', '3');
      fb.svg.appendChild(meDot);
    }

    if (hasTarget) {
      var mp = latLngToWorldPx(state.lat, state.lng, z);
      var mx = mp.x - startX;
      var my = mp.y - startY;
      var dot = document.createElementNS(svgNS, 'circle');
      dot.setAttribute('cx', mx); dot.setAttribute('cy', my); dot.setAttribute('r', '8');
      dot.setAttribute('fill', '#10b981'); dot.setAttribute('stroke', '#ffffff'); dot.setAttribute('stroke-width', '3');
      fb.svg.appendChild(dot);
    }
  }

  window.updateNexusMap = function(nextData) {
    if (!nextData) return;
    state = nextData;
    if (renderLeaflet(nextData)) return;
    var hasTarget = nextData.hasLocation && typeof nextData.lat === 'number' && typeof nextData.lng === 'number';
    var hasMe = nextData.hasMyLocation && typeof nextData.myLat === 'number' && typeof nextData.myLng === 'number';
    var shouldFocus = (nextData.recenterToken !== lastRecenterToken) ||
      ((hasTarget || hasMe) && !hadAnyLocationBefore) ||
      (hasTarget && hasMe && !hadBothLocationsBefore);

    if (shouldFocus) {
      if (hasTarget && hasMe) {
        fb.centerLat = (nextData.lat + nextData.myLat) / 2;
        fb.centerLng = (nextData.lng + nextData.myLng) / 2;
        var host = document.getElementById('map');
        var w = host ? (host.clientWidth || 320) : 320;
        var h = host ? (host.clientHeight || 280) : 280;
        var chosenZoom = 16;
        for (var z = 17; z >= 3; z--) {
          var p1 = latLngToWorldPx(nextData.myLat, nextData.myLng, z);
          var p2 = latLngToWorldPx(nextData.lat, nextData.lng, z);
          if (Math.abs(p1.x - p2.x) < w * 0.68 && Math.abs(p1.y - p2.y) < h * 0.68) {
            chosenZoom = z;
            break;
          }
        }
        fb.zoom = chosenZoom;
      } else if (hasTarget) {
        fb.centerLat = nextData.lat;
        fb.centerLng = nextData.lng;
        fb.zoom = Math.max(fb.zoom, 16);
      } else if (hasMe) {
        fb.centerLat = nextData.myLat;
        fb.centerLng = nextData.myLng;
        fb.zoom = Math.max(fb.zoom, 16);
      } else if (Array.isArray(nextData.geofences) && nextData.geofences.length > 0) {
        fb.centerLat = nextData.geofences[0].lat;
        fb.centerLng = nextData.geofences[0].lng;
        fb.zoom = 15;
      }
    }

    if (hasTarget || hasMe) hadAnyLocationBefore = true;
    if (hasTarget && hasMe) hadBothLocationsBefore = true;
    lastRecenterToken = nextData.recenterToken;
    drawFallback();
  };

  setTimeout(function() {
    if (typeof L === 'undefined') {
      drawFallback();
    } else {
      window.updateNexusMap(state);
    }
  }, 1500);
})();
</script>
</body>
</html>
""".trimIndent()

@Composable
private fun GeofenceZoneCard(
    fence: GeofenceZone,
    distanceMeters: Int?,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = when {
        !fence.enabled -> NexusColors.TextMuted
        fence.lastStatus == "INSIDE" -> NexusColors.EmeraldOk
        fence.lastStatus == "OUTSIDE" -> NexusColors.CyanAccent
        else -> NexusColors.AmberWarn
    }
    val statusLabel = when {
        !fence.enabled -> "Nonaktif"
        fence.lastStatus == "INSIDE" -> "Di Dalam Zona"
        fence.lastStatus == "OUTSIDE" -> "Di Luar Zona"
        else -> "Menunggu GPS"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x33020617), RoundedCornerShape(12.dp))
            .border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = fence.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = NexusColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .background(statusColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(statusLabel, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = statusColor)
                }
            }
            Text(
                text = "Radius ${fence.radiusMeters} m · ${String.format(Locale.US, "%.5f", fence.latitude)}, ${String.format(Locale.US, "%.5f", fence.longitude)}",
                fontSize = 11.sp,
                color = NexusColors.TextMuted
            )
            val distText = distanceMeters?.let { "Jarak saat ini: $it m · " } ?: ""
            val alertMode = listOfNotNull(
                if (fence.alertOnEnter) "Masuk" else null,
                if (fence.alertOnExit) "Keluar" else null
            ).joinToString(" & ").ifBlank { "Tanpa Notifikasi" }
            Text(
                text = "${distText}Peringatan: $alertMode",
                fontSize = 10.sp,
                color = NexusColors.TextMuted
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = fence.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = "Hapus zona", tint = NexusColors.RoseAlert)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateGeofenceDialog(
    initialLat: Double?,
    initialLng: Double?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, lat: Double, lng: Double, radiusMeters: Int, alertOnEnter: Boolean, alertOnExit: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var latText by remember { mutableStateOf(initialLat?.let { String.format(Locale.US, "%.6f", it) } ?: "") }
    var lngText by remember { mutableStateOf(initialLng?.let { String.format(Locale.US, "%.6f", it) } ?: "") }
    var radiusText by remember { mutableStateOf("250") }
    var alertOnEnter by remember { mutableStateOf(true) }
    var alertOnExit by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = NexusColors.TextPrimary,
        unfocusedTextColor = NexusColors.TextPrimary,
        focusedBorderColor = NexusColors.CyanAccent,
        unfocusedBorderColor = Color(0x38FFFFFF),
        focusedLabelColor = NexusColors.CyanAccent,
        unfocusedLabelColor = NexusColors.TextMuted
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0A1428),
        title = {
            Text("Tambah Zona Geofence", color = NexusColors.TextPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Nama Zona (mis. Rumah / Sekolah)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it; errorMsg = null },
                        label = { Text("Lintang") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lngText,
                        onValueChange = { lngText = it; errorMsg = null },
                        label = { Text("Bujur") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = radiusText,
                    onValueChange = { radiusText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                    label = { Text("Radius (meter: 25 – 100000)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(100 to "100m", 250 to "250m", 500 to "500m", 1000 to "1km", 2000 to "2km").forEach { (r, label) ->
                        FilterChip(
                            selected = radiusText.toIntOrNull() == r,
                            onClick = { radiusText = r.toString() },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alertOnEnter, onCheckedChange = { alertOnEnter = it })
                    Text("Notifikasi Masuk", fontSize = 12.sp, color = NexusColors.TextPrimary)
                    Spacer(Modifier.width(8.dp))
                    Checkbox(checked = alertOnExit, onCheckedChange = { alertOnExit = it })
                    Text("Notifikasi Keluar", fontSize = 12.sp, color = NexusColors.TextPrimary)
                }
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, fontSize = 11.sp, color = NexusColors.RoseAlert)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    val lat = latText.trim().replace(',', '.').toDoubleOrNull()
                    val lng = lngText.trim().replace(',', '.').toDoubleOrNull()
                    val radius = radiusText.trim().toIntOrNull()
                    when {
                        cleanName.isEmpty() -> errorMsg = "Nama zona wajib diisi."
                        lat == null || lat < -90.0 || lat > 90.0 -> errorMsg = "Koordinat lintang tidak valid."
                        lng == null || lng < -180.0 || lng > 180.0 -> errorMsg = "Koordinat bujur tidak valid."
                        radius == null || radius < 25 || radius > 100_000 -> errorMsg = "Radius harus antara 25 hingga 100.000 meter."
                        else -> onConfirm(cleanName, lat, lng, radius, alertOnEnter, alertOnExit)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = NexusColors.EmeraldOk, contentColor = Color(0xFF040814))
            ) {
                Text("Simpan Zona", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = NexusColors.TextMuted)
            }
        }
    )
}

private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val earthRadius = 6_371_000.0
    val dLat = (lat2 - lat1) * PI / 180.0
    val dLon = (lon2 - lon1) * PI / 180.0
    val a = sin(dLat / 2.0).pow(2.0) +
        cos(lat1 * PI / 180.0) * cos(lat2 * PI / 180.0) * sin(dLon / 2.0).pow(2.0)
    val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    return earthRadius * c
}

private fun formatUptime(uptimeMs: Long): String {
    if (uptimeMs <= 0L) return "Belum tersedia"
    val totalSec = uptimeMs / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return "${hours}j ${mins}m ${secs}d"
}
