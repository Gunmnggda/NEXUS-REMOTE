package com.nexusremote.controller.data.model

import androidx.compose.ui.graphics.ImageBitmap

data class AuthStatus(
    val needsSetup: Boolean,
    val envConfigured: Boolean,
    val authenticated: Boolean,
    val sessionId: String?
)

enum class AppLockStatus(val raw: String) {
    UNLOCKED("UNLOCKED"),
    LOCK_PENDING("LOCK_PENDING"),
    LOCKED_CONFIRMED("LOCKED_CONFIRMED"),
    LOCK_FAILED("LOCK_FAILED");

    companion object {
        fun fromRaw(raw: String?, lockedFallback: Boolean): AppLockStatus = when (raw) {
            "LOCK_PENDING" -> LOCK_PENDING
            "LOCKED_CONFIRMED" -> LOCKED_CONFIRMED
            "LOCK_FAILED" -> LOCK_FAILED
            "UNLOCKED" -> UNLOCKED
            else -> if (lockedFallback) LOCKED_CONFIRMED else UNLOCKED
        }
    }
}

data class InstalledApp(
    val packageName: String,
    val name: String,
    val category: String,
    val version: String,
    val isSystemCritical: Boolean,
    val locked: Boolean,
    val lockStatus: AppLockStatus = if (locked) AppLockStatus.LOCKED_CONFIRMED else AppLockStatus.UNLOCKED,
    val lockMode: String? = null,
    val lockError: String? = null,
    val lockedAt: String? = null,
    val lockedBy: String? = null
)

data class TelemetryHistoryPoint(
    val timestamp: Long,
    val batteryLevel: Int,
    val isCharging: Boolean,
    val storageUsedGb: Double,
    val storageTotalGb: Double,
    val ramUsedMb: Int,
    val ramTotalMb: Int,
    val online: Boolean,
    val networkType: String
)

data class CommandFeedback(
    val action: String,
    val success: Boolean,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class DeviceLocationInfo(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double? = null,
    val altitude: Double? = null,
    val speedMps: Double? = null,
    val bearing: Double? = null,
    val provider: String = "gps",
    val updatedAt: String = ""
)

data class LocationHistoryPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double? = null,
    val timestamp: String = ""
)

data class GeofenceZone(
    val id: String,
    val deviceId: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int,
    val enabled: Boolean = true,
    val alertOnEnter: Boolean = true,
    val alertOnExit: Boolean = true,
    val lastStatus: String = "UNKNOWN",
    val lastTriggeredAt: String? = null,
    val createdAt: String = ""
)

data class DeviceTelemetry(
    val id: String,
    val name: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkVersion: Int,
    val uptimeMs: Long,
    val agentVersion: String,
    val online: Boolean,
    val connectionType: String,
    val batteryLevel: Int,
    val isCharging: Boolean,
    val batteryHealth: String,
    val batteryTempC: Double?,
    val chargingSource: String,
    val networkType: String,
    val networkName: String,
    val wifiConnected: Boolean,
    val mobileDataActive: Boolean,
    val signalStrengthLevel: Int?,
    val networkAvailable: Boolean,
    val storageUsedGb: Double,
    val storageAvailableGb: Double,
    val storageTotalGb: Double,
    val ramTotalMb: Int,
    val ramAvailableMb: Int,
    val ramUsedMb: Int,
    val flashlightOn: Boolean,
    val volumeLevel: Int,
    val isMuted: Boolean,
    val screenLocked: Boolean,
    val isDeviceOwner: Boolean,
    val hasAccessibilityPermission: Boolean,
    val hasOverlayPermission: Boolean,
    val hasAdminPermission: Boolean,
    val hasLocationPermission: Boolean = false,
    val hasBackgroundLocationPermission: Boolean = false,
    val gpsEnabled: Boolean = false,
    val location: DeviceLocationInfo? = null,
    val locationHistory: List<LocationHistoryPoint> = emptyList(),
    val geofences: List<GeofenceZone> = emptyList(),
    val appLockerActive: Boolean,
    val enforcementMode: String,
    val accessibilityStatusReason: String?,
    val activeForegroundApp: String?,
    val emergencyPinConfigured: Boolean,
    val pinFailedAttempts: Int,
    val pinLockoutUntil: Long?,
    val lastConnectedAt: String?,
    val lastSyncAt: String?,
    val lastHeartbeatAt: String?,
    val reconnectRequestedAt: String? = null,
    val monitoringHistory: List<TelemetryHistoryPoint>,
    val apps: List<InstalledApp>
)

data class PairingSession(
    val id: String,
    val pin: String,
    val qrPayload: String,
    val status: String,
    val deviceName: String? = null,
    val model: String? = null,
    val androidVersion: String? = null,
    val connectionType: String? = null
)

data class ActiveSessionInfo(
    val id: String,
    val role: String,
    val label: String,
    val deviceId: String?,
    val ip: String,
    val lastSeenAt: String,
    val activeWs: Boolean,
    val revoked: Boolean
)

data class AuditLogEntry(
    val id: String,
    val timestamp: String,
    val actorType: String,
    val actorLabel: String,
    val deviceId: String?,
    val action: String,
    val target: String,
    val status: String,
    val details: String
)

data class UserAccountInfo(
    val id: String,
    val name: String,
    val role: String,
    val createdAt: String,
    val lastLoginAt: String? = null
)

enum class QualityTier(
    val label: String,
    val maxFps: Int,
    val maxBitrateKbps: Int,
    val scaleDownBy: Double
) {
    AUTO("Otomatis", 30, 2400, 1.0),
    HIGH("HIGH", 30, 2400, 1.0),
    BALANCED("BALANCED", 24, 1150, 1.25),
    LOW("LOW", 15, 480, 1.75)
}

enum class LiveSessionStatus(val label: String) {
    IDLE("Siaga"),
    CONNECTING("Menghubungkan..."),
    WAITING_APPROVAL("Menunggu Persetujuan Target"),
    CONNECTED("Terhubung"),
    STREAMING("Live Aktif"),
    RECONNECTING("Menghubungkan Ulang..."),
    DISCONNECTED("Terputus"),
    STOPPED("Dihentikan"),
    REJECTED("Ditolak Target"),
    ERROR("Gagal")
}

enum class ConnectionPathMode(val label: String) {
    DETECTING("Mendeteksi Jalur..."),
    DIRECT_LAN("Wi-Fi Lokal (Direct LAN)"),
    DIRECT_P2P("Internet (Direct WebRTC)"),
    TURN_RELAY("Internet (TURN Relay)"),
    RELAY_WS("Internet (Relay Server)")
}

enum class RemoteInputMode(val label: String) {
    TAP("Mode Ketuk"),
    SWIPE("Mode Geser")
}

data class LiveStreamStats(
    val qualityTier: String = "HIGH",
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val bitrateKbps: Int = 0,
    val rttMs: Int = 0,
    val jitterMs: Double = 0.0,
    val packetLossPct: Double = 0.0,
    val framesDropped: Long = 0L,
    val connectionQuality: String = "Menganalisis"
)

data class LiveSessionState(
    val sessionId: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val status: LiveSessionStatus = LiveSessionStatus.IDLE,
    val screenApproved: Boolean = false,
    val controlApproved: Boolean = false,
    val requestedRemoteControl: Boolean = false,
    val controlToken: String? = null,
    val expiresAt: Long = 0L,
    val connectionMode: ConnectionPathMode = ConnectionPathMode.DETECTING,
    val lanProbeVerified: Boolean = false,
    val webrtcVideoActive: Boolean = false,
    val relayFrame: ImageBitmap? = null,
    val qualityPreference: QualityTier = QualityTier.AUTO,
    val activeQualityTier: QualityTier = QualityTier.HIGH,
    val inputMode: RemoteInputMode = RemoteInputMode.TAP,
    val isFullscreen: Boolean = false,
    val stats: LiveStreamStats = LiveStreamStats(),
    val statusDetail: String? = null,
    val lastControlFeedback: String? = null,
    val iceServersJson: String = "[]"
)

object NexusIdText {
    fun actionLabel(action: String): String = when (action) {
        "LOCK_APPS", "APPS_LOCKED", "APPS_LOCK_REQUESTED" -> "Permintaan Kunci Aplikasi"
        "APPS_LOCKED_PENDING" -> "Kunci Aplikasi Tertunda"
        "APPS_LOCKED_CONFIRMED" -> "Aplikasi Terkunci (Terkonfirmasi)"
        "APPS_LOCKED_FAILED", "APPS_LOCK_FAILED" -> "Gagal Mengunci Aplikasi"
        "ACCESSIBILITY_REVOKED" -> "Izin Aksesibilitas Dicabut"
        "UNLOCK_APPS", "REMOTE_UNLOCK_APPS" -> "Buka Kunci Jarak Jauh"
        "LOCK_APPS_BLOCKED" -> "Penguncian Sistem Diblokir"
        "EMERGENCY_PIN_UNLOCK" -> "Buka Kunci via PIN Darurat"
        "EMERGENCY_PIN_OFFLINE_UNLOCK" -> "Buka Kunci Offline via PIN Darurat"
        "EMERGENCY_PIN_FAILED", "EMERGENCY_PIN_FAILED_OFFLINE" -> "PIN Darurat Gagal"
        "EMERGENCY_PIN_UPDATED" -> "PIN Darurat Diperbarui"
        "PAIRING_REQUESTED" -> "Permintaan Pemasangan Perangkat"
        "PAIRING_APPROVED" -> "Pemasangan Perangkat Disetujui"
        "PAIRING_REJECTED" -> "Pemasangan Perangkat Ditolak"
        "DEVICE_REVOKED" -> "Akses Perangkat Dicabut"
        "EMERGENCY_DISCONNECT" -> "Putus Koneksi Darurat"
        "CONTROLLER_LOGIN" -> "Login Pengendali"
        "CONTROLLER_LOGIN_FAILED" -> "Login Pengendali Gagal"
        "ADMIN_PASSCODE_CLAIMED" -> "Sandi Pengendali Dibuat"
        "USER_CREATED" -> "Tambah Pengguna Baru"
        "USER_REGISTERED" -> "Pendaftaran Akun Baru"
        "USER_PIN_UPDATED" -> "Perbarui Kata Sandi"
        "USER_ROLE_UPDATED" -> "Perbarui Peran Pengguna"
        "USER_DELETED" -> "Hapus Pengguna"
        "FLASHLIGHT_ON" -> "Nyalakan Senter"
        "FLASHLIGHT_OFF" -> "Matikan Senter"
        "VOLUME_UP" -> "Naikkan Volume"
        "VOLUME_DOWN" -> "Turunkan Volume"
        "VOLUME_MUTE" -> "Bisukan / Bunyikan Audio"
        "LOCK_SCREEN" -> "Kunci Layar"
        "RESTART_DEVICE" -> "Mulai Ulang Perangkat"
        "SHUTDOWN_DEVICE" -> "Matikan Perangkat"
        "LAUNCH_APP" -> "Buka Aplikasi"
        "REQUEST_TELEMETRY" -> "Segarkan Telemetri"
        "OPEN_WIFI_SETTINGS" -> "Panel Wi-Fi"
        "OPEN_MOBILE_DATA_SETTINGS" -> "Panel Data Seluler"
        "OPEN_HOTSPOT_SETTINGS" -> "Setelan Hotspot Seluler"
        "OPEN_BLUETOOTH_SETTINGS" -> "Setelan Bluetooth"
        "OPEN_LOCATION_SETTINGS" -> "Setelan Lokasi"
        "REQUEST_GPS_LOCATION" -> "Segarkan Lokasi GPS"
        "GEOFENCE_ENTER" -> "Masuk Zona Geofence"
        "GEOFENCE_EXIT" -> "Keluar Zona Geofence"
        "GEOFENCE_CREATED" -> "Zona Geofence Dibuat"
        "GEOFENCE_UPDATED" -> "Zona Geofence Diperbarui"
        "GEOFENCE_DELETED" -> "Zona Geofence Dihapus"
        "LIVE_SCREEN_REQUESTED" -> "Permintaan Live Screen"
        "LIVE_SCREEN_APPROVED" -> "Persetujuan Live Screen"
        "LIVE_SCREEN_REJECTED" -> "Live Screen Ditolak"
        "LIVE_SCREEN_STARTED" -> "Live Screen Dimulai"
        "LIVE_SCREEN_STOPPED" -> "Live Screen Dihentikan"
        "LIVE_CONTROL_DENIED" -> "Kendali Layar Ditolak"
        "LIVE_PERMISSION_REVOKED" -> "Izin Kendali Dicabut"
        "LIVE_REPLAY_BLOCKED" -> "Replay Kendali Diblokir"
        "DEVICE_RECONNECT_REQUESTED" -> "Permintaan Sambung Ulang"
        else -> action
    }

    fun lockStatusLabel(status: AppLockStatus): String = when (status) {
        AppLockStatus.LOCKED_CONFIRMED -> "Terkunci · Terkonfirmasi"
        AppLockStatus.LOCK_PENDING -> "Menunggu Konfirmasi Agen"
        AppLockStatus.LOCK_FAILED -> "Gagal Mengunci"
        AppLockStatus.UNLOCKED -> "Terbuka"
    }

    fun lockModeLabel(mode: String?): String = when (mode) {
        "DEVICE_OWNER_SUSPEND" -> "Mode Pemilik Perangkat"
        "ACCESSIBILITY_OVERLAY", "ACCESSIBILITY_FORCE_CLOSE" -> "Mode Normal (Force Close Otomatis)"
        else -> "Penghalang Belum Aktif"
    }

    fun auditStatusLabel(status: String): String = when (status.lowercase()) {
        "success" -> "BERHASIL"
        "pending" -> "TERTUNDA"
        "failed" -> "GAGAL"
        "blocked" -> "DIBLOKIR"
        "denied" -> "DITOLAK"
        else -> status.uppercase()
    }

    fun actorLabel(label: String): String = when {
        label == "Controller" -> "Pengendali"
        label.startsWith("Device Owner (") -> label.replaceFirst("Device Owner (", "Pemilik Perangkat (")
        else -> label
    }

    fun networkTypeLabel(type: String): String = when (type) {
        "Offline" -> "Terputus"
        "Online" -> "Terhubung"
        else -> type
    }

    fun auditDetails(details: String): String = when {
        details == "Blocked attempt to lock system-critical packages" ->
            "Upaya mengunci aplikasi sistem penting diblokir"
        details == "Updated Emergency PIN hashes and synced to Agent" ->
            "Hash PIN Darurat diperbarui dan disinkronkan ke Agen"
        details == "Owner Emergency PIN verified; unlocked app access only" ->
            "PIN Darurat Pemilik terverifikasi; hanya akses aplikasi yang dibuka"
        details.startsWith("Delivered=true") ->
            "Perintah terkirim langsung ke Agen"
        details.startsWith("Delivered=false") ->
            "Kebijakan disimpan; akan disinkronkan saat Agen aktif"
        details.startsWith("Approved pairing for ") ->
            "Menyetujui pemasangan untuk " + details.removePrefix("Approved pairing for ")
        details.endsWith(" requested pairing approval") ->
            details.removeSuffix(" requested pairing approval") + " meminta persetujuan pemasangan"
        details.startsWith("Synced ") && details.contains("offline Emergency PIN") ->
            "Menyinkronkan pembukaan kunci offline via PIN Darurat"
        details.startsWith("Failed Owner Emergency PIN attempt") ->
            details.replace("Failed Owner Emergency PIN attempt", "Percobaan PIN Darurat Pemilik gagal")
        else -> details
    }

    fun serverError(raw: String?, fallback: String = "Terjadi kesalahan komunikasi dengan server."): String {
        val msg = raw?.trim().orEmpty()
        if (msg.isBlank()) return fallback
        return when {
            msg == "Authentication required" -> "Autentikasi diperlukan."
            msg == "Invalid or expired session" -> "Sesi tidak valid atau sudah kedaluwarsa."
            msg == "Controller passcode already configured" -> "Sandi Pengendali sudah dikonfigurasi."
            msg == "Passcode minimum 6 characters" -> "Kata sandi minimal 6 karakter."
            msg == "Initial setup required" -> "Pengaturan awal diperlukan."
            msg == "Invalid passcode" -> "Nama pengguna atau kata sandi salah."
            msg == "Invalid or expired pairing PIN" -> "PIN pemasangan tidak valid atau sudah kedaluwarsa."
            msg == "Owner Emergency PIN must be 6 to 8 digits" -> "PIN Darurat Pemilik harus 6 sampai 8 digit angka."
            msg == "Pending pairing request not found" -> "Permintaan pemasangan tidak ditemukan."
            msg == "Device not found" -> "Perangkat target tidak ditemukan."
            msg.startsWith("Cannot lock system-critical packages") ->
                "Tidak dapat mengunci aplikasi sistem penting."
            msg.startsWith("Target device is offline") ->
                "Perangkat target sedang terputus. Hubungkan Agen sebelum mengirim perintah langsung."
            msg == "Emergency PIN must be 6-8 numeric digits" ->
                "PIN Darurat harus terdiri dari 6–8 digit angka."
            else -> msg
        }
    }
}
