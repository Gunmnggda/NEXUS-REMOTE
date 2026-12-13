package com.nexusremote.agent.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.nexusremote.agent.AgentMainActivity
import com.nexusremote.agent.live.AgentLiveState
import com.nexusremote.agent.live.AgentWebRtcManager
import com.nexusremote.agent.security.AgentSecureStore
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

class NexusScreenShareService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionStopped = AtomicBoolean(false)
    @Volatile
    private var webRtcManager: AgentWebRtcManager? = null
    @Volatile
    private var activeSessionId: String? = null
    private lateinit var store: AgentSecureStore

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = AgentSecureStore(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SHARE -> {
                stopSharingAndNotifyServer("Pemilik perangkat menghentikan berbagi layar")
                return START_NOT_STICKY
            }
            ACTION_REVOKE_CONTROL -> {
                val sid = activeSessionId
                if (!sid.isNullOrBlank()) {
                    AgentLiveState.revokeControl("Kendali jarak jauh dicabut oleh pemilik perangkat")
                    NexusForegroundService.sendLiveSignal(
                        JSONObject()
                            .put("type", "live:revoke_control")
                            .put("sessionId", sid)
                            .put("reason", "Pemilik perangkat mencabut izin kendali jarak jauh")
                    )
                    store.addActivityLog(
                        title = "Kendali Jarak Jauh Dicabut",
                        details = "Pemilik mencabut kendali; sesi tetap dalam mode hanya-lihat.",
                        isAlert = false
                    )
                    refreshNotification()
                }
                return START_NOT_STICKY
            }
            ACTION_START_SHARE -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val dataIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_MEDIA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_MEDIA_PROJECTION_DATA)
                }
                val iceServersJson = intent.getStringExtra(EXTRA_ICE_SERVERS_JSON) ?: "[]"
                val controlApproved = intent.getBooleanExtra(EXTRA_CONTROL_APPROVED, false)

                if (sessionId.isBlank() || resultCode != Activity.RESULT_OK || dataIntent == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                val notif = buildScreenShareNotification(controlApproved)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                } else {
                    startForeground(NOTIFICATION_ID, notif)
                }

                sessionStopped.set(false)
                webRtcManager?.dispose()
                activeSessionId = sessionId
                val manager = AgentWebRtcManager(
                    context = applicationContext,
                    sessionId = sessionId,
                    iceServersJson = iceServersJson,
                    mediaProjectionData = dataIntent,
                    onSignalSend = { json -> NexusForegroundService.sendLiveSignal(json) },
                    onSessionStopped = { reason -> stopSharingAndNotifyServer(reason) }
                )
                webRtcManager = manager
                manager.start()
                drainPendingMessages()
                store.addActivityLog(
                    title = "Live Screen Aktif",
                    details = if (controlApproved) {
                        "Berbagi layar & kendali jarak jauh aktif atas persetujuan pemilik."
                    } else {
                        "Berbagi layar hanya-lihat aktif atas persetujuan pemilik."
                    },
                    isAlert = false
                )
            }
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        webRtcManager?.onConfigurationOrScreenChanged()
    }

    private fun drainPendingMessages() {
        while (true) {
            val queued = pendingMessages.poll() ?: break
            handleServerMessage(queued)
        }
    }

    fun handleServerMessage(msg: JSONObject) {
        val msgSessionId = msg.optString("sessionId")
        if (msgSessionId.isNotBlank() && activeSessionId != null && msgSessionId != activeSessionId) return
        when (msg.optString("type")) {
            "live:answer" -> webRtcManager?.applyRemoteAnswer(msg.optString("sdp"))
            "live:ice" -> webRtcManager?.addRemoteIceCandidate(
                candidate = msg.optString("candidate"),
                sdpMid = msg.optString("sdpMid"),
                sdpMLineIndex = msg.optInt("sdpMLineIndex", 0)
            )
            "live:quality_hint" -> webRtcManager?.applyQualityHint(msg)
            "live:relay_mode" -> webRtcManager?.setRelayModeEnabled(msg.optBoolean("enabled", true))
            "live:control" -> webRtcManager?.handleControlCommand(msg, replyViaDataChannel = false)
            "live:stopped" -> {
                cleanupOnly(msg.optString("reason", "Sesi Live Screen dihentikan"))
            }
        }
    }

    fun stopSharingAndNotifyServer(reason: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stopSharingAndNotifyServer(reason) }
            return
        }
        if (!sessionStopped.compareAndSet(false, true)) return
        val sid = activeSessionId
        if (!sid.isNullOrBlank()) {
            NexusForegroundService.sendLiveSignal(
                JSONObject()
                    .put("type", "live:stop")
                    .put("sessionId", sid)
                    .put("reason", reason)
            )
            store.addActivityLog(
                title = "Live Screen Dihentikan",
                details = reason,
                isAlert = false
            )
        }
        performCleanup(reason)
    }

    private fun cleanupOnly(reason: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { cleanupOnly(reason) }
            return
        }
        if (!sessionStopped.compareAndSet(false, true)) return
        performCleanup(reason)
    }

    private fun performCleanup(reason: String) {
        pendingMessages.clear()
        activeSessionId = null
        webRtcManager?.dispose()
        webRtcManager = null
        AgentLiveState.reset(reason)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun refreshNotification() {
        val controlApproved = AgentLiveState.snapshot.value.controlApproved
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildScreenShareNotification(controlApproved))
    }

    private fun buildScreenShareNotification(controlActive: Boolean): Notification {
        val channelId = "nexus_live_screen_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                "Berbagi Layar Live Screen NEXUS",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, AgentMainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, NexusScreenShareService::class.java).setAction(ACTION_STOP_SHARE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Berbagi Layar Aktif — NEXUS")
            .setContentText(
                if (controlActive) "Live Screen + Remote Control aktif. Ketuk untuk berhenti kapan saja."
                else "Live Screen hanya-lihat aktif. Ketuk Hentikan untuk menutup."
            )
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "Hentikan", stopIntent)

        if (controlActive) {
            val revokeIntent = PendingIntent.getService(
                this,
                12,
                Intent(this, NexusScreenShareService::class.java).setAction(ACTION_REVOKE_CONTROL),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_lock_lock, "Cabut Kendali", revokeIntent)
        }
        return builder.build()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        pendingMessages.clear()
        webRtcManager?.dispose()
        webRtcManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_SHARE = "com.nexusremote.agent.action.START_SCREEN_SHARE"
        const val ACTION_STOP_SHARE = "com.nexusremote.agent.action.STOP_SCREEN_SHARE"
        const val ACTION_REVOKE_CONTROL = "com.nexusremote.agent.action.REVOKE_REMOTE_CONTROL"

        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_MEDIA_PROJECTION_DATA = "extra_media_projection_data"
        const val EXTRA_ICE_SERVERS_JSON = "extra_ice_servers_json"
        const val EXTRA_CONTROL_APPROVED = "extra_control_approved"

        private const val NOTIFICATION_ID = 7042
        private val pendingMessages = ConcurrentLinkedQueue<JSONObject>()

        @Volatile
        var instance: NexusScreenShareService? = null
            private set

        fun enqueueOrHandleServerMessage(msg: JSONObject) {
            val current = instance
            if (current != null && current.webRtcManager != null) {
                current.handleServerMessage(msg)
            } else {
                if (pendingMessages.size > 64) {
                    pendingMessages.poll()
                }
                pendingMessages.offer(msg)
            }
        }

        fun startWithProjection(
            context: Context,
            sessionId: String,
            resultCode: Int,
            data: Intent,
            iceServersJson: String,
            controlApproved: Boolean
        ) {
            pendingMessages.clear()
            val intent = Intent(context, NexusScreenShareService::class.java).apply {
                action = ACTION_START_SHARE
                putExtra(EXTRA_SESSION_ID, sessionId)
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_MEDIA_PROJECTION_DATA, data)
                putExtra(EXTRA_ICE_SERVERS_JSON, iceServersJson)
                putExtra(EXTRA_CONTROL_APPROVED, controlApproved)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopActiveShare(context: Context, reason: String = "Dihentikan") {
            val current = instance
            if (current != null) {
                current.stopSharingAndNotifyServer(reason)
            } else {
                pendingMessages.clear()
                AgentLiveState.reset(reason)
                context.stopService(Intent(context, NexusScreenShareService::class.java))
            }
        }

        fun revokeRemoteControl(context: Context) {
            val intent = Intent(context, NexusScreenShareService::class.java).setAction(ACTION_REVOKE_CONTROL)
            runCatching { context.startService(intent) }
        }
    }
}
