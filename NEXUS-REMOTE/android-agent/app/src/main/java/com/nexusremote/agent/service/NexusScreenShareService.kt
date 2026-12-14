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
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.nexusremote.agent.AgentMainActivity
import com.nexusremote.agent.live.AgentLiveState
import com.nexusremote.agent.live.AgentWebRtcManager
import com.nexusremote.agent.live.LiveProjectionVault
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.ui.LiveScreenConsentActivity
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

class NexusScreenShareService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionStopped = AtomicBoolean(false)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var webRtcManager: AgentWebRtcManager? = null

    @Volatile
    private var activeSessionId: String? = null

    @Volatile
    private var isStandbyMode = false

    private lateinit var store: AgentSecureStore

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = AgentSecureStore(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REVOKE_ALWAYS_ALLOW -> {
                store.liveScreenAlwaysAllowed = false
                store.liveControlAlwaysAllowed = false
                LiveProjectionVault.setStandbyRevokedListener(null)
                stopSharingAndNotifyServer("Izin Live Screen otomatis dicabut oleh pemilik perangkat", forceRevokeVault = true)
                return START_NOT_STICKY
            }
            ACTION_STOP_SHARE -> {
                stopSharingAndNotifyServer("Pemilik perangkat menghentikan berbagi layar", forceRevokeVault = false)
                return if (isStandbyMode) START_STICKY else START_NOT_STICKY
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
                return if (activeSessionId != null || isStandbyMode) START_STICKY else START_NOT_STICKY
            }
            ACTION_PREWARM_VAULT -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val dataIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_MEDIA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_MEDIA_PROJECTION_DATA)
                }
                if (resultCode != Activity.RESULT_OK || dataIntent == null) {
                    val notif = buildScreenShareNotification(controlActive = false, standby = true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    } else {
                        startForeground(NOTIFICATION_ID, notif)
                    }
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                isStandbyMode = true
                val standbyNotif = buildScreenShareNotification(controlActive = false, standby = true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, standbyNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                } else {
                    startForeground(NOTIFICATION_ID, standbyNotif)
                }
                LiveProjectionVault.saveGrant(resultCode, dataIntent)
                LiveProjectionVault.setStandbyRevokedListener {
                    mainHandler.post {
                        isStandbyMode = false
                        stopForegroundAndSelf()
                    }
                }
                val acquired = LiveProjectionVault.acquireProjection(
                    context = applicationContext,
                    resultCode = resultCode,
                    data = dataIntent,
                    onRevoked = {
                        mainHandler.post {
                            if (activeSessionId != null) {
                                stopSharingAndNotifyServer("Izin Live Screen dicabut oleh sistem", forceRevokeVault = true)
                            } else {
                                isStandbyMode = false
                                stopForegroundAndSelf()
                            }
                        }
                    }
                )
                if (acquired == null) {
                    isStandbyMode = false
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                return START_STICKY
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
                    val notif = buildScreenShareNotification(controlActive = false, standby = true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    } else {
                        startForeground(NOTIFICATION_ID, notif)
                    }
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }

                startStreamInternal(
                    sessionId = sessionId,
                    resultCode = resultCode,
                    dataIntent = dataIntent,
                    iceServersJson = iceServersJson,
                    controlApproved = controlApproved
                )
                return START_STICKY
            }
            ACTION_START_FROM_VAULT -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
                val iceServersJson = intent.getStringExtra(EXTRA_ICE_SERVERS_JSON) ?: "[]"
                val controlApproved = intent.getBooleanExtra(EXTRA_CONTROL_APPROVED, false)
                if (sessionId.isBlank() || !LiveProjectionVault.hasReusableGrant(applicationContext)) {
                    val notif = buildScreenShareNotification(controlActive = false, standby = true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    } else {
                        startForeground(NOTIFICATION_ID, notif)
                    }
                    val requesterName = AgentLiveState.snapshot.value.requesterName ?: "Pengendali"
                    val fallbackIntent = LiveScreenConsentActivity.createIntent(
                        context = applicationContext,
                        sessionId = sessionId,
                        requesterName = requesterName,
                        requestedControl = controlApproved,
                        iceServersJson = iceServersJson,
                        autoFastTrack = store.liveScreenAlwaysAllowed
                    )
                    runCatching { startActivity(fallbackIntent) }
                    if (!isStandbyMode) stopForegroundAndSelf()
                    return START_NOT_STICKY
                }

                startStreamInternal(
                    sessionId = sessionId,
                    resultCode = Activity.RESULT_CANCELED,
                    dataIntent = null,
                    iceServersJson = iceServersJson,
                    controlApproved = controlApproved
                )
                return START_STICKY
            }
        }
        return if (activeSessionId != null || isStandbyMode) START_STICKY else START_NOT_STICKY
    }

    private fun startStreamInternal(
        sessionId: String,
        resultCode: Int,
        dataIntent: Intent?,
        iceServersJson: String,
        controlApproved: Boolean
    ) {
        isStandbyMode = false
        LiveProjectionVault.setStandbyRevokedListener(null)

        val notif = buildScreenShareNotification(controlApproved, standby = false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        acquireStreamLocks()
        sessionStopped.set(false)
        webRtcManager?.dispose(preserveProjectionForHandoff = true)
        activeSessionId = sessionId

        val manager = AgentWebRtcManager(
            context = applicationContext,
            sessionId = sessionId,
            iceServersJson = iceServersJson,
            projectionResultCode = resultCode,
            mediaProjectionData = dataIntent,
            keepProjectionStandby = store.liveScreenAlwaysAllowed,
            onSignalSend = { json -> NexusForegroundService.sendLiveSignal(json) },
            onSessionStopped = { reason -> stopSharingAndNotifyServer(reason, forceRevokeVault = false) }
        )
        webRtcManager = manager
        manager.start()
        drainPendingMessages()
        store.addActivityLog(
            title = "Live Screen Aktif",
            details = if (controlApproved) {
                "Berbagi layar & kendali jarak jauh aktif tanpa batas waktu."
            } else {
                "Berbagi layar hanya-lihat aktif tanpa batas waktu."
            },
            isAlert = false
        )
    }

    private fun acquireStreamLocks() {
        runCatching {
            if (wakeLock?.isHeld != true) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nexus:live_screen_wakelock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        runCatching {
            if (wifiLock?.isHeld != true) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "nexus:live_screen_wifilock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseStreamLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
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
            "live:renegotiate" -> {
                val updatedIce = msg.optJSONArray("iceServers")?.toString()
                val mgr = webRtcManager
                if (mgr != null) {
                    mgr.renegotiateForController(updatedIce)
                } else if (msgSessionId.isNotBlank() && LiveProjectionVault.hasReusableGrant(applicationContext)) {
                    val snap = AgentLiveState.snapshot.value
                    startStreamInternal(
                        sessionId = msgSessionId,
                        resultCode = Activity.RESULT_CANCELED,
                        dataIntent = null,
                        iceServersJson = updatedIce ?: snap.iceServersJson,
                        controlApproved = snap.controlApproved
                    )
                }
            }
            "live:control" -> webRtcManager?.handleControlCommand(msg, replyViaDataChannel = false)
            "live:stopped" -> {
                cleanupOnly(msg.optString("reason", "Sesi Live Screen dihentikan"))
            }
        }
    }

    fun stopSharingAndNotifyServer(reason: String, forceRevokeVault: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stopSharingAndNotifyServer(reason, forceRevokeVault) }
            return
        }
        if (!sessionStopped.compareAndSet(false, true) && !forceRevokeVault && !isStandbyMode) return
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
        performCleanup(reason, forceRevokeVault)
    }

    private fun cleanupOnly(reason: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { cleanupOnly(reason) }
            return
        }
        if (!sessionStopped.compareAndSet(false, true)) return
        performCleanup(reason, forceRevokeVault = false)
    }

    private fun performCleanup(reason: String, forceRevokeVault: Boolean) {
        pendingMessages.clear()
        activeSessionId = null
        releaseStreamLocks()

        webRtcManager?.dispose()
        webRtcManager = null

        if (forceRevokeVault || !store.liveScreenAlwaysAllowed) {
            LiveProjectionVault.revokeAll()
        }

        AgentLiveState.reset(reason)

        val shouldKeepStandbyService = !forceRevokeVault &&
            store.liveScreenAlwaysAllowed &&
            LiveProjectionVault.hasActiveProjection()

        if (shouldKeepStandbyService) {
            isStandbyMode = true
            LiveProjectionVault.setStandbyRevokedListener {
                mainHandler.post {
                    isStandbyMode = false
                    stopForegroundAndSelf()
                }
            }
            val standbyNotif = buildScreenShareNotification(controlActive = false, standby = true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, standbyNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(NOTIFICATION_ID, standbyNotif)
            }
        } else {
            isStandbyMode = false
            LiveProjectionVault.setStandbyRevokedListener(null)
            stopForegroundAndSelf()
        }
    }

    private fun stopForegroundAndSelf() {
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
        nm.notify(NOTIFICATION_ID, buildScreenShareNotification(controlApproved, standby = isStandbyMode))
    }

    private fun buildScreenShareNotification(controlActive: Boolean, standby: Boolean): Notification {
        val channelId = if (standby) "nexus_live_standby_channel" else "nexus_live_screen_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channelName = if (standby) "Layanan Siaga NEXUS" else "Layanan Layar NEXUS"
            val ch = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setSound(null, null)
                enableLights(false)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, AgentMainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("NEXUS")
            .setContentText(
                when {
                    standby -> "Siaga latar belakang"
                    controlActive -> "Sesi aktif"
                    else -> "Layanan aktif"
                }
            )
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setSilent(true)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        releaseStreamLocks()
        pendingMessages.clear()
        webRtcManager?.dispose()
        webRtcManager = null
        LiveProjectionVault.setStandbyRevokedListener(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_SHARE = "com.nexusremote.agent.action.START_SCREEN_SHARE"
        const val ACTION_START_FROM_VAULT = "com.nexusremote.agent.action.START_SCREEN_SHARE_VAULT"
        const val ACTION_PREWARM_VAULT = "com.nexusremote.agent.action.PREWARM_SCREEN_VAULT"
        const val ACTION_STOP_SHARE = "com.nexusremote.agent.action.STOP_SCREEN_SHARE"
        const val ACTION_REVOKE_CONTROL = "com.nexusremote.agent.action.REVOKE_REMOTE_CONTROL"
        const val ACTION_REVOKE_ALWAYS_ALLOW = "com.nexusremote.agent.action.REVOKE_ALWAYS_ALLOW"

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

        fun prewarmStandby(
            context: Context,
            resultCode: Int,
            data: Intent
        ) {
            if (resultCode != Activity.RESULT_OK) return
            LiveProjectionVault.saveGrant(resultCode, data)
            val intent = Intent(context, NexusScreenShareService::class.java).apply {
                action = ACTION_PREWARM_VAULT
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_MEDIA_PROJECTION_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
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

        fun startFromVault(
            context: Context,
            sessionId: String,
            iceServersJson: String,
            controlApproved: Boolean
        ) {
            pendingMessages.clear()
            val intent = Intent(context, NexusScreenShareService::class.java).apply {
                action = ACTION_START_FROM_VAULT
                putExtra(EXTRA_SESSION_ID, sessionId)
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
                current.stopSharingAndNotifyServer(reason, forceRevokeVault = false)
            } else {
                pendingMessages.clear()
                AgentLiveState.reset(reason)
                context.stopService(Intent(context, NexusScreenShareService::class.java))
            }
        }

        fun revokeSavedPermission(context: Context) {
            val store = AgentSecureStore(context.applicationContext)
            store.liveScreenAlwaysAllowed = false
            store.liveControlAlwaysAllowed = false
            val current = instance
            if (current != null) {
                current.stopSharingAndNotifyServer("Izin Live Screen otomatis dicabut oleh pemilik", forceRevokeVault = true)
            } else {
                LiveProjectionVault.revokeAll()
                AgentLiveState.reset("Izin Live Screen otomatis dicabut")
            }
        }

        fun revokeRemoteControl(context: Context) {
            val intent = Intent(context, NexusScreenShareService::class.java).setAction(ACTION_REVOKE_CONTROL)
            runCatching { context.startService(intent) }
        }
    }
}
