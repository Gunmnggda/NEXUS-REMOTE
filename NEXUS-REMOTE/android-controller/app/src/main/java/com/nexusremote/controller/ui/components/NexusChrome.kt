package com.nexusremote.controller.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.ui.navigation.NexusRoutes
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class DockTabItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

data class SubPanelTab(
    val key: String,
    val label: String
)

val NexusDockTabs = listOf(
    DockTabItem(NexusRoutes.DASHBOARD, "Beranda", Icons.Rounded.Dashboard),
    DockTabItem(NexusRoutes.DEVICE_MANAGER, "Perangkat", Icons.Rounded.Devices),
    DockTabItem(NexusRoutes.APP_LOCKER, "Kunci", Icons.Rounded.Lock),
    DockTabItem(NexusRoutes.DEVICE_MONITOR, "Monitor", Icons.Rounded.Analytics),
    DockTabItem(NexusRoutes.REMOTE_CONTROL, "Kendali", Icons.Rounded.Tune),
    DockTabItem(NexusRoutes.INFO, "Info", Icons.Rounded.Info)
)

fun routeTitle(route: String?): String = when (route) {
    NexusRoutes.DASHBOARD -> "Beranda Utama"
    NexusRoutes.DEVICE_MANAGER -> "Manajer Perangkat"
    NexusRoutes.APP_LOCKER -> "Pengunci Aplikasi"
    NexusRoutes.DEVICE_MONITOR -> "Monitor Perangkat"
    NexusRoutes.REMOTE_CONTROL -> "Kendali Perangkat"
    NexusRoutes.LIVE_SCREEN -> "Live Screen"
    NexusRoutes.SETTINGS -> "Setelan & Kustomisasi"
    NexusRoutes.INFO -> "Info & Pengembang"
    else -> "NEXUS REMOTE"
}

@Composable
fun GlassSubNavBar(
    tabs: List<SubPanelTab>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = LocalGlassConfig.current
    val animMs = if (cfg.reducedAnimation) 0 else 220
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadiusOverride = 22.dp,
        accent = cfg.backgroundStyle.primaryGlow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = tab.key == selectedKey
                val fg by animateColorAsState(
                    targetValue = if (selected) Color.White else NexusColors.TextMuted,
                    animationSpec = tween(animMs),
                    label = "subtab_fg"
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .then(
                            if (selected) {
                                Modifier
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = if (cfg.backgroundStyle.isPureClear) 0.24f else 0.28f),
                                                Color.White.copy(alpha = if (cfg.backgroundStyle.isPureClear) 0.08f else 0.11f),
                                                Color.White.copy(alpha = if (cfg.backgroundStyle.isPureClear) 0.15f else 0.18f)
                                            )
                                        )
                                    )
                                    .border(
                                        1.1.dp,
                                        when {
                                            cfg.backgroundStyle.isPureClear -> Brush.sweepGradient(
                                                listOf(
                                                    Color.White.copy(alpha = 0.94f),
                                                    Color(0xFFD4D4D8).copy(alpha = 0.44f),
                                                    Color.White.copy(alpha = 0.88f),
                                                    Color(0xFFE4E4E7).copy(alpha = 0.36f),
                                                    Color.White.copy(alpha = 0.94f)
                                                )
                                            )
                                            cfg.backgroundStyle.isConanComic -> Brush.sweepGradient(
                                                listOf(
                                                    Color(0xFFFDE68A).copy(alpha = 0.96f),
                                                    Color(0xFFFBBF24).copy(alpha = 0.92f),
                                                    Color(0xFFEF4444).copy(alpha = 0.86f),
                                                    Color(0xFFFDE68A).copy(alpha = 0.96f)
                                                )
                                            )
                                            cfg.backgroundStyle.isSaitamaComic -> Brush.sweepGradient(
                                                listOf(
                                                    Color(0xFFFACC15).copy(alpha = 0.96f),
                                                    Color.White.copy(alpha = 0.92f),
                                                    Color(0xFFEF4444).copy(alpha = 0.88f),
                                                    Color(0xFFFACC15).copy(alpha = 0.96f)
                                                )
                                            )
                                            cfg.backgroundStyle.isCrimsonLady -> Brush.sweepGradient(
                                                listOf(
                                                    Color.White.copy(alpha = 0.95f),
                                                    Color(0xFFF43F5E).copy(alpha = 0.92f),
                                                    Color(0xFFFCA5A5).copy(alpha = 0.88f),
                                                    Color.White.copy(alpha = 0.95f)
                                                )
                                            )
                                            else -> Brush.sweepGradient(
                                                listOf(
                                                    Color.White.copy(alpha = 0.96f),
                                                    Color(0xFF60A5FA).copy(alpha = 0.92f),
                                                    Color(0xFF38BDF8).copy(alpha = 0.84f),
                                                    Color(0xFF93C5FD).copy(alpha = 0.88f),
                                                    Color.White.copy(alpha = 0.96f)
                                                )
                                            )
                                        },
                                        RoundedCornerShape(16.dp)
                                    )
                            } else Modifier
                        )
                        .clickable { onSelect(tab.key) }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun FloatingGlassHeader(
    currentRoute: String?,
    wsConnected: Boolean,
    unreadCount: Int,
    onOpenLiveScreen: () -> Unit = {},
    onOpenNotifications: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val cfg = LocalGlassConfig.current
    val radius = cfg.glassRadius.coerceIn(18f, 28f).dp
    val animMs = if (cfg.reducedAnimation) 0 else (240f / cfg.animationSpeed).toInt().coerceIn(80, 480)
    val liquidEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxWidth < 360.dp
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
            cornerRadiusOverride = radius
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                if (cfg.backgroundStyle.isPureClear) {
                                    Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.20f),
                                            Color.White.copy(alpha = 0.08f)
                                        )
                                    )
                                } else {
                                    Brush.linearGradient(
                                        listOf(
                                            cfg.backgroundStyle.primaryGlow.copy(alpha = 0.28f),
                                            cfg.backgroundStyle.secondaryGlow.copy(alpha = 0.24f)
                                        )
                                    )
                                },
                                RoundedCornerShape(12.dp)
                            )
                            .border(
                                1.dp,
                                when {
                                    cfg.backgroundStyle.isPureClear -> Brush.sweepGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.84f),
                                            Color(0xFFD4D4D8).copy(alpha = 0.40f),
                                            Color.White.copy(alpha = 0.84f)
                                        )
                                    )
                                    cfg.backgroundStyle.isConanComic -> Brush.sweepGradient(
                                        listOf(
                                            Color(0xFFFDE68A).copy(alpha = 0.92f),
                                            Color(0xFFFBBF24).copy(alpha = 0.88f),
                                            Color(0xFFEF4444).copy(alpha = 0.82f),
                                            Color(0xFFFDE68A).copy(alpha = 0.92f)
                                        )
                                    )
                                    cfg.backgroundStyle.isSaitamaComic -> Brush.sweepGradient(
                                        listOf(
                                            Color(0xFFFACC15).copy(alpha = 0.94f),
                                            Color.White.copy(alpha = 0.88f),
                                            Color(0xFFEF4444).copy(alpha = 0.84f),
                                            Color(0xFFFACC15).copy(alpha = 0.94f)
                                        )
                                    )
                                    cfg.backgroundStyle.isCrimsonLady -> Brush.sweepGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.90f),
                                            Color(0xFFF43F5E).copy(alpha = 0.88f),
                                            Color(0xFFFCA5A5).copy(alpha = 0.80f),
                                            Color.White.copy(alpha = 0.90f)
                                        )
                                    )
                                    else -> Brush.sweepGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.90f),
                                            Color(0xFF60A5FA).copy(alpha = 0.85f),
                                            Color(0xFF38BDF8).copy(alpha = 0.72f),
                                            Color.White.copy(alpha = 0.90f)
                                        )
                                    )
                                },
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Logo NEXUS REMOTE",
                            tint = NexusColors.CyanAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column {
                        AnimatedContent(
                            targetState = routeTitle(currentRoute),
                            transitionSpec = {
                                (fadeIn(tween(animMs, easing = liquidEase)) +
                                    slideInVertically(tween(animMs, easing = liquidEase)) { it / 3 })
                                    .togetherWith(
                                        fadeOut(tween(animMs / 2)) +
                                            slideOutVertically(tween(animMs / 2)) { -it / 3 }
                                    )
                            },
                            label = "header_title"
                        ) { title ->
                            Text(
                                text = title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = NexusColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(
                                        if (wsConnected) NexusColors.EmeraldOk else NexusColors.AmberWarn,
                                        CircleShape
                                    )
                            )
                            Text(
                                text = if (wsConnected) "NEXUS · Terhubung Langsung" else "NEXUS · Menyambungkan...",
                                fontSize = 11.sp,
                                color = if (wsConnected) NexusColors.EmeraldOk else NexusColors.AmberWarn
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onOpenLiveScreen) {
                        Icon(
                            imageVector = Icons.Rounded.CastConnected,
                            contentDescription = "Live Screen",
                            tint = if (currentRoute == NexusRoutes.LIVE_SCREEN) NexusColors.CyanAccent else NexusColors.TextPrimary
                        )
                    }
                    Box {
                        IconButton(onClick = onOpenNotifications) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = "Notifikasi Aktivitas",
                                tint = if (unreadCount > 0) NexusColors.CyanAccent else NexusColors.TextPrimary
                            )
                        }
                        if (unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 6.dp, end = 6.dp)
                                    .background(
                                        if (cfg.backgroundStyle.isPureClear) Color.White else NexusColors.RoseAlert,
                                        CircleShape
                                    )
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (cfg.backgroundStyle.isPureClear) Color(0xFF090A0D) else Color.White
                                )
                            }
                        }
                    }

                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Setelan",
                            tint = if (currentRoute == NexusRoutes.SETTINGS) NexusColors.CyanAccent else NexusColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating iOS 26 Chromatic Liquid Glass Lens Dock (100% matched to Video 1).
 * Features a sliding translucent convex lens droplet with chromatic prism rim
 * and continuous horizontal finger-drag scrubbing across tabs.
 */
@Composable
fun FloatingLiquidGlassDock(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    val cfg = LocalGlassConfig.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pillRadius = cfg.glassRadius.coerceIn(24f, 36f).dp
    val tabCount = NexusDockTabs.size
    val activeIdx = remember(currentRoute) {
        NexusDockTabs.indexOfFirst { it.route == currentRoute }.let { if (it >= 0) it else 0 }
    }

    val lensPos = remember { Animatable(activeIdx.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeIdx, isDragging) {
        if (!isDragging) {
            if (cfg.reducedAnimation) {
                lensPos.snapTo(activeIdx.toFloat())
            } else {
                lensPos.animateTo(
                    targetValue = activeIdx.toFloat(),
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 340f
                    )
                )
            }
        }
    }

    val floatIdx = lensPos.value.coerceIn(0f, (tabCount - 1).toFloat())
    val motionDist = abs(floatIdx - floatIdx.roundToInt())
    val dropletStretch = if (isDragging) 0.14f else (motionDist * 0.24f).coerceIn(0f, 0.16f)
    val lensScaleX = if (cfg.reducedAnimation) 1f else (if (isDragging) 1.12f else 1.04f) + dropletStretch
    val lensScaleY = if (cfg.reducedAnimation) 1f else (if (isDragging) 1.14f else 1.05f) - dropletStretch * 0.25f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        val compact = maxWidth < 380.dp
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
            cornerRadiusOverride = pillRadius,
            accent = cfg.backgroundStyle.primaryGlow
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 5.dp, vertical = 5.dp)
                    .onSizeChanged { trackWidthPx = it.width.toFloat() }
                    .pointerInput(tabCount) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                isDragging = true
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val slotW = w / tabCount
                                val target = ((startOffset.x - slotW * 0.5f) / slotW)
                                    .coerceIn(0f, (tabCount - 1).toFloat())
                                scope.launch { lensPos.snapTo(target) }
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val slotW = w / tabCount
                                val target = ((change.position.x - slotW * 0.5f) / slotW)
                                    .coerceIn(0f, (tabCount - 1).toFloat())
                                scope.launch { lensPos.snapTo(target) }
                            },
                            onDragEnd = {
                                isDragging = false
                                val snapped = lensPos.value.roundToInt().coerceIn(0, tabCount - 1)
                                scope.launch {
                                    lensPos.animateTo(
                                        snapped.toFloat(),
                                        spring(dampingRatio = 0.66f, stiffness = 360f)
                                    )
                                }
                                val tab = NexusDockTabs[snapped]
                                if (tab.route != currentRoute) {
                                    onNavigate(tab.route)
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                val snapped = lensPos.value.roundToInt().coerceIn(0, tabCount - 1)
                                scope.launch {
                                    lensPos.animateTo(
                                        snapped.toFloat(),
                                        spring(dampingRatio = 0.72f, stiffness = 360f)
                                    )
                                }
                            }
                        )
                    }
            ) {
                val slotPx = if (trackWidthPx > 0f) trackWidthPx / tabCount else 0f
                val slotWidthDp = with(density) { slotPx.toDp() }
                val lensCornerRadius = (pillRadius - 5.dp).coerceAtLeast(18.dp)

                // Gelembung Lensa Kaca Basah Kromatik yang meluncur halus di atas rel dock
                if (slotPx > 1f) {
                    Canvas(
                        modifier = Modifier
                            .offset { IntOffset((floatIdx * slotPx).roundToInt(), 0) }
                            .width(slotWidthDp)
                            .height(52.dp)
                            .graphicsLayer {
                                scaleX = lensScaleX
                                scaleY = lensScaleY
                            }
                    ) {
                        val cr = lensCornerRadius.toPx()
                        val w = size.width
                        val h = size.height

                        // 1. Inti lensa cembung bening dengan kilau refraksi di tengah
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.34f),
                                    Color.White.copy(alpha = 0.11f),
                                    Color.White.copy(alpha = 0.22f)
                                )
                            ),
                            topLeft = Offset.Zero,
                            size = Size(w, h),
                            cornerRadius = CornerRadius(cr, cr)
                        )

                        // 2. Meniskus tetesan air di puncak lensa
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.56f),
                                    Color.Transparent
                                ),
                                startY = 1.dp.toPx(),
                                endY = h * 0.44f
                            ),
                            topLeft = Offset(w * 0.10f, 1.5.dp.toPx()),
                            size = Size(w * 0.80f, h * 0.40f),
                            cornerRadius = CornerRadius(cr * 0.7f, cr * 0.7f)
                        )

                        // 3. Cincin refraksi lensa kaca cair (kristal bening murni atau kromatik)
                        drawRoundRect(
                            brush = Brush.sweepGradient(
                                colors = when {
                                    cfg.backgroundStyle.isPureClear -> listOf(
                                        Color.White.copy(alpha = 0.96f),
                                        Color(0xFFE4E4E7).copy(alpha = 0.44f),
                                        Color.White.copy(alpha = 0.92f),
                                        Color(0xFFD4D4D8).copy(alpha = 0.36f),
                                        Color.White.copy(alpha = 0.96f)
                                    )
                                    cfg.backgroundStyle.isConanComic -> listOf(
                                        Color(0xFFFDE68A).copy(alpha = 0.98f),
                                        Color(0xFFFBBF24).copy(alpha = 0.92f),
                                        Color(0xFFEF4444).copy(alpha = 0.88f),
                                        Color.White.copy(alpha = 0.88f),
                                        Color(0xFFFDE68A).copy(alpha = 0.98f)
                                    )
                                    cfg.backgroundStyle.isSaitamaComic -> listOf(
                                        Color(0xFFFACC15).copy(alpha = 0.98f),
                                        Color.White.copy(alpha = 0.94f),
                                        Color(0xFFEF4444).copy(alpha = 0.90f),
                                        Color(0xFFFEF08A).copy(alpha = 0.90f),
                                        Color(0xFFFACC15).copy(alpha = 0.98f)
                                    )
                                    cfg.backgroundStyle.isCrimsonLady -> listOf(
                                        Color.White.copy(alpha = 0.96f),
                                        Color(0xFFF43F5E).copy(alpha = 0.94f),
                                        Color(0xFFFCA5A5).copy(alpha = 0.88f),
                                        Color(0xFFE11D48).copy(alpha = 0.90f),
                                        Color.White.copy(alpha = 0.96f)
                                    )
                                    else -> listOf(
                                        Color.White.copy(alpha = 0.98f),
                                        Color(0xFF60A5FA).copy(alpha = 0.94f),
                                        Color(0xFF38BDF8).copy(alpha = 0.85f),
                                        Color(0xFF93C5FD).copy(alpha = 0.92f),
                                        Color(0xFF3B82F6).copy(alpha = 0.84f),
                                        Color.White.copy(alpha = 0.98f)
                                    )
                                },
                                center = Offset(w * 0.5f, h * 0.5f)
                            ),
                            topLeft = Offset(0.8.dp.toPx(), 0.8.dp.toPx()),
                            size = Size((w - 1.6.dp.toPx()).coerceAtLeast(1f), (h - 1.6.dp.toPx()).coerceAtLeast(1f)),
                            cornerRadius = CornerRadius(cr, cr),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NexusDockTabs.forEachIndexed { idx, tab ->
                        val proximity = (1f - abs(floatIdx - idx)).coerceIn(0f, 1f)
                        val highlighted = proximity > 0.45f
                        val scale = if (cfg.reducedAnimation) 1f else 0.95f + proximity * 0.16f
                        val contentColor = if (highlighted) {
                            Color.White
                        } else {
                            NexusColors.TextMuted.copy(alpha = 0.85f)
                        }
                        val interaction = remember { MutableInteractionSource() }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .clip(RoundedCornerShape(lensCornerRadius))
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null
                                ) { onNavigate(tab.route) }
                                .padding(vertical = 6.dp, horizontal = 1.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(if (compact) 18.dp else 20.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                fontSize = if (compact) 9.sp else 10.sp,
                                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationCenterSheet(
    pendingPairings: List<PairingSession>,
    auditLogs: List<AuditLogEntry>,
    onApprovePairing: (String) -> Unit,
    onRejectPairing: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filterMode by remember { mutableStateOf("all") }

    val displayedLogs = remember(auditLogs, filterMode) {
        if (filterMode == "alerts") {
            auditLogs.filter {
                it.status.lowercase() != "success" ||
                    it.action == "ACCESSIBILITY_REVOKED" ||
                    it.action == "APPS_LOCKED_FAILED" ||
                    it.action == "APPS_LOCK_FAILED"
            }
        } else {
            auditLogs
        }
    }

    val style = LocalGlassConfig.current.backgroundStyle
    val sheetBg = when {
        style.isPureClear -> Color(0xEC090A0D)
        style.isConanComic -> Color(0xF2120D0A)
        style.isSaitamaComic -> Color(0xF20D0D11)
        style.isCrimsonLady -> Color(0xF216040A)
        else -> Color(0xF2061436)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        contentColor = NexusColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Notifikasi Aktivitas", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary)
                    Text("Semua aktivitas kunci, kendali, pemasangan & peringatan", fontSize = 12.sp, color = NexusColors.TextMuted)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup", tint = NexusColors.TextMuted)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = filterMode == "all",
                        onClick = { filterMode = "all" },
                        label = { Text("Semua (${auditLogs.size})", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = filterMode == "alerts",
                        onClick = { filterMode = "alerts" },
                        label = { Text("Peringatan", fontSize = 11.sp) }
                    )
                }
                TextButton(onClick = onMarkAllRead) {
                    Text("Tandai Dibaca", fontSize = 11.sp, color = NexusColors.CyanAccent)
                }
            }

            if (pendingPairings.isEmpty() && displayedLogs.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (filterMode == "alerts") "Tidak ada peringatan keamanan saat ini." else "Belum ada aktivitas terbaru.",
                        fontSize = 13.sp,
                        color = NexusColors.TextMuted,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(pendingPairings, key = { "pair_${it.id}" }) { pending ->
                        GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.AmberWarn) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = NexusColors.AmberWarn, modifier = Modifier.size(16.dp))
                                    Text("Permintaan Pemasangan Baru", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = NexusColors.TextPrimary)
                                }
                                Text(
                                    text = "${pending.deviceName ?: "Perangkat Android"} (${pending.model}) · PIN ${pending.pin}",
                                    fontSize = 12.sp,
                                    color = NexusColors.TextMuted
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onApprovePairing(pending.id) }, modifier = Modifier.weight(1f)) {
                                        Text("Setujui")
                                    }
                                    OutlinedButton(onClick = { onRejectPairing(pending.id) }) {
                                        Text("Tolak")
                                    }
                                }
                            }
                        }
                    }

                    items(displayedLogs.take(30), key = { "log_${it.id}" }) { log ->
                        val isAlert = log.status.lowercase() != "success" ||
                            log.action == "ACCESSIBILITY_REVOKED" ||
                            log.action == "APPS_LOCKED_FAILED" ||
                            log.action == "APPS_LOCK_FAILED"
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            accent = if (isAlert) NexusColors.RoseAlert else NexusColors.CyanAccent.copy(alpha = 0.45f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = if (isAlert) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = if (isAlert) NexusColors.RoseAlert else NexusColors.EmeraldOk,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = NexusIdText.actionLabel(log.action),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isAlert) NexusColors.RoseAlert else NexusColors.CyanAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = NexusIdText.auditStatusLabel(log.status),
                                        fontSize = 10.sp,
                                        color = if (isAlert) NexusColors.RoseAlert else NexusColors.EmeraldOk
                                    )
                                }
                                Text(NexusIdText.auditDetails(log.details), fontSize = 12.sp, color = NexusColors.TextPrimary)
                                Text("${NexusIdText.actorLabel(log.actorLabel)} · ${log.timestamp}", fontSize = 10.sp, color = NexusColors.TextMuted)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
