package com.beatforge.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatforge.studio.StudioViewModel
import com.beatforge.studio.model.DrumRows
import com.beatforge.studio.model.TrackType
import com.beatforge.studio.ui.theme.Studio

private val WHITE_OFFSETS = intArrayOf(0, 2, 4, 5, 7, 9, 11)
private val BLACK_AFTER = mapOf(0 to 1, 1 to 3, 3 to 6, 4 to 8, 5 to 10) // white index in octave -> semitone

/**
 * FL-Studio-Mobile-style on-screen keyboard. Plays the selected track's instrument
 * (synth / sampler / drum pads) with multitouch + glissando; with REC armed the played
 * notes are written into the clip under the playhead.
 */
@Composable
fun KeyboardPanel(vm: StudioViewModel, compact: Boolean) {
    val track = vm.keyboardTrack
    val isDrums = track?.type == TrackType.DRUMS
    val accent = track?.let { Color(it.color) } ?: Studio.Accent

    DisposableEffect(Unit) { onDispose { vm.allNotesOff() } }

    Column(
        Modifier
            .fillMaxWidth()
            .background(Studio.Panel)
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Studio.Divider))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallIcon(Icons.Filled.ChevronLeft) { vm.cycleKeyboardTrack(-1) }
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Studio.Card)
                    .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (track != null) {
                    Icon(trackIcon(track.type), null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        track.name + "  ·  " + when (track.type) {
                            TrackType.SAMPLER -> vm.library.displayName(track.sampler.sampleId)
                            TrackType.DRUMS -> "пады"
                            else -> track.synth.waveform.title
                        },
                        fontSize = 12.sp, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text("Нет дорожки — нажмите + в плейлисте", fontSize = 12.sp, color = Studio.TextDim)
                }
            }
            SmallIcon(Icons.Filled.ChevronRight) { vm.cycleKeyboardTrack(1) }
            Spacer(Modifier.width(6.dp))
            if (!isDrums) {
                Chip("OCT −") { vm.keyboardOctave = (vm.keyboardOctave - 1).coerceAtLeast(0) }
                Text(" C${vm.keyboardOctave} ", fontSize = 12.sp, color = Studio.Text, fontWeight = FontWeight.Bold)
                Chip("OCT +") { vm.keyboardOctave = (vm.keyboardOctave + 1).coerceAtMost(7) }
                Spacer(Modifier.width(6.dp))
            }
            // REC arm
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (vm.recordArmed) Studio.Red else Studio.Card)
                    .border(1.dp, Studio.Red, RoundedCornerShape(6.dp))
                    .clickable { vm.toggleRecordArm() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (vm.recordArmed) Color.White else Studio.Red))
                Spacer(Modifier.width(4.dp))
                Text("REC", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (vm.recordArmed) Color.White else Studio.Text)
            }
            SmallIcon(Icons.Filled.Close) { vm.keyboardOpen = false; vm.recordArmed = false }
        }
        val h = if (compact) 110.dp else 124.dp
        if (track == null) {
            Box(Modifier.fillMaxWidth().height(h))
        } else if (isDrums) {
            DrumPads(vm, accent, Modifier.fillMaxWidth().height(h).padding(horizontal = 6.dp, vertical = 4.dp))
        } else {
            Keys(vm, compact, accent, Modifier.fillMaxWidth().height(h))
        }
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Icon(
        icon, null, tint = Studio.TextDim,
        modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClick).padding(5.dp)
    )
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Studio.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp)
    ) { Text(text, fontSize = 10.sp, color = Studio.Text, fontWeight = FontWeight.Bold) }
}

@Composable
private fun DrumPads(vm: StudioViewModel, accent: Color, modifier: Modifier) {
    var pressed by remember { mutableStateOf(setOf<Int>()) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in 0 until DrumRows.COUNT) {
            val on = row in pressed
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) accent else Studio.Card)
                    .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .pointerInput(row) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            pressed = pressed + row
                            vm.liveNoteOn(row)
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                if (!ch.pressed) break
                            }
                            pressed = pressed - row
                            vm.liveNoteOff(row)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(DrumRows.names[row], fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.Black else Studio.Text)
            }
        }
    }
}

@Composable
private fun Keys(vm: StudioViewModel, compact: Boolean, accent: Color, modifier: Modifier) {
    val octaves = if (compact) 2 else 3
    val whiteCount = octaves * 7 + 1   // end on a C
    val basePitch = (vm.keyboardOctave + 1) * 12
    var pressed by remember { mutableStateOf(setOf<Int>()) }
    // pointer id -> pitch currently held
    val held = remember { HashMap<PointerId, Int>() }

    fun hit(x: Float, y: Float, w: Float, h: Float): Int? {
        val kw = w / whiteCount
        val bw = kw * 0.62f
        val bh = h * 0.6f
        if (y <= bh) {
            // black keys first
            for (o in 0 until octaves) for ((wi, semi) in BLACK_AFTER) {
                val cx = (o * 7 + wi + 1) * kw
                if (x >= cx - bw / 2 && x <= cx + bw / 2) return basePitch + o * 12 + semi
            }
        }
        val wi = (x / kw).toInt().coerceIn(0, whiteCount - 1)
        return basePitch + (wi / 7) * 12 + WHITE_OFFSETS[wi % 7]
    }

    Canvas(
        modifier
            .background(Color.Black)
            .pointerInput(basePitch, whiteCount) {
                awaitEachGesture {
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val first = awaitFirstDown(requireUnconsumed = false)
                    // Process this gesture and every further finger until all are up.
                    fun press(id: PointerId, p: Offset) {
                        val pitch = hit(p.x, p.y, w, h) ?: return
                        val prev = held[id]
                        if (prev == pitch) return
                        if (prev != null) { vm.liveNoteOff(prev); pressed = pressed - prev }
                        held[id] = pitch
                        pressed = pressed + pitch
                        vm.liveNoteOn(pitch)
                    }
                    fun release(id: PointerId) {
                        val prev = held.remove(id) ?: return
                        if (held.values.none { it == prev }) pressed = pressed - prev
                        vm.liveNoteOff(prev)
                    }
                    first.consume()
                    press(first.id, first.position)
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        for (c in ev.changes) {
                            if (c.pressed) { press(c.id, c.position); c.consume() }
                            else if (held.containsKey(c.id)) { release(c.id); c.consume() }
                        }
                        if (ev.changes.none { it.pressed }) break
                    }
                    held.keys.toList().forEach { release(it) }
                }
            }
    ) {
        val kw = size.width / whiteCount
        val bw = kw * 0.62f
        val bh = size.height * 0.6f
        // white keys
        for (i in 0 until whiteCount) {
            val pitch = basePitch + (i / 7) * 12 + WHITE_OFFSETS[i % 7]
            val on = pitch in pressed
            drawRoundRect(
                color = if (on) accent else Studio.KeyWhite,
                topLeft = Offset(i * kw + 1f, 0f),
                size = Size(kw - 2f, size.height - 2f),
                cornerRadius = CornerRadius(5f, 5f)
            )
            if (pitch % 12 == 0) {
                drawContext.canvas.nativeCanvas.drawText(
                    noteName(pitch), i * kw + kw * 0.2f, size.height - 12f, keyLabelPaint
                )
            }
        }
        // black keys
        for (o in 0 until octaves) for ((wi, semi) in BLACK_AFTER) {
            val pitch = basePitch + o * 12 + semi
            val cx = (o * 7 + wi + 1) * kw
            val on = pitch in pressed
            drawRoundRect(
                color = if (on) accent else Studio.KeyBlack,
                topLeft = Offset(cx - bw / 2, 0f),
                size = Size(bw, bh),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }
    }
}

private val keyLabelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.parseColor("#555B66")
    textSize = 26f
    isFakeBoldText = true
}
