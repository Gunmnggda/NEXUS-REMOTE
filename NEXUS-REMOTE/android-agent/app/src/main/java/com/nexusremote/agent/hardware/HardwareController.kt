package com.nexusremote.agent.hardware

import android.app.ActivityManager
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
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import com.nexusremote.agent.BuildConfig
import com.nexusremote.agent.location.AgentLocationTracker
import com.nexusremote.agent.security.AgentSecureStore
import com.nexusremote.agent.service.NexusAccessibilityService
import com.nexusremote.agent.service.NexusDeviceAdminReceiver
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

class HardwareController(private val context: Context) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val adminComponent = ComponentName(context, NexusDeviceAdminReceiver::class.java)
    private val locationTracker by lazy {
        AgentLocationTracker(context.applicationContext, AgentSecureStore(context.applicationContext))
    }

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

    fun isAccessibilityEnabledInSettings(): Boolean {
        val expected = ComponentName(context, NexusAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }

    fun isAccessibilityServiceReady(): Boolean =
        isAccessibilityEnabledInSettings() && NexusAccessibilityService.instance != null

    fun isIgnoringBatteryOptimizations(): Boolean =
        powerManager.isIgnoringBatteryOptimizations(context.packageName)

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun isAdminActive(): Boolean = dpm.isAdminActive(adminComponent)

    fun isDeviceOwner(): Boolean = dpm.isDeviceOwnerApp(context.packageName)

    fun hasLocationPermission(): Boolean = locationTracker.hasLocationPermission()

    fun hasBackgroundLocationPermission(): Boolean = locationTracker.hasBackgroundLocationPermission()

    fun isGpsEnabled(): Boolean = locationTracker.isGpsProviderEnabled()

    fun isAppLockerEnforcementReady(): Boolean = isDeviceOwner() || isAccessibilityServiceReady()

    fun getEnforcementMode(): String {
        return when {
            isDeviceOwner() -> "DEVICE_OWNER_SUSPEND"
            isAccessibilityServiceReady() -> "ACCESSIBILITY_OVERLAY"
            else -> "NONE"
        }
    }

    fun getAccessibilityStatusReason(): String {
        return when {
            isDeviceOwner() -> "Mode Pemilik Perangkat aktif (pembatasan sistem penuh)"
            isAccessibilityServiceReady() ->
                "Layanan Aksesibilitas aktif (Mode Force Close Otomatis siap menutup aplikasi terkunci)"
            isAccessibilityEnabledInSettings() ->
                "Izin Aksesibilitas aktif di setelan, menunggu pengikatan layanan Android"
            else ->
                "Izin Aksesibilitas belum aktif atau dicabut di perangkat target"
        }
    }

    fun forceClosePackage(packageName: String) {
        if (packageName.isBlank() || isSystemCriticalPackage(packageName)) return
        runCatching {
            activityManager.killBackgroundProcesses(packageName)
        }
        if (isDeviceOwner()) {
            setPackagesSuspendedIfDeviceOwner(listOf(packageName), true)
        }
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
            runCatching {
                dpm.reboot(adminComponent)
                true
            }.getOrDefault(false)
        } else {
            false
        }
    }

    fun launchApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun getAppLabel(packageName: String): String {
        return runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    fun openConnectivitySettings(action: String): Pair<Boolean, String> {
        val launcherContext: Context = NexusAccessibilityService.instance ?: context
        val candidates: List<Intent> = when (action) {
            "OPEN_WIFI_SETTINGS" -> buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_WIFI))
                }
                add(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
            "OPEN_MOBILE_DATA_SETTINGS" -> buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                }
                add(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
                add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            }
            "OPEN_HOTSPOT_SETTINGS" -> listOf(
                Intent().setComponent(
                    ComponentName("com.android.settings", "com.android.settings.TetherSettings")
                ),
                Intent("android.settings.TETHER_SETTINGS"),
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            )
            "OPEN_BLUETOOTH_SETTINGS" -> listOf(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            )
            "OPEN_LOCATION_SETTINGS" -> listOf(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            )
            else -> return false to "Perintah panel konektivitas tidak dikenal"
        }

        val label = when (action) {
            "OPEN_WIFI_SETTINGS" -> "Panel Wi-Fi"
            "OPEN_MOBILE_DATA_SETTINGS" -> "Panel Data Seluler & Internet"
            "OPEN_HOTSPOT_SETTINGS" -> "Setelan Hotspot Seluler"
            "OPEN_BLUETOOTH_SETTINGS" -> "Setelan Bluetooth"
            "OPEN_LOCATION_SETTINGS" -> "Setelan Lokasi"
            else -> "Panel Setelan"
        }

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val launched = runCatching {
                launcherContext.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) {
                return true to "$label dibuka di layar perangkat target untuk konfirmasi"
            }
        }
        return false to "Gagal membuka $label di perangkat target (pastikan izin Aksesibilitas atau Overlay aktif)"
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

        val healthInt = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val batteryHealth = when (healthInt) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Baik"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Panas Berlebih"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Rusak"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Tegangan Berlebih"
            BatteryManager.BATTERY_HEALTH_COLD -> "Terlalu Dingin"
            else -> "Tidak Diketahui"
        }

        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val batteryTempC = if (tempTenths > 0) ((tempTenths / 10.0) * 10.0).roundToInt() / 10.0 else JSONObject.NULL

        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargingSource = when {
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "AC / Adaptor"
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "USB"
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "Nirkabel"
            else -> "Baterai"
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
        val networkAvailable = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val mobileDataActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val networkType = when {
            caps == null -> "Terputus"
            wifiConnected -> "Wi-Fi"
            mobileDataActive -> "Seluler"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Terhubung"
        }
        val networkName = when {
            wifiConnected -> "Wi-Fi"
            mobileDataActive -> "Data Seluler"
            networkAvailable -> "Jaringan Terhubung"
            else -> "Terputus"
        }
        val signalStrengthLevel: Any = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            caps != null &&
            caps.signalStrength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED
        ) {
            val dbm = caps.signalStrength
            when {
                dbm >= -55 -> 4
                dbm >= -70 -> 3
                dbm >= -85 -> 2
                dbm >= -100 -> 1
                else -> 0
            }
        } else {
            JSONObject.NULL
        }

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalGb = stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val availableGb = stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val usedGb = (totalGb - availableGb).coerceAtLeast(0.0)

        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val ramTotalMb = (memInfo.totalMem / (1024L * 1024L)).toInt()
        val ramAvailableMb = (memInfo.availMem / (1024L * 1024L)).toInt()
        val ramUsedMb = (ramTotalMb - ramAvailableMb).coerceAtLeast(0)

        val locSnapshot = locationTracker.getSnapshot()

        return JSONObject()
            .put("type", "device:telemetry")
            .put("manufacturer", Build.MANUFACTURER.replaceFirstChar { it.uppercase(Locale.getDefault()) })
            .put("model", Build.MODEL)
            .put("androidVersion", Build.VERSION.RELEASE)
            .put("sdkVersion", Build.VERSION.SDK_INT)
            .put("uptimeMs", SystemClock.elapsedRealtime())
            .put("agentVersion", BuildConfig.VERSION_NAME)
            .put("batteryLevel", batteryPct)
            .put("isCharging", isCharging)
            .put("batteryHealth", batteryHealth)
            .put("batteryTempC", batteryTempC)
            .put("chargingSource", chargingSource)
            .put("networkType", networkType)
            .put("networkName", networkName)
            .put("networkAvailable", networkAvailable)
            .put("wifiConnected", wifiConnected)
            .put("mobileDataActive", mobileDataActive)
            .put("signalStrengthLevel", signalStrengthLevel)
            .put("storageUsedGb", String.format(Locale.US, "%.1f", usedGb).toDouble())
            .put("storageAvailableGb", String.format(Locale.US, "%.1f", availableGb).toDouble())
            .put("storageTotalGb", String.format(Locale.US, "%.1f", totalGb).toDouble())
            .put("ramTotalMb", ramTotalMb)
            .put("ramAvailableMb", ramAvailableMb)
            .put("ramUsedMb", ramUsedMb)
            .put("flashlightOn", flashlightOn)
            .put("volumeLevel", getVolumePercent())
            .put("isMuted", isMuted())
            .put("isDeviceOwner", isDeviceOwner())
            .put("hasAccessibilityPermission", isAccessibilityServiceReady())
            .put("hasOverlayPermission", canDrawOverlays())
            .put("hasAdminPermission", isAdminActive())
            .put("hasLocationPermission", locSnapshot.hasLocationPermission)
            .put("hasBackgroundLocationPermission", locSnapshot.hasBackgroundLocationPermission)
            .put("gpsEnabled", locSnapshot.gpsEnabled)
            .put("location", locSnapshot.toJson() ?: JSONObject.NULL)
            .put("appLockerActive", isAppLockerEnforcementReady())
            .put("enforcementMode", getEnforcementMode())
            .put("accessibilityStatusReason", getAccessibilityStatusReason())
            .put("activeForegroundApp", NexusAccessibilityService.currentForegroundPackage ?: JSONObject.NULL)
    }
}
