package com.nexusremote.controller.data.remote

import com.nexusremote.controller.data.model.ActiveSessionInfo
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.data.model.TargetAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AuthStatusResponse(
    val needsSetup: Boolean,
    val envConfigured: Boolean
)

class NexusRestClient(private val baseUrl: String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun getAuthStatus(): Result<AuthStatusResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/auth/status")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                if (!res.isSuccessful) error(obj.optString("error", "Gagal memeriksa status server"))
                AuthStatusResponse(
                    needsSetup = obj.optBoolean("needsSetup", false),
                    envConfigured = obj.optBoolean("envConfigured", false)
                )
            }
        }
    }

    suspend fun setupInitialPasscode(passcode: String, label: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("passcode", passcode)
                .put("label", label)
                .toString()
                .toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/auth/setup")
                .post(body)
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                if (!res.isSuccessful) error(obj.optString("error", "Gagal mengatur passcode"))
                obj.getString("token")
            }
        }
    }

    suspend fun login(passcode: String, label: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("passcode", passcode)
                .put("label", label)
                .toString()
                .toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/auth/login")
                .post(body)
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                if (!res.isSuccessful) error(obj.optString("error", "Passcode salah atau login gagal"))
                obj.getString("token")
            }
        }
    }

    suspend fun logout(token: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/auth/logout")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().close()
        }
    }

    suspend fun fetchDevices(token: String): Result<List<DeviceTelemetry>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/devices")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                if (!res.isSuccessful) error(obj.optString("error", "Gagal memuat perangkat"))
                parseDevices(obj.getJSONArray("devices"))
            }
        }
    }

    suspend fun fetchPendingPairings(token: String): Result<List<PairingSession>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/pairing/pending")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                if (!res.isSuccessful) error("Gagal memuat antrean pairing")
                val arr = obj.optJSONArray("pairings") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val p = arr.getJSONObject(i)
                        if (p.optString("status") == "pending_approval") {
                            add(
                                PairingSession(
                                    id = p.getString("id"),
                                    pin = p.getString("pin"),
                                    qrPayload = p.optString("qrPayload"),
                                    status = p.getString("status"),
                                    deviceName = p.optString("deviceName"),
                                    model = p.optString("model"),
                                    androidVersion = p.optString("androidVersion"),
                                    connectionType = p.optString("connectionType")
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    suspend fun createPairing(token: String): Result<PairingSession> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/pairing/create")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                if (!res.isSuccessful) error(obj.optString("error", "Gagal membuat kode pairing"))
                val p = obj.getJSONObject("pairing")
                PairingSession(
                    id = p.getString("id"),
                    pin = p.getString("pin"),
                    qrPayload = p.getString("qrPayload"),
                    status = p.getString("status")
                )
            }
        }
    }

    suspend fun approvePairing(token: String, pairingId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("pairingId", pairingId).toString().toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/pairing/approve")
                .header("Authorization", "Bearer $token")
                .post(body)
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Gagal menyetujui pairing")
            }
        }
    }

    suspend fun rejectPairing(token: String, pairingId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("pairingId", pairingId).toString().toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/pairing/reject")
                .header("Authorization", "Bearer $token")
                .post(body)
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Gagal menolak pairing")
            }
        }
    }

    suspend fun revokeDevice(token: String, deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/devices/$deviceId/revoke")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Gagal mencabut akses perangkat")
            }
        }
    }

    suspend fun sendCommand(
        token: String,
        deviceId: String,
        action: String,
        packages: List<String> = emptyList(),
        packageName: String? = null
    ): Result<DeviceTelemetry> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("action", action)
            if (packages.isNotEmpty()) {
                payload.put("packages", JSONArray(packages))
            }
            if (!packageName.isNullOrBlank()) {
                payload.put("packageName", packageName)
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/devices/$deviceId/command")
                .header("Authorization", "Bearer $token")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                if (!res.isSuccessful) error(obj.optString("error", "Perintah gagal dikirim"))
                parseDevice(obj.getJSONObject("device"))
            }
        }
    }

    suspend fun updateEmergencyPin(token: String, deviceId: String, pin: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("pin", pin).toString().toRequestBody(jsonMedia)
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/devices/$deviceId/emergency-pin")
                    .header("Authorization", "Bearer $token")
                    .post(body)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) error("Gagal memperbarui PIN Darurat")
                }
            }
        }

    suspend fun emergencyDisconnectAll(token: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/sessions/emergency-disconnect")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("Gagal memutuskan sesi darurat")
            }
        }
    }

    suspend fun fetchSessions(token: String): Result<List<ActiveSessionInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/sessions")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                val arr = obj.optJSONArray("sessions") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.getJSONObject(i)
                        add(
                            ActiveSessionInfo(
                                id = s.getString("id"),
                                role = s.getString("role"),
                                label = s.getString("label"),
                                ip = s.optString("ip"),
                                lastSeenAt = s.optString("lastSeenAt"),
                                activeWs = s.optBoolean("activeWs", false),
                                revoked = s.optBoolean("revoked", false)
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun fetchAuditLogs(token: String): Result<List<AuditLogEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/audit-logs")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val obj = JSONObject(res.body?.string().orEmpty())
                val arr = obj.getJSONArray("logs")
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.getJSONObject(i)
                        add(
                            AuditLogEntry(
                                id = item.getString("id"),
                                timestamp = item.getString("timestamp"),
                                actorLabel = item.getString("actorLabel"),
                                action = item.getString("action"),
                                target = item.getString("target"),
                                status = item.getString("status"),
                                details = item.getString("details")
                            )
                        )
                    }
                }
            }
        }
    }

    fun parseDevices(arr: JSONArray): List<DeviceTelemetry> = buildList {
        for (i in 0 until arr.length()) add(parseDevice(arr.getJSONObject(i)))
    }

    fun parseDevice(d: JSONObject): DeviceTelemetry {
        val appsArr = d.optJSONArray("apps") ?: JSONArray()
        val apps = buildList {
            for (i in 0 until appsArr.length()) {
                val a = appsArr.getJSONObject(i)
                add(
                    TargetAppInfo(
                        packageName = a.getString("packageName"),
                        name = a.getString("name"),
                        category = a.optString("category", "Aplikasi"),
                        version = a.optString("version", "1.0"),
                        isSystemCritical = a.optBoolean("isSystemCritical", false),
                        locked = a.optBoolean("locked", false),
                        lockedAt = a.optString("lockedAt").takeIf { it.isNotBlank() && it != "null" },
                        lockedBy = a.optString("lockedBy").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
        return DeviceTelemetry(
            id = d.getString("id"),
            name = d.getString("name"),
            model = d.getString("model"),
            androidVersion = d.getString("androidVersion"),
            online = d.optBoolean("online", false),
            connectionType = d.optString("connectionType", "internet"),
            batteryLevel = d.optInt("batteryLevel", 0),
            isCharging = d.optBoolean("isCharging", false),
            networkType = d.optString("networkType", "Offline"),
            networkName = d.optString("networkName", "Tidak Diketahui"),
            storageUsedGb = d.optDouble("storageUsedGb", 0.0),
            storageTotalGb = d.optDouble("storageTotalGb", 0.0),
            flashlightOn = d.optBoolean("flashlightOn", false),
            volumeLevel = d.optInt("volumeLevel", 50),
            isMuted = d.optBoolean("isMuted", false),
            screenLocked = d.optBoolean("screenLocked", false),
            isDeviceOwner = d.optBoolean("isDeviceOwner", false),
            hasAccessibilityPermission = d.optBoolean("hasAccessibilityPermission", false),
            emergencyPinConfigured = d.optBoolean("emergencyPinConfigured", false),
            apps = apps
        )
    }
}
