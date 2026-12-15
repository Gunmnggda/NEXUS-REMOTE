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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.UserAccountInfo
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusBackgroundStyle
import com.nexusremote.controller.ui.theme.NexusColors
import com.nexusremote.controller.ui.theme.NexusGlassConfig
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    selectedDevice: DeviceTelemetry?,
    updateState: ControllerUpdateUiState,
    currentUser: UserAccountInfo?,
    onUpdateGlassConfig: ((NexusGlassConfig) -> NexusGlassConfig) -> Unit,
    onResetGlassConfig: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onUpdateEmergencyPin: (deviceId: String, pin: String) -> Unit,
    onLogout: () -> Unit
) {
    val cfg = LocalGlassConfig.current
    var activeTab by remember { mutableStateOf("glass") }
    var pinDraft by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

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
                        SubPanelTab("glass", "Tampilan Kaca"),
                        SubPanelTab("security", "Keamanan & Kunci"),
                        SubPanelTab("app", "Aplikasi & Update")
                    ),
                    selectedKey = activeTab,
                    onSelect = { activeTab = it }
                )
            }

            if (activeTab == "glass") {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = cfg.backgroundStyle.primaryGlow) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = NexusColors.CyanAccent)
                                    Column {
                                        Text("Tampilan Liquid Glass", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                                        Text("Diterapkan langsung ke seluruh aplikasi", fontSize = 11.sp, color = NexusColors.TextMuted)
                                    }
                                }
                                OutlinedButton(onClick = onResetGlassConfig, shape = RoundedCornerShape(12.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset", fontSize = 11.sp)
                                }
                            }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x33020617), RoundedCornerShape(cfg.glassRadius.dp))
                                .border(
                                    1.dp,
                                    cfg.backgroundStyle.primaryGlow.copy(alpha = cfg.borderOpacity),
                                    RoundedCornerShape(cfg.glassRadius.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Pratinjau Panel Kaca · Gaya ${cfg.backgroundStyle.label}",
                                fontSize = 12.sp,
                                color = NexusColors.CyanAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        GlassSliderControl(
                            label = "1. Transparansi Kaca",
                            valueText = "${(cfg.glassTransparency * 100).toInt()}%",
                            value = cfg.glassTransparency,
                            range = 0.35f..0.92f,
                            onChange = { v -> onUpdateGlassConfig { it.copy(glassTransparency = v) } }
                        )

                        GlassSliderControl(
                            label = "2. Intensitas Blur Kaca",
                            valueText = "${cfg.blurIntensity.toInt()} dp",
                            value = cfg.blurIntensity,
                            range = 0f..36f,
                            onChange = { v -> onUpdateGlassConfig { it.copy(blurIntensity = v) } }
                        )

                        GlassSliderControl(
                            label = "3. Opasitas Garis Kaca",
                            valueText = "${(cfg.borderOpacity * 100).toInt()}%",
                            value = cfg.borderOpacity,
                            range = 0.08f..0.60f,
                            onChange = { v -> onUpdateGlassConfig { it.copy(borderOpacity = v) } }
                        )

                        GlassSliderControl(
                            label = "4. Intensitas Kilau & Glow",
                            valueText = "${(cfg.glowIntensity * 100).toInt()}%",
                            value = cfg.glowIntensity,
                            range = 0f..1f,
                            onChange = { v -> onUpdateGlassConfig { it.copy(glowIntensity = v) } }
                        )

                        GlassSliderControl(
                            label = "5. Kecepatan Animasi Cairan",
                            valueText = "${String.format("%.1f", cfg.animationSpeed)}x",
                            value = cfg.animationSpeed,
                            range = 0.4f..2.0f,
                            onChange = { v -> onUpdateGlassConfig { it.copy(animationSpeed = v) } }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Kurangi Animasi (Hemat Daya)", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            Switch(
                                checked = cfg.reducedAnimation,
                                onCheckedChange = { r -> onUpdateGlassConfig { it.copy(reducedAnimation = r) } }
                            )
                        }

                        GlassSliderControl(
                            label = "6. Radius Sudut Kaca",
                            valueText = "${cfg.glassRadius.toInt()} dp",
                            value = cfg.glassRadius,
                            range = 12f..32f,
                            onChange = { v -> onUpdateGlassConfig { it.copy(glassRadius = v) } }
                        )

                        Text("7. Gaya Latar Belakang Aurora", fontSize = 12.sp, color = NexusColors.TextPrimary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NexusBackgroundStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = cfg.backgroundStyle == style,
                                    onClick = { onUpdateGlassConfig { it.copy(backgroundStyle = style) } },
                                    label = { Text(style.label, fontSize = 11.sp) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("8. Efek Cahaya Dinamis", fontSize = 12.sp, color = NexusColors.TextPrimary)
                                Text("Refleksi tepi & pendaran cahaya aurora halus", fontSize = 11.sp, color = NexusColors.TextMuted)
                            }
                            Switch(
                                checked = cfg.dynamicLightEffects,
                                onCheckedChange = { enabled -> onUpdateGlassConfig { it.copy(dynamicLightEffects = enabled) } }
                            )
                        }
                    }
                }
            }
        }

        if (activeTab == "security") {
            if (currentUser != null) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                        Row(
                            modifier = Modifier.padding(14.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(NexusColors.CyanAccent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = NexusColors.CyanAccent)
                            }
                            Column {
                                Text("Masuk sebagai ${currentUser.name}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                                Text("Akun terhubung di perangkat ini", fontSize = 11.sp, color = NexusColors.TextMuted)
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = NexusColors.CyanAccent)
                            Text("PIN Darurat HP Target", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        }
                        Text(
                            text = if (selectedDevice != null) {
                                "Perangkat terpilih: ${selectedDevice.name}. PIN digunakan pemilik HP di aplikasi NEXUS saat luring untuk membuka aplikasi terkunci."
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
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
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
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.CyanAccent,
                                    contentColor = Color(0xFF040814)
                                )
                            ) {
                                Text("Simpan & Sinkronkan PIN Darurat", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Kunci Sesi Aplikasi", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        Text("Kunci aplikasi ini agar memerlukan nama pengguna & kata sandi kembali saat dibuka.", fontSize = 12.sp, color = NexusColors.TextMuted)
                        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Text("Keluar & Kunci Aplikasi")
                        }
                    }
                }
            }
        }

        if (activeTab == "app") {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NexusColors.EmeraldOk)
                            Text(
                                text = if (updateState.available != null) {
                                    "Pembaruan tersedia: v${updateState.available.versionName}"
                                } else {
                                    "Versi terpasang: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NexusColors.TextPrimary
                            )
                        }
                        if (!updateState.statusText.isNullOrBlank()) {
                            Text(updateState.statusText, fontSize = 11.sp, color = NexusColors.TextMuted)
                        }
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
                                            else -> "Lihat & Perbarui"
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
private fun GlassSliderControl(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 12.sp, color = NexusColors.TextPrimary)
            Text(valueText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.CyanAccent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range
        )
    }
}
