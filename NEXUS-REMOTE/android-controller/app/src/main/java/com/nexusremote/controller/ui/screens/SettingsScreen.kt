package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.data.model.ActiveSessionInfo
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

@Composable
fun SettingsScreen(
    selectedDevice: DeviceTelemetry?,
    sessions: List<ActiveSessionInfo>,
    auditLogs: List<AuditLogEntry>,
    onUpdateEmergencyPin: (deviceId: String, pin: String) -> Unit,
    onEmergencyDisconnectAll: () -> Unit,
    onRefreshSecurity: () -> Unit,
    onLogout: () -> Unit
) {
    var pinDraft by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Pengaturan & Keamanan",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = NexusColors.TextPrimary
            )
        }

        // PIN Darurat Pemilik
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PIN Darurat Pemilik HP Target", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                    Text(
                        text = if (selectedDevice != null) {
                            "Perangkat terpilih: ${selectedDevice.name}. PIN digunakan pemilik HP saat luring (tanpa internet) untuk membuka aplikasi terkunci tanpa akses Pengendali."
                        } else {
                            "Pilih perangkat di Manajer Perangkat untuk mengatur PIN Darurat."
                        },
                        fontSize = 12.sp,
                        color = NexusColors.TextMuted
                    )
                    if (selectedDevice != null) {
                        OutlinedTextField(
                            value = pinDraft,
                            onValueChange = { pinDraft = it.filter(Char::isDigit).take(8) },
                            label = { Text("PIN Darurat Baru (6–8 digit)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (pinError != null) {
                            Text(pinError.orEmpty(), fontSize = 12.sp, color = NexusColors.RoseAlert)
                        }
                        Button(
                            onClick = {
                                if (pinDraft.length < 6) {
                                    pinError = "PIN Darurat minimal 6 digit angka."
                                } else {
                                    pinError = null
                                    onUpdateEmergencyPin(selectedDevice.id, pinDraft)
                                    pinDraft = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Simpan & Sinkronkan PIN Darurat")
                        }
                    }
                }
            }
        }

        // Putuskan Darurat & Keluar
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Manajemen Sesi & Pemutusan Darurat", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onEmergencyDisconnectAll,
                            colors = ButtonDefaults.buttonColors(containerColor = NexusColors.RoseAlert),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Putuskan Semua Sesi")
                        }
                        OutlinedButton(onClick = onRefreshSecurity) {
                            Text("Segarkan")
                        }
                    }
                    OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
                        Text("Kunci Konsol Pengendali (Keluar)")
                    }
                }
            }
        }

        // Sesi Aktif
        if (sessions.isNotEmpty()) {
            item {
                Text("Daftar Sesi (${sessions.size})", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
            }
            items(sessions.take(8), key = { it.id }) { session ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            val roleLabel = when (session.role.lowercase()) {
                                "controller" -> "PENGENDALI"
                                "agent" -> "AGEN"
                                else -> session.role.uppercase()
                            }
                            Text("$roleLabel · ${session.label}", fontSize = 13.sp, color = NexusColors.TextPrimary)
                            Text("IP: ${session.ip}", fontSize = 11.sp, color = NexusColors.TextMuted)
                        }
                        Text(
                            text = when {
                                session.revoked -> "Dicabut"
                                session.activeWs -> "Terhubung"
                                else -> "Siaga"
                            },
                            fontSize = 11.sp,
                            color = if (session.activeWs && !session.revoked) NexusColors.EmeraldOk else NexusColors.TextMuted
                        )
                    }
                }
            }
        }

        // Log Audit Keamanan
        item {
            Text("Log Audit Keamanan", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
        }

        if (auditLogs.isEmpty()) {
            item {
                Text("Belum ada aktivitas audit tercatat.", fontSize = 12.sp, color = NexusColors.TextMuted)
            }
        } else {
            items(auditLogs.take(20), key = { it.id }) { log ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                NexusIdText.actionLabel(log.action),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NexusColors.CyanAccent
                            )
                            Text(
                                NexusIdText.auditStatusLabel(log.status),
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                        Text(NexusIdText.auditDetails(log.details), fontSize = 12.sp, color = NexusColors.TextPrimary)
                        Text("${NexusIdText.actorLabel(log.actorLabel)} · ${log.timestamp}", fontSize = 10.sp, color = NexusColors.TextMuted)
                    }
                }
            }
        }
    }
}
