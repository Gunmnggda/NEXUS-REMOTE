package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

@Composable
fun RemoteControlScreen(
    device: DeviceTelemetry?,
    onCommand: (action: String, packageName: String?) -> Unit
) {
    if (device == null) {
        Box(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "Pilih perangkat target terlebih dahulu.",
                color = NexusColors.TextMuted,
                modifier = Modifier.padding(24.dp)
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Kendali Perangkat — ${device.name}",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = NexusColors.TextPrimary
        )

        // Senter
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Senter Perangkat", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                Text(
                    text = "Status Senter: ${if (device.flashlightOn) "NYALA" else "MATI"}",
                    fontSize = 12.sp,
                    color = NexusColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { onCommand("FLASHLIGHT_ON", null) }, enabled = device.online) {
                        Text("Senter NYALA")
                    }
                    OutlinedButton(onClick = { onCommand("FLASHLIGHT_OFF", null) }, enabled = device.online) {
                        Text("Senter MATI")
                    }
                }
            }
        }

        // Volume
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Audio & Volume", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                Text(
                    text = if (device.isMuted) "Status: Dibisukan" else "Tingkat Volume: ${device.volumeLevel}%",
                    fontSize = 12.sp,
                    color = NexusColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onCommand("VOLUME_DOWN", null) },
                        enabled = device.online,
                        modifier = Modifier.weight(1f)
                    ) { Text("Turunkan") }
                    OutlinedButton(
                        onClick = { onCommand("VOLUME_UP", null) },
                        enabled = device.online,
                        modifier = Modifier.weight(1f)
                    ) { Text("Naikkan") }
                    Button(
                        onClick = { onCommand("VOLUME_MUTE", null) },
                        enabled = device.online,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (device.isMuted) "Bunyikan" else "Bisukan")
                    }
                }
            }
        }

        // Daya & Layar
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Daya & Kunci Layar", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                Text(
                    text = if (device.isDeviceOwner) {
                        "Mode Pemilik Perangkat aktif: Kunci Layar & Mulai Ulang diizinkan."
                    } else {
                        "Perangkat standar: Kunci Layar didukung; Mulai Ulang memerlukan mode Pemilik Perangkat dan Matikan memerlukan hak sistem."
                    },
                    fontSize = 12.sp,
                    color = NexusColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onCommand("LOCK_SCREEN", null) }, enabled = device.online) {
                        Text("Kunci Layar")
                    }
                    OutlinedButton(
                        onClick = { onCommand("RESTART_DEVICE", null) },
                        enabled = device.online && device.isDeviceOwner
                    ) {
                        Text("Mulai Ulang")
                    }
                    OutlinedButton(
                        onClick = { onCommand("SHUTDOWN_DEVICE", null) },
                        enabled = false
                    ) {
                        Text("Matikan")
                    }
                }
            }
        }

        // Buka Aplikasi Terpasang
        if (device.apps.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Buka Aplikasi di HP Target", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                    device.apps.filter { !it.isSystemCritical }.take(5).forEach { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(app.name, fontSize = 13.sp, color = NexusColors.TextPrimary)
                            TextButton(
                                onClick = { onCommand("LAUNCH_APP", app.packageName) },
                                enabled = device.online && !app.locked
                            ) {
                                Text(if (app.locked) "Terkunci" else "Buka")
                            }
                        }
                    }
                }
            }
        }

        // Informasi Perangkat
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Informasi Perangkat", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                Text("Nama: ${device.name}", fontSize = 12.sp, color = NexusColors.TextMuted)
                Text("Model: ${device.model} · Android ${device.androidVersion}", fontSize = 12.sp, color = NexusColors.TextMuted)
                Text(
                    text = "Baterai: ${device.batteryLevel}% (${if (device.isCharging) "Sedang Mengisi" else "Tidak Mengisi"})",
                    fontSize = 12.sp,
                    color = NexusColors.TextMuted
                )
                Text("Jaringan: ${NexusIdText.networkTypeLabel(device.networkType)} (${device.networkName})", fontSize = 12.sp, color = NexusColors.TextMuted)
                Text("Penyimpanan: ${device.storageUsedGb} GB / ${device.storageTotalGb} GB", fontSize = 12.sp, color = NexusColors.TextMuted)
            }
        }
    }
}
