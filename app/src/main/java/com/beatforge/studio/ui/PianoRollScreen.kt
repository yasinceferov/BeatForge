package com.beatforge.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatforge.studio.StudioViewModel
import com.beatforge.studio.model.Clip
import com.beatforge.studio.model.DrumRows
import com.beatforge.studio.model.Note
import com.beatforge.studio.model.STEPS_PER_BAR
import com.beatforge.studio.model.Track
import com.beatforge.studio.model.TrackType
import com.beatforge.studio.ui.components.StudioToggle
import com.beatforge.studio.ui.theme.Studio
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

private const val PIANO_LOW = 24   // C1
private const val PIANO_HIGH = 96  // C7

@Composable
fun PianoRollScreen(vm: StudioViewModel, compact: Boolean) {
    val pair = vm.findClip(vm.editingClipId)
    LaunchedEffect(vm.editingClipId, vm.project.tracks.size) {
        if (vm.findClip(vm.editingClipId) == null) vm.ensureEditingClip()
    }
    if (pair == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                if (vm.project.tracks.isEmpty()) "Добавьте дорожку в Плейлисте" else "Выберите клип в Плейлисте",
                color = Studio.TextDim
            )
        }
        return
    }
    val (track, clip) = pair
    var prSnap by remember { mutableIntStateOf(1) }
    val isDrums = track.type == TrackType.DRUMS
    val showDrumSeq = vm.drumMode && isDrums

    Column(Modifier.fillMaxSize().background(Studio.Background)) {
        EditorToolbar(vm, track, clip, prSnap, onSnap = { prSnap = it })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (showDrumSeq) DrumSequencer(vm, track, clip, compact)
            else PianoRoll(vm, track, clip, prSnap, compact)
        }
        VelocityLane(vm, track, clip, showDrumSeq || isDrums, Modifier.fillMaxWidth().height(if (compact) 64.dp else 80.dp))
    }
}

@Composable
private fun EditorToolbar(vm: StudioViewModel, track: Track, clip: Clip, prSnap: Int, onSnap: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Studio.Panel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.width(4.dp).height(22.dp).background(Color(track.color)))
        Text(track.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Studio.Text, maxLines = 1)
        Text("клип @ такт ${clip.start / STEPS_PER_BAR + 1}", fontSize = 10.sp, color = Studio.TextDim)
        Spacer(Modifier.width(6.dp))
        StudioToggle("PIANO", !vm.drumMode || track.type != TrackType.DRUMS, { vm.drumMode = false }, width = 56.dp, height = 26.dp)
        StudioToggle("DRUM SEQ", vm.drumMode && track.type == TrackType.DRUMS, {
            if (track.type == TrackType.DRUMS) vm.drumMode = true
            else vm.message = "Drum Sequencer доступен для дорожек Drum Kit"
        }, width = 74.dp, height = 26.dp)
        Spacer(Modifier.width(6.dp))
        Text("ДЛИНА", fontSize = 10.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold)
        ToolButton(Icons.Filled.Remove, "", clip.length > 4) { vm.setClipLength(track.id, clip.id, clip.length - STEPS_PER_BAR) }
        Text("${clip.length / STEPS_PER_BAR}.${(clip.length % STEPS_PER_BAR) / 4} т.", fontSize = 12.sp, color = Studio.Accent, fontWeight = FontWeight.Bold)
        ToolButton(Icons.Filled.Add, "", clip.length < 256) { vm.setClipLength(track.id, clip.id, clip.length + STEPS_PER_BAR) }
        if (!vm.drumMode || track.type != TrackType.DRUMS) {
            Spacer(Modifier.width(6.dp))
            Text("НОТА", fontSize = 10.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold)
            listOf(1 to "1/16", 2 to "1/8", 4 to "1/4", 8 to "1/2", 16 to "1").forEach { (len, lbl) ->
                StudioToggle(lbl, vm.noteLength == len, { vm.noteLength = len }, width = 38.dp, height = 26.dp)
            }
            Spacer(Modifier.width(6.dp))
            Text("SNAP", fontSize = 10.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold)
            listOf(4, 2, 1).forEach { s -> StudioToggle(snapLabel(s), prSnap == s, { onSnap(s) }, width = 38.dp, height = 26.dp) }
        }
    }
}

// ============================ PIANO ROLL ============================

private enum class NoteDrag { NONE, SCROLL, MOVE, RESIZE }

@Composable
private fun PianoRoll(vm: StudioViewModel, track: Track, clip: Clip, prSnap: Int, compact: Boolean) {
    val density = LocalDensity.current
    val isDrums = track.type == TrackType.DRUMS
    val low = if (isDrums) 0 else PIANO_LOW
    val high = if (isDrums) DrumRows.COUNT - 1 else PIANO_HIGH
    val rows = high - low + 1
    val rowPx = with(density) { (if (isDrums) 40.dp else if (compact) 20.dp else 22.dp).toPx() }
    val stepPx = with(density) { (if (compact) 22.dp else 28.dp).toPx() }
    val keyWidth = if (isDrums) 72.dp else 52.dp
    val edgePx = with(density) { 12.dp.toPx() }

    var scrollX by remember(clip.id) { mutableFloatStateOf(0f) }
    var scrollY by remember(track.type) { mutableFloatStateOf(-1f) }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    val totalW = clip.length * stepPx
    val totalH = rows * rowPx
    val maxX = max(0f, totalW - gridSize.width)
    val maxY = max(0f, totalH - gridSize.height)
    if (scrollY < 0f && gridSize.height > 0) {
        // centre the view around C4 / the clip's notes
        val center = if (clip.notes.isNotEmpty()) clip.notes.map { it.pitch }.average().toFloat() else 60f
        scrollY = ((high - center) * rowPx - gridSize.height / 2f).coerceIn(0f, maxY)
    }
    val sx = scrollX.coerceIn(0f, maxX)
    val sy = scrollY.coerceIn(0f, maxY)

    val refX = remember { FloatRef(0f) }; refX.value = sx
    val refY = remember { FloatRef(0f) }; refY.value = sy
    val refMaxX = remember { FloatRef(0f) }; refMaxX.value = maxX
    val refMaxY = remember { FloatRef(0f) }; refMaxY.value = maxY

    var mode by remember { mutableStateOf(NoteDrag.NONE) }
    var dragIndex by remember { mutableIntStateOf(-1) }
    var orig by remember { mutableStateOf(Note(60, 0, 1)) }
    var accX by remember { mutableFloatStateOf(0f) }
    var accY by remember { mutableFloatStateOf(0f) }
    var lastPreview by remember { mutableIntStateOf(-1) }

    val labelPaint = remember { textPaint(24f, Color(0xFF2A2F37), bold = true) }
    val drumPaint = remember { textPaint(24f, Studio.Text, bold = true) }

    fun pitchAt(y: Float): Int = high - floor((y + refY.value) / rowPx).toInt()
    fun stepAt(x: Float): Float = (x + refX.value) / stepPx
    fun currentClip(): Clip? = vm.findClip(clip.id)?.second
    fun currentTrack(): Track = vm.findClip(clip.id)?.first ?: track
    fun noteAt(o: Offset): Int {
        val c = currentClip() ?: return -1
        val p = pitchAt(o.y)
        val s = stepAt(o.x)
        return c.notes.indexOfLast { it.pitch == p && s >= it.start && s < it.start + it.length }
    }

    Row(Modifier.fillMaxSize()) {
        // ---------- keyboard ----------
        Canvas(
            Modifier
                .width(keyWidth)
                .fillMaxHeight()
                .clipToBounds()
                .pointerInput(rowPx, low, high) {
                    detectTapGestures(onPress = { o ->
                        val pitch = pitchAt(o.y)
                        if (pitch in low..high) {
                            vm.previewNote(currentTrack(), pitch)
                            if (isDrums) vm.drumRowSelected = pitch
                            tryAwaitRelease()
                            vm.previewNoteOff(pitch)
                        }
                    })
                }
                .pointerInput(rowPx) {
                    detectVerticalDragGestures { change, dy ->
                        change.consume()
                        scrollY = (refY.value - dy).coerceIn(0f, refMaxY.value)
                    }
                }
        ) {
            labelPaint.textSize = 9.sp.toPx()
            drumPaint.textSize = 11.sp.toPx()
            for (p in low..high) {
                val y = (high - p) * rowPx - sy
                if (y > size.height || y + rowPx < 0) continue
                if (isDrums) {
                    drawRect(if (p == vm.drumRowSelected) Studio.Card else Studio.Panel, Offset(0f, y), Size(size.width, rowPx))
                    drawRect(Color(track.color), Offset(0f, y), Size(4f, rowPx))
                    drawLabel(DrumRows.names[p], 10f, y + rowPx / 2f + 5f, drumPaint)
                } else {
                    val black = isBlackKey(p)
                    drawRect(if (black) Studio.KeyBlack else Studio.KeyWhite, Offset(0f, y), Size(if (black) size.width * 0.65f else size.width, rowPx))
                    if (black) drawRect(Studio.KeyWhite, Offset(size.width * 0.65f, y), Size(size.width * 0.35f, rowPx))
                    if (p % 12 == 0) {
                        val label = noteName(p)
                        drawLabel(label, size.width - labelPaint.measureText(label) - 4f, y + rowPx - 5f, labelPaint)
                    }
                }
                drawLine(Color(0xFF9AA0AA), Offset(0f, y + rowPx), Offset(size.width, y + rowPx), 0.6f)
            }
        }
        // ---------- note grid ----------
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds()
                .systemGestureExclusion()
                .onSizeChanged { gridSize = it }
                .pointerInput(clip.id, rowPx, stepPx, prSnap) {
                    detectTapGestures(onTap = { o ->
                        val c = currentClip() ?: return@detectTapGestures
                        val idx = noteAt(o)
                        if (idx >= 0) {
                            vm.removeNote(track.id, c.id, idx)
                        } else {
                            val pitch = pitchAt(o.y)
                            val step = (floor(stepAt(o.x) / prSnap) * prSnap).toInt()
                            if (pitch in low..high && step in 0 until c.length) {
                                val len = if (isDrums) 1 else vm.noteLength
                                vm.addNote(track.id, c.id, Note(pitch, step, len, 0.8f))
                                vm.previewShort(currentTrack(), pitch)
                            }
                        }
                    })
                }
                .pointerInput(clip.id, rowPx, stepPx, prSnap) {
                    detectDragGestures(
                        onDragStart = { o ->
                            accX = 0f; accY = 0f
                            val c = currentClip()
                            val idx = noteAt(o)
                            if (c != null && idx >= 0) {
                                val n = c.notes[idx]
                                dragIndex = idx; orig = n
                                val endX = (n.start + n.length) * stepPx - refX.value
                                mode = if (!isDrums && endX - o.x < edgePx) NoteDrag.RESIZE else NoteDrag.MOVE
                                vm.beginEdit()
                                lastPreview = n.pitch
                            } else mode = NoteDrag.SCROLL
                        },
                        onDragEnd = { mode = NoteDrag.NONE; if (lastPreview >= 0) vm.previewNoteOff(lastPreview) },
                        onDragCancel = { mode = NoteDrag.NONE }
                    ) { change, d ->
                        change.consume()
                        val c = currentClip() ?: return@detectDragGestures
                        when (mode) {
                            NoteDrag.SCROLL -> {
                                scrollX = (refX.value - d.x).coerceIn(0f, refMaxX.value)
                                scrollY = (refY.value - d.y).coerceIn(0f, refMaxY.value)
                            }
                            NoteDrag.MOVE -> {
                                accX += d.x; accY += d.y
                                val newStart = (((orig.start + accX / stepPx) / prSnap).roundToInt() * prSnap)
                                    .coerceIn(0, c.length - 1)
                                val newPitch = (orig.pitch - (accY / rowPx).roundToInt()).coerceIn(low, high)
                                if (dragIndex in c.notes.indices) {
                                    if (newPitch != lastPreview) {
                                        if (lastPreview >= 0) vm.previewNoteOff(lastPreview)
                                        vm.previewNote(currentTrack(), newPitch)
                                        lastPreview = newPitch
                                    }
                                    vm.setNote(track.id, c.id, dragIndex, orig.copy(start = newStart, pitch = newPitch), push = false)
                                }
                            }
                            NoteDrag.RESIZE -> {
                                accX += d.x
                                val newLen = ((orig.length + accX / stepPx) / prSnap).roundToInt() * prSnap
                                val clamped = newLen.coerceIn(1, c.length - orig.start)
                                if (dragIndex in c.notes.indices) vm.setNote(track.id, c.id, dragIndex, orig.copy(length = clamped), push = false)
                            }
                            NoteDrag.NONE -> {}
                        }
                    }
                }
        ) {
            val c = vm.findClip(clip.id)?.second ?: clip
            // rows
            for (p in low..high) {
                val y = (high - p) * rowPx - sy
                if (y > size.height || y + rowPx < 0) continue
                val bg = when {
                    isDrums -> if (p % 2 == 0) Studio.Background else Color(0xFF16191E)
                    isBlackKey(p) -> Color(0xFF15181C)
                    else -> Color(0xFF1B1F25)
                }
                drawRect(bg, Offset(0f, y), Size(size.width, rowPx))
                drawLine(Studio.GridLine, Offset(0f, y + rowPx), Offset(size.width, y + rowPx), if (p % 12 == 0) 1.5f else 0.6f)
            }
            // columns
            val first = floor(sx / stepPx).toInt()
            val last = ((sx + size.width) / stepPx).toInt() + 1
            for (s in first..last) {
                val x = s * stepPx - sx
                val col = when {
                    s % STEPS_PER_BAR == 0 -> Studio.GridBar
                    s % 4 == 0 -> Color(0xFF2E343E)
                    else -> Studio.GridLine
                }
                drawLine(col, Offset(x, 0f), Offset(x, size.height), if (s % STEPS_PER_BAR == 0) 2f else 1f)
            }
            // out-of-clip area
            val endX = c.length * stepPx - sx
            if (endX < size.width) drawRect(Color.Black.copy(alpha = 0.45f), Offset(endX, 0f), Size(size.width - endX, size.height))
            // notes
            val color = Color(track.color)
            for (n in c.notes) {
                val x = n.start * stepPx - sx
                val y = (high - n.pitch) * rowPx - sy
                val w = n.length * stepPx
                if (x > size.width || x + w < 0 || y > size.height || y + rowPx < 0) continue
                drawRoundRect(color.copy(alpha = 0.45f + 0.55f * n.velocity), Offset(x + 1f, y + 1f), Size(w - 2f, rowPx - 2f), CornerRadius(4f))
                drawRoundRect(Color.White.copy(alpha = 0.7f), Offset(x + 1f, y + 1f), Size(w - 2f, rowPx - 2f), CornerRadius(4f), style = Stroke(1f))
                if (!isDrums) drawRect(Color.White.copy(alpha = 0.6f), Offset(x + w - 6f, y + rowPx * 0.25f), Size(3f, rowPx * 0.5f))
            }
            // playhead inside clip
            val local = vm.position - c.start
            if (local >= 0 && local < c.length) {
                val px = (local * stepPx).toFloat() - sx
                drawLine(Studio.Accent, Offset(px, 0f), Offset(px, size.height), 2.5f)
            }
        }
    }
}

// ============================ DRUM SEQUENCER ============================

@Composable
private fun DrumSequencer(vm: StudioViewModel, track: Track, clip: Clip, compact: Boolean) {
    val density = LocalDensity.current
    val labelW = if (compact) 70.dp else 92.dp
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    var scrollX by remember(clip.id) { mutableFloatStateOf(0f) }
    val gapPx = with(density) { 3.dp.toPx() }
    val minPad = with(density) { (if (compact) 26.dp else 34.dp).toPx() }
    val padW = if (gridSize.width > 0) max(minPad, (gridSize.width - gapPx) / minOf(clip.length, 16).toFloat()) else minPad
    val maxX = max(0f, clip.length * padW - gridSize.width)
    val sx = scrollX.coerceIn(0f, maxX)
    val refX = remember { FloatRef(0f) }; refX.value = sx
    val refMax = remember { FloatRef(0f) }; refMax.value = maxX
    val refPad = remember { FloatRef(0f) }; refPad.value = padW

    LaunchedEffect(clip.id) { vm.drumRowSelected = vm.drumRowSelected.coerceIn(0, DrumRows.COUNT - 1) }

    Row(Modifier.fillMaxSize().padding(6.dp)) {
        Column(Modifier.width(labelW).fillMaxHeight()) {
            for (row in 0 until DrumRows.COUNT) {
                val sel = vm.drumRowSelected == row
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (sel) Studio.Card else Studio.Panel)
                        .border(1.dp, if (sel) Studio.Accent else Studio.Divider, RoundedCornerShape(6.dp))
                        .pointerInput(row) {
                            detectTapGestures(onPress = {
                                vm.drumRowSelected = row
                                vm.previewNote(vm.findClip(clip.id)?.first ?: track, row)
                                tryAwaitRelease()
                            })
                        }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Column {
                        Text(DrumRows.names[row], fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) Studio.Accent else Studio.Text, maxLines = 1)
                        Text(vm.library.displayName(track.drumSamples.getOrNull(row)), fontSize = 9.sp, color = Studio.TextDim, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clipToBounds()
                .systemGestureExclusion()
                .onSizeChanged { gridSize = it }
                .pointerInput(clip.id) {
                    detectTapGestures { o ->
                        val rowH = size.height / DrumRows.COUNT.toFloat()
                        val row = (o.y / rowH).toInt().coerceIn(0, DrumRows.COUNT - 1)
                        val step = ((o.x + refX.value) / refPad.value).toInt()
                        val c = vm.findClip(clip.id)?.second ?: return@detectTapGestures
                        if (step in 0 until c.length) {
                            val wasOn = c.notes.any { it.pitch == row && it.start == step }
                            vm.toggleDrumStep(track.id, c.id, row, step)
                            if (!wasOn) vm.previewShort(vm.findClip(clip.id)?.first ?: track, row)
                        }
                    }
                }
                .pointerInput(clip.id) {
                    detectDragGestures { change, d ->
                        change.consume()
                        scrollX = (refX.value - d.x).coerceIn(0f, refMax.value)
                    }
                }
        ) {
            val c = vm.findClip(clip.id)?.second ?: clip
            val rowH = size.height / DrumRows.COUNT
            val color = Color(track.color)
            val local = vm.position - c.start
            val playStep = if (vm.isPlaying && local >= 0 && local < c.length) floor(local).toInt() else -1
            val first = floor(sx / padW).toInt().coerceAtLeast(0)
            val last = minOf(c.length - 1, ((sx + size.width) / padW).toInt() + 1)
            for (row in 0 until DrumRows.COUNT) {
                for (s in first..last) {
                    val x = s * padW - sx + gapPx / 2
                    val y = row * rowH + gapPx / 2
                    val w = padW - gapPx
                    val h = rowH - gapPx
                    val beatGroup = (s / 4) % 2 == 0
                    val note = c.notes.firstOrNull { it.pitch == row && it.start == s }
                    val base = if (beatGroup) Color(0xFF2A303A) else Color(0xFF20252D)
                    drawRoundRect(base, Offset(x, y), Size(w, h), CornerRadius(6f))
                    if (note != null) {
                        drawRoundRect(color.copy(alpha = 0.35f + 0.65f * note.velocity), Offset(x, y), Size(w, h), CornerRadius(6f))
                        // velocity bar inside the pad
                        drawRect(Color.White.copy(alpha = 0.75f), Offset(x + 3f, y + h - 5f), Size((w - 6f) * note.velocity, 3f))
                    }
                    if (s == playStep) drawRoundRect(Studio.Accent, Offset(x, y), Size(w, h), CornerRadius(6f), style = Stroke(3f))
                    if (row == vm.drumRowSelected && note == null) drawRoundRect(Studio.Accent.copy(alpha = 0.25f), Offset(x, y), Size(w, h), CornerRadius(6f), style = Stroke(1f))
                }
            }
        }
    }
}

// ============================ VELOCITY LANE ============================

@Composable
private fun VelocityLane(vm: StudioViewModel, track: Track, clip: Clip, drumStyle: Boolean, modifier: Modifier) {
    val density = LocalDensity.current
    val compactW = with(density) { 22.dp.toPx() }
    val labelW = 52.dp
    val pianoMode = !(vm.drumMode && track.type == TrackType.DRUMS)

    fun setVelAt(x: Float, y: Float, w: Float, h: Float, first: Boolean) {
        val c = vm.findClip(clip.id)?.second ?: return
        val stepW = w / c.length
        val step = (x / stepW).toInt()
        val vel = (1f - y / h).coerceIn(0.05f, 1f)
        val targets = c.notes.withIndex().filter { (_, n) ->
            n.start == step && (!drumStyle || pianoMode || n.pitch == vm.drumRowSelected)
        }
        if (targets.isEmpty()) return
        if (first) vm.beginEdit()
        vm.updateClip(track.id, c.id, push = false) { cl ->
            cl.copy(notes = cl.notes.mapIndexed { i, n -> if (targets.any { it.index == i }) n.copy(velocity = vel) else n })
        }
    }

    Column(modifier.background(Studio.Panel)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Studio.Divider))
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.width(labelW).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text(
                    if (pianoMode) "VEL" else "VEL\n${DrumRows.names[vm.drumRowSelected.coerceIn(0, DrumRows.COUNT - 1)]}",
                    fontSize = 9.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold
                )
            }
            Canvas(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp, horizontal = 2.dp)
                    .pointerInput(clip.id, drumStyle, pianoMode) {
                        detectTapGestures { o -> setVelAt(o.x, o.y, size.width.toFloat(), size.height.toFloat(), true) }
                    }
                    .pointerInput(clip.id, drumStyle, pianoMode) {
                        var first = true
                        detectDragGestures(onDragStart = { first = true }) { change, _ ->
                            change.consume()
                            setVelAt(change.position.x, change.position.y, size.width.toFloat(), size.height.toFloat(), first)
                            first = false
                        }
                    }
            ) {
                val c = vm.findClip(clip.id)?.second ?: clip
                val stepW = size.width / c.length
                for (s in 0..c.length step 4) {
                    drawLine(if (s % STEPS_PER_BAR == 0) Studio.GridBar else Studio.GridLine, Offset(s * stepW, 0f), Offset(s * stepW, size.height), 1f)
                }
                val color = Color(track.color)
                for (n in c.notes) {
                    if (drumStyle && !pianoMode && n.pitch != vm.drumRowSelected) continue
                    val x = n.start * stepW + stepW / 2f
                    val h = size.height * n.velocity
                    drawLine(color, Offset(x, size.height), Offset(x, size.height - h), max(2f, minOf(stepW * 0.5f, compactW)))
                    drawCircle(Color.White, 3.5f, Offset(x, size.height - h))
                }
            }
        }
    }
}
