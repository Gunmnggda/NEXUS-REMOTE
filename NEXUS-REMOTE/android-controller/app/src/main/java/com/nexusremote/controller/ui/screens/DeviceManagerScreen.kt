@file:OptIn(ExperimentalLayoutApi::class)

package com.nexusremote.controller.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceManagerScreen(
    devices: List<DeviceTelemetry>,
    selectedDeviceId: String?,
    activePairing: PairingSession?,
    pendingPairings: List<PairingSession>,
    reconnectingDeviceId: String? = null,
    onSelectDevice: (String) -> Unit,
    onGeneratePairing: () -> Unit,
    onApprovePairing: (String) -> Unit,
    onRejectPairing: (String) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onReconnectDevice: (String) -> Unit = {}
) {
    val cfg = LocalGlassConfig.current
    var pendingRevokeDevice by remember { mutableStateOf<DeviceTelemetry?>(null) }
    var activeTab by remember { mutableStateOf("list") }

    if (pendingRevokeDevice != null) {
        val target = pendingRevokeDevice!!
        Dialog(onDismissRequest = { pendingRevokeDevice = null }) {
            GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.RoseAlert) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = NexusColors.RoseAlert)
                        Text("Cabut Akses Perangkat?", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = NexusColors.TextPrimary)
                    }
                    Text(
                        text = "Kredensial untuk ${target.name} (${target.model}) akan dihapus dan sesi NEXUS akan dihentikan.",
                        fontSize = 13.sp,
                        color = NexusColors.TextMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { pendingRevokeDevice = null },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Batal")
                        }
                        Button(
                            onClick = {
                                onRevokeDevice(target.id)
                                pendingRevokeDevice = null
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NexusColors.RoseAlert, contentColor = Color.White)
                        ) {
                            Text("Cabut Akses")
                        }
                    }
                }
            }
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
            item {
                GlassSubNavBar(
                    tabs = listOf(
                        SubPanelTab("list", "Terdaftar (${devices.size})"),
                        SubPanelTab("pair", "Pasangkan HP"),
                        SubPanelTab("pending", "Menunggu (${pendingPairings.size})")
                    ),
                    selectedKey = activeTab,
                    onSelect = { activeTab = it }
                )
            }

            if (activeTab == "pair") {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = cfg.backgroundStyle.primaryGlow) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.widthIn(min = 170.dp)) {
                                    Text("Pemasangan HP Target", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                                    Text("Buat Kode QR atau PIN 6 digit untuk memasang aplikasi NEXUS.", fontSize = 12.sp, color = NexusColors.TextMuted)
                                }
                                Button(
                                    onClick = onGeneratePairing,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = NexusColors.CyanAccent,
                                        contentColor = NexusColors.CanvasDeep
                                    )
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (activePairing == null) "Buat Kode" else "Perbarui", fontWeight = FontWeight.Bold)
                                }
                            }

                        if (activePairing != null) {
                            val qrBitmap = remember(activePairing.qrPayload) { generateQrBitmap(activePairing.qrPayload) }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(NexusColors.InnerSurface, RoundedCornerShape(18.dp))
                                    .border(1.dp, cfg.backgroundStyle.primaryGlow.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                                    .padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (qrBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .background(Color.White, RoundedCornerShape(16.dp))
                                            .padding(10.dp)
                                    ) {
                                        Image(
                                            bitmap = qrBitmap.asImageBitmap(),
                                            contentDescription = "Kode QR Pemasangan NEXUS",
                                            modifier = Modifier.size(180.dp)
                                        )
                                    }
                                } else {
                                    Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(64.dp))
                                }
                                Text(
                                    text = "PIN: ${activePairing.pin}",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.CyanAccent
                                )
                                Text(
                                    text = "Berlaku 5 menit · Masukkan atau pindai dari aplikasi NEXUS",
                                    fontSize = 11.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == "pending") {
            if (pendingPairings.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Tidak ada permintaan persetujuan pemasangan saat ini.",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(pendingPairings, key = { it.id }) { pending ->
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.AmberWarn) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(pending.deviceName ?: "Perangkat Android", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                            Text(
                                text = "${pending.model} · Android ${pending.androidVersion} · PIN ${pending.pin}",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onApprovePairing(pending.id) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Setujui")
                                }
                                OutlinedButton(
                                    onClick = { onRejectPairing(pending.id) },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Tolak")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == "list") {
            if (devices.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Belum ada perangkat terdaftar.", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                            OutlinedButton(onClick = { activeTab = "pair" }, shape = RoundedCornerShape(12.dp)) {
                                Text("Buka Panel Pasangkan HP")
                            }
                        }
                    }
                }

            } else {
                items(devices, key = { it.id }) { device ->
                    val selected = device.id == selectedDeviceId
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectDevice(device.id) },
                        accent = if (selected) NexusColors.CyanAccent else null
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (selected) "${device.name} (Aktif Dipilih)" else device.name,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) NexusColors.CyanAccent else NexusColors.TextPrimary
                                    )
                                    Text("${device.manufacturer} ${device.model} · Android ${device.androidVersion}", fontSize = 12.sp, color = NexusColors.TextMuted)
                                }
                                Text(
                                    text = if (device.online) "Aktif" else "Terputus",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (device.online) NexusColors.EmeraldOk else NexusColors.TextMuted
                                )
                            }

                            Text(
                                text = "Baterai ${device.batteryLevel}% · Jaringan ${NexusIdText.networkTypeLabel(device.networkType)} · ${NexusIdText.lockModeLabel(device.enforcementMode)}",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )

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

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onSelectDevice(device.id) },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(if (selected) "Terpilih" else "Pilih Perangkat")
                                }
                                TextButton(onClick = { pendingRevokeDevice = device }) {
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


