package com.nexusremote.controller.data.remote

import com.nexusremote.controller.data.model.ActiveSessionInfo
import com.nexusremote.controller.data.model.AppLockStatus
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.AuthStatus
import com.nexusremote.controller.data.model.DeviceLocationInfo
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.GeofenceZone
import com.nexusremote.controller.data.model.InstalledApp
import com.nexusremote.controller.data.model.LocationHistoryPoint
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.data.model.TelemetryHistoryPoint
import com.nexusremote.controller.data.model.UserAccountInfo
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
    @Volatile
    var baseUrl: String = normalizeBaseUrl(rawBaseUrl)
        private set

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun updateBaseUrl(newBaseUrl: String) {
        baseUrl = normalizeBaseUrl(newBaseUrl)
    }

    companion object {
        fun normalizeBaseUrl(input: String): String {
            var cleaned = input.trim().trimEnd('/')
            if (cleaned.isBlank()) return ""
            if (!cleaned.startsWith("http://", ignoreCase = true) && !cleaned.startsWith("https://", ignoreCase = true)) {
                cleaned = if (cleaned.contains(":") && cleaned.first().isDigit()) {
                    "http://$cleaned"
                } else {
                    "https://$cleaned"
                }
            }
            return cleaned.trimEnd('/')
        }
    }

    suspend fun getAuthStatus(): Result<AuthStatus> = executePath("/api/auth/status") { json ->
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
        return executePath("/api/auth/setup", { it.post(body) }) { json ->
            json.getString("token")
        }
    }

    suspend fun login(username: String, password: String, label: String): Result<String> {
        val body = JSONObject()
            .put("username", username.trim())
            .put("passcode", password)
            .put("label", label.ifBlank { username.trim() })
            .put("clientType", "apk")
            .toString()
            .toRequestBody(jsonMediaType)
        return executePath("/api/auth/login", { it.post(body) }) { json ->
            json.getString("token")
        }
    }

    suspend fun register(username: String, password: String, label: String): Result<String> {
        val body = JSONObject()
            .put("username", username.trim())
            .put("password", password)
            .put("label", label.ifBlank { username.trim() })
            .put("clientType", "apk")
            .toString()
            .toRequestBody(jsonMediaType)
        return executePath("/api/auth/register", { it.post(body) }) { json ->
            json.getString("token")
        }
    }

    suspend fun logout(token: String): Result<Unit> = executePath(
        "/api/auth/logout",
        { it.header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)) }
    ) { }

    suspend fun fetchDevices(token: String): Result<List<DeviceTelemetry>> = executePath(
        "/api/devices",
        { it.header("Authorization", "Bearer $token").get() }
    ) { json ->
        parseDevices(json.optJSONArray("devices") ?: JSONArray())
    }

    suspend fun fetchPendingPairings(token: String): Result<List<PairingSession>> = executePath(
        "/api/pairing/pending",
        { it.header("Authorization", "Bearer $token").get() }
    ) { json ->
        val arr = json.optJSONArray("pairings") ?: JSONArray()
        List(arr.length()) { idx -> parsePairing(arr.getJSONObject(idx)) }
    }

    suspend fun createPairing(token: String): Result<PairingSession> = executePath(
        "/api/pairing/create",
        { it.header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)) }
    ) { json ->
        parsePairing(json.getJSONObject("pairing"))
    }

    suspend fun approvePairing(token: String, pairingId: String): Result<DeviceTelemetry?> {
        val body = JSONObject().put("pairingId", pairingId).toString().toRequestBody(jsonMediaType)
        return executePath(
            "/api/pairing/approve",
            { it.header("Authorization", "Bearer $token").post(body) }
        ) { json ->
            json.optJSONObject("device")?.let(::parseDevice)
        }
    }

    suspend fun rejectPairing(token: String, pairingId: String): Result<Unit> {
        val body = JSONObject().put("pairingId", pairingId).toString().toRequestBody(jsonMediaType)
        return executePath(
            "/api/pairing/reject",
            { it.header("Authorization", "Bearer $token").post(body) }
        ) { }
    }

    suspend fun revokeDevice(token: String, deviceId: String): Result<Unit> = executePath(
        "/api/devices/$deviceId/revoke",
        { it.header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)) }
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
        return executePath(
            "/api/devices/$deviceId/command",
            {
                it.header("Authorization", "Bearer $token")
                    .post(payload.toString().toRequestBody(jsonMediaType))
            }
        ) { json ->
            parseDevice(json.getJSONObject("device"))
        }
    }

    suspend fun reconnectDevice(token: String, deviceId: String): Result<JSONObject> = executePath(
        "/api/devices/$deviceId/reconnect",
        {
            it.header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMediaType))
        }
    ) { json -> json }

    suspend fun updateEmergencyPin(token: String, deviceId: String, pin: String): Result<DeviceTelemetry?> {
        val payload = JSONObject().put("pin", pin).toString().toRequestBody(jsonMediaType)
        return executePath(
            "/api/devices/$deviceId/emergency-pin",
            { it.header("Authorization", "Bearer $token").post(payload) }
        ) { json ->
            json.optJSONObject("device")?.let(::parseDevice)
        }
    }

    suspend fun fetchGeofences(token: String, deviceId: String): Result<List<GeofenceZone>> = executePath(
        "/api/devices/$deviceId/geofences",
        { it.header("Authorization", "Bearer $token").get() }
    ) { json ->
        parseGeofences(json.optJSONArray("geofences") ?: JSONArray())
    }

    suspend fun createGeofence(
        token: String,
        deviceId: String,
        name: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int,
        alertOnEnter: Boolean = true,
        alertOnExit: Boolean = true
    ): Result<DeviceTelemetry?> {
        val payload = JSONObject()
            .put("name", name)
            .put("latitude", latitude)
            .put("longitude", longitude)
            .put("radiusMeters", radiusMeters)
            .put("alertOnEnter", alertOnEnter)
            .put("alertOnExit", alertOnExit)
            .toString()
            .toRequestBody(jsonMediaType)
        return executePath(
            "/api/devices/$deviceId/geofences",
            { it.header("Authorization", "Bearer $token").post(payload) }
        ) { json ->
            json.optJSONObject("device")?.let(::parseDevice)
        }
    }

    suspend fun updateGeofence(
        token: String,
        deviceId: String,
        fenceId: String,
        enabled: Boolean? = null,
        name: String? = null,
        radiusMeters: Int? = null,
        alertOnEnter: Boolean? = null,
        alertOnExit: Boolean? = null
    ): Result<DeviceTelemetry?> {
        val payload = JSONObject()
        if (enabled != null) payload.put("enabled", enabled)
        if (!name.isNullOrBlank()) payload.put("name", name)
        if (radiusMeters != null) payload.put("radiusMeters", radiusMeters)
        if (alertOnEnter != null) payload.put("alertOnEnter", alertOnEnter)
        if (alertOnExit != null) payload.put("alertOnExit", alertOnExit)
        return executePath(
            "/api/devices/$deviceId/geofences/$fenceId",
            { it.header("Authorization", "Bearer $token").put(payload.toString().toRequestBody(jsonMediaType)) }
        ) { json ->
            json.optJSONObject("device")?.let(::parseDevice)
        }
    }

    suspend fun deleteGeofence(
        token: String,
        deviceId: String,
        fenceId: String
    ): Result<DeviceTelemetry?> = executePath(
        "/api/devices/$deviceId/geofences/$fenceId",
        { it.header("Authorization", "Bearer $token").delete() }
    ) { json ->
        json.optJSONObject("device")?.let(::parseDevice)
    }

    suspend fun fetchIceServers(token: String): Result<JSONArray> = executePath(
        "/api/live/ice-config",
        { it.header("Authorization", "Bearer $token").get() }
    ) { json ->
        json.optJSONArray("iceServers") ?: JSONArray()
    }

    suspend fun requestLiveSession(
        token: String,
        deviceId: String,
        requestedRemoteControl: Boolean
    ): Result<JSONObject> {
        val payload = JSONObject()
            .put("requestedRemoteControl", requestedRemoteControl)
            .toString()
            .toRequestBody(jsonMediaType)
        return executePath(
            "/api/devices/$deviceId/live/request",
            { it.header("Authorization", "Bearer $token").post(payload) }
        ) { json -> json }
    }

    suspend fun stopLiveSession(
        token: String,
        sessionId: String,
        reason: String = "Dihentikan dari NEXUS REMOTE"
    ): Result<Unit> {
        val payload = JSONObject()
            .put("reason", reason)
            .toString()
            .toRequestBody(jsonMediaType)
        return executePath(
            "/api/live/$sessionId/stop",
            { it.header("Authorization", "Bearer $token").post(payload) }
        ) { }
    }

    suspend fun fetchSessions(token: String): Result<List<ActiveSessionInfo>> = executePath(
        "/api/sessions",
        { it.header("Authorization", "Bearer $token").get() }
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

    suspend fun fetchAuditLogs(token: String): Result<List<AuditLogEntry>> = executePath(
        "/api/audit-logs",
        { it.header("Authorization", "Bearer $token").get() }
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

    suspend fun emergencyDisconnectAll(token: String): Result<Unit> = executePath(
        "/api/sessions/emergency-disconnect",
        { it.header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)) }
    ) { }

    suspend fun fetchUsersWithCurrent(token: String): Result<Pair<UserAccountInfo?, List<UserAccountInfo>>> = executePath(
        "/api/users",
        { it.header("Authorization", "Bearer $token").get() }
    ) { json ->
        val curObj = json.optJSONObject("currentUser")
        val current = if (curObj != null) {
            UserAccountInfo(
                id = curObj.optString("id"),
                name = curObj.optString("name"),
                role = curObj.optString("role", "member"),
                createdAt = "",
                lastLoginAt = null
            )
        } else {
            null
        }
        val arr = json.optJSONArray("users") ?: JSONArray()
        val list = List(arr.length()) { idx ->
            val u = arr.getJSONObject(idx)
            UserAccountInfo(
                id = u.optString("id"),
                name = u.optString("name"),
                role = u.optString("role", "operator"),
                createdAt = u.optString("createdAt"),
                lastLoginAt = u.optString("lastLoginAt").takeIf { it.isNotBlank() && it != "null" }
            )
        }
        current to list
    }

    suspend fun fetchUsers(token: String): Result<List<UserAccountInfo>> =
        fetchUsersWithCurrent(token).map { it.second }

    suspend fun addUser(token: String, name: String, pin: String, role: String): Result<UserAccountInfo> {
        val body = JSONObject()
            .put("name", name)
            .put("pin", pin)
            .put("role", role)
            .toString()
            .toRequestBody(jsonMediaType)
        return executePath(
            "/api/users",
            { it.header("Authorization", "Bearer $token").post(body) }
        ) { json ->
            val u = json.getJSONObject("user")
            UserAccountInfo(
                id = u.optString("id"),
                name = u.optString("name"),
                role = u.optString("role", "operator"),
                createdAt = u.optString("createdAt"),
                lastLoginAt = u.optString("lastLoginAt").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }

    suspend fun updateUserPin(token: String, userId: String, pin: String): Result<Boolean> {
        val body = JSONObject()
            .put("pin", pin)
            .toString()
            .toRequestBody(jsonMediaType)
        return executePath(
            "/api/users/$userId/pin",
            { it.header("Authorization", "Bearer $token").put(body) }
        ) { json ->
            json.optBoolean("ok", true)
        }
    }

    suspend fun deleteUser(token: String, userId: String): Result<Boolean> = executePath(
        "/api/users/$userId",
        { it.header("Authorization", "Bearer $token").delete() }
    ) { json ->
        json.optBoolean("ok", true)
    }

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

        val locObj = d.optJSONObject("location")
        val location = if (locObj != null && !locObj.isNull("latitude") && !locObj.isNull("longitude")) {
            val lat = locObj.optDouble("latitude", Double.NaN)
            val lng = locObj.optDouble("longitude", Double.NaN)
            if (!lat.isNaN() && !lng.isNaN()) {
                DeviceLocationInfo(
                    latitude = lat,
                    longitude = lng,
                    accuracyMeters = if (locObj.isNull("accuracyMeters")) null else locObj.optDouble("accuracyMeters"),
                    altitude = if (locObj.isNull("altitude")) null else locObj.optDouble("altitude"),
                    speedMps = if (locObj.isNull("speedMps")) null else locObj.optDouble("speedMps"),
                    bearing = if (locObj.isNull("bearing")) null else locObj.optDouble("bearing"),
                    provider = locObj.optString("provider", "gps").ifBlank { "gps" },
                    updatedAt = locObj.optString("updatedAt", "")
                )
            } else null
        } else null

        val locHistArr = d.optJSONArray("locationHistory") ?: JSONArray()
        val locationHistory = List(locHistArr.length()) { idx ->
            val p = locHistArr.getJSONObject(idx)
            LocationHistoryPoint(
                latitude = p.optDouble("latitude", 0.0),
                longitude = p.optDouble("longitude", 0.0),
                accuracyMeters = if (p.isNull("accuracyMeters")) null else p.optDouble("accuracyMeters"),
                timestamp = p.optString("timestamp", "")
            )
        }

        val geofences = parseGeofences(d.optJSONArray("geofences") ?: JSONArray())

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
            hasLocationPermission = d.optBoolean("hasLocationPermission", false),
            hasBackgroundLocationPermission = d.optBoolean("hasBackgroundLocationPermission", false),
            gpsEnabled = d.optBoolean("gpsEnabled", false),
            location = location,
            locationHistory = locationHistory,
            geofences = geofences,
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
            reconnectRequestedAt = d.optString("reconnectRequestedAt").takeIf { it.isNotBlank() && it != "null" },
            monitoringHistory = history,
            apps = apps
        )
    }

    private fun parseGeofences(arr: JSONArray): List<GeofenceZone> =
        List(arr.length()) { idx ->
            val g = arr.getJSONObject(idx)
            GeofenceZone(
                id = g.optString("id"),
                deviceId = g.optString("deviceId"),
                name = g.optString("name"),
                latitude = g.optDouble("latitude", 0.0),
                longitude = g.optDouble("longitude", 0.0),
                radiusMeters = g.optInt("radiusMeters", 200),
                enabled = g.optBoolean("enabled", true),
                alertOnEnter = g.optBoolean("alertOnEnter", true),
                alertOnExit = g.optBoolean("alertOnExit", true),
                lastStatus = g.optString("lastStatus", "UNKNOWN").ifBlank { "UNKNOWN" },
                lastTriggeredAt = g.optString("lastTriggeredAt").takeIf { it.isNotBlank() && it != "null" },
                createdAt = g.optString("createdAt", "")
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

    private suspend fun <T> executePath(
        path: String,
        configure: (Request.Builder) -> Request.Builder = { it.get() },
        mapper: (JSONObject) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        runCatching {
            val currentBase = baseUrl
            if (currentBase.isBlank() || currentBase.contains("your-nexus-server.example.com", ignoreCase = true)) {
                throw IllegalStateException(
                    "Alamat layanan belum diatur pada build aplikasi ini. Masukkan URL layanan terlebih dahulu."
                )
            }
            val request = configure(Request.Builder().url("$currentBase$path")).build()
            client.newCall(request).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val trimmed = raw.trimStart()
                if (trimmed.startsWith("<")) {
                    throw IllegalStateException(
                        "Layanan belum merespons format API yang sesuai (kode ${res.code}). Periksa kembali koneksi Anda."
                    )
                }
                val json = if (trimmed.isNotBlank()) {
                    runCatching { JSONObject(trimmed) }.getOrElse {
                        throw IllegalStateException(
                            "Respons server bukan format JSON (kode ${res.code})."
                        )
                    }
                } else {
                    JSONObject()
                }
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
