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
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.TextStyle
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

private data class WelcomeDoorLayers(
    val leftLeaf: ImageBitmap,
    val rightLeaf: ImageBitmap,
    val intactPlaque: ImageBitmap,
    val intactPrompt: ImageBitmap,
)

private fun loadWelcomeDoorLayers(context: Context): WelcomeDoorLayers? = runCatching {
    val opts = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inScaled = false
    }
    val left = BitmapFactory.decodeResource(context.resources, R.drawable.nexus_door_left, opts)
        ?: return@runCatching null
    val right = BitmapFactory.decodeResource(context.resources, R.drawable.nexus_door_right, opts)
        ?: return@runCatching null
    val plaque = BitmapFactory.decodeResource(context.resources, R.drawable.nexus_door_plaque, opts)
        ?: return@runCatching null
    val prompt = BitmapFactory.decodeResource(context.resources, R.drawable.nexus_door_prompt, opts)
        ?: return@runCatching null
    WelcomeDoorLayers(
        leftLeaf = left.asImageBitmap(),
        rightLeaf = right.asImageBitmap(),
        intactPlaque = plaque.asImageBitmap(),
        intactPrompt = prompt.asImageBitmap(),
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

private val DoorSequenceEasing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
private const val DOOR_SEQUENCE_DURATION_MS = 2750
private const val LEFT_DOOR_OUTWARD_MAX_DEG = 78f
private const val RIGHT_DOOR_INWARD_MAX_DEG = 92f

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val layers = remember(context) { loadWelcomeDoorLayers(context) }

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

    val sequenceProgress = remember { Animatable(0f) }
    val tapPulse = remember { Animatable(0f) }

    val idlePulseTransition = rememberInfiniteTransition(label = "nexus_door_idle_pulse")
    val idleGlow by idlePulseTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.56f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "idleGlow",
    )

    LaunchedEffect(isOpening) {
        if (!isOpening || isDoorOpen || completionDispatched) return@LaunchedEffect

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
            withTimeoutOrNull(DOOR_SEQUENCE_DURATION_MS + 900L) {
                sequenceProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = DOOR_SEQUENCE_DURATION_MS,
                        easing = DoorSequenceEasing,
                    ),
                )
            }
            if (sequenceProgress.value < 1f) {
                sequenceProgress.snapTo(1f)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            sequenceProgress.snapTo(1f)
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

    val p = sequenceProgress.value.coerceIn(0f, 1f)
    // Gerakan pintu penuh selesai di p = 0.74, dilanjutkan kamera masuk & pengenalan emblem NEXUS
    val swing = (p / 0.74f).coerceIn(0f, 1f)
    val smoothSwing = swing * swing * (3f - 2f * swing)
    val seamGlow = tapPulse.value.coerceIn(0f, 1f)
    val dollyCurve = p.pow(1.26f)
    val cameraDollyScale = 1f + 0.86f * dollyCurve
    val cameraDist = 14f * density
    val promptAlpha = (1f - (p / 0.16f)).coerceIn(0f, 1f)

    // Cahaya & emblem NEXUS muncul di dalam lorong gelap saat kamera masuk (0.50 .. 1.0)
    val revealProgress = ((p - 0.50f) / 0.30f).coerceIn(0f, 1f)
    val revealFadeOut = if (p > 0.90f) ((1f - p) / 0.10f).coerceIn(0f, 1f) else 1f
    val chamberCrestAlpha = revealProgress * revealFadeOut
    val chamberCrestScale = 0.88f + 0.16f * ((p - 0.50f).coerceIn(0f, 0.50f) * 2f)

    val interactionSource = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF02040A))
            .clipToBounds()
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

        // Latar lorong 3D di balik pintu saat kamera meluncur masuk ke dalam
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.48f

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF09254F).copy(alpha = 0.12f + smoothSwing * 0.52f),
                        Color(0xFF030B1B).copy(alpha = 0.90f),
                        Color(0xFF02040A),
                    ),
                    center = Offset(cx, cy),
                    radius = size.maxDimension * (0.30f + dollyCurve * 0.72f),
                ),
            )

            if (p > 0.01f) {
                val railAlpha = (p * 0.46f * (1f - p * 0.30f)).coerceIn(0f, 0.46f)
                val innerRadiusX = size.width * (0.04f + dollyCurve * 0.15f)
                val innerRadiusY = size.height * (0.05f + dollyCurve * 0.17f)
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
                                Color(0xFF38BDF8).copy(alpha = railAlpha * 0.14f),
                                Color(0xFF22D3EE).copy(alpha = railAlpha),
                            ),
                            start = innerPt,
                            end = outerPt,
                        ),
                        start = innerPt,
                        end = outerPt,
                        strokeWidth = (1.1f + dollyCurve * 1.9f).dp.toPx(),
                    )
                }

                // Lengkungan portal kedalaman lorong saat kamera masuk melewati pintu
                for (layerIdx in 0..3) {
                    val baseFraction = 0.18f + layerIdx * 0.20f
                    val ringProgress = ((baseFraction + dollyCurve * 0.62f) % 1.0f).coerceIn(0.08f, 1.0f)
                    val ringW = size.width * ringProgress * 1.15f
                    val ringH = size.height * ringProgress * 0.96f
                    val ringAlpha = (sin(ringProgress * Math.PI).toFloat() * p * 0.40f).coerceIn(0f, 0.40f)
                    if (ringAlpha > 0.01f) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF7DD3FC).copy(alpha = ringAlpha),
                                    Color(0xFF0EA5E9).copy(alpha = ringAlpha * 0.35f),
                                    Color(0xFF38BDF8).copy(alpha = ringAlpha * 0.85f),
                                ),
                            ),
                            topLeft = Offset(cx - ringW / 2f, cy - ringH / 2f),
                            size = Size(ringW, ringH),
                            cornerRadius = CornerRadius(26.dp.toPx() * ringProgress, 26.dp.toPx() * ringProgress),
                            style = Stroke(width = (1.0f + ringProgress * 1.6f).dp.toPx()),
                        )
                    }
                }

                // Partikel cahaya tipis yang lewat ke samping kamera
                for (idx in 0 until 14) {
                    val angle = (idx * 25.7f + 12f) * (Math.PI / 180.0)
                    val radialDist = (0.10f + dollyCurve * (0.45f + (idx % 3) * 0.18f)) * size.maxDimension * 0.55f
                    val px = cx + (cos(angle) * radialDist).toFloat()
                    val py = cy + (sin(angle) * radialDist).toFloat()
                    val pAlpha = (sin(p * Math.PI).toFloat() * 0.52f).coerceIn(0f, 0.52f)
                    if (pAlpha > 0.02f) {
                        drawCircle(
                            color = Color(0xFF7DD3FC).copy(alpha = pAlpha),
                            radius = (1.4f + dollyCurve * 2.1f).dp.toPx(),
                            center = Offset(px, py),
                        )
                    }
                }
            }
        }

        // Emblem NEXUS bercahaya di dalam ruangan saat pintu terbuka & kamera meluncur masuk
        if (chamberCrestAlpha > 0.01f) {
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = chamberCrestAlpha
                        scaleX = chamberCrestScale
                        scaleY = chamberCrestScale
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "NEXUS",
                    style = TextStyle(
                        fontSize = 44.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 9.sp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFF8FAFC),
                                Color(0xFF7DD3FC),
                                Color(0xFF0EA5E9),
                            ),
                        ),
                    ),
                )
            }
        }

        // Lapisan Pintu Ganda Berarah Berlawanan + Spanduk Utuh Tidak Terpotong
        Box(
            modifier = doorBoxModifier
                .graphicsLayer {
                    scaleX = cameraDollyScale
                    scaleY = cameraDollyScale
                    transformOrigin = TransformOrigin(0.5f, 0.48f)
                },
        ) {
            // Bayangan tepi ruangan saat kedua pintu bergerak
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (smoothSwing > 0.01f) {
                    val shadowSpan = size.width * 0.26f
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.80f * smoothSwing), Color.Transparent),
                            startX = 0f,
                            endX = shadowSpan,
                        ),
                    )
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f * smoothSwing)),
                            startX = size.width - shadowSpan,
                            endX = size.width,
                        ),
                    )
                }
            }

            // 1. PINTU KANAN — Engsel kanan (1f, 0.5f), mengayun KE DALAM (-rotationY)
            val rightDoorFade = if (p > 0.68f) ((0.88f - p) / 0.20f).coerceIn(0f, 1f) else 1f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(1f, 0.5f)
                        rotationY = -(smoothSwing * RIGHT_DOOR_INWARD_MAX_DEG)
                        cameraDistance = cameraDist
                        alpha = rightDoorFade
                    },
            ) {
                if (layers != null) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val halfW = (size.width * 0.5f).roundToInt()
                        val fullW = size.width.roundToInt()
                        val fullH = size.height.roundToInt()

                        // Daun pintu kanan menempati separuh kanan [halfW..fullW]
                        drawImage(
                            image = layers.rightLeaf,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(layers.rightLeaf.width, layers.rightLeaf.height),
                            dstOffset = IntOffset(halfW, 0),
                            dstSize = IntSize((fullW - halfW).coerceAtLeast(1), fullH.coerceAtLeast(1)),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(200.dp)
                            .align(Alignment.CenterEnd)
                            .background(Brush.linearGradient(listOf(Color(0xFF0B2244), Color(0xFF061024)))),
                    )
                }

                // Bayangan kedalaman & kilau tepi daun pintu kanan
                DoorLeafShadingOverlay(
                    isLeft = false,
                    progress = smoothSwing,
                    idleGlow = idleGlow,
                )
            }

            // 2. PINTU KIRI — Engsel kiri (0f, 0.5f), mengayun KE LUAR ke arah penonton (-rotationY)
            val leftDoorFade = if (p > 0.66f) ((0.84f - p) / 0.18f).coerceIn(0f, 1f) else 1f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        rotationY = -(smoothSwing * LEFT_DOOR_OUTWARD_MAX_DEG)
                        cameraDistance = cameraDist
                        alpha = leftDoorFade
                    },
            ) {
                if (layers != null) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val halfW = (size.width * 0.5f).roundToInt()
                        val fullH = size.height.roundToInt()
                        drawImage(
                            image = layers.leftLeaf,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(layers.leftLeaf.width, layers.leftLeaf.height),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(halfW.coerceAtLeast(1), fullH.coerceAtLeast(1)),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(200.dp)
                            .align(Alignment.CenterStart)
                            .background(Brush.linearGradient(listOf(Color(0xFF061024), Color(0xFF0B2244)))),
                    )
                }

                DoorLeafShadingOverlay(
                    isLeft = true,
                    progress = smoothSwing,
                    idleGlow = idleGlow,
                )
            }

            // 3. Denyut cahaya celah tengah di belakang spanduk saat pintu baru diketuk
            if (seamGlow > 0.01f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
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
            }

            // 4. SPANDUK UTUH ("Welcome To NEXUS" + Rantai + Mata) di LAPISAN DEPAN kedua pintu
            //    Selalu tampil utuh di depan (tidak pernah tertutup pintu kiri) dan berayun utuh bersama pintu kanan!
            if (layers != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(1f, 0.5f)
                            rotationY = -(smoothSwing * RIGHT_DOOR_INWARD_MAX_DEG)
                            cameraDistance = cameraDist
                            alpha = rightDoorFade
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val fullW = size.width.roundToInt()
                        val fullH = size.height.roundToInt()
                        drawImage(
                            image = layers.intactPlaque,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(layers.intactPlaque.width, layers.intactPlaque.height),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(fullW.coerceAtLeast(1), fullH.coerceAtLeast(1)),
                        )
                    }
                }
            }

            // 5. TOMBOL "KETUK UNTUK MELANJUTKAN" UTUH (terpisah dari pintu & memudar halus saat diketuk)
            if (promptAlpha > 0.01f) {
                if (layers != null) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = promptAlpha
                                val popScale = 1f + (1f - promptAlpha) * 0.05f
                                scaleX = popScale
                                scaleY = popScale
                            },
                    ) {
                        val topY = (size.height * 0.8152f).roundToInt()
                        val botY = (size.height * 0.9399f).roundToInt()
                        drawImage(
                            image = layers.intactPrompt,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(layers.intactPrompt.width, layers.intactPrompt.height),
                            dstOffset = IntOffset(0, topY),
                            dstSize = IntSize(
                                size.width.roundToInt().coerceAtLeast(1),
                                (botY - topY).coerceAtLeast(1),
                            ),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 52.dp)
                            .graphicsLayer { alpha = promptAlpha }
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xAA040C1D))
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = "KETUK UNTUK MELANJUTKAN",
                            color = Color(0xFFBAE6FD),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.4.sp,
                        )
                    }
                }
            }

            // 6. Engsel chrome tepi luar & pendar halus tombol saat diam
            Canvas(modifier = Modifier.fillMaxSize()) {
                val hingeAlpha = (1f - smoothSwing * 0.72f).coerceIn(0.18f, 1f)
                val hingeHeight = size.height * 0.052f
                val hingeWidth = 5.dp.toPx()
                for (fraction in listOf(0.18f, 0.50f, 0.82f)) {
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
        val halfW = size.width * 0.5f
        val startX = if (isLeft) 0f else halfW

        if (progress > 0.005f) {
            val depthAlpha = (progress * 0.48f).coerceIn(0f, 0.48f)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = if (isLeft) {
                        listOf(
                            Color.Transparent,
                            Color(0xFF7DD3FC).copy(alpha = progress * 0.08f),
                            Color.Black.copy(alpha = depthAlpha * 0.45f),
                        )
                    } else {
                        listOf(
                            Color.Black.copy(alpha = depthAlpha * 0.95f),
                            Color.Black.copy(alpha = depthAlpha * 0.25f),
                        )
                    },
                    startX = startX,
                    endX = startX + halfW,
                ),
                topLeft = Offset(startX, 0f),
                size = Size(halfW, size.height),
            )
        }

        val sweepOffset = (sin(progress * Math.PI).toFloat()) * 0.36f
        val beamCenter = if (isLeft) {
            halfW * (0.72f - sweepOffset)
        } else {
            halfW + halfW * (0.28f + sweepOffset)
        }
        val shineAlpha = (0.04f + idleGlow * 0.05f) * (1f - progress * 0.60f)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFF7DD3FC).copy(alpha = shineAlpha),
                    Color.White.copy(alpha = shineAlpha * 1.15f),
                    Color.Transparent,
                ),
                start = Offset(beamCenter - halfW * 0.28f, 0f),
                end = Offset(beamCenter + halfW * 0.28f, size.height),
            ),
            topLeft = Offset(startX, 0f),
            size = Size(halfW, size.height),
        )

        val edgeWidth = 3.5.dp.toPx()
        val edgeAlpha = (sin(progress * Math.PI).toFloat() * 0.88f).coerceIn(0f, 0.88f)
        if (edgeAlpha > 0.02f) {
            val edgeX = if (isLeft) halfW - edgeWidth else halfW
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
