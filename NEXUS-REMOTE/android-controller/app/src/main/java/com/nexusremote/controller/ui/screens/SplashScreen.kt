package com.nexusremote.controller.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexusremote.controller.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private data class WelcomeDoorSlices(
    val leftLeaf: ImageBitmap,
    val rightLeaf: ImageBitmap,
)

private fun loadWelcomeDoorSlices(context: Context): WelcomeDoorSlices? = runCatching {
    val opts = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inScaled = false
    }
    val source = BitmapFactory.decodeResource(context.resources, R.drawable.nexus_welcome_door, opts)
        ?: return@runCatching null
    val splitX = (source.width / 2).coerceIn(1, source.width - 1)
    val leftBmp = Bitmap.createBitmap(source, 0, 0, splitX, source.height)
    val rightBmp = Bitmap.createBitmap(source, splitX, 0, source.width - splitX, source.height)
    WelcomeDoorSlices(
        leftLeaf = leftBmp.asImageBitmap(),
        rightLeaf = rightBmp.asImageBitmap(),
    )
}.getOrNull()

private fun prepareDoorMediaPlayer(context: Context): MediaPlayer? = runCatching {
    val afd = context.resources.openRawResourceFd(R.raw.nexus_door_open_sfx) ?: return@runCatching null
    MediaPlayer().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        afd.close()
        setVolume(0.95f, 0.95f)
        prepare()
    }
}.getOrNull()

private val DoorInwardEasing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
private const val DOOR_OPEN_DURATION_MS = 2500
private const val DOOR_MAX_ROTATION_DEG = 96f

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val slices = remember(context) { loadWelcomeDoorSlices(context) }

    var isOpening by remember { mutableStateOf(false) }
    var isDoorOpen by remember { mutableStateOf(false) }
    var isEntering by remember { mutableStateOf(false) }
    var completionDispatched by remember { mutableStateOf(false) }
    var audioStarted by remember { mutableStateOf(false) }

    val preloadedPlayer = remember(context) { prepareDoorMediaPlayer(context) }

    DisposableEffect(preloadedPlayer) {
        onDispose {
            if (!audioStarted) {
                runCatching { preloadedPlayer?.release() }
            }
        }
    }

    val doorProgress = remember { Animatable(0f) }
    val tapPulse = remember { Animatable(0f) }

    val idlePulseTransition = rememberInfiniteTransition(label = "nexus_door_idle_pulse")
    val idleGlow by idlePulseTransition.animateFloat(
        initialValue = 0.20f,
        targetValue = 0.52f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "idleGlow",
    )

    LaunchedEffect(isOpening) {
        if (!isOpening || isDoorOpen || completionDispatched) return@LaunchedEffect

        // Putar efek suara sci-fi pintu kaca cair tepat saat pintu mulai terbuka
        runCatching {
            val mp = preloadedPlayer ?: prepareDoorMediaPlayer(context)
            if (mp != null) {
                audioStarted = true
                mp.setOnCompletionListener { finishedPlayer ->
                    runCatching { finishedPlayer.release() }
                }
                mp.setOnErrorListener { erroredPlayer, _, _ ->
                    runCatching { erroredPlayer.release() }
                    true
                }
                mp.start()
            }
        }

        val pulseJob = launch {
            tapPulse.snapTo(0f)
            tapPulse.animateTo(1f, tween(durationMillis = 160))
            tapPulse.animateTo(0f, tween(durationMillis = 420))
        }

        try {
            withTimeoutOrNull(DOOR_OPEN_DURATION_MS + 900L) {
                doorProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = DOOR_OPEN_DURATION_MS,
                        easing = DoorInwardEasing,
                    ),
                )
            }
            if (doorProgress.value < 1f) {
                doorProgress.snapTo(1f)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            doorProgress.snapTo(1f)
        } finally {
            pulseJob.cancel()
            isOpening = false
            isDoorOpen = true
            isEntering = true
            if (!completionDispatched) {
                completionDispatched = true
                onFinished()
            }
        }
    }

    val p = doorProgress.value.coerceIn(0f, 1f)
    val seamGlow = tapPulse.value.coerceIn(0f, 1f)
    val dollyCurve = p.pow(1.38f)
    val cameraDollyScale = 1f + 0.64f * dollyCurve
    val cameraDist = 14f * density
    val interactionSource = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF02050D))
            .semantics {
                contentDescription = "Pintu masuk NEXUS. Ketuk di mana saja untuk membuka pintu."
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                enabled = !isOpening && !isDoorOpen && !isEntering,
            ) {
                runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                isOpening = true
            },
        contentAlignment = Alignment.Center,
    ) {
        val aspect = if (maxHeight > 0.dp) maxWidth / maxHeight else 0.46f
        val doorBoxModifier = if (aspect > 0.62f) {
            Modifier
                .width(maxHeight * 0.52f)
                .fillMaxHeight()
        } else {
            Modifier.fillMaxSize()
        }

        // Lapisan ruang futuristik 3D di balik pintu dengan efek kamera masuk ke dalam
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.48f

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0A2E63).copy(alpha = 0.14f + p * 0.62f),
                        Color(0xFF040E22).copy(alpha = 0.88f),
                        Color(0xFF02050D),
                    ),
                    center = Offset(cx, cy),
                    radius = size.maxDimension * (0.32f + dollyCurve * 0.68f),
                ),
            )

            if (p > 0.01f) {
                // Garis perspektif lorong ruangan futuristik yang mendekat ke arah kamera
                val railAlpha = (p * 0.48f * (1f - p * 0.25f)).coerceIn(0f, 0.48f)
                val innerRadiusX = size.width * (0.04f + dollyCurve * 0.14f)
                val innerRadiusY = size.height * (0.05f + dollyCurve * 0.16f)
                val corners = listOf(
                    Offset(0f, 0f) to Offset(cx - innerRadiusX, cy - innerRadiusY),
                    Offset(size.width, 0f) to Offset(cx + innerRadiusX, cy - innerRadiusY),
                    Offset(0f, size.height) to Offset(cx - innerRadiusX, cy + innerRadiusY),
                    Offset(size.width, size.height) to Offset(cx + innerRadiusX, cy + innerRadiusY),
                )
                for ((outerPt, innerPt) in corners) {
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF38BDF8).copy(alpha = railAlpha * 0.15f),
                                Color(0xFF22D3EE).copy(alpha = railAlpha),
                            ),
                            start = innerPt,
                            end = outerPt,
                        ),
                        start = innerPt,
                        end = outerPt,
                        strokeWidth = (1.2f + dollyCurve * 1.8f).dp.toPx(),
                    )
                }

                // Bingkai portal kedalaman 3D di dalam ruangan yang ikut membesar saat kamera meluncur masuk
                for (layerIdx in 0..2) {
                    val baseFraction = 0.24f + layerIdx * 0.18f
                    val ringProgress = ((baseFraction + dollyCurve * 0.56f) % 1.0f).coerceIn(0.08f, 1.0f)
                    val ringW = size.width * ringProgress * 1.12f
                    val ringH = size.height * ringProgress * 0.96f
                    val ringAlpha = (sin(ringProgress * Math.PI).toFloat() * p * 0.42f).coerceIn(0f, 0.42f)
                    if (ringAlpha > 0.01f) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF7DD3FC).copy(alpha = ringAlpha),
                                    Color(0xFF0EA5E9).copy(alpha = ringAlpha * 0.45f),
                                    Color(0xFF38BDF8).copy(alpha = ringAlpha),
                                ),
                            ),
                            topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
                            size = Size(ringW, ringH),
                            cornerRadius = CornerRadius(24.dp.toPx() * ringProgress, 24.dp.toPx() * ringProgress),
                            style = Stroke(width = (1.0f + ringProgress * 1.6f).dp.toPx()),
                        )
                    }
                }

                // Berkas cahaya portal vertikal dari celah pintu saat terbuka
                val portalHalfW = size.width * (0.04f + dollyCurve * 0.48f)
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF0EA5E9).copy(alpha = (0.14f + p * 0.22f) * (1f - p * 0.25f)),
                            Color(0xFF38BDF8).copy(alpha = (0.24f + p * 0.26f) * (1f - p * 0.25f)),
                            Color(0xFF0EA5E9).copy(alpha = (0.14f + p * 0.22f) * (1f - p * 0.25f)),
                            Color.Transparent,
                        ),
                        startX = cx - portalHalfW,
                        endX = cx + portalHalfW,
                    ),
                )

                // Partikel cahaya meluncur keluar melewati kamera saat memasuki ruangan
                val particleCount = 14
                for (idx in 0 until particleCount) {
                    val angle = (idx * 25.7f + 12f) * (Math.PI / 180.0)
                    val radialDist = (0.10f + dollyCurve * (0.45f + (idx % 3) * 0.18f)) * size.maxDimension * 0.55f
                    val px = cx + (cos(angle) * radialDist).toFloat()
                    val py = cy + (sin(angle) * radialDist).toFloat()
                    val pAlpha = (sin(p * Math.PI).toFloat() * 0.55f).coerceIn(0f, 0.55f)
                    if (pAlpha > 0.02f) {
                        drawCircle(
                            color = Color(0xFF7DD3FC).copy(alpha = pAlpha),
                            radius = (1.5f + dollyCurve * 2.2f).dp.toPx(),
                            center = Offset(px, py),
                        )
                    }
                }
            }
        }

        // Lapisan Pintu Ganda dengan transformasi kamera ikut masuk ke dalam
        Box(
            modifier = doorBoxModifier
                .graphicsLayer {
                    scaleX = cameraDollyScale
                    scaleY = cameraDollyScale
                    transformOrigin = TransformOrigin(0.5f, 0.48f)
                }
                .clipToBounds(),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (p > 0.01f) {
                    val shadowSpan = size.width * 0.28f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.84f * p),
                                Color.Transparent,
                            ),
                            startX = 0f,
                            endX = shadowSpan,
                        ),
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.84f * p),
                            ),
                            startX = size.width - shadowSpan,
                            endX = size.width,
                        ),
                    )
                }
            }

            Row(modifier = Modifier.fillMaxSize()) {
                // DAUN PINTU KIRI — Engsel kiri (0f, 0.5f), berputar INWARD (+rotationY)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            rotationY = p * DOOR_MAX_ROTATION_DEG
                            cameraDistance = cameraDist
                            alpha = if (p > 0.84f) ((1f - p) / 0.16f).coerceIn(0f, 1f) else 1f
                        }
                        .clipToBounds(),
                ) {
                    if (slices != null) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawImage(
                                image = slices.leftLeaf,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(slices.leftLeaf.width, slices.leftLeaf.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                            )
                        }
                    } else {
                        FallbackHalfDoor(isLeft = true)
                    }

                    DoorLeafShadingOverlay(
                        isLeft = true,
                        progress = p,
                        idleGlow = idleGlow,
                    )
                }

                // DAUN PINTU KANAN — Engsel kanan (1f, 0.5f), berputar INWARD (-rotationY)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(1f, 0.5f)
                            rotationY = -(p * DOOR_MAX_ROTATION_DEG)
                            cameraDistance = cameraDist
                            alpha = if (p > 0.84f) ((1f - p) / 0.16f).coerceIn(0f, 1f) else 1f
                        }
                        .clipToBounds(),
                ) {
                    if (slices != null) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawImage(
                                image = slices.rightLeaf,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(slices.rightLeaf.width, slices.rightLeaf.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                            )
                        }
                    } else {
                        FallbackHalfDoor(isLeft = false)
                    }

                    DoorLeafShadingOverlay(
                        isLeft = false,
                        progress = p,
                        idleGlow = idleGlow,
                    )
                }
            }

            // Engsel chrome kiri & kanan + denyut kunci neon saat pintu baru diketuk
            Canvas(modifier = Modifier.fillMaxSize()) {
                val hingeAlpha = (1f - p * 0.65f).coerceIn(0.2f, 1f)
                val hingeHeight = size.height * 0.052f
                val hingeWidth = 5.dp.toPx()
                val hingePositions = listOf(0.18f, 0.50f, 0.82f)
                for (fraction in hingePositions) {
                    val topY = size.height * fraction - hingeHeight / 2f
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(
                                Color(0xFF94A3B8).copy(alpha = 0.65f * hingeAlpha),
                                Color(0xFFE2E8F0).copy(alpha = 0.85f * hingeAlpha),
                                Color(0xFF38BDF8).copy(alpha = 0.45f * hingeAlpha),
                            ),
                        ),
                        topLeft = Offset(0f, topY),
                        size = Size(hingeWidth, hingeHeight),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(
                                Color(0xFF94A3B8).copy(alpha = 0.65f * hingeAlpha),
                                Color(0xFFE2E8F0).copy(alpha = 0.85f * hingeAlpha),
                                Color(0xFF38BDF8).copy(alpha = 0.45f * hingeAlpha),
                            ),
                        ),
                        topLeft = Offset(size.width - hingeWidth, topY),
                        size = Size(hingeWidth, hingeHeight),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                }

                if (seamGlow > 0.01f) {
                    val centerX = size.width * 0.5f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF38BDF8).copy(alpha = 0.68f * seamGlow),
                                Color(0xFFE0F2FE).copy(alpha = 0.92f * seamGlow),
                                Color(0xFF38BDF8).copy(alpha = 0.68f * seamGlow),
                                Color.Transparent,
                            ),
                            startX = centerX - 18.dp.toPx(),
                            endX = centerX + 18.dp.toPx(),
                        ),
                    )
                }

                if (!isOpening && !isDoorOpen) {
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFF22D3EE).copy(alpha = idleGlow * 0.24f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.88f),
                            radius = size.width * 0.42f,
                        ),
                        topLeft = Offset(size.width * 0.08f, size.height * 0.80f),
                        size = Size(size.width * 0.84f, size.height * 0.16f),
                    )
                }
            }

            if (slices == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer { alpha = (1f - p * 3f).coerceIn(0f, 1f) }
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xAA040C1D))
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "NEXUS — KETUK UNTUK MELANJUTKAN",
                        color = Color(0xFFBAE6FD),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun DoorLeafShadingOverlay(
    isLeft: Boolean,
    progress: Float,
    idleGlow: Float,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (progress > 0.005f) {
            val depthAlpha = (progress * 0.62f).coerceIn(0f, 0.62f)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = if (isLeft) {
                        listOf(
                            Color.Black.copy(alpha = depthAlpha * 0.25f),
                            Color.Black.copy(alpha = depthAlpha),
                        )
                    } else {
                        listOf(
                            Color.Black.copy(alpha = depthAlpha),
                            Color.Black.copy(alpha = depthAlpha * 0.25f),
                        )
                    },
                ),
            )
        }

        val sweepOffset = (sin(progress * Math.PI).toFloat()) * 0.45f
        val beamCenter = if (isLeft) {
            size.width * (0.72f - sweepOffset)
        } else {
            size.width * (0.28f + sweepOffset)
        }
        val shineAlpha = (0.04f + idleGlow * 0.06f) * (1f - progress * 0.65f)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFF7DD3FC).copy(alpha = shineAlpha),
                    Color.White.copy(alpha = shineAlpha * 1.15f),
                    Color.Transparent,
                ),
                start = Offset(beamCenter - size.width * 0.28f, 0f),
                end = Offset(beamCenter + size.width * 0.28f, size.height),
            ),
        )

        val edgeWidth = 3.5.dp.toPx()
        val edgeAlpha = (sin(progress * Math.PI).toFloat() * 0.9f).coerceIn(0f, 0.9f)
        if (edgeAlpha > 0.02f) {
            val edgeX = if (isLeft) size.width - edgeWidth else 0f
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF94A3B8).copy(alpha = edgeAlpha * 0.6f),
                        Color(0xFF38BDF8).copy(alpha = edgeAlpha),
                        Color(0xFFE0F2FE).copy(alpha = edgeAlpha),
                        Color(0xFF38BDF8).copy(alpha = edgeAlpha),
                        Color(0xFF94A3B8).copy(alpha = edgeAlpha * 0.6f),
                    ),
                ),
                topLeft = Offset(edgeX, 0f),
                size = Size(edgeWidth, size.height),
            )
        }
    }
}

@Composable
private fun FallbackHalfDoor(isLeft: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = if (isLeft) {
                        listOf(Color(0xFF061024), Color(0xFF0B2244))
                    } else {
                        listOf(Color(0xFF0B2244), Color(0xFF061024))
                    },
                ),
            ),
    )
}
