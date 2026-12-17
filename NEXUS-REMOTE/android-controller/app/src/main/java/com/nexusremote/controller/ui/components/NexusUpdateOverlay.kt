package com.nexusremote.controller.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState

private fun buildChamferCardPath(w: Float, h: Float, c: Float): Path {
    return Path().apply {
        moveTo(c, 0f)
        lineTo(w - c * 1.15f, 0f)
        lineTo(w, c * 1.15f)
        lineTo(w, h - c)
        lineTo(w - c, h)
        lineTo(c * 1.25f, h)
        lineTo(0f, h - c * 1.25f)
        lineTo(0f, c)
        close()
    }
}

@Composable
fun NexusUpdateOverlayDialog(
    updateState: ControllerUpdateUiState,
    onDismiss: () -> Unit,
    onUpdateNow: () -> Unit,
    onOpenInstallPermission: () -> Unit
) {
    val info = updateState.available ?: return
    val changelog = remember(info.changelogItems, info.releaseNotes) {
        if (info.changelogItems.isNotEmpty()) {
            info.changelogItems
        } else {
            listOf(
                "Peningkatan performa aplikasi.",
                "Perbaikan bug dan error.",
                "Optimalisasi tampilan & Live Screen.",
                "Peningkatan stabilitas sistem.",
                "Pembaruan fitur keamanan terbaru."
            )
        }
    }

    val density = LocalDensity.current
    val chamferPx = with(density) { 18.dp.toPx() }
    val cardShape = remember(chamferPx) {
        GenericShape { size, _ ->
            addPath(buildChamferCardPath(size.width, size.height, chamferPx))
        }
    }
    val ribbonSlantPx = with(density) { 16.dp.toPx() }
    val ribbonShape = remember(ribbonSlantPx) {
        GenericShape { size, _ ->
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width - ribbonSlantPx, size.height)
            lineTo(0f, size.height)
            close()
        }
    }
    val ctaCutPx = with(density) { 12.dp.toPx() }
    val ctaShape = remember(ctaCutPx) {
        GenericShape { size, _ ->
            moveTo(ctaCutPx, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - ctaCutPx)
            lineTo(size.width - ctaCutPx, size.height)
            lineTo(0f, size.height)
            lineTo(0f, ctaCutPx)
            close()
        }
    }

    val changelogIcons = remember {
        listOf(
            Icons.Rounded.RocketLaunch,
            Icons.Rounded.Build,
            Icons.Rounded.Tune,
            Icons.Rounded.VerifiedUser,
            Icons.Rounded.CardGiftcard
        )
    }

    val cfg = LocalGlassConfig.current
    val style = cfg.backgroundStyle
    val isPureClear = style.isPureClear
    val isConan = style.isConanComic
    val isSaitama = style.isSaitamaComic
    val isCrimson = style.isCrimsonLady
    val clarity = cfg.glassTransparency.coerceIn(0.15f, 0.95f)
    val glassFillTop = ((1f - clarity) * 0.24f + 0.06f).coerceIn(0.05f, 0.28f)
    val glassFillBot = (glassFillTop * 0.55f).coerceIn(0.03f, 0.16f)

    val dimScrimColor = when {
        isConan -> Color(0xC60D0906)
        isSaitama -> Color(0xC608080B)
        isCrimson -> Color(0xC60F0308)
        isPureClear -> Color(0xB8050608)
        else -> Color(0xC9020612)
    }
    val cardBgBrush = when {
        isConan -> Brush.verticalGradient(
            listOf(
                Color(0xFF211710).copy(alpha = (0.88f - clarity * 0.22f).coerceIn(0.62f, 0.92f)),
                Color(0xFF100B07).copy(alpha = (0.92f - clarity * 0.20f).coerceIn(0.68f, 0.96f))
            )
        )
        isSaitama -> Brush.verticalGradient(
            listOf(
                Color(0xFF1A1A20).copy(alpha = (0.88f - clarity * 0.22f).coerceIn(0.62f, 0.92f)),
                Color(0xFF0A0A0D).copy(alpha = (0.92f - clarity * 0.20f).coerceIn(0.68f, 0.96f))
            )
        )
        isCrimson -> Brush.verticalGradient(
            listOf(
                Color(0xFF2B0713).copy(alpha = (0.88f - clarity * 0.22f).coerceIn(0.62f, 0.92f)),
                Color(0xFF0E0206).copy(alpha = (0.92f - clarity * 0.20f).coerceIn(0.68f, 0.96f))
            )
        )
        isPureClear -> Brush.verticalGradient(
            listOf(
                Color(0xFF14161B).copy(alpha = (0.72f - clarity * 0.36f).coerceIn(0.32f, 0.72f)),
                Color(0xFF0A0B0E).copy(alpha = (0.78f - clarity * 0.34f).coerceIn(0.38f, 0.78f))
            )
        )
        else -> Brush.verticalGradient(listOf(Color(0xF5071834), Color(0xF7040E22), Color(0xFA020816)))
    }
    val sheenColor = when {
        isConan -> Color(0x1AFBBF24)
        isSaitama -> Color(0x1AFACC15)
        isCrimson -> Color(0x1AF43F5E)
        isPureClear -> Color(0x14FFFFFF)
        else -> Color(0x1622D3EE)
    }
    val topGlowColor = when {
        isConan -> Color(0x2EFBBF24)
        isSaitama -> Color(0x2CFACC15)
        isCrimson -> Color(0x2EF43F5E)
        isPureClear -> Color.White.copy(alpha = glassFillTop)
        else -> Color(0x2800E5FF)
    }
    val outerBorderGlow = when {
        isConan -> Color(0x44FBBF24)
        isSaitama -> Color(0x44FACC15)
        isCrimson -> Color(0x48F43F5E)
        isPureClear -> Color(0x36FFFFFF)
        else -> Color(0x4400E5FF)
    }
    val innerRimBrush = when {
        isConan -> Brush.linearGradient(listOf(Color(0xFFFDE68A), Color(0xFFEF4444), Color(0xFFFBBF24)))
        isSaitama -> Brush.linearGradient(listOf(Color(0xFFFACC15), Color.White.copy(alpha = 0.88f), Color(0xFFEF4444)))
        isCrimson -> Brush.linearGradient(listOf(Color(0xFFFDA4AF), Color(0xFFF43F5E), Color(0xFFE11D48)))
        isPureClear -> Brush.linearGradient(listOf(Color.White.copy(alpha = 0.92f), Color(0xFFD4D4D8).copy(alpha = 0.52f), Color.White))
        else -> Brush.linearGradient(listOf(Color(0xFF00F0FF), Color(0xFF0EA5E9), Color(0xFF22E4FF)))
    }
    val accentMain = when {
        isConan -> Color(0xFFFDE68A)
        isSaitama -> Color(0xFFFACC15)
        isCrimson -> Color(0xFFFDA4AF)
        isPureClear -> Color.White
        else -> Color(0xFF22E4FF)
    }
    val closeChipBg = when {
        isConan -> Color(0x26FBBF24)
        isSaitama -> Color(0x26FACC15)
        isCrimson -> Color(0x2AF43F5E)
        isPureClear -> Color(0x1EFFFFFF)
        else -> Color(0x2238BDF8)
    }
    val closeChipBorder = when {
        isConan -> Color(0x66FBBF24)
        isSaitama -> Color(0x66FACC15)
        isCrimson -> Color(0x66F43F5E)
        isPureClear -> Color(0x48FFFFFF)
        else -> Color(0x4438BDF8)
    }
    val oldVersionBg = when {
        isConan -> Color(0x8C18100A)
        isSaitama -> Color(0x8C141418)
        isCrimson -> Color(0x8C210610)
        isPureClear -> Color.White.copy(alpha = glassFillBot)
        else -> Color(0xCC061329)
    }
    val oldVersionBorder = when {
        isConan -> Color(0x55FBBF24)
        isSaitama -> Color(0x50FACC15)
        isCrimson -> Color(0x55F43F5E)
        isPureClear -> Color(0x44FFFFFF)
        else -> Color(0xFF2B4C78)
    }
    val chevronLeft = when {
        isConan -> Color(0xFFEF4444)
        isSaitama -> Color(0xFFEF4444)
        isCrimson -> Color(0xFFE11D48)
        isPureClear -> Color(0xFFA1A1AA)
        else -> Color(0xFF00C8FF)
    }
    val newVerBrush = when {
        isConan -> Brush.horizontalGradient(listOf(Color(0xFFFDE68A), Color(0xFFFBBF24)))
        isSaitama -> Brush.horizontalGradient(listOf(Color(0xFFFEF08A), Color(0xFFFACC15)))
        isCrimson -> Brush.horizontalGradient(listOf(Color(0xFFFB7185), Color(0xFFE11D48)))
        isPureClear -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.94f), Color(0xFFE4E4E7)))
        else -> Brush.horizontalGradient(listOf(Color(0xFF7BF4FF), Color(0xFF1CCBFF)))
    }
    val newVerTextColor = when {
        isConan -> Color(0xFF140D05)
        isSaitama -> Color(0xFF09090B)
        isCrimson -> Color.White
        isPureClear -> Color(0xFF090A0D)
        else -> Color(0xFF031226)
    }
    val dividerBrush = when {
        isConan -> Brush.horizontalGradient(listOf(Color(0x33FBBF24), Color(0xCCFDE68A), Color(0x44EF4444)))
        isSaitama -> Brush.horizontalGradient(listOf(Color(0x33FACC15), Color(0xCCFACC15), Color(0x44EF4444)))
        isCrimson -> Brush.horizontalGradient(listOf(Color(0x33F43F5E), Color(0xCCFDA4AF), Color(0x44E11D48)))
        isPureClear -> Brush.horizontalGradient(listOf(Color(0x22FFFFFF), Color(0x99FFFFFF), Color(0x22FFFFFF)))
        else -> Brush.horizontalGradient(listOf(Color(0x3300E5FF), Color(0xCC1EE6FF), Color(0x5500E5FF)))
    }
    val ribbonBrush = when {
        isConan -> Brush.horizontalGradient(listOf(Color(0xFFFDE68A), Color(0xFFFBBF24), Color(0xFFEF4444)))
        isSaitama -> Brush.horizontalGradient(listOf(Color(0xFFFEF08A), Color(0xFFFACC15), Color(0xFFEF4444)))
        isCrimson -> Brush.horizontalGradient(listOf(Color(0xFFFDA4AF), Color(0xFFF43F5E), Color(0xFFBE123C)))
        isPureClear -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.94f), Color(0xFFD4D4D8)))
        else -> Brush.horizontalGradient(listOf(Color(0xFF72F2FF), Color(0xFF12B9F5), Color(0xFF0284C7)))
    }
    val ctaBrush = when {
        isConan -> Brush.horizontalGradient(listOf(Color(0xFFFDE68A), Color(0xFFFBBF24)))
        isSaitama -> Brush.horizontalGradient(listOf(Color(0xFFFEF08A), Color(0xFFFACC15)))
        isCrimson -> Brush.horizontalGradient(listOf(Color(0xFFF43F5E), Color(0xFFE11D48), Color(0xFFBE123C)))
        isPureClear -> Brush.horizontalGradient(listOf(Color.White, Color(0xFFE4E4E7)))
        else -> Brush.horizontalGradient(listOf(Color(0xFF24D6FF), Color(0xFF389BFF), Color(0xFF3B6EFF)))
    }
    val ctaTextColor = when {
        isConan || isSaitama || isPureClear -> Color(0xFF090A0D)
        else -> Color.White
    }

    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    val isDownloading = updateState.downloadingProgress != null

    Dialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isDownloading,
            dismissOnClickOutside = !isDownloading
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(dimScrimColor)
                .clickable(
                    interactionSource = backdropInteraction,
                    indication = null,
                    onClick = { if (!isDownloading) onDismiss() }
                )
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 392.dp)
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = {}
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(cardBgBrush)
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height

                        for (idx in 0..3) {
                            val startX = w * (0.64f + idx * 0.085f)
                            val p = Path().apply {
                                moveTo(startX, 0f)
                                lineTo(startX + w * 0.045f, 0f)
                                lineTo(startX - w * 0.14f, h * 0.34f)
                                lineTo(startX - w * 0.185f, h * 0.34f)
                                close()
                            }
                            drawPath(p, color = sheenColor)
                        }

                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(topGlowColor, Color.Transparent),
                                center = Offset(w * 0.5f, 0f),
                                radius = w * 0.55f
                            ),
                            radius = w * 0.55f,
                            center = Offset(w * 0.5f, 0f)
                        )

                        val borderPath = buildChamferCardPath(w, h, chamferPx)
                        drawPath(
                            path = borderPath,
                            color = outerBorderGlow,
                            style = Stroke(width = 7.5f, join = StrokeJoin.Miter)
                        )
                        drawPath(
                            path = borderPath,
                            brush = innerRimBrush,
                            style = Stroke(width = 3.2f, join = StrokeJoin.Miter)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Canvas(modifier = Modifier.size(30.dp)) {
                                    val w = size.width
                                    val h = size.height
                                    val tri = Path().apply {
                                        moveTo(w * 0.5f, h * 0.10f)
                                        lineTo(w * 0.92f, h * 0.86f)
                                        lineTo(w * 0.08f, h * 0.86f)
                                        close()
                                    }
                                    drawPath(
                                        path = tri,
                                        color = accentMain,
                                        style = Stroke(width = 3.2f, join = StrokeJoin.Round, cap = StrokeCap.Round)
                                    )
                                    drawLine(
                                        color = accentMain,
                                        start = Offset(w * 0.5f, h * 0.37f),
                                        end = Offset(w * 0.5f, h * 0.60f),
                                        strokeWidth = 3.2f,
                                        cap = StrokeCap.Round
                                    )
                                    drawCircle(
                                        color = accentMain,
                                        radius = 2.1f,
                                        center = Offset(w * 0.5f, h * 0.72f)
                                    )
                                }

                                Text(
                                    text = "Versi baru tersedia",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = accentMain
                                )
                            }

                            if (!isDownloading) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(closeChipBg)
                                        .border(1.dp, closeChipBorder, CircleShape)
                                        .clickable(onClick = onDismiss),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Nanti",
                                        tint = Color(0xFFE4E4E7),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(oldVersionBg)
                                    .border(1.1.dp, oldVersionBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE4E4E7),
                                    maxLines = 1
                                )
                                Text(
                                    text = "(Versi sebelumnya)",
                                    fontSize = 10.sp,
                                    color = Color(0xFFA1A1AA),
                                    maxLines = 1
                                )
                            }

                            Canvas(modifier = Modifier.size(width = 24.dp, height = 22.dp)) {
                                val w = size.width
                                val h = size.height
                                val leftChevron = Path().apply {
                                    moveTo(w * 0.14f, h * 0.18f)
                                    lineTo(w * 0.48f, h * 0.50f)
                                    lineTo(w * 0.14f, h * 0.82f)
                                }
                                val rightChevron = Path().apply {
                                    moveTo(w * 0.52f, h * 0.18f)
                                    lineTo(w * 0.86f, h * 0.50f)
                                    lineTo(w * 0.52f, h * 0.82f)
                                }
                                drawPath(
                                    leftChevron,
                                    color = chevronLeft,
                                    style = Stroke(width = 4.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                                drawPath(
                                    rightChevron,
                                    color = accentMain,
                                    style = Stroke(width = 4.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(newVerBrush)
                                    .border(1.2.dp, Color(0xCCFFFFFF), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "v${info.versionName}",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = newVerTextColor,
                                    maxLines = 1
                                )
                                Text(
                                    text = "(Versi terbaru)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = newVerTextColor.copy(alpha = 0.82f),
                                    maxLines = 1
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.2.dp)
                                .background(dividerBrush)
                        )

                        Box(
                            modifier = Modifier
                                .clip(ribbonShape)
                                .background(ribbonBrush)
                                .padding(start = 14.dp, end = 26.dp, top = 5.dp, bottom = 5.dp)
                        ) {
                            Text(
                                text = "Apa yang baru?",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = newVerTextColor
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 176.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            changelog.forEachIndexed { idx, line ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = changelogIcons[idx % changelogIcons.size],
                                        contentDescription = null,
                                        tint = accentMain,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = line,
                                        fontSize = 12.5.sp,
                                        color = if (isPureClear) Color(0xFFF4F4F5) else Color(0xFFF4F4F6),
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }

                        if (isDownloading) {
                            LinearProgressIndicator(
                                progress = { ((updateState.downloadingProgress ?: 0) / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = accentMain,
                                trackColor = Color(0x33FFFFFF)
                            )
                        }

                        val showStatusMsg = !updateState.statusText.isNullOrBlank() && (
                            isDownloading ||
                                updateState.needsInstallPermission ||
                                updateState.statusText.contains("Gagal", ignoreCase = true) ||
                                updateState.statusText.contains("konflik", ignoreCase = true) ||
                                updateState.statusText.contains("dibatalkan", ignoreCase = true) ||
                                updateState.statusText.contains("Pemasang", ignoreCase = true)
                            )
                        if (showStatusMsg) {
                            Text(
                                text = updateState.statusText.orEmpty(),
                                fontSize = 11.5.sp,
                                color = when {
                                    isPureClear -> Color(0xFFE4E4E7)
                                    updateState.statusText.orEmpty().contains("Gagal", ignoreCase = true) -> Color(0xFFFCA5A5)
                                    else -> accentMain
                                },
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .height(46.dp)
                                .clip(ctaShape)
                                .background(ctaBrush)
                                .clickable(enabled = !isDownloading) {
                                    if (updateState.needsInstallPermission) {
                                        onOpenInstallPermission()
                                    } else {
                                        onUpdateNow()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when {
                                    updateState.needsInstallPermission -> "Izinkan & Perbarui"
                                    isDownloading -> "Mengunduh ${updateState.downloadingProgress}%"
                                    else -> "Perbarui"
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = ctaTextColor
                            )
                        }
                    }
                }
            }
        }
    }
}
