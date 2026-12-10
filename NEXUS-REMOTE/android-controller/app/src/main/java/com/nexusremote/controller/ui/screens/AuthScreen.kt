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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
    var label by remember { mutableStateOf("Pengendali Utama") }
    var serverDraft by remember(serverBaseUrl) { mutableStateOf(serverBaseUrl) }
    var localError by remember { mutableStateOf<String?>(null) }

    val urlNeedsAttention = serverBaseUrl.isBlank() ||
        serverBaseUrl.contains("your-nexus-server.example.com", ignoreCase = true) ||
        (statusMessage?.contains("HTML", ignoreCase = true) == true) ||
        (statusMessage?.contains("Server", ignoreCase = true) == true)

    var showServerEditor by remember { mutableStateOf(urlNeedsAttention) }

    LaunchedEffect(urlNeedsAttention) {
        if (urlNeedsAttention) showServerEditor = true
    }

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
                                text = if (needsSetup) "Pengaturan Sandi Awal Pengendali" else "Masuk ke Konsol Pengendali",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }

                    Text(
                        text = if (needsSetup) {
                            "Buat sandi Pengendali untuk mengamankan pemasangan perangkat, monitor telemetri, penguncian aplikasi, dan kendali jarak jauh."
                        } else {
                            "Masukkan sandi Pengendali Anda untuk membuka konsol kendali jarak jauh."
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

                    // Bagian Pengaturan Alamat Server Backend
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x3A020617), RoundedCornerShape(14.dp))
                            .border(
                                1.dp,
                                if (urlNeedsAttention) NexusColors.AmberWarn.copy(alpha = 0.55f) else Color(0x24FFFFFF),
                                RoundedCornerShape(14.dp)
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showServerEditor = !showServerEditor },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Dns, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(16.dp))
                                Column {
                                    Text("Alamat Server Backend", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                                    Text(
                                        text = if (serverBaseUrl.contains("example.com")) "Belum diatur · Ketuk untuk mengisi" else serverBaseUrl,
                                        fontSize = 10.sp,
                                        color = if (urlNeedsAttention) NexusColors.AmberWarn else NexusColors.TextMuted
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (showServerEditor) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = NexusColors.CyanAccent
                            )
                        }

                        AnimatedVisibility(
                            visible = showServerEditor,
                            enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                            exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = serverDraft,
                                    onValueChange = { serverDraft = it },
                                    label = { Text("URL Backend (mis. http://node.wispbyte.com:xxxx)") },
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
                    }

                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Nama Pengendali") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = passcode,
                        onValueChange = { passcode = it },
                        label = { Text(if (needsSetup) "Buat Sandi Pengendali" else "Sandi Pengendali") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = NexusColors.CyanAccent) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (needsSetup) {
                        OutlinedTextField(
                            value = confirmPasscode,
                            onValueChange = { confirmPasscode = it },
                            label = { Text("Konfirmasi Sandi") },
                            visualTransformation = PasswordVisualTransformation(),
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
                                if (passcode.trim().length < 6) {
                                    localError = "Sandi minimal 6 karakter."
                                    return@Button
                                }
                                if (passcode != confirmPasscode) {
                                    localError = "Konfirmasi sandi tidak cocok."
                                    return@Button
                                }
                                onSetupPasscode(passcode.trim(), label.trim().ifBlank { "Pengendali Utama" })
                            } else {
                                if (passcode.isBlank()) {
                                    localError = "Masukkan sandi Pengendali."
                                    return@Button
                                }
                                onLogin(passcode.trim(), label.trim().ifBlank { "Pengendali Utama" })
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
                            text = if (needsSetup) "Simpan Sandi & Masuk" else "Buka Konsol Pengendali",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Versi APK di bagian paling bawah
        Text(
            text = "NEXUS Pengendali · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            fontSize = 11.sp,
            color = NexusColors.TextMuted,
            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
        )
    }
}
