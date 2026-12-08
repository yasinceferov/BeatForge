package com.beatforge.studio.audio

import kotlin.math.abs
import kotlin.math.max

const val SAMPLE_RATE = 44100

enum class SampleCategory { BUILTIN, USER, RECORDING, PACK }

/**
 * Decoded audio in the engine's native format: 44100 Hz float PCM.
 * For mono material [right] is the same array instance as [left].
 */
class Sample(
    val id: String,
    val name: String,
    val left: FloatArray,
    val right: FloatArray,
    val category: SampleCategory
) {
    val frames: Int get() = left.size
    val durationSec: Float get() = frames / SAMPLE_RATE.toFloat()

    /** Peak envelope for waveform drawing (fixed resolution). */
    val peaks: FloatArray by lazy { computePeaks(512) }

    fun computePeaks(buckets: Int): FloatArray {
        val out = FloatArray(buckets)
        if (frames == 0) return out
        val per = max(1, frames / buckets)
        for (b in 0 until buckets) {
            val s = b * frames / buckets
            val e = minOf(frames, s + per)
            var m = 0f
            var i = s
            while (i < e) {
                val v = max(abs(left[i]), abs(right[i]))
                if (v > m) m = v
                i++
            }
            out[b] = m
        }
        return out
    }
}
