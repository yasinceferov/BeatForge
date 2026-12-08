package com.beatforge.studio.audio

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

data class SampleEntry(
    val id: String,
    val name: String,
    val category: SampleCategory,
    val file: File?
)

/** A folder or a sound inside the packs tree (filesDir/packs). */
data class PackNode(
    val name: String,
    val relPath: String,      // path relative to packsDir, '/'-separated
    val isDir: Boolean,
    val childCount: Int = 0
) {
    val sampleId: String get() = "pack:$relPath"
}

/** Result of a pack import. */
data class PackImportResult(val packName: String, val files: Int, val skipped: Int)

/**
 * Registry of all sounds: generated built-ins, imported user samples (filesDir/samples),
 * microphone recordings (filesDir/recordings) and sample packs (filesDir/packs/<pack>/...).
 * Decoded data is cached in memory; the audio thread only reads from the cache.
 */
class SampleLibrary(private val context: Context) {

    val samplesDir: File = File(context.filesDir, "samples").apply { mkdirs() }
    val recordingsDir: File = File(context.filesDir, "recordings").apply { mkdirs() }
    val packsDir: File = File(context.filesDir, "packs").apply { mkdirs() }

    private val cache = ConcurrentHashMap<String, Sample>()
    private val builtinEntries = mutableListOf<SampleEntry>()

    val metronomeHigh: FloatArray = DrumSynth.metronomeClick(true)
    val metronomeLow: FloatArray = DrumSynth.metronomeClick(false)

    companion object {
        val AUDIO_EXT = setOf("wav", "mp3", "ogg", "m4a", "aac", "flac", "opus", "3gp", "amr")
        private const val MAX_PACK_FILES = 5000

        fun isAudio(name: String): Boolean {
            val n = name.lowercase()
            if (n.startsWith(".") || n.startsWith("._")) return false
            return n.substringAfterLast('.', "") in AUDIO_EXT
        }

        fun safeName(s: String): String =
            s.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim('.', ' ').ifEmpty { "pack" }
    }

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
        SampleCategory.PACK -> emptyList()
    }

    private fun listDir(dir: File, prefix: String, cat: SampleCategory): List<SampleEntry> =
        (dir.listFiles() ?: emptyArray())
            .filter { it.isFile }
            .sortedByDescending { it.lastModified() }
            .map { SampleEntry(prefix + it.name, it.nameWithoutExtension, cat, it) }

    fun fileFor(id: String): File? = when {
        id.startsWith("user:") -> File(samplesDir, id.removePrefix("user:"))
        id.startsWith("rec:") -> File(recordingsDir, id.removePrefix("rec:"))
        id.startsWith("pack:") -> packFile(id.removePrefix("pack:"))
        else -> null
    }

    private fun packFile(rel: String): File? {
        val f = File(packsDir, rel)
        return if (isInside(packsDir, f)) f else null
    }

    private fun isInside(root: File, f: File): Boolean =
        f.canonicalPath.startsWith(root.canonicalPath + File.separator)

    fun categoryOf(id: String): SampleCategory = when {
        id.startsWith("rec:") -> SampleCategory.RECORDING
        id.startsWith("pack:") -> SampleCategory.PACK
        id.startsWith("builtin:") -> SampleCategory.BUILTIN
        else -> SampleCategory.USER
    }

    fun entryFor(id: String): SampleEntry {
        cache[id]?.let { return SampleEntry(id, it.name, it.category, fileFor(id)) }
        val f = fileFor(id)
        return SampleEntry(id, f?.nameWithoutExtension ?: id, categoryOf(id), f)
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
            Sample(id, f.nameWithoutExtension, d.left, d.right, categoryOf(id)).also { cache[id] = it }
        }.getOrNull()
    }

    private fun queryName(uri: Uri, fallback: String): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx)?.let { return it }
                }
            }
        }
        return fallback
    }

    private fun uniqueFile(dir: File, name: String): File {
        var target = File(dir, name)
        var n = 1
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "wav")
        while (target.exists()) { target = File(dir, "${base}_$n.$ext"); n++ }
        return target
    }

    /** Copies a document into filesDir/samples and decodes it. Returns the new sample id. */
    fun import(uri: Uri): String {
        val name = queryName(uri, "sample_${System.currentTimeMillis()}.wav")
        val target = uniqueFile(samplesDir, safeName(name))
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: throw IllegalStateException("Не удалось открыть файл")
        val id = "user:" + target.name
        if (load(id) == null) {
            target.delete()
            throw IllegalArgumentException("Формат не поддерживается: $name")
        }
        return id
    }

    // ============================== Packs ==============================

    private fun uniquePackDir(name: String): File {
        val base = safeName(name)
        var dir = File(packsDir, base)
        var n = 2
        while (dir.exists()) { dir = File(packsDir, "$base ($n)"); n++ }
        return dir
    }

    /**
     * Imports a whole .zip sample pack: every audio file is extracted (folders kept).
     * Protects against "zip slip" paths and tries UTF-8 then CP866 for file names.
     */
    fun importZip(uri: Uri, onProgress: (Int) -> Unit = {}): PackImportResult {
        val display = queryName(uri, "Pack.zip")
        val tmp = File(context.cacheDir, "import_${System.currentTimeMillis()}.zip")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { input.copyTo(it, 64 * 1024) }
            } ?: throw IllegalStateException("Не удалось открыть ZIP")
            val charsets = listOf(Charsets.UTF_8) +
                listOf("CP866", "IBM866", "windows-1251").mapNotNull { runCatching { Charset.forName(it) }.getOrNull() }
            var lastError: Throwable? = null
            for (cs in charsets) {
                val dir = uniquePackDir(display.substringBeforeLast('.').ifBlank { "Pack" })
                try {
                    return extractZip(tmp, cs, dir, onProgress)
                } catch (e: IllegalArgumentException) {
                    dir.deleteRecursively(); lastError = e
                } catch (e: java.util.zip.ZipException) {
                    dir.deleteRecursively(); lastError = e
                }
            }
            throw IllegalArgumentException("Не удалось прочитать ZIP: ${lastError?.message}")
        } finally {
            tmp.delete()
        }
    }

    private fun extractZip(zipFile: File, cs: Charset, dir: File, onProgress: (Int) -> Unit): PackImportResult {
        ZipFile(zipFile, cs).use { zip ->
            val entries = zip.entries().toList().filter { e ->
                !e.isDirectory && !e.name.contains("__MACOSX") && isAudio(e.name.substringAfterLast('/'))
            }
            if (entries.isEmpty()) throw IllegalStateException("В архиве нет аудиофайлов (wav/mp3/ogg/m4a/flac)")
            // Strip a common top folder ("MyPack/Kicks/..." -> "Kicks/...")
            val firstParts = entries.map { it.name.replace('\\', '/').trimStart('/').substringBefore('/', "") }
            val common = firstParts.first()
            val strip = common.isNotEmpty() && firstParts.all { it == common } &&
                entries.all { it.name.replace('\\', '/').trimStart('/').contains('/') }
            dir.mkdirs()
            var count = 0
            var skipped = 0
            for (e in entries.take(MAX_PACK_FILES)) {
                var path = e.name.replace('\\', '/').trimStart('/')
                if (strip) path = path.substringAfter('/')
                val clean = path.split('/').filter { it.isNotBlank() && it != "." && it != ".." }
                    .joinToString("/") { safeName(it) }
                if (clean.isEmpty()) { skipped++; continue }
                val out = File(dir, clean)
                if (!isInside(dir, out)) { skipped++; continue }
                out.parentFile?.mkdirs()
                zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it, 64 * 1024) } }
                count++
                if (count % 10 == 0) onProgress(count)
            }
            onProgress(count)
            return PackImportResult(dir.name, count, skipped + (entries.size - minOf(entries.size, MAX_PACK_FILES)))
        }
    }

    /** Imports every audio file of a folder picked with OpenDocumentTree (recursively). */
    fun importTree(treeUri: Uri, onProgress: (Int) -> Unit = {}): PackImportResult {
        val resolver = context.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        var rootName = "Folder"
        resolver.query(rootDoc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let { rootName = it }
        }
        val dir = uniquePackDir(rootName)
        dir.mkdirs()
        var count = 0
        var skipped = 0

        fun walk(docId: String, rel: String, depth: Int) {
            if (depth > 10 || count >= MAX_PACK_FILES) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val list = mutableListOf<Triple<String, String, String>>()
            resolver.query(children, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0)
                    if (docId != null) list += Triple(docId, c.getString(1) ?: "file", c.getString(2) ?: "")
                }
            }
            for ((id, name, mime) in list) {
                if (count >= MAX_PACK_FILES) return
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (!name.startsWith(".")) walk(id, if (rel.isEmpty()) safeName(name) else "$rel/${safeName(name)}", depth + 1)
                } else if (isAudio(name)) {
                    val out = File(dir, if (rel.isEmpty()) safeName(name) else "$rel/${safeName(name)}")
                    if (!isInside(dir, out)) { skipped++; continue }
                    out.parentFile?.mkdirs()
                    val ok = runCatching {
                        resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(treeUri, id))?.use { input ->
                            out.outputStream().use { input.copyTo(it, 64 * 1024) }
                        } != null
                    }.getOrDefault(false)
                    if (ok) { count++; if (count % 10 == 0) onProgress(count) } else { out.delete(); skipped++ }
                }
            }
        }
        walk(rootId, "", 0)
        onProgress(count)
        if (count == 0) {
            dir.deleteRecursively()
            throw IllegalStateException("В папке нет аудиофайлов (wav/mp3/ogg/m4a/flac)")
        }
        return PackImportResult(dir.name, count, skipped)
    }

    /** Lists a folder of the packs tree. Empty [rel] = list of packs. */
    fun listPackDir(rel: String): List<PackNode> {
        val dir = if (rel.isEmpty()) packsDir else File(packsDir, rel)
        if (rel.isNotEmpty() && !isInside(packsDir, dir)) return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        val dirs = files.filter { it.isDirectory }.sortedBy { it.name.lowercase() }.map { d ->
            val r = if (rel.isEmpty()) d.name else "$rel/${d.name}"
            PackNode(d.name, r, true, d.listFiles()?.count { it.isDirectory || isAudio(it.name) } ?: 0)
        }
        val sounds = files.filter { it.isFile && isAudio(it.name) }.sortedBy { it.name.lowercase() }.map { f ->
            PackNode(f.nameWithoutExtension, if (rel.isEmpty()) f.name else "$rel/${f.name}", false)
        }
        return dirs + sounds
    }

    /** All sounds inside a pack folder, recursively. */
    fun packSoundsRecursive(rel: String): List<PackNode> {
        val dir = File(packsDir, rel)
        if (!isInside(packsDir, dir) || !dir.isDirectory) return emptyList()
        val base = packsDir.canonicalPath + File.separator
        return dir.walkTopDown().maxDepth(10)
            .filter { it.isFile && isAudio(it.name) }
            .take(MAX_PACK_FILES)
            .map { f -> PackNode(f.nameWithoutExtension, f.canonicalPath.removePrefix(base).replace(File.separatorChar, '/'), false) }
            .sortedBy { it.relPath.lowercase() }
            .toList()
    }

    fun deletePackPath(rel: String) {
        val f = File(packsDir, rel)
        if (!isInside(packsDir, f)) return
        f.deleteRecursively()
        val prefix = "pack:$rel"
        cache.keys.filter { it == prefix || it.startsWith("$prefix/") }.forEach { cache.remove(it) }
    }

    fun packCount(): Int = packsDir.listFiles()?.count { it.isDirectory } ?: 0

    /**
     * Picks a sound for each drum row (Kick, Snare, Hat, Open Hat, Clap, 808) from a pack folder
     * by looking at file and folder names. Rows without a match are null.
     */
    fun autoDrumKit(rel: String): List<String?> {
        val sounds = packSoundsRecursive(rel)
        val result = arrayOfNulls<String>(6)
        fun has(s: String, vararg keys: String) = keys.any { k -> Regex("(^|[^a-z])$k").containsMatchIn(s) }
        for (n in sounds) {
            val s = n.relPath.lowercase().replace('_', ' ').replace('-', ' ')
            val row = when {
                has(s, "open", "ohh", "oh ", "opn") && has(s, "hat", "hh", "oh") -> 3
                has(s, "808", "sub", "bass") -> 5
                has(s, "kick", "kik", "bd", "bassdrum") -> 0
                has(s, "snare", "snr", "sd", "rim") -> 1
                has(s, "clap", "clp", "snap") -> 4
                has(s, "hat", "hh", "hihat", "chh", "cymbal", "shaker") -> 2
                else -> -1
            }
            if (row >= 0 && result[row] == null) result[row] = n.sampleId
        }
        return result.toList()
    }

    // ============================== Misc ==============================

    fun rename(id: String, newName: String): String? {
        val f = fileFor(id) ?: return null
        val clean = newName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (clean.isEmpty()) return null
        val ext = f.extension.ifEmpty { "wav" }
        val target = File(f.parentFile, "$clean.$ext")
        if (target.exists() || !f.renameTo(target)) return null
        val newId = when {
            id.startsWith("rec:") -> "rec:" + target.name
            id.startsWith("pack:") -> "pack:" + target.canonicalPath.removePrefix(packsDir.canonicalPath + File.separator).replace(File.separatorChar, '/')
            else -> "user:" + target.name
        }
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
