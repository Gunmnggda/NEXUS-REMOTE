package com.nexusremote.agent.live

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.Build
import android.util.Base64
import android.util.DisplayMetrics
import android.view.WindowManager
import com.nexusremote.agent.service.NexusAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class AgentWebRtcManager(
    private val context: Context,
    private val sessionId: String,
    private val iceServersJson: String,
    private val projectionResultCode: Int,
    private val mediaProjectionData: Intent?,
    private val keepProjectionStandby: Boolean,
    private val onSignalSend: (JSONObject) -> Unit,
    private val onSessionStopped: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val disposed = AtomicBoolean(false)
    private val webrtcConnected = AtomicBoolean(false)
    private val controllerConfirmedWebRtcVideo = AtomicBoolean(false)
    private val relayFallbackActive = AtomicBoolean(false)
    private val relayEncodingInFlight = AtomicBoolean(false)
    private val relayFrameSeq = AtomicLong(1L)

    @Volatile
    private var lastRelayFrameSentMs = 0L

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var videoSender: RtpSender? = null
    private var screenCapturer: VideoCapturer? = null
    private var controlChannel: DataChannel? = null

    private var lanProbeSocket: ServerSocket? = null
    private var lanProbeJob: Job? = null
    private var statsJob: Job? = null
    private var relayFallbackTimerJob: Job? = null
    private var iceRecoveryJob: Job? = null

    @Volatile
    private var currentIceServersJson: String = iceServersJson

    @Volatile
    private var lanProbePort: Int = 0

    private val pendingRemoteIce = Collections.synchronizedList(mutableListOf<IceCandidate>())
    @Volatile
    private var hasRemoteDescription = false

    @Volatile
    private var currentQualityTier = "HIGH"
    @Volatile
    private var currentTargetFps = 24
    @Volatile
    private var currentMaxLongSide = 1280
    @Volatile
    private var captureWidth = 720
    @Volatile
    private var captureHeight = 1280

    private var prevBytesSent = 0L
    private var prevFramesEncoded = 0L
    private var prevStatsTimestampMs = 0L

    private val controlLock = Any()
    private var lastControlSeq = -1L
    private val seenNonces = LinkedHashSet<String>()
    private var cmdWindowStartMs = 0L
    private var cmdWindowCount = 0

    private val relayFrameSink = VideoSink { frame ->
        handleRelayVideoFrame(frame)
    }

    fun start() {
        ensureFactoryInitialized(context.applicationContext)
        val egl = EglBase.create()
        eglBase = egl

        val pcFactory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, false))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
        factory = pcFactory

        val textureHelper = SurfaceTextureHelper.create("NexusScreenCaptureThread", egl.eglBaseContext)
        surfaceTextureHelper = textureHelper

        val source = pcFactory.createVideoSource(true)
        videoSource = source

        val acquiredProjection = LiveProjectionVault.acquireProjection(
            context = context.applicationContext,
            resultCode = if (mediaProjectionData != null) projectionResultCode else null,
            data = mediaProjectionData,
            onRevoked = {
                if (!disposed.get()) {
                    onSessionStopped("Berbagi layar dihentikan oleh sistem Android atau pemilik perangkat")
                }
            }
        )
        if (acquiredProjection == null) {
            onSessionStopped("Otorisasi tangkapan layar perlu diperbarui")
            return
        }

        val capturer = NexusScreenCapturer(
            projectionProvider = { acquiredProjection },
            onProjectionUnavailable = {
                if (!disposed.get()) {
                    LiveProjectionVault.releaseAfterSession(keepStandbyIfSupported = false)
                    onSessionStopped("Sesi MediaProjection tidak lagi tersedia")
                }
            }
        )
        screenCapturer = capturer
        capturer.initialize(textureHelper, context.applicationContext, source.capturerObserver)

        val (targetW, targetH) = computeCaptureDimensions(currentMaxLongSide)
        captureWidth = targetW
        captureHeight = targetH
        runCatching {
            capturer.startCapture(targetW, targetH, currentTargetFps)
        }.onFailure { err ->
            onSessionStopped("Gagal memulai MediaProjection: ${err.message ?: "izin dibatalkan"}")
            return
        }

        val track = pcFactory.createVideoTrack("nexus-screen-video", source)
        track.setEnabled(true)
        track.addSink(relayFrameSink)
        videoTrack = track

        if (!createAndAttachPeerConnection(pcFactory, track)) {
            onSessionStopped("Gagal menginisialisasi PeerConnection WebRTC")
            return
        }

        AgentLiveState.updateStreamMetrics(
            status = "CONNECTING",
            qualityTier = currentQualityTier,
            width = targetW,
            height = targetH,
            fps = currentTargetFps
        )

        startLanProbeServer()
        createAndSendOffer()
        startStatsLoop()
        startRelayFallbackWatchdog()
    }

    private fun createAndAttachPeerConnection(pcFactory: PeerConnectionFactory, track: VideoTrack): Boolean {
        val iceServers = parseIceServers(currentIceServersJson)
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }

        val pc = pcFactory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                when (newState) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        webrtcConnected.set(true)
                        iceRecoveryJob?.cancel()
                        iceRecoveryJob = null
                        AgentLiveState.updateStreamMetrics(status = "STREAMING", lastMessage = "Streaming layar WebRTC aktif")
                        emitStreamState("STREAMING")
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        webrtcConnected.set(false)
                        controllerConfirmedWebRtcVideo.set(false)
                        relayFallbackActive.set(true)
                        AgentLiveState.updateStreamMetrics(status = "STREAMING", connectionMode = "WS_RELAY", lastMessage = "Menghubungkan ulang P2P via Relay...")
                        emitStreamState("STREAMING", connectionMode = "ws-relay")
                        scheduleIceRecovery()
                    }
                    PeerConnection.IceConnectionState.FAILED -> {
                        webrtcConnected.set(false)
                        controllerConfirmedWebRtcVideo.set(false)
                        relayFallbackActive.set(true)
                        AgentLiveState.updateStreamMetrics(
                            status = "STREAMING",
                            connectionMode = "WS_RELAY",
                            lastMessage = "WebRTC P2P terhalang NAT, memakai Relay Server"
                        )
                        emitStreamState("STREAMING", connectionMode = "ws-relay")
                        scheduleIceRecovery()
                    }
                    else -> Unit
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null || disposed.get()) return
                onSignalSend(
                    JSONObject()
                        .put("type", "live:ice")
                        .put("sessionId", sessionId)
                        .put("candidate", candidate.sdp)
                        .put("sdpMid", candidate.sdpMid ?: "")
                        .put("sdpMLineIndex", candidate.sdpMLineIndex)
                )
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {
                if (dc != null) attachControlDataChannel(dc)
            }
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {}
        }) ?: return false

        peerConnection = pc
        val dcInit = DataChannel.Init().apply { ordered = true }
        pc.createDataChannel("nexus-control", dcInit)?.let { attachControlDataChannel(it) }
        videoSender = pc.addTrack(track, listOf("nexus-screen-stream"))
        applySenderEncodingCaps(maxBitrateKbps = 2200, maxFps = currentTargetFps, scaleDownBy = 1.0)
        return true
    }

    fun renegotiateForController(updatedIceServersJson: String? = null) {
        if (disposed.get()) return
        val pcFactory = factory ?: return
        val track = videoTrack ?: return
        if (!updatedIceServersJson.isNullOrBlank()) {
            currentIceServersJson = updatedIceServersJson
        }
        scope.launch {
            if (disposed.get()) return@launch
            relayFallbackTimerJob?.cancel()
            iceRecoveryJob?.cancel()
            hasRemoteDescription = false
            pendingRemoteIce.clear()
            webrtcConnected.set(false)
            controllerConfirmedWebRtcVideo.set(false)
            relayFallbackActive.set(true)
            lastRelayFrameSentMs = 0L

            synchronized(controlLock) {
                lastControlSeq = -1L
                seenNonces.clear()
                cmdWindowStartMs = 0L
                cmdWindowCount = 0
            }

            runCatching { controlChannel?.close() }
            controlChannel = null
            runCatching { peerConnection?.close() }
            runCatching { peerConnection?.dispose() }
            peerConnection = null
            videoSender = null

            if (!createAndAttachPeerConnection(pcFactory, track)) {
                AgentLiveState.updateStreamMetrics(
                    status = "STREAMING",
                    connectionMode = "WS_RELAY",
                    lastMessage = "Pengendali tersambung ulang via Relay Server"
                )
                return@launch
            }

            emitLanCandidatesSnapshot()
            createAndSendOffer()
            startRelayFallbackWatchdog()
            AgentLiveState.updateStreamMetrics(
                status = "STREAMING",
                lastMessage = "Pengendali terhubung kembali ke sesi Live Screen"
            )
            emitStreamState("STREAMING")
        }
    }

    private fun startRelayFallbackWatchdog() {
        relayFallbackTimerJob?.cancel()
        relayFallbackTimerJob = scope.launch {
            delay(2_200L)
            if (!disposed.get() && !controllerConfirmedWebRtcVideo.get()) {
                relayFallbackActive.set(true)
                AgentLiveState.updateStreamMetrics(
                    status = "STREAMING",
                    connectionMode = "WS_RELAY",
                    lastMessage = "Mengirim tayangan layar via Relay Server"
                )
            }
        }
    }

    private fun scheduleIceRecovery() {
        if (disposed.get()) return
        if (iceRecoveryJob?.isActive == true) return
        iceRecoveryJob = scope.launch {
            while (isActive && !disposed.get() && !webrtcConnected.get()) {
                delay(12_000L)
                if (!disposed.get() && !webrtcConnected.get()) {
                    runCatching { peerConnection?.restartIce() }
                }
            }
        }
    }

    fun setRelayModeEnabled(enabled: Boolean) {
        if (disposed.get()) return
        if (!enabled) {
            controllerConfirmedWebRtcVideo.set(true)
            relayFallbackActive.set(false)
        } else {
            controllerConfirmedWebRtcVideo.set(false)
            relayFallbackActive.set(true)
        }
    }

    private fun handleRelayVideoFrame(frame: VideoFrame) {
        if (disposed.get()) return
        val shouldSendRelay = relayFallbackActive.get() || !controllerConfirmedWebRtcVideo.get()
        if (!shouldSendRelay) return

        val now = System.currentTimeMillis()
        val intervalMs = when (currentQualityTier) {
            "HIGH" -> 180L
            "LOW" -> 320L
            else -> 220L
        }
        if (now - lastRelayFrameSentMs < intervalMs) return
        if (!relayEncodingInFlight.compareAndSet(false, true)) return

        val origBuf = frame.buffer
        val origW = origBuf.width
        val origH = origBuf.height
        if (origW <= 0 || origH <= 0) {
            relayEncodingInFlight.set(false)
            return
        }

        val maxSide = when (currentQualityTier) {
            "HIGH" -> 600
            "LOW" -> 420
            else -> 512
        }
        val longSide = max(origW, origH)
        val scale = if (longSide > maxSide) maxSide.toDouble() / longSide.toDouble() else 1.0
        val targetW = (((origW * scale).roundToInt()).coerceAtLeast(160)) and 3.inv()
        val targetH = (((origH * scale).roundToInt()).coerceAtLeast(160)) and 3.inv()

        var i420: VideoFrame.I420Buffer? = null
        val nv21Bytes: ByteArray
        val outW: Int
        val outH: Int
        try {
            i420 = if (targetW < origW || targetH < origH) {
                val scaled = origBuf.cropAndScale(0, 0, origW, origH, targetW, targetH)
                try {
                    scaled.toI420()
                } finally {
                    scaled.release()
                }
            } else {
                origBuf.toI420()
            }
            if (i420 == null) {
                relayEncodingInFlight.set(false)
                return
            }
            outW = i420.width
            outH = i420.height
            nv21Bytes = i420ToNv21(i420)
        } catch (_: Throwable) {
            relayEncodingInFlight.set(false)
            return
        } finally {
            runCatching { i420?.release() }
        }

        val rotation = frame.rotation
        lastRelayFrameSentMs = now
        val jpegQuality = when (currentQualityTier) {
            "HIGH" -> 62
            "LOW" -> 48
            else -> 55
        }
        val approxFps = (1000L / intervalMs).toInt()

        scope.launch(Dispatchers.Default) {
            try {
                if (disposed.get()) return@launch
                val baos = ByteArrayOutputStream()
                val yuvImage = YuvImage(nv21Bytes, ImageFormat.NV21, outW, outH, null)
                if (!yuvImage.compressToJpeg(Rect(0, 0, outW, outH), jpegQuality, baos)) return@launch
                val jpegBytes = baos.toByteArray()
                if (jpegBytes.isEmpty()) return@launch
                val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                if (b64.length > 480_000) return@launch
                val bitrateKbps = ((jpegBytes.size * 8.0 * approxFps) / 1000.0).roundToInt()

                onSignalSend(
                    JSONObject()
                        .put("type", "live:frame")
                        .put("sessionId", sessionId)
                        .put("width", outW)
                        .put("height", outH)
                        .put("rotation", rotation)
                        .put("seq", relayFrameSeq.getAndIncrement())
                        .put("ts", System.currentTimeMillis())
                        .put("fps", approxFps)
                        .put("bitrateKbps", bitrateKbps)
                        .put("data", b64)
                )
            } finally {
                relayEncodingInFlight.set(false)
            }
        }
    }

    private fun i420ToNv21(buffer: VideoFrame.I420Buffer): ByteArray {
        val width = buffer.width
        val height = buffer.height
        val ySize = width * height
        val uvWidth = (width + 1) / 2
        val uvHeight = (height + 1) / 2
        val nv21 = ByteArray(ySize + uvWidth * uvHeight * 2)

        val yBuf = buffer.dataY.duplicate()
        val uBuf = buffer.dataU.duplicate()
        val vBuf = buffer.dataV.duplicate()
        val yStride = buffer.strideY
        val uStride = buffer.strideU
        val vStride = buffer.strideV

        if (yStride == width) {
            yBuf.position(0)
            yBuf.get(nv21, 0, ySize)
        } else {
            for (row in 0 until height) {
                yBuf.position(row * yStride)
                yBuf.get(nv21, row * width, width)
            }
        }

        var dstPos = ySize
        for (row in 0 until uvHeight) {
            val uRowStart = row * uStride
            val vRowStart = row * vStride
            for (col in 0 until uvWidth) {
                nv21[dstPos++] = vBuf.get(vRowStart + col)
                nv21[dstPos++] = uBuf.get(uRowStart + col)
            }
        }
        return nv21
    }

    private fun attachControlDataChannel(channel: DataChannel) {
        controlChannel = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {}
            override fun onMessage(buffer: DataChannel.Buffer) {
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                val raw = String(bytes, Charsets.UTF_8)
                runCatching { JSONObject(raw) }.onSuccess { msg ->
                    if (msg.optString("type") == "live:control") {
                        handleControlCommand(msg, replyViaDataChannel = true)
                    }
                }
            }
        })
    }

    private fun createAndSendOffer() {
        val pc = peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
        }
        pc.createOffer(object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                if (sdp == null || disposed.get()) return
                pc.setLocalDescription(object : SdpObserver {
                    override fun onCreateSuccess(p0: SessionDescription?) {}
                    override fun onSetSuccess() {
                        onSignalSend(
                            JSONObject()
                                .put("type", "live:offer")
                                .put("sessionId", sessionId)
                                .put("sdp", sdp.description)
                        )
                    }
                    override fun onCreateFailure(err: String?) {}
                    override fun onSetFailure(err: String?) {
                        relayFallbackActive.set(true)
                        emitStreamState("CONNECTING", connectionMode = "ws-relay")
                    }
                }, sdp)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(err: String?) {
                relayFallbackActive.set(true)
                emitStreamState("CONNECTING", connectionMode = "ws-relay")
            }
            override fun onSetFailure(err: String?) {}
        }, constraints)
    }

    fun applyRemoteAnswer(sdpText: String) {
        val pc = peerConnection ?: return
        if (disposed.get() || sdpText.isBlank()) return
        val answer = SessionDescription(SessionDescription.Type.ANSWER, sdpText)
        pc.setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onSetSuccess() {
                hasRemoteDescription = true
                synchronized(pendingRemoteIce) {
                    pendingRemoteIce.forEach { pc.addIceCandidate(it) }
                    pendingRemoteIce.clear()
                }
            }
            override fun onCreateFailure(err: String?) {}
            override fun onSetFailure(err: String?) {
                relayFallbackActive.set(true)
            }
        }, answer)
    }

    fun addRemoteIceCandidate(candidate: String, sdpMid: String, sdpMLineIndex: Int) {
        if (disposed.get() || candidate.isBlank()) return
        val ice = IceCandidate(sdpMid, sdpMLineIndex, candidate)
        val pc = peerConnection
        if (pc != null && hasRemoteDescription) {
            pc.addIceCandidate(ice)
        } else {
            pendingRemoteIce.add(ice)
        }
    }

    fun onConfigurationOrScreenChanged() {
        if (disposed.get()) return
        val (newW, newH) = computeCaptureDimensions(currentMaxLongSide)
        if (newW != captureWidth || newH != captureHeight) {
            captureWidth = newW
            captureHeight = newH
            runCatching {
                screenCapturer?.changeCaptureFormat(newW, newH, currentTargetFps)
            }
            AgentLiveState.updateStreamMetrics(width = newW, height = newH)
        }
    }

    fun applyQualityHint(msg: JSONObject) {
        if (disposed.get()) return
        val tier = msg.optString("tier", "HIGH").uppercase()
        val reqMaxFps = msg.optInt("maxFps", when (tier) {
            "LOW" -> 15
            "BALANCED" -> 24
            else -> 30
        }).coerceIn(8, 30)
        val reqBitrateKbps = msg.optInt("maxBitrateKbps", when (tier) {
            "LOW" -> 480
            "BALANCED" -> 1150
            else -> 2400
        }).coerceIn(220, 4500)
        val scaleDownBy = msg.optDouble("scaleDownBy", when (tier) {
            "LOW" -> 1.75
            "BALANCED" -> 1.25
            else -> 1.0
        }).coerceIn(1.0, 2.5)

        val nextLongSide = when (tier) {
            "LOW" -> 720
            "BALANCED" -> 960
            else -> 1280
        }

        val prevFps = currentTargetFps
        currentQualityTier = tier
        currentTargetFps = reqMaxFps
        currentMaxLongSide = nextLongSide

        val (newW, newH) = computeCaptureDimensions(nextLongSide)
        if (newW != captureWidth || newH != captureHeight || prevFps != reqMaxFps) {
            captureWidth = newW
            captureHeight = newH
            runCatching {
                screenCapturer?.changeCaptureFormat(newW, newH, reqMaxFps)
            }
        }

        applySenderEncodingCaps(reqBitrateKbps, reqMaxFps, scaleDownBy)
        AgentLiveState.updateStreamMetrics(
            qualityTier = tier,
            width = newW,
            height = newH,
            fps = reqMaxFps
        )
    }

    private fun applySenderEncodingCaps(maxBitrateKbps: Int, maxFps: Int, scaleDownBy: Double) {
        val sender = videoSender ?: return
        runCatching {
            val params = sender.parameters
            if (params.encodings.isNotEmpty()) {
                params.encodings.forEach { enc ->
                    enc.maxBitrateBps = maxBitrateKbps * 1000
                    enc.maxFramerate = maxFps
                    enc.scaleResolutionDownBy = scaleDownBy
                }
                sender.parameters = params
            }
        }
    }

    fun handleControlCommand(msg: JSONObject, replyViaDataChannel: Boolean = false) {
        val snap = AgentLiveState.snapshot.value
        val seq = msg.optLong("seq", -1L)
        val command = msg.optString("command").uppercase()
        val nonce = msg.optString("nonce")
        val timestamp = msg.optLong("timestamp", 0L)
        val providedToken = msg.optString("controlToken")
        val msgSessionId = msg.optString("sessionId", sessionId)

        fun sendAck(success: Boolean, message: String) {
            val ack = JSONObject()
                .put("type", "live:control_ack")
                .put("sessionId", sessionId)
                .put("seq", seq)
                .put("command", command)
                .put("success", success)
                .put("message", message)
            if (replyViaDataChannel && controlChannel?.state() == DataChannel.State.OPEN) {
                runCatching {
                    val buf = DataChannel.Buffer(ByteBuffer.wrap(ack.toString().toByteArray(Charsets.UTF_8)), false)
                    controlChannel?.send(buf)
                }
            }
            onSignalSend(ack)
        }

        if (disposed.get() || msgSessionId != sessionId || snap.activeSessionId != sessionId) {
            sendAck(false, "Sesi Live Screen tidak cocok atau sudah berakhir")
            return
        }
        if (!snap.screenApproved || !snap.controlApproved || snap.controlToken.isNullOrBlank()) {
            sendAck(false, "Pemilik perangkat tidak mengizinkan kendali jarak jauh")
            return
        }

        val adjustedNow = System.currentTimeMillis() + snap.serverClockOffsetMs
        if (snap.expiresAt > 0L && adjustedNow > snap.expiresAt) {
            sendAck(false, "Sesi kendali sudah kedaluwarsa")
            onSessionStopped("Batas waktu sesi Live Screen berakhir")
            return
        }
        if (!constantTimeEquals(snap.controlToken, providedToken)) {
            sendAck(false, "Token kendali sesi tidak valid")
            return
        }

        if (timestamp <= 0L || abs(adjustedNow - timestamp) > 120_000L) {
            sendAck(false, "Timestamp perintah kedaluwarsa")
            return
        }

        val localNow = System.currentTimeMillis()
        synchronized(controlLock) {
            if (seq <= lastControlSeq) {
                sendAck(false, "Perintah duplikat/replay diblokir")
                return
            }
            if (nonce.length < 6 || seenNonces.contains(nonce)) {
                sendAck(false, "Nonce perintah tidak valid atau terulang")
                return
            }
            if (localNow - cmdWindowStartMs > 1000L) {
                cmdWindowStartMs = localNow
                cmdWindowCount = 0
            }
            cmdWindowCount++
            if (cmdWindowCount > 40) {
                sendAck(false, "Batas laju perintah kendali terlampaui")
                return
            }
            lastControlSeq = seq
            seenNonces.add(nonce)
            if (seenNonces.size > 400) {
                val it = seenNonces.iterator()
                if (it.hasNext()) {
                    it.next()
                    it.remove()
                }
            }
        }

        val accessibility = NexusAccessibilityService.instance
        if (accessibility == null) {
            sendAck(false, "Layanan Aksesibilitas NEXUS belum aktif di perangkat target")
            return
        }

        val (ok, reason) = accessibility.executeRemoteControlCommand(msg)
        sendAck(ok, reason)
    }

    private fun emitLanCandidatesSnapshot() {
        val port = lanProbePort
        if (port <= 0 || disposed.get()) return
        val ips = collectPrivateIpv4Addresses()
        if (ips.isEmpty()) return
        val candidatesJson = JSONArray()
        ips.forEach { ip ->
            candidatesJson.put(JSONObject().put("ip", ip).put("port", port))
        }
        onSignalSend(
            JSONObject()
                .put("type", "live:lan_candidates")
                .put("sessionId", sessionId)
                .put("candidates", candidatesJson)
        )
    }

    private fun startLanProbeServer() {
        lanProbeJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val server = ServerSocket(0)
                lanProbeSocket = server
                val port = server.localPort
                lanProbePort = port
                emitLanCandidatesSnapshot()

                while (isActive && !disposed.get() && !server.isClosed) {
                    val client = runCatching { server.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        client.use { sock ->
                            sock.soTimeout = 1000
                            val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine().orEmpty()
                            if (line == "NEXUS-LAN-PROBE:$sessionId") {
                                sock.getOutputStream().write("NEXUS-LAN-OK:$sessionId\n".toByteArray(Charsets.UTF_8))
                                sock.getOutputStream().flush()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun startStatsLoop() {
        statsJob = scope.launch {
            while (isActive && !disposed.get()) {
                delay(2_000)
                val pc = peerConnection ?: continue
                pc.getStats { report ->
                    if (disposed.get()) return@getStats
                    var selectedPairId: String? = null
                    val candidateTypes = HashMap<String, String>()
                    var rttMs = 0
                    var localCandId: String? = null
                    var remoteCandId: String? = null
                    var bytesSent = prevBytesSent
                    var framesEncoded = prevFramesEncoded
                    var frameWidth = captureWidth
                    var frameHeight = captureHeight

                    for (stats in report.statsMap.values) {
                        when (stats.type) {
                            "transport" -> {
                                val pair = stats.members["selectedCandidatePairId"] as? String
                                if (!pair.isNullOrBlank()) selectedPairId = pair
                            }
                            "local-candidate", "remote-candidate" -> {
                                val candType = stats.members["candidateType"] as? String
                                if (!candType.isNullOrBlank()) candidateTypes[stats.id] = candType
                            }
                            "candidate-pair" -> {
                                val nominated = stats.members["nominated"] as? Boolean ?: false
                                val state = stats.members["state"] as? String
                                if (stats.id == selectedPairId || (nominated && state == "succeeded")) {
                                    selectedPairId = stats.id
                                    localCandId = stats.members["localCandidateId"] as? String
                                    remoteCandId = stats.members["remoteCandidateId"] as? String
                                    val rttSec = (stats.members["currentRoundTripTime"] as? Number)?.toDouble() ?: 0.0
                                    if (rttSec > 0.0) rttMs = (rttSec * 1000.0).roundToInt()
                                }
                            }
                            "outbound-rtp" -> {
                                val kind = (stats.members["kind"] as? String) ?: (stats.members["mediaType"] as? String)
                                if (kind == "video") {
                                    bytesSent = (stats.members["bytesSent"] as? Number)?.toLong() ?: bytesSent
                                    framesEncoded = (stats.members["framesEncoded"] as? Number)?.toLong() ?: framesEncoded
                                    val w = (stats.members["frameWidth"] as? Number)?.toInt() ?: 0
                                    val h = (stats.members["frameHeight"] as? Number)?.toInt() ?: 0
                                    if (w > 0 && h > 0) {
                                        frameWidth = w
                                        frameHeight = h
                                    }
                                }
                            }
                        }
                    }

                    val now = System.currentTimeMillis()
                    var bitrateKbps = 0
                    var fps = 0
                    if (prevStatsTimestampMs > 0L && now > prevStatsTimestampMs) {
                        val dtSec = (now - prevStatsTimestampMs) / 1000.0
                        bitrateKbps = (((bytesSent - prevBytesSent).coerceAtLeast(0L) * 8.0) / 1000.0 / dtSec).roundToInt()
                        fps = ((framesEncoded - prevFramesEncoded).coerceAtLeast(0L) / dtSec).roundToInt()
                    }
                    prevBytesSent = bytesSent
                    prevFramesEncoded = framesEncoded
                    prevStatsTimestampMs = now

                    val localType = localCandId?.let { candidateTypes[it] } ?: ""
                    val remoteType = remoteCandId?.let { candidateTypes[it] } ?: ""
                    val connectionMode = when {
                        localType == "relay" || remoteType == "relay" -> "turn-relay"
                        localType == "host" && remoteType == "host" -> "direct-lan"
                        localType.isNotBlank() || remoteType.isNotBlank() -> "direct-p2p"
                        relayFallbackActive.get() -> "ws-relay"
                        else -> AgentLiveState.snapshot.value.connectionMode
                    }

                    val currentStatus = AgentLiveState.snapshot.value.status
                    AgentLiveState.updateStreamMetrics(
                        connectionMode = connectionMode.uppercase().replace('-', '_'),
                        width = frameWidth,
                        height = frameHeight,
                        fps = fps,
                        bitrateKbps = bitrateKbps,
                        rttMs = rttMs
                    )

                    emitStreamState(
                        status = currentStatus,
                        connectionMode = connectionMode,
                        width = frameWidth,
                        height = frameHeight,
                        fps = fps,
                        bitrateKbps = bitrateKbps,
                        rttMs = rttMs
                    )
                }
            }
        }
    }

    private fun emitStreamState(
        status: String,
        connectionMode: String = AgentLiveState.snapshot.value.connectionMode.lowercase().replace('_', '-'),
        width: Int = captureWidth,
        height: Int = captureHeight,
        fps: Int = currentTargetFps,
        bitrateKbps: Int = AgentLiveState.snapshot.value.bitrateKbps,
        rttMs: Int = AgentLiveState.snapshot.value.rttMs
    ) {
        if (disposed.get()) return
        onSignalSend(
            JSONObject()
                .put("type", "live:stream_state")
                .put("sessionId", sessionId)
                .put("status", status)
                .put("connectionMode", connectionMode)
                .put(
                    "stats",
                    JSONObject()
                        .put("qualityTier", currentQualityTier)
                        .put("width", width)
                        .put("height", height)
                        .put("fps", fps)
                        .put("bitrateKbps", bitrateKbps)
                        .put("rttMs", rttMs)
                )
        )
    }

    private fun computeCaptureDimensions(maxLongSide: Int): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val rawW: Int
        val rawH: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            rawW = bounds.width().coerceAtLeast(360)
            rawH = bounds.height().coerceAtLeast(360)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            rawW = dm.widthPixels.coerceAtLeast(360)
            rawH = dm.heightPixels.coerceAtLeast(360)
        }

        val longSide = max(rawW, rawH)
        val scale = if (longSide > maxLongSide) maxLongSide.toDouble() / longSide.toDouble() else 1.0
        val w = (((rawW * scale).roundToInt() / 16) * 16).coerceAtLeast(352)
        val h = (((rawH * scale).roundToInt() / 16) * 16).coerceAtLeast(352)
        return w to h
    }

    private fun collectPrivateIpv4Addresses(): List<String> {
        val out = mutableListOf<String>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address && addr.isSiteLocalAddress) {
                        addr.hostAddress?.let { out.add(it) }
                    }
                }
            }
        }
        return out.distinct().take(4)
    }

    private fun parseIceServers(rawJson: String): List<PeerConnection.IceServer> {
        val list = mutableListOf<PeerConnection.IceServer>()
        runCatching {
            val arr = JSONArray(rawJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val urlsField = obj.opt("urls")
                val urlList = mutableListOf<String>()
                when (urlsField) {
                    is JSONArray -> {
                        for (j in 0 until urlsField.length()) {
                            val u = urlsField.optString(j)
                            if (u.isNotBlank()) urlList.add(u)
                        }
                    }
                    is String -> if (urlsField.isNotBlank()) urlList.add(urlsField)
                }
                if (urlList.isEmpty()) continue
                val builder = PeerConnection.IceServer.builder(urlList)
                val user = obj.optString("username")
                val cred = obj.optString("credential")
                if (user.isNotBlank()) builder.setUsername(user)
                if (cred.isNotBlank()) builder.setPassword(cred)
                list.add(builder.createIceServer())
            }
        }
        if (list.isEmpty()) {
            list.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
            list.add(PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer())
            list.add(PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer())
        }
        return list
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    fun dispose(preserveProjectionForHandoff: Boolean = keepProjectionStandby) {
        if (!disposed.compareAndSet(false, true)) return
        relayFallbackTimerJob?.cancel()
        iceRecoveryJob?.cancel()
        statsJob?.cancel()
        lanProbeJob?.cancel()
        runCatching { lanProbeSocket?.close() }
        runCatching { videoTrack?.removeSink(relayFrameSink) }
        runCatching { screenCapturer?.stopCapture() }
        runCatching { screenCapturer?.dispose() }
        LiveProjectionVault.releaseAfterSession(keepStandbyIfSupported = preserveProjectionForHandoff)
        runCatching { videoTrack?.dispose() }
        runCatching { videoSource?.dispose() }
        runCatching { surfaceTextureHelper?.dispose() }
        runCatching { controlChannel?.close() }
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        runCatching { factory?.dispose() }
        runCatching { eglBase?.release() }
        scope.cancel()
    }

    companion object {
        @Volatile
        private var factoryInitialized = false

        fun ensureFactoryInitialized(appContext: Context) {
            if (factoryInitialized) return
            synchronized(this) {
                if (factoryInitialized) return
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)
                factoryInitialized = true
            }
        }
    }
}
