package com.nexusremote.controller.live

import com.nexusremote.controller.data.model.ConnectionPathMode
import com.nexusremote.controller.data.model.LiveStreamStats
import com.nexusremote.controller.data.model.QualityTier
import org.webrtc.RTCStatsReport
import kotlin.math.roundToInt

data class AdaptiveEvaluationResult(
    val stats: LiveStreamStats,
    val selectedTier: QualityTier,
    val tierChanged: Boolean,
    val connectionMode: ConnectionPathMode
)

class AdaptiveQualityEngine {
    private var prevBytesReceived = 0L
    private var prevPacketsReceived = 0L
    private var prevPacketsLost = 0L
    private var prevFramesDecoded = 0L
    private var prevTimestampMs = 0L

    private var currentAutoTier: QualityTier = QualityTier.HIGH
    private var lastTierSwitchAtMs: Long = 0L
    private var degradeStreak = 0
    private var severeDegradeStreak = 0
    private var healthyStreak = 0

    fun reset() {
        prevBytesReceived = 0L
        prevPacketsReceived = 0L
        prevPacketsLost = 0L
        prevFramesDecoded = 0L
        prevTimestampMs = 0L
        currentAutoTier = QualityTier.HIGH
        lastTierSwitchAtMs = 0L
        degradeStreak = 0
        severeDegradeStreak = 0
        healthyStreak = 0
    }

    fun evaluate(
        report: RTCStatsReport,
        preference: QualityTier,
        lanProbeVerified: Boolean,
        fallbackConnectionMode: ConnectionPathMode
    ): AdaptiveEvaluationResult {
        var selectedPairId: String? = null
        var localCandidateId: String? = null
        var remoteCandidateId: String? = null
        val candidateTypes = HashMap<String, String>()
        var rttMs = 0

        var bytesReceived = prevBytesReceived
        var packetsReceived = prevPacketsReceived
        var packetsLost = prevPacketsLost
        var framesDecoded = prevFramesDecoded
        var framesDropped = 0L
        var jitterMs = 0.0
        var width = 0
        var height = 0
        var reportedFps = 0

        for (stat in report.statsMap.values) {
            when (stat.type) {
                "transport" -> {
                    val pair = stat.members["selectedCandidatePairId"] as? String
                    if (!pair.isNullOrBlank()) selectedPairId = pair
                }
                "local-candidate", "remote-candidate" -> {
                    val t = stat.members["candidateType"] as? String
                    if (!t.isNullOrBlank()) candidateTypes[stat.id] = t
                }
                "candidate-pair" -> {
                    val nominated = stat.members["nominated"] as? Boolean ?: false
                    val state = stat.members["state"] as? String
                    if (stat.id == selectedPairId || (nominated && state == "succeeded")) {
                        selectedPairId = stat.id
                        localCandidateId = stat.members["localCandidateId"] as? String
                        remoteCandidateId = stat.members["remoteCandidateId"] as? String
                        val rttSec = (stat.members["currentRoundTripTime"] as? Number)?.toDouble() ?: 0.0
                        if (rttSec > 0.0) rttMs = (rttSec * 1000.0).roundToInt()
                    }
                }
                "inbound-rtp" -> {
                    val kind = (stat.members["kind"] as? String) ?: (stat.members["mediaType"] as? String)
                    if (kind == "video") {
                        bytesReceived = (stat.members["bytesReceived"] as? Number)?.toLong() ?: bytesReceived
                        packetsReceived = (stat.members["packetsReceived"] as? Number)?.toLong() ?: packetsReceived
                        packetsLost = (stat.members["packetsLost"] as? Number)?.toLong() ?: packetsLost
                        framesDecoded = (stat.members["framesDecoded"] as? Number)?.toLong() ?: framesDecoded
                        framesDropped = (stat.members["framesDropped"] as? Number)?.toLong() ?: framesDropped
                        val w = (stat.members["frameWidth"] as? Number)?.toInt() ?: 0
                        val h = (stat.members["frameHeight"] as? Number)?.toInt() ?: 0
                        if (w > 0 && h > 0) {
                            width = w
                            height = h
                        }
                        reportedFps = (stat.members["framesPerSecond"] as? Number)?.toInt() ?: 0
                        val jSec = (stat.members["jitter"] as? Number)?.toDouble() ?: 0.0
                        jitterMs = ((jSec * 1000.0) * 10.0).roundToInt() / 10.0
                    }
                }
            }
        }

        val now = System.currentTimeMillis()
        var bitrateKbps = 0
        var fps = reportedFps
        var lossPct = 0.0

        if (prevTimestampMs > 0L && now > prevTimestampMs) {
            val dtSec = ((now - prevTimestampMs) / 1000.0).coerceAtLeast(0.2)
            val dBytes = (bytesReceived - prevBytesReceived).coerceAtLeast(0L)
            bitrateKbps = ((dBytes * 8.0) / 1000.0 / dtSec).roundToInt()
            if (fps <= 0) {
                val dFrames = (framesDecoded - prevFramesDecoded).coerceAtLeast(0L)
                fps = (dFrames / dtSec).roundToInt()
            }
            val dRecv = (packetsReceived - prevPacketsReceived).coerceAtLeast(0L)
            val dLost = (packetsLost - prevPacketsLost).coerceAtLeast(0L)
            val totalPkts = dRecv + dLost
            if (totalPkts > 0L) {
                lossPct = (((dLost * 100.0) / totalPkts) * 10.0).roundToInt() / 10.0
            }
        }

        prevBytesReceived = bytesReceived
        prevPacketsReceived = packetsReceived
        prevPacketsLost = packetsLost
        prevFramesDecoded = framesDecoded
        prevTimestampMs = now

        val localType = localCandidateId?.let { candidateTypes[it] }
        val remoteType = remoteCandidateId?.let { candidateTypes[it] }
        val detectedPath = ConnectionManager.classifyCandidatePair(localType, remoteType, lanProbeVerified)
        val effectivePath = if (detectedPath != ConnectionPathMode.DETECTING) detectedPath else fallbackConnectionMode

        val prevTier = currentAutoTier
        val nextTier = if (preference != QualityTier.AUTO) {
            currentAutoTier = preference
            preference
        } else {
            evaluateAutoTierWithHysteresis(now, rttMs, lossPct, jitterMs)
        }

        val qualityLabel = when {
            lossPct >= 5.0 || rttMs >= 420 || jitterMs >= 45.0 -> "Lemah"
            lossPct >= 2.0 || rttMs >= 200 || jitterMs >= 25.0 -> "Sedang"
            rttMs in 1..90 && lossPct < 0.8 -> "Sangat Baik"
            else -> "Baik"
        }

        val stats = LiveStreamStats(
            qualityTier = nextTier.name,
            width = width,
            height = height,
            fps = fps,
            bitrateKbps = bitrateKbps,
            rttMs = rttMs,
            jitterMs = jitterMs,
            packetLossPct = lossPct,
            framesDropped = framesDropped,
            connectionQuality = qualityLabel
        )

        return AdaptiveEvaluationResult(
            stats = stats,
            selectedTier = nextTier,
            tierChanged = nextTier != prevTier,
            connectionMode = effectivePath
        )
    }

    private fun evaluateAutoTierWithHysteresis(
        now: Long,
        rttMs: Int,
        lossPct: Double,
        jitterMs: Double
    ): QualityTier {
        val severeBad = lossPct >= 5.0 || rttMs >= 420 || jitterMs >= 45.0
        val moderateBad = lossPct >= 2.0 || rttMs >= 200 || jitterMs >= 25.0
        val healthy = lossPct < 0.8 && rttMs < 130 && jitterMs < 14.0

        if (severeBad) severeDegradeStreak++ else severeDegradeStreak = 0
        if (moderateBad) degradeStreak++ else degradeStreak = 0
        if (healthy) healthyStreak++ else healthyStreak = 0

        val cooldownElapsed = now - lastTierSwitchAtMs >= MIN_SWITCH_COOLDOWN_MS

        if (severeDegradeStreak >= 2 && currentAutoTier != QualityTier.LOW && cooldownElapsed) {
            currentAutoTier = QualityTier.LOW
            lastTierSwitchAtMs = now
            healthyStreak = 0
            return currentAutoTier
        }

        if (degradeStreak >= 2 && currentAutoTier == QualityTier.HIGH && cooldownElapsed) {
            currentAutoTier = QualityTier.BALANCED
            lastTierSwitchAtMs = now
            healthyStreak = 0
            return currentAutoTier
        }

        if (healthyStreak >= 3 && cooldownElapsed) {
            when (currentAutoTier) {
                QualityTier.LOW -> {
                    currentAutoTier = QualityTier.BALANCED
                    lastTierSwitchAtMs = now
                    healthyStreak = 0
                }
                QualityTier.BALANCED -> {
                    currentAutoTier = QualityTier.HIGH
                    lastTierSwitchAtMs = now
                    healthyStreak = 0
                }
                QualityTier.HIGH, QualityTier.AUTO -> Unit
            }
        }
        return currentAutoTier
    }

    companion object {
        private const val MIN_SWITCH_COOLDOWN_MS = 10_000L
    }
}
