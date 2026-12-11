package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.window.Dialog
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.UserAccountInfo
import com.nexusremote.controller.data.model.ActiveSessionInfo
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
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
    serverBaseUrl: String,
    updateState: ControllerUpdateUiState,
    sessions: List<ActiveSessionInfo>,
    auditLogs: List<AuditLogEntry>,
    currentUser: UserAccountInfo?,
    users: List<UserAccountInfo>,
    onUpdateGlassConfig: ((NexusGlassConfig) -> NexusGlassConfig) -> Unit,
    onResetGlassConfig: () -> Unit,
    onUpdateServerUrl: (String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onUpdateEmergencyPin: (deviceId: String, pin: String) -> Unit,
    onEmergencyDisconnectAll: () -> Unit,
    onRefreshSecurity: () -> Unit,
    onRefreshUsers: () -> Unit,
    onAddUser: (name: String, pin: String, role: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onUpdateUserPin: (userId: String, pin: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onDeleteUser: (userId: String, onDone: (Boolean, String?) -> Unit) -> Unit,
    onLogout: () -> Unit
) {
    val cfg = LocalGlassConfig.current
    var activeTab by remember { mutableStateOf("glass") }
    var pinDraft by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var serverDraft by remember(serverBaseUrl) { mutableStateOf(serverBaseUrl) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    // State kelola multi-pengguna & PIN
    var newUserName by remember { mutableStateOf("") }
    var newUserPin by remember { mutableStateOf("") }
    var newUserRole by remember { mutableStateOf("member") }
    var userFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var userSubmitting by remember { mutableStateOf(false) }
    var pinEditTarget by remember { mutableStateOf<UserAccountInfo?>(null) }
    var pinEditValue by remember { mutableStateOf("") }
    var pinEditError by remember { mutableStateOf<String?>(null) }

    val isAdmin = currentUser == null || currentUser.role == "admin"

    LaunchedEffect(activeTab) {
        if (activeTab == "users") {
            onRefreshUsers()
        }
    }

    if (pinEditTarget != null) {
        val target = pinEditTarget!!
        Dialog(onDismissRequest = { pinEditTarget = null }) {
            GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = NexusColors.CyanAccent)
                        Text("Ubah PIN · ${target.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = NexusColors.TextPrimary)
                    }
                    OutlinedTextField(
                        value = pinEditValue,
                        onValueChange = { pinEditValue = it.filter(Char::isDigit).take(12) },
                        label = { Text("PIN Baru (6–12 digit angka)") },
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
                    if (pinEditError != null) {
                        Text(pinEditError.orEmpty(), fontSize = 12.sp, color = NexusColors.RoseAlert)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { pinEditTarget = null },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Batal") }
                        Button(
                            onClick = {
                                if (pinEditValue.length < 6) {
                                    pinEditError = "PIN minimal 6 digit angka."
                                    return@Button
                                }
                                pinEditError = null
                                onUpdateUserPin(target.id, pinEditValue) { ok, err ->
                                    if (ok) {
                                        userFeedback = true to "PIN untuk ${target.name} berhasil diperbarui."
                                        pinEditTarget = null
                                        pinEditValue = ""
                                    } else {
                                        pinEditError = err ?: "Gagal memperbarui PIN."
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = NexusColors.CyanAccent,
                                contentColor = Color(0xFF040814)
                            )
                        ) { Text("Simpan PIN", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }

    if (showDisconnectConfirm) {
        Dialog(onDismissRequest = { showDisconnectConfirm = false }) {
            GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.RoseAlert) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = NexusColors.RoseAlert)
                        Text("Putuskan Semua Sesi?", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = NexusColors.TextPrimary)
                    }
                    Text(
                        text = "Semua koneksi Pengendali dan Agen aktif saat ini akan diputus segera dari server.",
                        fontSize = 13.sp,
                        color = NexusColors.TextMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showDisconnectConfirm = false },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Batal") }
                        Button(
                            onClick = {
                                showDisconnectConfirm = false
                                onEmergencyDisconnectAll()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NexusColors.RoseAlert, contentColor = Color.White)
                        ) { Text("Putuskan Semua") }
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
                    SubPanelTab("glass", "Tampilan Kaca"),
                    SubPanelTab("users", "Pengguna & PIN"),
                    SubPanelTab("security", "Keamanan & PIN"),
                    SubPanelTab("server", "Server & Update"),
                    SubPanelTab("audit", "Sesi & Audit")
                ),
                selectedKey = activeTab,
                onSelect = { activeTab = it }
            )
        }

        if (activeTab == "glass") {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = cfg.backgroundStyle.primaryGlow) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, tint = NexusColors.CyanAccent)
                                Column {
                                    Text("Studio Liquid Glass", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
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

        if (activeTab == "users") {
            if (currentUser != null) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                        Row(
                            modifier = Modifier.padding(14.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                    Text("Akun Aktif: ${currentUser.name}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                                    val roleDesc = when (currentUser.role) {
                                        "admin" -> "Admin Penuh · Dapat menambah teman & kelola semua perangkat"
                                        "operator" -> "Operator Bersama · Akses kendali perangkat bersama"
                                        else -> "Pengguna Mandiri · Hanya mengelola perangkat yang di-pairing sendiri"
                                    }
                                    Text(roleDesc, fontSize = 11.sp, color = NexusColors.TextMuted)
                                }
                            }
                            OutlinedButton(onClick = onRefreshUsers, shape = RoundedCornerShape(10.dp)) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                            }
                        }
                    }
                }
            }

            if (isAdmin) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = cfg.backgroundStyle.primaryGlow) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = NexusColors.CyanAccent)
                                Column {
                                    Text("Tambah Pengguna / Teman Baru", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                                    Text("Setiap pengguna mendapat PIN pribadi unik untuk masuk ke aplikasi.", fontSize = 11.sp, color = NexusColors.TextMuted)
                                }
                            }

                            val fieldColors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NexusColors.CyanAccent,
                                unfocusedBorderColor = Color(0x33FFFFFF),
                                focusedTextColor = NexusColors.TextPrimary,
                                unfocusedTextColor = NexusColors.TextPrimary
                            )

                            OutlinedTextField(
                                value = newUserName,
                                onValueChange = { newUserName = it },
                                label = { Text("Nama Teman / Pengguna") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = newUserPin,
                                onValueChange = { newUserPin = it.filter(Char::isDigit).take(12) },
                                label = { Text("PIN Pribadi (6–12 digit angka)") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text("Hak Akses Peran", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = newUserRole == "member",
                                    onClick = { newUserRole = "member" },
                                    label = { Text("Mandiri (HP Sendiri)", fontSize = 11.sp) }
                                )
                                FilterChip(
                                    selected = newUserRole == "operator",
                                    onClick = { newUserRole = "operator" },
                                    label = { Text("Operator Bersama", fontSize = 11.sp) }
                                )
                                FilterChip(
                                    selected = newUserRole == "admin",
                                    onClick = { newUserRole = "admin" },
                                    label = { Text("Admin Penuh", fontSize = 11.sp) }
                                )
                            }
                            Text(
                                text = when (newUserRole) {
                                    "member" -> "Mandiri: Teman hanya melihat dan mengontrol HP target yang ia pasangkan sendiri."
                                    "operator" -> "Operator: Dapat mengendalikan perangkat bersama, tanpa akses tambah/hapus akun."
                                    else -> "Admin: Akses penuh semua perangkat serta manajemen pengguna & PIN."
                                },
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )

                            userFeedback?.let { (ok, msg) ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (ok) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = NexusColors.EmeraldOk, modifier = Modifier.size(16.dp))
                                    }
                                    Text(msg, fontSize = 12.sp, color = if (ok) NexusColors.EmeraldOk else NexusColors.RoseAlert)
                                }
                            }

                            Button(
                                onClick = {
                                    val cleanName = newUserName.trim()
                                    if (cleanName.length < 2) {
                                        userFeedback = false to "Nama pengguna minimal 2 karakter."
                                        return@Button
                                    }
                                    if (newUserPin.length < 6) {
                                        userFeedback = false to "PIN pribadi minimal 6 digit angka."
                                        return@Button
                                    }
                                    userSubmitting = true
                                    userFeedback = null
                                    onAddUser(cleanName, newUserPin, newUserRole) { ok, err ->
                                        userSubmitting = false
                                        if (ok) {
                                            userFeedback = true to "Pengguna '$cleanName' berhasil ditambahkan."
                                            newUserName = ""
                                            newUserPin = ""
                                        } else {
                                            userFeedback = false to (err ?: "Gagal menambahkan pengguna.")
                                        }
                                    }
                                },
                                enabled = !userSubmitting,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.CyanAccent,
                                    contentColor = Color(0xFF040814)
                                )
                            ) {
                                Text(if (userSubmitting) "Menyimpan..." else "Tambah Pengguna & PIN", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                Text("Daftar Akun Pengguna (${users.size})", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
            }

            if (users.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (isAdmin) {
                                "Belum ada pengguna terdaftar di daftar akun. Tambahkan pengguna di atas agar teman Anda dapat masuk memakai PIN masing-masing."
                            } else {
                                "Memuat data akun..."
                            },
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(users, key = { it.id }) { u ->
                    val roleLabel = when (u.role) {
                        "admin" -> "ADMIN"
                        "operator" -> "OPERATOR"
                        else -> "MANDIRI"
                    }
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(14.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(u.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                                    Box(
                                        modifier = Modifier
                                            .background(NexusColors.CyanAccent.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(roleLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = NexusColors.CyanAccent)
                                    }
                                }
                                Text(
                                    text = if (!u.lastLoginAt.isNullOrBlank()) "Login terakhir: ${u.lastLoginAt}" else "Belum pernah masuk",
                                    fontSize = 11.sp,
                                    color = NexusColors.TextMuted
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        pinEditTarget = u
                                        pinEditValue = ""
                                        pinEditError = null
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Ubah PIN", fontSize = 11.sp)
                                }
                                if (isAdmin && !(u.role == "admin" && users.count { it.role == "admin" } <= 1)) {
                                    OutlinedButton(
                                        onClick = {
                                            onDeleteUser(u.id) { ok, err ->
                                                userFeedback = if (ok) {
                                                    true to "Akun '${u.name}' dihapus."
                                                } else {
                                                    false to (err ?: "Gagal menghapus akun.")
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Hapus", tint = NexusColors.RoseAlert, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (activeTab == "security") {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = NexusColors.CyanAccent)
                            Text("PIN Darurat Pemilik HP Target", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        }
                        Text(
                            text = if (selectedDevice != null) {
                                "Perangkat terpilih: ${selectedDevice.name}. PIN digunakan pemilik HP di tab Keamanan aplikasi NEXUS saat luring untuk membuka aplikasi terkunci."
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
                        Text("Manajemen Sesi & Pemutusan Darurat", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { showDisconnectConfirm = true },
                                colors = ButtonDefaults.buttonColors(containerColor = NexusColors.RoseAlert, contentColor = Color.White),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Putuskan Semua Sesi")
                            }
                            OutlinedButton(onClick = onRefreshSecurity, shape = RoundedCornerShape(12.dp)) {
                                Text("Segarkan")
                            }
                        }
                        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Text("Kunci Konsol Pengendali (Keluar)")
                        }
                    }
                }
            }
        }

        if (activeTab == "server") {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Dns, contentDescription = null, tint = NexusColors.CyanAccent)
                            Text("Server Backend & Pembaruan APK", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                        }
                        OutlinedTextField(
                            value = serverDraft,
                            onValueChange = { serverDraft = it },
                            label = { Text("Alamat Server Backend") },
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
                        OutlinedButton(
                            onClick = { onUpdateServerUrl(serverDraft) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Simpan Alamat Server")
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NexusColors.EmeraldOk)
                            Text(
                                text = if (updateState.available != null) {
                                    "Pembaruan tersedia: v${updateState.available.versionName}"
                                } else {
                                    "Versi terpasang: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                                },
                                fontSize = 12.sp,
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
                                            else -> "Perbarui APK"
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

        if (activeTab == "audit") {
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

        // Versi APK paling bawah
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
