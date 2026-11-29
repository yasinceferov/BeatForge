package com.beatforge.studio.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import java.io.File
import java.nio.ByteOrder

/** Growable float buffer used while decoding. */
class FloatList(initial: Int = 1 shl 16) {
    var data = FloatArray(initial)
        private set
    var size = 0
        private set

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    fun toArray(): FloatArray = data.copyOf(size)
}

/**
 * Decodes any format supported by the platform (WAV, MP3, OGG/Vorbis, AAC/M4A, FLAC, Opus...)
 * via MediaExtractor + MediaCodec into the engine's 44100 Hz float stereo/mono format.
 */
object AudioDecoder {

    class Decoded(val left: FloatArray, val right: FloatArray)

    /** Max decoded length to keep memory sane on phones (10 minutes). */
    private const val MAX_SECONDS = 600

    fun decode(file: File): Decoded {
        // Fast path for plain WAV
        if (file.name.lowercase().endsWith(".wav")) {
            WavReader.read(file)?.let { pcm ->
                val l = Resampler.resample(pcm.left, pcm.sampleRate)
                val r = if (pcm.right === pcm.left) l else Resampler.resample(pcm.right, pcm.sampleRate)
                return Decoded(l, r)
            }
        }
        return decodeWithCodec(file)
    }

    private fun decodeWithCodec(file: File): Decoded {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i; format = f; break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release()
            throw IllegalArgumentException("No audio track in file")
        }
        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var pcmFloat = false
        val left = FloatList()
        val right = FloatList()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        val maxFrames = MAX_SECONDS.toLong() * 192000

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val read = extractor.readSampleData(buf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        pcmFloat = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIdx >= 0 -> {
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && info.size > 0) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val ordered = buf.slice().order(ByteOrder.nativeOrder())
                            if (pcmFloat) {
                                val fb = ordered.asFloatBuffer()
                                var c = 0
                                while (fb.hasRemaining()) {
                                    val v = fb.get()
                                    when (c) {
                                        0 -> left.add(v)
                                        1 -> right.add(v)
                                    }
                                    c++; if (c >= channels) c = 0
                                }
                            } else {
                                val sb = ordered.asShortBuffer()
                                var c = 0
                                while (sb.hasRemaining()) {
                                    val v = sb.get() / 32768f
                                    when (c) {
                                        0 -> left.add(v)
                                        1 -> right.add(v)
                                    }
                                    c++; if (c >= channels) c = 0
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        if (left.size > maxFrames) outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            extractor.release()
        }

        val l = Resampler.resample(left.toArray(), sampleRate)
        val r = if (channels >= 2 && right.size > 0) Resampler.resample(right.toArray(), sampleRate) else l
        val n = minOf(l.size, r.size)
        return if (r === l) Decoded(l, l) else Decoded(l.copyOf(n), r.copyOf(n))
    }
}
