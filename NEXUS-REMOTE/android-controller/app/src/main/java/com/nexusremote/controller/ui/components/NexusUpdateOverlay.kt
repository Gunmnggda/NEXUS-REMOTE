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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexusremote.controller.BuildConfig
import com.nexusremote.controller.ui.viewmodel.ControllerUpdateUiState

private fun parseReleaseBulletLines(raw: String): List<String> {
    val lines = raw.lines()
        .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
        .filter { it.isNotBlank() && !it.startsWith("Pembaruan NEXUS", ignoreCase = true) }
        .take(3)
    if (lines.isNotEmpty()) return lines
    return listOf(
        "Fitur baru yang lebih keren",
        "Performa lebih stabil",
        "Perbaikan bug minor"
    )
}

@Composable
fun NexusUpdateOverlayDialog(
    updateState: ControllerUpdateUiState,
    onDismiss: () -> Unit,
    onUpdateNow: () -> Unit,
    onOpenInstallPermission: () -> Unit
) {
    val info = updateState.available ?: return
    val bullets = remember(info.releaseNotes) { parseReleaseBulletLines(info.releaseNotes) }
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xBE030712))
                .clickable(
                    interactionSource = backdropInteraction,
                    indication = null,
                    onClick = onDismiss
                )
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 376.dp)
                    .clickable(
                        interactionSource = cardInteraction,
                        indication = null,
                        onClick = {}
                    )
            ) {
                // Main Frosted Glass Update Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 34.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xEB162952),
                                    Color(0xEE0B132B),
                                    Color(0xF219123B)
                                )
                            )
                        )
                        .border(
                            width = 1.6.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    Color(0xFF22D3EE),
                                    Color(0xFF60A5FA),
                                    Color(0xFFD946EF)
                                )
                            ),
                            shape = RoundedCornerShape(28.dp)
                        )
                ) {
                    // Decorative Nebula, Thrust Trail & Star Sparkles
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height

                        // Bottom-right soft clouds
                        drawCircle(
                            color = Color(0x3338BDF8),
                            radius = w * 0.24f,
                            center = Offset(w * 0.80f, h * 0.77f)
                        )
                        drawCircle(
                            color = Color(0x2CC026D3),
                            radius = w * 0.20f,
                            center = Offset(w * 0.90f, h * 0.72f)
                        )
                        drawCircle(
                            color = Color(0x2860A5FA),
                            radius = w * 0.14f,
                            center = Offset(w * 0.67f, h * 0.79f)
                        )

                        // Rocket thruster streak
                        drawLine(
                            brush = Brush.linearGradient(
                                listOf(Color(0x0022D3EE), Color(0xCC22D3EE), Color(0xFFF8FAFC)),
                                start = Offset(w * 0.72f, h * 0.79f),
                                end = Offset(w * 0.87f, h * 0.63f)
                            ),
                            start = Offset(w * 0.72f, h * 0.79f),
                            end = Offset(w * 0.87f, h * 0.63f),
                            strokeWidth = 9f,
                            cap = StrokeCap.Round
                        )

                        // 4-point sparkles
                        fun drawSparkle(cx: Float, cy: Float, r: Float, color: Color) {
                            val p = Path().apply {
                                moveTo(cx, cy - r)
                                lineTo(cx + r * 0.28f, cy - r * 0.28f)
                                lineTo(cx + r, cy)
                                lineTo(cx + r * 0.28f, cy + r * 0.28f)
                                lineTo(cx, cy + r)
                                lineTo(cx - r * 0.28f, cy + r * 0.28f)
                                lineTo(cx - r, cy)
                                lineTo(cx - r * 0.28f, cy - r * 0.28f)
                                close()
                            }
                            drawPath(p, color = color)
                        }

                        drawSparkle(w * 0.68f, h * 0.66f, 7f, Color(0xFF7DD3FC))
                        drawSparkle(w * 0.92f, h * 0.44f, 6f, Color(0xFFE879F9))
                        drawSparkle(w * 0.12f, h * 0.34f, 5f, Color(0x9938BDF8))
                    }

                    // Decorative Launching Rocket Icon on bottom-right
                    Icon(
                        imageVector = Icons.Rounded.RocketLaunch,
                        contentDescription = null,
                        tint = Color(0xFFE2E8F0),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 84.dp)
                            .size(58.dp)
                            .graphicsLayer {
                                rotationZ = -18f
                            }
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 18.dp, top = 42.dp, bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Pill Title: "Update Tersedia"
                        Box(
                            modifier = Modifier
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xAA0F172A), Color(0xCC060B19))
                                    ),
                                    RoundedCornerShape(999.dp)
                                )
                                .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(999.dp))
                                .padding(horizontal = 24.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Update Tersedia",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }

                        // Subtitle + Version Callout
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = buildAnnotatedString {
                                    append("Versi baru ")
                                    withStyle(SpanStyle(color = Color(0xFF22D3EE), fontWeight = FontWeight.Bold)) {
                                        append("v${info.versionName}")
                                    }
                                    append(" sudah dirilis!")
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Yuk, segera update untuk pengalaman lebih baik.",
                                fontSize = 12.sp,
                                color = Color(0xFFCBD5E1),
                                textAlign = TextAlign.Center
                            )
                        }

                        // Version Comparison Capsule
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0x6E070D1F), RoundedCornerShape(20.dp))
                                .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(20.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Smartphone,
                                    contentDescription = null,
                                    tint = Color(0xFF60A5FA),
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("Versi Saat Ini", fontSize = 10.sp, color = Color(0xFF94A3B8))
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(Color(0x38FFFFFF))
                            )

                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RocketLaunch,
                                    contentDescription = null,
                                    tint = Color(0xFF22D3EE),
                                    modifier = Modifier.size(21.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("Versi Terbaru", fontSize = 10.sp, color = Color(0xFF94A3B8))
                                    Text(
                                        text = "v${info.versionName}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF22D3EE)
                                    )
                                }
                            }
                        }

                        // "Yang Baru:" Release Notes Container with overlapping pill badge
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 13.dp)
                                    .background(Color(0x70060B1A), RoundedCornerShape(18.dp))
                                    .border(1.dp, Color(0x36FFFFFF), RoundedCornerShape(18.dp))
                                    .padding(start = 14.dp, top = 18.dp, bottom = 14.dp, end = 72.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                bullets.forEach { note ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = Color(0xFF38BDF8),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = note,
                                            fontSize = 12.sp,
                                            color = Color(0xFFF1F5F9),
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }

                            // Overlapping Pill Badge: "Yang Baru:"
                            Row(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF7C3AED), Color(0xFF2563EB), Color(0xFF06B6D4))
                                        ),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .border(1.dp, Color(0x80FFFFFF), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Yang Baru:",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }

                        if (updateState.downloadingProgress != null) {
                            LinearProgressIndicator(
                                progress = { (updateState.downloadingProgress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = Color(0xFF22D3EE),
                                trackColor = Color(0x33FFFFFF)
                            )
                        }

                        if (!updateState.statusText.isNullOrBlank() &&
                            (updateState.downloadingProgress != null || updateState.needsInstallPermission || updateState.statusText.contains("Gagal", ignoreCase = true))
                        ) {
                            Text(
                                text = updateState.statusText,
                                fontSize = 11.sp,
                                color = Color(0xFFCBD5E1),
                                textAlign = TextAlign.Center
                            )
                        }

                        // Primary Gradient Pill CTA Button
                        val isDownloading = updateState.downloadingProgress != null
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFF06B6D4),
                                            Color(0xFF3B82F6),
                                            Color(0xFFD946EF)
                                        )
                                    )
                                )
                                .border(1.2.dp, Color(0xB3FFFFFF), RoundedCornerShape(999.dp))
                                .clickable(enabled = !isDownloading) {
                                    if (updateState.needsInstallPermission) {
                                        onOpenInstallPermission()
                                    } else {
                                        onUpdateNow()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = when {
                                        updateState.needsInstallPermission -> "Izinkan Pemasangan"
                                        isDownloading -> "Mengunduh ${updateState.downloadingProgress}%"
                                        else -> "UPDATE skrng"
                                    },
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                // Floating Top-Center Download Icon Badge with Orbital Ring
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .size(width = 136.dp, height = 74.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        rotate(degrees = -14f, pivot = center) {
                            drawOval(
                                brush = Brush.horizontalGradient(
                                    listOf(Color(0xFF22D3EE), Color(0xFFA855F7), Color(0xFF38BDF8))
                                ),
                                topLeft = Offset(size.width * 0.08f, size.height * 0.25f),
                                size = Size(size.width * 0.84f, size.height * 0.48f),
                                style = Stroke(width = 5f)
                            )
                        }
                        drawCircle(
                            color = Color(0xFF38BDF8),
                            radius = 4f,
                            center = Offset(size.width * 0.10f, size.height * 0.56f)
                        )
                        drawCircle(
                            color = Color(0xFFE879F9),
                            radius = 4f,
                            center = Offset(size.width * 0.90f, size.height * 0.42f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF06B6D4), Color(0xFF3B82F6), Color(0xFFC026D3))
                                )
                            )
                            .border(1.5.dp, Color(0xCCFFFFFF), RoundedCornerShape(17.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Update",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                // Floating Top-Right Close Button ("X")
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = 20.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xE01E1B4B))
                        .border(1.5.dp, Color(0xCCFFFFFF), CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
