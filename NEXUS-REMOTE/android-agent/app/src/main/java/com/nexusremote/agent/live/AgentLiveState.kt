package com.nexusremote.agent.live

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object AgentLiveState {
    data class PendingPrompt(
        val sessionId: String,
        val requesterName: String,
        val requestedRemoteControl: Boolean,
        val expiresAt: Long,
        val iceServersJson: String,
        val serverClockOffsetMs: Long = 0L
    )

    data class Snapshot(
        val pendingPrompt: PendingPrompt? = null,
        val activeSessionId: String? = null,
        val status: String = "IDLE",
        val requesterName: String? = null,
        val screenApproved: Boolean = false,
        val controlApproved: Boolean = false,
        val controlToken: String? = null,
        val iceServersJson: String = "[]",
        val connectionMode: String = "DETECTING",
        val qualityTier: String = "HIGH",
        val width: Int = 0,
        val height: Int = 0,
        val fps: Int = 0,
        val bitrateKbps: Int = 0,
        val rttMs: Int = 0,
        val expiresAt: Long = 0L,
        val serverClockOffsetMs: Long = 0L,
        val lastMessage: String? = null
    )

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot.asStateFlow()

    fun setPendingPrompt(prompt: PendingPrompt) {
        _snapshot.update { current ->
            current.copy(
                pendingPrompt = prompt,
                iceServersJson = prompt.iceServersJson,
                serverClockOffsetMs = prompt.serverClockOffsetMs,
                lastMessage = "Permintaan Live Screen dari ${prompt.requesterName}"
            )
        }
    }

    fun clearPendingPrompt(sessionId: String? = null) {
        _snapshot.update { current ->
            if (sessionId != null && current.pendingPrompt?.sessionId != sessionId) current
            else current.copy(pendingPrompt = null)
        }
    }

    fun markApproved(
        sessionId: String,
        requesterName: String?,
        screenApproved: Boolean,
        controlApproved: Boolean,
        controlToken: String?,
        expiresAt: Long,
        iceServersJson: String,
        serverClockOffsetMs: Long? = null
    ) {
        _snapshot.update {
            val alreadyStreamingSameSession = it.activeSessionId == sessionId && it.status == "STREAMING"
            it.copy(
                pendingPrompt = null,
                activeSessionId = sessionId,
                status = if (alreadyStreamingSameSession) "STREAMING" else "CONNECTING",
                requesterName = requesterName ?: it.requesterName,
                screenApproved = screenApproved,
                controlApproved = controlApproved,
                controlToken = controlToken ?: it.controlToken,
                expiresAt = expiresAt,
                iceServersJson = iceServersJson.ifBlank { it.iceServersJson },
                serverClockOffsetMs = serverClockOffsetMs ?: it.serverClockOffsetMs,
                lastMessage = if (alreadyStreamingSameSession) {
                    it.lastMessage ?: "Live Screen aktif"
                } else if (controlApproved) {
                    "Live Screen & Remote Control diizinkan"
                } else {
                    "Live Screen hanya-lihat diizinkan"
                }
            )
        }
    }

    fun updateStreamMetrics(
        status: String? = null,
        connectionMode: String? = null,
        qualityTier: String? = null,
        width: Int? = null,
        height: Int? = null,
        fps: Int? = null,
        bitrateKbps: Int? = null,
        rttMs: Int? = null,
        lastMessage: String? = null
    ) {
        _snapshot.update { current ->
            current.copy(
                status = status ?: current.status,
                connectionMode = connectionMode ?: current.connectionMode,
                qualityTier = qualityTier ?: current.qualityTier,
                width = width ?: current.width,
                height = height ?: current.height,
                fps = fps ?: current.fps,
                bitrateKbps = bitrateKbps ?: current.bitrateKbps,
                rttMs = rttMs ?: current.rttMs,
                lastMessage = lastMessage ?: current.lastMessage
            )
        }
    }

    fun revokeControl(reason: String) {
        _snapshot.update {
            it.copy(
                controlApproved = false,
                controlToken = null,
                lastMessage = reason
            )
        }
    }

    fun reset(message: String? = null) {
        _snapshot.value = Snapshot(lastMessage = message)
    }
}
