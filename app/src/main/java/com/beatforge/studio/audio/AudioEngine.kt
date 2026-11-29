package com.beatforge.studio.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import com.beatforge.studio.model.Project
import com.beatforge.studio.model.SamplerParams
import com.beatforge.studio.model.Track

/**
 * Realtime output: an AudioTrack in MODE_STREAM (44.1 kHz, 16-bit stereo) fed by
 * a dedicated THREAD_PRIORITY_URGENT_AUDIO thread rendering small blocks.
 */
class AudioEngine(library: SampleLibrary) {

    val renderer = MixRenderer(library, offline = false)

    @Volatile private var running = false
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    private val blockFrames = 256

    val isPlaying: Boolean get() = renderer.playing
    val positionSteps: Double get() = renderer.positionSteps
    val masterPeakL: Float get() = renderer.masterPeakL
    val masterPeakR: Float get() = renderer.masterPeakR

    fun setProject(p: Project) { renderer.project = p }
    fun setMetronome(on: Boolean) { renderer.metronome = on }

    fun play() = renderer.send(EngineCmd.Play)
    fun pause() = renderer.send(EngineCmd.Pause)
    fun stop() = renderer.send(EngineCmd.Stop)
    fun seek(step: Double) = renderer.send(EngineCmd.Seek(step))
    fun previewNote(track: Track, pitch: Int, velocity: Float = 0.85f) = renderer.send(EngineCmd.PreviewNote(track, pitch, velocity))
    fun previewNoteOff(pitch: Int) = renderer.send(EngineCmd.PreviewNoteOff(pitch))
    fun previewSample(sample: Sample, params: SamplerParams = SamplerParams()) = renderer.send(EngineCmd.PreviewSample(sample, params))
    fun stopPreview() = renderer.send(EngineCmd.StopPreview)
    fun trackLevel(id: Long): Float = renderer.trackLevel(id)

    @Synchronized
    fun start() {
        if (running) return
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufBytes = maxOf(minBuf * 2, blockFrames * 4 * 4)
        val at = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(bufBytes)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        track = at
        running = true
        at.play()
        thread = Thread({ loop(at) }, "BeatForge-Audio").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun loop(at: AudioTrack) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val l = FloatArray(blockFrames)
        val r = FloatArray(blockFrames)
        val pcm = ShortArray(blockFrames * 2)
        while (running) {
            try {
                renderer.render(l, r, blockFrames)
            } catch (t: Throwable) {
                l.fill(0f); r.fill(0f)
            }
            var j = 0
            for (i in 0 until blockFrames) {
                pcm[j++] = (l[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                pcm[j++] = (r[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            }
            var written = 0
            while (written < pcm.size && running) {
                val w = at.write(pcm, written, pcm.size - written, AudioTrack.WRITE_BLOCKING)
                if (w < 0) break
                written += w
            }
        }
    }

    @Synchronized
    fun shutdown() {
        running = false
        thread?.join(500)
        thread = null
        renderer.forcePause()
        track?.let {
            runCatching { it.pause(); it.flush(); it.stop() }
            it.release()
        }
        track = null
    }
}
