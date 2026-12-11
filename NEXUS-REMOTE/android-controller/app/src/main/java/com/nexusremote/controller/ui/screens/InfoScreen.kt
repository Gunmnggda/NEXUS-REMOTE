package com.nexusremote.controller.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import com.nexusremote.controller.ui.viewmodel.AgentShareUiState
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState

@Composable
fun InfoScreen(
    wsConnected: Boolean,
    devicesCount: Int,
    updateState: ControllerUpdateUiState,
    agentShareState: AgentShareUiState,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onShareAgentApk: ((Intent) -> Unit) -> Unit,
    onDownloadAgentApk: () -> Unit
) {
    val context = LocalContext.current
    val cfg = LocalGlassConfig.current
    var activeSection by remember { mutableStateOf("app") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassSubNavBar(
                tabs = listOf(
                    SubPanelTab("app", "Info APK"),
                    SubPanelTab("dev", "Pengembang"),
                    SubPanelTab("guide", "Panduan & Lainnya")
                ),
                selectedKey = activeSection,
                onSelect = { activeSection = it }
            )
        }

        when (activeSection) {
            "app" -> {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = cfg.backgroundStyle.primaryGlow) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    NexusColors.CyanAccent.copy(alpha = 0.28f),
                                                    NexusColors.VioletAccent.copy(alpha = 0.24f)
                                                )
                                            ),
                                            RoundedCornerShape(16.dp)
                                        )
                                        .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(28.dp))
                                }
                                Column {
                                    Text("NEXUS REMOTE", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                                    Text("NEXUS REMOTE · Liquid Glass UI", fontSize = 12.sp, color = NexusColors.CyanAccent)
                                }
                            }

                            Text(
                                text = "Sistem kendali jarak jauh, pemantauan telemetri perangkat real-time, serta penguncian aplikasi otomatis (Auto Force Close) antara perangkat Pengendali NEXUS REMOTE dan aplikasi target NEXUS.",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )

                            InfoRow("Versi Terpasang", "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                            InfoRow("Paket Aplikasi", BuildConfig.APPLICATION_ID)
                            InfoRow("Status Koneksi", if (wsConnected) "Terhubung Langsung" else "Siaga / Menyambung")
                            InfoRow("Perangkat Terhubung", "$devicesCount Perangkat")
                        }
                    }
                }

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.EmeraldOk) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NexusColors.EmeraldOk)
                                Text("Pembaruan Aplikasi Otomatis", fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                            }
                            Text(
                                text = if (updateState.available != null) {
                                    "Versi baru v${updateState.available.versionName} (Build ${updateState.available.versionCode}) tersedia untuk langsung diperbarui tanpa menghapus versi lama."
                                } else {
                                    updateState.statusText ?: "Anda sedang menjalankan versi rilis resmi NEXUS REMOTE."
                                },
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onCheckForUpdates,
                                    enabled = !updateState.checking && updateState.downloadingProgress == null,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(if (updateState.checking) "Memeriksa..." else "Cek Pembaruan", fontSize = 12.sp)
                                }
                                if (updateState.available != null) {
                                    Button(
                                        onClick = {
                                            if (updateState.needsInstallPermission) {
                                                onOpenInstallPermission()
                                            } else {
                                                onInstallUpdate()
                                            }
                                        },
                                        enabled = updateState.downloadingProgress == null,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = NexusColors.EmeraldOk,
                                            contentColor = Color(0xFF040814)
                                        )
                                    ) {
                                        Text(
                                            text = when {
                                                updateState.needsInstallPermission -> "Izinkan Instal"
                                                updateState.downloadingProgress != null -> "${updateState.downloadingProgress}%"
                                                else -> "Perbarui Sekarang"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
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
            }

            "dev" -> {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.VioletAccent) {
                        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    NexusColors.VioletAccent.copy(alpha = 0.34f),
                                                    NexusColors.CyanAccent.copy(alpha = 0.24f)
                                                )
                                            ),
                                            CircleShape
                                        )
                                        .border(1.dp, NexusColors.VioletAccent.copy(alpha = 0.6f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                                }
                                Column {
                                    Text("Gunn Manggda", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                                    Text("Developer & Arsitek Utama", fontSize = 12.sp, color = NexusColors.CyanAccent, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            Text(
                                text = "NEXUS REMOTE dirancang dan dikembangkan oleh Gunn Manggda sebagai platform manajemen dan proteksi perangkat Android terpadu dengan antarmuka Liquid Glass modern serta protokol komunikasi aman berlatensi rendah.",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )

                            InfoRow("Nama Pengembang", "Gunn Manggda")
                            InfoRow("Peran", "Full-Stack Android & Backend Architect")
                            InfoRow("Platform", "Android Native (Kotlin · Jetpack Compose)")
                            InfoRow("Desain UI", "NEXUS Liquid Glass System")
                            InfoRow("Tahun Rilis", "2026")
                        }
                    }
                }

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Code, contentDescription = null, tint = NexusColors.CyanAccent)
                                Text("Arsitektur Ekosistem NEXUS", fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                            }
                            FeatureInfoItem(
                                icon = Icons.Rounded.Lock,
                                title = "Auto Force Close App Locker",
                                desc = "Aplikasi yang dikunci di HP target otomatis keluar dengan sendirinya saat dibuka."
                            )
                            FeatureInfoItem(
                                icon = Icons.Rounded.Security,
                                title = "Koneksi Latar Belakang Persisten",
                                desc = "Aplikasi NEXUS berjalan senyap di latar belakang dengan perlindungan WakeLock & Keep-Alive."
                            )
                            FeatureInfoItem(
                                icon = Icons.Rounded.Info,
                                title = "Dual Unlock Aman",
                                desc = "Buka kunci lewat Pengendali dari jarak jauh maupun PIN Darurat pemilik secara luring di Agen."
                            )
                        }
                    }
                }
            }

            "guide" -> {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Cara Kerja Pengunci Force Close", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = NexusColors.TextPrimary)
                            Text(
                                text = "1. Pilih aplikasi di tab Kunci dari NEXUS REMOTE lalu ketuk Kunci.\n" +
                                    "2. Saat aplikasi tersebut dibuka di HP target (termasuk lewat Recent Apps), Layanan Aksesibilitas NEXUS akan segera menutupnya otomatis kembali ke layar utama.\n" +
                                    "3. Untuk membuka kunci dari NEXUS REMOTE, tekan Buka pada aplikasi terkait. Untuk membuka saat HP target tidak memiliki internet, buka aplikasi NEXUS -> tab Keamanan -> masukkan PIN Darurat Pemilik.",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }
                }

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Tips Menjaga Koneksi Agen Tetap Aktif", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = NexusColors.TextPrimary)
                            Text(
                                text = "• Pastikan izin 'Berjalan Terus di Latar Belakang' (Bebas Penghemat Baterai) aktif di aplikasi NEXUS.\n" +
                                    "• Pastikan 'NEXUS Penjaga Kunci Aplikasi' menyala di Setelan Aksesibilitas HP target.\n" +
                                    "• Semua sandi dan PIN Darurat diproteksi menggunakan hash PBKDF2-SHA256 & penyimpanan terenkripsi Android.",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }
                }
            }
        }

        item {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "NEXUS REMOTE · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) · © 2026 Gunn Manggda",
                    fontSize = 11.sp,
                    color = NexusColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 12.sp, color = NexusColors.TextMuted)
        Spacer(Modifier.width(12.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
    }
}

@Composable
private fun FeatureInfoItem(icon: ImageVector, title: String, desc: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x36020617), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(18.dp))
        Column {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
            Text(desc, fontSize = 11.sp, color = NexusColors.TextMuted)
        }
    }
}
