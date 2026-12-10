package com.nexusremote.agent.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nexusremote.agent.AgentMainActivity
import com.nexusremote.agent.BuildConfig
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class NexusForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: AgentSecureStore
    private lateinit var hardware: HardwareController

    @Volatile
    private var webSocket: WebSocket? = null
    private val isConnecting = AtomicBoolean(false)
    private val isShuttingDown = AtomicBoolean(false)

    @Volatile
    private var lastEnforcementReady: Boolean? = null

    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = AgentSecureStore(applicationContext)
        hardware = HardwareController(applicationContext)
        lastEnforcementReady = hardware.isAppLockerEnforcementReady()

        val notification = buildNotification("NEXUS AGEN Aktif · Menghubungkan...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        // Pulihkan pembatasan Device Owner jika Agen baru dimulai ulang setelah reboot
        val persistedLocks = store.getLockedPackages()
        if (persistedLocks.isNotEmpty() && hardware.isDeviceOwner()) {
            hardware.setPackagesSuspendedIfDeviceOwner(persistedLocks.toList(), true)
        }

        connectSocket()
        startTelemetryLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        connectSocket()
        return START_STICKY
    }

    private fun connectSocket() {
        if (isShuttingDown.get()) return
        val deviceId = store.deviceId ?: return
        val token = store.agentToken ?: return
        if (webSocket != null) return
        if (!isConnecting.compareAndSet(false, true)) return

        val baseUrl = (store.serverBaseUrl ?: BuildConfig.NEXUS_BASE_URL)
            .replace("https://", "wss://")
            .replace("http://", "ws://")
            .trimEnd('/')

        val req = Request.Builder()
            .url("$baseUrl/ws?role=agent&deviceId=$deviceId&token=$token")
            .build()

        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isConnecting.set(false)
                isSocketConnected = true
                lastConnectedAt = System.currentTimeMillis()
                updateNotification("NEXUS AGEN Aktif · Sesi Kendali Jarak Jauh Terhubung")

                // Kirim buka kunci darurat luring sebelum sinkronisasi aturan dari server
                flushOfflineEvents(webSocket)

                val appsPayload = JSONObject()
                    .put("type", "apps:sync")
                    .put("apps", hardware.getInstalledAppsJson())
                webSocket.send(appsPayload.toString())
                sendTelemetry(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { JSONObject(text) }.onSuccess { msg ->
                    handleServerMessage(msg)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isConnecting.set(false)
                isSocketConnected = false
                this@NexusForegroundService.webSocket = null
                if (code == 4003 || code == 4009) {
                    store.clearCredentials()
                    stopSelf()
                } else {
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isConnecting.set(false)
                isSocketConnected = false
                this@NexusForegroundService.webSocket = null
                updateNotification("NEXUS AGEN · Menghubungkan Ulang")
                scheduleReconnect()
            }
        })
    }

    fun flushOfflineEvents(socket: WebSocket? = webSocket) {
        val ws = socket ?: return
        val pendingUnlocks = store.getPendingOfflineUnlocks()
        val offlineAudits = store.getOfflineAudits()
        if (pendingUnlocks.isEmpty() && offlineAudits.isEmpty()) return

        val payload = JSONObject()
            .put("type", "agent:offline_unlock_sync")
            .put("unlocks", JSONArray(pendingUnlocks))
            .put("audits", JSONArray(offlineAudits))

        ws.send(payload.toString())
    }

    private fun sendTelemetry(socket: WebSocket? = webSocket) {
        val ws = socket ?: return
        lastHeartbeatAt = System.currentTimeMillis()
        ws.send(hardware.buildTelemetryJson().toString())
    }

    fun sendLockConfirmation(
        confirmedPackages: List<String>,
        failedPackages: List<String>,
        errorReason: String? = null
    ) {
        val ws = webSocket ?: return
        val mode = hardware.getEnforcementMode()
        store.lastEnforcementMode = mode
        store.lastEnforcementError = errorReason

        val payload = JSONObject()
            .put("type", "app_lock:confirm")
            .put("confirmedPackages", JSONArray(confirmedPackages))
            .put("failedPackages", JSONArray(failedPackages))
            .put("mode", mode)
            .put("errorReason", errorReason ?: JSONObject.NULL)
            .put("hasAccessibilityPermission", hardware.isAccessibilityServiceReady())
            .put("appLockerActive", hardware.isAppLockerEnforcementReady())

        ws.send(payload.toString())
    }

    private fun reconcileAndConfirmDesiredLocks(desiredPackages: Set<String>) {
        if (desiredPackages.isEmpty()) {
            store.setLockedPackages(emptySet())
            sendLockConfirmation(emptyList(), emptyList(), null)
            return
        }

        val list = desiredPackages.toList()
        if (hardware.isAppLockerEnforcementReady()) {
            store.setLockedPackages(desiredPackages)
            hardware.setPackagesSuspendedIfDeviceOwner(list, true)
            NexusAccessibilityService.instance?.enforceCurrentForegroundIfLocked(list)
            sendLockConfirmation(confirmedPackages = list, failedPackages = emptyList(), errorReason = null)
        } else {
            // Tidak bisa menjamin blokir saat ini: laporkan LOCK_FAILED agar Pengendali tidak palsu
            store.setLockedPackages(emptySet())
            sendLockConfirmation(
                confirmedPackages = emptyList(),
                failedPackages = list,
                errorReason = hardware.getAccessibilityStatusReason()
            )
        }
    }

    fun handleEnforcementStateChange() {
        scope.launch {
            val readyNow = hardware.isAppLockerEnforcementReady()
            val prev = lastEnforcementReady
            lastEnforcementReady = readyNow

            sendTelemetry()

            val activeLocks = store.getLockedPackages().toList()
            if (prev == true && !readyNow && activeLocks.isNotEmpty()) {
                store.setLockedPackages(emptySet())
                sendLockConfirmation(
                    confirmedPackages = emptyList(),
                    failedPackages = activeLocks,
                    errorReason = "Izin Aksesibilitas dicabut di perangkat target"
                )
            }
        }
    }

    private fun handleServerMessage(msg: JSONObject) {
        when (msg.optString("type")) {
            "agent:offline_unlock_ack" -> {
                store.clearPendingOfflineUnlocks()
                store.clearOfflineAudits()
                val arr = msg.optJSONArray("lockedPackages")
                if (arr != null) {
                    val locked = buildSet {
                        for (i in 0 until arr.length()) {
                            val pkg = arr.getString(i)
                            if (!hardware.isSystemCriticalPackage(pkg)) add(pkg)
                        }
                    }
                    reconcileAndConfirmDesiredLocks(locked)
                }
            }
            "agent:sync" -> {
                val pbkdf2Salt = msg.optString("emergencyPinPbkdf2Salt")
                val pbkdf2Hash = msg.optString("emergencyPinPbkdf2Hash")
                if (pbkdf2Salt.isNotBlank() && pbkdf2Hash.isNotBlank()) {
                    store.saveSyncedEmergencyPinHash(pbkdf2Salt, pbkdf2Hash)
                }

                val arr = msg.optJSONArray("lockedPackages") ?: return
                val pendingSet = store.getPendingOfflineUnlocks()
                    .mapNotNull { it.optString("packageName").takeIf { p -> p.isNotBlank() } }
                    .toSet()
                val locked = buildSet {
                    for (i in 0 until arr.length()) {
                        val pkg = arr.getString(i)
                        if (!pendingSet.contains(pkg) && !hardware.isSystemCriticalPackage(pkg)) {
                            add(pkg)
                        }
                    }
                }
                reconcileAndConfirmDesiredLocks(locked)
            }
            "emergency_pin:sync" -> {
                store.saveSyncedEmergencyPinHash(
                    msg.optString("pbkdf2Salt"),
                    msg.optString("pbkdf2Hash")
                )
                postActivityNotification(
                    title = "PIN Darurat Diperbarui",
                    message = "PIN Darurat offline disinkronkan oleh Pengendali.",
                    isAlert = false
                )
            }
            "command:dispatch" -> {
                val action = msg.optString("action")
                var commandSuccess = true
                var commandMessage = "Perintah dijalankan"

                when (action) {
                    "FLASHLIGHT_ON" -> {
                        commandSuccess = hardware.setFlashlight(true)
                        commandMessage = if (commandSuccess) {
                            "Senter dinyalakan"
                        } else {
                            "Perangkat ini tidak memiliki lampu kilat kamera yang tersedia"
                        }
                    }
                    "FLASHLIGHT_OFF" -> {
                        commandSuccess = hardware.setFlashlight(false)
                        commandMessage = if (commandSuccess) "Senter dimatikan" else "Gagal mematikan senter"
                    }
                    "VOLUME_UP" -> {
                        val pct = hardware.volumeUp()
                        commandMessage = "Volume dinaikkan ke $pct%"
                    }
                    "VOLUME_DOWN" -> {
                        val pct = hardware.volumeDown()
                        commandMessage = "Volume diturunkan ke $pct%"
                    }
                    "VOLUME_MUTE" -> {
                        val muted = hardware.toggleMute()
                        commandMessage = if (muted) "Audio media dibisukan" else "Suara audio diaktifkan"
                    }
                    "LOCK_SCREEN" -> {
                        commandSuccess = hardware.lockScreen()
                        commandMessage = if (commandSuccess) {
                            "Layar perangkat dikunci"
                        } else {
                            "Izin Admin Perangkat belum diaktifkan di perangkat target"
                        }
                    }
                    "RESTART_DEVICE" -> {
                        commandSuccess = hardware.rebootIfDeviceOwner()
                        commandMessage = if (commandSuccess) {
                            "Perintah mulai ulang perangkat dikirim"
                        } else {
                            "Mulai ulang jarak jauh hanya tersedia pada Mode Pemilik Perangkat (Device Owner)"
                        }
                    }
                    "SHUTDOWN_DEVICE" -> {
                        commandSuccess = false
                        commandMessage = "Matikan perangkat memerlukan hak akses sistem/root pabrikan yang tidak tersedia di Android standar"
                    }
                    "REQUEST_TELEMETRY" -> {
                        commandSuccess = true
                        commandMessage = "Telemetri perangkat terbaru dikirim"
                    }
                    "LAUNCH_APP" -> {
                        val pkg = msg.optString("packageName")
                        if (pkg.isBlank()) {
                            commandSuccess = false
                            commandMessage = "Nama paket aplikasi kosong"
                        } else if (store.isPackageLocked(pkg)) {
                            commandSuccess = false
                            commandMessage = "Aplikasi $pkg sedang dikunci dan tidak dapat diluncurkan"
                        } else {
                            commandSuccess = hardware.launchApp(pkg)
                            commandMessage = if (commandSuccess) {
                                "Aplikasi ${hardware.getAppLabel(pkg)} diluncurkan"
                            } else {
                                "Aplikasi $pkg tidak memiliki aktivitas peluncur yang dapat dibuka"
                            }
                        }
                    }
                    "LOCK_APPS" -> {
                        val arr = msg.optJSONArray("packages") ?: return
                        val requested = List(arr.length()) { i -> arr.getString(i) }
                        val safeList = requested.filterNot { hardware.isSystemCriticalPackage(it) }
                        val criticalSkipped = requested.filter { hardware.isSystemCriticalPackage(it) }

                        if (safeList.isEmpty()) {
                            commandSuccess = false
                            commandMessage = "Aplikasi sistem penting tidak diizinkan untuk dikunci"
                            if (criticalSkipped.isNotEmpty()) {
                                sendLockConfirmation(emptyList(), criticalSkipped, commandMessage)
                            }
                        } else if (!hardware.isAppLockerEnforcementReady()) {
                            val reason = hardware.getAccessibilityStatusReason()
                            commandSuccess = false
                            commandMessage = "Gagal mengunci: $reason"
                            sendLockConfirmation(
                                confirmedPackages = emptyList(),
                                failedPackages = requested,
                                errorReason = reason
                            )
                        } else {
                            store.lockPackages(safeList)
                            hardware.setPackagesSuspendedIfDeviceOwner(safeList, true)
                            NexusAccessibilityService.instance?.enforceCurrentForegroundIfLocked(safeList)
                            sendLockConfirmation(
                                confirmedPackages = safeList,
                                failedPackages = criticalSkipped,
                                errorReason = if (criticalSkipped.isNotEmpty()) "Aplikasi sistem tidak dikunci" else null
                            )
                            commandSuccess = true
                            commandMessage = "${safeList.size} aplikasi terkunci & terkonfirmasi (${hardware.getEnforcementMode()})"
                        }
                    }
                    "UNLOCK_APPS" -> {
                        val arr = msg.optJSONArray("packages") ?: return
                        val list = List(arr.length()) { i -> arr.getString(i) }
                        store.unlockPackages(list)
                        hardware.setPackagesSuspendedIfDeviceOwner(list, false)
                        NexusAccessibilityService.instance?.dismissBarrierOverlay()
                        commandMessage = "${list.size} aplikasi dibuka kuncinya"
                    }
                }

                sendTelemetry()
                if (action != "REQUEST_TELEMETRY") {
                    val label = when (action) {
                        "LOCK_APPS" -> "Kunci Aplikasi"
                        "UNLOCK_APPS" -> "Buka Kunci Aplikasi"
                        "FLASHLIGHT_ON", "FLASHLIGHT_OFF" -> "Kendali Senter"
                        "VOLUME_UP", "VOLUME_DOWN", "VOLUME_MUTE" -> "Kendali Volume"
                        "LOCK_SCREEN" -> "Kunci Layar"
                        "RESTART_DEVICE" -> "Mulai Ulang"
                        "SHUTDOWN_DEVICE" -> "Matikan Daya"
                        "LAUNCH_APP" -> "Buka Aplikasi"
                        else -> "Perintah Pengendali"
                    }
                    postActivityNotification(
                        title = label,
                        message = commandMessage,
                        isAlert = !commandSuccess
                    )
                }
                webSocket?.send(
                    JSONObject()
                        .put("type", "command:result")
                        .put("action", action)
                        .put("success", commandSuccess)
                        .put("message", commandMessage)
                        .put("flashlightOn", hardware.flashlightOn)
                        .put("volumeLevel", hardware.getVolumePercent())
                        .put("isMuted", hardware.isMuted())
                        .put("screenLocked", action == "LOCK_SCREEN" && commandSuccess)
                        .toString()
                )
            }
            "session:revoked", "emergency:disconnect" -> {
                store.clearCredentials()
                stopSelf()
            }
        }
    }

    private fun scheduleReconnect() {
        if (isShuttingDown.get()) return
        scope.launch {
            delay(3000)
            connectSocket()
        }
    }

    private fun startTelemetryLoop() {
        scope.launch {
            var tick = 0
            while (isActive) {
                delay(5_000)
                tick++
                val readyNow = hardware.isAppLockerEnforcementReady()
                val prev = lastEnforcementReady
                if (prev != null && prev != readyNow) {
                    lastEnforcementReady = readyNow
                    sendTelemetry()
                    val activeLocks = store.getLockedPackages().toList()
                    if (!readyNow && activeLocks.isNotEmpty()) {
                        store.setLockedPackages(emptySet())
                        sendLockConfirmation(
                            confirmedPackages = emptyList(),
                            failedPackages = activeLocks,
                            errorReason = "Izin Aksesibilitas dicabut di perangkat target"
                        )
                        postActivityNotification(
                            title = "Peringatan Keamanan: Izin Dicabut",
                            message = "Izin Aksesibilitas nonaktif. ${activeLocks.size} kunci aplikasi dihentikan & dilaporkan Gagal.",
                            isAlert = true
                        )
                    } else if (readyNow) {
                        postActivityNotification(
                            title = "Layanan Pengunci Aktif",
                            message = "Izin Aksesibilitas aktif kembali. Agen siap mengunci aplikasi.",
                            isAlert = false
                        )
                    }
                } else if (tick % 4 == 0) {
                    // Setiap 20 detik kirim pembaruan telemetri penuh
                    sendTelemetry()
                }
            }
        }
    }

    private var nextActivityNotifId = 7100

    private fun postActivityNotification(title: String, message: String, isAlert: Boolean) {
        store.addActivityLog(title, message, isAlert)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val channelId = "nexus_agent_activity_channel"
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Aktivitas & Peringatan NEXUS AGEN",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
        }
        val launchIntent = Intent(this, AgentMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setSmallIcon(if (isAlert) android.R.drawable.stat_sys_warning else android.R.drawable.ic_lock_lock)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val id = nextActivityNotifId
        nextActivityNotifId = if (nextActivityNotifId >= 7119) 7100 else nextActivityNotifId + 1
        nm.notify(id, notif)
    }

    private fun buildNotification(text: String): Notification {
        val channelId = "nexus_remote_agent_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Sesi Kendali NEXUS REMOTE",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("NEXUS REMOTE")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        isShuttingDown.set(true)
        isSocketConnected = false
        if (instance === this) instance = null
        scope.cancel()
        webSocket?.close(1000, "Layanan dihentikan")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 7001

        @Volatile
        private var instance: NexusForegroundService? = null

        @Volatile
        var isSocketConnected: Boolean = false
            private set

        @Volatile
        var lastConnectedAt: Long = 0L
            private set

        @Volatile
        var lastHeartbeatAt: Long = 0L
            private set

        fun flushPendingOfflineState() {
            instance?.flushOfflineEvents()
        }

        fun notifyEnforcementStateChanged() {
            instance?.handleEnforcementStateChange()
        }

        fun sendConfirmationUpdate(unlockedPackages: List<String>) {
            instance?.sendTelemetry()
            if (unlockedPackages.isNotEmpty()) {
                instance?.postActivityNotification(
                    title = "PIN Darurat Digunakan",
                    message = "${unlockedPackages.size} aplikasi dibuka sementara melalui PIN Darurat pemilik.",
                    isAlert = false
                )
                instance?.flushOfflineEvents()
            }
        }
    }
}
