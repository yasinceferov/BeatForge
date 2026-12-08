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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatforge.studio.StudioViewModel
import com.beatforge.studio.model.Clip
import com.beatforge.studio.model.DrumRows
import com.beatforge.studio.model.STEPS_PER_BAR
import com.beatforge.studio.model.Track
import com.beatforge.studio.model.TrackType
import com.beatforge.studio.ui.components.MiniSlider
import com.beatforge.studio.ui.components.StudioToggle
import com.beatforge.studio.ui.theme.Studio
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

private enum class DragMode { NONE, SCROLL, MOVE, RESIZE }

@Composable
fun PlaylistScreen(vm: StudioViewModel, compact: Boolean, onTrackMenu: (Track) -> Unit) {
    val density = LocalDensity.current
    var zoom by remember { mutableFloatStateOf(if (compact) 7f else 9f) } // dp per step
    val stepPx = with(density) { zoom.dp.toPx() }
    val rowPx = with(density) { 58.dp.toPx() }
    val headerWidth = if (compact) 132.dp else 176.dp
    val rulerHeight = 26.dp

    var scrollX by remember { mutableFloatStateOf(0f) }
    var scrollY by remember { mutableFloatStateOf(0f) }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }

    val project = vm.project
    val totalSteps = project.lengthSteps + STEPS_PER_BAR * 8
    val maxScrollX = max(0f, totalSteps * stepPx - gridSize.width)
    val contentHeightPx = project.tracks.size * rowPx + with(density) { 60.dp.toPx() }
    val maxScrollY = max(0f, contentHeightPx - gridSize.height)
    scrollX = scrollX.coerceIn(0f, maxScrollX)
    scrollY = scrollY.coerceIn(0f, maxScrollY)

    // Auto-follow playhead page by page
    val page = if (gridSize.width > 0) ((vm.position * stepPx) / (gridSize.width * 0.85f)).toInt() else 0
    LaunchedEffect(page, vm.isPlaying) {
        if (vm.isPlaying && gridSize.width > 0) {
            val x = (vm.position * stepPx).toFloat()
            if (x < scrollX || x > scrollX + gridSize.width * 0.9f) {
                scrollX = (x - gridSize.width * 0.1f).coerceIn(0f, maxScrollX)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Studio.Background)) {
        PlaylistToolbar(vm, onZoomIn = { zoom = (zoom * 1.25f).coerceAtMost(28f) }, onZoomOut = { zoom = (zoom / 1.25f).coerceAtLeast(3f) })
        Row(Modifier.fillMaxSize()) {
            // ---------------- Track headers ----------------
            Column(Modifier.width(headerWidth).fillMaxHeight().background(Studio.Panel)) {
                Box(Modifier.fillMaxWidth().height(rulerHeight).background(Studio.Panel), contentAlignment = Alignment.CenterStart) {
                    Text("  ДОРОЖКИ", fontSize = 10.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold)
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { change, dy ->
                                change.consume()
                                scrollY = (scrollY - dy).coerceIn(0f, maxScrollYState(vm, rowPx, gridSize.height, density.density))
                            }
                        }
                ) {
                    Column(Modifier.offset { IntOffset(0, -scrollY.roundToInt()) }) {
                        project.tracks.forEach { t ->
                            TrackHeader(vm, t, compact, onTrackMenu)
                        }
                        AddTrackButton(vm)
                    }
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Studio.Divider))
            // ---------------- Ruler + grid ----------------
            Column(Modifier.fillMaxSize()) {
                Ruler(vm, stepPx, scrollX, Modifier.fillMaxWidth().height(rulerHeight))
                PlaylistGrid(
                    vm = vm,
                    stepPx = stepPx,
                    rowPx = rowPx,
                    scrollX = scrollX,
                    scrollY = scrollY,
                    onScroll = { dx, dy ->
                        scrollX = (scrollX - dx).coerceIn(0f, maxScrollX)
                        scrollY = (scrollY - dy).coerceIn(0f, maxScrollY)
                    },
                    modifier = Modifier.fillMaxSize().onSizeChanged { gridSize = it }
                )
            }
        }
    }
}

private fun maxScrollYState(vm: StudioViewModel, rowPx: Float, viewH: Int, density: Float): Float =
    max(0f, vm.project.tracks.size * rowPx + 60f * density - viewH)

@Composable
private fun PlaylistToolbar(vm: StudioViewModel, onZoomIn: () -> Unit, onZoomOut: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Studio.Panel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("SNAP", fontSize = 10.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold)
        listOf(4, 2, 1).forEach { s ->
            StudioToggle(snapLabel(s), vm.snap == s, { vm.snap = s }, width = 38.dp, height = 26.dp)
        }
        Spacer(Modifier.width(8.dp))
        val hasClip = vm.findClip(vm.selectedClipId) != null
        ToolButton(Icons.Filled.Edit, "Редакт.", hasClip) { vm.selectedClipId?.let { vm.openEditor(it) } }
        ToolButton(Icons.Filled.ContentCopy, "Дубль", hasClip) { vm.duplicateSelectedClip() }
        ToolButton(Icons.Filled.Delete, "Удалить", hasClip) { vm.deleteSelectedClip() }
        Spacer(Modifier.width(8.dp))
        ToolButton(Icons.Filled.ZoomOut, "", true, onZoomOut)
        ToolButton(Icons.Filled.ZoomIn, "", true, onZoomIn)
    }
}

@Composable
fun ToolButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Studio.Card)
            .border(1.dp, Studio.Divider, RoundedCornerShape(5.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val tint = if (enabled) Studio.Text else Studio.TextDim.copy(alpha = 0.4f)
        Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
        if (label.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text(label, fontSize = 11.sp, color = tint)
        }
    }
}

@Composable
private fun TrackHeader(vm: StudioViewModel, t: Track, compact: Boolean, onTrackMenu: (Track) -> Unit) {
    val selected = vm.selectedTrackId == t.id
    Row(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .background(if (selected) Studio.Card else Studio.Panel)
            .pointerInput(t.id) {
                detectTapGestures(
                    onTap = { vm.selectedTrackId = t.id },
                    onLongPress = { onTrackMenu(t) },
                    onDoubleTap = { onTrackMenu(t) }
                )
            }
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(Color(t.color)))
        Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 4.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(trackIcon(t.type), null, tint = Color(t.color), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    t.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (selected) Studio.Accent else Studio.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                val level = remember(vm.levelTick) { vm.engine.trackLevel(t.id) }
                Box(
                    Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(
                        when {
                            level > 0.9f -> Studio.Red
                            level > 0.5f -> Studio.Yellow
                            level > 0.02f -> Studio.Green
                            else -> Studio.Divider
                        }
                    )
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StudioToggle("M", t.mute, { vm.toggleMute(t.id) }, activeColor = Studio.Red, width = 22.dp, height = 18.dp)
                Spacer(Modifier.width(3.dp))
                StudioToggle("S", t.solo, { vm.toggleSolo(t.id) }, activeColor = Studio.Yellow, width = 22.dp, height = 18.dp)
                Spacer(Modifier.width(5.dp))
                MiniSlider(
                    value = t.volume,
                    onChange = { vm.setTrackVolume(t.id, it) },
                    onStart = { vm.beginEdit() },
                    color = Color(t.color),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Studio.Divider))
}

@Composable
private fun AddTrackButton(vm: StudioViewModel) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, Studio.Accent, RoundedCornerShape(6.dp))
                .clickable { vm.addDialogOpen = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Filled.Add, null, tint = Studio.Accent, modifier = Modifier.size(16.dp))
            Text("Дорожка", color = Studio.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            TrackType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.title) },
                    leadingIcon = { Icon(trackIcon(type), null) },
                    onClick = { open = false; vm.addTrack(type) }
                )
            }
        }
    }
}

@Composable
private fun Ruler(vm: StudioViewModel, stepPx: Float, scrollX: Float, modifier: Modifier) {
    val numPaint = remember { textPaint(28f, Studio.TextDim, bold = true) }
    var dragStartBar by remember { mutableIntStateOf(0) }
    val scrollXRef = remember { FloatRef(0f) }
    scrollXRef.value = scrollX
    Canvas(
        modifier
            .background(Studio.Panel)
            .systemGestureExclusion()
            .pointerInput(stepPx) {
                detectTapGestures { o ->
                    val step = ((o.x + scrollXRef.value) / stepPx)
                    val snapped = floor(step / vm.snap) * vm.snap
                    vm.seek(snapped.toDouble().coerceAtLeast(0.0))
                }
            }
            .pointerInput(stepPx) {
                detectDragGestures(
                    onDragStart = { o ->
                        dragStartBar = ((o.x + scrollXRef.value) / stepPx / STEPS_PER_BAR).toInt()
                        vm.beginEdit()
                    }
                ) { change, _ ->
                    change.consume()
                    val bar = ((change.position.x + scrollXRef.value) / stepPx / STEPS_PER_BAR).toInt()
                    val s = minOf(dragStartBar, bar)
                    val e = max(dragStartBar, bar) + 1
                    vm.setLoopRange(s, e)
                }
            }
    ) {
        numPaint.textSize = 10.sp.toPx()
        val p = vm.project
        // loop region
        val ls = p.loopStartBar * STEPS_PER_BAR * stepPx - scrollX
        val le = p.loopEndBar * STEPS_PER_BAR * stepPx - scrollX
        drawRect(
            if (p.loopEnabled) Studio.Accent.copy(alpha = 0.28f) else Studio.TextDim.copy(alpha = 0.15f),
            Offset(ls, size.height * 0.55f), Size(le - ls, size.height * 0.45f)
        )
        val firstStep = floor(scrollX / stepPx).toInt()
        val lastStep = ((scrollX + size.width) / stepPx).toInt() + 1
        for (s in firstStep..lastStep) {
            val x = s * stepPx - scrollX
            if (s % STEPS_PER_BAR == 0) {
                drawLine(Studio.TextDim, Offset(x, size.height * 0.35f), Offset(x, size.height), 1.5f)
                drawLabel("${s / STEPS_PER_BAR + 1}", x + 4f, size.height * 0.5f, numPaint)
            } else if (s % 4 == 0 && stepPx > 4f) {
                drawLine(Studio.Divider, Offset(x, size.height * 0.7f), Offset(x, size.height), 1f)
            }
        }
        val px = (vm.position * stepPx).toFloat() - scrollX
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(px - 7f, 0f); lineTo(px + 7f, 0f); lineTo(px, 12f); close()
        }
        drawPath(path, Studio.Accent)
        drawLine(Studio.Accent, Offset(px, 0f), Offset(px, size.height), 2f)
    }
}


@Composable
private fun PlaylistGrid(
    vm: StudioViewModel,
    stepPx: Float,
    rowPx: Float,
    scrollX: Float,
    scrollY: Float,
    onScroll: (Float, Float) -> Unit,
    modifier: Modifier
) {
    val namePaint = remember { textPaint(28f, Color.White, bold = true) }
    val hintPaint = remember { textPaint(28f, Studio.TextDim) }
    val edgePx = with(LocalDensity.current) { 16.dp.toPx() }
    val scrollRefX = remember { FloatRef(0f) }
    val scrollRefY = remember { FloatRef(0f) }
    scrollRefX.value = scrollX
    scrollRefY.value = scrollY
    val currentOnScroll by rememberUpdatedState(onScroll)

    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    var dragTrack by remember { mutableLongStateOf(0L) }
    var dragClip by remember { mutableLongStateOf(0L) }
    var origStart by remember { mutableIntStateOf(0) }
    var origLen by remember { mutableIntStateOf(0) }
    var accX by remember { mutableFloatStateOf(0f) }

    fun hit(o: Offset): Triple<Track?, Clip?, Int> {
        val p = vm.project
        val ti = floor((o.y + scrollRefY.value) / rowPx).toInt()
        val track = p.tracks.getOrNull(ti) ?: return Triple(null, null, 0)
        val stepF = (o.x + scrollRefX.value) / stepPx
        val step = floor(stepF).toInt()
        val clip = track.clips.lastOrNull { stepF >= it.start && stepF < it.end }
        return Triple(track, clip, step)
    }

    Canvas(
        modifier
            .clipToBounds()
            .systemGestureExclusion()
            .pointerInput(stepPx, rowPx) {
                detectTapGestures(
                    onTap = { o ->
                        val (t, c, step) = hit(o)
                        if (t == null) return@detectTapGestures
                        vm.selectedTrackId = t.id
                        if (c != null) vm.selectedClipId = c.id
                        else if (step >= 0) vm.createClip(t.id, step)
                    },
                    onDoubleTap = { o ->
                        val (_, c, _) = hit(o)
                        if (c != null) vm.openEditor(c.id)
                    }
                )
            }
            .pointerInput(stepPx, rowPx) {
                detectDragGestures(
                    onDragStart = { o ->
                        val (t, c, _) = hit(o)
                        accX = 0f
                        if (t != null && c != null) {
                            val rightEdgeX = c.end * stepPx - scrollRefX.value
                            dragTrack = t.id; dragClip = c.id
                            origStart = c.start; origLen = c.length
                            vm.selectedClipId = c.id
                            vm.selectedTrackId = t.id
                            vm.beginEdit()
                            dragMode = if (rightEdgeX - o.x < edgePx) DragMode.RESIZE else DragMode.MOVE
                        } else dragMode = DragMode.SCROLL
                    },
                    onDragEnd = { dragMode = DragMode.NONE },
                    onDragCancel = { dragMode = DragMode.NONE }
                ) { change, drag ->
                    change.consume()
                    when (dragMode) {
                        DragMode.SCROLL -> currentOnScroll(drag.x, drag.y)
                        DragMode.MOVE -> {
                            accX += drag.x
                            val snap = vm.snap
                            val ns = (((origStart + accX / stepPx) / snap).roundToInt() * snap).coerceAtLeast(0)
                            vm.updateClip(dragTrack, dragClip, push = false) { it.copy(start = ns) }
                        }
                        DragMode.RESIZE -> {
                            accX += drag.x
                            val snap = vm.snap
                            val nl = (((origLen + accX / stepPx) / snap).roundToInt() * snap).coerceIn(max(snap, 1), 512)
                            vm.updateClip(dragTrack, dragClip, push = false) { it.copy(length = nl) }
                        }
                        DragMode.NONE -> {}
                    }
                }
            }
    ) {
        namePaint.textSize = 10.sp.toPx()
        hintPaint.textSize = 11.sp.toPx()
        val p = vm.project
        val firstStep = floor(scrollX / stepPx).toInt()
        val lastStep = ((scrollX + size.width) / stepPx).toInt() + 1

        // row backgrounds
        p.tracks.forEachIndexed { i, t ->
            val y = i * rowPx - scrollY
            if (y > size.height || y + rowPx < 0) return@forEachIndexed
            drawRect(
                if (i % 2 == 0) Studio.Background else Color(0xFF15181C),
                Offset(0f, y), Size(size.width, rowPx)
            )
            if (t.id == vm.selectedTrackId) drawRect(Color(t.color).copy(alpha = 0.05f), Offset(0f, y), Size(size.width, rowPx))
            drawLine(Studio.GridLine, Offset(0f, y + rowPx), Offset(size.width, y + rowPx), 1f)
        }
        // loop shading
        if (p.loopEnabled) {
            val ls = p.loopStartBar * STEPS_PER_BAR * stepPx - scrollX
            val le = p.loopEndBar * STEPS_PER_BAR * stepPx - scrollX
            drawRect(Studio.Accent.copy(alpha = 0.035f), Offset(ls, 0f), Size(le - ls, size.height))
        }
        // vertical grid
        for (s in firstStep..lastStep) {
            val x = s * stepPx - scrollX
            when {
                s % STEPS_PER_BAR == 0 -> drawLine(Studio.GridBar, Offset(x, 0f), Offset(x, size.height), 1.5f)
                s % 4 == 0 -> drawLine(Studio.GridLine, Offset(x, 0f), Offset(x, size.height), 1f)
                vm.snap == 1 && stepPx > 6f -> drawLine(Studio.GridLine.copy(alpha = 0.4f), Offset(x, 0f), Offset(x, size.height), 0.5f)
            }
        }
        // clips
        p.tracks.forEachIndexed { i, t ->
            val y = i * rowPx - scrollY
            if (y > size.height || y + rowPx < 0) return@forEachIndexed
            val color = Color(t.color)
            for (c in t.clips) {
                val x0 = c.start * stepPx - scrollX
                val w = c.length * stepPx
                if (x0 > size.width || x0 + w < 0) continue
                val top = y + 3f
                val h = rowPx - 6f
                val sel = c.id == vm.selectedClipId
                val dim = t.mute
                drawRoundRect(color.copy(alpha = if (dim) 0.12f else 0.28f), Offset(x0, top), Size(w, h), CornerRadius(6f))
                drawRoundRect(color.copy(alpha = if (dim) 0.3f else 0.9f), Offset(x0, top), Size(w, 14.sp.toPx()), CornerRadius(6f))
                drawRoundRect(
                    if (sel) Color.White else color.copy(alpha = 0.8f), Offset(x0, top), Size(w, h), CornerRadius(6f),
                    style = Stroke(if (sel) 3f else 1.2f)
                )
                clipRect(x0, top, x0 + w, top + h) {
                    drawLabel(t.name, x0 + 5f, top + 11.sp.toPx(), namePaint)
                    drawClipPreview(vm, t, c, x0, top + 15.sp.toPx(), w, h - 15.sp.toPx() - 3f, stepPx, color)
                }
                // resize handle
                drawRect(Color.White.copy(alpha = if (sel) 0.8f else 0.35f), Offset(x0 + w - 5f, top + h * 0.35f), Size(3f, h * 0.3f))
            }
        }
        if (p.tracks.isEmpty()) {
            drawLabel("Добавьте дорожку кнопкой «+ Дорожка» слева", 24f, 60f, hintPaint)
        } else if (p.tracks.all { it.clips.isEmpty() }) {
            drawLabel("Тап по пустой ячейке — создать клип, двойной тап по клипу — редактировать", 24f, p.tracks.size * rowPx - scrollY + 40f, hintPaint)
        }
        // playhead
        val px = (vm.position * stepPx).toFloat() - scrollX
        drawLine(Studio.Accent, Offset(px, 0f), Offset(px, size.height), 2.5f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawClipPreview(
    vm: StudioViewModel, t: Track, c: Clip, x0: Float, top: Float, w: Float, h: Float, stepPx: Float, color: Color
) {
    if (h <= 4f) return
    val light = Color.White.copy(alpha = 0.85f)
    if (t.type == TrackType.SAMPLER) {
        val s = vm.library.cached(t.sampler.sampleId)
        if (s != null) {
            val peaks = s.peaks
            // draw waveform once per note start, scaled to sample length at the clip's tempo
            val spStep = 44100.0 * 60.0 / vm.project.bpm / 4.0
            val sampleSteps = (s.frames * (t.sampler.end - t.sampler.start)) / spStep
            val starts = if (c.notes.isEmpty()) listOf(0) else c.notes.map { it.start }.distinct()
            for (st in starts) {
                if (st >= c.length) continue
                val sx = x0 + st * stepPx
                val sw = (sampleSteps * stepPx).toFloat().coerceAtMost(x0 + w - sx)
                if (sw <= 1f) continue
                val n = peaks.size
                val mid = top + h / 2f
                val cols = sw.toInt().coerceAtLeast(1)
                var k = 0
                while (k < cols) {
                    val idx = ((t.sampler.start + (t.sampler.end - t.sampler.start) * (k / sw)) * (n - 1)).toInt().coerceIn(0, n - 1)
                    val a = peaks[if (t.sampler.reverse) n - 1 - idx else idx] * h / 2f
                    drawLine(color.copy(alpha = 0.55f), Offset(sx + k, mid - a), Offset(sx + k, mid + a), 1f)
                    k += 2
                }
            }
        }
    }
    if (c.notes.isEmpty()) return
    if (t.type == TrackType.DRUMS) {
        val rowH = h / DrumRows.COUNT
        for (n in c.notes) {
            if (n.start >= c.length) continue
            val nx = x0 + n.start * stepPx
            val ny = top + n.pitch.coerceIn(0, DrumRows.COUNT - 1) * rowH
            drawRect(light.copy(alpha = 0.4f + n.velocity * 0.6f), Offset(nx + 0.5f, ny + 0.5f), Size(max(1.5f, stepPx - 1f), max(1.5f, rowH - 1f)))
        }
    } else {
        val minP = c.notes.minOf { it.pitch }
        val maxP = c.notes.maxOf { it.pitch }
        val range = max(1, maxP - minP)
        val lineH = max(2f, h / (range + 1)).coerceAtMost(5f)
        for (n in c.notes) {
            if (n.start >= c.length) continue
            val nx = x0 + n.start * stepPx
            val ny = top + (1f - (n.pitch - minP) / range.toFloat()) * (h - lineH)
            val nw = minOf(n.length, c.length - n.start) * stepPx
            drawRect(light, Offset(nx, ny), Size(max(2f, nw - 1f), lineH))
        }
    }
}
