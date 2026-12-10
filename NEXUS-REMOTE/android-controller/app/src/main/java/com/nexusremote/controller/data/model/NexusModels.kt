package com.nexusremote.controller.data.model

data class TargetAppInfo(
    val packageName: String,
    val name: String,
    val category: String,
    val version: String,
    val isSystemCritical: Boolean,
    val locked: Boolean,
    val lockedAt: String? = null,
    val lockedBy: String? = null
)

data class DeviceTelemetry(
    val id: String,
    val name: String,
    val model: String,
    val androidVersion: String,
    val online: Boolean,
    val connectionType: String,
    val batteryLevel: Int,
    val isCharging: Boolean,
    val networkType: String,
    val networkName: String,
    val storageUsedGb: Double,
    val storageTotalGb: Double,
    val flashlightOn: Boolean,
    val volumeLevel: Int,
    val isMuted: Boolean,
    val screenLocked: Boolean,
    val isDeviceOwner: Boolean,
    val hasAccessibilityPermission: Boolean,
    val emergencyPinConfigured: Boolean,
    val apps: List<TargetAppInfo>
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

data class AuditLogEntry(
    val id: String,
    val timestamp: String,
    val actorLabel: String,
    val action: String,
    val target: String,
    val status: String,
    val details: String
)

data class ActiveSessionInfo(
    val id: String,
    val role: String,
    val label: String,
    val ip: String,
    val lastSeenAt: String,
    val activeWs: Boolean,
    val revoked: Boolean
)
