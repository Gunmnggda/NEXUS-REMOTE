package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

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

    val filtered = remember(device.apps, searchQuery, filter) {
        device.apps.filter { app ->
            val matchesFilter = when (filter) {
                "locked" -> app.locked
                "unlocked" -> !app.locked
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                app.name.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    val selectable = filtered.filter { !it.isSystemCritical }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Pengunci Aplikasi — ${device.name}",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = NexusColors.TextPrimary
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("Cari nama aplikasi atau nama paket") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to "Semua", "locked" to "Terkunci", "unlocked" to "Terbuka").forEach { (key, label) ->
                FilterChip(
                    selected = filter == key,
                    onClick = { filter = key },
                    label = { Text(label) }
                )
            }
            Spacer(Modifier.weight(1f))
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
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Kunci Terpilih (${selectedPackages.size})")
                }
                OutlinedButton(
                    onClick = {
                        onUnlockApps(selectedPackages.toList())
                        selectedPackages = emptySet()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Buka Terpilih")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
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
                            Column {
                                Text(app.name, fontWeight = FontWeight.Medium, color = NexusColors.TextPrimary)
                                Text(app.packageName, fontSize = 11.sp, color = NexusColors.TextMuted)
                                Text(
                                    text = when {
                                        app.isSystemCritical -> "Sistem Dilindungi"
                                        app.locked -> "Status: Terkunci"
                                        else -> "Status: Terbuka"
                                    },
                                    fontSize = 11.sp,
                                    color = when {
                                        app.isSystemCritical -> NexusColors.TextMuted
                                        app.locked -> NexusColors.RoseAlert
                                        else -> NexusColors.EmeraldOk
                                    }
                                )
                            }
                        }

                        if (app.isSystemCritical) {
                            Text("Dilindungi", fontSize = 11.sp, color = NexusColors.TextMuted)
                        } else if (app.locked) {
                            FilledTonalButton(onClick = { onUnlockApps(listOf(app.packageName)) }) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Buka")
                            }
                        } else {
                            OutlinedButton(onClick = { onLockApps(listOf(app.packageName)) }) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Kunci")
                            }
                        }
                    }
                }
            }

            if (auditLogs.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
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
