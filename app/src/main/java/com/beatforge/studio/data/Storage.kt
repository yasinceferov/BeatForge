package com.beatforge.studio.data

import android.content.Context
import com.beatforge.studio.model.FxParams
import com.beatforge.studio.model.Preset
import com.beatforge.studio.model.ProjectSerializer
import com.beatforge.studio.model.Project
import com.beatforge.studio.model.SamplerParams
import com.beatforge.studio.model.SynthParams
import com.beatforge.studio.model.Waveform
import org.json.JSONArray
import java.io.File

/** Projects are stored as JSON files in filesDir/projects. */
class ProjectStorage(context: Context) {
    private val dir = File(context.filesDir, "projects").apply { mkdirs() }
    private val autosave = File(context.filesDir, "autosave.json")

    private fun fileFor(name: String) =
        File(dir, name.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim().ifEmpty { "Untitled" } + ".json")

    fun save(project: Project) {
        fileFor(project.name).writeText(ProjectSerializer.toJson(project))
    }

    fun load(name: String): Project? = runCatching {
        ProjectSerializer.fromJson(fileFor(name).readText())
    }.getOrNull()

    fun delete(name: String) { fileFor(name).delete() }

    fun list(): List<String> = (dir.listFiles() ?: emptyArray())
        .filter { it.extension == "json" }
        .sortedByDescending { it.lastModified() }
        .map { it.nameWithoutExtension }

    fun saveAutosave(project: Project) {
        runCatching { autosave.writeText(ProjectSerializer.toJson(project)) }
    }

    fun loadAutosave(): Project? = runCatching {
        if (autosave.exists()) ProjectSerializer.fromJson(autosave.readText()) else null
    }.getOrNull()
}

/** User presets in filesDir/presets.json + a few factory presets. */
class PresetStorage(context: Context) {
    private val file = File(context.filesDir, "presets.json")

    val factory: List<Preset> = listOf(
        Preset("Factory: Supersaw Lead",
            SynthParams(Waveform.SAW, 0.005f, 0.3f, 0.7f, 0.3f, 0.78f, 0.2f, 0.7f),
            SamplerParams(), FxParams(0.25f, 0.33f, 0.4f, 0.3f), builtIn = true),
        Preset("Factory: Sub Bass",
            SynthParams(Waveform.SINE, 0.003f, 0.2f, 0.85f, 0.1f, 0.35f, 0.1f, 0f, 0.95f),
            SamplerParams(), FxParams(), builtIn = true),
        Preset("Factory: Lush Pad",
            SynthParams(Waveform.TRIANGLE, 0.8f, 1.0f, 0.8f, 1.5f, 0.55f, 0.15f, 0.8f, 0.7f),
            SamplerParams(), FxParams(0.15f, 0.5f, 0.3f, 0.6f), builtIn = true),
        Preset("Factory: Reverse FX",
            SynthParams(), SamplerParams(sampleId = "builtin:openhat", pitch = -5, reverse = true, fadeIn = 20f),
            FxParams(0.3f, 0.25f, 0.5f, 0.5f), builtIn = true)
    )

    fun userPresets(): List<Preset> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        (0 until arr.length()).map { ProjectSerializer.presetFromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun all(): List<Preset> = factory + userPresets()

    fun save(preset: Preset) {
        val list = userPresets().filter { it.name != preset.name } + preset
        write(list)
    }

    fun delete(name: String) {
        write(userPresets().filter { it.name != name })
    }

    private fun write(list: List<Preset>) {
        val arr = JSONArray()
        list.forEach { arr.put(ProjectSerializer.presetToJson(it)) }
        file.writeText(arr.toString(2))
    }
}
