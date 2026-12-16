package com.example.network

import com.example.model.QualityCategoryScore
import com.example.model.QualityEvaluation
import com.example.model.QualityTier
import com.example.model.SpeedSample
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object QualityEvaluator {

    fun computeBufferbloatGrade(idlePingMs: Double, loadedLatencyMs: Double): String {
        if (idlePingMs <= 0.0 || loadedLatencyMs <= 0.0) return "--"
        val delta = (loadedLatencyMs - idlePingMs).coerceAtLeast(0.0)
        return when {
            delta <= 5.0 -> "A+"
            delta <= 20.0 -> "A"
            delta <= 60.0 -> "B"
            delta <= 140.0 -> "C"
            delta <= 280.0 -> "D"
            else -> "F"
        }
    }

    fun computeStabilityPercent(samples: List<SpeedSample>): Int {
        val valid = samples.drop(2).map { it.speedMbps }.filter { it > 0.0 }
        if (valid.size < 3) return if (samples.isNotEmpty()) 92 else 0
        val mean = valid.average().coerceAtLeast(0.01)
        val variance = valid.map { (it - mean).pow(2) }.average()
        val cv = sqrt(variance) / mean
        return (100.0 - (cv * 85.0)).roundToInt().coerceIn(25, 99)
    }

    fun evaluate(
        downloadMbps: Double,
        uploadMbps: Double,
        pingMs: Double,
        jitterMs: Double,
        packetLossPercent: Double,
        loadedLatencyMs: Double
    ): QualityEvaluation {
        val gamingScore = computeGamingScore(pingMs, jitterMs, packetLossPercent, loadedLatencyMs, downloadMbps, uploadMbps)
        val streamingScore = computeStreamingScore(downloadMbps, jitterMs, packetLossPercent)
        val videoCallsScore = computeVideoCallsScore(downloadMbps, uploadMbps, pingMs, jitterMs, packetLossPercent)
        val browsingScore = computeBrowsingScore(downloadMbps, pingMs, packetLossPercent)

        val overall = ((gamingScore.scorePercent + streamingScore.scorePercent +
            videoCallsScore.scorePercent + browsingScore.scorePercent) / 4.0).roundToInt()

        val bloatGrade = computeBufferbloatGrade(pingMs, loadedLatencyMs)
        val max4k = (downloadMbps / 25.0).toInt().coerceAtLeast(if (downloadMbps >= 18.0) 1 else 0)
        val oneGbEtaSec = if (downloadMbps > 0.2) ((1000.0 * 8.0) / downloadMbps).roundToInt() else 0

        return QualityEvaluation(
            overallScore = overall,
            overallTier = tierForScore(overall),
            gaming = gamingScore,
            streaming = streamingScore,
            videoCalls = videoCallsScore,
            browsing = browsingScore,
            bufferbloatGrade = bloatGrade,
            max4kStreams = max4k,
            oneGbEtaSeconds = oneGbEtaSec
        )
    }

    private fun computeGamingScore(
        pingMs: Double,
        jitterMs: Double,
        packetLossPercent: Double,
        loadedLatencyMs: Double,
        downloadMbps: Double,
        uploadMbps: Double
    ): QualityCategoryScore {
        var score = 100.0
        score -= when {
            pingMs <= 25.0 -> 0.0
            pingMs <= 50.0 -> (pingMs - 25.0) * 0.5
            pingMs <= 90.0 -> 12.5 + (pingMs - 50.0) * 0.75
            else -> 42.5 + ((pingMs - 90.0) * 0.6).coerceAtMost(35.0)
        }
        score -= when {
            jitterMs <= 5.0 -> 0.0
            jitterMs <= 15.0 -> (jitterMs - 5.0) * 1.2
            else -> 12.0 + ((jitterMs - 15.0) * 1.5).coerceAtMost(28.0)
        }
        score -= (packetLossPercent * 14.0).coerceAtMost(45.0)
        val bloat = (loadedLatencyMs - pingMs).coerceAtLeast(0.0)
        if (bloat > 40.0) {
            score -= ((bloat - 40.0) * 0.15).coerceAtMost(15.0)
        }
        if (downloadMbps < 10.0 || uploadMbps < 3.0) {
            score -= 12.0
        }

        val finalScore = score.roundToInt().coerceIn(5, 100)
        val hint = "${pingMs.roundToInt()} ms • ${jitterMs.roundToInt()} ms jitter"
        return QualityCategoryScore(tierForScore(finalScore), finalScore, hint)
    }

    private fun computeStreamingScore(
        downloadMbps: Double,
        jitterMs: Double,
        packetLossPercent: Double
    ): QualityCategoryScore {
        var score = when {
            downloadMbps >= 50.0 -> 98.0
            downloadMbps >= 25.0 -> 86.0 + ((downloadMbps - 25.0) / 25.0) * 12.0
            downloadMbps >= 10.0 -> 64.0 + ((downloadMbps - 10.0) / 15.0) * 22.0
            downloadMbps >= 4.0 -> 38.0 + ((downloadMbps - 4.0) / 6.0) * 26.0
            else -> (downloadMbps / 4.0) * 35.0
        }
        score -= (packetLossPercent * 6.0).coerceAtMost(25.0)
        if (jitterMs > 30.0) score -= 8.0

        val finalScore = score.roundToInt().coerceIn(5, 100)
        val hint = when {
            downloadMbps >= 25.0 -> "4K UHD Ready"
            downloadMbps >= 10.0 -> "1080p HD Ready"
            downloadMbps >= 4.0 -> "720p SD Ready"
            else -> "Buffering Risk"
        }
        return QualityCategoryScore(tierForScore(finalScore), finalScore, hint)
    }

    private fun computeVideoCallsScore(
        downloadMbps: Double,
        uploadMbps: Double,
        pingMs: Double,
        jitterMs: Double,
        packetLossPercent: Double
    ): QualityCategoryScore {
        val minSymmetry = minOf(downloadMbps, uploadMbps * 1.5)
        var score = when {
            minSymmetry >= 20.0 -> 96.0
            minSymmetry >= 10.0 -> 82.0 + ((minSymmetry - 10.0) / 10.0) * 14.0
            minSymmetry >= 3.0 -> 52.0 + ((minSymmetry - 3.0) / 7.0) * 30.0
            else -> (minSymmetry / 3.0) * 48.0
        }
        if (pingMs > 100.0) score -= ((pingMs - 100.0) * 0.25).coerceAtMost(20.0)
        if (jitterMs > 20.0) score -= ((jitterMs - 20.0) * 0.8).coerceAtMost(20.0)
        score -= (packetLossPercent * 10.0).coerceAtMost(35.0)

        val finalScore = score.roundToInt().coerceIn(5, 100)
        val hint = "UL ${"%.1f".format(uploadMbps)} Mbps • ${pingMs.roundToInt()} ms"
        return QualityCategoryScore(tierForScore(finalScore), finalScore, hint)
    }

    private fun computeBrowsingScore(
        downloadMbps: Double,
        pingMs: Double,
        packetLossPercent: Double
    ): QualityCategoryScore {
        var score = when {
            downloadMbps >= 20.0 -> 96.0
            downloadMbps >= 5.0 -> 74.0 + ((downloadMbps - 5.0) / 15.0) * 22.0
            else -> 35.0 + (downloadMbps / 5.0) * 39.0
        }
        if (pingMs > 80.0) score -= ((pingMs - 80.0) * 0.2).coerceAtMost(22.0)
        score -= (packetLossPercent * 8.0).coerceAtMost(30.0)

        val finalScore = score.roundToInt().coerceIn(5, 100)
        val hint = "${"%.1f".format(downloadMbps)} Mbps • ${pingMs.roundToInt()} ms"
        return QualityCategoryScore(tierForScore(finalScore), finalScore, hint)
    }

    private fun tierForScore(score: Int): QualityTier = when {
        score >= 82 -> QualityTier.EXCELLENT
        score >= 62 -> QualityTier.GOOD
        score >= 40 -> QualityTier.FAIR
        else -> QualityTier.POOR
    }
}
