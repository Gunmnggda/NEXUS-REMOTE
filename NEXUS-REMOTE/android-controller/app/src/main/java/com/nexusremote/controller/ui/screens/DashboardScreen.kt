@file:OptIn(ExperimentalLayoutApi::class)

package com.nexusremote.controller.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.AppLockStatus
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.navigation.NexusRoutes
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState
import java.util.Calendar

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    devices: List<DeviceTelemetry>,
    selectedDeviceId: String?,
    wsConnected: Boolean,
    auditLogs: List<AuditLogEntry>,
    updateState: ControllerUpdateUiState,
    reconnectingDeviceId: String? = null,
    onSelectDevice: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onRequestAddDevice: () -> Unit,
    onOpenUpdateOverlay: () -> Unit,
    onReconnectDevice: (String) -> Unit = {}
) {
    val cfg = LocalGlassConfig.current
    val onlineCount = devices.count { it.online }
    val confirmedLockedTotal = devices.sumOf { d ->
        d.apps.count { it.lockStatus == AppLockStatus.LOCKED_CONFIRMED }
    }
    val issueLockTotal = devices.sumOf { d ->
        d.apps.count { it.lockStatus == AppLockStatus.LOCK_FAILED || it.lockStatus == AppLockStatus.LOCK_PENDING }
    }
    val selectedDevice = devices.find { it.id == selectedDeviceId } ?: devices.firstOrNull()
    var activePanel by remember { mutableStateOf("overview") }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 4..10 -> "Selamat Pagi"
            in 11..14 -> "Selamat Siang"
            in 15..17 -> "Selamat Sore"
            else -> "Selamat Malam"
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sidePad = if (maxWidth < 360.dp) 12.dp else 16.dp
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 8.dp, bottom = 136.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        // Spanduk Pemberitahuan Pembaruan (hanya info — konfirmasi dilakukan di popup dialog)
        val availUpdate = updateState.available
        if (availUpdate != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenUpdateOverlay)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NexusColors.CyanAccent)
                            Column {
                                Text(
                                    text = "Versi baru v${availUpdate.versionName} tersedia",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary
                                )
                                Text(
                                    text = "Ketuk untuk melihat apa yang baru & konfirmasi perbarui.",
                                    fontSize = 11.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                        }
                        Text(
                            text = "Lihat",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexusColors.CyanAccent
                        )
                    }
                }
            }
        }

        // Panel Navigasi Sub-Dasbor Beranda agar tidak menumpuk
        item {
            GlassSubNavBar(
                tabs = listOf(
                    SubPanelTab("overview", "Ringkasan"),
                    SubPanelTab("devices", "Perangkat (${devices.size})"),
                    SubPanelTab("activity", "Aktivitas (${auditLogs.size})")
                ),
                selectedKey = activePanel,
                onSelect = { activePanel = it }
            )
        }

        if (activePanel == "overview") {
            // Hero Greeting & Status Koneksi
            item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    accent = cfg.backgroundStyle.primaryGlow
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .background(
                                            if (cfg.backgroundStyle.isPureClear) {
                                                Brush.linearGradient(
                                                    listOf(
                                                        Color.White.copy(alpha = 0.22f),
                                                        Color.White.copy(alpha = 0.08f)
                                                    )
                                                )
                                            } else {
                                                Brush.linearGradient(
                                                    listOf(
                                                        cfg.backgroundStyle.primaryGlow.copy(alpha = 0.28f),
                                                        cfg.backgroundStyle.secondaryGlow.copy(alpha = 0.24f)
                                                    )
                                                )
                                            },
                                            RoundedCornerShape(14.dp)
                                        )
                                        .border(
                                            1.dp,
                                            if (cfg.backgroundStyle.isPureClear) {
                                                Color.White.copy(alpha = 0.65f)
                                            } else {
                                                cfg.backgroundStyle.primaryGlow.copy(alpha = 0.55f)
                                            },
                                            RoundedCornerShape(14.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = NexusColors.CyanAccent)
                                }
                                Column {
                                    Text(greeting, fontSize = 12.sp, color = NexusColors.CyanAccent, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "NEXUS REMOTE",
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NexusColors.TextPrimary
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .background(
                                        if (wsConnected) NexusColors.EmeraldOk.copy(alpha = 0.16f) else NexusColors.AmberWarn.copy(alpha = 0.16f),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (wsConnected) NexusColors.EmeraldOk.copy(alpha = 0.45f) else NexusColors.AmberWarn.copy(alpha = 0.45f),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = if (wsConnected) "Langsung" else "Menyambung",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (wsConnected) NexusColors.EmeraldOk else NexusColors.AmberWarn
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NexusColors.InnerSurface, RoundedCornerShape(12.dp))
                                .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                                .clickable { onNavigate(NexusRoutes.SETTINGS) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = NexusColors.CyanAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Tema: ${cfg.backgroundStyle.label} · ${(cfg.glassTransparency * 100).toInt()}%",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NexusColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Ubah Tema",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.CyanAccent
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SummaryStatPill(
                                label = "Perangkat Aktif",
                                value = "$onlineCount / ${devices.size}",
                                color = NexusColors.EmeraldOk,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryStatPill(
                                label = "Terkunci Aktif",
                                value = "$confirmedLockedTotal",
                                color = NexusColors.CyanAccent,
                                modifier = Modifier.weight(1f)
                            )
                            if (issueLockTotal > 0) {
                                SummaryStatPill(
                                    label = "Tertunda/Gagal",
                                    value = "$issueLockTotal",
                                    color = NexusColors.AmberWarn,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onRequestAddDevice()
                                onNavigate(NexusRoutes.DEVICE_MANAGER)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NexusColors.CyanAccent,
                                contentColor = NexusColors.CanvasDeep
                            )
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pasangkan HP Target Baru", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Banner Kesiapan / Panduan
            item {
                AnimatedVisibility(
                    visible = selectedDevice != null || devices.isEmpty(),
                    enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                ) {
                    if (devices.isEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Cara Mulai Menggunakan (3 Langkah)", fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary, fontSize = 14.sp)
                                GuideStepLine("1", "Pasang aplikasi NEXUS Agen terpisah di HP target, lalu ketuk 'Pasangkan HP Target Baru' di atas untuk membuat QR & PIN.")
                                GuideStepLine("2", "Buka NEXUS di HP target, aktifkan izin wajib di awal, lalu pindai QR atau masukkan PIN.")
                                GuideStepLine("3", "Setujui pemasangan di Pengendali. Aplikasi terkunci otomatis keluar (Force Close) saat dibuka.")
                            }
                        }
                    } else if (selectedDevice != null) {
                        val agentReady = selectedDevice.isDeviceOwner || selectedDevice.hasAccessibilityPermission
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            accent = if (agentReady) NexusColors.EmeraldOk else NexusColors.AmberWarn
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (agentReady) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = if (agentReady) NexusColors.EmeraldOk else NexusColors.AmberWarn
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (agentReady) {
                                            "Target Aktif: ${selectedDevice.name} (Force Close Siap)"
                                        } else {
                                            "Perhatian ${selectedDevice.name}: Aksesibilitas Belum Aktif"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = NexusColors.TextPrimary
                                    )
                                    Text(
                                        text = if (agentReady) {
                                            "Aplikasi terkunci akan otomatis menutup saat dibuka di perangkat ini."
                                        } else {
                                            "Buka tab Izin di aplikasi NEXUS pada HP target dan aktifkan Layanan Aksesibilitas."
                                        },
                                        fontSize = 11.sp,
                                        color = NexusColors.TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedDevice != null && !selectedDevice.online) {
                item {
                    val isReconnecting = reconnectingDeviceId == selectedDevice.id
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.AmberWarn) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = NexusColors.AmberWarn, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "${selectedDevice.name} Sedang Terputus",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary
                                )
                            }
                            Text(
                                text = "Jika HP target sudah kembali aktif, ketuk Hubungkan Kembali untuk menyambungkan otomatis tanpa daftar ulang kode.",
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )
                            Button(
                                onClick = { onReconnectDevice(selectedDevice.id) },
                                enabled = !isReconnecting,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.AmberWarn,
                                    contentColor = NexusColors.CanvasDeep
                                )
                            ) {
                                if (isReconnecting) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = NexusColors.CanvasDeep)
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
                    }
                }
            }

            // Quick Actions & Shortcuts
            item {
                Text(
                    text = "Menu Cepat & Pintasan",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NexusColors.TextPrimary
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Monitor Perangkat",
                            subtitle = "Baterai, RAM, Jaringan",
                            icon = Icons.Rounded.Analytics,
                            accent = NexusColors.CyanAccent,
                            onClick = { onNavigate(NexusRoutes.DEVICE_MONITOR) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            title = "Pengunci Aplikasi",
                            subtitle = "$confirmedLockedTotal Force Close",
                            icon = Icons.Rounded.Lock,
                            accent = NexusColors.VioletAccent,
                            onClick = { onNavigate(NexusRoutes.APP_LOCKER) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Kendali Jarak Jauh",
                            subtitle = "Senter, Audio, Layar",
                            icon = Icons.Rounded.Tune,
                            accent = NexusColors.BlueAccent,
                            onClick = { onNavigate(NexusRoutes.REMOTE_CONTROL) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            title = "Live Screen",
                            subtitle = "Layar Real-Time & Sentuh",
                            icon = Icons.Rounded.CastConnected,
                            accent = NexusColors.CyanAccent,
                            onClick = { onNavigate(NexusRoutes.LIVE_SCREEN) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    QuickActionTile(
                        title = "Info & Pengembang",
                        subtitle = "Gunn Manggda · v${BuildConfig.VERSION_NAME}",
                        icon = Icons.Rounded.Info,
                        accent = NexusColors.EmeraldOk,
                        onClick = { onNavigate(NexusRoutes.INFO) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (activePanel == "devices") {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Perangkat Terhubung (${devices.size})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NexusColors.TextPrimary
                    )
                    Text(
                        text = "Kelola",
                        fontSize = 12.sp,
                        color = NexusColors.CyanAccent,
                        modifier = Modifier.clickable { onNavigate(NexusRoutes.DEVICE_MANAGER) }
                    )
                }
            }

            if (devices.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = NexusColors.TextMuted,
                                modifier = Modifier.size(32.dp)
                            )
                            Text("Belum Ada Perangkat Terhubung", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                            Text(
                                "Ketuk tab Ringkasan lalu pilih Pasangkan HP Target Baru untuk membuat Kode QR.",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }
                }
            }

            items(devices, key = { it.id }) { device ->
                val selected = device.id == selectedDeviceId
                val lockedCount = device.apps.count { it.lockStatus == AppLockStatus.LOCKED_CONFIRMED }
                val failedCount = device.apps.count { it.lockStatus == AppLockStatus.LOCK_FAILED }
                val ramPct = if (device.ramTotalMb > 0) (device.ramUsedMb * 100) / device.ramTotalMb else 0

                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .clickable { onSelectDevice(device.id) },
                    accent = if (selected) NexusColors.CyanAccent else null
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (selected) "${device.name} · Terpilih" else device.name,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) NexusColors.CyanAccent else NexusColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${device.manufacturer} ${device.model} · Android ${device.androidVersion}",
                                    fontSize = 12.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(if (device.online) NexusColors.EmeraldOk else NexusColors.TextMuted, CircleShape)
                                )
                                Text(
                                    text = if (device.online) "Aktif" else "Terputus",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (device.online) NexusColors.EmeraldOk else NexusColors.TextMuted
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = NexusColors.EmeraldOk, modifier = Modifier.size(15.dp))
                                Text("${device.batteryLevel}%", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(15.dp))
                                Text("RAM $ramPct%", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = NexusColors.VioletAccent, modifier = Modifier.size(15.dp))
                                Text("$lockedCount Terkunci", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            }
                        }

                        if (!device.isDeviceOwner && !device.hasAccessibilityPermission) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(NexusColors.RoseAlert.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                    .border(1.dp, NexusColors.RoseAlert.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = NexusColors.RoseAlert, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Izin Aksesibilitas belum aktif di Agen (${if (failedCount > 0) "$failedCount gagal kunci" else "Force Close nonaktif"})",
                                    fontSize = 11.sp,
                                    color = Color(0xFFFDA4AF)
                                )
                            }
                        }

                        if (!device.online) {
                            val isReconnecting = reconnectingDeviceId == device.id
                            Button(
                                onClick = { onReconnectDevice(device.id) },
                                enabled = !isReconnecting,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.AmberWarn,
                                    contentColor = NexusColors.CanvasDeep
                                )
                            ) {
                                if (isReconnecting) {
                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = NexusColors.CanvasDeep)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isReconnecting) "Menghubungkan Kembali..." else "Hubungkan Kembali",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSelectDevice(device.id)
                                    onNavigate(NexusRoutes.LIVE_SCREEN)
                                },
                                modifier = Modifier.weight(1f).widthIn(min = 96.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.CastConnected, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Live Layar", fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    onSelectDevice(device.id)
                                    onNavigate(NexusRoutes.DEVICE_MONITOR)
                                },
                                modifier = Modifier.weight(1f).widthIn(min = 96.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Monitor", fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    onSelectDevice(device.id)
                                    onNavigate(NexusRoutes.APP_LOCKER)
                                },
                                modifier = Modifier.weight(1f).widthIn(min = 88.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Kunci", fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        if (activePanel == "activity") {
            item {
                Text(
                    text = "Aktivitas Terbaru (${auditLogs.size})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NexusColors.TextPrimary
                )
            }
            if (auditLogs.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Belum ada catatan aktivitas perangkat.",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(auditLogs.take(20), key = { it.id }) { log ->
                    GlassCard(modifier = Modifier.fillMaxWidth().animateItem()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = NexusIdText.actionLabel(log.action),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NexusColors.CyanAccent
                                )
                                Text(
                                    text = NexusIdText.auditStatusLabel(log.status),
                                    fontSize = 10.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                            Text(NexusIdText.auditDetails(log.details), fontSize = 12.sp, color = NexusColors.TextPrimary)
                        }
                    }
                }
            }
        }

        // Versi APK paling bawah
        item {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "NEXUS REMOTE · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    fontSize = 11.sp,
                    color = NexusColors.TextMuted
                )
            }
        }
    }
    }
}

@Composable
private fun GuideStepLine(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .background(NexusColors.CyanAccent.copy(alpha = 0.22f), CircleShape)
                .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(number, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NexusColors.CyanAccent)
        }
        Text(text, fontSize = 12.sp, color = NexusColors.TextMuted, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SummaryStatPill(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(NexusColors.InnerSurface, RoundedCornerShape(14.dp))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.sp, color = NexusColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.clickable(onClick = onClick),
        accent = accent
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(accent.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                    .border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary, maxLines = 1)
            Text(subtitle, fontSize = 11.sp, color = NexusColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
