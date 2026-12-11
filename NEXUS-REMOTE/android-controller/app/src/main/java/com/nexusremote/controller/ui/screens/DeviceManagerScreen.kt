package com.nexusremote.controller.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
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
import com.nexusremote.controller.ui.viewmodel.AgentShareUiState

@Composable
fun DeviceManagerScreen(
    devices: List<DeviceTelemetry>,
    selectedDeviceId: String?,
    activePairing: PairingSession?,
    pendingPairings: List<PairingSession>,
    agentShareState: AgentShareUiState,
    onSelectDevice: (String) -> Unit,
    onGeneratePairing: () -> Unit,
    onApprovePairing: (String) -> Unit,
    onRejectPairing: (String) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onShareAgentApk: ((Intent) -> Unit) -> Unit,
    onDownloadAgentApk: () -> Unit
) {
    val context = LocalContext.current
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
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
                EmbeddedAgentShareCard(
                    state = agentShareState,
                    onShare = { onShareAgentApk { intent -> context.startActivity(intent) } },
                    onDownload = onDownloadAgentApk
                )
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = cfg.backgroundStyle.primaryGlow) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Pemasangan HP Target", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                                Text("Buat Kode QR atau PIN 6 digit untuk memasang aplikasi NEXUS.", fontSize = 12.sp, color = NexusColors.TextMuted)
                            }
                            Button(
                                onClick = onGeneratePairing,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.CyanAccent,
                                    contentColor = Color(0xFF040814)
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
                                    .background(Color(0x44020617), RoundedCornerShape(18.dp))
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
                                Text("Buka Panel Pasangkan HP & Bagikan APK Agen")
                            }
                        }
                    }
                }
                item {
                    EmbeddedAgentShareCard(
                        state = agentShareState,
                        onShare = { onShareAgentApk { intent -> context.startActivity(intent) } },
                        onDownload = onDownloadAgentApk
                    )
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

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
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

@Composable
fun EmbeddedAgentShareCard(
    state: AgentShareUiState,
    onShare: () -> Unit,
    onDownload: () -> Unit
) {
    val sizeText = remember(state.sizeBytes) {
        if (state.sizeBytes > 0L) {
            String.format("%.1f MB", state.sizeBytes / (1024f * 1024f))
        } else {
            null
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.EmeraldOk) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(NexusColors.EmeraldOk.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                        .border(1.dp, NexusColors.EmeraldOk.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Smartphone, contentDescription = null, tint = NexusColors.EmeraldOk)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "APK NEXUS Agen untuk HP Target",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = NexusColors.TextPrimary
                    )
                    Text(
                        text = if (state.embeddedAvailable) {
                            "Tertanam di dalam aplikasi ini${if (sizeText != null) " ($sizeText)" else ""} · Siap dibagikan offline"
                        } else {
                            "Bagikan atau unduh APK NEXUS Agen untuk dipasang di HP target"
                        },
                        fontSize = 11.sp,
                        color = NexusColors.TextMuted
                    )
                }
            }

            if (state.progress != null) {
                LinearProgressIndicator(
                    progress = { (state.progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = NexusColors.EmeraldOk,
                    trackColor = Color(0x33FFFFFF)
                )
            }

            if (!state.statusText.isNullOrBlank()) {
                Text(
                    text = state.statusText,
                    fontSize = 11.sp,
                    color = if (state.isError) NexusColors.RoseAlert else NexusColors.EmeraldOk
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onShare,
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NexusColors.EmeraldOk,
                        contentColor = Color(0xFF040814)
                    )
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Bagikan APK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onDownload,
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Simpan APK", fontSize = 12.sp)
                }
            }
        }
    }
}
