@file:OptIn(ExperimentalLayoutApi::class)

package com.nexusremote.controller.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.R
import com.nexusremote.controller.data.model.AppLockStatus
import com.nexusremote.controller.data.model.AuditLogEntry
import com.nexusremote.controller.data.model.DeviceTelemetry
import com.nexusremote.controller.data.model.NexusIdText
import com.nexusremote.controller.ui.components.GlassSubNavBar
import com.nexusremote.controller.ui.components.SubPanelTab
import com.nexusremote.controller.ui.navigation.NexusRoutes
import com.nexusremote.controller.ui.theme.GlassCard
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState
import java.util.Calendar

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    devices: List<DeviceTelemetry>,
    selectedDeviceId: String?,
    wsConnected: Boolean,
    auditLogs: List<AuditLogEntry>,
    updateState: ControllerUpdateUiState,
    reconnectingDeviceId: String? = null,
    onSelectDevice: (String) -> Unit,
    onNavigate: (String) -> Unit,
    onRequestAddDevice: () -> Unit,
    onOpenUpdateOverlay: () -> Unit,
    onReconnectDevice: (String) -> Unit = {}
) {
    val cfg = LocalGlassConfig.current
    val onlineCount = devices.count { it.online }
    val confirmedLockedTotal = devices.sumOf { d ->
        d.apps.count { it.lockStatus == AppLockStatus.LOCKED_CONFIRMED }
    }
    val issueLockTotal = devices.sumOf { d ->
        d.apps.count { it.lockStatus == AppLockStatus.LOCK_FAILED || it.lockStatus == AppLockStatus.LOCK_PENDING }
    }
    val selectedDevice = devices.find { it.id == selectedDeviceId } ?: devices.firstOrNull()
    var activePanel by remember { mutableStateOf("overview") }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 4..10 -> "Selamat Pagi"
            in 11..14 -> "Selamat Siang"
            in 15..17 -> "Selamat Sore"
            else -> "Selamat Malam"
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sidePad = if (maxWidth < 360.dp) 12.dp else 16.dp
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = sidePad, end = sidePad, top = 8.dp, bottom = 136.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        // Jendela etalase artwork hero agar karakter & detail komik/potret tidak tertutup kartu dasbor
        if (cfg.backgroundStyle.hasHeroShowcase) {
            item {
                val style = cfg.backgroundStyle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(136.dp)
                ) {
                    when {
                        style.isAnimeDark -> {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 6.dp, bottom = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Canvas(modifier = Modifier.size(width = 24.dp, height = 14.dp)) {
                                    val crown = Path().apply {
                                        moveTo(size.width * 0.1f, size.height * 0.9f)
                                        lineTo(size.width * 0.05f, size.height * 0.2f)
                                        lineTo(size.width * 0.32f, size.height * 0.58f)
                                        lineTo(size.width * 0.5f, size.height * 0.05f)
                                        lineTo(size.width * 0.68f, size.height * 0.58f)
                                        lineTo(size.width * 0.95f, size.height * 0.2f)
                                        lineTo(size.width * 0.9f, size.height * 0.9f)
                                        close()
                                    }
                                    drawPath(
                                        path = crown,
                                        color = Color.White.copy(alpha = 0.85f),
                                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                                Text(
                                    text = "NEXUS\nREMOTE",
                                    fontSize = 15.sp,
                                    lineHeight = 15.sp,
                                    fontWeight = FontWeight.Black,
                                    fontStyle = FontStyle.Italic,
                                    color = Color.White.copy(alpha = 0.92f)
                                )
                            }
                        }

                        style.isConanComic -> {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 4.dp, bottom = 4.dp)
                                    .background(Color(0xD8140E0A), RoundedCornerShape(12.dp))
                                    .border(1.4.dp, Color(0xFFFBBF24), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(Color(0xFFEF4444), CircleShape)
                                )
                                Text(
                                    text = "CASE #1412 · CONAN",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.6.sp,
                                    color = Color(0xFFFEF3C7)
                                )
                            }
                        }

                        style.isSaitamaComic -> {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 4.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .background(Color(0xFFFACC15), RoundedCornerShape(10.dp))
                                        .border(1.5.dp, Color(0xFF09090B), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "ONE PUNCH!",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black,
                                        fontStyle = FontStyle.Italic,
                                        color = Color(0xFF09090B)
                                    )
                                }
                                Image(
                                    painter = painterResource(id = R.drawable.nexus_theme_saitama_chibi),
                                    contentDescription = "Chibi Saitama",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, Color(0xFFFACC15), CircleShape)
                                )
                            }
                        }

                        style.isCrimsonLady -> {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 4.dp, bottom = 4.dp)
                                    .background(Color(0xC824050F), RoundedCornerShape(999.dp))
                                    .border(1.1.dp, Color(0xFFF43F5E), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 11.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .background(Color(0xFFF43F5E), CircleShape)
                                )
                                Text(
                                    text = "CRIMSON SILK · NEXUS",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFE4E6)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Spanduk Pemberitahuan Pembaruan (hanya info — konfirmasi dilakukan di popup dialog)
        val availUpdate = updateState.available
        if (availUpdate != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenUpdateOverlay)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = NexusColors.CyanAccent)
                            Column {
                                Text(
                                    text = "Versi baru v${availUpdate.versionName} tersedia",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary
                                )
                                Text(
                                    text = "Ketuk untuk melihat apa yang baru & konfirmasi perbarui.",
                                    fontSize = 11.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                        }
                        Text(
                            text = "Lihat",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = NexusColors.CyanAccent
                        )
                    }
                }
            }
        }

        // Panel Navigasi Sub-Dasbor Beranda agar tidak menumpuk
        item {
            GlassSubNavBar(
                tabs = listOf(
                    SubPanelTab("overview", "Ringkasan"),
                    SubPanelTab("devices", "Perangkat (${devices.size})"),
                    SubPanelTab("activity", "Aktivitas (${auditLogs.size})")
                ),
                selectedKey = activePanel,
                onSelect = { activePanel = it }
            )
        }

        if (activePanel == "overview") {
            // Hero Greeting & Status Koneksi
            item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    accent = cfg.backgroundStyle.primaryGlow
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .background(
                                            when {
                                                cfg.backgroundStyle.isCobaltLiquid -> Brush.linearGradient(
                                                    listOf(
                                                        Color(0xFF60A5FA).copy(alpha = 0.55f),
                                                        Color(0xFF1D4ED8).copy(alpha = 0.45f)
                                                    )
                                                )
                                                cfg.backgroundStyle.isConanComic -> Brush.linearGradient(
                                                    listOf(
                                                        Color(0xFFFBBF24).copy(alpha = 0.42f),
                                                        Color(0xFFEF4444).copy(alpha = 0.36f)
                                                    )
                                                )
                                                cfg.backgroundStyle.isSaitamaComic -> Brush.linearGradient(
                                                    listOf(
                                                        Color(0xFFFACC15).copy(alpha = 0.48f),
                                                        Color(0xFFEF4444).copy(alpha = 0.36f)
                                                    )
                                                )
                                                cfg.backgroundStyle.isCrimsonLady -> Brush.linearGradient(
                                                    listOf(
                                                        Color(0xFFF43F5E).copy(alpha = 0.50f),
                                                        Color(0xFF881337).copy(alpha = 0.48f)
                                                    )
                                                )
                                                cfg.backgroundStyle.isAnimeDark -> Brush.linearGradient(
                                                    listOf(
                                                        Color.White.copy(alpha = 0.24f),
                                                        Color.White.copy(alpha = 0.08f)
                                                    )
                                                )
                                                else -> Brush.linearGradient(
                                                    listOf(
                                                        Color.White.copy(alpha = 0.20f),
                                                        Color.White.copy(alpha = 0.06f)
                                                    )
                                                )
                                            },
                                            RoundedCornerShape(14.dp)
                                        )
                                        .border(
                                            1.dp,
                                            when {
                                                cfg.backgroundStyle.isCobaltLiquid -> Color(0xCC93C5FD)
                                                cfg.backgroundStyle.isConanComic -> Color(0xCCFBBF24)
                                                cfg.backgroundStyle.isSaitamaComic -> Color(0xCCFACC15)
                                                cfg.backgroundStyle.isCrimsonLady -> Color(0xCCF43F5E)
                                                else -> Color.White.copy(alpha = 0.72f)
                                            },
                                            RoundedCornerShape(14.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = Color.White
                                    )
                                }
                                Column {
                                    Text(
                                        text = greeting,
                                        fontSize = 12.sp,
                                        color = if (cfg.backgroundStyle.isCobaltLiquid) Color(0xFFDBEAFE) else NexusColors.TextMuted,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "NEXUS REMOTE",
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = NexusColors.TextPrimary
                                    )
                                }
                            }

                            val statusDotColor = when {
                                !wsConnected -> NexusColors.AmberWarn
                                cfg.backgroundStyle.isPureClear && !cfg.backgroundStyle.isAnimeDark -> Color(0xFFFAFAFA)
                                else -> Color(0xFF22C55E)
                            }
                            Row(
                                modifier = Modifier
                                    .background(
                                        when {
                                            cfg.backgroundStyle.isCobaltLiquid -> Color(0x281D4ED8)
                                            cfg.backgroundStyle.isCrimsonLady -> Color(0x309F1239)
                                            else -> Color.White.copy(alpha = 0.08f)
                                        },
                                        RoundedCornerShape(999.dp)
                                    )
                                    .border(
                                        1.dp,
                                        when {
                                            cfg.backgroundStyle.isCobaltLiquid -> Color(0x6693C5FD)
                                            cfg.backgroundStyle.isConanComic -> Color(0x70FBBF24)
                                            cfg.backgroundStyle.isSaitamaComic -> Color(0x75FACC15)
                                            cfg.backgroundStyle.isCrimsonLady -> Color(0x70F43F5E)
                                            else -> Color.White.copy(alpha = 0.35f)
                                        },
                                        RoundedCornerShape(999.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .background(statusDotColor, CircleShape)
                                )
                                Text(
                                    text = if (wsConnected) "Langsung" else "Menyambung",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NexusColors.TextPrimary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(NexusColors.InnerSurface, RoundedCornerShape(12.dp))
                                .border(0.9.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                                .clickable { onNavigate(NexusRoutes.SETTINGS) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Tema: ${cfg.backgroundStyle.label} - ${(cfg.glassTransparency * 100).toInt()}%",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NexusColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Ubah Tema",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = NexusColors.TextPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SummaryStatPill(
                                label = "Perangkat Aktif",
                                value = "$onlineCount / ${devices.size}",
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            SummaryStatPill(
                                label = "Terkunci Aktif",
                                value = "$confirmedLockedTotal",
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            if (issueLockTotal > 0) {
                                SummaryStatPill(
                                    label = "Tertunda/Gagal",
                                    value = "$issueLockTotal",
                                    color = NexusColors.AmberWarn,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        val primaryCtaBrush = when {
                            cfg.backgroundStyle.isAnimeDark -> Brush.horizontalGradient(
                                listOf(Color(0xFFF4F4F5), Color(0xFFD4D4D8), Color(0xFFE4E4E7))
                            )
                            cfg.backgroundStyle.isConanComic -> Brush.horizontalGradient(
                                listOf(Color(0xFFFDE68A), Color(0xFFFBBF24), Color(0xFFF59E0B))
                            )
                            cfg.backgroundStyle.isSaitamaComic -> Brush.horizontalGradient(
                                listOf(Color(0xFFFEF08A), Color(0xFFFACC15), Color(0xFFEAB308))
                            )
                            cfg.backgroundStyle.isCrimsonLady -> Brush.horizontalGradient(
                                listOf(Color(0xFFF43F5E), Color(0xFFE11D48), Color(0xFF9F1239))
                            )
                            cfg.backgroundStyle.isCobaltLiquid -> Brush.horizontalGradient(
                                listOf(Color(0xFF60A5FA), Color(0xFF3B82F6), Color(0xFF2563EB))
                            )
                            else -> Brush.horizontalGradient(
                                listOf(Color(0x2EFFFFFF), Color(0x16FFFFFF), Color(0x28FFFFFF))
                            )
                        }
                        val primaryCtaContentColor = if (
                            cfg.backgroundStyle.isAnimeDark ||
                            cfg.backgroundStyle.isConanComic ||
                            cfg.backgroundStyle.isSaitamaComic
                        ) Color(0xFF090A0D) else Color.White
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(primaryCtaBrush)
                                .border(
                                    1.1.dp,
                                    when {
                                        cfg.backgroundStyle.isCobaltLiquid -> Color(0xCCDBEAFE)
                                        cfg.backgroundStyle.isConanComic -> Color(0xFFFEF3C7)
                                        cfg.backgroundStyle.isSaitamaComic -> Color(0xFF09090B)
                                        cfg.backgroundStyle.isCrimsonLady -> Color(0xCCFECDD3)
                                        cfg.backgroundStyle.isAnimeDark -> Color.White.copy(alpha = 0.85f)
                                        else -> Color.White.copy(alpha = 0.58f)
                                    },
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onRequestAddDevice()
                                    onNavigate(NexusRoutes.DEVICE_MANAGER)
                                }
                                .padding(vertical = 11.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = primaryCtaContentColor, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Pasangkan HP Target Baru",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                color = primaryCtaContentColor
                            )
                        }
                    }
                }
            }

            // Banner Kesiapan / Panduan
            item {
                AnimatedVisibility(
                    visible = selectedDevice != null || devices.isEmpty(),
                    enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
                ) {
                    if (devices.isEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.CyanAccent) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Cara Mulai Menggunakan (3 Langkah)", fontWeight = FontWeight.Bold, color = NexusColors.TextPrimary, fontSize = 14.sp)
                                GuideStepLine("1", "Pasang aplikasi NEXUS Agen terpisah di HP target, lalu ketuk 'Pasangkan HP Target Baru' di atas untuk membuat QR & PIN.")
                                GuideStepLine("2", "Buka NEXUS di HP target, aktifkan izin wajib di awal, lalu pindai QR atau masukkan PIN.")
                                GuideStepLine("3", "Setujui pemasangan di Pengendali. Aplikasi terkunci otomatis keluar (Force Close) saat dibuka.")
                            }
                        }
                    } else if (selectedDevice != null) {
                        val agentReady = selectedDevice.isDeviceOwner || selectedDevice.hasAccessibilityPermission
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            accent = if (agentReady) NexusColors.EmeraldOk else NexusColors.AmberWarn
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (agentReady) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = if (agentReady) NexusColors.EmeraldOk else NexusColors.AmberWarn
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (agentReady) {
                                            "Target Aktif: ${selectedDevice.name} (Force Close Siap)"
                                        } else {
                                            "Perhatian ${selectedDevice.name}: Aksesibilitas Belum Aktif"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = NexusColors.TextPrimary
                                    )
                                    Text(
                                        text = if (agentReady) {
                                            "Aplikasi terkunci akan otomatis menutup saat dibuka di perangkat ini."
                                        } else {
                                            "Buka tab Izin di aplikasi NEXUS pada HP target dan aktifkan Layanan Aksesibilitas."
                                        },
                                        fontSize = 11.sp,
                                        color = NexusColors.TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedDevice != null && !selectedDevice.online) {
                item {
                    val isReconnecting = reconnectingDeviceId == selectedDevice.id
                    GlassCard(modifier = Modifier.fillMaxWidth(), accent = NexusColors.AmberWarn) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = NexusColors.AmberWarn, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "${selectedDevice.name} Sedang Terputus",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = NexusColors.TextPrimary
                                )
                            }
                            Text(
                                text = "Jika HP target sudah kembali aktif, ketuk Hubungkan Kembali untuk menyambungkan otomatis tanpa daftar ulang kode.",
                                fontSize = 11.sp,
                                color = NexusColors.TextMuted
                            )
                            val reconnectBrush = when {
                                cfg.backgroundStyle.isAnimeDark -> Brush.horizontalGradient(
                                    listOf(Color(0xFFF4F4F5), Color(0xFFD4D4D8))
                                )
                                cfg.backgroundStyle.isConanComic -> Brush.horizontalGradient(
                                    listOf(Color(0xFFFDE68A), Color(0xFFFBBF24))
                                )
                                cfg.backgroundStyle.isSaitamaComic -> Brush.horizontalGradient(
                                    listOf(Color(0xFFFEF08A), Color(0xFFFACC15))
                                )
                                cfg.backgroundStyle.isCrimsonLady -> Brush.horizontalGradient(
                                    listOf(Color(0xFFF43F5E), Color(0xFFBE123C))
                                )
                                cfg.backgroundStyle.isCobaltLiquid -> Brush.horizontalGradient(
                                    listOf(Color(0xFFDBEAFE), Color(0xFF93C5FD))
                                )
                                else -> Brush.horizontalGradient(
                                    listOf(Color(0x28FFFFFF), Color(0x14FFFFFF))
                                )
                            }
                            val reconnectFg = if (
                                cfg.backgroundStyle.isAnimeDark ||
                                cfg.backgroundStyle.isCobaltLiquid ||
                                cfg.backgroundStyle.isConanComic ||
                                cfg.backgroundStyle.isSaitamaComic
                            ) Color(0xFF090A0D) else Color.White
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(reconnectBrush)
                                    .border(
                                        1.dp,
                                        when {
                                            cfg.backgroundStyle.isCobaltLiquid -> Color.White.copy(alpha = 0.85f)
                                            cfg.backgroundStyle.isConanComic -> Color(0xFFFEF3C7)
                                            cfg.backgroundStyle.isSaitamaComic -> Color(0xFF09090B)
                                            cfg.backgroundStyle.isCrimsonLady -> Color(0xCCFECDD3)
                                            else -> Color.White.copy(alpha = 0.55f)
                                        },
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable(enabled = !isReconnecting) { onReconnectDevice(selectedDevice.id) }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isReconnecting) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = reconnectFg)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = reconnectFg, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isReconnecting) "Menghubungkan Kembali..." else "Hubungkan Kembali",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    color = reconnectFg
                                )
                            }
                        }
                    }
                }
            }

            // Quick Actions & Shortcuts
            item {
                val isComicSlash = cfg.backgroundStyle.isAnimeDark || cfg.backgroundStyle.isSaitamaComic
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isComicSlash) {
                            Box(
                                modifier = Modifier
                                    .size(width = 3.5.dp, height = 16.dp)
                                    .background(
                                        when {
                                            cfg.backgroundStyle.isCobaltLiquid -> Color(0xFF60A5FA)
                                            cfg.backgroundStyle.isConanComic -> Color(0xFFFBBF24)
                                            cfg.backgroundStyle.isCrimsonLady -> Color(0xFFF43F5E)
                                            else -> Color.White
                                        },
                                        RoundedCornerShape(999.dp)
                                    )
                            )
                        }
                        Text(
                            text = "Menu Cepat & Pintasan",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontStyle = if (isComicSlash) FontStyle.Italic else FontStyle.Normal,
                            color = NexusColors.TextPrimary
                        )
                        if (isComicSlash) {
                            Text(
                                text = "///",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                fontStyle = FontStyle.Italic,
                                color = if (cfg.backgroundStyle.isSaitamaComic) Color(0xFFFACC15) else Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                    if (isComicSlash) {
                        Text(
                            text = "///",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            fontStyle = FontStyle.Italic,
                            color = if (cfg.backgroundStyle.isSaitamaComic) Color(0xFFFACC15) else Color.White.copy(alpha = 0.92f)
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Monitor Perangkat",
                            subtitle = "Baterai, RAM, Jaringan",
                            icon = Icons.Rounded.Analytics,
                            accent = NexusColors.CyanAccent,
                            onClick = { onNavigate(NexusRoutes.DEVICE_MONITOR) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            title = "Pengunci Aplikasi",
                            subtitle = "$confirmedLockedTotal Force Close",
                            icon = Icons.Rounded.Lock,
                            accent = NexusColors.VioletAccent,
                            onClick = { onNavigate(NexusRoutes.APP_LOCKER) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            title = "Kendali Jarak Jauh",
                            subtitle = "Senter, Audio, Layar",
                            icon = Icons.Rounded.Tune,
                            accent = NexusColors.BlueAccent,
                            onClick = { onNavigate(NexusRoutes.REMOTE_CONTROL) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickActionTile(
                            title = "Live Screen",
                            subtitle = "Layar Real-Time & Sentuh",
                            icon = Icons.Rounded.CastConnected,
                            accent = NexusColors.CyanAccent,
                            onClick = { onNavigate(NexusRoutes.LIVE_SCREEN) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    QuickActionTile(
                        title = "Info & Pengembang",
                        subtitle = "Gunn Manggda · v${BuildConfig.VERSION_NAME}",
                        icon = Icons.Rounded.Info,
                        accent = NexusColors.EmeraldOk,
                        onClick = { onNavigate(NexusRoutes.INFO) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (activePanel == "devices") {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Perangkat Terhubung (${devices.size})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = NexusColors.TextPrimary
                    )
                    Text(
                        text = "Kelola",
                        fontSize = 12.sp,
                        color = NexusColors.CyanAccent,
                        modifier = Modifier.clickable { onNavigate(NexusRoutes.DEVICE_MANAGER) }
                    )
                }
            }

            if (devices.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = NexusColors.TextMuted,
                                modifier = Modifier.size(32.dp)
                            )
                            Text("Belum Ada Perangkat Terhubung", fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary)
                            Text(
                                "Ketuk tab Ringkasan lalu pilih Pasangkan HP Target Baru untuk membuat Kode QR.",
                                fontSize = 12.sp,
                                color = NexusColors.TextMuted
                            )
                        }
                    }
                }
            }

            items(devices, key = { it.id }) { device ->
                val selected = device.id == selectedDeviceId
                val lockedCount = device.apps.count { it.lockStatus == AppLockStatus.LOCKED_CONFIRMED }
                val failedCount = device.apps.count { it.lockStatus == AppLockStatus.LOCK_FAILED }
                val ramPct = if (device.ramTotalMb > 0) (device.ramUsedMb * 100) / device.ramTotalMb else 0

                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .clickable { onSelectDevice(device.id) },
                    accent = if (selected) NexusColors.CyanAccent else null
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (selected) "${device.name} · Terpilih" else device.name,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) NexusColors.CyanAccent else NexusColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${device.manufacturer} ${device.model} · Android ${device.androidVersion}",
                                    fontSize = 12.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(if (device.online) NexusColors.EmeraldOk else NexusColors.TextMuted, CircleShape)
                                )
                                Text(
                                    text = if (device.online) "Aktif" else "Terputus",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (device.online) NexusColors.EmeraldOk else NexusColors.TextMuted
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = NexusColors.EmeraldOk, modifier = Modifier.size(15.dp))
                                Text("${device.batteryLevel}%", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.Memory, contentDescription = null, tint = NexusColors.CyanAccent, modifier = Modifier.size(15.dp))
                                Text("RAM $ramPct%", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = NexusColors.VioletAccent, modifier = Modifier.size(15.dp))
                                Text("$lockedCount Terkunci", fontSize = 12.sp, color = NexusColors.TextPrimary)
                            }
                        }

                        if (!device.isDeviceOwner && !device.hasAccessibilityPermission) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(NexusColors.RoseAlert.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                                    .border(1.dp, NexusColors.RoseAlert.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = NexusColors.RoseAlert, modifier = Modifier.size(14.dp))
                                Text(
                                    text = "Izin Aksesibilitas belum aktif di Agen (${if (failedCount > 0) "$failedCount gagal kunci" else "Force Close nonaktif"})",
                                    fontSize = 11.sp,
                                    color = Color(0xFFFDA4AF)
                                )
                            }
                        }

                        if (!device.online) {
                            val isReconnecting = reconnectingDeviceId == device.id
                            Button(
                                onClick = { onReconnectDevice(device.id) },
                                enabled = !isReconnecting,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NexusColors.AmberWarn,
                                    contentColor = NexusColors.CanvasDeep
                                )
                            ) {
                                if (isReconnecting) {
                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = NexusColors.CanvasDeep)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isReconnecting) "Menghubungkan Kembali..." else "Hubungkan Kembali",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSelectDevice(device.id)
                                    onNavigate(NexusRoutes.LIVE_SCREEN)
                                },
                                modifier = Modifier.weight(1f).widthIn(min = 96.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.CastConnected, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Live Layar", fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    onSelectDevice(device.id)
                                    onNavigate(NexusRoutes.DEVICE_MONITOR)
                                },
                                modifier = Modifier.weight(1f).widthIn(min = 96.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Monitor", fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    onSelectDevice(device.id)
                                    onNavigate(NexusRoutes.APP_LOCKER)
                                },
                                modifier = Modifier.weight(1f).widthIn(min = 88.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Kunci", fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        if (activePanel == "activity") {
            item {
                Text(
                    text = "Aktivitas Terbaru (${auditLogs.size})",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NexusColors.TextPrimary
                )
            }
            if (auditLogs.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Belum ada catatan aktivitas perangkat.",
                            fontSize = 12.sp,
                            color = NexusColors.TextMuted,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(auditLogs.take(20), key = { it.id }) { log ->
                    GlassCard(modifier = Modifier.fillMaxWidth().animateItem()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = NexusIdText.actionLabel(log.action),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = NexusColors.CyanAccent
                                )
                                Text(
                                    text = NexusIdText.auditStatusLabel(log.status),
                                    fontSize = 10.sp,
                                    color = NexusColors.TextMuted
                                )
                            }
                            Text(NexusIdText.auditDetails(log.details), fontSize = 12.sp, color = NexusColors.TextPrimary)
                        }
                    }
                }
            }
        }

        // Versi APK paling bawah
        item {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "NEXUS REMOTE · Versi ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    fontSize = 11.sp,
                    color = NexusColors.TextMuted
                )
            }
        }
    }
    }
}

@Composable
private fun GuideStepLine(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .background(NexusColors.CyanAccent.copy(alpha = 0.22f), CircleShape)
                .border(1.dp, NexusColors.CyanAccent.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(number, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = NexusColors.CyanAccent)
        }
        Text(text, fontSize = 12.sp, color = NexusColors.TextMuted, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SummaryStatPill(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(NexusColors.InnerSurface, RoundedCornerShape(14.dp))
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = color)
        Text(label, fontSize = 10.sp, color = NexusColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = LocalGlassConfig.current
    val style = cfg.backgroundStyle
    val iconBoxBg = when {
        style.isCobaltLiquid -> Brush.linearGradient(listOf(Color(0xFF60A5FA).copy(alpha = 0.56f), Color(0xFF1D4ED8).copy(alpha = 0.45f)))
        style.isConanComic -> Brush.linearGradient(listOf(Color(0xFFFBBF24).copy(alpha = 0.42f), Color(0xFFEF4444).copy(alpha = 0.36f)))
        style.isSaitamaComic -> Brush.linearGradient(listOf(Color(0xFFFACC15).copy(alpha = 0.45f), Color(0xFFEF4444).copy(alpha = 0.34f)))
        style.isCrimsonLady -> Brush.linearGradient(listOf(Color(0xFFF43F5E).copy(alpha = 0.50f), Color(0xFF881337).copy(alpha = 0.45f)))
        else -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f)))
    }
    val iconBoxBorder = when {
        style.isCobaltLiquid -> Color(0xCC93C5FD)
        style.isConanComic -> Color(0xCCFBBF24)
        style.isSaitamaComic -> Color(0xCCFACC15)
        style.isCrimsonLady -> Color(0xCCF43F5E)
        else -> Color.White.copy(alpha = 0.58f)
    }

    GlassCard(
        modifier = modifier.clickable(onClick = onClick),
        accent = accent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(iconBoxBg, RoundedCornerShape(10.dp))
                        .border(1.dp, iconBoxBorder, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = NexusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 11.sp, color = NexusColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = NexusColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
