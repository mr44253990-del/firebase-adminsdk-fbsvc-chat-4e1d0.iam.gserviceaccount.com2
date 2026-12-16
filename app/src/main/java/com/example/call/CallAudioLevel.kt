package com.example.call

import org.webrtc.RTCStatsReport
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Real voice amplitude for call visuals (v7.2).
 *
 * Levels come from WebRTC's own stats, so no second microphone capture is opened
 * (a parallel AudioRecord would fight the call for the mic on many phones):
 *  - local  = `media-source` (kind=audio) `audioLevel` — how loud *I* am speaking
 *  - remote = `inbound-rtp`  (kind=audio) `audioLevel` — how loud the other side is
 *
 * `audioLevel` is a linear 0..1 value where normal speech peaks far below 1, so it
 * is mapped through a perceptual curve (sqrt + gain) with a small noise gate, then
 * smoothed with fast attack / slow release so the ring jumps when someone starts
 * talking and settles gently instead of flickering between syllables.
 */
data class CallAudioLevels(val local: Float = 0f, val remote: Float = 0f) {
    /** Whoever is louder right now; drives the shared glow/waveform. */
    val dominant: Float get() = max(local, remote)
    val localSpeaking: Boolean get() = local > SPEAKING_THRESHOLD
    val remoteSpeaking: Boolean get() = remote > SPEAKING_THRESHOLD

    companion object {
        const val SPEAKING_THRESHOLD = 0.16f
    }
}

object CallAudioLevelMeter {
    /** Perceptual mapping of a raw WebRTC audioLevel (0..1 linear) to a display level. */
    fun displayLevel(raw: Double?): Float {
        val value = raw ?: return 0f
        if (value < 0.004) return 0f // noise gate: room hiss must not light the ring
        return (sqrt(value.coerceIn(0.0, 1.0)) * 1.35).toFloat().coerceIn(0f, 1f)
    }

    /** Fast attack, slow release; snaps to zero so silence really looks silent. */
    fun smooth(previous: Float, target: Float): Float {
        val next = if (target > previous) previous + (target - previous) * 0.65f else previous * 0.68f
        return if (next < 0.012f) 0f else next
    }

    /** Extracts (local, remote) display levels from one stats report. */
    fun fromReport(report: RTCStatsReport): Pair<Float, Float> {
        var local = 0f
        var remote = 0f
        report.statsMap.values.forEach { stat ->
            val members = stat.members
            if (members["kind"] != "audio") return@forEach
            val level = displayLevel((members["audioLevel"] as? Number)?.toDouble())
            when (stat.type) {
                "media-source" -> local = max(local, level)
                "inbound-rtp" -> remote = max(remote, level)
            }
        }
        return local to remote
    }
}
