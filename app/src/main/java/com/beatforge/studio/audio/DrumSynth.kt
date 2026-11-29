package com.beatforge.studio.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/** Simple RBJ biquad used for offline sample generation. */
class Biquad {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
    private var a1 = 0.0; private var a2 = 0.0
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

    fun highpass(freq: Double, q: Double = 0.707): Biquad = apply { design(freq, q, 1) }
    fun lowpass(freq: Double, q: Double = 0.707): Biquad = apply { design(freq, q, 0) }
    fun bandpass(freq: Double, q: Double = 1.0): Biquad = apply { design(freq, q, 2) }

    private fun design(freq: Double, q: Double, type: Int) {
        val w0 = 2 * PI * freq / SAMPLE_RATE
        val cosw = kotlin.math.cos(w0)
        val alpha = sin(w0) / (2 * q)
        val a0: Double
        when (type) {
            0 -> { b0 = (1 - cosw) / 2; b1 = 1 - cosw; b2 = (1 - cosw) / 2 }
            1 -> { b0 = (1 + cosw) / 2; b1 = -(1 + cosw); b2 = (1 + cosw) / 2 }
            else -> { b0 = alpha; b1 = 0.0; b2 = -alpha }
        }
        a0 = 1 + alpha
        a1 = -2 * cosw / a0
        a2 = (1 - alpha) / a0
        b0 /= a0; b1 /= a0; b2 /= a0
    }

    fun process(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }
}

/**
 * Generates the built-in drum kit and synth one-shots in memory at startup,
 * so the app works out of the box without any external files.
 */
object DrumSynth {

    private fun buffer(sec: Double) = FloatArray((sec * SAMPLE_RATE).toInt())

    private fun normalize(data: FloatArray, peak: Float = 0.9f): FloatArray {
        var m = 0f
        for (v in data) m = max(m, abs(v))
        if (m > 0f) {
            val g = peak / m
            for (i in data.indices) data[i] *= g
        }
        // tiny fade at the end against clicks
        val fade = minOf(256, data.size)
        for (i in 0 until fade) data[data.size - 1 - i] *= i / fade.toFloat()
        return data
    }

    fun kick(): FloatArray {
        val out = buffer(0.55)
        var phase = 0.0
        val rnd = Random(1)
        for (i in out.indices) {
            val t = i / SAMPLE_RATE.toDouble()
            val freq = 48.0 + 140.0 * exp(-t * 32.0)
            phase += 2 * PI * freq / SAMPLE_RATE
            val amp = exp(-t * 6.5)
            var s = sin(phase) * amp
            if (t < 0.004) s += (rnd.nextDouble() * 2 - 1) * 0.35 * (1 - t / 0.004)
            out[i] = tanh(s * 1.6).toFloat()
        }
        return normalize(out)
    }

    fun snare(): FloatArray {
        val out = buffer(0.28)
        val hp = Biquad().highpass(1800.0)
        val lp = Biquad().lowpass(9000.0)
        val rnd = Random(2)
        var phase = 0.0
        for (i in out.indices) {
            val t = i / SAMPLE_RATE.toDouble()
            val f = 185.0 + 60.0 * exp(-t * 40)
            phase += 2 * PI * f / SAMPLE_RATE
            val tone = sin(phase) * exp(-t * 22.0) * 0.55
            val noise = lp.process(hp.process(rnd.nextDouble() * 2 - 1)) * exp(-t * 15.0) * 0.9
            out[i] = tanh((tone + noise) * 1.3).toFloat()
        }
        return normalize(out)
    }

    private fun metallicHat(sec: Double, decay: Double, seed: Int): FloatArray {
        val out = buffer(sec)
        val ratios = doubleArrayOf(2.0, 3.0, 4.16, 5.43, 6.79, 8.21)
        val base = 40.0 * 5.5
        val phases = DoubleArray(ratios.size)
        val hp1 = Biquad().highpass(7000.0, 0.9)
        val hp2 = Biquad().highpass(7000.0, 0.9)
        val bp = Biquad().bandpass(10000.0, 0.8)
        val rnd = Random(seed)
        for (i in out.indices) {
            val t = i / SAMPLE_RATE.toDouble()
            var sq = 0.0
            for (k in ratios.indices) {
                phases[k] += ratios[k] * base / SAMPLE_RATE
                if (phases[k] >= 1.0) phases[k] -= 1.0
                sq += if (phases[k] < 0.5) 1.0 else -1.0
            }
            val noise = rnd.nextDouble() * 2 - 1
            val raw = sq / ratios.size * 0.6 + noise * 0.5
            val f = hp2.process(hp1.process(bp.process(raw) + raw * 0.3))
            out[i] = (f * exp(-t * decay)).toFloat()
        }
        return normalize(out, 0.75f)
    }

    fun closedHat(): FloatArray = metallicHat(0.09, 55.0, 3)

    fun openHat(): FloatArray = metallicHat(0.5, 7.5, 4)

    fun clap(): FloatArray {
        val out = buffer(0.35)
        val bp = Biquad().bandpass(1300.0, 1.4)
        val hp = Biquad().highpass(600.0)
        val rnd = Random(5)
        for (i in out.indices) {
            val t = i / SAMPLE_RATE.toDouble()
            val burst = when {
                t < 0.010 -> exp(-t * 300)
                t < 0.020 -> exp(-(t - 0.010) * 300)
                t < 0.030 -> exp(-(t - 0.020) * 300)
                else -> exp(-(t - 0.030) * 18.0)
            }
            val n = hp.process(bp.process(rnd.nextDouble() * 2 - 1))
            out[i] = (n * burst * 2.0).toFloat()
        }
        return normalize(out)
    }

    /** 808 bass tuned to C2 (65.41 Hz): root note for the sampler is MIDI 60. */
    fun bass808(): FloatArray {
        val out = buffer(1.6)
        var phase = 0.0
        for (i in out.indices) {
            val t = i / SAMPLE_RATE.toDouble()
            val f = 65.41 * (1.0 + 1.2 * exp(-t * 45.0))
            phase += 2 * PI * f / SAMPLE_RATE
            val amp = exp(-t * 1.6) * (if (t < 0.002) t / 0.002 else 1.0)
            out[i] = (tanh(sin(phase) * 2.2) * amp).toFloat()
        }
        return normalize(out)
    }

    /** One-shot synth tones (C4) for the browser's built-in synth category. */
    fun synthTone(kind: Int): FloatArray {
        val out = buffer(1.2)
        val freq = 261.63
        var phase = 0.0
        val lp = Biquad().lowpass(3500.0, 1.2)
        for (i in out.indices) {
            val t = i / SAMPLE_RATE.toDouble()
            phase += freq / SAMPLE_RATE
            if (phase >= 1.0) phase -= 1.0
            val raw = when (kind) {
                0 -> 2 * phase - 1                                   // saw
                1 -> if (phase < 0.5) 1.0 else -1.0                  // square
                2 -> sin(2 * PI * phase) + 0.3 * sin(4 * PI * phase * 3.01) // bell-ish sine
                else -> 1 - 4 * abs(phase - 0.5)                     // triangle
            }
            val env = when (kind) {
                0 -> exp(-t * 6.0)
                1 -> exp(-t * 9.0)
                2 -> exp(-t * 3.5)
                else -> if (t < 0.9) 1.0 - t * 0.3 else (1.0 - 0.27) * (1 - (t - 0.9) / 0.3)
            }
            val attack = if (t < 0.003) t / 0.003 else 1.0
            out[i] = (lp.process(raw) * env * attack).toFloat()
        }
        return normalize(out, 0.8f)
    }

    fun metronomeClick(accent: Boolean): FloatArray {
        val out = buffer(0.04)
        val f = if (accent) 1760.0 else 1175.0
        for (i in out.indices) {
            val t = i / SAMPLE_RATE.toDouble()
            out[i] = (sin(2 * PI * f * t) * exp(-t * 120.0) * 0.6).toFloat()
        }
        return out
    }
}
