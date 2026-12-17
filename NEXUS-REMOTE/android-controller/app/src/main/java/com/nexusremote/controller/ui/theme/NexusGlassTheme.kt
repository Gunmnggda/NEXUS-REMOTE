package com.nexusremote.controller.ui.theme

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object NexusColors {
    val IsPureClear: Boolean
        @Composable get() = LocalGlassConfig.current.backgroundStyle.isPureClear

    val CanvasDeep: Color
        @Composable get() = if (IsPureClear) Color(0xFF040507) else Color(0xFF040814)

    val GlassSurfaceTop: Color
        @Composable get() = if (IsPureClear) Color(0x22FFFFFF) else Color(0xB80F172A)

    val GlassSurfaceBottom: Color
        @Composable get() = if (IsPureClear) Color(0x0BFFFFFF) else Color(0x8A0F172A)

    val InnerSurface: Color
        @Composable get() = if (IsPureClear) Color(0x16FFFFFF) else Color(0x44020617)

    val GlassBorder: Color
        @Composable get() = if (IsPureClear) Color(0x54FFFFFF) else Color(0x2EFFFFFF)

    val CyanAccent: Color
        @Composable get() = if (IsPureClear) Color(0xFFFFFFFF) else Color(0xFF22D3EE)

    val BlueAccent: Color
        @Composable get() = if (IsPureClear) Color(0xFFE4E4E7) else Color(0xFF3B82F6)

    val VioletAccent: Color
        @Composable get() = if (IsPureClear) Color(0xFFD4D4D8) else Color(0xFF8B5CF6)

    val EmeraldOk: Color
        @Composable get() = if (IsPureClear) Color(0xFFFAFAFA) else Color(0xFF34D399)

    val AmberWarn: Color
        @Composable get() = if (IsPureClear) Color(0xFFD4D4D8) else Color(0xFFFBBF24)

    val RoseAlert: Color
        @Composable get() = if (IsPureClear) Color(0xFFE4E4E7) else Color(0xFFFB7185)

    val TextPrimary: Color
        @Composable get() = Color(0xFFFAFAFA)

    val TextMuted: Color
        @Composable get() = if (IsPureClear) Color(0xFFB4B8C2) else Color(0xFF94A3B8)
}

val LocalGlassConfig = compositionLocalOf { NexusGlassConfig() }

private val ColoredDarkPalette = darkColorScheme(
    primary = Color(0xFF22D3EE),
    secondary = Color(0xFF3B82F6),
    tertiary = Color(0xFF8B5CF6),
    background = Color(0xFF040814),
    surface = Color(0xFF0B1222),
    onPrimary = Color(0xFF040814),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC)
)

private val PureClearGlassPalette = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF090A0D),
    primaryContainer = Color(0x28FFFFFF),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFE4E4E7),
    onSecondary = Color(0xFF090A0D),
    secondaryContainer = Color(0x1EFFFFFF),
    onSecondaryContainer = Color(0xFFFFFFFF),
    tertiary = Color(0xFFD4D4D8),
    background = Color(0xFF040507),
    surface = Color(0xFF0A0B0E),
    surfaceVariant = Color(0x1AFFFFFF),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    onSurfaceVariant = Color(0xFFD4D4D8),
    outline = Color(0x52FFFFFF)
)

@Composable
fun NexusGlassTheme(
    glassConfig: NexusGlassConfig = NexusGlassConfig(),
    content: @Composable () -> Unit
) {
    val palette = if (glassConfig.backgroundStyle.isPureClear) PureClearGlassPalette else ColoredDarkPalette
    CompositionLocalProvider(LocalGlassConfig provides glassConfig) {
        MaterialTheme(
            colorScheme = palette,
            content = content
        )
    }
}

@Composable
fun GlassBackgroundCanvas(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val cfg = LocalGlassConfig.current
    val style = cfg.backgroundStyle
    val isPureClear = style.isPureClear
    val glowAlpha = if (isPureClear) {
        (0.06f + cfg.glowIntensity * 0.14f).coerceIn(0f, 0.24f)
    } else {
        (0.12f + cfg.glowIntensity * 0.24f).coerceIn(0f, 0.42f)
    }

    val driftOffset = if (cfg.dynamicLightEffects && !cfg.reducedAnimation) {
        val duration = (7500f / cfg.animationSpeed.coerceIn(0.4f, 2.0f)).toInt().coerceIn(2500, 18000)
        val transition = rememberInfiniteTransition(label = "liquid_glow_drift")
        val value by transition.animateFloat(
            initialValue = -18f,
            targetValue = 18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = duration, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "drift"
        )
        value
    } else {
        0f
    }

    val blurDp = (cfg.blurIntensity * 2.4f).coerceIn(12f, 80f).dp
    val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(blurDp) else Modifier

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(style.topColor, style.midColor, style.bottomColor)
                )
            )
    ) {
        if (isPureClear && cfg.glowIntensity > 0.02f) {
            // Kaustik cahaya kristal bening & gelombang kaca cair tanpa warna
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = glowAlpha * 0.55f),
                            Color.White.copy(alpha = glowAlpha * 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.78f + driftOffset * 2.2f, h * 0.16f),
                        radius = w * 0.68f
                    ),
                    radius = w * 0.68f,
                    center = Offset(w * 0.78f + driftOffset * 2.2f, h * 0.16f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFE4E4E7).copy(alpha = glowAlpha * 0.45f),
                            Color.White.copy(alpha = glowAlpha * 0.10f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.18f - driftOffset * 1.8f, h * 0.78f),
                        radius = w * 0.72f
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.18f - driftOffset * 1.8f, h * 0.78f)
                )
                // Cincin bias cahaya kaca cair tipis di tengah latar agar transparansi kartu terlihat nyata
                drawCircle(
                    color = Color.White.copy(alpha = glowAlpha * 0.24f),
                    radius = w * 0.46f,
                    center = Offset(w * 0.5f + driftOffset * 1.1f, h * 0.42f),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
        }
        if (cfg.glowIntensity > 0.02f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 42.dp + driftOffset.dp, y = (-36).dp)
                    .size(280.dp)
                    .then(blurMod)
                    .background(style.primaryGlow.copy(alpha = glowAlpha), CircleShape)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-48).dp - driftOffset.dp, y = 42.dp)
                    .size(300.dp)
                    .then(blurMod)
                    .background(style.secondaryGlow.copy(alpha = glowAlpha * 0.85f), CircleShape)
            )
        }
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    cornerRadiusOverride: Dp? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val cfg = LocalGlassConfig.current
    val isPureClear = cfg.backgroundStyle.isPureClear
    val radius = cornerRadiusOverride ?: cfg.glassRadius.dp
    val shape = RoundedCornerShape(radius)

    val clarity = cfg.glassTransparency.coerceIn(0.15f, 0.95f)
    val rimOpacity = cfg.borderOpacity.coerceIn(0.08f, 0.80f)
    val prismAlpha = if (cfg.dynamicLightEffects) (0.28f + cfg.glowIntensity * 0.22f).coerceIn(0.18f, 0.56f) else 0.16f

    val specTopAlpha = if (cfg.dynamicLightEffects) {
        (0.09f + cfg.glowIntensity * 0.12f).coerceIn(0.04f, 0.24f)
    } else {
        0.05f
    }

    val cardFillBrush = if (isPureClear) {
        // Kaca cair bening murni: semakin tinggi transparansi, semakin tipis/bening lapisan kristalnya
        val fillTopAlpha = ((1f - clarity) * 0.22f + 0.025f).coerceIn(0.022f, 0.24f)
        val fillMidAlpha = (fillTopAlpha * 0.34f).coerceIn(0.008f, 0.09f)
        val fillBotAlpha = (fillTopAlpha * 0.58f).coerceIn(0.015f, 0.15f)
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = fillTopAlpha),
                Color.White.copy(alpha = fillMidAlpha),
                Color(0xFFE4E4E7).copy(alpha = fillBotAlpha)
            )
        )
    } else {
        val topAlpha = ((1f - clarity) * 0.72f + 0.16f).coerceIn(0.14f, 0.84f)
        val bottomAlpha = (topAlpha * 0.70f).coerceIn(0.10f, 0.74f)
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF131D34).copy(alpha = topAlpha),
                Color(0xFF0A1020).copy(alpha = (topAlpha + bottomAlpha) * 0.5f),
                Color(0xFF050914).copy(alpha = bottomAlpha)
            )
        )
    }

    val borderColors = if (isPureClear) {
        listOf(
            Color.White.copy(alpha = (rimOpacity * 1.15f).coerceIn(0.18f, 0.92f)),
            Color(0xFFE4E4E7).copy(alpha = (rimOpacity * 0.42f).coerceIn(0.08f, 0.45f)),
            Color.White.copy(alpha = (rimOpacity * 0.95f).coerceIn(0.15f, 0.84f)),
            Color(0xFFD4D4D8).copy(alpha = (rimOpacity * 0.32f).coerceIn(0.06f, 0.38f)),
            Color.White.copy(alpha = (rimOpacity * 1.15f).coerceIn(0.18f, 0.92f))
        )
    } else if (accent != null) {
        listOf(
            Color.White.copy(alpha = rimOpacity * 0.95f),
            accent.copy(alpha = (rimOpacity * 1.15f).coerceIn(0.18f, 0.85f)),
            Color(0xFFFBBF24).copy(alpha = prismAlpha * 0.55f),
            Color(0xFF38BDF8).copy(alpha = prismAlpha * 0.75f),
            Color.White.copy(alpha = rimOpacity * 0.65f)
        )
    } else {
        listOf(
            Color.White.copy(alpha = rimOpacity * 0.95f),
            Color(0xFFFBBF24).copy(alpha = prismAlpha * 0.65f),
            Color(0xFF34D399).copy(alpha = prismAlpha * 0.55f),
            Color(0xFF38BDF8).copy(alpha = prismAlpha * 0.75f),
            Color(0xFFF472B6).copy(alpha = prismAlpha * 0.48f),
            Color.White.copy(alpha = rimOpacity * 0.85f)
        )
    }

    Box(
        modifier = modifier
            .then(
                if (cfg.reducedAnimation) Modifier
                else Modifier.animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            )
            .clip(shape)
            .background(cardFillBrush)
            .drawWithContent {
                drawContent()
                val cr = radius.toPx()
                // Meniscus kilau tetesan lensa kaca cair bening di bagian atas kartu
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = specTopAlpha * if (isPureClear) 1.55f else 1.35f),
                            Color.White.copy(alpha = specTopAlpha * 0.35f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.42f
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height * 0.44f),
                    cornerRadius = CornerRadius(cr, cr)
                )
                // Garis tepi refraksi kaca cair
                drawRoundRect(
                    brush = Brush.sweepGradient(
                        colors = borderColors,
                        center = Offset(size.width * 0.5f, size.height * 0.5f)
                    ),
                    topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                    size = Size(
                        (size.width - 1.5.dp.toPx()).coerceAtLeast(1f),
                        (size.height - 1.5.dp.toPx()).coerceAtLeast(1f)
                    ),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = 1.15.dp.toPx())
                )
            }
            .border(
                width = 0.6.dp,
                color = Color.White.copy(alpha = rimOpacity * if (isPureClear) 0.62f else 0.52f),
                shape = shape
            ),
        content = content
    )
}
