package com.beatforge.studio.audio

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Streaming 16-bit PCM WAV writer. */
class WavWriter(private val file: File, private val channels: Int, private val sampleRate: Int = SAMPLE_RATE) {
    private val out = BufferedOutputStream(FileOutputStream(file), 1 shl 16)
    private var dataBytes = 0L
    private var scratch = ByteArray(8192)

    init {
        out.write(ByteArray(44)) // header placeholder
    }

    /** Writes interleaved or mono float frames (already clipped to -1..1). */
    fun writeStereo(left: FloatArray, right: FloatArray, frames: Int) {
        val need = frames * 4
        if (scratch.size < need) scratch = ByteArray(need)
        var j = 0
        for (i in 0 until frames) {
            val l = toPcm(left[i]); val r = toPcm(right[i])
            scratch[j++] = (l and 0xFF).toByte(); scratch[j++] = ((l shr 8) and 0xFF).toByte()
            scratch[j++] = (r and 0xFF).toByte(); scratch[j++] = ((r shr 8) and 0xFF).toByte()
        }
        out.write(scratch, 0, need)
        dataBytes += need
    }

    fun writeMonoShorts(data: ShortArray, count: Int) {
        val need = count * 2
        if (scratch.size < need) scratch = ByteArray(need)
        var j = 0
        for (i in 0 until count) {
            val v = data[i].toInt()
            scratch[j++] = (v and 0xFF).toByte(); scratch[j++] = ((v shr 8) and 0xFF).toByte()
        }
        out.write(scratch, 0, need)
        dataBytes += need
    }

    fun close() {
        out.flush()
        out.close()
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header(dataBytes, channels, sampleRate))
        }
    }

    private fun toPcm(v: Float): Int {
        val c = if (v > 1f) 1f else if (v < -1f) -1f else v
        return (c * 32767f).toInt()
    }

    companion object {
        fun header(dataBytes: Long, channels: Int, sampleRate: Int): ByteArray {
            val bb = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            bb.put("RIFF".toByteArray(Charsets.US_ASCII))
            bb.putInt((36 + dataBytes).toInt())
            bb.put("WAVE".toByteArray(Charsets.US_ASCII))
            bb.put("fmt ".toByteArray(Charsets.US_ASCII))
            bb.putInt(16)
            bb.putShort(1)
            bb.putShort(channels.toShort())
            bb.putInt(sampleRate)
            bb.putInt(sampleRate * channels * 2)
            bb.putShort((channels * 2).toShort())
            bb.putShort(16)
            bb.put("data".toByteArray(Charsets.US_ASCII))
            bb.putInt(dataBytes.toInt())
            return bb.array()
        }
    }
}

/** Fast path reader for plain PCM WAV files (8/16/24/32-bit int and 32-bit float). */
object WavReader {
    class Pcm(val left: FloatArray, val right: FloatArray, val sampleRate: Int)

    fun read(file: File): Pcm? {
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        if (bytes.size < 44) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" || String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE") return null
        var pos = 12
        var format = 0; var channels = 0; var rate = 0; var bits = 0
        var dataStart = -1; var dataLen = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val len = bb.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                format = bb.getShort(body).toInt() and 0xFFFF
                channels = bb.getShort(body + 2).toInt()
                rate = bb.getInt(body + 4)
                bits = bb.getShort(body + 14).toInt()
                if (format == 0xFFFE && len >= 26) format = bb.getShort(body + 24).toInt() and 0xFFFF
            } else if (id == "data") {
                dataStart = body
                dataLen = minOf(len.toLong().coerceAtLeast(0), (bytes.size - body).toLong()).toInt()
                break
            }
            if (len < 0) return null
            pos = body + len + (len and 1)
        }
        if (dataStart < 0 || channels <= 0 || rate <= 0) return null
        if (format != 1 && format != 3) return null
        val bytesPer = bits / 8
        if (bytesPer <= 0) return null
        val frames = dataLen / (bytesPer * channels)
        val l = FloatArray(frames)
        val r = if (channels > 1) FloatArray(frames) else l
        for (f in 0 until frames) {
            val base = dataStart + f * bytesPer * channels
            l[f] = sampleAt(bb, base, bits, format)
            if (channels > 1) r[f] = sampleAt(bb, base + bytesPer, bits, format)
        }
        return Pcm(l, r, rate)
    }

    private fun sampleAt(bb: ByteBuffer, idx: Int, bits: Int, format: Int): Float = when {
        format == 3 && bits == 32 -> bb.getFloat(idx)
        bits == 16 -> bb.getShort(idx) / 32768f
        bits == 8 -> ((bb.get(idx).toInt() and 0xFF) - 128) / 128f
        bits == 24 -> {
            val v = (bb.get(idx).toInt() and 0xFF) or ((bb.get(idx + 1).toInt() and 0xFF) shl 8) or (bb.get(idx + 2).toInt() shl 16)
            v / 8388608f
        }
        bits == 32 -> bb.getInt(idx) / 2147483648f
        else -> 0f
    }
}

/** Linear-interpolation resampler into the engine rate. */
object Resampler {
    fun resample(input: FloatArray, fromRate: Int, toRate: Int = SAMPLE_RATE): FloatArray {
        if (fromRate == toRate || input.isEmpty()) return input
        val ratio = fromRate.toDouble() / toRate
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val src = i * ratio
            val i0 = src.toInt()
            val frac = (src - i0).toFloat()
            val a = input[minOf(i0, input.size - 1)]
            val b = input[minOf(i0 + 1, input.size - 1)]
            out[i] = a + (b - a) * frac
        }
        return out
    }
}
