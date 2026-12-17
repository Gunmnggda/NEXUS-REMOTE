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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState

@Composable
fun AuthScreen(
    serverBaseUrl: String,
    savedUsername: String,
    authLoading: Boolean,
    statusMessage: String?,
    updateState: ControllerUpdateUiState,
    onUpdateServerUrl: (String) -> Unit,
    onLogin: (username: String, password: String) -> Unit,
    onRegister: (username: String, password: String) -> Unit,
    onOpenUpdateOverlay: () -> Unit,
    onOpenInstallPermission: () -> Unit
) {
    val cfg = LocalGlassConfig.current
    var isRegisterMode by remember(savedUsername) { mutableStateOf(false) }
    var username by remember(savedUsername) { mutableStateOf(savedUsername) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var serverDraft by remember(serverBaseUrl) { mutableStateOf(serverBaseUrl) }
    var localError by remember { mutableStateOf<String?>(null) }

    val urlNeedsAttention = serverBaseUrl.isBlank() ||
        serverBaseUrl.contains("your-nexus-server.example.com", ignoreCase = true)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sidePad = if (maxWidth < 360.dp) 14.dp else 22.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(sidePad),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.size(8.dp))

            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            if (updateState.available != null) {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenUpdateOverlay)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NexusColors.CyanAccent)
                            Column {
                                Text(
                                    text = "Versi baru v${updateState.available.versionName} tersedia",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary
                                )
                                Text(
                                    text = "Ketuk untuk melihat apa yang baru & konfirmasi perbarui.",
                                    fontSize = 11.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                        }
                        Text(
                            text = "Lihat",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexusColors.CyanAccent
                        )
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
                                    if (cfg.backgroundStyle.isPureClear) {
                                        Brush.linearGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.22f),
                                                Color.White.copy(alpha = 0.08f)
                                            )
                                        )
                                    } else {
                                        Brush.linearGradient(
                                            listOf(
                                                cfg.backgroundStyle.primaryGlow.copy(alpha = 0.28f),
                                                cfg.backgroundStyle.secondaryGlow.copy(alpha = 0.24f)
                                            )
                                        )
                                    },
                                    RoundedCornerShape(14.dp)
                                )
                                .border(
                                    1.dp,
                                    if (cfg.backgroundStyle.isPureClear) {
                                        Color.White.copy(alpha = 0.65f)
                                    } else {
                                        cfg.backgroundStyle.primaryGlow.copy(alpha = 0.55f)
                                    },
                                    RoundedCornerShape(14.dp)
                                ),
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
                                text = if (isRegisterMode) "Buat Akun Baru" else "Masuk Akun Pengguna",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }

                    // Mode Switcher: Masuk | Buat Akun
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(NexusColors.InnerSurface)
                            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val tabs = listOf(false to "Masuk", true to "Buat Akun")
                        tabs.forEach { (registerTab, title) ->
                            val selected = isRegisterMode == registerTab
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selected) NexusColors.CyanAccent.copy(alpha = 0.22f) else Color.Transparent
                                    )
                                    .then(
                                        if (selected) {
                                            Modifier.border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        } else Modifier
                                    )
                                    .clickable(enabled = !authLoading) {
                                        isRegisterMode = registerTab
                                        localError = null
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) NexusColors.CyanAccent else NexusColors.TextMuted
                                )
                            }
                        }
                    }

                    Text(
                        text = if (isRegisterMode) {
                            "Daftarkan nama pengguna dan kata sandi Anda sendiri agar langsung dikenali saat memakai aplikasi ini."
                        } else {
                            "Masukkan nama pengguna dan kata sandi akun Anda untuk membuka aplikasi."
                        },
                        fontSize = 12.sp,
                        color = NexusColors.TextMuted
                    )

                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NexusColors.CyanAccent,
                        unfocusedBorderColor = Color(0x33FFFFFF),
                        focusedTextColor = NexusColors.TextPrimary,
                        unfocusedTextColor = NexusColors.TextPrimary
                    )

                    AnimatedVisibility(
                        visible = urlNeedsAttention,
                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NexusColors.InnerSurface, RoundedCornerShape(14.dp))
                                .border(1.dp, NexusColors.AmberWarn.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Konfigurasi Koneksi Layanan",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = NexusColors.AmberWarn
                            )
                            OutlinedTextField(
                                value = serverDraft,
                                onValueChange = { serverDraft = it },
                                label = { Text("URL Layanan") },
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
                                Text("Hubungkan", fontSize = 12.sp)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Nama Pengguna (wajib)") },
                        placeholder = { Text("Contoh: Budi / Andi01", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = NexusColors.CyanAccent) },
                        singleLine = true,
                        enabled = !authLoading,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Kata Sandi (min 6 karakter)") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = NexusColors.CyanAccent) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Lihat kata sandi",
                                    tint = NexusColors.TextMuted
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        enabled = !authLoading,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth()
                    )

                    AnimatedVisibility(
                        visible = isRegisterMode,
                        enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
                    ) {
                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it },
                            label = { Text("Ulangi Kata Sandi") },
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = NexusColors.CyanAccent) },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            enabled = !authLoading,
                            shape = RoundedCornerShape(14.dp),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    val err = localError ?: statusMessage
                    if (!err.isNullOrBlank()) {
                        val isInfo = err.startsWith("Terhubung")
                        Text(
                            text = err,
                            fontSize = 12.sp,
                            color = if (isInfo) NexusColors.EmeraldOk else NexusColors.RoseAlert
                        )
                    }

                    Button(
                        onClick = {
                            localError = null
                            val cleanUser = username.trim()
                            if (cleanUser.length < 3) {
                                localError = "Nama pengguna wajib diisi minimal 3 karakter."
                                return@Button
                            }
                            if (password.length < 6) {
                                localError = "Kata sandi wajib diisi minimal 6 karakter."
                                return@Button
                            }
                            if (isRegisterMode) {
                                if (password != confirmPassword) {
                                    localError = "Konfirmasi kata sandi tidak cocok."
                                    return@Button
                                }
                                onRegister(cleanUser, password)
                            } else {
                                onLogin(cleanUser, password)
                            }
                        },
                        enabled = !authLoading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NexusColors.CyanAccent,
                            contentColor = NexusColors.CanvasDeep
                        )
                    ) {
                        if (authLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = NexusColors.CanvasDeep,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                text = if (isRegisterMode) "Buat Akun & Masuk" else "Masuk Aplikasi",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "NEXUS REMOTE · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
            fontSize = 11.sp,
            color = NexusColors.TextMuted,
            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
        )
    }
    }
}
