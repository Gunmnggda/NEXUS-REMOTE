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
import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexusremote.controller.R

object NexusColors {
    val IsPureClear: Boolean
        @Composable get() = LocalGlassConfig.current.backgroundStyle.isPureClear

    val IsAnimeDark: Boolean
        @Composable get() = LocalGlassConfig.current.backgroundStyle.isAnimeDark

    val IsCobaltLiquid: Boolean
        @Composable get() = LocalGlassConfig.current.backgroundStyle.isCobaltLiquid

    val IsConanComic: Boolean
        @Composable get() = LocalGlassConfig.current.backgroundStyle.isConanComic

    val IsSaitamaComic: Boolean
        @Composable get() = LocalGlassConfig.current.backgroundStyle.isSaitamaComic

    val IsCrimsonLady: Boolean
        @Composable get() = LocalGlassConfig.current.backgroundStyle.isCrimsonLady

    val CanvasDeep: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0xFF030A1C)
            IsConanComic -> Color(0xFF0D0A08)
            IsSaitamaComic -> Color(0xFF09090C)
            IsCrimsonLady -> Color(0xFF090205)
            IsAnimeDark -> Color(0xFF050507)
            else -> Color(0xFF040507)
        }

    val GlassSurfaceTop: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0x52164296)
            IsConanComic -> Color(0x8E1E1712)
            IsSaitamaComic -> Color(0x94191920)
            IsCrimsonLady -> Color(0x8C2B0713)
            IsAnimeDark -> Color(0x880B0C10)
            else -> Color(0x28FFFFFF)
        }

    val GlassSurfaceBottom: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0x40071842)
            IsConanComic -> Color(0x9C0B0806)
            IsSaitamaComic -> Color(0xA407070A)
            IsCrimsonLady -> Color(0x9E0A0205)
            IsAnimeDark -> Color(0x9A040406)
            else -> Color(0x14FFFFFF)
        }

    val InnerSurface: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0x36103278)
            IsConanComic -> Color(0x6C1A1410)
            IsSaitamaComic -> Color(0x6E141419)
            IsCrimsonLady -> Color(0x5C2D0814)
            IsAnimeDark -> Color(0x660B0C10)
            else -> Color(0x18FFFFFF)
        }

    val GlassBorder: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0x7893C5FD)
            IsConanComic -> Color(0x88FBBF24)
            IsSaitamaComic -> Color(0x8CFACC15)
            IsCrimsonLady -> Color(0x88F43F5E)
            else -> Color(0x66FFFFFF)
        }

    val CyanAccent: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0xFF93C5FD)
            IsConanComic -> Color(0xFFFBBF24)
            IsSaitamaComic -> Color(0xFFFACC15)
            IsCrimsonLady -> Color(0xFFF43F5E)
            else -> Color(0xFFFFFFFF)
        }

    val BlueAccent: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0xFF60A5FA)
            IsConanComic -> Color(0xFFEF4444)
            IsSaitamaComic -> Color(0xFFEF4444)
            IsCrimsonLady -> Color(0xFFFCA5A5)
            else -> Color(0xFFE4E4E7)
        }

    val VioletAccent: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0xFF38BDF8)
            IsConanComic -> Color(0xFFFDE68A)
            IsSaitamaComic -> Color(0xFFFEF08A)
            IsCrimsonLady -> Color(0xFFE11D48)
            else -> Color(0xFFD4D4D8)
        }

    val EmeraldOk: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0xFF34D399)
            IsAnimeDark || IsConanComic || IsSaitamaComic || IsCrimsonLady -> Color(0xFF22C55E)
            else -> Color(0xFFFAFAFA)
        }

    val AmberWarn: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0xFF93C5FD)
            IsConanComic -> Color(0xFFF59E0B)
            IsSaitamaComic -> Color(0xFFFACC15)
            IsCrimsonLady -> Color(0xFFFDA4AF)
            else -> Color(0xFFE4E4E7)
        }

    val RoseAlert: Color
        @Composable get() = when {
            IsCobaltLiquid || IsConanComic || IsSaitamaComic || IsCrimsonLady -> Color(0xFFFB7185)
            else -> Color(0xFFE4E4E7)
        }

    val TextPrimary: Color
        @Composable get() = Color(0xFFFAFAFA)

    val TextMuted: Color
        @Composable get() = when {
            IsCobaltLiquid -> Color(0xFFCBD5E1)
            IsConanComic -> Color(0xFFD6CBC0)
            IsCrimsonLady -> Color(0xFFE2C9D0)
            else -> Color(0xFFB4B8C2)
        }
}

val LocalGlassConfig = compositionLocalOf { NexusGlassConfig() }

private val CobaltLiquidPalette = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF030A1C),
    primaryContainer = Color(0x401D4ED8),
    onPrimaryContainer = Color(0xFFF8FAFC),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF030A1C),
    tertiary = Color(0xFF93C5FD),
    background = Color(0xFF020718),
    surface = Color(0xFF07163C),
    surfaceVariant = Color(0x36103278),
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0x7093C5FD)
)

private val ConanComicPalette = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF0D0A08),
    primaryContainer = Color(0x44B45309),
    onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFFEF4444),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFFFDE68A),
    background = Color(0xFF0B0806),
    surface = Color(0xFF1A1410),
    surfaceVariant = Color(0x44292019),
    onBackground = Color(0xFFFAF7F2),
    onSurface = Color(0xFFFAF7F2),
    onSurfaceVariant = Color(0xFFD6CBC0),
    outline = Color(0x88FBBF24)
)

private val SaitamaComicPalette = darkColorScheme(
    primary = Color(0xFFFACC15),
    onPrimary = Color(0xFF09090B),
    primaryContainer = Color(0x44EAB308),
    onPrimaryContainer = Color(0xFFFEF9C3),
    secondary = Color(0xFFEF4444),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFFFEF08A),
    background = Color(0xFF070709),
    surface = Color(0xFF141418),
    surfaceVariant = Color(0x4427272A),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    onSurfaceVariant = Color(0xFFD4D4D8),
    outline = Color(0x88FACC15)
)

private val CrimsonLadyPalette = darkColorScheme(
    primary = Color(0xFFF43F5E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0x489F1239),
    onPrimaryContainer = Color(0xFFFFE4E6),
    secondary = Color(0xFFFCA5A5),
    onSecondary = Color(0xFF1F060D),
    tertiary = Color(0xFFE11D48),
    background = Color(0xFF070204),
    surface = Color(0xFF1F060E),
    surfaceVariant = Color(0x443B0A19),
    onBackground = Color(0xFFFAFAFA),
    onSurface = Color(0xFFFAFAFA),
    onSurfaceVariant = Color(0xFFE2C9D0),
    outline = Color(0x88F43F5E)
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
    background = Color(0xFF020203),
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
    val style = glassConfig.backgroundStyle
    val palette = when {
        style.isCobaltLiquid -> CobaltLiquidPalette
        style.isConanComic -> ConanComicPalette
        style.isSaitamaComic -> SaitamaComicPalette
        style.isCrimsonLady -> CrimsonLadyPalette
        else -> PureClearGlassPalette
    }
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
    val isAnimeDark = style.isAnimeDark
    val isCobaltLiquid = style.isCobaltLiquid
    val isConanComic = style.isConanComic
    val isSaitamaComic = style.isSaitamaComic
    val isCrimsonLady = style.isCrimsonLady

    val glowAlpha = if (isCobaltLiquid || isConanComic || isSaitamaComic || isCrimsonLady) {
        (0.14f + cfg.glowIntensity * 0.24f).coerceIn(0f, 0.42f)
    } else {
        (0.05f + cfg.glowIntensity * 0.12f).coerceIn(0f, 0.20f)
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
        when {
            isAnimeDark -> {
                Image(
                    painter = painterResource(id = R.drawable.nexus_theme_anime_bg),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().alpha(0.92f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x18000000),
                                0.24f to Color(0x36000000),
                                0.50f to Color(0x88030406),
                                1.0f to Color(0xCF020203)
                            )
                        )
                )
            }

            isCobaltLiquid -> {
                Image(
                    painter = painterResource(id = R.drawable.nexus_theme_liquid_blue_bg),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().alpha(0.96f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x28020A22),
                                0.5f to Color(0x38030C28),
                                1.0f to Color(0x66020616)
                            )
                        )
                )
            }

            isConanComic -> {
                // Kolase komik manga B&W Detektif Conan sebagai latar panel bawah
                Image(
                    painter = painterResource(id = R.drawable.nexus_theme_conan_manga),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.BottomCenter,
                    modifier = Modifier.fillMaxSize().alpha(0.32f)
                )
                // Artwork kaca pembesar emas & merah Detektif Conan di bagian atas-tengah
                Image(
                    painter = painterResource(id = R.drawable.nexus_theme_conan_glass),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().alpha(0.76f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x16120B07),
                                0.28f to Color(0x3A140D09),
                                0.62f to Color(0x9E0E0A08),
                                1.0f to Color(0xDF070504)
                            )
                        )
                )
            }

            isSaitamaComic -> {
                // Panel komik manga One-Punch Man hitam putih di latar keseluruhan
                Image(
                    painter = painterResource(id = R.drawable.nexus_theme_saitama_manga),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().alpha(0.38f)
                )
                // Saitama berjas koran merah-mata di bagian atas untuk etalase komik
                Image(
                    painter = painterResource(id = R.drawable.nexus_theme_saitama_suit),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().alpha(0.78f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x1809090B),
                                0.26f to Color(0x380A0A0E),
                                0.58f to Color(0x9808080B),
                                1.0f to Color(0xDE050507)
                            )
                        )
                )
            }

            isCrimsonLady -> {
                // Potret rambut perak & pita penutup mata merah delima di atas obsidian pekat
                Image(
                    painter = painterResource(id = R.drawable.nexus_theme_crimson_lady),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().alpha(0.92f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x12080204),
                                0.26f to Color(0x34100308),
                                0.56f to Color(0x940D0206),
                                1.0f to Color(0xDB050103)
                            )
                        )
                )
            }

            else -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val streakPath = Path().apply {
                        moveTo(w * 0.35f, 0f)
                        lineTo(w * 0.72f, 0f)
                        lineTo(w * 0.16f, h * 0.85f)
                        lineTo(0f, h * 0.85f)
                        close()
                    }
                    drawPath(
                        path = streakPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.045f * (0.4f + cfg.glowIntensity)),
                                Color.White.copy(alpha = 0.015f),
                                Color.Transparent
                            ),
                            start = Offset(w * 0.5f, 0f),
                            end = Offset(0f, h * 0.8f)
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = glowAlpha * 0.48f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.78f + driftOffset * 2.0f, h * 0.16f),
                            radius = w * 0.65f
                        ),
                        radius = w * 0.65f,
                        center = Offset(w * 0.78f + driftOffset * 2.0f, h * 0.16f)
                    )
                }
            }
        }

        if (cfg.glowIntensity > 0.02f && !style.hasHeroShowcase) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 42.dp + driftOffset.dp, y = (-36).dp)
                    .size(280.dp)
                    .then(blurMod)
                    .background(style.primaryGlow.copy(alpha = glowAlpha * if (isCobaltLiquid) 0.82f else 0.5f), CircleShape)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = (-48).dp - driftOffset.dp, y = 42.dp)
                    .size(300.dp)
                    .then(blurMod)
                    .background(style.secondaryGlow.copy(alpha = glowAlpha * if (isCobaltLiquid) 0.72f else 0.4f), CircleShape)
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
    val style = cfg.backgroundStyle
    val isAnimeDark = style.isAnimeDark
    val isCobaltLiquid = style.isCobaltLiquid
    val isConanComic = style.isConanComic
    val isSaitamaComic = style.isSaitamaComic
    val isCrimsonLady = style.isCrimsonLady
    val radius = cornerRadiusOverride ?: cfg.glassRadius.dp
    val shape = RoundedCornerShape(radius)

    val clarity = cfg.glassTransparency.coerceIn(0.15f, 0.95f)
    val rimOpacity = cfg.borderOpacity.coerceIn(0.08f, 0.80f)
    val specTopAlpha = if (cfg.dynamicLightEffects) {
        (0.10f + cfg.glowIntensity * 0.14f).coerceIn(0.05f, 0.28f)
    } else {
        0.06f
    }

    val cardFillBrush = when {
        isAnimeDark -> {
            val baseAlpha = ((1f - clarity) * 0.34f + 0.46f).coerceIn(0.42f, 0.82f)
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF14151A).copy(alpha = baseAlpha),
                    Color(0xFF090A0D).copy(alpha = (baseAlpha + 0.08f).coerceAtMost(0.90f)),
                    Color(0xFF040406).copy(alpha = (baseAlpha + 0.12f).coerceAtMost(0.92f))
                )
            )
        }

        isConanComic -> {
            val baseAlpha = ((1f - clarity) * 0.36f + 0.42f).coerceIn(0.38f, 0.80f)
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF231A13).copy(alpha = baseAlpha),
                    Color(0xFF140E0A).copy(alpha = (baseAlpha + 0.08f).coerceAtMost(0.88f)),
                    Color(0xFF0A0705).copy(alpha = (baseAlpha + 0.12f).coerceAtMost(0.90f))
                )
            )
        }

        isSaitamaComic -> {
            val baseAlpha = ((1f - clarity) * 0.36f + 0.42f).coerceIn(0.38f, 0.80f)
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF1C1C22).copy(alpha = baseAlpha),
                    Color(0xFF101014).copy(alpha = (baseAlpha + 0.08f).coerceAtMost(0.88f)),
                    Color(0xFF070709).copy(alpha = (baseAlpha + 0.12f).coerceAtMost(0.90f))
                )
            )
        }

        isCrimsonLady -> {
            val crimsonAlpha = ((1f - clarity) * 0.38f + 0.36f).coerceIn(0.32f, 0.78f)
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF380917).copy(alpha = crimsonAlpha),
                    Color(0xFF1C040C).copy(alpha = (crimsonAlpha + 0.10f).coerceAtMost(0.86f)),
                    Color(0xFF0B0205).copy(alpha = (crimsonAlpha + 0.14f).coerceAtMost(0.90f))
                )
            )
        }

        isCobaltLiquid -> {
            val blueAlpha = ((1f - clarity) * 0.42f + 0.22f).coerceIn(0.20f, 0.68f)
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF1B4DB8).copy(alpha = blueAlpha * 0.72f),
                    Color(0xFF0B2562).copy(alpha = blueAlpha * 0.64f),
                    Color(0xFF051132).copy(alpha = blueAlpha * 0.78f)
                )
            )
        }

        else -> {
            val fillTopAlpha = ((1f - clarity) * 0.22f + 0.06f).coerceIn(0.05f, 0.28f)
            val fillMidAlpha = (fillTopAlpha * 0.45f).coerceIn(0.02f, 0.14f)
            val fillBotAlpha = ((1f - clarity) * 0.28f + 0.16f).coerceIn(0.14f, 0.48f)
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = fillTopAlpha),
                    Color(0xFFD4D4D8).copy(alpha = fillMidAlpha),
                    Color(0xFF090A0C).copy(alpha = fillBotAlpha)
                )
            )
        }
    }

    val borderColors = when {
        isCobaltLiquid -> listOf(
            Color.White.copy(alpha = (rimOpacity * 1.45f).coerceIn(0.32f, 0.96f)),
            Color(0xFF60A5FA).copy(alpha = (rimOpacity * 1.25f).coerceIn(0.28f, 0.88f)),
            Color(0xFF38BDF8).copy(alpha = (rimOpacity * 0.95f).coerceIn(0.22f, 0.75f)),
            Color(0xFF93C5FD).copy(alpha = (rimOpacity * 1.15f).coerceIn(0.26f, 0.85f)),
            Color.White.copy(alpha = (rimOpacity * 1.45f).coerceIn(0.32f, 0.96f))
        )

        isConanComic -> listOf(
            Color(0xFFFDE68A).copy(alpha = (rimOpacity * 1.65f).coerceIn(0.45f, 0.96f)),
            Color(0xFFFBBF24).copy(alpha = (rimOpacity * 1.25f).coerceIn(0.35f, 0.88f)),
            Color(0xFFEF4444).copy(alpha = (rimOpacity * 1.15f).coerceIn(0.30f, 0.84f)),
            Color.White.copy(alpha = (rimOpacity * 1.30f).coerceIn(0.36f, 0.88f)),
            Color(0xFFFDE68A).copy(alpha = (rimOpacity * 1.65f).coerceIn(0.45f, 0.96f))
        )

        isSaitamaComic -> listOf(
            Color(0xFFFACC15).copy(alpha = (rimOpacity * 1.70f).coerceIn(0.48f, 0.98f)),
            Color.White.copy(alpha = (rimOpacity * 1.40f).coerceIn(0.38f, 0.92f)),
            Color(0xFFEF4444).copy(alpha = (rimOpacity * 1.35f).coerceIn(0.34f, 0.88f)),
            Color(0xFFFEF08A).copy(alpha = (rimOpacity * 1.20f).coerceIn(0.32f, 0.84f)),
            Color(0xFFFACC15).copy(alpha = (rimOpacity * 1.70f).coerceIn(0.48f, 0.98f))
        )

        isCrimsonLady -> listOf(
            Color.White.copy(alpha = (rimOpacity * 1.50f).coerceIn(0.38f, 0.96f)),
            Color(0xFFF43F5E).copy(alpha = (rimOpacity * 1.35f).coerceIn(0.34f, 0.90f)),
            Color(0xFFFCA5A5).copy(alpha = (rimOpacity * 1.10f).coerceIn(0.28f, 0.82f)),
            Color(0xFFE11D48).copy(alpha = (rimOpacity * 1.25f).coerceIn(0.32f, 0.88f)),
            Color.White.copy(alpha = (rimOpacity * 1.50f).coerceIn(0.38f, 0.96f))
        )

        isAnimeDark -> listOf(
            Color.White.copy(alpha = (rimOpacity * 1.65f).coerceIn(0.45f, 0.96f)),
            Color(0xFFD4D4D8).copy(alpha = (rimOpacity * 0.65f).coerceIn(0.18f, 0.58f)),
            Color.White.copy(alpha = (rimOpacity * 1.40f).coerceIn(0.38f, 0.90f)),
            Color(0xFFA1A1AA).copy(alpha = (rimOpacity * 0.52f).coerceIn(0.14f, 0.48f)),
            Color.White.copy(alpha = (rimOpacity * 1.65f).coerceIn(0.45f, 0.96f))
        )

        else -> listOf(
            Color.White.copy(alpha = (rimOpacity * 1.35f).coerceIn(0.26f, 0.92f)),
            Color(0xFFE4E4E7).copy(alpha = (rimOpacity * 0.46f).coerceIn(0.10f, 0.44f)),
            Color.White.copy(alpha = (rimOpacity * 1.15f).coerceIn(0.20f, 0.84f)),
            Color(0xFFA1A1AA).copy(alpha = (rimOpacity * 0.36f).coerceIn(0.08f, 0.38f)),
            Color.White.copy(alpha = (rimOpacity * 1.35f).coerceIn(0.26f, 0.92f))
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

                // Kilau specular meniskus di bagian atas kartu
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = specTopAlpha * (if (isCobaltLiquid || isCrimsonLady) 1.55f else 1.40f)),
                            Color.White.copy(alpha = specTopAlpha * 0.28f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.40f
                    ),
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height * 0.42f),
                    cornerRadius = CornerRadius(cr, cr)
                )

                // Kilau kaca diagonal khusus Kaca Bening, Kaca Cair Bening & Putri Pita Merah
                if (!isAnimeDark && !style.hasComicHalftone) {
                    val streak = Path().apply {
                        moveTo(size.width * 0.52f, 0f)
                        lineTo(size.width * 0.84f, 0f)
                        lineTo(size.width * 0.42f, size.height)
                        lineTo(size.width * 0.14f, size.height)
                        close()
                    }
                    drawPath(
                        path = streak,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                (if (isCrimsonLady) Color(0xFFFCA5A5) else Color.White).copy(
                                    alpha = if (isCobaltLiquid || isCrimsonLady) 0.085f else 0.065f
                                ),
                                Color.Transparent
                            ),
                            start = Offset(size.width * 0.7f, 0f),
                            end = Offset(size.width * 0.2f, size.height)
                        )
                    )
                }

                // Aksen titik halftone manga untuk Detektif Conan Komik & Saitama Komik
                if (style.hasComicHalftone && size.height >= 44.dp.toPx() && size.width >= 120.dp.toPx()) {
                    val dotColor = if (isSaitamaComic) Color(0x4DFACC15) else Color(0x44FBBF24)
                    val dotBaseX = size.width - 32.dp.toPx()
                    val dotBaseY = size.height - 20.dp.toPx()
                    val spacing = 6.5.dp.toPx()
                    for (r in 0..2) {
                        for (c in 0..3) {
                            if (r + c >= 1) {
                                val rad = (1.1f + (r + c) * 0.22f).dp.toPx()
                                drawCircle(
                                    color = dotColor,
                                    radius = rad,
                                    center = Offset(dotBaseX + c * spacing, dotBaseY + r * spacing)
                                )
                            }
                        }
                    }
                }

                // Aksen garis miring /// khas tema Kaca Gelap Anime & Saitama Komik
                if ((isAnimeDark || isSaitamaComic) && size.height >= 44.dp.toPx() && size.width >= 120.dp.toPx()) {
                    val slashBaseX = size.width - (if (isSaitamaComic) 56.dp.toPx() else 34.dp.toPx())
                    val slashBottomY = size.height - 6.dp.toPx()
                    val slashTopY = size.height - 18.dp.toPx()
                    val step = 8.dp.toPx()
                    val tilt = 9.dp.toPx()
                    val slashTint = if (isSaitamaComic) Color(0x3DFACC15) else Color.White.copy(alpha = 0.24f)
                    for (idx in 0..2) {
                        val sx = slashBaseX + idx * step
                        val p = Path().apply {
                            moveTo(sx, slashBottomY)
                            lineTo(sx + 4.dp.toPx(), slashBottomY)
                            lineTo(sx + 4.dp.toPx() + tilt, slashTopY)
                            lineTo(sx + tilt, slashTopY)
                            close()
                        }
                        drawPath(path = p, color = slashTint)
                    }
                }

                // Bingkai refraksi kristal luar
                drawRoundRect(
                    brush = Brush.sweepGradient(
                        colors = if (accent != null && isCobaltLiquid) {
                            listOf(
                                Color.White.copy(alpha = 0.85f),
                                accent.copy(alpha = 0.88f),
                                Color(0xFF38BDF8).copy(alpha = 0.72f),
                                Color.White.copy(alpha = 0.85f)
                            )
                        } else {
                            borderColors
                        },
                        center = Offset(size.width * 0.5f, size.height * 0.5f)
                    ),
                    topLeft = Offset(0.75.dp.toPx(), 0.75.dp.toPx()),
                    size = Size(
                        (size.width - 1.5.dp.toPx()).coerceAtLeast(1f),
                        (size.height - 1.5.dp.toPx()).coerceAtLeast(1f)
                    ),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(
                        width = when {
                            style.hasComicHalftone -> 1.55.dp.toPx()
                            isAnimeDark || isCobaltLiquid || isCrimsonLady -> 1.35.dp.toPx()
                            else -> 1.15.dp.toPx()
                        }
                    )
                )
            }
            .border(
                width = 0.6.dp,
                color = when {
                    isCobaltLiquid -> Color(0x6693C5FD)
                    isConanComic -> Color(0x70FBBF24)
                    isSaitamaComic -> Color(0x78FACC15)
                    isCrimsonLady -> Color(0x6EF43F5E)
                    else -> Color.White.copy(alpha = rimOpacity * 0.62f)
                },
                shape = shape
            ),
        content = content
    )
}
