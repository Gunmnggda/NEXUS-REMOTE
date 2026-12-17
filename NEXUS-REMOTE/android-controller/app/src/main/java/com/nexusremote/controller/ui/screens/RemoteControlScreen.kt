@file:OptIn(ExperimentalLayoutApi::class)

package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.AppLockStatus
import com.nexusremote.controller.data.model.CommandFeedback
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteControlScreen(
    device: DeviceTelemetry?,
    lastFeedback: CommandFeedback?,
    reconnectingDeviceId: String? = null,
    onCommand: (action: String, packageName: String?) -> Unit,
    onOpenDeviceMonitor: () -> Unit,
    onOpenLiveScreen: () -> Unit = {},
    onReconnectDevice: (deviceId: String) -> Unit = {}
) {
    if (device == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Pilih perangkat target terlebih dahulu.",
                color = NexusColors.TextMuted,
                modifier = Modifier.padding(24.dp)
            )
        }
        return
    }

    var activePanel by remember { mutableStateOf("hardware") }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sidePad = if (maxWidth < 360.dp) 12.dp else 16.dp
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 8.dp, bottom = 136.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                GlassSubNavBar(
                    tabs = listOf(
                        SubPanelTab("hardware", "Senter & Audio"),
                        SubPanelTab("connectivity", "Konektivitas"),
                        SubPanelTab("power", "Layar & Daya"),
                        SubPanelTab("launcher", "Buka Aplikasi")
                    ),
                    selectedKey = activePanel,
                    onSelect = { activePanel = it }
                )
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.widthIn(min = 170.dp)) {
                                Text(
                                    text = "Kendali Perangkat — ${device.name}",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary
                                )
                                Text(
                                    text = if (device.online) "Terhubung langsung ke Agen" else "Agen terputus · Perintah langsung nonaktif",
                                    fontSize = 12.sp,
                                    color = if (device.online) NexusColors.EmeraldOk else NexusColors.AmberWarn
                                )
                            }
                            OutlinedButton(onClick = onOpenDeviceMonitor, shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Monitor", fontSize = 12.sp)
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
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = NexusColors.CanvasDeep)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isReconnecting) "Menghubungkan Kembali..." else "Hubungkan Kembali Tanpa Kode",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Button(
                        onClick = onOpenLiveScreen,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NexusColors.CyanAccent,
                            contentColor = NexusColors.CanvasDeep
                        )
                    ) {
                        Icon(Icons.Rounded.CastConnected, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Buka Live Screen & Kendali Layar", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Umpan balik ACK nyata dari HP Agen
        if (lastFeedback != null && lastFeedback.action != "REQUEST_TELEMETRY") {
            item {
                val ok = lastFeedback.success
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    accent = if (ok) NexusColors.EmeraldOk else NexusColors.RoseAlert
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                            contentDescription = null,
                            tint = if (ok) NexusColors.EmeraldOk else NexusColors.RoseAlert
                        )
                        Column {
                            Text(
                                text = "Hasil Agen: ${NexusIdText.actionLabel(lastFeedback.action)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (ok) NexusColors.EmeraldOk else NexusColors.RoseAlert
                            )
                            Text(lastFeedback.message, fontSize = 12.sp, color = NexusColors.TextPrimary)
                        }
                    }
                }
            }
        }

        if (activePanel == "hardware") {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Senter Perangkat", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        Text(
                            text = "Status terkonfirmasi Agen: ${if (device.flashlightOn) "NYALA" else "MATI"}",
                            fontSize = 12.sp,
                            color = if (device.flashlightOn) NexusColors.CyanAccent else NexusColors.TextMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onCommand("FLASHLIGHT_ON", null) },
                                enabled = device.online,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.CyanAccent,
                                    contentColor = NexusColors.CanvasDeep
                                )
                            ) {
                                Icon(Icons.Rounded.FlashlightOn, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nyalakan")
                            }
                            OutlinedButton(
                                onClick = { onCommand("FLASHLIGHT_OFF", null) },
                                enabled = device.online,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.FlashlightOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Matikan")
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Audio & Volume Media", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        Text(
                            text = if (device.isMuted) "Status: Dibisukan (Mute)" else "Tingkat Volume: ${device.volumeLevel}%",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { onCommand("VOLUME_DOWN", null) },
                                enabled = device.online,
                                modifier = Modifier.weight(1f).widthIn(min = 90.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.VolumeDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Turun", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { onCommand("VOLUME_UP", null) },
                                enabled = device.online,
                                modifier = Modifier.weight(1f).widthIn(min = 90.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Naik", fontSize = 12.sp)
                            }
                            Button(
                                onClick = { onCommand("VOLUME_MUTE", null) },
                                enabled = device.online,
                                modifier = Modifier.weight(1f).widthIn(min = 100.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text(if (device.isMuted) "Bunyikan" else "Bisukan", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        if (activePanel == "connectivity") {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Panel Konektivitas & Pengaturan", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        Text(
                            text = "Sesuai aturan keamanan Android 10+, perintah ini membuka panel setelan resmi di layar perangkat target (NEXUS) agar Wi-Fi, Data Seluler, Hotspot, Bluetooth, atau Lokasi dapat diaktifkan dengan konfirmasi pengguna.",
                            fontSize = 11.sp,
                            color = NexusColors.TextMuted
                        )

                        ConnectivityActionRow(
                            icon = Icons.Rounded.Wifi,
                            title = "Wi-Fi",
                            subtitle = if (device.wifiConnected) "Status: Wi-Fi terhubung" else "Status: Wi-Fi tidak terhubung",
                            enabled = device.online,
                            onOpen = { onCommand("OPEN_WIFI_SETTINGS", null) }
                        )
                        ConnectivityActionRow(
                            icon = Icons.Rounded.SignalCellularAlt,
                            title = "Data Seluler",
                            subtitle = if (device.mobileDataActive) "Status: Data seluler aktif" else "Status: Data seluler tidak aktif",
                            enabled = device.online,
                            onOpen = { onCommand("OPEN_MOBILE_DATA_SETTINGS", null) }
                        )
                        ConnectivityActionRow(
                            icon = Icons.Rounded.WifiTethering,
                            title = "Hotspot Seluler",
                            subtitle = "Buka setelan Hotspot & Tethering di perangkat target",
                            enabled = device.online,
                            onOpen = { onCommand("OPEN_HOTSPOT_SETTINGS", null) }
                        )
                        ConnectivityActionRow(
                            icon = Icons.Rounded.Bluetooth,
                            title = "Bluetooth",
                            subtitle = "Buka setelan Bluetooth di perangkat target",
                            enabled = device.online,
                            onOpen = { onCommand("OPEN_BLUETOOTH_SETTINGS", null) }
                        )
                        ConnectivityActionRow(
                            icon = Icons.Rounded.LocationOn,
                            title = "Lokasi",
                            subtitle = "Buka setelan Lokasi perangkat di layar target",
                            enabled = device.online,
                            onOpen = { onCommand("OPEN_LOCATION_SETTINGS", null) }
                        )
                    }
                }
            }
        }

        if (activePanel == "power") {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Daya & Kunci Layar", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        Text(
                            text = buildString {
                                append("• Kunci Layar: ")
                                append(if (device.hasAdminPermission) "Izin Admin Perangkat aktif.\n" else "Memerlukan izin Admin Perangkat aktif di HP Agen.\n")
                                append("• Mulai Ulang: ")
                                append(if (device.isDeviceOwner) "Mode Pemilik Perangkat aktif (diizinkan).\n" else "Hanya tersedia pada Mode Pemilik Perangkat (Device Owner).\n")
                                append("• Matikan Daya: Memerlukan hak akses sistem pabrikan (tidak didukung Android standar).")
                            },
                            fontSize = 11.sp,
                            color = NexusColors.TextMuted
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { onCommand("LOCK_SCREEN", null) },
                                enabled = device.online,
                                modifier = Modifier.weight(1f).widthIn(min = 120.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Kunci Layar", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { onCommand("RESTART_DEVICE", null) },
                                enabled = device.online && device.isDeviceOwner,
                                modifier = Modifier.weight(1f).widthIn(min = 120.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Mulai Ulang", fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { onCommand("SHUTDOWN_DEVICE", null) },
                            enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Matikan Daya (Memerlukan Hak Sistem OS)", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (activePanel == "launcher") {
            if (device.apps.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Daftar aplikasi belum tersinkron dari perangkat target.",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Buka Aplikasi di HP Target", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                            device.apps.filter { !it.isSystemCritical }.take(12).forEach { app ->
                                val isLocked = app.lockStatus == AppLockStatus.LOCKED_CONFIRMED
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(NexusColors.InnerSurface, RoundedCornerShape(12.dp))
                                        .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.name, fontSize = 13.sp, color = NexusColors.TextPrimary)
                                        Text(app.packageName, fontSize = 10.sp, color = NexusColors.TextMuted)
                                    }
                                    TextButton(
                                        onClick = { onCommand("LAUNCH_APP", app.packageName) },
                                        enabled = device.online && !isLocked
                                    ) {
                                        Text(if (isLocked) "Terkunci" else "Buka")
                                    }
                                }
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
    }
}

@Composable
private fun ConnectivityActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NexusColors.InnerSurface, RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(20.dp))
            Column {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = NexusColors.TextMuted)
            }
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            onClick = onOpen,
            enabled = enabled,
            shape = RoundedCornerShape(10.dp)
        ) {
            Text("Buka Panel", fontSize = 11.sp)
        }
    }
}
