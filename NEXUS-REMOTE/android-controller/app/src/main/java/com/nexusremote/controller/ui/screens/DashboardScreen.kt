package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.ui.navigation.NexusRoutes
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

@Composable
fun DashboardScreen(
    devices: List<DeviceTelemetry>,
    selectedDeviceId: String?,
    wsConnected: Boolean,
    onSelectDevice: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onRequestAddDevice: () -> Unit
) {
    val onlineCount = devices.count { it.online }
    val lockedAppsTotal = devices.sumOf { d -> d.apps.count { it.locked } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Logo & Ringkasan Status
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = "Logo NEXUS REMOTE",
                                tint = NexusColors.CyanAccent
                            )
                            Text(
                                text = "NEXUS REMOTE",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.TextPrimary
                            )
                        }

                        Text(
                            text = if (wsConnected) "Server Terhubung" else "Menghubungkan...",
                            fontSize = 12.sp,
                            color = if (wsConnected) NexusColors.EmeraldOk else NexusColors.TextMuted
                        )
                    }

                    Text(
                        text = "$onlineCount perangkat aktif · ${devices.size} perangkat terhubung · $lockedAppsTotal aplikasi terkunci",
                        fontSize = 13.sp,
                        color = NexusColors.TextMuted
                    )

                    // Tombol Aksi Utama Dashboard
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onRequestAddDevice()
                                onNavigate(NexusRoutes.DEVICE_MANAGER)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tambah HP", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { onNavigate(NexusRoutes.DEVICE_MANAGER) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Devices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Perangkat", maxLines = 1)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onNavigate(NexusRoutes.APP_LOCKER) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kunci App", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { onNavigate(NexusRoutes.REMOTE_CONTROL) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kendali", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { onNavigate(NexusRoutes.SETTINGS) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Setelan", maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Perangkat Terhubung",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = NexusColors.TextPrimary
            )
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
                            "Ketuk Tambah HP untuk membuat Kode QR dan PIN pemasangan 6 digit.",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted
                        )
                    }
                }
            }
        }

        items(devices, key = { it.id }) { device ->
            val selected = device.id == selectedDeviceId
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectDevice(device.id) }
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = device.name,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) NexusColors.CyanAccent else NexusColors.TextPrimary
                            )
                            Text(
                                text = "${device.model} · Android ${device.androidVersion}",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                        Text(
                            text = if (device.online) "Aktif" else "Terputus",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (device.online) NexusColors.EmeraldOk else NexusColors.TextMuted
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Baterai ${device.batteryLevel}% (${if (device.isCharging) "Mengisi" else "Normal"}) · ${device.apps.count { it.locked }} terkunci",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted
                        )
                        Text(
                            text = if (device.connectionType == "wifi-local") "Wi-Fi Lokal" else "Internet",
                            fontSize = 11.sp,
                            color = NexusColors.CyanAccent
                        )
                    }
                }
            }
        }
    }
}
