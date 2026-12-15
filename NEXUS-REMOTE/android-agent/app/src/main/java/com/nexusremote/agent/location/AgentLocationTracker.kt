package com.nexusremote.agent.location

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
import com.nexusremote.agent.security.AgentSecureStore
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class AgentLocationSnapshot(
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val altitude: Double?,
    val speedMps: Float?,
    val bearing: Float?,
    val provider: String?,
    val updatedAt: String?,
    val gpsEnabled: Boolean,
    val hasLocationPermission: Boolean,
    val hasBackgroundLocationPermission: Boolean
) {
    fun toJson(): JSONObject? {
        val lat = latitude ?: return null
        val lng = longitude ?: return null
        return JSONObject()
            .put("latitude", lat)
            .put("longitude", lng)
            .put("accuracyMeters", accuracyMeters?.toDouble() ?: JSONObject.NULL)
            .put("altitude", altitude ?: JSONObject.NULL)
            .put("speedMps", speedMps?.toDouble() ?: JSONObject.NULL)
            .put("bearing", bearing?.toDouble() ?: JSONObject.NULL)
            .put("provider", provider ?: "gps")
            .put("updatedAt", updatedAt ?: formatIsoNow())
    }

    companion object {
        private fun formatIsoNow(): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date())
        }
    }
}

data class GeofenceCrossingEvent(
    val fenceId: String,
    val fenceName: String,
    val eventType: String,
    val distanceMeters: Int,
    val latitude: Double,
    val longitude: Double,
    val timestamp: String
)

class AgentLocationTracker(
    context: Context,
    private val store: AgentSecureStore? = null
) {
    private val appCtx = context.applicationContext
    private val locationManager = appCtx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var activeListener: LocationListenerCompat? = null

    @Volatile
    private var trackingStarted = false

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appCtx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appCtx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasBackgroundLocationPermission(): Boolean {
        if (!hasLocationPermission()) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isGpsProviderEnabled(): Boolean {
        return runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun startTracking(onLocationUpdate: (AgentLocationSnapshot) -> Unit) {
        if (!hasLocationPermission()) return
        if (trackingStarted && activeListener != null) {
            if (getSnapshot().latitude == null) {
                requestSingleRefresh(onLocationUpdate)
            }
            return
        }
        trackingStarted = true

        val listener = LocationListenerCompat { location ->
            val snap = fromAndroidLocation(location)
            snap.toJson()?.let { store?.saveLastLocationJson(it) }
            onLocationUpdate(snap)
        }
        activeListener = listener

        mainHandler.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    if (locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                        locationManager.requestLocationUpdates(
                            LocationManager.FUSED_PROVIDER,
                            8_000L,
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
                        10_000L,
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
                        8_000L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                }
            }
            runCatching {
                locationManager.requestLocationUpdates(
                    LocationManager.PASSIVE_PROVIDER,
                    20_000L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
            }
        }

        // Ambil fix awal segera agar peta tidak tertahan di status menunggu
        requestSingleRefresh(onLocationUpdate)
    }

    fun stopTracking() {
        trackingStarted = false
        val listener = activeListener ?: return
        activeListener = null
        mainHandler.post {
            runCatching { locationManager.removeUpdates(listener) }
        }
    }

    @SuppressLint("MissingPermission")
    fun requestSingleRefresh(onResult: (AgentLocationSnapshot) -> Unit) {
        if (!hasLocationPermission()) {
            onResult(getSnapshot())
            return
        }
        mainHandler.post {
            val enabledProviders = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching { locationManager.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
                ) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                if (runCatching { locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.NETWORK_PROVIDER)
                }
                if (runCatching { locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.GPS_PROVIDER)
                }
            }

            if (enabledProviders.isEmpty()) {
                onResult(getSnapshot())
                return@post
            }

            val completed = java.util.concurrent.atomic.AtomicBoolean(false)
            val legacyListeners = mutableListOf<LocationListenerCompat>()

            fun deliverLocation(loc: Location?) {
                if (loc != null) {
                    val snap = fromAndroidLocation(loc).also { s ->
                        s.toJson()?.let { store?.saveLastLocationJson(it) }
                    }
                    if (completed.compareAndSet(false, true)) {
                        legacyListeners.forEach { l -> runCatching { locationManager.removeUpdates(l) } }
                        onResult(snap)
                    } else {
                        // Jika fix GPS akurat datang sedikit setelah fix Network, kirim pembaruan lanjutan
                        onResult(snap)
                    }
                }
            }

            val timeoutRunnable = Runnable {
                if (completed.compareAndSet(false, true)) {
                    legacyListeners.forEach { l -> runCatching { locationManager.removeUpdates(l) } }
                    onResult(getSnapshot())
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
                                deliverLocation(loc)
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
                        deliverLocation(loc)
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

    @SuppressLint("MissingPermission")
    fun getSnapshot(): AgentLocationSnapshot {
        val hasPerm = hasLocationPermission()
        val hasBgPerm = hasBackgroundLocationPermission()
        val gpsOn = isGpsProviderEnabled()

        var bestLoc: Location? = null
        if (hasPerm) {
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            for (p in providers) {
                val candidate = runCatching { locationManager.getLastKnownLocation(p) }.getOrNull() ?: continue
                if (bestLoc == null || isBetterLocation(candidate, bestLoc)) {
                    bestLoc = candidate
                }
            }
        }

        if (bestLoc != null) {
            val snap = fromAndroidLocation(bestLoc)
            snap.toJson()?.let { store?.saveLastLocationJson(it) }
            return snap
        }

        val cached = store?.getLastLocationJson()
        if (cached != null && cached.has("latitude") && cached.has("longitude")) {
            return AgentLocationSnapshot(
                latitude = cached.optDouble("latitude"),
                longitude = cached.optDouble("longitude"),
                accuracyMeters = if (cached.isNull("accuracyMeters")) null else cached.optDouble("accuracyMeters").toFloat(),
                altitude = if (cached.isNull("altitude")) null else cached.optDouble("altitude"),
                speedMps = if (cached.isNull("speedMps")) null else cached.optDouble("speedMps").toFloat(),
                bearing = if (cached.isNull("bearing")) null else cached.optDouble("bearing").toFloat(),
                provider = cached.optString("provider", "cached"),
                updatedAt = cached.optString("updatedAt", formatIsoTime(System.currentTimeMillis())),
                gpsEnabled = gpsOn,
                hasLocationPermission = hasPerm,
                hasBackgroundLocationPermission = hasBgPerm
            )
        }

        return AgentLocationSnapshot(
            latitude = null,
            longitude = null,
            accuracyMeters = null,
            altitude = null,
            speedMps = null,
            bearing = null,
            provider = null,
            updatedAt = null,
            gpsEnabled = gpsOn,
            hasLocationPermission = hasPerm,
            hasBackgroundLocationPermission = hasBgPerm
        )
    }

    fun evaluateGeofences(snapshot: AgentLocationSnapshot): List<GeofenceCrossingEvent> {
        val lat = snapshot.latitude ?: return emptyList()
        val lng = snapshot.longitude ?: return emptyList()
        val storeRef = store ?: return emptyList()
        val arr = runCatching { JSONArray(storeRef.getGeofencesJson()) }.getOrElse { return emptyList() }
        if (arr.length() == 0) return emptyList()

        val statusMap = storeRef.getGeofenceStatusMap()
        val events = mutableListOf<GeofenceCrossingEvent>()
        val nowIso = formatIsoTime(System.currentTimeMillis())

        for (i in 0 until arr.length()) {
            val fence = arr.optJSONObject(i) ?: continue
            if (!fence.optBoolean("enabled", true)) continue
            val id = fence.optString("id")
            val name = fence.optString("name", "Zona Geofence")
            val fLat = fence.optDouble("latitude", Double.NaN)
            val fLng = fence.optDouble("longitude", Double.NaN)
            val radius = fence.optDouble("radiusMeters", 200.0)
            if (id.isBlank() || fLat.isNaN() || fLng.isNaN()) continue

            val dist = haversineMeters(lat, lng, fLat, fLng)
            val currentState = if (dist <= radius) "INSIDE" else "OUTSIDE"
            val prevState = statusMap[id] ?: fence.optString("lastStatus", "UNKNOWN")
            statusMap[id] = currentState

            val alertEnter = fence.optBoolean("alertOnEnter", true)
            val alertExit = fence.optBoolean("alertOnExit", true)

            if (prevState != "UNKNOWN" && prevState != currentState) {
                if (currentState == "INSIDE" && alertEnter) {
                    events.add(
                        GeofenceCrossingEvent(
                            fenceId = id,
                            fenceName = name,
                            eventType = "ENTER",
                            distanceMeters = dist.toInt(),
                            latitude = lat,
                            longitude = lng,
                            timestamp = nowIso
                        )
                    )
                } else if (currentState == "OUTSIDE" && alertExit) {
                    events.add(
                        GeofenceCrossingEvent(
                            fenceId = id,
                            fenceName = name,
                            eventType = "EXIT",
                            distanceMeters = dist.toInt(),
                            latitude = lat,
                            longitude = lng,
                            timestamp = nowIso
                        )
                    )
                }
            }
        }
        storeRef.saveGeofenceStatusMap(statusMap)
        return events
    }

    private fun fromAndroidLocation(location: Location): AgentLocationSnapshot {
        return AgentLocationSnapshot(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null,
            altitude = if (location.hasAltitude()) location.altitude else null,
            speedMps = if (location.hasSpeed()) location.speed else null,
            bearing = if (location.hasBearing()) location.bearing else null,
            provider = location.provider,
            updatedAt = formatIsoTime(location.time.takeIf { it > 0L } ?: System.currentTimeMillis()),
            gpsEnabled = isGpsProviderEnabled(),
            hasLocationPermission = hasLocationPermission(),
            hasBackgroundLocationPermission = hasBackgroundLocationPermission()
        )
    }

    private fun isBetterLocation(candidate: Location, currentBest: Location): Boolean {
        val timeDelta = candidate.time - currentBest.time
        if (timeDelta > 120_000L) return true
        if (timeDelta < -120_000L) return false
        val accDelta = candidate.accuracy - currentBest.accuracy
        return accDelta < 0 || (timeDelta > 0 && accDelta <= 40f)
    }

    private fun formatIsoTime(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }

    companion object {
        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }
    }
}
