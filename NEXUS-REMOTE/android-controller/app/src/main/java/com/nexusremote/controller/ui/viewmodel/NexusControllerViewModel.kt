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
import com.nexusremote.controller.data.model.LiveSessionState
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.data.model.QualityTier
import com.nexusremote.controller.data.model.RemoteInputMode
import com.nexusremote.controller.data.model.UserAccountInfo
import com.nexusremote.controller.data.remote.NexusRestClient
import com.nexusremote.controller.data.remote.NexusSocketClient
import com.nexusremote.controller.live.ControllerLiveEngine
import com.nexusremote.controller.ui.theme.GlassSettingsStore
import com.nexusremote.controller.ui.theme.NexusGlassConfig
import com.nexusremote.controller.update.AppUpdateInfo
import com.nexusremote.controller.update.EmbeddedAgentManager
import com.nexusremote.controller.update.NexusAppUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.SurfaceViewRenderer
import java.io.File

data class ControllerUpdateUiState(
    val checking: Boolean = false,
    val available: AppUpdateInfo? = null,
    val showOverlay: Boolean = false,
    val downloadingProgress: Int? = null,
    val readyApk: File? = null,
    val needsInstallPermission: Boolean = false,
    val statusText: String? = null
)

data class AgentShareUiState(
    val embeddedAvailable: Boolean = false,
    val sizeBytes: Long = 0L,
    val fileName: String = "NEXUS-Agen.apk",
    val busy: Boolean = false,
    val progress: Int? = null,
    val statusText: String? = null,
    val isError: Boolean = false
)

class NexusControllerViewModel(app: Application) : AndroidViewModel(app) {
    private val glassStore = GlassSettingsStore(app)
    private val updater = NexusAppUpdater(app)
    private val embeddedAgentManager = EmbeddedAgentManager(app)

    private val initialBaseUrl = NexusRestClient.normalizeBaseUrl(
        glassStore.loadServerBaseUrl(BuildConfig.NEXUS_BASE_URL)
    )
    private val _serverBaseUrl = MutableStateFlow(initialBaseUrl)
    val serverBaseUrl: StateFlow<String> = _serverBaseUrl

    private val restClient = NexusRestClient(initialBaseUrl)
    private val socketClient = NexusSocketClient(toWsBaseUrl(initialBaseUrl), viewModelScope)
    private val liveEngine = ControllerLiveEngine(app.applicationContext, viewModelScope) { payload ->
        socketClient.send(payload)
    }
    val liveSessionState: StateFlow<LiveSessionState> = liveEngine.state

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

    private val _users = MutableStateFlow<List<UserAccountInfo>>(emptyList())
    val users: StateFlow<List<UserAccountInfo>> = _users

    private val _currentUser = MutableStateFlow<UserAccountInfo?>(null)
    val currentUser: StateFlow<UserAccountInfo?> = _currentUser

    private val _savedUsername = MutableStateFlow(glassStore.loadLastUsername())
    val savedUsername: StateFlow<String> = _savedUsername

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    private val _lastCommandFeedback = MutableStateFlow<CommandFeedback?>(null)
    val lastCommandFeedback: StateFlow<CommandFeedback?> = _lastCommandFeedback

    private val _telemetryRefreshing = MutableStateFlow(false)
    val telemetryRefreshing: StateFlow<Boolean> = _telemetryRefreshing

    private val _unreadNotificationCount = MutableStateFlow(0)
    val unreadNotificationCount: StateFlow<Int> = _unreadNotificationCount

    private val _updateState = MutableStateFlow(ControllerUpdateUiState())
    val updateState: StateFlow<ControllerUpdateUiState> = _updateState

    private val _agentShareState = MutableStateFlow(AgentShareUiState())
    val agentShareState: StateFlow<AgentShareUiState> = _agentShareState

    private var autoPromptedVersionCode: Int = -1
    private var nextNotificationId = 8200

    val wsConnected: StateFlow<Boolean> = socketClient.connected

    private fun toWsBaseUrl(httpUrl: String): String =
        httpUrl.replace("https://", "wss://").replace("http://", "ws://").trimEnd('/')

    init {
        refreshEmbeddedAgentInfo()
        checkAuthStatus()
        checkForUpdates(autoDownload = false)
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
                    "live:error" -> {
                        val err = msg.optString("error", "Permintaan Live Screen gagal")
                        liveEngine.setLocalStatusDetail(err, isError = true)
                        _statusMessage.value = err
                    }
                    "live:approved" -> liveEngine.onServerSessionApproved(msg)
                    "live:rejected" -> liveEngine.onServerSessionRejected(msg)
                    "live:control_revoked" -> liveEngine.onServerControlRevoked(msg)
                    "live:lan_candidates" -> liveEngine.onServerLanCandidates(msg)
                    "live:offer" -> liveEngine.onServerOffer(msg)
                    "live:ice" -> liveEngine.onServerIceCandidate(msg)
                    "live:control_ack" -> liveEngine.onServerControlAck(msg)
                    "live:stopped" -> liveEngine.onServerStopped(msg)
                }
            }
        }
    }

    fun updateServerBaseUrl(rawUrl: String) {
        val normalized = NexusRestClient.normalizeBaseUrl(rawUrl)
        if (normalized.isBlank()) {
            _statusMessage.value = "Alamat server tidak boleh kosong."
            return
        }
        glassStore.saveServerBaseUrl(normalized)
        _serverBaseUrl.value = normalized
        restClient.updateBaseUrl(normalized)
        socketClient.updateWsBaseUrl(toWsBaseUrl(normalized))
        _statusMessage.value = null
        checkAuthStatus(showResultMessage = true)
    }

    fun checkForUpdates(autoDownload: Boolean = false) {
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                checking = true,
                statusText = if (autoDownload) null else "Memeriksa pembaruan APK terbaru..."
            )
            updater.checkForUpdate()
                .onSuccess { info ->
                    if (info == null) {
                        _updateState.value = _updateState.value.copy(
                            checking = false,
                            available = null,
                            showOverlay = false,
                            statusText = if (autoDownload) null else "Aplikasi sudah memakai versi terbaru (${BuildConfig.VERSION_NAME})."
                        )
                    } else {
                        _updateState.value = _updateState.value.copy(
                            checking = false,
                            available = info,
                            showOverlay = true,
                            statusText = "Tersedia versi baru v${info.versionName} (Build ${info.versionCode})"
                        )
                        if (autoDownload && autoPromptedVersionCode != info.versionCode) {
                            autoPromptedVersionCode = info.versionCode
                            downloadAndInstallUpdate(info)
                        }
                    }
                }
                .onFailure { err ->
                    _updateState.value = _updateState.value.copy(
                        checking = false,
                        statusText = if (autoDownload) null else (err.message ?: "Gagal memeriksa pembaruan.")
                    )
                }
        }
    }

    fun dismissUpdateOverlay() {
        _updateState.value = _updateState.value.copy(showOverlay = false)
    }

    fun openUpdateOverlay() {
        if (_updateState.value.available != null) {
            _updateState.value = _updateState.value.copy(showOverlay = true)
        } else {
            checkForUpdates(autoDownload = false)
        }
    }

    fun downloadAndInstallUpdate(info: AppUpdateInfo? = _updateState.value.available) {
        val target = info ?: return
        val existing = _updateState.value.readyApk
        if (existing != null && updater.isValidApkArchive(existing)) {
            triggerInstall(existing, target)
            return
        }
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                downloadingProgress = 0,
                statusText = "Mengunduh pembaruan v${target.versionName}..."
            )
            updater.downloadApk(target.downloadUrl) { pct ->
                _updateState.value = _updateState.value.copy(
                    downloadingProgress = pct,
                    statusText = "Mengunduh pembaruan v${target.versionName} ($pct%)..."
                )
            }.onSuccess { file ->
                _updateState.value = _updateState.value.copy(
                    downloadingProgress = null,
                    readyApk = file
                )
                triggerInstall(file, target)
            }.onFailure { err ->
                _updateState.value = _updateState.value.copy(
                    downloadingProgress = null,
                    statusText = err.message ?: "Gagal mengunduh pembaruan."
                )
            }
        }
    }

    private fun triggerInstall(file: File, info: AppUpdateInfo) {
        if (!updater.canInstallPackages()) {
            _updateState.value = _updateState.value.copy(
                needsInstallPermission = true,
                statusText = "Pembaruan v${info.versionName} siap. Izinkan pemasangan aplikasi agar pembaruan otomatis berjalan tanpa hapus versi lama."
            )
            return
        }
        val launched = updater.launchInstaller(file)
        _updateState.value = _updateState.value.copy(
            needsInstallPermission = false,
            statusText = if (launched) {
                "Pemasang sistem dibuka untuk memperbarui ke v${info.versionName}."
            } else {
                "Gagal membuka pemasang APK. Coba ketuk Pasang Pembaruan."
            }
        )
    }

    fun openInstallPermissionSettings() {
        updater.openInstallPermissionSettings()
    }

    fun retryPendingUpdateInstallOnResume() {
        val file = _updateState.value.readyApk ?: return
        val info = _updateState.value.available ?: return
        if (_updateState.value.needsInstallPermission && updater.canInstallPackages()) {
            triggerInstall(file, info)
        }
    }

    private fun refreshEmbeddedAgentInfo() {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                embeddedAgentManager.inspectEmbeddedAgent()
            }
            _agentShareState.value = _agentShareState.value.copy(
                embeddedAvailable = info.embeddedAvailable,
                sizeBytes = info.sizeBytes,
                fileName = info.fileName
            )
        }
    }

    fun shareAgentApk(onReady: (Intent) -> Unit) {
        if (_agentShareState.value.busy) return
        viewModelScope.launch {
            _agentShareState.value = _agentShareState.value.copy(
                busy = true,
                progress = 5,
                statusText = "Menyiapkan APK NEXUS Agen untuk dibagikan...",
                isError = false
            )
            embeddedAgentManager.prepareAgentApkFile { pct ->
                _agentShareState.value = _agentShareState.value.copy(progress = pct)
            }.onSuccess { apkFile ->
                val shareIntent = embeddedAgentManager.buildShareIntent(apkFile)
                _agentShareState.value = _agentShareState.value.copy(
                    busy = false,
                    progress = null,
                    statusText = "APK ${apkFile.name} siap dibagikan ke HP target.",
                    isError = false
                )
                onReady(shareIntent)
            }.onFailure { err ->
                _agentShareState.value = _agentShareState.value.copy(
                    busy = false,
                    progress = null,
                    statusText = err.message ?: "Gagal menyiapkan APK Agen.",
                    isError = true
                )
            }
        }
    }

    fun downloadAgentApkToStorage() {
        if (_agentShareState.value.busy) return
        viewModelScope.launch {
            _agentShareState.value = _agentShareState.value.copy(
                busy = true,
                progress = 5,
                statusText = "Menyimpan APK NEXUS Agen ke folder Download...",
                isError = false
            )
            embeddedAgentManager.prepareAgentApkFile { pct ->
                _agentShareState.value = _agentShareState.value.copy(progress = pct)
            }.onSuccess { apkFile ->
                embeddedAgentManager.saveToDownloadsFolder(apkFile)
                    .onSuccess { savedMsg ->
                        _agentShareState.value = _agentShareState.value.copy(
                            busy = false,
                            progress = null,
                            statusText = savedMsg,
                            isError = false
                        )
                        _statusMessage.value = savedMsg
                    }
                    .onFailure { err ->
                        _agentShareState.value = _agentShareState.value.copy(
                            busy = false,
                            progress = null,
                            statusText = err.message ?: "Gagal menyimpan APK Agen.",
                            isError = true
                        )
                    }
            }.onFailure { err ->
                _agentShareState.value = _agentShareState.value.copy(
                    busy = false,
                    progress = null,
                    statusText = err.message ?: "Gagal menyiapkan APK Agen.",
                    isError = true
                )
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
                "Aktivitas NEXUS REMOTE",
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

    fun checkAuthStatus(showResultMessage: Boolean = false) {
        viewModelScope.launch {
            restClient.getAuthStatus()
                .onSuccess { status ->
                    _needsSetup.value = status.needsSetup
                    if (showResultMessage) {
                        _statusMessage.value = "Terhubung ke server (${restClient.baseUrl}). Silakan lanjut masuk."
                    }
                }
                .onFailure { err ->
                    _statusMessage.value = err.message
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

    fun login(username: String, password: String) {
        val cleanUser = username.trim()
        if (cleanUser.length < 3) {
            _statusMessage.value = "Nama pengguna wajib diisi (minimal 3 karakter)."
            return
        }
        if (password.length < 6) {
            _statusMessage.value = "Kata sandi wajib diisi (minimal 6 karakter)."
            return
        }
        viewModelScope.launch {
            _authLoading.value = true
            _statusMessage.value = null
            restClient.login(cleanUser, password, cleanUser)
                .onSuccess { bearer ->
                    glassStore.saveLastUsername(cleanUser)
                    _savedUsername.value = cleanUser
                    _authLoading.value = false
                    onAuthenticated(bearer)
                }
                .onFailure {
                    _authLoading.value = false
                    _statusMessage.value = it.message
                }
        }
    }

    fun register(username: String, password: String) {
        val cleanUser = username.trim()
        if (cleanUser.length < 3 || cleanUser.length > 40) {
            _statusMessage.value = "Nama pengguna harus antara 3 sampai 40 karakter."
            return
        }
        if (password.length < 6) {
            _statusMessage.value = "Kata sandi minimal 6 karakter."
            return
        }
        viewModelScope.launch {
            _authLoading.value = true
            _statusMessage.value = null
            restClient.register(cleanUser, password, cleanUser)
                .onSuccess { bearer ->
                    glassStore.saveLastUsername(cleanUser)
                    _savedUsername.value = cleanUser
                    _authLoading.value = false
                    onAuthenticated(bearer)
                }
                .onFailure {
                    _authLoading.value = false
                    _statusMessage.value = it.message
                }
        }
    }

    private fun onAuthenticated(bearer: String) {
        _token.value = bearer
        _statusMessage.value = null
        socketClient.connect(bearer)
        refreshDevices()
        refreshSecurity()
        refreshUsers()
    }

    fun logout() {
        val t = _token.value
        liveEngine.stopLocally("Keluar dari akun pengendali")
        viewModelScope.launch {
            if (t != null) restClient.logout(t)
            socketClient.disconnect()
            _token.value = null
            _currentUser.value = null
            _users.value = emptyList()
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

    fun refreshUsers() {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.fetchUsersWithCurrent(t).onSuccess { (cur, list) ->
                _currentUser.value = cur
                _users.value = list
            }
        }
    }

    fun addUser(name: String, pin: String, role: String = "operator", onDone: (Boolean, String?) -> Unit) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.addUser(t, name, pin, role)
                .onSuccess {
                    refreshUsers()
                    refreshSecurity()
                    onDone(true, null)
                }
                .onFailure {
                    onDone(false, it.message)
                }
        }
    }

    fun updateUserPin(userId: String, pin: String, onDone: (Boolean, String?) -> Unit) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.updateUserPin(t, userId, pin)
                .onSuccess {
                    refreshUsers()
                    refreshSecurity()
                    onDone(true, null)
                }
                .onFailure {
                    onDone(false, it.message)
                }
        }
    }

    fun deleteUser(userId: String, onDone: (Boolean, String?) -> Unit) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.deleteUser(t, userId)
                .onSuccess {
                    refreshUsers()
                    refreshSecurity()
                    onDone(true, null)
                }
                .onFailure {
                    onDone(false, it.message)
                }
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
        liveEngine.stopLocally("Putus koneksi darurat")
        viewModelScope.launch {
            restClient.emergencyDisconnectAll(t).onSuccess {
                refreshDevices()
                refreshSecurity()
                _statusMessage.value = "Semua sesi aktif diputus"
            }
        }
    }

    fun startLiveScreen(deviceId: String, requestRemoteControl: Boolean) {
        val t = _token.value ?: return
        val devName = _devices.value.find { it.id == deviceId }?.name ?: "Perangkat Target"
        viewModelScope.launch {
            restClient.requestLiveSession(t, deviceId, requestRemoteControl)
                .onSuccess { json ->
                    val session = json.optJSONObject("session")
                    val sid = session?.optString("id")?.takeIf { it.isNotBlank() }
                        ?: json.optString("sessionId")
                    val iceArr = json.optJSONArray("iceServers")?.toString() ?: "[]"
                    if (sid.isNotBlank()) {
                        liveEngine.prepareRequestedSession(
                            sessionId = sid,
                            deviceId = deviceId,
                            deviceName = devName,
                            requestedRemoteControl = requestRemoteControl,
                            iceServersJson = iceArr
                        )
                    } else {
                        liveEngine.setLocalStatusDetail("Server tidak mengembalikan ID sesi Live Screen", isError = true)
                    }
                }
                .onFailure { err ->
                    val msg = NexusIdText.serverError(err.message)
                    liveEngine.setLocalStatusDetail(msg, isError = true)
                    _statusMessage.value = msg
                }
        }
    }

    fun stopLiveScreen() {
        val t = _token.value
        val sid = liveEngine.state.value.sessionId
        liveEngine.stopLocally("Dihentikan oleh pengendali")
        if (t != null && !sid.isNullOrBlank()) {
            viewModelScope.launch {
                restClient.stopLiveSession(t, sid, "Dihentikan oleh pengendali")
            }
        }
    }

    fun attachLiveRenderer(renderer: SurfaceViewRenderer) = liveEngine.attachVideoRenderer(renderer)

    fun detachLiveRenderer(renderer: SurfaceViewRenderer) = liveEngine.detachVideoRenderer(renderer)

    fun setLiveInputMode(mode: RemoteInputMode) = liveEngine.setInputMode(mode)

    fun setLiveQualityPreference(tier: QualityTier) = liveEngine.setQualityPreference(tier)

    fun toggleLiveFullscreen() = liveEngine.toggleFullscreen()

    fun exitLiveFullscreen() = liveEngine.exitFullscreen()

    fun sendLiveTap(nx: Double, ny: Double) {
        liveEngine.sendControlCommand("TAP", x = nx, y = ny)
    }

    fun sendLiveDoubleTap(nx: Double, ny: Double) {
        liveEngine.sendControlCommand("DOUBLE_TAP", x = nx, y = ny)
    }

    fun sendLiveLongPress(nx: Double, ny: Double) {
        liveEngine.sendControlCommand("LONG_PRESS", x = nx, y = ny, durationMs = 650L)
    }

    fun sendLiveSwipe(x1: Double, y1: Double, x2: Double, y2: Double, durationMs: Long) {
        liveEngine.sendControlCommand("SWIPE", x = x1, y = y1, x2 = x2, y2 = y2, durationMs = durationMs)
    }

    fun sendLiveNavigation(command: String) {
        liveEngine.sendControlCommand(command)
    }

    fun sendLiveTextInput(text: String) {
        liveEngine.sendControlCommand("TEXT_INPUT", text = text)
    }

    override fun onCleared() {
        liveEngine.releaseAll()
        socketClient.disconnect()
        super.onCleared()
    }
}
