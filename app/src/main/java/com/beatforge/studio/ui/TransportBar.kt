package com.beatforge.studio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatforge.studio.StudioViewModel
import com.beatforge.studio.model.STEPS_PER_BAR
import com.beatforge.studio.ui.components.VuMeter
import com.beatforge.studio.ui.theme.MonoStyle
import com.beatforge.studio.ui.theme.Studio
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun TransportBar(
    vm: StudioViewModel,
    onBpmEdit: () -> Unit,
    onSave: () -> Unit,
    onLoad: () -> Unit,
    onExport: () -> Unit
) {
    val p = vm.project
    Row(
        Modifier
            .fillMaxWidth()
            .background(Studio.Panel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        TransportButton(if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, vm.isPlaying, Studio.Green) { vm.togglePlay() }
        TransportButton(Icons.Filled.Stop, false) { vm.stop() }
        TransportButton(Icons.Filled.Repeat, p.loopEnabled) { vm.toggleLoop() }
        TransportButton(Icons.Filled.Timer, vm.metronome) { vm.toggleMetronome() }

        Spacer(Modifier.width(4.dp))
        // ---- BPM ----
        TransportButton(Icons.Filled.Remove, false, small = true) { vm.setBpm(p.bpm - 1) }
        var dragAcc by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Studio.Background)
                .border(1.dp, Studio.Divider, RoundedCornerShape(6.dp))
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAcc = vm.project.bpm.toFloat(); vm.beginEdit() }
                    ) { change, dx ->
                        change.consume()
                        dragAcc = (dragAcc + dx / 8f).coerceIn(60f, 200f)
                        vm.setBpmLive(dragAcc.roundToInt())
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { onBpmEdit() }) }
                .padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${p.bpm}", style = MonoStyle, color = Studio.Accent)
                Spacer(Modifier.width(3.dp))
                Text("BPM", fontSize = 9.sp, color = Studio.TextDim)
            }
        }
        TransportButton(Icons.Filled.Add, false, small = true) { vm.setBpm(p.bpm + 1) }

        Spacer(Modifier.width(4.dp))
        // ---- Position counter BAR : BEAT : STEP ----
        val pos = vm.position
        val bar = floor(pos / STEPS_PER_BAR).toInt() + 1
        val inBar = pos - (bar - 1) * STEPS_PER_BAR
        val beat = floor(inBar / 4).toInt() + 1
        val step = floor(inBar % 4).toInt() + 1
        Box(
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF0B0D10))
                .border(1.dp, Studio.Divider, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(String.format("%02d : %d : %02d", bar, beat, step), style = MonoStyle, color = Studio.Green)
        }

        VuMeter(vm.masterLevelL, vm.masterLevelR, Modifier.size(14.dp, 30.dp), segments = 10)

        Spacer(Modifier.width(4.dp))
        TransportButton(Icons.AutoMirrored.Filled.Undo, false, enabled = vm.canUndo) { vm.undo() }
        TransportButton(Icons.Filled.Save, false) { onSave() }
        TransportButton(Icons.Filled.FolderOpen, false) { onLoad() }
        Box(
            Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Studio.Accent)
                .clickable { onExport() }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FileDownload, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("WAV", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    active: Boolean,
    activeColor: Color = Studio.Accent,
    small: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val s = if (small) 28.dp else 34.dp
    Box(
        Modifier
            .size(s)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) activeColor.copy(alpha = 0.22f) else Studio.Card)
            .border(1.dp, if (active) activeColor else Studio.Divider, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, null,
            tint = when {
                !enabled -> Studio.TextDim.copy(alpha = 0.4f)
                active -> activeColor
                else -> Studio.Text
            },
            modifier = Modifier.size(if (small) 16.dp else 20.dp)
        )
    }
}
