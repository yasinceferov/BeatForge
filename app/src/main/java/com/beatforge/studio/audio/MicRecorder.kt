package com.beatforge.studio.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** Records the microphone into a 44.1 kHz 16-bit mono WAV file with a live level meter. */
class MicRecorder {

    @Volatile var level = 0f
        private set
    @Volatile var recording = false
        private set
    @Volatile var recordedFrames = 0L
        private set

    private var thread: Thread? = null
    private var pcm = FloatList(SAMPLE_RATE * 10)
    private var file: File? = null

    /** Caller must hold RECORD_AUDIO permission. */
    @SuppressLint("MissingPermission")
    fun start(target: File) {
        if (recording) return
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufSize = maxOf(minBuf, 4096) * 2
        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            throw IllegalStateException("Микрофон недоступен")
        }
        file = target
        pcm = FloatList(SAMPLE_RATE * 10)
        recordedFrames = 0
        recording = true
        val writer = WavWriter(target, 1)
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buf = ShortArray(2048)
            rec.startRecording()
            try {
                while (recording) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    writer.writeMonoShorts(buf, n)
                    var pk = 0f
                    for (i in 0 until n) {
                        val v = buf[i] / 32768f
                        pcm.add(v)
                        val a = abs(v); if (a > pk) pk = a
                    }
                    recordedFrames += n
                    level = max(pk, level * 0.8f)
                }
            } finally {
                runCatching { rec.stop() }
                rec.release()
                writer.close()
                level = 0f
            }
        }, "BeatForge-Mic").apply { start() }
    }

    /** Stops recording; returns the written file and its PCM data. */
    fun stop(): Pair<File, FloatArray>? {
        if (!recording) return null
        recording = false
        thread?.join(2000)
        thread = null
        val f = file ?: return null
        return f to pcm.toArray()
    }
}
