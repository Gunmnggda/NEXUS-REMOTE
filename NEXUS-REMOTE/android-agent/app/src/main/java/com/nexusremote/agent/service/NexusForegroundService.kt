package com.nexusremote.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.nexusremote.agent.BuildConfig
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import kotlinx.coroutines.*
import okhttp3.*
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

    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = AgentSecureStore(applicationContext)
        hardware = HardwareController(applicationContext)

        val notification = buildNotification("NEXUS AGENT Aktif · Menghubungkan...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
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
                updateNotification("NEXUS AGENT Aktif · Sesi Kendali Jarak Jauh Terhubung")

                // Flush any Emergency PIN unlocks that happened while offline before server sync
                flushOfflineEvents(webSocket)

                val appsPayload = JSONObject()
                    .put("type", "apps:sync")
                    .put("apps", hardware.getInstalledAppsJson())
                webSocket.send(appsPayload.toString())
                webSocket.send(hardware.buildTelemetryJson().toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { JSONObject(text) }.onSuccess { msg ->
                    handleServerMessage(msg)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isConnecting.set(false)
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
                this@NexusForegroundService.webSocket = null
                updateNotification("NEXUS AGENT · Menghubungkan Ulang")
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
                    store.setLockedPackages(locked)
                    hardware.setPackagesSuspendedIfDeviceOwner(locked.toList(), true)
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
                store.setLockedPackages(locked)
                hardware.setPackagesSuspendedIfDeviceOwner(locked.toList(), true)
            }
            "emergency_pin:sync" -> {
                store.saveSyncedEmergencyPinHash(
                    msg.optString("pbkdf2Salt"),
                    msg.optString("pbkdf2Hash")
                )
            }
            "command:dispatch" -> {
                val action = msg.optString("action")
                var commandSuccess = true
                var commandMessage = "Perintah $action dijalankan"

                when (action) {
                    "FLASHLIGHT_ON" -> commandSuccess = hardware.setFlashlight(true)
                    "FLASHLIGHT_OFF" -> commandSuccess = hardware.setFlashlight(false)
                    "VOLUME_UP" -> hardware.volumeUp()
                    "VOLUME_DOWN" -> hardware.volumeDown()
                    "VOLUME_MUTE" -> hardware.toggleMute()
                    "LOCK_SCREEN" -> commandSuccess = hardware.lockScreen()
                    "RESTART_DEVICE" -> commandSuccess = hardware.rebootIfDeviceOwner()
                    "LAUNCH_APP" -> {
                        val pkg = msg.optString("packageName")
                        if (pkg.isBlank()) {
                            commandSuccess = false
                            commandMessage = "Package aplikasi kosong"
                        } else if (store.getLockedPackages().contains(pkg)) {
                            commandSuccess = false
                            commandMessage = "Aplikasi $pkg sedang dikunci"
                        } else {
                            commandSuccess = hardware.launchApp(pkg)
                        }
                    }
                    "LOCK_APPS" -> {
                        val arr = msg.optJSONArray("packages") ?: return
                        val safeList = List(arr.length()) { i -> arr.getString(i) }
                            .filterNot { hardware.isSystemCriticalPackage(it) }
                        store.lockPackages(safeList)
                        hardware.setPackagesSuspendedIfDeviceOwner(safeList, true)
                        NexusAccessibilityService.instance?.enforceCurrentForegroundIfLocked(safeList)
                        commandMessage = "${safeList.size} aplikasi dikunci"
                    }
                    "UNLOCK_APPS" -> {
                        val arr = msg.optJSONArray("packages") ?: return
                        val list = List(arr.length()) { i -> arr.getString(i) }
                        store.unlockPackages(list)
                        hardware.setPackagesSuspendedIfDeviceOwner(list, false)
                        commandMessage = "${list.size} aplikasi dibuka kuncinya"
                    }
                }
                webSocket?.send(hardware.buildTelemetryJson().toString())
                webSocket?.send(
                    JSONObject()
                        .put("type", "command:result")
                        .put("action", action)
                        .put("success", commandSuccess)
                        .put("message", commandMessage)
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
            while (isActive) {
                delay(20_000)
                webSocket?.send(hardware.buildTelemetryJson().toString())
            }
        }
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

        fun flushPendingOfflineState() {
            instance?.flushOfflineEvents()
        }
    }
}
