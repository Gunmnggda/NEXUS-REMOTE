package com.nexusremote.controller.live

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Base64
import androidx.compose.ui.graphics.asImageBitmap
import com.nexusremote.controller.data.model.ConnectionPathMode
import com.nexusremote.controller.data.model.LiveSessionState
import com.nexusremote.controller.data.model.LiveSessionStatus
import com.nexusremote.controller.data.model.QualityTier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
import org.webrtc.RendererCommon
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class ControllerLiveEngine(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val onSignalSend: (JSONObject) -> Boolean
) {
    private val _state = MutableStateFlow(LiveSessionState())
    val state: StateFlow<LiveSessionState> = _state.asStateFlow()

    private val adaptiveEngine = AdaptiveQualityEngine()
    private val random = SecureRandom()
    private val controlSeq = AtomicLong(1L)
    private val relayDecodeInFlight = AtomicBoolean(false)

    @Volatile
    private var serverClockOffsetMs: Long = 0L

    private var eglBase: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var controlChannel: DataChannel? = null

    @Volatile
    private var remoteVideoTrack: VideoTrack? = null
    private val rendererLock = Any()
    private var activeRenderer: SurfaceViewRenderer? = null

    private var statsJob: Job? = null
    private var heartbeatJob: Job? = null
    private val pendingIce = Collections.synchronizedList(mutableListOf<IceCandidate>())
    @Volatile
    private var remoteSdpApplied = false
    @Volatile
    private var lastForcedTierSent: QualityTier? = null

    fun prepareRequestedSession(
        sessionId: String,
        deviceId: String,
        deviceName: String,
        requestedRemoteControl: Boolean,
        iceServersJson: String,
        serverTimeMs: Long = 0L
    ) {
        teardownPeerConnectionOnly()
        adaptiveEngine.reset()
        controlSeq.set(1L)
        lastForcedTierSent = null
        if (serverTimeMs > 0L) {
            serverClockOffsetMs = serverTimeMs - System.currentTimeMillis()
        }
        _state.value = LiveSessionState(
            sessionId = sessionId,
            deviceId = deviceId,
            deviceName = deviceName,
            status = LiveSessionStatus.WAITING_APPROVAL,
            requestedRemoteControl = requestedRemoteControl,
            iceServersJson = iceServersJson,
            statusDetail = "Menunggu pemilik $deviceName menyetujui Live Screen..."
        )
    }

    fun onServerSessionApproved(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        if (sid.isBlank()) return
        val resumed = msg.optBoolean("resumed", false)
        val currentSessionId = _state.value.sessionId
        if (sid != currentSessionId && !resumed) return

        val screenApproved = msg.optBoolean("screenApproved", false)
        val controlApproved = msg.optBoolean("controlApproved", false)
        val token = msg.optString("controlToken").takeIf { it.isNotBlank() }
        val expiresAt = msg.optLong("expiresAt", 0L)
        val serverTimeMs = msg.optLong("serverTimeMs", 0L)
        val updatedIce = msg.optJSONArray("iceServers")?.toString()
        if (serverTimeMs > 0L) {
            serverClockOffsetMs = serverTimeMs - System.currentTimeMillis()
        }

        if (sid != currentSessionId || resumed) {
            if (sid != currentSessionId) {
                teardownPeerConnectionOnly()
                adaptiveEngine.reset()
                lastForcedTierSent = null
            }
            controlSeq.set(1L)
        }

        _state.update {
            val sameSession = it.sessionId == sid
            val alreadyStreaming = sameSession && (it.webrtcVideoActive || it.relayFrame != null)
            val resolvedDeviceId = msg.optString("deviceId").takeIf { d -> d.isNotBlank() } ?: it.deviceId
            val resolvedDeviceName = msg.optString("deviceName").takeIf { n -> n.isNotBlank() }
                ?: if (sameSession) it.deviceName else "Perangkat Target"
            it.copy(
                sessionId = sid,
                deviceId = resolvedDeviceId,
                deviceName = resolvedDeviceName,
                requestedRemoteControl = if (sameSession) (it.requestedRemoteControl || controlApproved) else controlApproved,
                iceServersJson = updatedIce?.takeIf { j -> j.isNotBlank() } ?: it.iceServersJson,
                status = if (alreadyStreaming) LiveSessionStatus.STREAMING else LiveSessionStatus.CONNECTING,
                screenApproved = screenApproved,
                controlApproved = controlApproved,
                controlToken = token ?: if (sameSession) it.controlToken else null,
                expiresAt = expiresAt,
                webrtcVideoActive = if (sameSession) it.webrtcVideoActive else false,
                relayFrame = if (sameSession) it.relayFrame else null,
                statusDetail = if (alreadyStreaming) {
                    it.statusDetail
                } else if (resumed) {
                    "Menyambung kembali ke sesi Live Screen aktif..."
                } else if (controlApproved) {
                    "Disetujui (Live Screen + Kendali Sentuh). Menyiapkan stream layar..."
                } else {
                    "Disetujui (Hanya Lihat Layar). Menyiapkan stream layar..."
                }
            )
        }
        startHeartbeatLoop(sid)
    }

    fun onServerSessionRejected(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        if (sid.isNotBlank() && sid != _state.value.sessionId) return
        val reason = msg.optString("reason", "Permintaan Live Screen ditolak oleh pemilik perangkat")
        teardownPeerConnectionOnly()
        _state.update {
            it.copy(
                status = LiveSessionStatus.REJECTED,
                screenApproved = false,
                controlApproved = false,
                controlToken = null,
                webrtcVideoActive = false,
                relayFrame = null,
                statusDetail = reason
            )
        }
    }

    fun onServerControlRevoked(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        if (sid != _state.value.sessionId) return
        val reason = msg.optString("reason", "Kendali jarak jauh dicabut oleh pemilik perangkat")
        _state.update {
            it.copy(
                controlApproved = false,
                controlToken = null,
                lastControlFeedback = reason
            )
        }
    }

    fun onServerLanCandidates(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        if (sid.isBlank() || sid != _state.value.sessionId) return
        val arr = msg.optJSONArray("candidates") ?: return
        scope.launch {
            val probe = ConnectionManager.verifyLanCandidates(sid, arr)
            if (probe.verified && _state.value.sessionId == sid) {
                _state.update {
                    it.copy(
                        lanProbeVerified = true,
                        connectionMode = ConnectionPathMode.DIRECT_LAN
                    )
                }
            }
        }
    }

    fun onServerOffer(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        val offerSdp = msg.optString("sdp")
        if (sid.isBlank() || sid != _state.value.sessionId || offerSdp.isBlank()) return

        if (peerConnection != null && remoteSdpApplied) {
            teardownPeerConnectionOnly()
            startHeartbeatLoop(sid)
        }
        ensurePeerConnectionCreated(sid)
        val pc = peerConnection ?: return

        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        pc.setRemoteDescription(object : SdpObserver {
            override fun onCreateSuccess(p0: SessionDescription?) {}
            override fun onSetSuccess() {
                remoteSdpApplied = true
                synchronized(pendingIce) {
                    pendingIce.forEach { pc.addIceCandidate(it) }
                    pendingIce.clear()
                }
                val constraints = MediaConstraints()
                pc.createAnswer(object : SdpObserver {
                    override fun onCreateSuccess(answerSdp: SessionDescription?) {
                        if (answerSdp == null) return
                        pc.setLocalDescription(object : SdpObserver {
                            override fun onCreateSuccess(p0: SessionDescription?) {}
                            override fun onSetSuccess() {
                                onSignalSend(
                                    JSONObject()
                                        .put("type", "live:answer")
                                        .put("sessionId", sid)
                                        .put("sdp", answerSdp.description)
                                )
                            }
                            override fun onCreateFailure(err: String?) {}
                            override fun onSetFailure(err: String?) {}
                        }, answerSdp)
                    }
                    override fun onSetSuccess() {}
                    override fun onCreateFailure(err: String?) {
                        if (_state.value.relayFrame == null) {
                            _state.update { it.copy(statusDetail = "Memakai jalur Relay Server (${err ?: "Answer"})") }
                        }
                    }
                    override fun onSetFailure(err: String?) {}
                }, constraints)
            }
            override fun onCreateFailure(err: String?) {}
            override fun onSetFailure(err: String?) {
                if (_state.value.relayFrame == null) {
                    _state.update { it.copy(statusDetail = "Memakai jalur Relay Server (${err ?: "SDP"})") }
                }
            }
        }, remoteDesc)
    }

    fun onServerIceCandidate(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        val cand = msg.optString("candidate")
        if (sid != _state.value.sessionId || cand.isBlank()) return
        val ice = IceCandidate(msg.optString("sdpMid"), msg.optInt("sdpMLineIndex", 0), cand)
        val pc = peerConnection
        if (pc != null && remoteSdpApplied) {
            pc.addIceCandidate(ice)
        } else {
            pendingIce.add(ice)
        }
    }

    fun onServerStreamState(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        if (sid.isBlank() || sid != _state.value.sessionId) return
        val modeRaw = msg.optString("connectionMode")
        val statsObj = msg.optJSONObject("stats")
        _state.update { current ->
            val nextMode = when (modeRaw) {
                "direct-lan" -> ConnectionPathMode.DIRECT_LAN
                "direct-p2p" -> ConnectionPathMode.DIRECT_P2P
                "turn-relay" -> ConnectionPathMode.TURN_RELAY
                "ws-relay" -> if (current.webrtcVideoActive) current.connectionMode else ConnectionPathMode.RELAY_WS
                else -> current.connectionMode
            }
            val nextStats = if (!current.webrtcVideoActive && current.relayFrame == null && statsObj != null) {
                current.stats.copy(
                    width = statsObj.optInt("width", current.stats.width),
                    height = statsObj.optInt("height", current.stats.height),
                    fps = statsObj.optInt("fps", current.stats.fps),
                    bitrateKbps = statsObj.optInt("bitrateKbps", current.stats.bitrateKbps),
                    rttMs = statsObj.optInt("rttMs", current.stats.rttMs)
                )
            } else current.stats
            current.copy(connectionMode = nextMode, stats = nextStats)
        }
    }

    fun onServerRelayFrame(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        val current = _state.value
        if (sid.isBlank() || sid != current.sessionId || current.webrtcVideoActive) return
        val b64 = msg.optString("data")
        if (b64.isBlank()) return
        if (!relayDecodeInFlight.compareAndSet(false, true)) return

        val rotation = msg.optInt("rotation", 0)
        val fps = msg.optInt("fps", 5)
        val bitrateKbps = msg.optInt("bitrateKbps", 0)

        scope.launch(Dispatchers.Default) {
            try {
                val raw = Base64.decode(b64, Base64.DEFAULT)
                val decoded = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@launch
                val finalBmp = if (rotation != 0) {
                    val m = Matrix().apply { postRotate(rotation.toFloat()) }
                    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                    if (rotated !== decoded) decoded.recycle()
                    rotated
                } else {
                    decoded
                }
                val img = finalBmp.asImageBitmap()
                _state.update { st ->
                    if (st.sessionId != sid || st.webrtcVideoActive) return@update st
                    st.copy(
                        status = LiveSessionStatus.STREAMING,
                        relayFrame = img,
                        connectionMode = if (st.connectionMode == ConnectionPathMode.DETECTING || st.connectionMode == ConnectionPathMode.RELAY_WS) {
                            ConnectionPathMode.RELAY_WS
                        } else st.connectionMode,
                        statusDetail = "Streaming layar aktif via Relay Server",
                        stats = st.stats.copy(
                            width = img.width,
                            height = img.height,
                            fps = fps,
                            bitrateKbps = bitrateKbps,
                            connectionQuality = if (bitrateKbps > 0) "Baik (Relay)" else st.stats.connectionQuality
                        )
                    )
                }
            } catch (_: Throwable) {
                // Ignore malformed relay frame and keep session alive
            } finally {
                relayDecodeInFlight.set(false)
            }
        }
    }

    fun onServerControlAck(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        if (sid != _state.value.sessionId) return
        val message = msg.optString("message").takeIf { it.isNotBlank() } ?: return
        _state.update { it.copy(lastControlFeedback = message) }
    }

    fun onServerStopped(msg: JSONObject) {
        val sid = msg.optString("sessionId")
        if (sid.isNotBlank() && sid != _state.value.sessionId) return
        val reason = msg.optString("reason", "Sesi Live Screen dihentikan")
        teardownPeerConnectionOnly()
        _state.update {
            it.copy(
                status = LiveSessionStatus.STOPPED,
                isFullscreen = false,
                controlToken = null,
                controlApproved = false,
                webrtcVideoActive = false,
                relayFrame = null,
                statusDetail = reason
            )
        }
    }

    fun setQualityPreference(tier: QualityTier) {
        _state.update { it.copy(qualityPreference = tier) }
        val sid = _state.value.sessionId ?: return
        val target = if (tier == QualityTier.AUTO) _state.value.activeQualityTier else tier
        sendQualityHint(sid, target)
    }

    fun setInputMode(mode: com.nexusremote.controller.data.model.RemoteInputMode) {
        _state.update { it.copy(inputMode = mode) }
    }

    fun toggleFullscreen() {
        _state.update { it.copy(isFullscreen = !it.isFullscreen) }
    }

    fun exitFullscreen() {
        _state.update { it.copy(isFullscreen = false) }
    }

    fun setLocalStatusDetail(detail: String, isError: Boolean = false) {
        _state.update {
            it.copy(
                status = if (isError) LiveSessionStatus.ERROR else it.status,
                statusDetail = detail
            )
        }
    }

    fun sendControlCommand(
        command: String,
        x: Double? = null,
        y: Double? = null,
        x2: Double? = null,
        y2: Double? = null,
        direction: String? = null,
        durationMs: Long? = null,
        text: String? = null
    ): Boolean {
        val snap = _state.value
        val sid = snap.sessionId ?: return false
        val token = snap.controlToken
        if (!snap.screenApproved || !snap.controlApproved || token.isNullOrBlank()) {
            _state.update { it.copy(lastControlFeedback = "Kendali belum diizinkan oleh pemilik perangkat target") }
            return false
        }

        val nonceBytes = ByteArray(8).also { random.nextBytes(it) }
        val nonce = nonceBytes.joinToString("") { "%02x".format(it) }
        val syncedTimestamp = System.currentTimeMillis() + serverClockOffsetMs
        val payload = JSONObject()
            .put("type", "live:control")
            .put("sessionId", sid)
            .put("controlToken", token)
            .put("seq", controlSeq.getAndIncrement())
            .put("nonce", nonce)
            .put("timestamp", syncedTimestamp)
            .put("command", command)

        if (x != null) payload.put("x", x.coerceIn(0.0, 1.0))
        if (y != null) payload.put("y", y.coerceIn(0.0, 1.0))
        if (x2 != null) payload.put("x2", x2.coerceIn(0.0, 1.0))
        if (y2 != null) payload.put("y", y2.coerceIn(0.0, 1.0))
        if (!direction.isNullOrBlank()) payload.put("direction", direction)
        if (durationMs != null) payload.put("durationMs", durationMs)
        if (!text.isNullOrBlank()) payload.put("text", text.take(300))

        val dc = controlChannel
        if (dc != null && dc.state() == DataChannel.State.OPEN) {
            val sent = runCatching {
                val buf = DataChannel.Buffer(ByteBuffer.wrap(payload.toString().toByteArray(Charsets.UTF_8)), false)
                dc.send(buf)
            }.getOrDefault(false)
            if (sent) return true
        }
        return onSignalSend(payload)
    }

    fun stopLocally(reason: String = "Dihentikan oleh pengendali") {
        val sid = _state.value.sessionId
        if (!sid.isNullOrBlank()) {
            onSignalSend(
                JSONObject()
                    .put("type", "live:stop")
                    .put("sessionId", sid)
                    .put("reason", reason)
            )
        }
        teardownPeerConnectionOnly()
        _state.update {
            it.copy(
                status = LiveSessionStatus.STOPPED,
                isFullscreen = false,
                controlToken = null,
                controlApproved = false,
                webrtcVideoActive = false,
                relayFrame = null,
                statusDetail = reason
            )
        }
    }

    fun attachVideoRenderer(renderer: SurfaceViewRenderer) {
        ensureFactoryInitialized()
        synchronized(rendererLock) {
            val egl = eglBase ?: return
            if (renderer.tag != RENDERER_TAG) {
                runCatching {
                    renderer.init(egl.eglBaseContext, object : RendererCommon.RendererEvents {
                        override fun onFirstFrameRendered() {
                            val sid = _state.value.sessionId
                            _state.update {
                                it.copy(
                                    status = LiveSessionStatus.STREAMING,
                                    webrtcVideoActive = true,
                                    relayFrame = null,
                                    statusDetail = "Streaming layar aktif (WebRTC)"
                                )
                            }
                            if (!sid.isNullOrBlank()) {
                                onSignalSend(
                                    JSONObject()
                                        .put("type", "live:relay_mode")
                                        .put("sessionId", sid)
                                        .put("enabled", false)
                                )
                            }
                        }
                        override fun onFrameResolutionChanged(videoWidth: Int, videoHeight: Int, rotation: Int) {
                            val effW = if (rotation == 90 || rotation == 270) videoHeight else videoWidth
                            val effH = if (rotation == 90 || rotation == 270) videoWidth else videoHeight
                            _state.update { current ->
                                current.copy(
                                    stats = current.stats.copy(width = effW, height = effH)
                                )
                            }
                        }
                    })
                    renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                    renderer.setEnableHardwareScaler(true)
                    renderer.setZOrderMediaOverlay(false)
                    renderer.tag = RENDERER_TAG
                }
            }
            if (activeRenderer != null && activeRenderer !== renderer) {
                runCatching { remoteVideoTrack?.removeSink(activeRenderer) }
            }
            activeRenderer = renderer
            runCatching { remoteVideoTrack?.addSink(renderer) }
        }
    }

    fun detachVideoRenderer(renderer: SurfaceViewRenderer) {
        synchronized(rendererLock) {
            runCatching { remoteVideoTrack?.removeSink(renderer) }
            if (activeRenderer === renderer) {
                activeRenderer = null
            }
            if (renderer.tag == RENDERER_TAG) {
                runCatching { renderer.release() }
                renderer.tag = null
            }
        }
    }

    private fun ensureFactoryInitialized() {
        if (factory != null && eglBase != null) return
        synchronized(this) {
            if (!sdkInitialized) {
                val options = PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(options)
                sdkInitialized = true
            }
            if (eglBase == null) eglBase = EglBase.create()
            val egl = eglBase!!
            if (factory == null) {
                factory = PeerConnectionFactory.builder()
                    .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, false))
                    .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
                    .createPeerConnectionFactory()
            }
        }
    }

    private fun ensurePeerConnectionCreated(sessionId: String) {
        if (peerConnection != null) return
        ensureFactoryInitialized()
        val pcFactory = factory ?: return
        val iceServers = parseIceServers(_state.value.iceServersJson)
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
                        _state.update {
                            val nextStatus = if (it.webrtcVideoActive || it.relayFrame != null) LiveSessionStatus.STREAMING else LiveSessionStatus.CONNECTED
                            it.copy(status = nextStatus, statusDetail = "Jalur WebRTC terhubung")
                        }
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        _state.update {
                            it.copy(
                                webrtcVideoActive = false,
                                status = if (it.relayFrame != null) LiveSessionStatus.STREAMING else LiveSessionStatus.RECONNECTING,
                                statusDetail = if (it.relayFrame != null) "Memakai Relay Server selagi memulihkan WebRTC..." else "Koneksi goyang — mencoba pulihkan jalur WebRTC..."
                            )
                        }
                        onSignalSend(JSONObject().put("type", "live:relay_mode").put("sessionId", sessionId).put("enabled", true))
                        runCatching { peerConnection?.restartIce() }
                    }
                    PeerConnection.IceConnectionState.FAILED -> {
                        _state.update {
                            it.copy(
                                webrtcVideoActive = false,
                                connectionMode = ConnectionPathMode.RELAY_WS,
                                status = if (it.relayFrame != null) LiveSessionStatus.STREAMING else LiveSessionStatus.CONNECTING,
                                statusDetail = "WebRTC P2P terhalang jaringan — memakai Relay Server"
                            )
                        }
                        onSignalSend(JSONObject().put("type", "live:relay_mode").put("sessionId", sessionId).put("enabled", true))
                    }
                    else -> Unit
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null || _state.value.sessionId != sessionId) return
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
            override fun onAddStream(stream: MediaStream?) {
                val track = stream?.videoTracks?.firstOrNull() ?: return
                bindIncomingVideoTrack(track)
            }
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {
                if (dc != null) attachDataChannel(dc)
            }
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track() as? VideoTrack ?: return
                bindIncomingVideoTrack(track)
            }
            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track() as? VideoTrack ?: return
                bindIncomingVideoTrack(track)
            }
        })

        if (pc == null) {
            _state.update { it.copy(statusDetail = "PeerConnection tidak tersedia; memakai Relay Server") }
            return
        }
        peerConnection = pc
        startStatsPolling(sessionId)
    }

    private fun bindIncomingVideoTrack(track: VideoTrack) {
        track.setEnabled(true)
        synchronized(rendererLock) {
            if (remoteVideoTrack !== track) {
                activeRenderer?.let { r -> runCatching { remoteVideoTrack?.removeSink(r) } }
                remoteVideoTrack = track
                activeRenderer?.let { r -> runCatching { track.addSink(r) } }
            }
        }
    }

    private fun attachDataChannel(dc: DataChannel) {
        controlChannel = dc
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {}
            override fun onMessage(buffer: DataChannel.Buffer) {
                val bytes = ByteArray(buffer.data.remaining())
                buffer.data.get(bytes)
                val raw = String(bytes, Charsets.UTF_8)
                runCatching { JSONObject(raw) }.onSuccess { msg ->
                    if (msg.optString("type") == "live:control_ack") {
                        onServerControlAck(msg)
                    }
                }
            }
        })
    }

    private fun startStatsPolling(sessionId: String) {
        statsJob?.cancel()
        statsJob = scope.launch(Dispatchers.Default) {
            while (isActive && _state.value.sessionId == sessionId) {
                delay(2_000)
                if (!_state.value.webrtcVideoActive && _state.value.relayFrame != null) {
                    continue
                }
                val pc = peerConnection ?: continue
                pc.getStats { report ->
                    val current = _state.value
                    if (current.sessionId != sessionId) return@getStats
                    if (!current.webrtcVideoActive && current.relayFrame != null) return@getStats
                    val eval = adaptiveEngine.evaluate(
                        report = report,
                        preference = current.qualityPreference,
                        lanProbeVerified = current.lanProbeVerified,
                        fallbackConnectionMode = current.connectionMode
                    )
                    _state.update {
                        it.copy(
                            stats = eval.stats.copy(
                                width = if (eval.stats.width > 0) eval.stats.width else it.stats.width,
                                height = if (eval.stats.height > 0) eval.stats.height else it.stats.height
                            ),
                            activeQualityTier = eval.selectedTier,
                            connectionMode = eval.connectionMode
                        )
                    }
                    if (eval.tierChanged || lastForcedTierSent != eval.selectedTier) {
                        lastForcedTierSent = eval.selectedTier
                        sendQualityHint(sessionId, eval.selectedTier)
                    }
                }
            }
        }
    }

    private fun sendQualityHint(sessionId: String, tier: QualityTier) {
        onSignalSend(
            JSONObject()
                .put("type", "live:quality_hint")
                .put("sessionId", sessionId)
                .put("tier", tier.name)
                .put("maxFps", tier.maxFps)
                .put("maxBitrateKbps", tier.maxBitrateKbps)
                .put("scaleDownBy", tier.scaleDownBy)
        )
    }

    private fun startHeartbeatLoop(sessionId: String) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && _state.value.sessionId == sessionId) {
                delay(15_000)
                if (_state.value.sessionId == sessionId) {
                    onSignalSend(JSONObject().put("type", "live:heartbeat").put("sessionId", sessionId))
                }
            }
        }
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

    private fun teardownPeerConnectionOnly() {
        statsJob?.cancel()
        statsJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        remoteSdpApplied = false
        pendingIce.clear()
        synchronized(rendererLock) {
            activeRenderer?.let { r -> runCatching { remoteVideoTrack?.removeSink(r) } }
            remoteVideoTrack = null
        }
        runCatching { controlChannel?.close() }
        controlChannel = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
    }

    fun releaseAll() {
        teardownPeerConnectionOnly()
        synchronized(rendererLock) {
            activeRenderer?.let { detachVideoRenderer(it) }
        }
        runCatching { factory?.dispose() }
        factory = null
        runCatching { eglBase?.release() }
        eglBase = null
    }

    companion object {
        private const val RENDERER_TAG = "nexus_surface_init"

        @Volatile
        private var sdkInitialized = false
    }
}
