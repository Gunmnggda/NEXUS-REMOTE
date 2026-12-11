package com.nexusremote.controller.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState

@Composable
fun AuthScreen(
    needsSetup: Boolean,
    serverBaseUrl: String,
    statusMessage: String?,
    updateState: ControllerUpdateUiState,
    onUpdateServerUrl: (String) -> Unit,
    onSetupPasscode: (passcode: String, label: String) -> Unit,
    onLogin: (passcode: String, label: String) -> Unit,
    onInstallOrCheckUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit
) {
    val cfg = LocalGlassConfig.current
    var passcode by remember { mutableStateOf("") }
    var confirmPasscode by remember { mutableStateOf("") }
    var label by remember(needsSetup) { mutableStateOf(if (needsSetup) "Pengendali Utama" else "") }
    var serverDraft by remember(serverBaseUrl) { mutableStateOf(serverBaseUrl) }
    var localError by remember { mutableStateOf<String?>(null) }

    // Tampilkan editor server hanya jika URL bawaan belum diatur / terjadi error server HTML
    val urlNeedsAttention = serverBaseUrl.isBlank() ||
        serverBaseUrl.contains("your-nexus-server.example.com", ignoreCase = true) ||
        (statusMessage?.contains("HTML", ignoreCase = true) == true) ||
        (statusMessage?.contains("Alamat Server", ignoreCase = true) == true)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.size(8.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (updateState.available != null) {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.EmeraldOk) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NexusColors.EmeraldOk)
                            Text(
                                text = "Pembaruan APK Tersedia (v${updateState.available.versionName})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.TextPrimary
                            )
                        }
                        if (!updateState.statusText.isNullOrBlank()) {
                            Text(updateState.statusText, fontSize = 11.sp, color = NexusColors.TextMuted)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (updateState.needsInstallPermission) {
                                Button(
                                    onClick = onOpenInstallPermission,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = NexusColors.AmberWarn, contentColor = Color(0xFF040814))
                                ) {
                                    Text("Izinkan Pemasangan", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = onInstallOrCheckUpdate,
                                    enabled = updateState.downloadingProgress == null,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = NexusColors.EmeraldOk, contentColor = Color(0xFF040814))
                                ) {
                                    Text(
                                        text = if (updateState.downloadingProgress != null) {
                                            "Mengunduh ${updateState.downloadingProgress}%"
                                        } else {
                                            "Perbarui Otomatis"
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

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accent = cfg.backgroundStyle.primaryGlow
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            cfg.backgroundStyle.primaryGlow.copy(alpha = 0.28f),
                                            cfg.backgroundStyle.secondaryGlow.copy(alpha = 0.24f)
                                        )
                                    ),
                                    RoundedCornerShape(14.dp)
                                )
                                .border(1.dp, cfg.backgroundStyle.primaryGlow.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = NexusColors.CyanAccent
                            )
                        }
                        Column {
                            Text(
                                text = "NEXUS REMOTE",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.TextPrimary
                            )
                            Text(
                                text = if (needsSetup) "Pengaturan Admin & PIN Awal" else "Masuk Multi-Pengguna",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }

                    Text(
                        text = if (needsSetup) {
                            "Buat akun Admin pertama dengan PIN angka (minimal 6 digit). Anda dapat menambahkan akun & PIN untuk teman/operator di tab Pengaturan."
                        } else {
                            "Masukkan PIN angka pribadi Anda (atau isi Nama + PIN) untuk membuka konsol kendali jarak jauh."
                        },
                        fontSize = 13.sp,
                        color = NexusColors.TextMuted
                    )

                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NexusColors.CyanAccent,
                        unfocusedBorderColor = Color(0x33FFFFFF),
                        focusedTextColor = NexusColors.TextPrimary,
                        unfocusedTextColor = NexusColors.TextPrimary
                    )

                    // Hanya tampil jika URL server belum dikonfigurasi/bermasalah agar halaman login bersih
                    AnimatedVisibility(
                        visible = urlNeedsAttention,
                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x3A020617), RoundedCornerShape(14.dp))
                                .border(1.dp, NexusColors.AmberWarn.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Atur Alamat Server NEXUS",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NexusColors.AmberWarn
                            )
                            OutlinedTextField(
                                value = serverDraft,
                                onValueChange = { serverDraft = it },
                                label = { Text("URL Server (mis. https://backend-anda.wisp.uno)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    localError = null
                                    onUpdateServerUrl(serverDraft)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Simpan & Hubungkan Server", fontSize = 12.sp)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = {
                            Text(if (needsSetup) "Nama Admin Utama" else "Nama Pengguna (opsional)")
                        },
                        placeholder = {
                            if (!needsSetup) Text("Kosongkan jika masuk dengan PIN saja", fontSize = 12.sp)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = passcode,
                        onValueChange = { input -> passcode = input.filter(Char::isDigit).take(12) },
                        label = { Text(if (needsSetup) "Buat PIN Angka (6–12 digit)" else "PIN Pribadi (6–12 digit)") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = NexusColors.CyanAccent) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (needsSetup) {
                        OutlinedTextField(
                            value = confirmPasscode,
                            onValueChange = { input -> confirmPasscode = input.filter(Char::isDigit).take(12) },
                            label = { Text("Konfirmasi Sandi Angka") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val err = localError ?: statusMessage
                    if (!err.isNullOrBlank()) {
                        val isInfo = err.startsWith("Terhubung ke server")
                        Text(
                            text = err,
                            fontSize = 12.sp,
                            color = if (isInfo) NexusColors.EmeraldOk else NexusColors.RoseAlert
                        )
                    }

                    Button(
                        onClick = {
                            localError = null
                            if (needsSetup) {
                                if (passcode.length < 6) {
                                    localError = "Sandi angka minimal 6 digit."
                                    return@Button
                                }
                                if (passcode != confirmPasscode) {
                                    localError = "Konfirmasi sandi angka tidak cocok."
                                    return@Button
                                }
                                onSetupPasscode(passcode, label.trim().ifBlank { "Pengendali Utama" })
                            } else {
                                if (passcode.isBlank()) {
                                    localError = "Masukkan PIN pribadi Anda terlebih dahulu."
                                    return@Button
                                }
                                onLogin(passcode, label.trim())
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NexusColors.CyanAccent,
                            contentColor = Color(0xFF040814)
                        )
                    ) {
                        Text(
                            text = if (needsSetup) "Simpan Sandi & Masuk" else "Buka Konsol NEXUS REMOTE",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Versi APK di bagian paling bawah
        Text(
            text = "NEXUS REMOTE · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            fontSize = 11.sp,
            color = NexusColors.TextMuted,
            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
        )
    }
}
