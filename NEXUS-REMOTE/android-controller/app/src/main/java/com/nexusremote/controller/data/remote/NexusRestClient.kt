package com.nexusremote.controller.data.remote

import com.nexusremote.controller.data.model.ActiveSessionInfo
import com.nexusremote.controller.data.model.AppLockStatus
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.AuthStatus
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.InstalledApp
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.data.model.TelemetryHistoryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class NexusRestClient(rawBaseUrl: String) {
    private val baseUrl = rawBaseUrl.trimEnd('/')
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun getAuthStatus(): Result<AuthStatus> = executeJson(
        Request.Builder().url("$baseUrl/api/auth/status").get().build()
    ) { json ->
        AuthStatus(
            needsSetup = json.optBoolean("needsSetup", false),
            envConfigured = json.optBoolean("envConfigured", false),
            authenticated = json.optBoolean("authenticated", false),
            sessionId = json.optString("sessionId").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    suspend fun setupInitialPasscode(passcode: String, label: String): Result<String> {
        val body = JSONObject()
            .put("passcode", passcode)
            .put("label", label)
            .toString()
            .toRequestBody(jsonMediaType)
        return executeJson(
            Request.Builder().url("$baseUrl/api/auth/setup").post(body).build()
        ) { json ->
            json.getString("token")
        }
    }

    suspend fun login(passcode: String, label: String): Result<String> {
        val body = JSONObject()
            .put("passcode", passcode)
            .put("label", label)
            .toString()
            .toRequestBody(jsonMediaType)
        return executeJson(
            Request.Builder().url("$baseUrl/api/auth/login").post(body).build()
        ) { json ->
            json.getString("token")
        }
    }

    suspend fun logout(token: String): Result<Unit> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/auth/logout")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
    ) { }

    suspend fun fetchDevices(token: String): Result<List<DeviceTelemetry>> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/devices")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
    ) { json ->
        parseDevices(json.optJSONArray("devices") ?: JSONArray())
    }

    suspend fun fetchPendingPairings(token: String): Result<List<PairingSession>> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/pairing/pending")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
    ) { json ->
        val arr = json.optJSONArray("pairings") ?: JSONArray()
        List(arr.length()) { idx -> parsePairing(arr.getJSONObject(idx)) }
    }

    suspend fun createPairing(token: String): Result<PairingSession> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/pairing/create")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
    ) { json ->
        parsePairing(json.getJSONObject("pairing"))
    }

    suspend fun approvePairing(token: String, pairingId: String): Result<DeviceTelemetry?> {
        val body = JSONObject().put("pairingId", pairingId).toString().toRequestBody(jsonMediaType)
        return executeJson(
            Request.Builder()
                .url("$baseUrl/api/pairing/approve")
                .header("Authorization", "Bearer $token")
                .post(body)
                .build()
        ) { json ->
            json.optJSONObject("device")?.let(::parseDevice)
        }
    }

    suspend fun rejectPairing(token: String, pairingId: String): Result<Unit> {
        val body = JSONObject().put("pairingId", pairingId).toString().toRequestBody(jsonMediaType)
        return executeJson(
            Request.Builder()
                .url("$baseUrl/api/pairing/reject")
                .header("Authorization", "Bearer $token")
                .post(body)
                .build()
        ) { }
    }

    suspend fun revokeDevice(token: String, deviceId: String): Result<Unit> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/devices/$deviceId/revoke")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
    ) { }

    suspend fun sendCommand(
        token: String,
        deviceId: String,
        action: String,
        packages: List<String> = emptyList(),
        packageName: String? = null
    ): Result<DeviceTelemetry> {
        val payload = JSONObject()
            .put("action", action)
            .put("packages", JSONArray(packages))
        if (!packageName.isNullOrBlank()) {
            payload.put("packageName", packageName)
        }
        return executeJson(
            Request.Builder()
                .url("$baseUrl/api/devices/$deviceId/command")
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
        ) { json ->
            parseDevice(json.getJSONObject("device"))
        }
    }

    suspend fun updateEmergencyPin(token: String, deviceId: String, pin: String): Result<DeviceTelemetry?> {
        val payload = JSONObject().put("pin", pin).toString().toRequestBody(jsonMediaType)
        return executeJson(
            Request.Builder()
                .url("$baseUrl/api/devices/$deviceId/emergency-pin")
                .header("Authorization", "Bearer $token")
                .post(payload)
                .build()
        ) { json ->
            json.optJSONObject("device")?.let(::parseDevice)
        }
    }

    suspend fun fetchSessions(token: String): Result<List<ActiveSessionInfo>> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/sessions")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
    ) { json ->
        val arr = json.optJSONArray("sessions") ?: JSONArray()
        List(arr.length()) { idx ->
            val s = arr.getJSONObject(idx)
            ActiveSessionInfo(
                id = s.optString("id"),
                role = s.optString("role"),
                label = s.optString("label"),
                deviceId = s.optString("deviceId").takeIf { it.isNotBlank() && it != "null" },
                ip = s.optString("ip", "Tidak diketahui"),
                lastSeenAt = s.optString("lastSeenAt"),
                activeWs = s.optBoolean("activeWs", false),
                revoked = s.optBoolean("revoked", false)
            )
        }
    }

    suspend fun fetchAuditLogs(token: String): Result<List<AuditLogEntry>> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/audit-logs")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
    ) { json ->
        val arr = json.optJSONArray("logs") ?: JSONArray()
        List(arr.length()) { idx ->
            val l = arr.getJSONObject(idx)
            AuditLogEntry(
                id = l.optString("id"),
                timestamp = l.optString("timestamp"),
                actorType = l.optString("actorType"),
                actorLabel = l.optString("actorLabel"),
                deviceId = l.optString("deviceId").takeIf { it.isNotBlank() && it != "null" },
                action = l.optString("action"),
                target = l.optString("target"),
                status = l.optString("status"),
                details = l.optString("details")
            )
        }
    }

    suspend fun emergencyDisconnectAll(token: String): Result<Unit> = executeJson(
        Request.Builder()
            .url("$baseUrl/api/sessions/emergency-disconnect")
            .header("Authorization", "Bearer $token")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
    ) { }

    fun parseDevices(arr: JSONArray): List<DeviceTelemetry> =
        List(arr.length()) { idx -> parseDevice(arr.getJSONObject(idx)) }

    fun parseDevice(d: JSONObject): DeviceTelemetry {
        val appsArr = d.optJSONArray("apps") ?: JSONArray()
        val apps = List(appsArr.length()) { idx ->
            val a = appsArr.getJSONObject(idx)
            val lockedBool = a.optBoolean("locked", false)
            val lockStatus = AppLockStatus.fromRaw(
                a.optString("lockStatus").takeIf { it.isNotBlank() && it != "null" },
                lockedBool
            )
            InstalledApp(
                packageName = a.optString("packageName"),
                name = a.optString("name"),
                category = a.optString("category", "Aplikasi"),
                version = a.optString("version", "1.0"),
                isSystemCritical = a.optBoolean("isSystemCritical", false),
                locked = lockStatus == AppLockStatus.LOCKED_CONFIRMED,
                lockStatus = lockStatus,
                lockMode = a.optString("lockMode").takeIf { it.isNotBlank() && it != "null" },
                lockError = a.optString("lockError").takeIf { it.isNotBlank() && it != "null" },
                lockedAt = a.optString("lockedAt").takeIf { it.isNotBlank() && it != "null" },
                lockedBy = a.optString("lockedBy").takeIf { it.isNotBlank() && it != "null" }
            )
        }

        val histArr = d.optJSONArray("monitoringHistory") ?: JSONArray()
        val history = List(histArr.length()) { idx ->
            val h = histArr.getJSONObject(idx)
            TelemetryHistoryPoint(
                timestamp = h.optLong("timestamp", 0L),
                batteryLevel = h.optInt("batteryLevel", 0),
                isCharging = h.optBoolean("isCharging", false),
                storageUsedGb = h.optDouble("storageUsedGb", 0.0),
                storageTotalGb = h.optDouble("storageTotalGb", 0.0),
                ramUsedMb = h.optInt("ramUsedMb", 0),
                ramTotalMb = h.optInt("ramTotalMb", 0),
                online = h.optBoolean("online", false),
                networkType = h.optString("networkType", "Terputus")
            )
        }

        return DeviceTelemetry(
            id = d.optString("id"),
            name = d.optString("name"),
            manufacturer = d.optString("manufacturer", "Android"),
            model = d.optString("model"),
            androidVersion = d.optString("androidVersion"),
            sdkVersion = d.optInt("sdkVersion", 0),
            uptimeMs = d.optLong("uptimeMs", 0L),
            agentVersion = d.optString("agentVersion", "1.0.0"),
            online = d.optBoolean("online", false),
            connectionType = d.optString("connectionType", "internet"),
            batteryLevel = d.optInt("batteryLevel", 0),
            isCharging = d.optBoolean("isCharging", false),
            batteryHealth = d.optString("batteryHealth", "Tidak Diketahui"),
            batteryTempC = if (d.isNull("batteryTempC")) null else d.optDouble("batteryTempC"),
            chargingSource = d.optString("chargingSource", "Baterai"),
            networkType = d.optString("networkType", "Terputus"),
            networkName = d.optString("networkName", "Tidak Diketahui"),
            wifiConnected = d.optBoolean("wifiConnected", false),
            mobileDataActive = d.optBoolean("mobileDataActive", false),
            signalStrengthLevel = if (d.isNull("signalStrengthLevel")) null else d.optInt("signalStrengthLevel"),
            networkAvailable = d.optBoolean("networkAvailable", false),
            storageUsedGb = d.optDouble("storageUsedGb", 0.0),
            storageAvailableGb = d.optDouble("storageAvailableGb", 0.0),
            storageTotalGb = d.optDouble("storageTotalGb", 0.0),
            ramTotalMb = d.optInt("ramTotalMb", 0),
            ramAvailableMb = d.optInt("ramAvailableMb", 0),
            ramUsedMb = d.optInt("ramUsedMb", 0),
            flashlightOn = d.optBoolean("flashlightOn", false),
            volumeLevel = d.optInt("volumeLevel", 0),
            isMuted = d.optBoolean("isMuted", false),
            screenLocked = d.optBoolean("screenLocked", false),
            isDeviceOwner = d.optBoolean("isDeviceOwner", false),
            hasAccessibilityPermission = d.optBoolean("hasAccessibilityPermission", false),
            hasOverlayPermission = d.optBoolean("hasOverlayPermission", false),
            hasAdminPermission = d.optBoolean("hasAdminPermission", false),
            appLockerActive = d.optBoolean("appLockerActive", false),
            enforcementMode = d.optString("enforcementMode", "NONE"),
            accessibilityStatusReason = d.optString("accessibilityStatusReason").takeIf { it.isNotBlank() && it != "null" },
            activeForegroundApp = d.optString("activeForegroundApp").takeIf { it.isNotBlank() && it != "null" },
            emergencyPinConfigured = d.optBoolean("emergencyPinConfigured", false),
            pinFailedAttempts = d.optInt("pinFailedAttempts", 0),
            pinLockoutUntil = if (d.isNull("pinLockoutUntil")) null else d.optLong("pinLockoutUntil"),
            lastConnectedAt = d.optString("lastConnectedAt").takeIf { it.isNotBlank() && it != "null" },
            lastSyncAt = d.optString("lastSyncAt").takeIf { it.isNotBlank() && it != "null" },
            lastHeartbeatAt = d.optString("lastHeartbeatAt").takeIf { it.isNotBlank() && it != "null" },
            monitoringHistory = history,
            apps = apps
        )
    }

    private fun parsePairing(p: JSONObject) = PairingSession(
        id = p.optString("id"),
        pin = p.optString("pin"),
        qrPayload = p.optString("qrPayload"),
        status = p.optString("status"),
        deviceName = p.optString("deviceName").takeIf { it.isNotBlank() && it != "null" },
        model = p.optString("model").takeIf { it.isNotBlank() && it != "null" },
        androidVersion = p.optString("androidVersion").takeIf { it.isNotBlank() && it != "null" },
        connectionType = p.optString("connectionType").takeIf { it.isNotBlank() && it != "null" }
    )

    private suspend fun <T> executeJson(request: Request, mapper: (JSONObject) -> T): Result<T> =
        withContext(Dispatchers.IO) {
            runCatching {
                client.newCall(request).execute().use { res ->
                    val raw = res.body?.string().orEmpty()
                    val json = if (raw.isNotBlank()) JSONObject(raw) else JSONObject()
                    if (!res.isSuccessful) {
                        val serverErr = json.optString("error").takeIf { it.isNotBlank() }
                        throw IllegalStateException(
                            NexusIdText.serverError(
                                serverErr,
                                "Permintaan gagal (kode ${res.code})"
                            )
                        )
                    }
                    mapper(json)
                }
            }
        }
}
