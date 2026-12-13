package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.TelemetryHistoryPoint
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

@Composable
fun DeviceMonitorScreen(
    device: DeviceTelemetry?,
    wsConnected: Boolean,
    isRefreshing: Boolean,
    reconnectingDeviceId: String? = null,
    onRefreshTelemetry: (deviceId: String, showToast: Boolean) -> Unit,
    onUpdateConfig: ((com.nexusremote.controller.ui.theme.NexusGlassConfig) -> com.nexusremote.controller.ui.theme.NexusGlassConfig) -> Unit,
    onReconnectDevice: (deviceId: String) -> Unit = {}
) {
    val cfg = LocalGlassConfig.current
    var activePanel by remember { mutableStateOf("overview") }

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

private fun formatUptime(uptimeMs: Long): String {
    if (uptimeMs <= 0L) return "Belum tersedia"
    val totalSec = uptimeMs / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return "${hours}j ${mins}m ${secs}d"
}
