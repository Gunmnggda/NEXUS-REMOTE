package com.nexusremote.controller.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.data.model.PairingSession
import com.nexusremote.controller.ui.navigation.NexusRoutes
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors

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
    val animMs = if (cfg.reducedAnimation) 0 else 200
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadiusOverride = 18.dp,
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
                val bg by animateColorAsState(
                    targetValue = if (selected) cfg.backgroundStyle.primaryGlow.copy(alpha = 0.28f) else Color.Transparent,
                    animationSpec = tween(animMs),
                    label = "subtab_bg"
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) NexusColors.CyanAccent else NexusColors.TextMuted,
                    animationSpec = tween(animMs),
                    label = "subtab_fg"
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(13.dp))
                        .background(bg)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    1.dp,
                                    cfg.backgroundStyle.primaryGlow.copy(alpha = 0.55f),
                                    RoundedCornerShape(13.dp)
                                )
                            } else Modifier
                        )
                        .clickable { onSelect(tab.key) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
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
    val radius = cfg.glassRadius.coerceIn(16f, 28f).dp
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
                                Brush.linearGradient(
                                    listOf(
                                        cfg.backgroundStyle.primaryGlow.copy(alpha = 0.28f),
                                        cfg.backgroundStyle.secondaryGlow.copy(alpha = 0.24f)
                                    )
                                ),
                                RoundedCornerShape(12.dp)
                            )
                            .border(
                                1.dp,
                                cfg.backgroundStyle.primaryGlow.copy(alpha = 0.50f),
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
                                    .background(NexusColors.RoseAlert, CircleShape)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (unreadCount > 99) "99+" else unreadCount.toString(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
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

@Composable
fun FloatingLiquidGlassDock(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    val cfg = LocalGlassConfig.current
    val pillRadius = cfg.glassRadius.coerceIn(22f, 34f).dp
    val animDuration = if (cfg.reducedAnimation) 0 else (260f / cfg.animationSpeed).toInt().coerceIn(100, 600)
    val liquidEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NexusDockTabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) {
                            cfg.backgroundStyle.primaryGlow.copy(alpha = 0.24f + cfg.glowIntensity * 0.14f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(animDuration, easing = liquidEase),
                        label = "dock_pill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) NexusColors.CyanAccent else NexusColors.TextMuted,
                        animationSpec = tween(animDuration, easing = liquidEase),
                        label = "dock_fg"
                    )
                    val scale by animateFloatAsState(
                        targetValue = if (selected && !cfg.reducedAnimation) 1.04f else 0.97f,
                        animationSpec = tween(animDuration, easing = liquidEase),
                        label = "dock_scale"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(pillRadius - 6.dp))
                            .background(pillColor)
                            .then(
                                if (selected) {
                                    Modifier.border(
                                        1.dp,
                                        cfg.backgroundStyle.primaryGlow.copy(alpha = 0.50f),
                                        RoundedCornerShape(pillRadius - 6.dp)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onNavigate(tab.route) }
                            .padding(vertical = 8.dp, horizontal = 1.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(if (compact) 18.dp else 20.dp)
                        )
                        Text(
                            text = tab.label,
                            fontSize = if (compact) 9.sp else 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF00B1222),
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
