package com.nexusremote.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.nexusremote.agent.BuildConfig
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.security.AgentSecureStore
import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class NexusForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var store: AgentSecureStore
    private lateinit var hardware: HardwareController
    private var webSocket: WebSocket? = null

    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        store = AgentSecureStore(applicationContext)
        hardware = HardwareController(applicationContext)
        startForeground(NOTIFICATION_ID, buildNotification("NEXUS AGENT Aktif · Menghubungkan..."))
        connectSocket()
        startTelemetryLoop()
    }

    private fun connectSocket() {
        val deviceId = store.deviceId ?: return
        val token = store.agentToken ?: return
        val wsBase = BuildConfig.NEXUS_BASE_URL
            .replace("https://", "wss://")
            .replace("http://", "ws://")
            .trimEnd('/')

        val req = Request.Builder()
            .url("$wsBase/ws?role=agent&deviceId=$deviceId&token=$token")
            .build()

        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                updateNotification("NEXUS AGENT Aktif · Sesi Kendali Jarak Jauh Terhubung")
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
                if (code == 4003 || code == 4009) {
                    store.clearCredentials()
                    stopSelf()
                } else {
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                updateNotification("NEXUS AGENT · Menghubungkan Ulang")
                scheduleReconnect()
            }
        })
    }

    private fun handleServerMessage(msg: JSONObject) {
        when (msg.optString("type")) {
            "agent:sync" -> {
                val arr = msg.optJSONArray("lockedPackages") ?: return
                val locked = buildSet {
                    for (i in 0 until arr.length()) add(arr.getString(i))
                }
                store.setLockedPackages(locked)
            }
            "command:dispatch" -> {
                val action = msg.optString("action")
                when (action) {
                    "FLASHLIGHT_ON" -> hardware.setFlashlight(true)
                    "FLASHLIGHT_OFF" -> hardware.setFlashlight(false)
                    "VOLUME_UP" -> hardware.volumeUp()
                    "VOLUME_DOWN" -> hardware.volumeDown()
                    "VOLUME_MUTE" -> hardware.toggleMute()
                    "LOCK_SCREEN" -> hardware.lockScreen()
                    "RESTART_DEVICE" -> hardware.rebootIfDeviceOwner()
                    "LAUNCH_APP" -> {
                        val pkg = msg.optString("packageName")
                        if (pkg.isNotBlank() && !store.getLockedPackages().contains(pkg)) {
                            hardware.launchApp(pkg)
                        }
                    }
                    "LOCK_APPS" -> {
                        val arr = msg.optJSONArray("packages") ?: return
                        val list = List(arr.length()) { i -> arr.getString(i) }
                        store.lockPackages(list)
                    }
                    "UNLOCK_APPS" -> {
                        val arr = msg.optJSONArray("packages") ?: return
                        val list = List(arr.length()) { i -> arr.getString(i) }
                        store.unlockPackages(list)
                    }
                }
                webSocket?.send(hardware.buildTelemetryJson().toString())
            }
            "session:revoked", "emergency:disconnect" -> {
                store.clearCredentials()
                stopSelf()
            }
        }
    }

    private fun scheduleReconnect() {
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
        scope.cancel()
        webSocket?.close(1000, "Layanan dihentikan")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIFICATION_ID = 7001
    }
}
