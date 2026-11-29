package com.beatforge.studio.audio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class SampleEntry(
    val id: String,
    val name: String,
    val category: SampleCategory,
    val file: File?
)

/**
 * Registry of all sounds: generated built-ins, imported user samples (filesDir/samples)
 * and microphone recordings (filesDir/recordings). Decoded data is cached in memory;
 * the audio thread only ever reads from the cache, never decodes.
 */
class SampleLibrary(private val context: Context) {

    val samplesDir: File = File(context.filesDir, "samples").apply { mkdirs() }
    val recordingsDir: File = File(context.filesDir, "recordings").apply { mkdirs() }

    private val cache = ConcurrentHashMap<String, Sample>()
    private val builtinEntries = mutableListOf<SampleEntry>()

    val metronomeHigh: FloatArray = DrumSynth.metronomeClick(true)
    val metronomeLow: FloatArray = DrumSynth.metronomeClick(false)

    init {
        val defs = listOf(
            Triple("builtin:kick", "Kick") { DrumSynth.kick() },
            Triple("builtin:snare", "Snare") { DrumSynth.snare() },
            Triple("builtin:hat", "Closed Hi-Hat") { DrumSynth.closedHat() },
            Triple("builtin:openhat", "Open Hi-Hat") { DrumSynth.openHat() },
            Triple("builtin:clap", "Clap") { DrumSynth.clap() },
            Triple("builtin:808", "808 Bass") { DrumSynth.bass808() },
            Triple("builtin:saw", "Saw Stab (synth)") { DrumSynth.synthTone(0) },
            Triple("builtin:square", "Square Pluck (synth)") { DrumSynth.synthTone(1) },
            Triple("builtin:bell", "Sine Bell (synth)") { DrumSynth.synthTone(2) },
            Triple("builtin:tri", "Triangle Lead (synth)") { DrumSynth.synthTone(3) }
        )
        for ((id, name, gen) in defs) {
            val data = gen()
            cache[id] = Sample(id, name, data, data, SampleCategory.BUILTIN)
            builtinEntries += SampleEntry(id, name, SampleCategory.BUILTIN, null)
        }
    }

    /** Non-blocking lookup for the audio thread. */
    fun cached(id: String?): Sample? = if (id == null) null else cache[id]

    fun entries(category: SampleCategory): List<SampleEntry> = when (category) {
        SampleCategory.BUILTIN -> builtinEntries.toList()
        SampleCategory.USER -> listDir(samplesDir, "user:", SampleCategory.USER)
        SampleCategory.RECORDING -> listDir(recordingsDir, "rec:", SampleCategory.RECORDING)
    }

    private fun listDir(dir: File, prefix: String, cat: SampleCategory): List<SampleEntry> =
        (dir.listFiles() ?: emptyArray())
            .filter { it.isFile }
            .sortedByDescending { it.lastModified() }
            .map { SampleEntry(prefix + it.name, it.nameWithoutExtension, cat, it) }

    fun fileFor(id: String): File? = when {
        id.startsWith("user:") -> File(samplesDir, id.removePrefix("user:"))
        id.startsWith("rec:") -> File(recordingsDir, id.removePrefix("rec:"))
        else -> null
    }

    fun displayName(id: String?): String {
        if (id == null) return "— нет —"
        cache[id]?.let { return it.name }
        return fileFor(id)?.nameWithoutExtension ?: id
    }

    /** Blocking decode (call from a background thread). */
    fun load(id: String?): Sample? {
        if (id == null) return null
        cache[id]?.let { return it }
        val f = fileFor(id) ?: return null
        if (!f.exists()) return null
        return runCatching {
            val d = AudioDecoder.decode(f)
            val cat = if (id.startsWith("rec:")) SampleCategory.RECORDING else SampleCategory.USER
            Sample(id, f.nameWithoutExtension, d.left, d.right, cat).also { cache[id] = it }
        }.getOrNull()
    }

    /** Copies a document into filesDir/samples and decodes it. Returns the new sample id. */
    fun import(uri: Uri): String {
        val resolver = context.contentResolver
        var name = "sample_${System.currentTimeMillis()}"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx)?.let { name = it }
            }
        }
        val safe = name.replace(Regex("[^A-Za-z0-9._\\-а-яА-ЯёЁ ]"), "_")
        var target = File(samplesDir, safe)
        var n = 1
        while (target.exists()) {
            target = File(samplesDir, "${safe.substringBeforeLast('.')}_$n.${safe.substringAfterLast('.', "wav")}")
            n++
        }
        resolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: throw IllegalStateException("Cannot open file")
        val id = "user:" + target.name
        if (load(id) == null) {
            target.delete()
            throw IllegalArgumentException("Формат не поддерживается")
        }
        return id
    }

    fun rename(id: String, newName: String): String? {
        val f = fileFor(id) ?: return null
        val clean = newName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (clean.isEmpty()) return null
        val ext = f.extension.ifEmpty { "wav" }
        val target = File(f.parentFile, "$clean.$ext")
        if (target.exists() || !f.renameTo(target)) return null
        val newId = (if (id.startsWith("rec:")) "rec:" else "user:") + target.name
        cache.remove(id)?.let { old ->
            cache[newId] = Sample(newId, clean, old.left, old.right, old.category)
        }
        return newId
    }

    fun delete(id: String) {
        fileFor(id)?.delete()
        cache.remove(id)
    }

    /** Registers a freshly recorded file and caches its PCM. */
    fun registerRecording(file: File, pcm: FloatArray): String {
        val id = "rec:" + file.name
        cache[id] = Sample(id, file.nameWithoutExtension, pcm, pcm, SampleCategory.RECORDING)
        return id
    }
}
