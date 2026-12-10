package com.nexusremote.controller.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

@Composable
fun DeviceManagerScreen(
    devices: List<DeviceTelemetry>,
    selectedDeviceId: String?,
    activePairing: PairingSession?,
    pendingPairings: List<PairingSession>,
    onSelectDevice: (String) -> Unit,
    onGeneratePairing: () -> Unit,
    onApprovePairing: (String) -> Unit,
    onRejectPairing: (String) -> Unit,
    onRevokeDevice: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Manajer Perangkat", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                            Text("Pasangkan HP target baru lewat Kode QR atau PIN 6 digit.", fontSize = 12.sp, color = NexusColors.TextMuted)
                        }
                        Button(onClick = onGeneratePairing) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (activePairing == null) "Buat Kode" else "Perbarui")
                        }
                    }

                    if (activePairing != null) {
                        val qrBitmap = remember(activePairing.qrPayload) { generateQrBitmap(activePairing.qrPayload) }
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Kode QR Pemasangan NEXUS",
                                    modifier = Modifier.size(190.dp)
                                )
                            } else {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(64.dp))
                            }
                            Text(
                                text = "PIN Pemasangan: ${activePairing.pin}",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.CyanAccent
                            )
                            Text(
                                text = "Berlaku 5 menit · Masukkan di aplikasi NEXUS AGENT pada HP target",
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }
                }
            }
        }

        if (pendingPairings.isNotEmpty()) {
            item {
                Text("Permintaan Persetujuan Pemasangan", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
            }
            items(pendingPairings, key = { it.id }) { pending ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(pending.deviceName ?: "Perangkat Android", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        Text(
                            text = "${pending.model} · Android ${pending.androidVersion} · PIN ${pending.pin}",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onApprovePairing(pending.id) }, modifier = Modifier.weight(1f)) {
                                Text("Setujui")
                            }
                            OutlinedButton(onClick = { onRejectPairing(pending.id) }) {
                                Text("Tolak")
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Daftar Perangkat Terdaftar (${devices.size})", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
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
                                text = if (selected) "${device.name} (Aktif)" else device.name,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) NexusColors.CyanAccent else NexusColors.TextPrimary
                            )
                            Text("${device.model} · Android ${device.androidVersion}", fontSize = 12.sp, color = NexusColors.TextMuted)
                        }
                        Text(
                            text = if (device.online) "Aktif" else "Terputus",
                            fontSize = 12.sp,
                            color = if (device.online) NexusColors.EmeraldOk else NexusColors.TextMuted
                        )
                    }

                    Text(
                        text = "Baterai ${device.batteryLevel}% · Jaringan ${NexusIdText.networkTypeLabel(device.networkType)} · ${if (device.isDeviceOwner) "Pemilik Perangkat" else "Pengguna Standar"}",
                        fontSize = 12.sp,
                        color = NexusColors.TextMuted
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = { onSelectDevice(device.id) }) {
                            Text(if (selected) "Terpilih" else "Pilih Perangkat")
                        }
                        TextButton(onClick = { onRevokeDevice(device.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = NexusColors.RoseAlert, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cabut Akses", color = NexusColors.RoseAlert)
                        }
                    }
                }
            }
        }
    }
}

private fun generateQrBitmap(content: String): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 420, 420)
    val bmp = Bitmap.createBitmap(420, 420, Bitmap.Config.RGB_565)
    for (x in 0 until 420) {
        for (y in 0 until 420) {
            bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    bmp
}.getOrNull()
