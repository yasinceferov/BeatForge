package com.beatforge.studio.audio

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.tan

/** Zero-delay-feedback (TPT) state-variable low-pass filter. Stable at any cutoff. */
class SvfLowPass {
    private var ic1 = 0f
    private var ic2 = 0f
    private var a1 = 1f
    private var a2 = 0f
    private var a3 = 0f

    fun set(cutoffHz: Float, resonance: Float) {
        val fc = cutoffHz.coerceIn(20f, SAMPLE_RATE * 0.45f)
        val g = tan(PI * fc / SAMPLE_RATE).toFloat()
        val q = 0.5f + resonance.coerceIn(0f, 1f) * 9.5f
        val k = 1f / q
        a1 = 1f / (1f + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    fun process(x: Float): Float {
        val v3 = x - ic2
        val v1 = a1 * ic1 + a2 * v3
        val v2 = ic2 + a2 * ic1 + a3 * v3
        ic1 = 2f * v1 - ic1
        ic2 = 2f * v2 - ic2
        return v2
    }

    fun reset() { ic1 = 0f; ic2 = 0f }

    companion object {
        /** Maps normalized 0..1 to 80 Hz .. 20.48 kHz exponentially. */
        fun cutoffHz(norm: Float): Float = 80f * 2f.pow(norm.coerceIn(0f, 1f) * 8f)
    }
}

/** Stereo feedback delay (echo), up to 2 seconds. */
class StereoDelay {
    private val size = SAMPLE_RATE * 2
    private val bufL = FloatArray(size)
    private val bufR = FloatArray(size)
    private var write = 0
    private var active = false

    /** Processes in place. */
    fun process(l: FloatArray, r: FloatArray, n: Int, timeSec: Float, feedback: Float, mix: Float) {
        if (mix <= 0.0001f) {
            if (active) { bufL.fill(0f); bufR.fill(0f); active = false }
            return
        }
        active = true
        val d = (timeSec.coerceIn(0.02f, 1.9f) * SAMPLE_RATE).toInt()
        val fb = feedback.coerceIn(0f, 0.9f)
        for (i in 0 until n) {
            var readIdx = write - d
            if (readIdx < 0) readIdx += size
            val dl = bufL[readIdx]
            val dr = bufR[readIdx]
            // light ping-pong crossfeed for width
            bufL[write] = l[i] + dr * fb
            bufR[write] = r[i] + dl * fb
            l[i] += dl * mix
            r[i] += dr * mix
            write++
            if (write >= size) write = 0
        }
    }
}

/** Freeverb-style comb filter with damping. */
private class Comb(len: Int) {
    private val buf = FloatArray(len)
    private var idx = 0
    private var store = 0f
    fun process(x: Float, feedback: Float, damp: Float): Float {
        val out = buf[idx]
        store = out * (1f - damp) + store * damp
        buf[idx] = x + store * feedback
        idx++; if (idx >= buf.size) idx = 0
        return out
    }
}

private class AllPass(len: Int) {
    private val buf = FloatArray(len)
    private var idx = 0
    fun process(x: Float): Float {
        val b = buf[idx]
        val out = -x + b
        buf[idx] = x + b * 0.5f
        idx++; if (idx >= buf.size) idx = 0
        return out
    }
}

/** Simple stereo reverb (4 combs + 2 allpasses per side) used as a master send bus. */
class SimpleReverb {
    private val combL = intArrayOf(1116, 1188, 1277, 1356).map { Comb(it) }
    private val combR = intArrayOf(1139, 1211, 1300, 1379).map { Comb(it) }
    private val apL = intArrayOf(556, 441).map { AllPass(it) }
    private val apR = intArrayOf(579, 464).map { AllPass(it) }
    var roomSize = 0.84f
    var damp = 0.25f

    /** Reads the send buffers and adds the wet signal into out. */
    fun process(inL: FloatArray, inR: FloatArray, outL: FloatArray, outR: FloatArray, offset: Int, n: Int) {
        for (i in 0 until n) {
            val input = (inL[i] + inR[i]) * 0.015f
            var l = 0f
            var r = 0f
            for (c in 0 until 4) {
                l += combL[c].process(input, roomSize, damp)
                r += combR[c].process(input, roomSize, damp)
            }
            for (a in 0 until 2) {
                l = apL[a].process(l)
                r = apR[a].process(r)
            }
            outL[offset + i] += l * 2f
            outR[offset + i] += r * 2f
        }
    }
}

object Dsp {
    /** Smooth soft clipper (rational tanh approximation) – never exceeds ±1. */
    fun softClip(x: Float): Float {
        val c = if (x > 3f) 3f else if (x < -3f) -3f else x
        val x2 = c * c
        return c * (27f + x2) / (27f + 9f * x2)
    }

    fun midiToHz(note: Float): Float = 440f * 2f.pow((note - 69f) / 12f)
}
