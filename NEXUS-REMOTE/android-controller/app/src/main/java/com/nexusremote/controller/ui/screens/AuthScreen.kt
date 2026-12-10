package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors

@Composable
fun AuthScreen(
    needsSetup: Boolean,
    statusMessage: String?,
    onSetupPasscode: (passcode: String, label: String) -> Unit,
    onLogin: (passcode: String, label: String) -> Unit
) {
    val cfg = LocalGlassConfig.current
    var passcode by remember { mutableStateOf("") }
    var confirmPasscode by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("Pengendali Utama") }
    var localError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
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
                    Text(text = err, fontSize = 12.sp, color = NexusColors.RoseAlert)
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
}
