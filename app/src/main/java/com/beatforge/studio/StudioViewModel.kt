package com.beatforge.studio

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.beatforge.studio.audio.AudioEngine
import com.beatforge.studio.audio.ExportResult
import com.beatforge.studio.audio.MicRecorder
import com.beatforge.studio.audio.Sample
import com.beatforge.studio.audio.SampleCategory
import com.beatforge.studio.audio.SampleEntry
import com.beatforge.studio.audio.SampleLibrary
import com.beatforge.studio.audio.WavExporter
import com.beatforge.studio.data.PresetStorage
import com.beatforge.studio.data.ProjectStorage
import com.beatforge.studio.model.Clip
import com.beatforge.studio.model.DemoProjects
import com.beatforge.studio.model.DrumRows
import com.beatforge.studio.model.Ids
import com.beatforge.studio.model.Note
import com.beatforge.studio.model.Preset
import com.beatforge.studio.model.Project
import com.beatforge.studio.model.STEPS_PER_BAR
import com.beatforge.studio.model.Track
import com.beatforge.studio.model.TrackType
import com.beatforge.studio.model.defaultTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen(val title: String) { PLAYLIST("Плейлист"), PIANO("Пиано-ролл"), RACK("Рэк / FX"), BROWSER("Звуки") }

class StudioViewModel(app: Application) : AndroidViewModel(app) {

    val library = SampleLibrary(app)
    val engine = AudioEngine(library)
    private val projectStorage = ProjectStorage(app)
    private val presetStorage = PresetStorage(app)
    private val recorder = MicRecorder()

    // ---------- Project state ----------
    var project by mutableStateOf(Project())
        private set
    private val undoStack = ArrayDeque<Project>()
    var canUndo by mutableStateOf(false)
        private set

    var selectedTrackId by mutableStateOf<Long?>(null)
    var selectedClipId by mutableStateOf<Long?>(null)
    var editingClipId by mutableStateOf<Long?>(null)
    var selectedNoteIndex by mutableIntStateOf(-1)
    var screen by mutableStateOf(Screen.PLAYLIST)
    var snap by mutableIntStateOf(4)            // steps: 4 = 1/4, 2 = 1/8, 1 = 1/16
    var noteLength by mutableIntStateOf(2)      // default piano roll note length (steps)
    var drumMode by mutableStateOf(false)
    var drumRowSelected by mutableIntStateOf(0)

    // ---------- Transport ----------
    var isPlaying by mutableStateOf(false)
        private set
    var position by mutableDoubleStateOf(0.0)
        private set
    var metronome by mutableStateOf(false)
        private set
    var masterLevelL by mutableFloatStateOf(0f)
        private set
    var masterLevelR by mutableFloatStateOf(0f)
        private set
    var levelTick by mutableIntStateOf(0)
        private set

    // ---------- Messages / export ----------
    var message by mutableStateOf<String?>(null)
    var exportProgress by mutableStateOf<Float?>(null)
        private set
    var exportResult by mutableStateOf<ExportResult?>(null)

    // ---------- Browser / recorder / presets ----------
    var browserTab by mutableStateOf(SampleCategory.BUILTIN)
    var builtinEntries by mutableStateOf(library.entries(SampleCategory.BUILTIN))
        private set
    var userEntries by mutableStateOf<List<SampleEntry>>(emptyList())
        private set
    var recEntries by mutableStateOf<List<SampleEntry>>(emptyList())
        private set
    var selectedEntry by mutableStateOf<SampleEntry?>(null)
    var selectedSample by mutableStateOf<Sample?>(null)
        private set
    var isRecording by mutableStateOf(false)
        private set
    var recLevel by mutableFloatStateOf(0f)
        private set
    var recSeconds by mutableFloatStateOf(0f)
        private set
    var presets by mutableStateOf<List<Preset>>(emptyList())
        private set
    var savedProjects by mutableStateOf<List<String>>(emptyList())
        private set

    // ---------- FL-style add dialog, keyboard, packs ----------
    var addDialogOpen by mutableStateOf(false)
    var keyboardOpen by mutableStateOf(false)
    var keyboardOctave by mutableIntStateOf(3)     // lowest C shown = (octave + 1) * 12
    var recordArmed by mutableStateOf(false)
    var packPath by mutableStateOf("")
        private set
    var packNodes by mutableStateOf<List<com.beatforge.studio.audio.PackNode>>(emptyList())
        private set
    var packBusy by mutableStateOf<String?>(null)
        private set

    init {
        val initial = projectStorage.loadAutosave() ?: DemoProjects.trap()
        applyProject(initial, resetUndo = true)
        engine.start()
        refreshLists()
        viewModelScope.launch {
            while (isActive) {
                isPlaying = engine.isPlaying
                position = engine.positionSteps
                masterLevelL = engine.masterPeakL
                masterLevelR = engine.masterPeakR
                levelTick++
                if (isRecording) {
                    recLevel = recorder.level
                    recSeconds = recorder.recordedFrames / 44100f
                }
                delay(16)
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(20_000)
                val p = project
                withContext(Dispatchers.IO) { projectStorage.saveAutosave(p) }
            }
        }
    }

    // ================= Project editing =================

    private fun applyProject(p: Project, resetUndo: Boolean = false) {
        project = p
        engine.setProject(p)
        if (resetUndo) { undoStack.clear(); canUndo = false }
        if (selectedTrackId == null || p.tracks.none { it.id == selectedTrackId }) selectedTrackId = p.tracks.firstOrNull()?.id
        if (resetUndo) preloadSamples(p)
    }

    /** Push the current state to the undo stack (call once at the start of a gesture). */
    fun beginEdit() {
        undoStack.addLast(project)
        while (undoStack.size > 60) undoStack.removeFirst()
        canUndo = true
    }

    fun update(push: Boolean = true, f: (Project) -> Project) {
        if (push) beginEdit()
        applyProject(f(project))
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        applyProject(prev)
        canUndo = undoStack.isNotEmpty()
    }

    fun updateTrack(id: Long, push: Boolean = true, f: (Track) -> Track) =
        update(push) { p -> p.copy(tracks = p.tracks.map { if (it.id == id) f(it) else it }) }

    fun updateClip(trackId: Long, clipId: Long, push: Boolean = true, f: (Clip) -> Clip) =
        updateTrack(trackId, push) { t -> t.copy(clips = t.clips.map { if (it.id == clipId) f(it) else it }) }

    val selectedTrack: Track? get() = project.tracks.firstOrNull { it.id == selectedTrackId }

    fun findClip(clipId: Long?): Pair<Track, Clip>? {
        if (clipId == null) return null
        for (t in project.tracks) t.clips.firstOrNull { it.id == clipId }?.let { return t to it }
        return null
    }

    fun setBpm(bpm: Int) = update { it.copy(bpm = bpm.coerceIn(60, 200)) }
    fun setBpmLive(bpm: Int) = update(push = false) { it.copy(bpm = bpm.coerceIn(60, 200)) }
    fun setMasterVolume(v: Float) = update(push = false) { it.copy(masterVolume = v) }
    fun toggleLoop() = update { it.copy(loopEnabled = !it.loopEnabled) }
    fun setLoopRange(startBar: Int, endBar: Int) = update(push = false) {
        val s = startBar.coerceAtLeast(0)
        it.copy(loopStartBar = s, loopEndBar = endBar.coerceAtLeast(s + 1), loopEnabled = true)
    }

    fun addTrack(type: TrackType) {
        val t = defaultTrack(type, project.tracks.size)
        val name = "${t.name} ${project.tracks.count { it.type == type } + 1}"
        update { it.copy(tracks = it.tracks + t.copy(name = name)) }
        selectedTrackId = t.id
    }

    fun deleteTrack(id: Long) {
        update { p -> p.copy(tracks = p.tracks.filter { it.id != id }) }
        if (selectedTrackId == id) selectedTrackId = project.tracks.firstOrNull()?.id
    }

    fun renameTrack(id: Long, name: String) = updateTrack(id) { it.copy(name = name.ifBlank { it.name }) }
    fun toggleMute(id: Long) = updateTrack(id) { it.copy(mute = !it.mute) }
    fun toggleSolo(id: Long) = updateTrack(id) { it.copy(solo = !it.solo) }
    fun setTrackVolume(id: Long, v: Float) = updateTrack(id, push = false) { it.copy(volume = v) }
    fun setTrackPan(id: Long, v: Float) = updateTrack(id, push = false) { it.copy(pan = v) }

    // ---------- Clips ----------

    fun createClip(trackId: Long, step: Int) {
        val track = project.tracks.firstOrNull { it.id == trackId } ?: return
        val start = (step / snap) * snap
        val len = STEPS_PER_BAR
        if (track.clips.any { start < it.end && start + 1 > it.start }) return
        val c = Clip(Ids.next(), start, len)
        updateTrack(trackId) { it.copy(clips = it.clips + c) }
        selectedTrackId = trackId
        selectedClipId = c.id
    }

    fun deleteSelectedClip() {
        val (t, c) = findClip(selectedClipId) ?: return
        updateTrack(t.id) { tr -> tr.copy(clips = tr.clips.filter { it.id != c.id }) }
        if (editingClipId == c.id) editingClipId = null
        selectedClipId = null
    }

    fun duplicateSelectedClip() {
        val (t, c) = findClip(selectedClipId) ?: return
        val copy = c.copy(id = Ids.next(), start = c.end)
        updateTrack(t.id) { it.copy(clips = it.clips + copy) }
        selectedClipId = copy.id
    }

    fun openEditor(clipId: Long) {
        val (t, _) = findClip(clipId) ?: return
        editingClipId = clipId
        selectedClipId = clipId
        selectedTrackId = t.id
        drumMode = t.type == TrackType.DRUMS
        selectedNoteIndex = -1
        screen = Screen.PIANO
    }

    /** Clip currently shown in the editor (creates one if the track has none). */
    fun ensureEditingClip(): Pair<Track, Clip>? {
        findClip(editingClipId)?.let { return it }
        findClip(selectedClipId)?.let { editingClipId = it.second.id; return it }
        val t = selectedTrack ?: project.tracks.firstOrNull() ?: return null
        val existing = t.clips.minByOrNull { it.start }
        if (existing != null) { editingClipId = existing.id; return t to existing }
        val c = Clip(Ids.next(), 0, STEPS_PER_BAR)
        updateTrack(t.id) { it.copy(clips = it.clips + c) }
        editingClipId = c.id
        return findClip(c.id)
    }

    // ---------- Notes ----------

    fun addNote(trackId: Long, clipId: Long, note: Note) {
        updateClip(trackId, clipId) { it.copy(notes = it.notes + note) }
        selectedNoteIndex = (findClip(clipId)?.second?.notes?.size ?: 1) - 1
    }

    fun removeNote(trackId: Long, clipId: Long, index: Int) {
        updateClip(trackId, clipId) { c -> c.copy(notes = c.notes.filterIndexed { i, _ -> i != index }) }
        selectedNoteIndex = -1
    }

    fun setNote(trackId: Long, clipId: Long, index: Int, note: Note, push: Boolean) {
        updateClip(trackId, clipId, push) { c ->
            c.copy(notes = c.notes.mapIndexed { i, n -> if (i == index) note else n })
        }
    }

    fun toggleDrumStep(trackId: Long, clipId: Long, row: Int, step: Int) {
        val c = findClip(clipId)?.second ?: return
        val idx = c.notes.indexOfFirst { it.pitch == row && it.start == step }
        if (idx >= 0) removeNote(trackId, clipId, idx)
        else addNote(trackId, clipId, Note(row, step, 1, 0.8f))
        drumRowSelected = row
    }

    fun setClipLength(trackId: Long, clipId: Long, length: Int) =
        updateClip(trackId, clipId) { it.copy(length = length.coerceIn(4, 256)) }

    // ---------- Transport ----------

    fun togglePlay() { if (engine.isPlaying) engine.pause() else engine.play() }
    fun stop() = engine.stop()
    fun seek(step: Double) = engine.seek(step)
    fun toggleMetronome() { metronome = !metronome; engine.setMetronome(metronome) }

    fun previewNote(track: Track, pitch: Int) = engine.previewNote(track, pitch)
    fun previewNoteOff(pitch: Int) = engine.previewNoteOff(pitch)

    /** Short audition of a note (used when placing notes on the grid). */
    fun previewShort(track: Track, pitch: Int) {
        engine.previewNote(track, pitch)
        viewModelScope.launch {
            delay(220)
            engine.previewNoteOff(pitch)
        }
    }

    // ---------- Projects ----------

    fun refreshLists() {
        viewModelScope.launch(Dispatchers.IO) {
            val u = library.entries(SampleCategory.USER)
            val r = library.entries(SampleCategory.RECORDING)
            val pr = presetStorage.all()
            val sp = projectStorage.list()
            withContext(Dispatchers.Main) {
                userEntries = u; recEntries = r; presets = pr; savedProjects = sp
                builtinEntries = library.entries(SampleCategory.BUILTIN)
            }
        }
        refreshPacks()
    }

    fun saveProject(name: String) {
        val p = project.copy(name = name.ifBlank { project.name })
        project = p
        engine.setProject(p)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { projectStorage.save(p) }
                .onSuccess { withContext(Dispatchers.Main) { message = "Проект «${p.name}» сохранён"; refreshLists() } }
                .onFailure { withContext(Dispatchers.Main) { message = "Ошибка сохранения: ${it.message}" } }
        }
    }

    fun loadProject(name: String) {
        engine.stop()
        val demo = DemoProjects.byName(name)
        if (demo != null) {
            selectedTrackId = null; selectedClipId = null; editingClipId = null
            applyProject(demo, resetUndo = true)
            message = "Загружен: $name"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val p = projectStorage.load(name)
            withContext(Dispatchers.Main) {
                if (p == null) message = "Не удалось открыть проект"
                else {
                    selectedTrackId = null; selectedClipId = null; editingClipId = null
                    applyProject(p, resetUndo = true)
                    message = "Загружен: ${p.name}"
                }
            }
        }
    }

    fun deleteProject(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            projectStorage.delete(name)
            withContext(Dispatchers.Main) { refreshLists() }
        }
    }

    fun newProject() {
        engine.stop()
        selectedTrackId = null; selectedClipId = null; editingClipId = null
        val drums = defaultTrack(TrackType.DRUMS, 0)
        val lead = defaultTrack(TrackType.SYNTH_LEAD, 1)
        applyProject(Project(name = "Новый проект", bpm = 120, tracks = listOf(drums, lead)), resetUndo = true)
    }

    fun autosave() {
        val p = project
        viewModelScope.launch(Dispatchers.IO) { projectStorage.saveAutosave(p) }
    }

    private fun preloadSamples(p: Project) {
        val ids = p.tracks.flatMap { listOf(it.sampler.sampleId) + it.drumSamples }.filterNotNull().toSet()
        viewModelScope.launch(Dispatchers.IO) { ids.forEach { library.load(it) } }
    }

    // ---------- Export ----------

    fun exportWav() {
        if (exportProgress != null) return
        val p = project
        exportProgress = 0f
        viewModelScope.launch(Dispatchers.Default) {
            val result = runCatching {
                p.tracks.flatMap { listOf(it.sampler.sampleId) + it.drumSamples }.filterNotNull().toSet()
                    .forEach { library.load(it) }
                WavExporter.export(getApplication(), p, library) { pr ->
                    viewModelScope.launch(Dispatchers.Main) { if (exportProgress != null) exportProgress = pr }
                }
            }
            withContext(Dispatchers.Main) {
                exportProgress = null
                result.onSuccess { exportResult = it }
                    .onFailure { message = "Ошибка экспорта: ${it.message}" }
            }
        }
    }

    // ---------- Sample browser ----------

    fun selectEntry(e: SampleEntry, preview: Boolean = true) {
        selectedEntry = e
        viewModelScope.launch(Dispatchers.IO) {
            val s = library.load(e.id)
            withContext(Dispatchers.Main) {
                if (selectedEntry?.id == e.id) selectedSample = s
                if (s == null) message = "Не удалось декодировать звук"
                else if (preview) engine.previewSample(s)
            }
        }
    }

    fun previewSelected() {
        val s = selectedSample ?: return
        engine.previewSample(s)
    }

    fun stopPreview() = engine.stopPreview()

    fun importSample(uri: Uri) {
        message = "Импорт…"
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching { library.import(uri) }
            withContext(Dispatchers.Main) {
                r.onSuccess { id ->
                    message = "Звук импортирован"
                    browserTab = SampleCategory.USER
                    refreshLists()
                    val f = library.fileFor(id)
                    selectEntry(SampleEntry(id, f?.nameWithoutExtension ?: id, SampleCategory.USER, f), preview = false)
                }.onFailure { message = "Ошибка импорта: ${it.message}" }
            }
        }
    }

    /** Assigns the browser sound to the selected Sampler track, or creates a new Sampler track. */
    fun addSelectedToSampler() {
        val e = selectedEntry ?: return
        val t = selectedTrack
        if (t != null && t.type == TrackType.SAMPLER) {
            updateTrack(t.id) { it.copy(sampler = it.sampler.copy(sampleId = e.id, start = 0f, end = 1f)) }
            message = "Звук назначен на «${t.name}»"
        } else {
            val nt = defaultTrack(TrackType.SAMPLER, project.tracks.size)
            val named = nt.copy(name = e.name.take(14), sampler = nt.sampler.copy(sampleId = e.id))
            update { it.copy(tracks = it.tracks + named) }
            selectedTrackId = named.id
            message = "Создана дорожка «${named.name}»"
        }
        viewModelScope.launch(Dispatchers.IO) { library.load(e.id) }
    }

    fun assignDrumRow(trackId: Long, row: Int, sampleId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            library.load(sampleId)
            withContext(Dispatchers.Main) {
                updateTrack(trackId) { t ->
                    t.copy(drumSamples = t.drumSamples.mapIndexed { i, s -> if (i == row) sampleId else s })
                }
            }
        }
    }

    fun renameEntry(e: SampleEntry, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val newId = library.rename(e.id, newName)
            withContext(Dispatchers.Main) {
                if (newId == null) { message = "Не удалось переименовать"; return@withContext }
                update { p ->
                    p.copy(tracks = p.tracks.map { t ->
                        t.copy(
                            sampler = if (t.sampler.sampleId == e.id) t.sampler.copy(sampleId = newId) else t.sampler,
                            drumSamples = t.drumSamples.map { if (it == e.id) newId else it }
                        )
                    })
                }
                selectedEntry = null; selectedSample = null
                refreshLists()
            }
        }
    }

    fun deleteEntry(e: SampleEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            library.delete(e.id)
            withContext(Dispatchers.Main) {
                if (selectedEntry?.id == e.id) { selectedEntry = null; selectedSample = null }
                refreshLists()
            }
        }
    }

    // ---------- Recording ----------

    fun startRecording() {
        if (isRecording) return
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val f = File(library.recordingsDir, "rec_$stamp.wav")
        runCatching { recorder.start(f) }
            .onSuccess { isRecording = true; recSeconds = 0f }
            .onFailure { message = "Запись не удалась: ${it.message}" }
    }

    fun stopRecording() {
        if (!isRecording) return
        isRecording = false
        recLevel = 0f
        viewModelScope.launch(Dispatchers.IO) {
            val res = recorder.stop()
            withContext(Dispatchers.Main) {
                if (res != null) {
                    val (file, pcm) = res
                    val id = library.registerRecording(file, pcm)
                    browserTab = SampleCategory.RECORDING
                    refreshLists()
                    val entry = SampleEntry(id, file.nameWithoutExtension, SampleCategory.RECORDING, file)
                    selectedEntry = entry
                    selectedSample = library.cached(id)
                    message = "Запись сохранена: ${file.nameWithoutExtension}"
                }
            }
        }
    }

    // ---------- Sample packs (ZIP / folders / multiple files) ----------

    fun openPackDir(rel: String) {
        packPath = rel
        refreshPacks()
    }

    fun packUp() {
        openPackDir(if (packPath.contains('/')) packPath.substringBeforeLast('/') else "")
    }

    fun refreshPacks() {
        val rel = packPath
        viewModelScope.launch(Dispatchers.IO) {
            val nodes = library.listPackDir(rel)
            withContext(Dispatchers.Main) { if (packPath == rel) packNodes = nodes }
        }
    }

    private fun runPackImport(title: String, block: ((Int) -> Unit) -> com.beatforge.studio.audio.PackImportResult) {
        if (packBusy != null) return
        packBusy = "$title…"
        viewModelScope.launch(Dispatchers.IO) {
            val r = runCatching {
                block { n -> viewModelScope.launch(Dispatchers.Main) { packBusy = "$title… $n файлов" } }
            }
            withContext(Dispatchers.Main) {
                packBusy = null
                r.onSuccess { res ->
                    browserTab = SampleCategory.PACK
                    packPath = res.packName
                    refreshPacks()
                    message = "Пак «${res.packName}»: ${res.files} звуков" + if (res.skipped > 0) " (пропущено ${res.skipped})" else ""
                }.onFailure { message = "Ошибка импорта: ${it.message}" }
            }
        }
    }

    fun importZipPack(uri: Uri) = runPackImport("Распаковка ZIP") { p -> library.importZip(uri, p) }
    fun importFolderPack(uri: Uri) = runPackImport("Копирование папки") { p -> library.importTree(uri, p) }

    fun importManySamples(uris: List<Uri>) {
        if (uris.isEmpty() || packBusy != null) return
        if (uris.size == 1) { importSample(uris[0]); return }
        packBusy = "Импорт 0 / ${uris.size}"
        viewModelScope.launch(Dispatchers.IO) {
            var ok = 0
            var fail = 0
            uris.forEachIndexed { i, u ->
                if (runCatching { library.import(u) }.isSuccess) ok++ else fail++
                withContext(Dispatchers.Main) { packBusy = "Импорт ${i + 1} / ${uris.size}" }
            }
            withContext(Dispatchers.Main) {
                packBusy = null
                browserTab = SampleCategory.USER
                refreshLists()
                message = "Импортировано: $ok" + if (fail > 0) ", ошибок: $fail" else ""
            }
        }
    }

    fun selectPackSound(node: com.beatforge.studio.audio.PackNode) {
        selectEntry(library.entryFor(node.sampleId), preview = true)
    }

    /** REC button: arms note recording and starts playback if it is stopped. */
    fun toggleRecordArm() {
        recordArmed = !recordArmed
        if (recordArmed && !engine.isPlaying) engine.play()
        message = if (recordArmed) "REC: играйте — ноты запишутся в клип" else "REC выключен"
    }

    fun cycleKeyboardTrack(dir: Int) {
        val ts = project.tracks
        if (ts.isEmpty()) return
        val i = ts.indexOfFirst { it.id == keyboardTrack?.id }.coerceAtLeast(0)
        selectedTrackId = ts[(i + dir + ts.size) % ts.size].id
    }

    fun deletePackPath(rel: String) {
        viewModelScope.launch(Dispatchers.IO) {
            library.deletePackPath(rel)
            withContext(Dispatchers.Main) {
                if (packPath == rel || packPath.startsWith("$rel/")) packPath = rel.substringBeforeLast('/', "")
                refreshPacks()
            }
        }
    }

    /** Creates a new Drum Kit track whose rows are auto-picked from a pack folder. */
    fun drumKitFromFolder(rel: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val picks = library.autoDrumKit(rel)
            val found = picks.count { it != null }
            picks.filterNotNull().forEach { library.load(it) }
            withContext(Dispatchers.Main) {
                if (found == 0) { message = "Не нашёл kick/snare/hat/clap/808 в названиях файлов"; return@withContext }
                val base = defaultTrack(TrackType.DRUMS, project.tracks.size)
                val t = base.copy(
                    name = rel.substringAfterLast('/').take(14),
                    drumSamples = DrumRows.defaultSamples.mapIndexed { i, d -> picks.getOrNull(i) ?: d }
                )
                update { it.copy(tracks = it.tracks + t) }
                selectedTrackId = t.id
                addDialogOpen = false
                message = "Драм-кит «${t.name}»: найдено $found из ${DrumRows.COUNT} звуков"
            }
        }
    }

    /** FL-style "add sample as instrument": a new Sampler track playable chromatically. */
    fun addSampleInstrument(sampleId: String, name: String) {
        val nt = defaultTrack(TrackType.SAMPLER, project.tracks.size)
        val t = nt.copy(name = name.take(14), sampler = nt.sampler.copy(sampleId = sampleId))
        update { it.copy(tracks = it.tracks + t) }
        selectedTrackId = t.id
        addDialogOpen = false
        keyboardOpen = true
        viewModelScope.launch(Dispatchers.IO) { library.load(sampleId) }
        message = "«${t.name}» — играйте на клавиатуре"
    }

    fun addInstrument(type: TrackType) {
        addTrack(type)
        addDialogOpen = false
        keyboardOpen = true
    }

    /** Preview any sound by id (used by pickers). */
    fun previewId(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val s = library.load(id)
            withContext(Dispatchers.Main) {
                if (s == null) message = "Не удалось декодировать звук" else engine.previewSample(s)
            }
        }
    }

    // ---------- Live keyboard + note recording ----------

    private class Pending(val trackId: Long, val clipId: Long, val startPos: Double, val clipStep: Int)
    private val pendingNotes = HashMap<Int, Pending>()

    val keyboardTrack: Track? get() = selectedTrack ?: project.tracks.firstOrNull()

    fun liveNoteOn(pitch: Int, velocity: Float = 0.85f) {
        val t = keyboardTrack ?: return
        engine.previewNote(t, pitch, velocity)
        if (!(recordArmed && engine.isPlaying)) return
        val pos = engine.positionSteps
        val step = pos.toInt()
        var clip = t.clips.firstOrNull { step >= it.start && step < it.end }
        if (clip == null) {
            val start = (step / STEPS_PER_BAR) * STEPS_PER_BAR
            if (t.clips.any { start < it.end && start + STEPS_PER_BAR > it.start }) return
            clip = Clip(Ids.next(), start, STEPS_PER_BAR)
            val c = clip
            updateTrack(t.id) { it.copy(clips = it.clips + c) }
        }
        val inClip = Math.round(pos - clip.start).toInt().coerceIn(0, clip.length - 1)
        pendingNotes[pitch] = Pending(t.id, clip.id, pos, inClip)
    }

    fun liveNoteOff(pitch: Int) {
        engine.previewNoteOff(pitch)
        val p = pendingNotes.remove(pitch) ?: return
        val pos = engine.positionSteps
        var len = Math.round(pos - p.startPos).toInt()
        if (len <= 0) len = 1 // loop wrapped or very short tap
        val (_, clip) = findClip(p.clipId) ?: return
        val maxLen = clip.length - p.clipStep
        val notePitch = if (keyboardTrack?.type == TrackType.DRUMS) pitch.coerceIn(0, DrumRows.COUNT - 1) else pitch
        if (clip.notes.any { it.pitch == notePitch && it.start == p.clipStep }) return
        addNote(p.trackId, p.clipId, Note(notePitch, p.clipStep, len.coerceIn(1, maxOf(1, maxLen)), 0.85f))
    }

    fun allNotesOff() {
        pendingNotes.keys.toList().forEach { liveNoteOff(it) }
        engine.stopPreview()
    }

    // ---------- Presets ----------

    fun savePreset(name: String) {
        val t = selectedTrack ?: return
        val preset = Preset(name.trim().ifEmpty { "Preset" }, t.synth, t.sampler, t.fx)
        viewModelScope.launch(Dispatchers.IO) {
            presetStorage.save(preset)
            withContext(Dispatchers.Main) { message = "Пресет «${preset.name}» сохранён"; refreshLists() }
        }
    }

    fun loadPreset(preset: Preset) {
        val t = selectedTrack ?: return
        updateTrack(t.id) {
            it.copy(
                synth = preset.synth,
                sampler = if (preset.sampler.sampleId == null) preset.sampler.copy(sampleId = it.sampler.sampleId) else preset.sampler,
                fx = preset.fx
            )
        }
        preset.sampler.sampleId?.let { id -> viewModelScope.launch(Dispatchers.IO) { library.load(id) } }
        message = "Пресет «${preset.name}» загружен в «${t.name}»"
    }

    fun deletePreset(preset: Preset) {
        if (preset.builtIn) return
        viewModelScope.launch(Dispatchers.IO) {
            presetStorage.delete(preset.name)
            withContext(Dispatchers.Main) { refreshLists() }
        }
    }

    fun allSampleEntries(): List<SampleEntry> = builtinEntries + userEntries + recEntries

    fun drumRowName(row: Int) = DrumRows.names.getOrElse(row) { "Row $row" }

    fun onAppStart() {
        engine.start()
    }

    fun onAppStop() {
        autosave()
        if (isRecording) stopRecording()
        engine.shutdown()
    }

    override fun onCleared() {
        projectStorage.saveAutosave(project)
        if (isRecording) recorder.stop()
        engine.shutdown()
        super.onCleared()
    }
}
