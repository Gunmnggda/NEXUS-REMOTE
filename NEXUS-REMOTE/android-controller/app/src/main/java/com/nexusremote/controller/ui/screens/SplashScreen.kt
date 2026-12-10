package com.nexusremote.controller.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.ui.theme.NexusColors
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.92f) }

    LaunchedEffect(Unit) {
        alpha.animateTo(1f, animationSpec = tween(durationMillis = 500))
        scale.animateTo(1f, animationSpec = tween(durationMillis = 500))
        delay(900)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0D2247), Color(0xFF0B1C3A), NexusColors.CanvasDeep)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .alpha(alpha.value)
                .scale(scale.value)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                NexusColors.BlueAccent.copy(alpha = 0.32f),
                                NexusColors.CyanAccent.copy(alpha = 0.25f),
                                NexusColors.VioletAccent.copy(alpha = 0.30f)
                            )
                        ),
                        RoundedCornerShape(22.dp)
                    )
                    .border(1.dp, NexusColors.GlassBorder, RoundedCornerShape(22.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = "Logo NEXUS REMOTE",
                    tint = NexusColors.CyanAccent,
                    modifier = Modifier.size(38.dp)
                )
            }

            Text(
                text = "NEXUS REMOTE",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = NexusColors.TextPrimary,
                letterSpacing = 1.2.sp
            )

            Text(
                text = "Kendali Perangkat & Pengunci Aplikasi Jarak Jauh",
                fontSize = 13.sp,
                color = NexusColors.TextMuted
            )
        }
    }
}
