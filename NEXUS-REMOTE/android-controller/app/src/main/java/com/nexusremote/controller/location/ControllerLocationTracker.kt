package com.nexusremote.controller.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

data class ControllerLocationSnapshot(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val provider: String? = null,
    val updatedAtMs: Long = 0L,
    val hasPermission: Boolean = false,
    val providerEnabled: Boolean = false
)

data class TargetDistanceMetrics(
    val distanceMeters: Float,
    val bearingDegrees: Float,
    val compassLabel: String,
    val formattedDistance: String
)

class ControllerLocationTracker(context: Context) {
    private val appCtx = context.applicationContext
    private val locationManager = appCtx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var activeListener: LocationListenerCompat? = null

    @Volatile
    private var lastBestLocation: Location? = null

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isLocationEnabled(): Boolean {
        return runCatching {
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) ||
                locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun getCurrentSnapshot(): ControllerLocationSnapshot {
        val hasPerm = hasLocationPermission()
        val enabled = isLocationEnabled()
        var best = lastBestLocation
        if (hasPerm) {
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
                add(LocationManager.GPS_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.PASSIVE_PROVIDER)
            }
            for (provider in providers) {
                val candidate = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull() ?: continue
                if (best == null || isBetterLocation(candidate, best)) {
                    best = candidate
                }
            }
            lastBestLocation = best
        }
        return if (best != null && hasPerm) {
            fromLocation(best, hasPerm, enabled)
        } else {
            ControllerLocationSnapshot(
                hasPermission = hasPerm,
                providerEnabled = enabled
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startTracking(onUpdate: (ControllerLocationSnapshot) -> Unit) {
        onUpdate(getCurrentSnapshot())
        if (!hasLocationPermission()) return
        stopTracking()

        val listener = LocationListenerCompat { location ->
            val currentBest = lastBestLocation
            if (currentBest == null || isBetterLocation(location, currentBest)) {
                lastBestLocation = location
            }
            val chosen = lastBestLocation ?: location
            onUpdate(fromLocation(chosen, hasLocationPermission(), isLocationEnabled()))
        }
        activeListener = listener

        mainHandler.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    if (locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                        locationManager.requestLocationUpdates(
                            LocationManager.FUSED_PROVIDER,
                            5_000L,
                            0f,
                            listener,
                            Looper.getMainLooper()
                        )
                    }
                }
            }
            runCatching {
                if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        5_000L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                }
            }
            runCatching {
                if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    locationManager.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        5_000L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                }
            }
            runCatching {
                locationManager.requestLocationUpdates(
                    LocationManager.PASSIVE_PROVIDER,
                    12_000L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
            }
        }

        requestSingleRefresh(onUpdate)
    }

    fun stopTracking() {
        val listener = activeListener ?: return
        activeListener = null
        mainHandler.post {
            runCatching { locationManager.removeUpdates(listener) }
        }
    }

    @SuppressLint("MissingPermission")
    fun requestSingleRefresh(onUpdate: (ControllerLocationSnapshot) -> Unit) {
        if (!hasLocationPermission()) {
            onUpdate(getCurrentSnapshot())
            return
        }
        mainHandler.post {
            val enabledProviders = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching { locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
                ) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                if (runCatching { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.GPS_PROVIDER)
                }
                if (runCatching { locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
            }
            if (enabledProviders.isEmpty()) {
                onUpdate(getCurrentSnapshot())
                return@post
            }

            val completed = AtomicBoolean(false)
            val legacyListeners = mutableListOf<LocationListenerCompat>()

            fun deliver(loc: Location?) {
                if (loc != null) {
                    val currentBest = lastBestLocation
                    if (currentBest == null || isBetterLocation(loc, currentBest)) {
                        lastBestLocation = loc
                    }
                    val chosen = lastBestLocation ?: loc
                    if (completed.compareAndSet(false, true)) {
                        legacyListeners.forEach { l -> runCatching { locationManager.removeUpdates(l) } }
                    }
                    onUpdate(fromLocation(chosen, hasLocationPermission(), isLocationEnabled()))
                }
            }

            val timeoutRunnable = Runnable {
                if (completed.compareAndSet(false, true)) {
                    legacyListeners.forEach { l -> runCatching { locationManager.removeUpdates(l) } }
                    onUpdate(getCurrentSnapshot())
                }
            }
            mainHandler.postDelayed(timeoutRunnable, 6_500L)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                var startedAny = false
                for (provider in enabledProviders) {
                    val ok = runCatching {
                        locationManager.getCurrentLocation(
                            provider,
                            null,
                            appCtx.mainExecutor
                        ) { loc ->
                            if (loc != null) {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                deliver(loc)
                            }
                        }
                        true
                    }.getOrDefault(false)
                    if (ok) startedAny = true
                }
                if (!startedAny) {
                    mainHandler.removeCallbacks(timeoutRunnable)
                    timeoutRunnable.run()
                }
            } else {
                var startedAny = false
                for (provider in enabledProviders) {
                    val singleListener = LocationListenerCompat { loc ->
                        mainHandler.removeCallbacks(timeoutRunnable)
                        deliver(loc)
                    }
                    legacyListeners.add(singleListener)
                    val ok = runCatching {
                        @Suppress("DEPRECATION")
                        locationManager.requestSingleUpdate(provider, singleListener, Looper.getMainLooper())
                        true
                    }.getOrDefault(false)
                    if (ok) startedAny = true
                }
                if (!startedAny) {
                    mainHandler.removeCallbacks(timeoutRunnable)
                    timeoutRunnable.run()
                }
            }
        }
    }

    private fun fromLocation(
        loc: Location,
        hasPerm: Boolean,
        enabled: Boolean
    ): ControllerLocationSnapshot {
        return ControllerLocationSnapshot(
            latitude = loc.latitude,
            longitude = loc.longitude,
            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else null,
            provider = loc.provider,
            updatedAtMs = loc.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
            hasPermission = hasPerm,
            providerEnabled = enabled
        )
    }

    private fun isBetterLocation(candidate: Location, currentBest: Location): Boolean {
        val timeDelta = candidate.time - currentBest.time
        if (timeDelta > 60_000L) return true
        if (timeDelta < -60_000L) return false
        val accDelta = candidate.accuracy - currentBest.accuracy
        return accDelta < 0f || (timeDelta > 0L && accDelta <= 25f)
    }

    companion object {
        fun calculateDistanceMetrics(
            myLat: Double,
            myLng: Double,
            targetLat: Double,
            targetLng: Double
        ): TargetDistanceMetrics {
            val results = FloatArray(2)
            Location.distanceBetween(myLat, myLng, targetLat, targetLng, results)
            val distMeters = results[0].coerceAtLeast(0f)
            val rawBearing = results[1]
            val bearing = ((rawBearing % 360f) + 360f) % 360f
            return TargetDistanceMetrics(
                distanceMeters = distMeters,
                bearingDegrees = bearing,
                compassLabel = bearingToIndonesianCompass(bearing),
                formattedDistance = formatDistanceCompact(distMeters)
            )
        }

        fun formatDistanceCompact(meters: Float): String {
            return when {
                meters < 1000f -> "${meters.roundToInt()} m"
                meters < 10_000f -> "${String.format(Locale.US, "%.2f", meters / 1000f).replace('.', ',')} km"
                else -> "${String.format(Locale.US, "%.1f", meters / 1000f).replace('.', ',')} km"
            }
        }

        private fun bearingToIndonesianCompass(deg: Float): String {
            val dirs = listOf(
                "Utara",
                "Timur Laut",
                "Timur",
                "Tenggara",
                "Selatan",
                "Barat Daya",
                "Barat",
                "Barat Laut"
            )
            val index = (((deg + 22.5f) / 45f).toInt()) % 8
            return dirs[index]
        }
    }
}
