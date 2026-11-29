package com.beatforge.studio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatforge.studio.Screen
import com.beatforge.studio.StudioViewModel
import com.beatforge.studio.audio.SampleCategory
import com.beatforge.studio.model.DrumRows
import com.beatforge.studio.model.FxParams
import com.beatforge.studio.model.SamplerParams
import com.beatforge.studio.model.SynthParams
import com.beatforge.studio.model.Track
import com.beatforge.studio.model.TrackType
import com.beatforge.studio.model.Waveform
import com.beatforge.studio.ui.components.Knob
import com.beatforge.studio.ui.components.ModuleCard
import com.beatforge.studio.ui.components.StudioToggle
import com.beatforge.studio.ui.components.VuMeter
import com.beatforge.studio.ui.components.WaveformView
import com.beatforge.studio.ui.theme.Studio
import kotlin.math.pow
import kotlin.math.roundToInt

private fun cutoffHz(n: Float): Float = 80f * (20000f / 80f).pow(n)

private fun fmtSec(v: Float): String = if (v < 1f) "${(v * 1000).roundToInt()} ms" else String.format("%.2f s", v)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RackScreen(vm: StudioViewModel, compact: Boolean) {
    val track = vm.selectedTrack
    Column(
        Modifier
            .fillMaxSize()
            .background(Studio.Background)
    ) {
        TrackSelector(vm)
        if (track == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Добавьте дорожку в плейлисте", color = Studio.TextDim)
            }
            return
        }
        val knobSize = if (compact) 50.dp else 58.dp
        FlowRow(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                track.type.isSynth -> SynthModule(vm, track, knobSize)
                track.type == TrackType.SAMPLER -> SamplerModule(vm, track, knobSize)
                track.type == TrackType.DRUMS -> DrumKitModule(vm, track)
            }
            ChannelModule(vm, track, knobSize)
            MasterModule(vm, knobSize)
            PresetModule(vm, track)
        }
    }
}

@Composable
private fun TrackSelector(vm: StudioViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Studio.Panel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        vm.project.tracks.forEach { t ->
            val sel = t.id == vm.selectedTrackId
            val c = Color(t.color)
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) c.copy(alpha = 0.25f) else Studio.Card)
                    .border(1.dp, if (sel) c else Studio.Divider, RoundedCornerShape(6.dp))
                    .clickable { vm.selectedTrackId = t.id }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(trackIcon(t.type), null, tint = c, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(t.name, fontSize = 12.sp, color = Studio.Text, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SynthModule(vm: StudioViewModel, t: Track, ks: androidx.compose.ui.unit.Dp) {
    val s = t.synth
    fun set(f: (SynthParams) -> SynthParams) = vm.updateTrack(t.id, push = false) { it.copy(synth = f(it.synth)) }
    ModuleCard("Синтезатор · ${t.type.title}", accent = Color(t.color)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Waveform.entries.forEach { w ->
                StudioToggle(w.title, s.waveform == w, { vm.updateTrack(t.id) { it.copy(synth = it.synth.copy(waveform = w)) } }, width = 64.dp, height = 26.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row {
            Knob("Attack", s.attack, 0.001f..2f, { v -> set { it.copy(attack = v) } }, size = ks, default = 0.01f, onStart = vm::beginEdit, format = ::fmtSec)
            Knob("Decay", s.decay, 0.01f..2f, { v -> set { it.copy(decay = v) } }, size = ks, default = 0.25f, onStart = vm::beginEdit, format = ::fmtSec)
            Knob("Sustain", s.sustain, 0f..1f, { v -> set { it.copy(sustain = v) } }, size = ks, default = 0.6f, onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
            Knob("Release", s.release, 0.01f..3f, { v -> set { it.copy(release = v) } }, size = ks, default = 0.25f, onStart = vm::beginEdit, format = ::fmtSec)
        }
        Row {
            Knob("Cutoff", s.cutoff, 0f..1f, { v -> set { it.copy(cutoff = v) } }, size = ks, default = 0.75f, color = Studio.Green, onStart = vm::beginEdit,
                format = { val hz = cutoffHz(it); if (hz >= 1000) String.format("%.1f kHz", hz / 1000) else "${hz.roundToInt()} Hz" })
            Knob("Reso", s.resonance, 0f..1f, { v -> set { it.copy(resonance = v) } }, size = ks, default = 0.2f, color = Studio.Green, onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
            Knob("Detune", s.detune, 0f..1f, { v -> set { it.copy(detune = v) } }, size = ks, default = 0f, onStart = vm::beginEdit, format = { "${(it * 30).roundToInt()} ct" })
            Knob("Gain", s.gain, 0f..1f, { v -> set { it.copy(gain = v) } }, size = ks, default = 0.8f, onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Тест: ", fontSize = 11.sp, color = Studio.TextDim)
            listOf(48, 55, 60, 64, 67, 72).forEach { p ->
                Box(
                    Modifier
                        .padding(2.dp)
                        .size(34.dp, 26.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Studio.Panel)
                        .clickable { vm.previewShort(t, p) },
                    contentAlignment = Alignment.Center
                ) { Text(noteName(p), fontSize = 10.sp, color = Studio.Text) }
            }
        }
    }
}

@Composable
private fun SamplerModule(vm: StudioViewModel, t: Track, ks: androidx.compose.ui.unit.Dp) {
    val sp = t.sampler
    val sample = vm.library.cached(sp.sampleId)
    fun set(f: (SamplerParams) -> SamplerParams) = vm.updateTrack(t.id, push = false) { it.copy(sampler = f(it.sampler)) }
    ModuleCard("Сэмплер", accent = Color(t.color)) {
        Text(
            vm.library.displayName(sp.sampleId) + (sample?.let { String.format("  ·  %.2f s", it.durationSec) } ?: ""),
            fontSize = 12.sp, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(300.dp)
        )
        Spacer(Modifier.height(4.dp))
        WaveformView(
            sample?.peaks, Modifier.width(300.dp).height(70.dp).clip(RoundedCornerShape(4.dp)),
            color = Color(t.color), start = sp.start, end = sp.end, reverse = sp.reverse
        )
        Spacer(Modifier.height(6.dp))
        Row {
            Knob("Pitch", sp.pitch.toFloat(), -12f..12f, { v -> set { it.copy(pitch = v.roundToInt()) } }, size = ks, steps = 24, default = 0f, onStart = vm::beginEdit,
                format = { val i = it.roundToInt(); if (i > 0) "+$i st" else "$i st" })
            Knob("Start", sp.start, 0f..1f, { v -> set { it.copy(start = v.coerceAtMost(it.end - 0.01f)) } }, size = ks, default = 0f, onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
            Knob("End", sp.end, 0f..1f, { v -> set { it.copy(end = v.coerceAtLeast(it.start + 0.01f)) } }, size = ks, default = 1f, onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
        }
        Row {
            Knob("Fade In", sp.fadeIn, 0f..500f, { v -> set { it.copy(fadeIn = v) } }, size = ks, default = 2f, color = Studio.Green, onStart = vm::beginEdit, format = { "${it.roundToInt()} ms" })
            Knob("Fade Out", sp.fadeOut, 0f..1000f, { v -> set { it.copy(fadeOut = v) } }, size = ks, default = 10f, color = Studio.Green, onStart = vm::beginEdit, format = { "${it.roundToInt()} ms" })
            Column(Modifier.padding(top = 10.dp, start = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioToggle("REVERSE", sp.reverse, { vm.updateTrack(t.id) { it.copy(sampler = it.sampler.copy(reverse = !it.sampler.reverse)) } }, width = 84.dp, height = 28.dp)
                StudioToggle("▶ PREVIEW", false, { sample?.let { vm.engine.previewSample(it, sp) } }, width = 84.dp, height = 28.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RackButton(Icons.Filled.FolderOpen, "Выбрать звук") {
                vm.browserTab = SampleCategory.USER; vm.screen = Screen.BROWSER
            }
            RackButton(Icons.Filled.Mic, "Записать") {
                vm.browserTab = SampleCategory.RECORDING; vm.screen = Screen.BROWSER
            }
        }
    }
}

@Composable
private fun DrumKitModule(vm: StudioViewModel, t: Track) {
    ModuleCard("Драм-кит", accent = Color(t.color)) {
        val sel = vm.selectedEntry
        Text(
            if (sel != null) "Выбран в браузере: ${sel.name} — нажмите «←» чтобы назначить на строку"
            else "Выберите звук во вкладке «Звуки», чтобы заменить строку",
            fontSize = 10.sp, color = Studio.TextDim, modifier = Modifier.width(300.dp)
        )
        Spacer(Modifier.height(6.dp))
        for (row in 0 until DrumRows.COUNT) {
            val id = t.drumSamples.getOrNull(row)
            Row(
                Modifier
                    .width(300.dp)
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Studio.Panel)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(DrumRows.names[row], fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Studio.Text, modifier = Modifier.width(70.dp))
                Text(vm.library.displayName(id), fontSize = 11.sp, color = Studio.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                StudioToggle("▶", false, { vm.previewShort(t, row) }, width = 28.dp, height = 24.dp)
                Spacer(Modifier.width(4.dp))
                StudioToggle("←", false, { sel?.let { vm.assignDrumRow(t.id, row, it.id) } }, width = 28.dp, height = 24.dp)
                Spacer(Modifier.width(4.dp))
                StudioToggle("↺", false, { vm.assignDrumRow(t.id, row, DrumRows.defaultSamples[row]) }, width = 28.dp, height = 24.dp)
            }
        }
    }
}

@Composable
private fun ChannelModule(vm: StudioViewModel, t: Track, ks: androidx.compose.ui.unit.Dp) {
    val fx = t.fx
    fun set(f: (FxParams) -> FxParams) = vm.updateTrack(t.id, push = false) { it.copy(fx = f(it.fx)) }
    val lvl = vm.levelTick.let { vm.engine.trackLevel(t.id) }
    ModuleCard("Канал · ${t.name}", accent = Color(t.color)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Knob("Volume", t.volume, 0f..1f, { v -> vm.setTrackVolume(t.id, v) }, size = ks, default = 0.8f, onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
            Knob("Pan", t.pan, -1f..1f, { v -> vm.setTrackPan(t.id, v) }, size = ks, default = 0f, onStart = vm::beginEdit,
                format = { val p = (it * 100).roundToInt(); when { p < 0 -> "L${-p}"; p > 0 -> "R$p"; else -> "C" } })
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioToggle("M", t.mute, { vm.toggleMute(t.id) }, activeColor = Studio.Red)
                    StudioToggle("S", t.solo, { vm.toggleSolo(t.id) }, activeColor = Studio.Yellow)
                }
                VuMeter(lvl, lvl, Modifier.size(56.dp, 12.dp), segments = 12, vertical = false)
            }
        }
        Row {
            Knob("Delay Mix", fx.delayMix, 0f..1f, { v -> set { it.copy(delayMix = v) } }, size = ks, default = 0f, color = Color(0xFF3B82F6), onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
            Knob("Delay Time", fx.delayTime, 0.05f..1f, { v -> set { it.copy(delayTime = v) } }, size = ks, default = 0.375f, color = Color(0xFF3B82F6), onStart = vm::beginEdit, format = ::fmtSec)
            Knob("Feedback", fx.delayFeedback, 0f..0.9f, { v -> set { it.copy(delayFeedback = v) } }, size = ks, default = 0.35f, color = Color(0xFF3B82F6), onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
            Knob("Reverb Mix", fx.reverbMix, 0f..1f, { v -> set { it.copy(reverbMix = v) } }, size = ks, default = 0f, color = Color(0xFFA855F7), onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
        }
    }
}

@Composable
private fun MasterModule(vm: StudioViewModel, ks: androidx.compose.ui.unit.Dp) {
    ModuleCard("Мастер", accent = Studio.Accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Knob("Master Vol", vm.project.masterVolume, 0f..1f, { vm.setMasterVolume(it) }, size = ks + 10.dp, default = 0.85f, onStart = vm::beginEdit, format = { "${(it * 100).roundToInt()}%" })
            Spacer(Modifier.width(10.dp))
            VuMeter(vm.masterLevelL, vm.masterLevelR, Modifier.size(22.dp, 110.dp), segments = 20)
            Spacer(Modifier.width(8.dp))
            Column {
                Text("L ${dbText(vm.masterLevelL)}", fontSize = 10.sp, color = Studio.TextDim)
                Text("R ${dbText(vm.masterLevelR)}", fontSize = 10.sp, color = Studio.TextDim)
                Spacer(Modifier.height(4.dp))
                Text("Soft-clip\nлимитер вкл.", fontSize = 9.sp, color = Studio.Green)
            }
        }
    }
}

private fun dbText(v: Float): String =
    if (v <= 0.0001f) "-∞ dB" else String.format("%.1f dB", 20 * kotlin.math.log10(v))

@Composable
private fun PresetModule(vm: StudioViewModel, t: Track) {
    var name by remember { mutableStateOf("") }
    ModuleCard("Пресеты", accent = Studio.Yellow) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(32) },
                singleLine = true, placeholder = { Text("Имя пресета", fontSize = 12.sp) },
                modifier = Modifier.width(200.dp), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = Studio.Text)
            )
            Spacer(Modifier.width(6.dp))
            RackButton(Icons.Filled.Save, "Сохранить") { vm.savePreset(name); name = "" }
        }
        Spacer(Modifier.height(6.dp))
        Text("Нажмите на пресет, чтобы загрузить в «${t.name}»", fontSize = 10.sp, color = Studio.TextDim)
        Spacer(Modifier.height(4.dp))
        Column(Modifier.width(300.dp)) {
            vm.presets.forEach { p ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Studio.Panel)
                        .clickable { vm.loadPreset(p) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.PlayArrow, null, tint = if (p.builtIn) Studio.TextDim else Studio.Accent, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(p.name, fontSize = 12.sp, color = Studio.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (p.builtIn) Text("factory", fontSize = 9.sp, color = Studio.TextDim)
                    else Icon(
                        Icons.Filled.Delete, "Удалить", tint = Studio.Red,
                        modifier = Modifier.size(18.dp).clickable { vm.deletePreset(p) }
                    )
                }
            }
        }
    }
}

@Composable
fun RackButton(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color = Studio.Accent, onClick: () -> Unit) {
    Row(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Studio.Panel)
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 12.sp, color = Studio.Text)
    }
}
