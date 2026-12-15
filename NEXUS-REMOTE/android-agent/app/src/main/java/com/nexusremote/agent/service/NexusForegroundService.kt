package com.nexusremote.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nexusremote.agent.BuildConfig
import com.nexusremote.agent.hardware.HardwareController
import com.nexusremote.agent.live.AgentLiveState
import com.nexusremote.agent.live.LiveProjectionVault
import com.nexusremote.agent.location.AgentLocationSnapshot
import com.nexusremote.agent.location.AgentLocationTracker
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.ui.LiveScreenConsentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
    private lateinit var locationTracker: AgentLocationTracker
    private var wakeLock: PowerManager.WakeLock? = null
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var webSocket: WebSocket? = null
    private val isConnecting = AtomicBoolean(false)
    private val isShuttingDown = AtomicBoolean(false)

    @Volatile
    private var reconnectAttempt = 0

    @Volatile
    private var lastEnforcementReady: Boolean? = null

    @Volatile
    private var lastLocationSentMs = 0L

    @Volatile
    private var connectingStartedAtMs = 0L

    @Volatile
    private var lastSocketActivityAtMs = 0L

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .pingInterval(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = AgentSecureStore(applicationContext)
        hardware = HardwareController(applicationContext)
        locationTracker = AgentLocationTracker(applicationContext, store)
        lastEnforcementReady = hardware.isAppLockerEnforcementReady()

        startSilentForegroundWithCurrentTypes()

        acquireBackgroundWakeLock()
        registerNetworkWatcher()
        startLocationWatcherIfPermitted()
        NexusKeepAliveReceiver.scheduleNextCheck(applicationContext, delayMs = 15_000L)
        NexusReconnectJobService.schedulePeriodicAndNetworkRecovery(applicationContext)

        // Pulihkan pembatasan Device Owner jika Agen dimulai ulang
        val persistedLocks = store.getLockedPackages()
        if (persistedLocks.isNotEmpty() && hardware.isDeviceOwner()) {
            hardware.setPackagesSuspendedIfDeviceOwner(persistedLocks.toList(), true)
        }

        connectSocket()
        startTelemetryLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RECONNECT_NOW) {
            reconnectAttempt = 0
            if (!isSocketConnected) {
                webSocket?.cancel()
                webSocket = null
                isConnecting.set(false)
            }
        } else if (intent?.action == ACTION_REFRESH_PERMISSIONS) {
            startSilentForegroundWithCurrentTypes()
            startLocationWatcherIfPermitted()
            sendTelemetry()
        }
        NexusKeepAliveReceiver.scheduleNextCheck(applicationContext, delayMs = if (isSocketConnected) 25_000L else 15_000L)
        NexusReconnectJobService.schedulePeriodicAndNetworkRecovery(applicationContext)
        connectSocket()
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (!store.deviceId.isNullOrBlank() && !store.agentToken.isNullOrBlank()) {
            NexusKeepAliveReceiver.scheduleNextCheck(applicationContext, delayMs = 2_500L)
            NexusReconnectJobService.scheduleImmediateNetworkJob(applicationContext, delayMs = 2_000L)
        }
        stopSelf()
    }

    private fun startSilentForegroundWithCurrentTypes() {
        val notification = buildSilentForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val includeLocation = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                locationTracker.hasBackgroundLocationPermission()
            val primaryFlags = if (includeLocation) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
            val started = runCatching {
                startForeground(NOTIFICATION_ID, notification, primaryFlags)
                true
            }.getOrDefault(false)
            if (!started) {
                runCatching {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                }.onFailure {
                    runCatching { startForeground(NOTIFICATION_ID, notification) }
                }
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startLocationWatcherIfPermitted() {
        if (!locationTracker.hasLocationPermission()) return
        locationTracker.startTracking { snapshot ->
            handleLocationSnapshot(snapshot, forceEmit = snapshot.latitude != null)
        }
        if (locationTracker.getSnapshot().latitude == null && locationTracker.isGpsProviderEnabled()) {
            locationTracker.requestSingleRefresh { snap ->
                if (snap.latitude != null) {
                    handleLocationSnapshot(snap, forceEmit = true)
                    sendTelemetry()
                }
            }
        }
    }

    private fun handleLocationSnapshot(snapshot: AgentLocationSnapshot, forceEmit: Boolean) {
        val events = locationTracker.evaluateGeofences(snapshot)
        events.forEach { ev ->
            recordActivityLog(
                title = if (ev.eventType == "ENTER") "Masuk Zona ${ev.fenceName}" else "Keluar Zona ${ev.fenceName}",
                message = "Jarak dari pusat zona ${ev.distanceMeters} m",
                isAlert = true
            )
            webSocket?.send(
                JSONObject()
                    .put("type", "geofence:event")
                    .put("fenceId", ev.fenceId)
                    .put("fenceName", ev.fenceName)
                    .put("eventType", ev.eventType)
                    .put("distanceMeters", ev.distanceMeters)
                    .put("latitude", ev.latitude)
                    .put("longitude", ev.longitude)
                    .put("timestamp", ev.timestamp)
                    .toString()
            )
        }

        val now = System.currentTimeMillis()
        if (forceEmit || now - lastLocationSentMs >= 10_000L) {
            lastLocationSentMs = now
            webSocket?.send(
                JSONObject()
                    .put("type", "location:update")
                    .put("gpsEnabled", snapshot.gpsEnabled)
                    .put("hasLocationPermission", snapshot.hasLocationPermission)
                    .put("hasBackgroundLocationPermission", snapshot.hasBackgroundLocationPermission)
                    .put("location", snapshot.toJson() ?: JSONObject.NULL)
                    .toString()
            )
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Pastikan layanan latar segera dijadwalkan ulang bila pengguna menutup task dari Recent Apps
        if (!store.deviceId.isNullOrBlank() && !store.agentToken.isNullOrBlank()) {
            NexusKeepAliveReceiver.scheduleNextCheck(applicationContext, delayMs = 1_500L)
            NexusReconnectJobService.scheduleImmediateNetworkJob(applicationContext, delayMs = 1_500L)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun acquireBackgroundWakeLock() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nexus:agent_keep_alive").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun registerNetworkWatcher() {
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            connectivityManager = cm
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    reconnectAttempt = 0
                    connectSocket()
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        (!isSocketConnected || webSocket == null)
                    ) {
                        reconnectAttempt = 0
                        connectSocket()
                    }
                }
            }
            networkCallback = callback
            cm.registerNetworkCallback(req, callback)
        }
    }

    private fun connectSocket() {
        if (isShuttingDown.get()) return
        val deviceId = store.deviceId ?: return
        val token = store.agentToken ?: return
        val now = System.currentTimeMillis()
        if (isConnecting.get() && now - connectingStartedAtMs > 12_000L) {
            isConnecting.set(false)
            runCatching { webSocket?.cancel() }
            webSocket = null
        }
        if (webSocket != null && isSocketConnected) return
        if (webSocket != null && !isSocketConnected && now - lastSocketActivityAtMs > 12_000L) {
            runCatching { webSocket?.cancel() }
            webSocket = null
        }
        if (webSocket != null) return
        if (!isConnecting.compareAndSet(false, true)) return
        connectingStartedAtMs = now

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
                reconnectAttempt = 0
                isSocketConnected = true
                lastConnectedAt = System.currentTimeMillis()
                lastSocketActivityAtMs = lastConnectedAt

                flushOfflineEvents(webSocket)

                val appsPayload = JSONObject()
                    .put("type", "apps:sync")
                    .put("apps", hardware.getInstalledAppsJson())
                webSocket.send(appsPayload.toString())
                sendTelemetry(webSocket)
                startLocationWatcherIfPermitted()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastSocketActivityAtMs = System.currentTimeMillis()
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
                    NexusKeepAliveReceiver.cancel(applicationContext)
                    NexusReconnectJobService.cancelAll(applicationContext)
                    stopSelf()
                } else {
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isConnecting.set(false)
                isSocketConnected = false
                this@NexusForegroundService.webSocket = null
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
            "agent:reconnect_sync" -> {
                flushOfflineEvents()
                val appsPayload = JSONObject()
                    .put("type", "apps:sync")
                    .put("apps", hardware.getInstalledAppsJson())
                webSocket?.send(appsPayload.toString())
                sendTelemetry()
                startLocationWatcherIfPermitted()
            }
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

                val fencesArr = msg.optJSONArray("geofences")
                if (fencesArr != null) {
                    store.setGeofencesJson(fencesArr.toString())
                    locationTracker.getSnapshot().let { snap ->
                        if (snap.latitude != null && snap.longitude != null) {
                            handleLocationSnapshot(snap, forceEmit = false)
                        }
                    }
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
            "geofence:sync" -> {
                val fencesArr = msg.optJSONArray("geofences") ?: JSONArray()
                store.setGeofencesJson(fencesArr.toString())
                val snap = locationTracker.getSnapshot()
                if (snap.latitude != null && snap.longitude != null) {
                    handleLocationSnapshot(snap, forceEmit = false)
                }
            }
            "emergency_pin:sync" -> {
                store.saveSyncedEmergencyPinHash(
                    msg.optString("pbkdf2Salt"),
                    msg.optString("pbkdf2Hash")
                )
                recordActivityLog(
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
                    "REQUEST_GPS_LOCATION" -> {
                        if (!locationTracker.hasLocationPermission()) {
                            commandSuccess = false
                            commandMessage = "Izin Lokasi belum aktif di perangkat target"
                        } else if (!locationTracker.isGpsProviderEnabled()) {
                            commandSuccess = false
                            commandMessage = "GPS perangkat target dalam keadaan nonaktif"
                        } else {
                            locationTracker.requestSingleRefresh { snap ->
                                handleLocationSnapshot(snap, forceEmit = true)
                                sendTelemetry()
                            }
                            commandSuccess = true
                            commandMessage = "Memperbarui koordinat GPS terbaru..."
                        }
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
                            commandMessage = "${safeList.size} aplikasi terkunci (Mode Force Close Otomatis)"
                        }
                    }
                    "UNLOCK_APPS" -> {
                        val arr = msg.optJSONArray("packages") ?: return
                        val list = List(arr.length()) { i -> arr.getString(i) }
                        store.unlockPackages(list)
                        hardware.setPackagesSuspendedIfDeviceOwner(list, false)
                        commandMessage = "${list.size} aplikasi dibuka kuncinya"
                    }
                    "OPEN_WIFI_SETTINGS",
                    "OPEN_MOBILE_DATA_SETTINGS",
                    "OPEN_HOTSPOT_SETTINGS",
                    "OPEN_BLUETOOTH_SETTINGS",
                    "OPEN_LOCATION_SETTINGS" -> {
                        val (ok, msgText) = hardware.openConnectivitySettings(action)
                        commandSuccess = ok
                        commandMessage = msgText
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
                        "REQUEST_GPS_LOCATION" -> "Segarkan Lokasi GPS"
                        "OPEN_WIFI_SETTINGS" -> "Panel Wi-Fi"
                        "OPEN_MOBILE_DATA_SETTINGS" -> "Panel Data Seluler"
                        "OPEN_HOTSPOT_SETTINGS" -> "Setelan Hotspot"
                        "OPEN_BLUETOOTH_SETTINGS" -> "Setelan Bluetooth"
                        "OPEN_LOCATION_SETTINGS" -> "Setelan Lokasi"
                        else -> "Perintah Pengendali"
                    }
                    recordActivityLog(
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
                NexusScreenShareService.stopActiveShare(applicationContext, "Sesi perangkat dicabut")
                store.clearCredentials()
                NexusKeepAliveReceiver.cancel(applicationContext)
                NexusReconnectJobService.cancelAll(applicationContext)
                stopSelf()
            }
            "live:approval_prompt" -> {
                val sid = msg.optString("sessionId")
                if (sid.isBlank()) return
                val requesterName = msg.optString("requesterName", "Pengendali")
                val requestedControl = msg.optBoolean("requestedRemoteControl", false)
                val expiresAt = msg.optLong("expiresAt", 0L)
                val serverTimeMs = msg.optLong("serverTimeMs", 0L)
                val offsetMs = if (serverTimeMs > 0L) serverTimeMs - System.currentTimeMillis() else 0L
                val iceServersJson = msg.optJSONArray("iceServers")?.toString() ?: "[]"

                if (store.liveScreenAlwaysAllowed) {
                    val effectiveControl = requestedControl &&
                        store.liveControlAlwaysAllowed &&
                        hardware.isAccessibilityServiceReady()
                    if (LiveProjectionVault.hasReusableGrant(applicationContext)) {
                        AgentLiveState.markApproved(
                            sessionId = sid,
                            requesterName = requesterName,
                            screenApproved = true,
                            controlApproved = effectiveControl,
                            controlToken = null,
                            expiresAt = expiresAt,
                            iceServersJson = iceServersJson,
                            serverClockOffsetMs = offsetMs
                        )
                        sendLiveSignal(
                            JSONObject()
                                .put("type", "live:approve")
                                .put("sessionId", sid)
                                .put("screenApproved", true)
                                .put("controlApproved", effectiveControl)
                        )
                        NexusScreenShareService.startFromVault(
                            context = applicationContext,
                            sessionId = sid,
                            iceServersJson = iceServersJson,
                            controlApproved = effectiveControl
                        )
                        recordActivityLog(
                            title = "Live Screen Otomatis Aktif",
                            message = "$requesterName terhubung otomatis memakai izin 1x yang tersimpan.",
                            isAlert = false
                        )
                        return
                    }
                    AgentLiveState.setPendingPrompt(
                        AgentLiveState.PendingPrompt(
                            sessionId = sid,
                            requesterName = requesterName,
                            requestedRemoteControl = requestedControl,
                            expiresAt = expiresAt,
                            iceServersJson = iceServersJson,
                            serverClockOffsetMs = offsetMs
                        )
                    )
                    showLiveScreenApprovalNotificationAndActivity(
                        sessionId = sid,
                        requesterName = requesterName,
                        requestedControl = requestedControl,
                        iceServersJson = iceServersJson,
                        autoFastTrack = true
                    )
                    return
                }

                AgentLiveState.setPendingPrompt(
                    AgentLiveState.PendingPrompt(
                        sessionId = sid,
                        requesterName = requesterName,
                        requestedRemoteControl = requestedControl,
                        expiresAt = expiresAt,
                        iceServersJson = iceServersJson,
                        serverClockOffsetMs = offsetMs
                    )
                )
                recordActivityLog(
                    title = "Permintaan Live Screen",
                    message = "$requesterName meminta izin Live Screen${if (requestedControl) " + Kendali Jarak Jauh" else ""}.",
                    isAlert = false
                )
                showLiveScreenApprovalNotificationAndActivity(
                    sessionId = sid,
                    requesterName = requesterName,
                    requestedControl = requestedControl,
                    iceServersJson = iceServersJson,
                    autoFastTrack = false
                )
            }
            "live:approved" -> {
                val sid = msg.optString("sessionId")
                val screenApproved = msg.optBoolean("screenApproved", false)
                val controlApproved = msg.optBoolean("controlApproved", false)
                val token = msg.optString("controlToken").takeIf { it.isNotBlank() }
                val expiresAt = msg.optLong("expiresAt", 0L)
                val serverTimeMs = msg.optLong("serverTimeMs", 0L)
                val offsetMs = if (serverTimeMs > 0L) serverTimeMs - System.currentTimeMillis() else null
                val currentSnap = AgentLiveState.snapshot.value
                AgentLiveState.markApproved(
                    sessionId = sid,
                    requesterName = currentSnap.pendingPrompt?.requesterName ?: currentSnap.requesterName,
                    screenApproved = screenApproved,
                    controlApproved = controlApproved,
                    controlToken = token,
                    expiresAt = expiresAt,
                    iceServersJson = currentSnap.iceServersJson,
                    serverClockOffsetMs = offsetMs
                )
                cancelLivePromptNotification()
            }
            "live:renegotiate" -> {
                val sid = msg.optString("sessionId")
                val updatedIce = msg.optJSONArray("iceServers")?.toString() ?: AgentLiveState.snapshot.value.iceServersJson
                val svc = NexusScreenShareService.instance
                if (svc != null) {
                    NexusScreenShareService.enqueueOrHandleServerMessage(msg)
                } else if (sid.isNotBlank() &&
                    LiveProjectionVault.hasReusableGrant(applicationContext) &&
                    AgentLiveState.snapshot.value.screenApproved
                ) {
                    NexusScreenShareService.startFromVault(
                        context = applicationContext,
                        sessionId = sid,
                        iceServersJson = updatedIce,
                        controlApproved = AgentLiveState.snapshot.value.controlApproved
                    )
                }
            }
            "live:answer", "live:ice", "live:quality_hint", "live:control", "live:relay_mode" -> {
                NexusScreenShareService.enqueueOrHandleServerMessage(msg)
            }
            "live:stopped" -> {
                val sid = msg.optString("sessionId")
                val reason = msg.optString("reason", "Sesi Live Screen dihentikan")
                AgentLiveState.clearPendingPrompt(sid)
                cancelLivePromptNotification()
                if (NexusScreenShareService.instance != null) {
                    NexusScreenShareService.enqueueOrHandleServerMessage(msg)
                } else {
                    AgentLiveState.reset(reason)
                }
            }
        }
    }

    private fun showLiveScreenApprovalNotificationAndActivity(
        sessionId: String,
        requesterName: String,
        requestedControl: Boolean,
        iceServersJson: String,
        autoFastTrack: Boolean = false
    ) {
        val consentIntent = LiveScreenConsentActivity.createIntent(
            context = applicationContext,
            sessionId = sessionId,
            requesterName = requesterName,
            requestedControl = requestedControl,
            iceServersJson = iceServersJson,
            autoFastTrack = autoFastTrack
        )
        runCatching { startActivity(consentIntent) }
    }

    private fun cancelLivePromptNotification() {
        // Agen berjalan tanpa notifikasi pop-up
    }

    private fun scheduleReconnect() {
        if (isShuttingDown.get()) return
        val attempt = reconnectAttempt.coerceAtMost(3)
        reconnectAttempt = attempt + 1
        val delayMs = (1_500L * (1 shl attempt)).coerceAtMost(8_000L)
        NexusReconnectJobService.scheduleImmediateNetworkJob(applicationContext, delayMs = delayMs)
        scope.launch {
            delay(delayMs)
            connectSocket()
        }
    }

    private fun startTelemetryLoop() {
        scope.launch {
            var tick = 0
            while (isActive) {
                delay(3_000)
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
                        recordActivityLog(
                            title = "Peringatan Keamanan: Izin Dicabut",
                            message = "Izin Aksesibilitas nonaktif. ${activeLocks.size} kunci aplikasi dihentikan & dilaporkan Gagal.",
                            isAlert = true
                        )
                    } else if (readyNow) {
                        recordActivityLog(
                            title = "Layanan Pengunci Aktif",
                            message = "Izin Aksesibilitas aktif kembali. Agen siap menutup otomatis aplikasi terkunci.",
                            isAlert = false
                        )
                    }
                } else if (webSocket == null || !isSocketConnected) {
                    connectSocket()
                    if (tick % 2 == 0) {
                        pollHeartbeatFallback()
                    }
                } else {
                    if (tick % 4 == 0) {
                        pollHeartbeatFallback()
                    }
                    if (tick % 6 == 0) {
                        sendTelemetry()
                        if (locationTracker.hasLocationPermission() &&
                            locationTracker.isGpsProviderEnabled() &&
                            locationTracker.getSnapshot().latitude == null
                        ) {
                            locationTracker.requestSingleRefresh { snap ->
                                if (snap.latitude != null) {
                                    handleLocationSnapshot(snap, forceEmit = true)
                                    sendTelemetry()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun pollHeartbeatFallback() {
        val token = store.agentToken ?: return
        if (store.deviceId.isNullOrBlank()) return
        val baseUrl = (store.serverBaseUrl ?: BuildConfig.NEXUS_BASE_URL).trimEnd('/')
        if (baseUrl.isBlank() || baseUrl.contains("your-nexus-server.example.com", ignoreCase = true)) return

        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/api/agent/heartbeat")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val raw = resp.body?.string().orEmpty().trim()
                if (raw.startsWith("{")) {
                    val json = JSONObject(raw)
                    val reconnectReq = json.optBoolean("reconnectRequested", false)
                    val serverSeesOnline = json.optBoolean("serverSeesOnline", true)
                    if (reconnectReq || !serverSeesOnline || webSocket == null || !isSocketConnected) {
                        reconnectAttempt = 0
                        isSocketConnected = false
                        runCatching { webSocket?.cancel() }
                        webSocket = null
                        isConnecting.set(false)
                        connectSocket()
                    }
                }
            }
        }
    }

    private fun recordActivityLog(title: String, message: String, isAlert: Boolean) {
        store.addActivityLog(title, message, isAlert)
    }

    private fun buildSilentForegroundNotification(): Notification {
        val channelId = "nexus_agent_background_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Layanan Sistem NEXUS",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setSound(null, null)
                enableLights(false)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("NEXUS")
            .setContentText("Layanan aktif")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setSilent(true)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        isShuttingDown.set(true)
        isSocketConnected = false
        if (instance === this) instance = null
        runCatching { locationTracker.stopTracking() }
        runCatching {
            val cb = networkCallback
            if (cb != null) connectivityManager?.unregisterNetworkCallback(cb)
        }
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        scope.cancel()
        webSocket?.close(1000, "Layanan dihentikan")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_RECONNECT_NOW = "com.nexusremote.agent.RECONNECT_NOW"
        const val ACTION_REFRESH_PERMISSIONS = "com.nexusremote.agent.REFRESH_PERMISSIONS"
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

        fun reconnectNow(context: Context? = null) {
            val inst = instance
            if (inst != null) {
                inst.scope.launch {
                    inst.reconnectAttempt = 0
                    if (!isSocketConnected || inst.webSocket == null) {
                        inst.webSocket?.cancel()
                        inst.webSocket = null
                        inst.isConnecting.set(false)
                        inst.connectSocket()
                    } else {
                        inst.pollHeartbeatFallback()
                        inst.sendTelemetry()
                    }
                }
                return
            }
            val ctx = context?.applicationContext ?: return
            NexusReconnectJobService.scheduleImmediateNetworkJob(ctx, delayMs = 1_000L)
            NexusKeepAliveReceiver.scheduleNextCheck(ctx, delayMs = 15_000L)
            runCatching {
                ContextCompat.startForegroundService(
                    ctx,
                    Intent(ctx, NexusForegroundService::class.java).setAction(ACTION_RECONNECT_NOW)
                )
            }
        }

        fun ensureRunningAndReconnect(context: Context) {
            val ctx = context.applicationContext
            val store = AgentSecureStore(ctx)
            if (store.deviceId.isNullOrBlank() || store.agentToken.isNullOrBlank()) return
            reconnectNow(ctx)
        }

        fun probeHeartbeatDirect(context: Context): Boolean {
            val ctx = context.applicationContext
            val store = AgentSecureStore(ctx)
            val token = store.agentToken ?: return false
            if (store.deviceId.isNullOrBlank()) return false
            val baseUrl = (store.serverBaseUrl ?: BuildConfig.NEXUS_BASE_URL).trimEnd('/')
            if (baseUrl.isBlank() || baseUrl.contains("your-nexus-server.example.com", ignoreCase = true)) return false

            return runCatching {
                val probeClient = OkHttpClient.Builder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder()
                    .url("$baseUrl/api/agent/heartbeat")
                    .header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                probeClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val raw = resp.body?.string().orEmpty().trim()
                    if (raw.startsWith("{")) {
                        val json = JSONObject(raw)
                        val reconnectReq = json.optBoolean("reconnectRequested", false)
                        val serverSeesOnline = json.optBoolean("serverSeesOnline", true)
                        if (reconnectReq || !serverSeesOnline) {
                            reconnectNow(ctx)
                        }
                    }
                    true
                }
            }.getOrDefault(false)
        }

        fun flushPendingOfflineState() {
            instance?.flushOfflineEvents()
        }

        fun notifyEnforcementStateChanged() {
            instance?.handleEnforcementStateChange()
        }

        fun refreshPermissions(context: Context) {
            val ctx = context.applicationContext
            if (instance != null) {
                runCatching {
                    ContextCompat.startForegroundService(
                        ctx,
                        Intent(ctx, NexusForegroundService::class.java).setAction(ACTION_REFRESH_PERMISSIONS)
                    )
                }
            }
        }

        fun sendLiveSignal(payload: JSONObject): Boolean {
            val ws = instance?.webSocket ?: return false
            return runCatching { ws.send(payload.toString()) }.getOrDefault(false)
        }

        fun sendConfirmationUpdate(unlockedPackages: List<String>) {
            instance?.sendTelemetry()
            if (unlockedPackages.isNotEmpty()) {
                instance?.recordActivityLog(
                    title = "PIN Darurat Digunakan",
                    message = "${unlockedPackages.size} aplikasi dibuka melalui PIN Darurat pemilik.",
                    isAlert = false
                )
                instance?.flushOfflineEvents()
            }
        }
    }
}
