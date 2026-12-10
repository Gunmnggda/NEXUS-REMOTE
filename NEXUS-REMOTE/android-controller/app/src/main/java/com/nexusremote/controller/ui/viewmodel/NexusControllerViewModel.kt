package com.nexusremote.controller.ui.viewmodel

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.MainActivity
import com.nexusremote.controller.data.model.ActiveSessionInfo
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.CommandFeedback
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.data.remote.NexusRestClient
import com.nexusremote.controller.data.remote.NexusSocketClient
import com.nexusremote.controller.ui.theme.GlassSettingsStore
import com.nexusremote.controller.ui.theme.NexusGlassConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NexusControllerViewModel(app: Application) : AndroidViewModel(app) {
    private val restClient = NexusRestClient(BuildConfig.NEXUS_BASE_URL)
    private val wsUrl = BuildConfig.NEXUS_BASE_URL
        .replace("https://", "wss://")
        .replace("http://", "ws://")
    private val socketClient = NexusSocketClient(wsUrl, viewModelScope)
    private val glassStore = GlassSettingsStore(app)

    private val _glassConfig = MutableStateFlow(glassStore.load())
    val glassConfig: StateFlow<NexusGlassConfig> = _glassConfig

    private val _needsSetup = MutableStateFlow(false)
    val needsSetup: StateFlow<Boolean> = _needsSetup

    private val _token = MutableStateFlow<String?>(null)
    val token: StateFlow<String?> = _token

    private val _devices = MutableStateFlow<List<DeviceTelemetry>>(emptyList())
    val devices: StateFlow<List<DeviceTelemetry>> = _devices

    private val _selectedDeviceId = MutableStateFlow<String?>(null)
    val selectedDeviceId: StateFlow<String?> = _selectedDeviceId

    private val _activePairing = MutableStateFlow<PairingSession?>(null)
    val activePairing: StateFlow<PairingSession?> = _activePairing

    private val _pendingPairings = MutableStateFlow<List<PairingSession>>(emptyList())
    val pendingPairings: StateFlow<List<PairingSession>> = _pendingPairings

    private val _sessions = MutableStateFlow<List<ActiveSessionInfo>>(emptyList())
    val sessions: StateFlow<List<ActiveSessionInfo>> = _sessions

    private val _auditLogs = MutableStateFlow<List<AuditLogEntry>>(emptyList())
    val auditLogs: StateFlow<List<AuditLogEntry>> = _auditLogs

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    private val _lastCommandFeedback = MutableStateFlow<CommandFeedback?>(null)
    val lastCommandFeedback: StateFlow<CommandFeedback?> = _lastCommandFeedback

    private val _telemetryRefreshing = MutableStateFlow(false)
    val telemetryRefreshing: StateFlow<Boolean> = _telemetryRefreshing

    private val _unreadNotificationCount = MutableStateFlow(0)
    val unreadNotificationCount: StateFlow<Int> = _unreadNotificationCount

    private var nextNotificationId = 8200

    val wsConnected: StateFlow<Boolean> = socketClient.connected

    init {
        checkAuthStatus()
        viewModelScope.launch {
            socketClient.events.collect { msg ->
                when (msg.optString("type")) {
                    "init" -> {
                        val arr = msg.optJSONArray("devices") ?: return@collect
                        val parsed = restClient.parseDevices(arr)
                        _devices.value = parsed
                        if (_selectedDeviceId.value == null) {
                            _selectedDeviceId.value = parsed.firstOrNull()?.id
                        }
                    }
                    "device:paired", "device:updated" -> {
                        val devJson = msg.optJSONObject("device") ?: return@collect
                        val updated = restClient.parseDevice(devJson)
                        val current = _devices.value.toMutableList()
                        val idx = current.indexOfFirst { it.id == updated.id }
                        if (idx >= 0) current[idx] = updated else current.add(0, updated)
                        _devices.value = current
                        if (msg.optString("type") == "device:paired") {
                            _unreadNotificationCount.value = _unreadNotificationCount.value + 1
                            postActivityNotification(
                                title = "Perangkat Baru Terhubung",
                                message = "${updated.name} (${updated.model}) siap dikendalikan.",
                                isAlert = false
                            )
                        }
                    }
                    "device:revoked" -> {
                        val revokedId = msg.optString("deviceId")
                        _devices.value = _devices.value.filterNot { it.id == revokedId }
                        _unreadNotificationCount.value = _unreadNotificationCount.value + 1
                        postActivityNotification(
                            title = "Akses Perangkat Dicabut",
                            message = "Sesi perangkat target telah dihentikan.",
                            isAlert = true
                        )
                    }
                    "devices:all_offline" -> {
                        _devices.value = _devices.value.map { it.copy(online = false) }
                        _unreadNotificationCount.value = _unreadNotificationCount.value + 1
                        postActivityNotification(
                            title = "Putus Koneksi Darurat",
                            message = "Semua perangkat Agen diputus dari sesi remote.",
                            isAlert = true
                        )
                    }
                    "command:result" -> {
                        val action = msg.optString("action")
                        val success = msg.optBoolean("success", false)
                        val message = msg.optString("message").ifBlank { NexusIdText.actionLabel(action) }
                        _lastCommandFeedback.value = CommandFeedback(
                            action = action,
                            success = success,
                            message = message
                        )
                        if (action != "REQUEST_TELEMETRY") {
                            _statusMessage.value = message
                            _unreadNotificationCount.value = _unreadNotificationCount.value + 1
                            postActivityNotification(
                                title = NexusIdText.actionLabel(action),
                                message = message,
                                isAlert = !success
                            )
                        }
                    }
                    "pairing:pending_approval" -> {
                        val p = msg.optJSONObject("pairing") ?: return@collect
                        val item = PairingSession(
                            id = p.getString("id"),
                            pin = p.getString("pin"),
                            qrPayload = "",
                            status = p.getString("status"),
                            deviceName = p.optString("deviceName"),
                            model = p.optString("model"),
                            androidVersion = p.optString("androidVersion"),
                            connectionType = p.optString("connectionType")
                        )
                        if (_pendingPairings.value.none { it.id == item.id }) {
                            _pendingPairings.value = _pendingPairings.value + item
                            _unreadNotificationCount.value = _unreadNotificationCount.value + 1
                            postActivityNotification(
                                title = "Permintaan Pemasangan Baru",
                                message = "${item.deviceName ?: "Perangkat Android"} meminta persetujuan (PIN ${item.pin}).",
                                isAlert = true
                            )
                        }
                    }
                    "audit:new" -> {
                        val e = msg.optJSONObject("entry")
                        if (e != null) {
                            val entry = AuditLogEntry(
                                id = e.optString("id"),
                                timestamp = e.optString("timestamp"),
                                actorType = e.optString("actorType"),
                                actorLabel = e.optString("actorLabel"),
                                deviceId = e.optString("deviceId").takeIf { it.isNotBlank() && it != "null" },
                                action = e.optString("action"),
                                target = e.optString("target"),
                                status = e.optString("status"),
                                details = e.optString("details")
                            )
                            _auditLogs.value = (listOf(entry) + _auditLogs.value.filterNot { it.id == entry.id }).take(300)
                            if (entry.action != "CONTROLLER_LOGIN") {
                                _unreadNotificationCount.value = _unreadNotificationCount.value + 1
                                val isAlert = entry.status.lowercase() != "success" ||
                                    entry.action == "ACCESSIBILITY_REVOKED" ||
                                    entry.action == "APPS_LOCKED_FAILED" ||
                                    entry.action == "APPS_LOCK_FAILED"
                                postActivityNotification(
                                    title = NexusIdText.actionLabel(entry.action),
                                    message = NexusIdText.auditDetails(entry.details),
                                    isAlert = isAlert
                                )
                            }
                        }
                        refreshSecurity()
                    }
                }
            }
        }
    }

    fun markNotificationsRead() {
        _unreadNotificationCount.value = 0
    }

    private fun postActivityNotification(title: String, message: String, isAlert: Boolean) {
        val ctx = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val channelId = "nexus_controller_alerts"
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Aktivitas NEXUS Pengendali",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
        }
        val launchIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            ctx,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(ctx, channelId)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setSmallIcon(if (isAlert) android.R.drawable.stat_sys_warning else android.R.drawable.ic_dialog_info)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val id = nextNotificationId
        nextNotificationId = if (nextNotificationId >= 8219) 8200 else nextNotificationId + 1
        nm.notify(id, notif)
    }

    fun updateGlassConfig(transform: (NexusGlassConfig) -> NexusGlassConfig) {
        val next = transform(_glassConfig.value)
        _glassConfig.value = next
        glassStore.save(next)
    }

    fun resetGlassConfig() {
        val defaults = NexusGlassConfig()
        _glassConfig.value = defaults
        glassStore.save(defaults)
        _statusMessage.value = "Tema Liquid Glass dikembalikan ke setelan standar"
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun checkAuthStatus() {
        viewModelScope.launch {
            restClient.getAuthStatus().onSuccess { status ->
                _needsSetup.value = status.needsSetup
            }
        }
    }

    fun setupPasscode(passcode: String, label: String) {
        viewModelScope.launch {
            restClient.setupInitialPasscode(passcode, label)
                .onSuccess { bearer ->
                    _needsSetup.value = false
                    onAuthenticated(bearer)
                }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun login(passcode: String, label: String) {
        viewModelScope.launch {
            restClient.login(passcode, label)
                .onSuccess { bearer -> onAuthenticated(bearer) }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    private fun onAuthenticated(bearer: String) {
        _token.value = bearer
        _statusMessage.value = null
        socketClient.connect(bearer)
        refreshDevices()
        refreshSecurity()
    }

    fun logout() {
        val t = _token.value
        viewModelScope.launch {
            if (t != null) restClient.logout(t)
            socketClient.disconnect()
            _token.value = null
            checkAuthStatus()
        }
    }

    fun refreshDevices() {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.fetchDevices(t).onSuccess { list ->
                _devices.value = list
                if (_selectedDeviceId.value == null || list.none { it.id == _selectedDeviceId.value }) {
                    _selectedDeviceId.value = list.firstOrNull()?.id
                }
            }
            restClient.fetchPendingPairings(t).onSuccess { _pendingPairings.value = it }
        }
    }

    fun refreshSecurity() {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.fetchSessions(t).onSuccess { _sessions.value = it }
            restClient.fetchAuditLogs(t).onSuccess { _auditLogs.value = it }
        }
    }

    fun selectDevice(id: String) {
        _selectedDeviceId.value = id
    }

    fun generatePairing() {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.createPairing(t)
                .onSuccess { _activePairing.value = it }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun approvePairing(pairingId: String) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.approvePairing(t, pairingId).onSuccess {
                _pendingPairings.value = _pendingPairings.value.filterNot { it.id == pairingId }
                _activePairing.value = null
                refreshDevices()
                refreshSecurity()
            }
        }
    }

    fun rejectPairing(pairingId: String) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.rejectPairing(t, pairingId).onSuccess {
                _pendingPairings.value = _pendingPairings.value.filterNot { it.id == pairingId }
                refreshSecurity()
            }
        }
    }

    fun revokeDevice(deviceId: String) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.revokeDevice(t, deviceId).onSuccess {
                refreshDevices()
                refreshSecurity()
            }
        }
    }

    fun requestDeviceTelemetry(deviceId: String, showToastOnError: Boolean = true) {
        val t = _token.value ?: return
        viewModelScope.launch {
            _telemetryRefreshing.value = true
            restClient.sendCommand(t, deviceId, "REQUEST_TELEMETRY")
                .onSuccess { updated ->
                    _devices.value = _devices.value.map { if (it.id == updated.id) updated else it }
                }
                .onFailure {
                    if (showToastOnError) {
                        _statusMessage.value = NexusIdText.serverError(it.message)
                    }
                }
            _telemetryRefreshing.value = false
        }
    }

    fun sendCommand(deviceId: String, action: String, packages: List<String> = emptyList(), packageName: String? = null) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.sendCommand(t, deviceId, action, packages, packageName)
                .onSuccess { updated ->
                    _devices.value = _devices.value.map { if (it.id == updated.id) updated else it }
                    val msg = if (action == "LOCK_APPS") {
                        "Perintah kunci dikirim · Menunggu konfirmasi Agen"
                    } else {
                        "Perintah ${NexusIdText.actionLabel(action)} dikirim ke Agen"
                    }
                    _statusMessage.value = msg
                }
                .onFailure { _statusMessage.value = NexusIdText.serverError(it.message) }
        }
    }

    fun updateEmergencyPin(deviceId: String, pin: String) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.updateEmergencyPin(t, deviceId, pin)
                .onSuccess {
                    _statusMessage.value = "PIN Darurat berhasil diperbarui"
                    refreshDevices()
                    refreshSecurity()
                }
                .onFailure { _statusMessage.value = it.message }
        }
    }

    fun emergencyDisconnectAll() {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.emergencyDisconnectAll(t).onSuccess {
                refreshDevices()
                refreshSecurity()
                _statusMessage.value = "Semua sesi aktif diputus"
            }
        }
    }

    override fun onCleared() {
        socketClient.disconnect()
        super.onCleared()
    }
}
