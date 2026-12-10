package com.nexusremote.controller.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.data.model.ActiveSessionInfo
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.data.remote.NexusRestClient
import com.nexusremote.controller.data.remote.NexusSocketClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NexusControllerViewModel(app: Application) : AndroidViewModel(app) {
    private val restClient = NexusRestClient(BuildConfig.NEXUS_BASE_URL)
    private val wsUrl = BuildConfig.NEXUS_BASE_URL
        .replace("https://", "wss://")
        .replace("http://", "ws://")
    private val socketClient = NexusSocketClient(wsUrl, viewModelScope)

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
                    }
                    "device:revoked" -> {
                        val revokedId = msg.optString("deviceId")
                        _devices.value = _devices.value.filterNot { it.id == revokedId }
                    }
                    "devices:all_offline" -> {
                        _devices.value = _devices.value.map { it.copy(online = false) }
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
                        }
                    }
                    "audit:new" -> {
                        refreshSecurity()
                    }
                }
            }
        }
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

    fun sendCommand(deviceId: String, action: String, packages: List<String> = emptyList(), packageName: String? = null) {
        val t = _token.value ?: return
        viewModelScope.launch {
            restClient.sendCommand(t, deviceId, action, packages, packageName)
                .onSuccess { updated ->
                    _devices.value = _devices.value.map { if (it.id == updated.id) updated else it }
                    _statusMessage.value = "Perintah ${NexusIdText.actionLabel(action)} tersinkronisasi"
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
