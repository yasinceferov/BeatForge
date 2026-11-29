package com.beatforge.studio.audio

import com.beatforge.studio.model.SamplerParams
import com.beatforge.studio.model.SynthParams
import com.beatforge.studio.model.Waveform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/** One polyphonic voice of the subtractive synth: 2 detuned oscillators + ADSR. */
class SynthVoice {
    var active = false
    var pitch = 0
    var age = 0L
    private var phase1 = 0.0
    private var phase2 = 0.37
    private var freq = 440.0
    private var velocity = 0f
    private var stage = 0          // 1 attack, 2 decay, 3 sustain, 4 release
    private var level = 0f
    private var releaseStep = 0f
    var gateRemaining = 0L         // samples until note-off; Long.MAX_VALUE = held

    fun start(pitch: Int, velocity: Float, gateSamples: Long, age: Long) {
        this.pitch = pitch
        this.velocity = velocity
        this.freq = Dsp.midiToHz(pitch.toFloat()).toDouble()
        this.gateRemaining = gateSamples
        this.age = age
        if (!active) { level = 0f; phase1 = 0.0; phase2 = 0.37 }
        stage = 1
        active = true
    }

    fun noteOff(p: SynthParams) {
        if (!active || stage == 4) return
        stage = 4
        releaseStep = level / (p.release.coerceAtLeast(0.003f) * SAMPLE_RATE)
    }

    /** Hard stop with very short fade, used for voice stealing. */
    fun kill() {
        if (active) { stage = 4; releaseStep = level / (0.003f * SAMPLE_RATE) }
    }

    private fun polyBlep(t: Double, dt: Double): Double = when {
        t < dt -> { val x = t / dt; x + x - x * x - 1.0 }
        t > 1.0 - dt -> { val x = (t - 1.0) / dt; x * x + x + x + 1.0 }
        else -> 0.0
    }

    private fun osc(wave: Waveform, t: Double, dt: Double): Double = when (wave) {
        Waveform.SINE -> sin(2.0 * PI * t)
        Waveform.SAW -> (2.0 * t - 1.0) - polyBlep(t, dt)
        Waveform.SQUARE -> {
            var v = if (t < 0.5) 1.0 else -1.0
            v += polyBlep(t, dt)
            var t2 = t + 0.5
            if (t2 >= 1.0) t2 -= 1.0
            v - polyBlep(t2, dt)
        }
        Waveform.TRIANGLE -> 1.0 - 4.0 * abs(t - 0.5)
    }

    /** Adds n mono frames into out[0..n). */
    fun render(out: FloatArray, n: Int, p: SynthParams) {
        if (!active) return
        val attackInc = 1f / (p.attack.coerceAtLeast(0.001f) * SAMPLE_RATE)
        val decaySamples = p.decay.coerceAtLeast(0.003f) * SAMPLE_RATE
        val sustain = p.sustain.coerceIn(0f, 1f)
        val cents = p.detune.coerceIn(0f, 1f) * 30.0
        val ratio = 2.0.pow(cents / 1200.0)
        val f1 = freq / ratio
        val f2 = freq * ratio
        val dt1 = f1 / SAMPLE_RATE
        val dt2 = f2 / SAMPLE_RATE
        val unison = cents > 0.5
        val amp = velocity * p.gain * 0.28f
        val wave = p.waveform
        for (i in 0 until n) {
            if (gateRemaining != Long.MAX_VALUE) {
                gateRemaining--
                if (gateRemaining == 0L && stage != 4) noteOff(p)
            }
            when (stage) {
                1 -> { level += attackInc; if (level >= 1f) { level = 1f; stage = 2 } }
                2 -> { level -= (1f - sustain) / decaySamples; if (level <= sustain) { level = sustain; stage = 3 } }
                3 -> level = sustain
                4 -> { level -= releaseStep; if (level <= 0f) { level = 0f; active = false; return } }
            }
            var s = osc(wave, phase1, dt1)
            if (unison) s = (s + osc(wave, phase2, dt2)) * 0.6
            phase1 += dt1; if (phase1 >= 1.0) phase1 -= 1.0
            phase2 += dt2; if (phase2 >= 1.0) phase2 -= 1.0
            out[i] += (s * level * amp).toFloat()
        }
    }
}

/** Sample playback voice with pitch, region (start/end), fades, reverse and gate. */
class SampleVoice {
    var active = false
    var age = 0L
    var tag = -1                 // drum row or pitch, used for choke / note-off
    private var sample: Sample? = null
    private var pos = 0.0
    private var rate = 1.0
    private var regionStart = 0
    private var regionLen = 0
    private var reverse = false
    private var velocity = 1f
    private var fadeIn = 0
    private var fadeOut = 0
    private var gateRemaining = Long.MAX_VALUE
    private var releasing = false
    private var releaseGain = 1f
    private var releaseStep = 0f

    fun start(s: Sample, params: SamplerParams, notePitch: Int, velocity: Float, gateSamples: Long, tag: Int, age: Long) {
        sample = s
        val st = params.start.coerceIn(0f, 0.99f)
        val en = params.end.coerceIn(st + 0.01f, 1f)
        regionStart = (st * s.frames).toInt()
        regionLen = ((en - st) * s.frames).toInt().coerceAtLeast(1)
        reverse = params.reverse
        rate = 2.0.pow((notePitch - 60 + params.pitch) / 12.0)
        fadeIn = (params.fadeIn.coerceAtLeast(0f) * SAMPLE_RATE / 1000f).toInt()
        fadeOut = (params.fadeOut.coerceAtLeast(0f) * SAMPLE_RATE / 1000f).toInt()
        this.velocity = velocity
        gateRemaining = gateSamples
        releasing = false
        releaseGain = 1f
        pos = 0.0
        this.tag = tag
        this.age = age
        active = true
    }

    fun release(ms: Float = 12f) {
        if (!active || releasing) return
        releasing = true
        releaseStep = 1f / (ms.coerceAtLeast(1f) * SAMPLE_RATE / 1000f)
    }

    fun render(outL: FloatArray, outR: FloatArray, n: Int) {
        val s = sample ?: return
        if (!active) return
        val l = s.left
        val r = s.right
        val last = s.frames - 1
        for (i in 0 until n) {
            if (pos >= regionLen) { active = false; return }
            if (gateRemaining != Long.MAX_VALUE) {
                gateRemaining--
                if (gateRemaining <= 0L) release(maxOf(8f, fadeOut * 1000f / SAMPLE_RATE))
            }
            val p = if (reverse) regionStart + regionLen - 1 - pos else regionStart + pos
            val i0 = p.toInt().coerceIn(0, last)
            val i1 = (if (reverse) i0 - 1 else i0 + 1).coerceIn(0, last)
            val frac = (if (reverse) (i0 + 1 - p) else (p - i0)).toFloat().coerceIn(0f, 1f)
            var g = velocity
            if (fadeIn > 0 && pos < fadeIn) g *= (pos / fadeIn).toFloat()
            val remain = regionLen - pos
            if (fadeOut > 0 && remain < fadeOut) g *= (remain / fadeOut).toFloat()
            if (releasing) {
                releaseGain -= releaseStep
                if (releaseGain <= 0f) { active = false; return }
                g *= releaseGain
            }
            val lv = l[i0] + (l[i1] - l[i0]) * frac
            val rv = if (r === l) lv else r[i0] + (r[i1] - r[i0]) * frac
            outL[i] += lv * g
            outR[i] += rv * g
            pos += rate
        }
    }
}

/** Plays a raw float buffer once (metronome clicks). */
class ClickVoice {
    var data: FloatArray? = null
    var pos = 0
    fun render(outL: FloatArray, outR: FloatArray, offset: Int, n: Int) {
        val d = data ?: return
        for (i in 0 until n) {
            if (pos >= d.size) { data = null; return }
            val v = d[pos++]
            outL[offset + i] += v
            outR[offset + i] += v
        }
    }
}
