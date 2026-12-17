@file:OptIn(ExperimentalLayoutApi::class)

package com.nexusremote.controller.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.data.model.DeviceLocationInfo
import com.nexusremote.controller.data.model.GeofenceZone
import com.nexusremote.controller.data.model.LocationHistoryPoint
import com.nexusremote.controller.location.ControllerLocationSnapshot
import com.nexusremote.controller.ui.theme.NexusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private object NexusMapTileStore {
    private val cache = object : LruCache<String, ImageBitmap>(192) {}
    private val failedTiles = ConcurrentHashMap<String, Long>()
    private val loadingKeys = ConcurrentHashMap.newKeySet<String>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    val revision = MutableStateFlow(0)

    fun getCached(key: String): ImageBitmap? = cache.get(key)

    fun isFailedRecently(key: String): Boolean {
        val ts = failedTiles[key] ?: return false
        return System.currentTimeMillis() - ts < 20_000L
    }

    suspend fun fetchTile(style: String, z: Int, x: Int, y: Int) {
        val key = "$style/$z/$x/$y"
        if (cache.get(key) != null || isFailedRecently(key) || !loadingKeys.add(key)) {
            return
        }
        try {
            val urls = buildTileUrls(style, z, x, y)
            var loaded: ImageBitmap? = null
            for (url in urls) {
                val bmp = downloadBitmap(url)
                if (bmp != null) {
                    loaded = bmp
                    break
                }
            }
            if (loaded != null) {
                cache.put(key, loaded)
                failedTiles.remove(key)
                revision.value = revision.value + 1
            } else {
                failedTiles[key] = System.currentTimeMillis()
                revision.value = revision.value + 1
            }
        } finally {
            loadingKeys.remove(key)
        }
    }

    private fun buildTileUrls(style: String, z: Int, x: Int, y: Int): List<String> = when (style) {
        "satellite" -> listOf(
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x",
            "https://tile.openstreetmap.org/$z/$x/$y.png"
        )
        "dark" -> listOf(
            "https://a.basemaps.cartocdn.com/dark_all/$z/$x/$y.png",
            "https://b.basemaps.cartocdn.com/rastertiles/dark_all/$z/$x/$y.png",
            "https://tile.openstreetmap.org/$z/$x/$y.png"
        )
        else -> listOf(
            "https://tile.openstreetmap.org/$z/$x/$y.png",
            "https://a.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png"
        )
    }

    private fun downloadBitmap(url: String): ImageBitmap? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept", "image/png,image/jpeg,image/webp,image/*;q=0.8")
            .header("Referer", "https://www.openstreetmap.org/")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bytes = resp.body?.bytes() ?: return@use null
            if (bytes.isEmpty()) return@use null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }.getOrNull()
}

private fun latLngToWorldPx(lat: Double, lng: Double, zoom: Double): Pair<Double, Double> {
    val scale = 256.0 * 2.0.pow(zoom)
    val clampedLat = lat.coerceIn(-85.05112878, 85.05112878)
    val x = ((lng + 180.0) / 360.0) * scale
    val sinLat = sin(clampedLat * PI / 180.0)
    val y = (0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)) * scale
    return x to y
}

private fun worldPxToLatLng(px: Double, py: Double, zoom: Double): Pair<Double, Double> {
    val scale = 256.0 * 2.0.pow(zoom)
    val clampedPy = py.coerceIn(0.0, scale)
    val lng = ((px / scale) * 360.0 - 180.0)
    val normalizedLng = (((lng + 540.0) % 360.0) - 180.0)
    val n = PI - (2.0 * PI * clampedPy / scale)
    val lat = (180.0 / PI) * atan(0.5 * (exp(n) - exp(-n)))
    return lat.coerceIn(-85.05112878, 85.05112878) to normalizedLng
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NativeInteractiveGpsMap(
    deviceName: String,
    location: DeviceLocationInfo?,
    myLocation: ControllerLocationSnapshot,
    distanceLabel: String?,
    history: List<LocationHistoryPoint>,
    geofences: List<GeofenceZone>,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val tileRevision by NexusMapTileStore.revision.collectAsState()

    var mapStyle by remember { mutableStateOf("street") }
    var recenterTrigger by remember { mutableIntStateOf(0) }

    val hasTarget = location != null
    val hasMe = myLocation.latitude != null && myLocation.longitude != null

    var centerLat by remember { mutableStateOf(-2.5) }
    var centerLng by remember { mutableStateOf(118.0) }
    var zoomLevel by remember { mutableFloatStateOf(4.2f) }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    var hadAnyBefore by remember { mutableStateOf(false) }
    var hadBothBefore by remember { mutableStateOf(false) }

    fun focusMapBounds(animateDefaultZoom: Boolean = true) {
        val w = viewportWidthPx.coerceAtLeast(640)
        val h = viewportHeightPx.coerceAtLeast(520)
        if (hasTarget && hasMe && location != null && myLocation.latitude != null && myLocation.longitude != null) {
            centerLat = (location.latitude + myLocation.latitude) / 2.0
            centerLng = (location.longitude + myLocation.longitude) / 2.0
            var chosen = 16.5f
            for (z in 18 downTo 3) {
                val p1 = latLngToWorldPx(myLocation.latitude, myLocation.longitude, z.toDouble())
                val p2 = latLngToWorldPx(location.latitude, location.longitude, z.toDouble())
                if (abs(p1.first - p2.first) < w * 0.58 && abs(p1.second - p2.second) < h * 0.58) {
                    chosen = z.toFloat().coerceAtMost(17.2f)
                    break
                }
            }
            zoomLevel = chosen
        } else if (hasTarget && location != null) {
            centerLat = location.latitude
            centerLng = location.longitude
            if (animateDefaultZoom) zoomLevel = zoomLevel.coerceAtLeast(15.5f)
        } else if (hasMe && myLocation.latitude != null && myLocation.longitude != null) {
            centerLat = myLocation.latitude
            centerLng = myLocation.longitude
            if (animateDefaultZoom) zoomLevel = zoomLevel.coerceAtLeast(15.5f)
        } else if (geofences.isNotEmpty()) {
            centerLat = geofences.first().latitude
            centerLng = geofences.first().longitude
            zoomLevel = 14.5f
        }
    }

    LaunchedEffect(
        location?.latitude,
        location?.longitude,
        myLocation.latitude,
        myLocation.longitude,
        recenterTrigger,
        viewportWidthPx,
        viewportHeightPx
    ) {
        if (viewportWidthPx <= 0 || viewportHeightPx <= 0) return@LaunchedEffect
        val shouldFocus = recenterTrigger > 0 ||
            ((hasTarget || hasMe) && !hadAnyBefore) ||
            (hasTarget && hasMe && !hadBothBefore) ||
            (!hadAnyBefore && geofences.isNotEmpty())
        if (shouldFocus) {
            focusMapBounds()
            if (hasTarget || hasMe) hadAnyBefore = true
            if (hasTarget && hasMe) hadBothBefore = true
            if (recenterTrigger > 0) recenterTrigger = 0
        }
    }

    val tileZoom = zoomLevel.roundToInt().coerceIn(3, 18)
    val tileScale = 2.0.pow((zoomLevel - tileZoom).toDouble()).toFloat()
    val tileDrawSizePx = 256f * tileScale

    // Prefetch visible tiles whenever center/zoom/style changes
    LaunchedEffect(centerLat, centerLng, tileZoom, mapStyle, viewportWidthPx, viewportHeightPx) {
        if (viewportWidthPx <= 0 || viewportHeightPx <= 0) return@LaunchedEffect
        val maxTiles = 1 shl tileZoom
        val centerWorld = latLngToWorldPx(centerLat, centerLng, tileZoom.toDouble())
        val halfW = (viewportWidthPx / 2.0) / tileScale
        val halfH = (viewportHeightPx / 2.0) / tileScale
        val minTx = floor((centerWorld.first - halfW) / 256.0).toInt()
        val maxTx = ceil((centerWorld.first + halfW) / 256.0).toInt()
        val minTy = floor((centerWorld.second - halfH) / 256.0).toInt()
        val maxTy = ceil((centerWorld.second + halfH) / 256.0).toInt()

        for (tx in minTx..maxTx) {
            for (ty in minTy..maxTy) {
                if (ty < 0 || ty >= maxTiles) continue
                val wrappedTx = ((tx % maxTiles) + maxTiles) % maxTiles
                launch(Dispatchers.IO) {
                    NexusMapTileStore.fetchTile(mapStyle, tileZoom, wrappedTx, ty)
                }
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compact = maxWidth < 360.dp
        val mapHeight = when {
            maxWidth >= 600.dp -> 370.dp
            compact -> 265.dp
            else -> 310.dp
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "street" to "Peta Jalan",
                    "satellite" to "Satelit",
                    "dark" to "Mode Gelap"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = mapStyle == key,
                        onClick = { mapStyle = key },
                        label = { Text(label, fontSize = if (compact) 10.sp else 11.sp, maxLines = 1) }
                    )
                }
                if (hasTarget || hasMe || geofences.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            recenterTrigger++
                            focusMapBounds()
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = "Pusatkan Peta", modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pusatkan", fontSize = 11.sp, maxLines = 1)
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.size(9.dp).background(NexusColors.EmeraldOk, CircleShape))
                    Text("HP Target", fontSize = 11.sp, color = NexusColors.TextMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.size(9.dp).background(NexusColors.CyanAccent, CircleShape))
                    Text("Posisi Saya", fontSize = 11.sp, color = NexusColors.TextMuted)
                }
                if (distanceLabel != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(modifier = Modifier.width(12.dp).height(2.dp).background(NexusColors.AmberWarn))
                        Text("Jarak: $distanceLabel", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.AmberWarn)
                    }
                }
            }

            val pureClear = NexusColors.IsPureClear
            val canvasBg = if (pureClear) {
                when (mapStyle) {
                    "dark" -> Color(0xFF090A0D)
                    "satellite" -> Color(0xFF0C0E12)
                    else -> Color(0xFF101216)
                }
            } else {
                when (mapStyle) {
                    "dark" -> Color(0xFF0A1220)
                    "satellite" -> Color(0xFF0B1C24)
                    else -> Color(0xFF102033)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(mapHeight)
                    .clip(RoundedCornerShape(16.dp))
                    .background(canvasBg)
                    .border(1.dp, Color(0x36FFFFFF), RoundedCornerShape(16.dp))
                    .onSizeChanged { size ->
                        viewportWidthPx = size.width
                        viewportHeightPx = size.height
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoomFactor, _ ->
                            if (abs(zoomFactor - 1f) > 0.005f) {
                                val deltaZoom = ln(zoomFactor.toDouble()) / ln(2.0)
                                zoomLevel = (zoomLevel + deltaZoom.toFloat()).coerceIn(3f, 18.2f)
                            }
                            if (pan != Offset.Zero) {
                                val currentWorld = latLngToWorldPx(centerLat, centerLng, zoomLevel.toDouble())
                                val nextLatLng = worldPxToLatLng(
                                    currentWorld.first - pan.x.toDouble(),
                                    currentWorld.second - pan.y.toDouble(),
                                    zoomLevel.toDouble()
                                )
                                centerLat = nextLatLng.first
                                centerLng = nextLatLng.second
                            }
                        }
                    }
            ) {
                val zoomDouble = zoomLevel.toDouble()
                val centerPx = latLngToWorldPx(centerLat, centerLng, zoomDouble)
                val halfW = viewportWidthPx / 2.0
                val halfH = viewportHeightPx / 2.0

                fun projectPoint(lat: Double, lng: Double): Offset {
                    val p = latLngToWorldPx(lat, lng, zoomDouble)
                    return Offset(
                        x = (p.first - centerPx.first + halfW).toFloat(),
                        y = (p.second - centerPx.second + halfH).toFloat()
                    )
                }

                // Force recomposition when tile cache updates
                val loadedRev = tileRevision

                val emeraldOk = NexusColors.EmeraldOk
                val cyanAccent = NexusColors.CyanAccent
                val amberWarn = NexusColors.AmberWarn

                var tilesLoadedInView = 0
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Subtle coordinate gridlines as clean fallback behind / while tiles load
                    val gridStep = 64f
                    val gridColor = if (pureClear) Color(0x14FFFFFF) else Color(0x1438BDF8)
                    var gx = ((halfW % gridStep)).toFloat()
                    while (gx < size.width) {
                        drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                        gx += gridStep
                    }
                    var gy = ((halfH % gridStep)).toFloat()
                    while (gy < size.height) {
                        drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                        gy += gridStep
                    }

                    // Draw slippy map tiles
                    val maxTiles = 1 shl tileZoom
                    val tileCenterPx = latLngToWorldPx(centerLat, centerLng, tileZoom.toDouble())
                    val startWorldX = tileCenterPx.first - (size.width / 2.0) / tileScale
                    val startWorldY = tileCenterPx.second - (size.height / 2.0) / tileScale
                    val minTx = floor(startWorldX / 256.0).toInt()
                    val maxTx = floor((startWorldX + size.width / tileScale) / 256.0).toInt()
                    val minTy = floor(startWorldY / 256.0).toInt()
                    val maxTy = floor((startWorldY + size.height / tileScale) / 256.0).toInt()

                    for (tx in minTx..maxTx) {
                        for (ty in minTy..maxTy) {
                            if (ty < 0 || ty >= maxTiles) continue
                            val wrappedTx = ((tx % maxTiles) + maxTiles) % maxTiles
                            val key = "$mapStyle/$tileZoom/$wrappedTx/$ty"
                            val tileBmp = NexusMapTileStore.getCached(key)
                            if (tileBmp != null) {
                                tilesLoadedInView++
                                val drawX = ((tx * 256.0 - startWorldX) * tileScale).roundToInt()
                                val drawY = ((ty * 256.0 - startWorldY) * tileScale).roundToInt()
                                val dstEdge = ceil(tileDrawSizePx).toInt() + 1
                                drawImage(
                                    image = tileBmp,
                                    dstOffset = IntOffset(drawX, drawY),
                                    dstSize = IntSize(dstEdge, dstEdge)
                                )
                            } else if (loadedRev >= 0 && !NexusMapTileStore.isFailedRecently(key)) {
                                scope.launch(Dispatchers.IO) {
                                    NexusMapTileStore.fetchTile(mapStyle, tileZoom, wrappedTx, ty)
                                }
                            }
                        }
                    }

                    val metersPerPx = (156543.03392 * cos(centerLat * PI / 180.0) / 2.0.pow(zoomDouble)).coerceAtLeast(0.05)

                    // Geofences
                    geofences.forEach { fence ->
                        val center = projectPoint(fence.latitude, fence.longitude)
                        val rPx = (fence.radiusMeters / metersPerPx).toFloat().coerceIn(10f, 900f)
                        val color = when {
                            !fence.enabled -> Color(0xFF94A3B8)
                            fence.lastStatus == "INSIDE" -> emeraldOk
                            else -> cyanAccent
                        }
                        drawCircle(
                            color = color.copy(alpha = if (fence.enabled) 0.16f else 0.06f),
                            radius = rPx,
                            center = center
                        )
                        drawCircle(
                            color = color.copy(alpha = 0.78f),
                            radius = rPx,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }

                    // History trail
                    if (history.size >= 2) {
                        val trailPath = Path()
                        history.forEachIndexed { idx, pt ->
                            val o = projectPoint(pt.latitude, pt.longitude)
                            if (idx == 0) trailPath.moveTo(o.x, o.y) else trailPath.lineTo(o.x, o.y)
                        }
                        drawPath(
                            path = trailPath,
                            color = cyanAccent.copy(alpha = 0.78f),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    val targetOffset = location?.let { projectPoint(it.latitude, it.longitude) }
                    val meOffset = if (myLocation.latitude != null && myLocation.longitude != null) {
                        projectPoint(myLocation.latitude, myLocation.longitude)
                    } else null

                    // Dashed distance line connecting Controller <-> Target
                    if (meOffset != null && targetOffset != null) {
                        drawLine(
                            color = amberWarn,
                            start = meOffset,
                            end = targetOffset,
                            strokeWidth = 3.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f),
                            cap = StrokeCap.Round
                        )
                    }

                    // My Location accuracy & marker
                    if (meOffset != null) {
                        val accRadius = ((myLocation.accuracyMeters ?: 25f) / metersPerPx.toFloat()).coerceIn(14f, 120f)
                        drawCircle(color = cyanAccent.copy(alpha = 0.16f), radius = accRadius, center = meOffset)
                        drawCircle(color = cyanAccent.copy(alpha = 0.45f), radius = accRadius, center = meOffset, style = Stroke(width = 1.dp.toPx()))
                        drawCircle(color = Color.White, radius = 9.dp.toPx(), center = meOffset)
                        drawCircle(color = cyanAccent, radius = 6.5.dp.toPx(), center = meOffset)
                    }

                    // Target accuracy & marker
                    if (targetOffset != null && location != null) {
                        val accRadius = (((location.accuracyMeters ?: 25.0) / metersPerPx).toFloat()).coerceIn(16f, 140f)
                        drawCircle(color = emeraldOk.copy(alpha = 0.18f), radius = accRadius, center = targetOffset)
                        drawCircle(color = emeraldOk.copy(alpha = 0.5f), radius = accRadius, center = targetOffset, style = Stroke(width = 1.dp.toPx()))
                        drawCircle(color = Color.White, radius = 10.dp.toPx(), center = targetOffset)
                        drawCircle(color = emeraldOk, radius = 7.dp.toPx(), center = targetOffset)
                    }
                }

                // Floating labels & midpoint distance badge anchored cleanly over markers
                if (viewportWidthPx > 0 && viewportHeightPx > 0) {
                    val targetOffset = location?.let { projectPoint(it.latitude, it.longitude) }
                    val meOffset = if (myLocation.latitude != null && myLocation.longitude != null) {
                        projectPoint(myLocation.latitude, myLocation.longitude)
                    } else null

                    if (meOffset != null && targetOffset != null && !distanceLabel.isNullOrBlank()) {
                        val midX = ((meOffset.x + targetOffset.x) / 2f).roundToInt()
                        val midY = ((meOffset.y + targetOffset.y) / 2f).roundToInt()
                        val badgeOffset = with(density) {
                            IntOffset(
                                x = (midX - 36.dp.roundToPx()).coerceIn(8, (viewportWidthPx - 96).coerceAtLeast(8)),
                                y = (midY - 14.dp.roundToPx()).coerceIn(8, (viewportHeightPx - 48).coerceAtLeast(8))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .offset { badgeOffset }
                                .background(NexusColors.CanvasDeep.copy(alpha = 0.90f), RoundedCornerShape(999.dp))
                                .border(1.2.dp, NexusColors.AmberWarn, RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = distanceLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (pureClear) NexusColors.TextPrimary else Color(0xFFFDE68A),
                                maxLines = 1
                            )
                        }
                    }

                    if (targetOffset != null) {
                        val labelOffset = with(density) {
                            IntOffset(
                                x = (targetOffset.x.roundToInt() - 38.dp.roundToPx()).coerceIn(6, (viewportWidthPx - 120).coerceAtLeast(6)),
                                y = (targetOffset.y.roundToInt() - 32.dp.roundToPx()).coerceIn(6, (viewportHeightPx - 42).coerceAtLeast(6))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .offset { labelOffset }
                                .background(NexusColors.CanvasDeep.copy(alpha = 0.88f), RoundedCornerShape(8.dp))
                                .border(1.dp, NexusColors.EmeraldOk.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = deviceName.take(14),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.EmeraldOk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (meOffset != null) {
                        val meLabelOffset = with(density) {
                            IntOffset(
                                x = (meOffset.x.roundToInt() - 24.dp.roundToPx()).coerceIn(6, (viewportWidthPx - 90).coerceAtLeast(6)),
                                y = (meOffset.y.roundToInt() + 14.dp.roundToPx()).coerceIn(6, (viewportHeightPx - 36).coerceAtLeast(6))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .offset { meLabelOffset }
                                .background(NexusColors.CanvasDeep.copy(alpha = 0.88f), RoundedCornerShape(8.dp))
                                .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Saya",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.CyanAccent,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Top-left status badge
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .background(NexusColors.CanvasDeep.copy(alpha = 0.84f), RoundedCornerShape(999.dp))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            !hasTarget && !hasMe -> "Menunggu koordinat GPS..."
                            tilesLoadedInView > 0 -> "Zoom ${zoomLevel.roundToInt()}x · Peta Aktif"
                            else -> "Zoom ${zoomLevel.roundToInt()}x · Memuat Peta..."
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (!hasTarget && !hasMe) NexusColors.AmberWarn else NexusColors.TextPrimary
                    )
                }

                // Top-right Zoom + / - controls
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MapZoomButton(icon = Icons.Rounded.Add, contentDesc = "Perbesar") {
                        zoomLevel = (zoomLevel + 1f).coerceAtMost(18.2f)
                    }
                    MapZoomButton(icon = Icons.Rounded.Remove, contentDesc = "Perkecil") {
                        zoomLevel = (zoomLevel - 1f).coerceAtLeast(3f)
                    }
                }
            }
        }
    }
}

@Composable
private fun MapZoomButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NexusColors.CanvasDeep.copy(alpha = 0.86f))
            .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDesc, tint = NexusColors.TextPrimary, modifier = Modifier.size(18.dp))
    }
}
