package com.nexusremote.controller.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.NexusColors

@Composable
fun AuthScreen(
    needsSetup: Boolean,
    statusMessage: String?,
    onSetupPasscode: (passcode: String, label: String) -> Unit,
    onLogin: (passcode: String, label: String) -> Unit
) {
    var passcode by remember { mutableStateOf("") }
    var confirmPasscode by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("Controller Utama") }
    var localError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = NexusColors.CyanAccent
                    )
                    Column {
                        Text(
                            text = "NEXUS REMOTE",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexusColors.TextPrimary
                        )
                        Text(
                            text = if (needsSetup) "Pengaturan Sandi Awal Controller" else "Masuk ke Konsol Controller",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted
                        )
                    }
                }

                Text(
                    text = if (needsSetup) {
                        "Buat sandi Controller untuk mengamankan pairing perangkat, penguncian aplikasi, dan perintah jarak jauh."
                    } else {
                        "Masukkan sandi Controller Anda untuk membuka sesi kendali jarak jauh."
                    },
                    fontSize = 13.sp,
                    color = NexusColors.TextMuted
                )

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Identitas Controller") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = passcode,
                    onValueChange = { passcode = it },
                    label = { Text(if (needsSetup) "Buat Sandi Controller" else "Sandi Controller") },
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (needsSetup) {
                    OutlinedTextField(
                        value = confirmPasscode,
                        onValueChange = { confirmPasscode = it },
                        label = { Text("Konfirmasi Sandi") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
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
                            onSetupPasscode(passcode.trim(), label.trim().ifBlank { "Controller Utama" })
                        } else {
                            if (passcode.isBlank()) {
                                localError = "Masukkan sandi Controller."
                                return@Button
                            }
                            onLogin(passcode.trim(), label.trim().ifBlank { "Controller Utama" })
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (needsSetup) "Simpan Sandi & Masuk" else "Buka Konsol Controller")
                }
            }
        }
    }
}
