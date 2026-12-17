package com.nexusremote.agent.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class AgentSecureStore(context: Context) {
    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        prefs = EncryptedSharedPreferences.create(
            context,
            "nexus_agent_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var deviceId: String?
        get() = prefs.getString("device_id", null)
        set(value) = prefs.edit().putString("device_id", value).apply()

    var agentToken: String?
        get() = prefs.getString("agent_token", null)
        set(value) = prefs.edit().putString("agent_token", value).apply()

    var serverBaseUrl: String?
        get() = prefs.getString("server_base_url", null)
        set(value) = prefs.edit().putString("server_base_url", value).apply()

    var lastEnforcementMode: String
        get() = prefs.getString("last_enforcement_mode", "NONE") ?: "NONE"
        set(value) = prefs.edit().putString("last_enforcement_mode", value).apply()

    var lastEnforcementError: String?
        get() = prefs.getString("last_enforcement_error", null)
        set(value) = prefs.edit().putString("last_enforcement_error", value).apply()

    var lastLockSyncAt: Long
        get() = prefs.getLong("last_lock_sync_at", 0L)
        set(value) = prefs.edit().putLong("last_lock_sync_at", value).apply()

    var permissionsSetupDone: Boolean
        get() = prefs.getBoolean("permissions_setup_done", false)
        set(value) = prefs.edit().putBoolean("permissions_setup_done", value).apply()

    var promptedRuntimePerms: Boolean
        get() = prefs.getBoolean("prompted_runtime_perms", false)
        set(value) = prefs.edit().putBoolean("prompted_runtime_perms", value).apply()

    var promptedBgLocation: Boolean
        get() = prefs.getBoolean("prompted_bg_location", false)
        set(value) = prefs.edit().putBoolean("prompted_bg_location", value).apply()

    var promptedAccessibility: Boolean
        get() = prefs.getBoolean("prompted_accessibility", false)
        set(value) = prefs.edit().putBoolean("prompted_accessibility", value).apply()

    var promptedBatteryOpt: Boolean
        get() = prefs.getBoolean("prompted_battery_opt", false)
        set(value) = prefs.edit().putBoolean("prompted_battery_opt", value).apply()

    var promptedOverlay: Boolean
        get() = prefs.getBoolean("prompted_overlay", false)
        set(value) = prefs.edit().putBoolean("prompted_overlay", value).apply()

    var promptedAdmin: Boolean
        get() = prefs.getBoolean("prompted_admin", false)
        set(value) = prefs.edit().putBoolean("prompted_admin", value).apply()

    var promptedLiveProjection: Boolean
        get() = prefs.getBoolean("prompted_live_projection", false)
        set(value) = prefs.edit().putBoolean("prompted_live_projection", value).apply()

    var liveScreenAlwaysAllowed: Boolean
        get() = prefs.getBoolean("live_screen_always_allowed", false)
        set(value) = prefs.edit().putBoolean("live_screen_always_allowed", value).apply()

    var liveControlAlwaysAllowed: Boolean
        get() = prefs.getBoolean("live_control_always_allowed", false)
        set(value) = prefs.edit().putBoolean("live_control_always_allowed", value).apply()

    var agentThemeStyle: String
        get() {
            if (prefs.getInt("agent_theme_schema", 1) < 3) {
                val existing = prefs.getString("agent_theme_style", null)
                val migrated = when (existing?.uppercase()) {
                    "KACA_GELAP_ANIME" -> "KACA_GELAP_ANIME"
                    "KACA_CAIR_BENING", "AURORA_BIRU", "SIAN_ELEKTRIK" -> "KACA_CAIR_BENING"
                    else -> "KACA_BENING"
                }
                prefs.edit()
                    .putString("agent_theme_style", migrated)
                    .putFloat("agent_glass_transparency", 0.85f)
                    .putFloat("agent_border_opacity", 0.40f)
                    .putInt("agent_theme_schema", 3)
                    .apply()
            }
            val current = prefs.getString("agent_theme_style", "KACA_BENING") ?: "KACA_BENING"
            return when (current.uppercase()) {
                "KACA_GELAP_ANIME",
                "KACA_BENING",
                "KACA_CAIR_BENING",
                "DETEKTIF_CONAN_KOMIK",
                "SAITAMA_KOMIK",
                "PUTRI_PITA_MERAH" -> current.uppercase()
                else -> "KACA_BENING"
            }
        }
        set(value) = prefs.edit().putInt("agent_theme_schema", 3).putString("agent_theme_style", value).apply()

    var agentGlassTransparency: Float
        get() = prefs.getFloat("agent_glass_transparency", 0.82f).coerceIn(0.15f, 0.95f)
        set(value) = prefs.edit().putFloat("agent_glass_transparency", value.coerceIn(0.15f, 0.95f)).apply()

    var agentGlassBlur: Float
        get() = prefs.getFloat("agent_glass_blur", 24f).coerceIn(0f, 36f)
        set(value) = prefs.edit().putFloat("agent_glass_blur", value.coerceIn(0f, 36f)).apply()

    var agentBorderOpacity: Float
        get() = prefs.getFloat("agent_border_opacity", 0.36f).coerceIn(0.08f, 0.68f)
        set(value) = prefs.edit().putFloat("agent_border_opacity", value.coerceIn(0.08f, 0.68f)).apply()

    var agentGlowIntensity: Float
        get() = prefs.getFloat("agent_glow_intensity", 0.60f).coerceIn(0f, 1f)
        set(value) = prefs.edit().putFloat("agent_glow_intensity", value.coerceIn(0f, 1f)).apply()

    var agentGlassRadius: Float
        get() = prefs.getFloat("agent_glass_radius", 24f).coerceIn(12f, 32f)
        set(value) = prefs.edit().putFloat("agent_glass_radius", value.coerceIn(12f, 32f)).apply()

    fun getGeofencesJson(): String = prefs.getString("synced_geofences_json", "[]") ?: "[]"

    fun setGeofencesJson(rawJson: String) {
        prefs.edit().putString("synced_geofences_json", rawJson).apply()
    }

    fun getGeofenceStatusMap(): MutableMap<String, String> {
        val raw = prefs.getString("geofence_status_map", "{}") ?: "{}"
        val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        val out = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optString(k, "UNKNOWN")
        }
        return out
    }

    fun saveGeofenceStatusMap(map: Map<String, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("geofence_status_map", obj.toString()).apply()
    }

    fun getLastLocationJson(): JSONObject? {
        val raw = prefs.getString("last_location_json", null) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    fun saveLastLocationJson(obj: JSONObject) {
        prefs.edit().putString("last_location_json", obj.toString()).apply()
    }

    fun getLockedPackages(): Set<String> {
        val raw = prefs.getString("locked_packages", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return buildSet {
            for (i in 0 until arr.length()) add(arr.getString(i))
        }
    }

    fun isPackageLocked(packageName: String): Boolean = getLockedPackages().contains(packageName)

    fun setLockedPackages(packages: Set<String>) {
        val arr = JSONArray(packages.toList())
        prefs.edit()
            .putString("locked_packages", arr.toString())
            .putLong("last_lock_sync_at", System.currentTimeMillis())
            .apply()
    }

    fun lockPackages(packages: Collection<String>) {
        val current = getLockedPackages().toMutableSet()
        current.addAll(packages)
        setLockedPackages(current)
    }

    fun unlockPackages(packages: Collection<String>) {
        val current = getLockedPackages().toMutableSet()
        current.removeAll(packages.toSet())
        setLockedPackages(current)
    }

    fun queuePendingOfflineUnlock(packageName: String) {
        val current = getPendingOfflineUnlocks().toMutableList()
        current.add(
            JSONObject()
                .put("packageName", packageName)
                .put("timestamp", System.currentTimeMillis())
        )
        prefs.edit().putString("pending_offline_unlocks", JSONArray(current).toString()).apply()
    }

    fun getPendingOfflineUnlocks(): List<JSONObject> {
        val raw = prefs.getString("pending_offline_unlocks", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return List(arr.length()) { i -> arr.getJSONObject(i) }
    }

    fun clearPendingOfflineUnlocks() {
        prefs.edit().remove("pending_offline_unlocks").apply()
    }

    fun setOfflineEmergencyPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin, salt)
        prefs.edit()
            .putString("emergency_salt_b64", android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP))
            .putString("emergency_hash_b64", android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP))
            .putInt("pin_failed_attempts", 0)
            .putLong("pin_lockout_until", 0L)
            .apply()
    }

    fun saveSyncedEmergencyPinHash(saltB64: String?, hashB64: String?) {
        if (saltB64.isNullOrBlank() || hashB64.isNullOrBlank()) return
        prefs.edit()
            .putString("emergency_salt_b64", saltB64)
            .putString("emergency_hash_b64", hashB64)
            .putInt("pin_failed_attempts", 0)
            .putLong("pin_lockout_until", 0L)
            .apply()
    }

    fun hasEmergencyPin(): Boolean =
        !prefs.getString("emergency_hash_b64", null).isNullOrBlank()

    sealed class PinCheckResult {
        object Success : PinCheckResult()
        data class Invalid(val remainingAttempts: Int) : PinCheckResult()
        data class LockedOut(val secondsRemaining: Long) : PinCheckResult()
        object NotConfigured : PinCheckResult()
    }

    fun verifyEmergencyPinOffline(pin: String): PinCheckResult {
        val saltB64 = prefs.getString("emergency_salt_b64", null)
        val hashB64 = prefs.getString("emergency_hash_b64", null)
        if (saltB64.isNullOrBlank() || hashB64.isNullOrBlank()) {
            return PinCheckResult.NotConfigured
        }

        val now = System.currentTimeMillis()
        val lockoutUntil = prefs.getLong("pin_lockout_until", 0L)
        if (lockoutUntil > now) {
            return PinCheckResult.LockedOut(((lockoutUntil - now) / 1000L).coerceAtLeast(1L))
        }

        val salt = android.util.Base64.decode(saltB64, android.util.Base64.NO_WRAP)
        val expected = android.util.Base64.decode(hashB64, android.util.Base64.NO_WRAP)
        val actual = pbkdf2(pin, salt)

        return if (MessageDigest.isEqual(expected, actual)) {
            prefs.edit().putInt("pin_failed_attempts", 0).putLong("pin_lockout_until", 0L).apply()
            PinCheckResult.Success
        } else {
            val fails = prefs.getInt("pin_failed_attempts", 0) + 1
            if (fails >= 5) {
                val until = now + 5 * 60 * 1000L
                prefs.edit().putInt("pin_failed_attempts", fails).putLong("pin_lockout_until", until).apply()
                PinCheckResult.LockedOut(300L)
            } else {
                prefs.edit().putInt("pin_failed_attempts", fails).apply()
                PinCheckResult.Invalid(5 - fails)
            }
        }
    }

    fun appendOfflineAudit(action: String, details: String) {
        val raw = prefs.getString("offline_audit", "[]") ?: "[]"
        val arr = JSONArray(raw)
        arr.put("${System.currentTimeMillis()}|$action|$details")
        prefs.edit().putString("offline_audit", arr.toString()).apply()
    }

    fun getOfflineAudits(): List<String> {
        val raw = prefs.getString("offline_audit", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return List(arr.length()) { i -> arr.getString(i) }
    }

    fun clearOfflineAudits() {
        prefs.edit().remove("offline_audit").apply()
    }

    fun clearCredentials() {
        prefs.edit()
            .remove("device_id")
            .remove("agent_token")
            .apply()
    }

    data class AgentActivityItem(
        val id: String,
        val timestamp: Long,
        val title: String,
        val details: String,
        val isAlert: Boolean
    )

    fun addActivityLog(title: String, details: String, isAlert: Boolean = false) {
        val raw = prefs.getString("agent_activity_logs", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val next = JSONArray()
        next.put(
            JSONObject()
                .put("id", "${System.currentTimeMillis()}_${arr.length()}")
                .put("timestamp", System.currentTimeMillis())
                .put("title", title)
                .put("details", details)
                .put("isAlert", isAlert)
        )
        val keep = minOf(arr.length(), 19)
        for (i in 0 until keep) {
            next.put(arr.getJSONObject(i))
        }
        prefs.edit().putString("agent_activity_logs", next.toString()).apply()
    }

    fun getActivityLogs(): List<AgentActivityItem> {
        val raw = prefs.getString("agent_activity_logs", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        return List(arr.length()) { idx ->
            val obj = arr.getJSONObject(idx)
            AgentActivityItem(
                id = obj.optString("id", idx.toString()),
                timestamp = obj.optLong("timestamp", 0L),
                title = obj.optString("title", "Aktivitas"),
                details = obj.optString("details", ""),
                isAlert = obj.optBoolean("isAlert", false)
            )
        }
    }

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
}
