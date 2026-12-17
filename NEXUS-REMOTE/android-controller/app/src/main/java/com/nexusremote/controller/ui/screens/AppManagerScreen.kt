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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.nexusremote.controller.data.model.AppLockStatus
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppManagerScreen(
    device: DeviceTelemetry?,
    auditLogs: List<AuditLogEntry>,
    onLockApps: (List<String>) -> Unit,
    onUnlockApps: (List<String>) -> Unit
) {
    if (device == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Pilih perangkat target terlebih dahulu.", color = NexusColors.TextMuted)
        }
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var selectedPackages by remember { mutableStateOf(setOf<String>()) }
    var showSecurityModesInfo by remember { mutableStateOf(false) }

    val confirmedLockedCount = device.apps.count { it.lockStatus == AppLockStatus.LOCKED_CONFIRMED }
    val pendingCount = device.apps.count { it.lockStatus == AppLockStatus.LOCK_PENDING }
    val failedCount = device.apps.count { it.lockStatus == AppLockStatus.LOCK_FAILED }

    val filtered = remember(device.apps, searchQuery, filter) {
        device.apps.filter { app ->
            val matchesFilter = when (filter) {
                "locked" -> app.lockStatus == AppLockStatus.LOCKED_CONFIRMED
                "issues" -> app.lockStatus == AppLockStatus.LOCK_PENDING || app.lockStatus == AppLockStatus.LOCK_FAILED
                "unlocked" -> app.lockStatus == AppLockStatus.UNLOCKED
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                app.name.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    val selectable = filtered.filter { !it.isSystemCritical }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sidePad = if (maxWidth < 360.dp) 12.dp else 16.dp
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 8.dp, bottom = 136.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        // Header Status Penjaga Kunci Aplikasi
        item {
            val lockerHealthy = device.isDeviceOwner || device.hasAccessibilityPermission
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accent = if (lockerHealthy) NexusColors.CyanAccent else NexusColors.RoseAlert
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pengunci Aplikasi — ${device.name}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.TextPrimary
                            )
                            Text(
                                text = NexusIdText.lockModeLabel(device.enforcementMode),
                                fontSize = 12.sp,
                                color = if (lockerHealthy) NexusColors.CyanAccent else NexusColors.RoseAlert
                            )
                        }
                        Icon(
                            imageVector = if (lockerHealthy) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (lockerHealthy) NexusColors.EmeraldOk else NexusColors.RoseAlert
                        )
                    }

                    Text(
                        text = "$confirmedLockedCount Terkonfirmasi · $pendingCount Menunggu Konfirmasi · $failedCount Gagal Mengunci",
                        fontSize = 12.sp,
                        color = NexusColors.TextMuted
                    )

                    if (!lockerHealthy) {
                        Text(
                            text = device.accessibilityStatusReason
                                ?: "Izin Aksesibilitas belum aktif atau dicabut di perangkat target. Kunci aplikasi tidak akan berlaku sebelum izin diaktifkan.",
                            fontSize = 12.sp,
                            color = Color(0xFFFDA4AF),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NexusColors.RoseAlert.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                .border(1.dp, NexusColors.RoseAlert.copy(alpha = 0.40f), RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showSecurityModesInfo = !showSecurityModesInfo }
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (showSecurityModesInfo) "Sembunyikan Info Mode & Keterbatasan Keamanan" else "Lihat Info Mode Normal vs Device Owner",
                            fontSize = 12.sp,
                            color = NexusColors.CyanAccent,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    AnimatedVisibility(
                        visible = showSecurityModesInfo,
                        enter = fadeIn(tween(220)) + expandVertically(tween(240)),
                        exit = fadeOut(tween(180)) + shrinkVertically(tween(200))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NexusColors.InnerSurface, RoundedCornerShape(12.dp))
                                .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "1. Mode Normal (Auto Force Close): Memantau jendela aplikasi foreground dan Recent Apps melalui AccessibilityService, lalu langsung menutup aplikasi terkunci kembali ke layar utama & menghentikan proses latarnya secara otomatis. PIN Darurat luring tetap tersedia pada tab Keamanan di aplikasi NEXUS.",
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )
                            Text(
                                text = "2. Mode Pemilik Perangkat (Device Owner): Menggunakan kebijakan setPackagesSuspended Android Enterprise langsung di level OS. Lebih kuat terhadap bypass, namun hanya aktif jika HP target disiapkan sebagai Device Owner melalui ADB / provisioning.",
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }
                }
            }
        }

        // Pencarian & Filter
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text("Cari nama aplikasi atau paket") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NexusColors.CyanAccent,
                        unfocusedBorderColor = Color(0x33FFFFFF),
                        focusedTextColor = NexusColors.TextPrimary,
                        unfocusedTextColor = NexusColors.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        "all" to "Semua",
                        "locked" to "Terkunci",
                        "issues" to "Tertunda/Gagal",
                        "unlocked" to "Terbuka"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(label, fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${filtered.size} aplikasi ditampilkan", fontSize = 12.sp, color = NexusColors.TextMuted)
                    TextButton(onClick = {
                        selectedPackages = if (selectedPackages.size == selectable.size && selectable.isNotEmpty()) {
                            emptySet()
                        } else {
                            selectable.map { it.packageName }.toSet()
                        }
                    }) {
                        Text(if (selectedPackages.size == selectable.size && selectable.isNotEmpty()) "Batal Pilih" else "Pilih Semua")
                    }
                }

                if (selectedPackages.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onLockApps(selectedPackages.toList())
                                selectedPackages = emptySet()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NexusColors.CyanAccent,
                                contentColor = NexusColors.CanvasDeep
                            )
                        ) {
                            Text("Kunci (${selectedPackages.size})", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                onUnlockApps(selectedPackages.toList())
                                selectedPackages = emptySet()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Buka Terpilih")
                        }
                    }
                }
            }
        }

        items(filtered, key = { it.packageName }) { app ->
            val statusColor = when {
                app.isSystemCritical -> NexusColors.TextMuted
                app.lockStatus == AppLockStatus.LOCKED_CONFIRMED -> NexusColors.CyanAccent
                app.lockStatus == AppLockStatus.LOCK_PENDING -> NexusColors.AmberWarn
                app.lockStatus == AppLockStatus.LOCK_FAILED -> NexusColors.RoseAlert
                else -> NexusColors.EmeraldOk
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accent = if (app.lockStatus == AppLockStatus.LOCK_FAILED) NexusColors.RoseAlert else null
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(
                                checked = selectedPackages.contains(app.packageName),
                                enabled = !app.isSystemCritical,
                                onCheckedChange = { checked ->
                                    selectedPackages = if (checked) {
                                        selectedPackages + app.packageName
                                    } else {
                                        selectedPackages - app.packageName
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.name, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                                Text(app.packageName, fontSize = 11.sp, color = NexusColors.TextMuted)
                                Text(
                                    text = if (app.isSystemCritical) "Sistem Dilindungi" else NexusIdText.lockStatusLabel(app.lockStatus),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusColor
                                )
                            }
                        }

                        if (app.isSystemCritical) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = NexusColors.TextMuted, modifier = Modifier.size(18.dp))
                        } else if (app.lockStatus == AppLockStatus.LOCKED_CONFIRMED || app.lockStatus == AppLockStatus.LOCK_PENDING) {
                            FilledTonalButton(
                                onClick = { onUnlockApps(listOf(app.packageName)) },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Buka", fontSize = 12.sp)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onLockApps(listOf(app.packageName)) },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (app.lockStatus == AppLockStatus.LOCK_FAILED) "Coba Lagi" else "Kunci", fontSize = 12.sp)
                            }
                        }
                    }

                    if (!app.lockError.isNullOrBlank()) {
                        Text(
                            text = "Alasan gagal: ${app.lockError}",
                            fontSize = 11.sp,
                            color = Color(0xFFFDA4AF),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NexusColors.RoseAlert.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (auditLogs.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text("Riwayat Penguncian Terbaru", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
            }
            items(auditLogs.take(5), key = { it.id }) { log ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "${NexusIdText.actionLabel(log.action)} · ${NexusIdText.actorLabel(log.actorLabel)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = NexusColors.TextPrimary
                        )
                        Text(NexusIdText.auditDetails(log.details), fontSize = 11.sp, color = NexusColors.TextMuted)
                    }
                }
            }
        }
    }
    }
}
