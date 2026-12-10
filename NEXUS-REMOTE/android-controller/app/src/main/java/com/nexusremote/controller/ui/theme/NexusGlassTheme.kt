package com.nexusremote.controller.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object NexusColors {
    val CanvasDeep = Color(0xFF060B18)
    val GlassSurfaceTop = Color(0xB80F172A)
    val GlassSurfaceBottom = Color(0x8A0F172A)
    val GlassBorder = Color(0x24FFFFFF)
    val CyanAccent = Color(0xFF22D3EE)
    val BlueAccent = Color(0xFF3B82F6)
    val VioletAccent = Color(0xFF8B5CF6)
    val EmeraldOk = Color(0xFF34D399)
    val RoseAlert = Color(0xFFFB7185)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextMuted = Color(0xFF94A3B8)
}

private val DarkPalette = darkColorScheme(
    primary = NexusColors.CyanAccent,
    secondary = NexusColors.BlueAccent,
    tertiary = NexusColors.VioletAccent,
    background = NexusColors.CanvasDeep,
    surface = Color(0xFF0F172A),
    onPrimary = Color(0xFF060B18),
    onBackground = NexusColors.TextPrimary,
    onSurface = NexusColors.TextPrimary
)

@Composable
fun NexusGlassTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(NexusColors.GlassSurfaceTop, NexusColors.GlassSurfaceBottom)
                )
            )
            .border(1.dp, NexusColors.GlassBorder, shape),
        content = content
    )
}
