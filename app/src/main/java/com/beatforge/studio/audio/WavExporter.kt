package com.beatforge.studio.audio

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.beatforge.studio.model.Project
import java.io.File

data class ExportResult(val uri: Uri, val location: String)

/** Offline bounce of the whole song into a 16-bit stereo WAV in Music/BeatForge. */
object WavExporter {

    private const val TAIL_SECONDS = 2.5

    fun export(context: Context, project: Project, library: SampleLibrary, onProgress: (Float) -> Unit): ExportResult {
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_\\-а-яА-ЯёЁ ]"), "_").trim().ifEmpty { "BeatForge" }
        val fileName = "${safeName}_${System.currentTimeMillis() / 1000}.wav"
        val tmp = File(context.cacheDir, fileName)

        val renderer = MixRenderer(library, offline = true)
        renderer.project = project
        renderer.startAt(0.0)
        val spStep = SAMPLE_RATE * 60.0 / project.bpm / 4.0
        val total = (project.lengthSteps * spStep + TAIL_SECONDS * SAMPLE_RATE).toLong()
        val block = 4096
        val l = FloatArray(block)
        val r = FloatArray(block)
        val writer = WavWriter(tmp, 2)
        try {
            var done = 0L
            var lastReport = -1
            while (done < total) {
                val n = minOf(block.toLong(), total - done).toInt()
                renderer.render(l, r, n)
                writer.writeStereo(l, r, n)
                done += n
                val pct = (done * 100 / total).toInt()
                if (pct != lastReport) { lastReport = pct; onProgress(done.toFloat() / total * 0.95f) }
            }
        } finally {
            writer.close()
        }

        val result = publish(context, tmp, fileName)
        tmp.delete()
        onProgress(1f)
        return result
    }

    private fun publish(context: Context, src: File, fileName: String): ExportResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/BeatForge")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values)
                ?: run {
                    // Fallback to Downloads collection
                    val dl = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BeatForge")
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), dl)
                }
                ?: throw IllegalStateException("MediaStore insert failed")
            resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("Cannot write to MediaStore")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return ExportResult(uri, "Music/BeatForge/$fileName")
        } else {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
            @Suppress("DEPRECATION")
            val dir = if (granted)
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "BeatForge")
            else
                File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir, "BeatForge")
            dir.mkdirs()
            val target = File(dir, fileName)
            src.copyTo(target, overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("audio/wav"), null)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", target)
            return ExportResult(uri, target.absolutePath)
        }
    }
}
