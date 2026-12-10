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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object NexusColors {
    val CanvasDeep = Color(0xFF040814)
    val GlassSurfaceTop = Color(0xB80F172A)
    val GlassSurfaceBottom = Color(0x8A0F172A)
    val GlassBorder = Color(0x2EFFFFFF)
    val CyanAccent = Color(0xFF22D3EE)
    val BlueAccent = Color(0xFF3B82F6)
    val VioletAccent = Color(0xFF8B5CF6)
    val EmeraldOk = Color(0xFF34D399)
    val AmberWarn = Color(0xFFFBBF24)
    val RoseAlert = Color(0xFFFB7185)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextMuted = Color(0xFF94A3B8)
}

val LocalGlassConfig = compositionLocalOf { NexusGlassConfig() }

private val DarkPalette = darkColorScheme(
    primary = NexusColors.CyanAccent,
    secondary = NexusColors.BlueAccent,
    tertiary = NexusColors.VioletAccent,
    background = NexusColors.CanvasDeep,
    surface = Color(0xFF0B1222),
    onPrimary = Color(0xFF040814),
    onBackground = NexusColors.TextPrimary,
    onSurface = NexusColors.TextPrimary
)

@Composable
fun NexusGlassTheme(
    glassConfig: NexusGlassConfig = NexusGlassConfig(),
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalGlassConfig provides glassConfig) {
        MaterialTheme(
            colorScheme = DarkPalette,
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
    val glowAlpha = (0.12f + cfg.glowIntensity * 0.24f).coerceIn(0f, 0.42f)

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
    val radius = cornerRadiusOverride ?: cfg.glassRadius.dp
    val shape = RoundedCornerShape(radius)

    // Semakin tinggi transparansi kaca, semakin transparan panel kaca gelapnya
    val topAlpha = (0.86f - cfg.glassTransparency * 0.42f).coerceIn(0.30f, 0.88f)
    val bottomAlpha = (topAlpha * 0.78f).coerceIn(0.22f, 0.78f)
    val borderColor = (accent ?: Color.White).copy(alpha = cfg.borderOpacity.coerceIn(0.08f, 0.70f))
    val secondaryBorderColor = (accent ?: cfg.backgroundStyle.primaryGlow).copy(
        alpha = (cfg.borderOpacity * (if (cfg.dynamicLightEffects) 1.25f else 0.75f)).coerceIn(0.06f, 0.75f)
    )

    val highlightTop = if (cfg.dynamicLightEffects) {
        Color.White.copy(alpha = (0.04f + cfg.glowIntensity * 0.08f).coerceIn(0.02f, 0.14f))
    } else {
        Color.Transparent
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
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0F172A).copy(alpha = topAlpha),
                        Color(0xFF070C1A).copy(alpha = bottomAlpha)
                    )
                )
            )
            .background(
                Brush.verticalGradient(
                    colors = listOf(highlightTop, Color.Transparent, Color.Transparent)
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(borderColor, secondaryBorderColor, Color.White.copy(alpha = cfg.borderOpacity * 0.45f))
                ),
                shape = shape
            ),
        content = content
    )
}
