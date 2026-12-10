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
                                listOf(Color(0xFF0E2954), Color(0xFF040814))
                            )
                        )
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Ambient cyan glow halo
                    Box(
                        modifier = Modifier
                            .size(280.dp)
                            .then(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(48.dp) else Modifier
                            )
                            .background(Color(0x3338BDF8), CircleShape)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xCC0F172A), Color(0xA6070B18))
                                ),
                                RoundedCornerShape(28.dp)
                            )
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    listOf(Color(0x66FFFFFF), Color(0x4438BDF8), Color(0x22FFFFFF))
                                ),
                                shape = RoundedCornerShape(28.dp)
                            )
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .background(Color(0x2638BDF8), CircleShape)
                                .border(1.dp, Color(0x6638BDF8), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Aplikasi Terkunci",
                                tint = Color(0xFF38BDF8),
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
                            color = Color(0xFF94A3B8),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Aplikasi ini sedang diblokir oleh NEXUS Pengendali. Gunakan Pengendali untuk membuka dari jarak jauh atau masukkan PIN Darurat Pemilik (berfungsi saat internet mati).",
                            fontSize = 13.sp,
                            color = Color(0xFFCBD5E1),
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = { showPinDialog = !showPinDialog },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF22D3EE),
                                contentColor = Color(0xFF040814)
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
                            Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Kembali ke Layar Utama", color = Color(0xFFE2E8F0))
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
                                    focusedBorderColor = Color(0xFF38BDF8),
                                    unfocusedBorderColor = Color(0x33FFFFFF),
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White
                                )
                            )
                            if (errorMessage != null) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    color = Color(0xFFFB7185),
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
                                    containerColor = Color(0xFF38BDF8),
                                    contentColor = Color(0xFF040814)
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
                                color = Color(0xFF64748B)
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
