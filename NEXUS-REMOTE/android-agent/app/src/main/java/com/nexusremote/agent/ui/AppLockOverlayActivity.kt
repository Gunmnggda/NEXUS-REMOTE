package com.nexusremote.agent.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusAccessibilityService
import com.nexusremote.agent.service.NexusForegroundService

class AppLockOverlayActivity : ComponentActivity() {
    companion object {
        const val EXTRA_LOCKED_PACKAGE = "extra_locked_package"
    }

    private var lockedPackageState by mutableStateOf("")
    private lateinit var store: AgentSecureStore

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lockedPackageState = intent.getStringExtra(EXTRA_LOCKED_PACKAGE).orEmpty()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AgentSecureStore(applicationContext)
        val hardware = HardwareController(applicationContext)
        lockedPackageState = intent.getStringExtra(EXTRA_LOCKED_PACKAGE).orEmpty()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                navigateHome()
            }
        })

        setContent {
            val styleKey = remember { store.agentThemeStyle.uppercase() }
            val isConan = styleKey == "DETEKTIF_CONAN_KOMIK"
            val isSaitama = styleKey == "SAITAMA_KOMIK"
            val isCrimson = styleKey == "PUTRI_PITA_MERAH"
            val isCobalt = styleKey == "KACA_CAIR_BENING"
            val isPureClear = !isConan && !isSaitama && !isCrimson && !isCobalt
            val clarity = remember { store.agentGlassTransparency.coerceIn(0.15f, 0.95f) }
            val radiusDp = remember { store.agentGlassRadius.dp }
            val accentColor = when {
                isConan -> Color(0xFFFDE68A)
                isSaitama -> Color(0xFFFACC15)
                isCrimson -> Color(0xFFFDA4AF)
                isCobalt -> Color(0xFF93C5FD)
                else -> Color(0xFFF8FAFC)
            }
            val btnContainer = when {
                isConan -> Color(0xFFFBBF24)
                isSaitama -> Color(0xFFFACC15)
                isCrimson -> Color(0xFFE11D48)
                isCobalt -> Color(0xFF60A5FA)
                else -> Color(0xFFF4F4F5)
            }
            val btnContent = when {
                isCrimson -> Color.White
                isCobalt -> Color(0xFF030A1C)
                else -> Color(0xFF090A0D)
            }
            val mutedColor = when {
                isConan -> Color(0xFFEAD3A8)
                isSaitama -> Color(0xFFD4D4D8)
                isCrimson -> Color(0xFFFECDD3)
                isCobalt -> Color(0xFFCBD5E1)
                else -> Color(0xFFA1A1AA)
            }
            val bodyColor = if (isPureClear) Color(0xFFE4E4E7) else Color(0xFFF4F4F6)
            val roseColor = when {
                isConan || isSaitama -> Color(0xFFFCA5A5)
                isCrimson -> Color(0xFFFDA4AF)
                isPureClear -> Color(0xFFF4F4F5)
                else -> Color(0xFFFB7185)
            }

            MaterialTheme(colorScheme = darkColorScheme()) {
                var showPinDialog by remember { mutableStateOf(false) }
                var pinInput by remember { mutableStateOf("") }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                val appLabel = remember(lockedPackageState) {
                    if (lockedPackageState.isBlank()) "Aplikasi" else hardware.getAppLabel(lockedPackageState)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                when {
                                    isConan -> listOf(Color(0xFF261B12), Color(0xFF070504))
                                    isSaitama -> listOf(Color(0xFF1F1F26), Color(0xFF050507))
                                    isCrimson -> listOf(Color(0xFF380917), Color(0xFF050103))
                                    isCobalt -> listOf(Color(0xFF0B276B), Color(0xFF020718))
                                    else -> listOf(Color(0xFF101216), Color(0xFF030406))
                                }
                            )
                        )
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Ambient halo
                    Box(
                        modifier = Modifier
                            .size(280.dp)
                            .then(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(48.dp) else Modifier
                            )
                            .background(
                                when {
                                    isConan -> Color(0x30FBBF24)
                                    isSaitama -> Color(0x2EFACC15)
                                    isCrimson -> Color(0x36F43F5E)
                                    isCobalt -> Color(0x3338BDF8)
                                    else -> Color(0x18FFFFFF)
                                },
                                CircleShape
                            )
                    )

                    val af = (1.12f - clarity * 0.55f).coerceIn(0.32f, 1f)
                    val cardBrush = when {
                        isConan -> Brush.linearGradient(
                            listOf(Color(0xFF231A13).copy(alpha = 0.88f * af), Color(0xFF0D0906).copy(alpha = 0.84f * af))
                        )
                        isSaitama -> Brush.linearGradient(
                            listOf(Color(0xFF1C1C22).copy(alpha = 0.88f * af), Color(0xFF08080A).copy(alpha = 0.84f * af))
                        )
                        isCrimson -> Brush.linearGradient(
                            listOf(Color(0xFF330A18).copy(alpha = 0.88f * af), Color(0xFF0F0308).copy(alpha = 0.84f * af))
                        )
                        isCobalt -> Brush.linearGradient(
                            listOf(Color(0xFF0F172A).copy(alpha = 0.84f * af), Color(0xFF070B18).copy(alpha = 0.70f * af))
                        )
                        else -> {
                            val topAlpha = ((1f - clarity) * 0.22f + 0.03f).coerceIn(0.025f, 0.25f)
                            val botAlpha = ((1f - clarity) * 0.26f + 0.05f).coerceIn(0.04f, 0.29f)
                            Brush.linearGradient(listOf(Color.White.copy(alpha = topAlpha), Color.Black.copy(alpha = botAlpha)))
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(cardBrush, RoundedCornerShape(radiusDp))
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    when {
                                        isConan -> listOf(Color(0xFFFDE68A), Color(0xFFEF4444), Color(0xFFFBBF24))
                                        isSaitama -> listOf(Color(0xFFFACC15), Color(0x66FFFFFF), Color(0xFFEF4444))
                                        isCrimson -> listOf(Color(0xFFFDA4AF), Color(0xFFF43F5E), Color(0xFFE11D48))
                                        isCobalt -> listOf(Color(0x66FFFFFF), Color(0x4438BDF8), Color(0x22FFFFFF))
                                        else -> listOf(Color(0x78FFFFFF), Color(0x28FFFFFF), Color(0x55FFFFFF))
                                    }
                                ),
                                shape = RoundedCornerShape(radiusDp)
                            )
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .background(
                                    when {
                                        isConan -> Color(0x28FBBF24)
                                        isSaitama -> Color(0x28FACC15)
                                        isCrimson -> Color(0x2CF43F5E)
                                        isCobalt -> Color(0x2638BDF8)
                                        else -> Color(0x1FFFFFFF)
                                    },
                                    CircleShape
                                )
                                .border(
                                    1.dp,
                                    when {
                                        isConan -> Color(0x88FBBF24)
                                        isSaitama -> Color(0x88FACC15)
                                        isCrimson -> Color(0x88F43F5E)
                                        isCobalt -> Color(0x6638BDF8)
                                        else -> Color(0x50FFFFFF)
                                    },
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Aplikasi Terkunci",
                                tint = accentColor,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Text(
                            text = "Aplikasi Terkunci",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "$appLabel · $lockedPackageState",
                            fontSize = 12.sp,
                            color = mutedColor,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Aplikasi ini sedang diblokir oleh NEXUS REMOTE. Gunakan Pengendali untuk membuka dari jarak jauh atau masukkan PIN Darurat Pemilik (berfungsi saat internet mati).",
                            fontSize = 13.sp,
                            color = bodyColor,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = { showPinDialog = !showPinDialog },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = btnContainer,
                                contentColor = btnContent
                            )
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("PIN Darurat Pemilik", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = { navigateHome() },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = null, tint = bodyColor, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Kembali ke Layar Utama", color = bodyColor)
                        }

                        if (showPinDialog) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { pinInput = it.filter(Char::isDigit).take(8) },
                                label = { Text("Masukkan PIN Darurat (6–8 digit)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accentColor,
                                    unfocusedBorderColor = Color(0x33FFFFFF),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                )
                            )
                            if (errorMessage != null) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    color = roseColor,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Button(
                                onClick = {
                                    when (val res = store.verifyEmergencyPinOffline(pinInput)) {
                                        is AgentSecureStore.PinCheckResult.Success -> {
                                            val pkg = lockedPackageState
                                            store.unlockPackages(listOf(pkg))
                                            hardware.setPackagesSuspendedIfDeviceOwner(listOf(pkg), false)
                                            store.queuePendingOfflineUnlock(pkg)
                                            store.appendOfflineAudit("EMERGENCY_PIN_UNLOCK", pkg)
                                            NexusForegroundService.flushPendingOfflineState()
                                            NexusAccessibilityService.instance?.dismissBarrierOverlay()
                                            finishAndRemoveTask()
                                        }
                                        is AgentSecureStore.PinCheckResult.Invalid -> {
                                            store.appendOfflineAudit("EMERGENCY_PIN_FAILED", lockedPackageState)
                                            errorMessage = "PIN salah (${res.remainingAttempts} percobaan tersisa)"
                                        }
                                        is AgentSecureStore.PinCheckResult.LockedOut -> {
                                            errorMessage = "Terlalu banyak percobaan salah. Coba lagi dalam ${res.secondsRemaining} detik."
                                        }
                                        is AgentSecureStore.PinCheckResult.NotConfigured -> {
                                            errorMessage = "PIN Darurat belum dikonfigurasi."
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = btnContainer,
                                    contentColor = btnContent
                                )
                            ) {
                                Text("Buka Aplikasi Ini", fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "NEXUS REMOTE · Dual Unlock Aktif",
                                fontSize = 11.sp,
                                color = mutedColor
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && store.isPackageLocked(lockedPackageState)) {
            finishAndRemoveTask()
        }
    }

    private fun navigateHome() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finishAndRemoveTask()
    }
}
