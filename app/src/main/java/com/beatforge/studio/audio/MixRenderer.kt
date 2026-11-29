package com.beatforge.studio.audio

import com.beatforge.studio.model.DrumRows
import com.beatforge.studio.model.Project
import com.beatforge.studio.model.STEPS_PER_BAR
import com.beatforge.studio.model.SamplerParams
import com.beatforge.studio.model.Track
import com.beatforge.studio.model.TrackType
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Commands sent from the UI thread to the renderer (processed at block boundaries). */
sealed class EngineCmd {
    object Play : EngineCmd()
    object Pause : EngineCmd()
    object Stop : EngineCmd()
    data class Seek(val step: Double) : EngineCmd()
    data class PreviewNote(val track: Track, val pitch: Int, val velocity: Float) : EngineCmd()
    data class PreviewNoteOff(val pitch: Int) : EngineCmd()
    data class PreviewSample(val sample: Sample, val params: SamplerParams) : EngineCmd()
    object StopPreview : EngineCmd()
}

private class Ev(val track: Int, val pitch: Int, val velocity: Float, val length: Int)

/** Per-channel DSP state (voices + channel effects). */
private class TrackState(maxBlock: Int) {
    val synthVoices = Array(16) { SynthVoice() }
    val sampleVoices = Array(24) { SampleVoice() }
    val bufL = FloatArray(maxBlock)
    val bufR = FloatArray(maxBlock)
    val mono = FloatArray(maxBlock)
    val filterL = SvfLowPass()
    val filterR = SvfLowPass()
    val delay = StereoDelay()
    var gainL = 0f
    var gainR = 0f
    @Volatile var peak = 0f

    fun allocSynth(age: Long): SynthVoice {
        synthVoices.firstOrNull { !it.active }?.let { return it }
        return synthVoices.minByOrNull { it.age }!!
    }

    fun allocSample(age: Long): SampleVoice {
        sampleVoices.firstOrNull { !it.active }?.let { return it }
        return sampleVoices.minByOrNull { it.age }!!
    }

    fun silence() {
        synthVoices.forEach { it.active = false }
        sampleVoices.forEach { it.active = false }
    }
}

/**
 * The mixing core shared by the realtime engine and the offline WAV bounce.
 * Sample-accurate sequencing: blocks are split at 1/16 step boundaries and the
 * notes starting at each step are triggered exactly at that frame.
 */
class MixRenderer(private val library: SampleLibrary, private val offline: Boolean = false) {

    val maxBlock = 2048

    @Volatile var project: Project = Project()
    @Volatile var metronome = false
    @Volatile var playing = false
        private set
    /** Current playhead in steps (1/16 notes). */
    @Volatile var positionSteps = 0.0
        private set
    @Volatile var masterPeakL = 0f
        private set
    @Volatile var masterPeakR = 0f
        private set

    private val commands = ConcurrentLinkedQueue<EngineCmd>()

    private var scheduleFor: Project? = null
    private var schedule = HashMap<Int, ArrayList<Ev>>()
    private val states = java.util.concurrent.ConcurrentHashMap<Long, TrackState>()
    private val preview = TrackState(maxBlock)
    private var previewTrack: Track? = null
    private val click = ClickVoice()
    private var lastStep = Long.MIN_VALUE
    private var age = 0L

    private val mixL = FloatArray(maxBlock)
    private val mixR = FloatArray(maxBlock)
    private val sendL = FloatArray(maxBlock)
    private val sendR = FloatArray(maxBlock)
    private val reverb = SimpleReverb()

    fun send(cmd: EngineCmd) { commands.add(cmd) }

    fun trackLevel(id: Long): Float = states[id]?.peak ?: 0f

    /** Used by the offline renderer: start playback from a step immediately. */
    fun startAt(step: Double) {
        positionSteps = step
        lastStep = Long.MIN_VALUE
        playing = true
    }

    /** Called only while the audio thread is stopped. */
    fun forcePause() {
        playing = false
        lastStep = Long.MIN_VALUE
        states.values.forEach { it.silence() }
        preview.silence()
        click.data = null
    }

    private fun samplesPerStep(p: Project): Double = SAMPLE_RATE * 60.0 / p.bpm / 4.0

    private fun rebuildSchedule(p: Project) {
        val map = HashMap<Int, ArrayList<Ev>>()
        p.tracks.forEachIndexed { ti, t ->
            for (c in t.clips) for (n in c.notes) {
                if (n.start < 0 || n.start >= c.length) continue
                val step = c.start + n.start
                val len = minOf(n.length, c.length - n.start).coerceAtLeast(1)
                map.getOrPut(step) { ArrayList() }.add(Ev(ti, n.pitch, n.velocity, len))
            }
        }
        schedule = map
        scheduleFor = p
        val ids = p.tracks.map { it.id }.toHashSet()
        states.keys.retainAll(ids)
        for (t in p.tracks) if (!states.containsKey(t.id)) states[t.id] = TrackState(maxBlock)
    }

    private fun handleCommands(p: Project) {
        while (true) {
            val cmd = commands.poll() ?: break
            when (cmd) {
                EngineCmd.Play -> { playing = true; lastStep = Long.MIN_VALUE }
                EngineCmd.Pause -> { playing = false; releaseAll(p) }
                EngineCmd.Stop -> { playing = false; positionSteps = 0.0; lastStep = Long.MIN_VALUE; releaseAll(p) }
                is EngineCmd.Seek -> { positionSteps = cmd.step.coerceAtLeast(0.0); lastStep = Long.MIN_VALUE; releaseAll(p) }
                is EngineCmd.PreviewNote -> {
                    previewTrack = cmd.track
                    triggerInto(preview, cmd.track, cmd.pitch, cmd.velocity, Long.MAX_VALUE, true)
                }
                is EngineCmd.PreviewNoteOff -> {
                    val t = previewTrack
                    if (t != null) {
                        preview.synthVoices.forEach { if (it.active && it.pitch == cmd.pitch) it.noteOff(t.synth) }
                        if (t.type == TrackType.SAMPLER) preview.sampleVoices.forEach { if (it.active && it.tag == cmd.pitch) it.release(40f) }
                    }
                }
                is EngineCmd.PreviewSample -> {
                    preview.sampleVoices.forEach { it.release(10f) }
                    preview.allocSample(age).start(cmd.sample, cmd.params, 60, 0.9f, Long.MAX_VALUE, -2, age++)
                }
                EngineCmd.StopPreview -> {
                    preview.sampleVoices.forEach { it.release(15f) }
                    previewTrack?.let { t -> preview.synthVoices.forEach { it.noteOff(t.synth) } }
                }
            }
        }
    }

    private fun releaseAll(p: Project) {
        for (t in p.tracks) {
            val st = states[t.id] ?: continue
            st.synthVoices.forEach { it.noteOff(t.synth) }
            st.sampleVoices.forEach { it.release(20f) }
        }
    }

    private fun triggerInto(st: TrackState, t: Track, pitch: Int, velocity: Float, gate: Long, isPreview: Boolean) {
        when (t.type) {
            TrackType.DRUMS -> {
                val row = pitch.coerceIn(0, DrumRows.COUNT - 1)
                val s = library.cached(t.drumSamples.getOrNull(row)) ?: return
                // closed hat chokes open hat
                if (row == 2) st.sampleVoices.forEach { if (it.active && it.tag == 3) it.release(25f) }
                // retrigger of the same row: short fade of previous hit
                st.sampleVoices.forEach { if (it.active && it.tag == row) it.release(6f) }
                st.allocSample(age).start(s, DRUM_PARAMS, 60, velocity, Long.MAX_VALUE, row, age++)
            }
            TrackType.SAMPLER -> {
                val s = library.cached(t.sampler.sampleId) ?: return
                st.allocSample(age).start(s, t.sampler, pitch, velocity, gate, pitch, age++)
            }
            else -> {
                // Same pitch retrigger re-uses the voice to avoid stacking
                val existing = st.synthVoices.firstOrNull { it.active && it.pitch == pitch }
                val v = existing ?: st.allocSynth(age).also { if (it.active) it.kill() }
                v.start(pitch, velocity, gate, age++)
            }
        }
        if (isPreview) previewTrack = t
    }

    private fun triggerStep(p: Project, step: Long, spStep: Double) {
        val evs = schedule[step.toInt()]
        if (evs != null) {
            for (e in evs) {
                val t = p.tracks.getOrNull(e.track) ?: continue
                val st = states[t.id] ?: continue
                val gate = max(1L, (e.length * spStep).toLong())
                triggerInto(st, t, e.pitch, e.velocity, gate, false)
            }
        }
        if (metronome && !offline && step % 4L == 0L) {
            click.data = if (step % STEPS_PER_BAR.toLong() == 0L) library.metronomeHigh else library.metronomeLow
            click.pos = 0
        }
    }

    /** Renders [frames] stereo frames into outL/outR (overwrites). */
    fun render(outL: FloatArray, outR: FloatArray, frames: Int) {
        var done = 0
        while (done < frames) {
            val n = minOf(maxBlock, frames - done)
            renderBlock(outL, outR, done, n)
            done += n
        }
    }

    private fun renderBlock(outL: FloatArray, outR: FloatArray, offset: Int, frames: Int) {
        val p = project
        if (scheduleFor !== p) rebuildSchedule(p)
        handleCommands(p)
        val spStep = samplesPerStep(p)
        var done = 0
        var pkL = 0f
        var pkR = 0f
        while (done < frames) {
            var seg = frames - done
            if (playing) {
                // loop / end handling
                if (!offline) {
                    val loopStart = p.loopStartBar * STEPS_PER_BAR.toDouble()
                    val loopEnd = p.loopEndBar * STEPS_PER_BAR.toDouble()
                    if (p.loopEnabled && loopEnd > loopStart && positionSteps >= loopEnd) {
                        positionSteps = loopStart + ((positionSteps - loopEnd) % (loopEnd - loopStart))
                        lastStep = Long.MIN_VALUE
                    } else if (!p.loopEnabled && positionSteps >= p.lengthSteps) {
                        playing = false
                        positionSteps = 0.0
                        lastStep = Long.MIN_VALUE
                        releaseAll(p)
                    }
                }
                if (playing) {
                    val cur = floor(positionSteps).toLong()
                    if (cur != lastStep) {
                        triggerStep(p, cur, spStep)
                        lastStep = cur
                    }
                    val toBoundary = (cur + 1 - positionSteps) * spStep
                    seg = ceil(toBoundary).toInt().coerceIn(1, frames - done)
                }
            }
            mixSegment(p, outL, outR, offset + done, seg)
            for (i in offset + done until offset + done + seg) {
                val a = abs(outL[i]); if (a > pkL) pkL = a
                val b = abs(outR[i]); if (b > pkR) pkR = b
            }
            if (playing) positionSteps += seg / spStep
            done += seg
        }
        masterPeakL = max(pkL, masterPeakL * 0.85f)
        masterPeakR = max(pkR, masterPeakR * 0.85f)
    }

    private fun mixSegment(p: Project, outL: FloatArray, outR: FloatArray, offset: Int, n: Int) {
        java.util.Arrays.fill(mixL, 0, n, 0f)
        java.util.Arrays.fill(mixR, 0, n, 0f)
        java.util.Arrays.fill(sendL, 0, n, 0f)
        java.util.Arrays.fill(sendR, 0, n, 0f)
        val anySolo = p.tracks.any { it.solo }

        for (t in p.tracks) {
            val st = states[t.id] ?: continue
            renderTrack(t, st, n)
            val audible = !t.mute && (!anySolo || t.solo)
            val vol = if (audible) t.volume.coerceIn(0f, 1.5f) else 0f
            val pan = t.pan.coerceIn(-1f, 1f)
            val tgtL = vol * minOf(1f, 1f - pan)
            val tgtR = vol * minOf(1f, 1f + pan)
            val dL = (tgtL - st.gainL) / n
            val dR = (tgtR - st.gainR) / n
            var gL = st.gainL
            var gR = st.gainR
            val rev = t.fx.reverbMix.coerceIn(0f, 1f)
            var pk = 0f
            for (i in 0 until n) {
                gL += dL; gR += dR
                val l = st.bufL[i] * gL
                val r = st.bufR[i] * gR
                mixL[i] += l; mixR[i] += r
                if (rev > 0f) { sendL[i] += l * rev; sendR[i] += r * rev }
                val a = abs(l) + abs(r)
                if (a > pk) pk = a
            }
            st.gainL = tgtL; st.gainR = tgtR
            st.peak = max(pk * 0.5f, st.peak * 0.9f)
        }

        // preview channel (always audible, dry)
        previewTrack.let { pt ->
            java.util.Arrays.fill(preview.bufL, 0, n, 0f)
            java.util.Arrays.fill(preview.bufR, 0, n, 0f)
            java.util.Arrays.fill(preview.mono, 0, n, 0f)
            if (pt != null) {
                var anySynth = false
                for (v in preview.synthVoices) if (v.active) { v.render(preview.mono, n, pt.synth); anySynth = true }
                if (anySynth) {
                    if (pt.type.isSynth && pt.synth.cutoff < 0.995f) {
                        preview.filterL.set(SvfLowPass.cutoffHz(pt.synth.cutoff), pt.synth.resonance)
                        for (i in 0 until n) preview.mono[i] = preview.filterL.process(preview.mono[i])
                    }
                    for (i in 0 until n) { preview.bufL[i] += preview.mono[i]; preview.bufR[i] += preview.mono[i] }
                }
            }
            for (v in preview.sampleVoices) if (v.active) v.render(preview.bufL, preview.bufR, n)
            val pv = (pt?.volume ?: 0.8f).coerceIn(0.3f, 1f)
            for (i in 0 until n) { mixL[i] += preview.bufL[i] * pv; mixR[i] += preview.bufR[i] * pv }
        }

        reverb.process(sendL, sendR, mixL, mixR, 0, n)

        val mv = p.masterVolume.coerceIn(0f, 1.2f)
        for (i in 0 until n) {
            outL[offset + i] = mixL[i] * mv
            outR[offset + i] = mixR[i] * mv
        }
        click.render(outL, outR, offset, n)
        for (i in 0 until n) {
            outL[offset + i] = Dsp.softClip(outL[offset + i])
            outR[offset + i] = Dsp.softClip(outR[offset + i])
        }
    }

    private fun renderTrack(t: Track, st: TrackState, n: Int) {
        java.util.Arrays.fill(st.bufL, 0, n, 0f)
        java.util.Arrays.fill(st.bufR, 0, n, 0f)
        if (t.type.isSynth) {
            java.util.Arrays.fill(st.mono, 0, n, 0f)
            var any = false
            for (v in st.synthVoices) if (v.active) { v.render(st.mono, n, t.synth); any = true }
            if (any) {
                if (t.synth.cutoff < 0.995f) {
                    st.filterL.set(SvfLowPass.cutoffHz(t.synth.cutoff), t.synth.resonance)
                    for (i in 0 until n) st.mono[i] = st.filterL.process(st.mono[i])
                }
                System.arraycopy(st.mono, 0, st.bufL, 0, n)
                System.arraycopy(st.mono, 0, st.bufR, 0, n)
            } else {
                st.filterL.reset()
            }
        } else {
            for (v in st.sampleVoices) if (v.active) v.render(st.bufL, st.bufR, n)
        }
        st.delay.process(st.bufL, st.bufR, n, t.fx.delayTime, t.fx.delayFeedback, t.fx.delayMix)
    }

    companion object {
        private val DRUM_PARAMS = SamplerParams(sampleId = null, pitch = 0, start = 0f, end = 1f, fadeIn = 0f, fadeOut = 3f)
    }
}
