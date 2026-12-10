package com.nexusremote.controller.ui.screens

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.ui.theme.LocalGlassConfig
import com.nexusremote.controller.ui.theme.NexusColors
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val cfg = LocalGlassConfig.current
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.92f) }

    LaunchedEffect(Unit) {
        val dur = if (cfg.reducedAnimation) 150 else 500
        alpha.animateTo(1f, animationSpec = tween(durationMillis = dur))
        scale.animateTo(1f, animationSpec = tween(durationMillis = dur))
        delay(800)
        onFinished()
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(56.dp) else Modifier)
                .background(cfg.backgroundStyle.primaryGlow.copy(alpha = 0.25f), CircleShape)
        )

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
                    .size(84.dp)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                cfg.backgroundStyle.primaryGlow.copy(alpha = 0.34f),
                                cfg.backgroundStyle.secondaryGlow.copy(alpha = 0.30f)
                            )
                        ),
                        RoundedCornerShape(26.dp)
                    )
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(Color(0x66FFFFFF), Color(0x4422D3EE))),
                        RoundedCornerShape(26.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = "Logo NEXUS REMOTE",
                    tint = NexusColors.CyanAccent,
                    modifier = Modifier.size(42.dp)
                )
            }

            Text(
                text = "NEXUS REMOTE",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = NexusColors.TextPrimary,
                letterSpacing = 1.4.sp
            )

            Text(
                text = "Kendali Perangkat, Monitor & Pengunci Aplikasi",
                fontSize = 13.sp,
                color = NexusColors.TextMuted
            )
        }
    }
}
