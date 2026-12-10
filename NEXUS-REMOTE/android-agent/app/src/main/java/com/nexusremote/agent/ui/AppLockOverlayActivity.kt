package com.nexusremote.agent.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusForegroundService

class AppLockOverlayActivity : ComponentActivity() {
    companion object {
        const val EXTRA_LOCKED_PACKAGE = "extra_locked_package"
    }

    private var lockedPackageState by mutableStateOf("")

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        lockedPackageState = intent.getStringExtra(EXTRA_LOCKED_PACKAGE).orEmpty()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockedPackageState = intent.getStringExtra(EXTRA_LOCKED_PACKAGE).orEmpty()
        val store = AgentSecureStore(applicationContext)
        val hardware = HardwareController(applicationContext)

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

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF060B18), Color(0xFF0F172A))
                            )
                        )
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xB80F172A), RoundedCornerShape(24.dp))
                            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(24.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Aplikasi Terkunci", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(lockedPackageState, fontSize = 12.sp, color = Color(0xFF94A3B8))
                        Text(
                            text = "Aplikasi ini sedang dikunci oleh NEXUS Pengendali. Gunakan Pengendali untuk membuka dari jarak jauh atau masukkan PIN Darurat Pemilik.",
                            fontSize = 13.sp,
                            color = Color(0xFFCBD5E1)
                        )

                        Button(
                            onClick = { showPinDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("PIN Darurat Pemilik")
                        }
                        OutlinedButton(
                            onClick = { navigateHome() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Kembali ke Layar Utama")
                        }

                        if (showPinDialog) {
                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { pinInput = it.filter(Char::isDigit).take(8) },
                                label = { Text("Masukkan PIN Darurat") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (errorMessage != null) {
                                Text(errorMessage.orEmpty(), color = Color(0xFFFB7185), fontSize = 12.sp)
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
                                            finish()
                                        }
                                        is AgentSecureStore.PinCheckResult.Invalid -> {
                                            store.appendOfflineAudit("EMERGENCY_PIN_FAILED", lockedPackageState)
                                            errorMessage = "PIN salah (${res.remainingAttempts} percobaan tersisa)"
                                        }
                                        is AgentSecureStore.PinCheckResult.LockedOut -> {
                                            errorMessage = "Terlalu banyak percobaan gagal. Coba lagi dalam ${res.secondsRemaining} detik."
                                        }
                                        is AgentSecureStore.PinCheckResult.NotConfigured -> {
                                            errorMessage = "PIN Darurat belum dikonfigurasi."
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Buka Aplikasi Ini")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun navigateHome() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
        finish()
    }
}
