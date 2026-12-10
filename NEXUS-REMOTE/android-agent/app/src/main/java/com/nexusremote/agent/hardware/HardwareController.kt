package com.nexusremote.agent.hardware

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.nexusremote.agent.service.NexusDeviceAdminReceiver
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class HardwareController(private val context: Context) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val adminComponent = ComponentName(context, NexusDeviceAdminReceiver::class.java)

    @Volatile
    var flashlightOn: Boolean = false
        private set

    private val baseCriticalPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.providers.settings",
        "com.android.launcher3",
        context.packageName
    )

    fun getDefaultLauncherPackage(): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }

    fun isSystemCriticalPackage(packageName: String): Boolean {
        if (baseCriticalPackages.contains(packageName)) return true
        return packageName == getDefaultLauncherPackage()
    }

    fun setFlashlight(enabled: Boolean): Boolean {
        return runCatching {
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cameraManager.setTorchMode(cameraId, enabled)
            flashlightOn = enabled
            true
        }.getOrDefault(false)
    }

    fun volumeUp(): Int {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_RAISE,
            AudioManager.FLAG_SHOW_UI
        )
        return getVolumePercent()
    }

    fun volumeDown(): Int {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
        return getVolumePercent()
    }

    fun toggleMute(): Boolean {
        val currentlyMuted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
        val direction = if (currentlyMuted) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE
        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        return !currentlyMuted
    }

    fun getVolumePercent(): Int {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((current * 100f) / max).toInt()
    }

    fun isMuted(): Boolean = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)

    fun lockScreen(): Boolean {
        return if (dpm.isAdminActive(adminComponent)) {
            dpm.lockNow()
            true
        } else {
            false
        }
    }

    fun isDeviceOwner(): Boolean = dpm.isDeviceOwnerApp(context.packageName)

    fun setPackagesSuspendedIfDeviceOwner(packages: List<String>, suspended: Boolean): Boolean {
        if (!isDeviceOwner() || packages.isEmpty()) return false
        val safePackages = packages.filterNot { isSystemCriticalPackage(it) }.toTypedArray()
        if (safePackages.isEmpty()) return false
        return runCatching {
            dpm.setPackagesSuspended(adminComponent, safePackages, suspended)
            true
        }.getOrDefault(false)
    }

    fun rebootIfDeviceOwner(): Boolean {
        return if (isDeviceOwner()) {
            dpm.reboot(adminComponent)
            true
        } else {
            false
        }
    }

    fun launchApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    fun getInstalledAppsJson(): JSONArray {
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val arr = JSONArray()
        for (appInfo in packages) {
            if (pm.getLaunchIntentForPackage(appInfo.packageName) == null && !isSystemCriticalPackage(appInfo.packageName)) {
                continue
            }
            val label = pm.getApplicationLabel(appInfo).toString()
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val critical = isSystemCriticalPackage(appInfo.packageName)
            val versionName = runCatching {
                pm.getPackageInfo(appInfo.packageName, 0).versionName ?: "1.0"
            }.getOrDefault("1.0")
            arr.put(
                JSONObject()
                    .put("packageName", appInfo.packageName)
                    .put("name", label)
                    .put("category", if (isSystem) "Sistem" else "Aplikasi")
                    .put("version", versionName)
                    .put("isSystemCritical", critical)
                    .put("iconKey", "app")
            )
        }
        return arr
    }

    fun buildTelemetryJson(): JSONObject {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val networkType = when {
            caps == null -> "Terputus"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Seluler"
            else -> "Terhubung"
        }

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalGb = (stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0))
        val freeGb = (stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0))
        val usedGb = (totalGb - freeGb).coerceAtLeast(0.0)

        return JSONObject()
            .put("type", "device:telemetry")
            .put("batteryLevel", batteryPct)
            .put("isCharging", isCharging)
            .put("networkType", networkType)
            .put("networkName", Build.MODEL)
            .put("storageUsedGb", String.format(Locale.US, "%.1f", usedGb).toDouble())
            .put("storageTotalGb", String.format(Locale.US, "%.1f", totalGb).toDouble())
            .put("flashlightOn", flashlightOn)
            .put("volumeLevel", getVolumePercent())
            .put("isMuted", isMuted())
            .put("isDeviceOwner", isDeviceOwner())
    }
}
