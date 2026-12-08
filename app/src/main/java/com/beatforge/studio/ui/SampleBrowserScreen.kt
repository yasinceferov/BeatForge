package com.beatforge.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatforge.studio.StudioViewModel
import com.beatforge.studio.audio.SampleCategory
import com.beatforge.studio.audio.SampleEntry
import com.beatforge.studio.model.DrumRows
import com.beatforge.studio.model.TrackType
import com.beatforge.studio.ui.components.WaveformView
import com.beatforge.studio.ui.theme.MonoStyle
import com.beatforge.studio.ui.theme.Studio

@Composable
fun SampleBrowserScreen(
    vm: StudioViewModel,
    compact: Boolean,
    onImport: () -> Unit,
    onRecord: () -> Unit,
    onImportZip: () -> Unit,
    onImportFolder: () -> Unit
) {
    var renaming by remember { mutableStateOf<SampleEntry?>(null) }
    var deleting by remember { mutableStateOf<SampleEntry?>(null) }

    if (compact) {
        Column(Modifier.fillMaxSize().background(Studio.Background)) {
            BrowserTabs(vm, Modifier.fillMaxWidth())
            Box(Modifier.weight(1f)) {
                EntryList(vm, onImport, onRecord, onImportZip, onImportFolder, { renaming = it }, { deleting = it })
            }
            DetailPanel(vm, Modifier.fillMaxWidth().background(Studio.Panel).padding(8.dp))
        }
    } else {
        Row(Modifier.fillMaxSize().background(Studio.Background)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                BrowserTabs(vm, Modifier.fillMaxWidth())
                Box(Modifier.weight(1f)) {
                    EntryList(vm, onImport, onRecord, onImportZip, onImportFolder, { renaming = it }, { deleting = it })
                }
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Studio.Divider))
            DetailPanel(
                vm,
                Modifier.weight(1.1f).fillMaxHeight().background(Studio.Panel)
                    .verticalScroll(rememberScrollState()).padding(10.dp)
            )
        }
    }

    renaming?.let { e ->
        var text by remember(e.id) { mutableStateOf(e.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            containerColor = Studio.Card,
            title = { Text("Переименовать") },
            text = {
                OutlinedTextField(text, { text = it.take(40) }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { vm.renameEntry(e, text); renaming = null }) { Text("OK", color = Studio.Accent) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Отмена", color = Studio.TextDim) } }
        )
    }
    deleting?.let { e ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Studio.Card,
            title = { Text("Удалить звук?") },
            text = { Text("«${e.name}» будет удалён из памяти устройства.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteEntry(e); deleting = null }) { Text("Удалить", color = Studio.Red) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена", color = Studio.TextDim) } }
        )
    }
}

@Composable
private fun BrowserTabs(vm: StudioViewModel, modifier: Modifier) {
    Row(modifier.background(Studio.Panel)) {
        listOf(
            Triple(SampleCategory.BUILTIN, "Встроенные", Icons.Filled.LibraryMusic),
            Triple(SampleCategory.USER, "Мои звуки", Icons.Filled.GraphicEq),
            Triple(SampleCategory.RECORDING, "Записи", Icons.Filled.Mic),
            Triple(SampleCategory.PACK, "Паки", Icons.Filled.Inventory2)
        ).forEach { (cat, title, icon) ->
            val sel = vm.browserTab == cat
            Column(
                Modifier
                    .weight(1f)
                    .clickable { vm.browserTab = cat }
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = if (sel) Studio.Accent else Studio.TextDim, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(title, fontSize = 12.sp, color = if (sel) Studio.Text else Studio.TextDim, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (sel) Studio.Accent else Color.Transparent))
            }
        }
    }
}

@Composable
private fun EntryList(
    vm: StudioViewModel,
    onImport: () -> Unit,
    onRecord: () -> Unit,
    onImportZip: () -> Unit,
    onImportFolder: () -> Unit,
    onRename: (SampleEntry) -> Unit,
    onDelete: (SampleEntry) -> Unit
) {
    val entries = when (vm.browserTab) {
        SampleCategory.BUILTIN -> vm.builtinEntries
        SampleCategory.USER -> vm.userEntries
        SampleCategory.RECORDING -> vm.recEntries
        SampleCategory.PACK -> emptyList()
    }
    if (vm.browserTab == SampleCategory.PACK) {
        PackList(vm, onImportZip, onImportFolder)
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
        if (vm.browserTab == SampleCategory.USER) {
            item {
                Box(Modifier.padding(vertical = 6.dp)) {
                    RackButton(Icons.Filled.FileUpload, "Импорт .wav / .mp3 / .ogg / .m4a") { onImport() }
                }
            }
        }
        if (vm.browserTab == SampleCategory.RECORDING) {
            item { RecorderPanel(vm, onRecord) }
        }
        if (entries.isEmpty()) {
            item {
                Text(
                    when (vm.browserTab) {
                        SampleCategory.USER -> "Пока нет своих звуков. Импортируйте файл."
                        SampleCategory.RECORDING -> "Пока нет записей. Нажмите красную кнопку."
                        else -> ""
                    },
                    color = Studio.TextDim, fontSize = 12.sp, modifier = Modifier.padding(12.dp)
                )
            }
        }
        items(entries, key = { it.id }) { e ->
            val sel = vm.selectedEntry?.id == e.id
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) Studio.Accent.copy(alpha = 0.18f) else Studio.Card)
                    .border(1.dp, if (sel) Studio.Accent else Studio.Divider, RoundedCornerShape(6.dp))
                    .clickable { vm.selectEntry(e, preview = true) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    when (e.category) {
                        SampleCategory.BUILTIN -> Icons.Filled.LibraryMusic
                        SampleCategory.USER -> Icons.Filled.GraphicEq
                        SampleCategory.RECORDING -> Icons.Filled.Mic
                        SampleCategory.PACK -> Icons.Filled.Inventory2
                    },
                    null, tint = if (sel) Studio.Accent else Studio.TextDim, modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(e.name, fontSize = 13.sp, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (e.category != SampleCategory.BUILTIN) {
                    Icon(Icons.Filled.Edit, "Переименовать", tint = Studio.TextDim, modifier = Modifier.size(32.dp).clickable { onRename(e) }.padding(7.dp))
                    Icon(Icons.Filled.Delete, "Удалить", tint = Studio.Red, modifier = Modifier.size(32.dp).clickable { onDelete(e) }.padding(7.dp))
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun RecorderPanel(vm: StudioViewModel, onRecord: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Studio.Card)
            .border(1.dp, if (vm.isRecording) Studio.Red else Studio.Divider, RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (vm.isRecording) Studio.Red else Studio.Panel)
                .border(2.dp, Studio.Red, CircleShape)
                .clickable { if (vm.isRecording) vm.stopRecording() else onRecord() },
            contentAlignment = Alignment.Center
        ) {
            Icon(if (vm.isRecording) Icons.Filled.Stop else Icons.Filled.Mic, null, tint = if (vm.isRecording) Color.White else Studio.Red, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val secs = vm.recSeconds
            Text(
                if (vm.isRecording) String.format("● REC  %02d:%04.1f", (secs / 60).toInt(), secs % 60) else "Запись с микрофона",
                style = MonoStyle.copy(fontSize = 13.sp), color = if (vm.isRecording) Studio.Red else Studio.Text
            )
            Spacer(Modifier.height(6.dp))
            LevelBar(if (vm.isRecording) vm.recLevel else 0f, Modifier.fillMaxWidth().height(12.dp))
        }
    }
}

@Composable
private fun LevelBar(level: Float, modifier: Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(3.dp)).background(Studio.Background)) {
        val segs = 24
        val gap = 2f
        val w = (size.width - gap * (segs - 1)) / segs
        val lit = (level.coerceIn(0f, 1f) * segs).toInt()
        for (i in 0 until segs) {
            val f = i / (segs - 1f)
            val c = when { f < 0.65f -> Studio.Green; f < 0.87f -> Studio.Yellow; else -> Studio.Red }
            drawRect(if (i < lit) c else c.copy(alpha = 0.12f), Offset(i * (w + gap), 0f), Size(w, size.height))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailPanel(vm: StudioViewModel, modifier: Modifier) {
    val e = vm.selectedEntry
    val s = vm.selectedSample
    Column(modifier) {
        if (e == null) {
            Text("Выберите звук для предпрослушивания", color = Studio.TextDim, fontSize = 12.sp)
            return@Column
        }
        Text(e.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (s != null) String.format("%.2f s  ·  44100 Hz  ·  stereo", s.durationSec) else "Декодирование…",
            fontSize = 11.sp, color = Studio.TextDim
        )
        Spacer(Modifier.height(6.dp))
        WaveformView(s?.peaks, Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(6.dp)))
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RackButton(Icons.Filled.PlayArrow, "Preview", Studio.Green) { vm.previewSelected() }
            RackButton(Icons.Filled.Stop, "Стоп", Studio.TextDim) { vm.stopPreview() }
            RackButton(Icons.Filled.Add, "На сэмплер") { vm.addSelectedToSampler() }
        }
        val drumTrack = vm.selectedTrack?.takeIf { it.type == TrackType.DRUMS }
            ?: vm.project.tracks.firstOrNull { it.type == TrackType.DRUMS }
        if (drumTrack != null) {
            Spacer(Modifier.height(10.dp))
            Text("Назначить на строку драм-кита «${drumTrack.name}»:", fontSize = 11.sp, color = Studio.TextDim)
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (row in 0 until DrumRows.COUNT) {
                    val assigned = drumTrack.drumSamples.getOrNull(row) == e.id
                    ChipButton(DrumRows.names[row], assigned) {
                        vm.assignDrumRow(drumTrack.id, row, e.id)
                        vm.message = "«${e.name}» → ${DrumRows.names[row]}"
                    }
                }
            }
        }
    }
}

@Composable
private fun ChipButton(text: String, active: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) Studio.Accent else Studio.Card)
            .border(1.dp, if (active) Studio.Accent else Studio.Divider, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, fontSize = 11.sp, color = if (active) Color.Black else Studio.Text)
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackList(vm: StudioViewModel, onImportZip: () -> Unit, onImportFolder: () -> Unit) {
    var deleting by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
        item {
            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RackButton(Icons.Filled.FolderZip, "Импорт ZIP-пака", onClick = onImportZip)
                RackButton(Icons.Filled.Folder, "Импорт папки", onClick = onImportFolder)
            }
        }
        if (vm.packPath.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(6.dp)).background(Studio.Panel)
                        .clickable { vm.packUp() }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.ArrowBack, null, tint = Studio.Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("/ " + vm.packPath.replace("/", " / "), fontSize = 12.sp, color = Studio.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.Delete, "Удалить папку", tint = Studio.Red, modifier = Modifier.size(28.dp).clickable { deleting = vm.packPath }.padding(4.dp))
                }
            }
            item {
                Box(Modifier.padding(vertical = 4.dp)) {
                    RackButton(Icons.Filled.Add, "Драм-кит из папки", Studio.Green) { vm.drumKitFromFolder(vm.packPath) }
                }
            }
        }
        if (vm.packNodes.isEmpty()) {
            item {
                Text(
                    if (vm.packPath.isEmpty()) "Паков пока нет. Импортируйте ZIP-архив или папку со звуками — все файлы добавятся сразу, структура папок сохранится."
                    else "Папка пуста",
                    color = Studio.TextDim, fontSize = 12.sp, modifier = Modifier.padding(12.dp)
                )
            }
        }
        items(vm.packNodes, key = { it.relPath }) { n ->
            val sel = !n.isDir && vm.selectedEntry?.id == n.sampleId
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) Studio.Accent.copy(alpha = 0.18f) else Studio.Card)
                    .border(1.dp, if (sel) Studio.Accent else Studio.Divider, RoundedCornerShape(6.dp))
                    .clickable { if (n.isDir) vm.openPackDir(n.relPath) else vm.selectPackSound(n) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (n.isDir) Icons.Filled.Folder else Icons.Filled.GraphicEq, null,
                    tint = if (n.isDir) Studio.Yellow else if (sel) Studio.Accent else Studio.TextDim,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(n.name, fontSize = 13.sp, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (n.isDir) {
                    Text("${n.childCount}", fontSize = 11.sp, color = Studio.TextDim)
                    Icon(Icons.Filled.Delete, "Удалить", tint = Studio.Red, modifier = Modifier.size(32.dp).clickable { deleting = n.relPath }.padding(7.dp))
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
    deleting?.let { rel ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Studio.Card,
            title = { Text("Удалить?") },
            text = { Text("«${rel.substringAfterLast('/')}» и всё внутри будет удалено с устройства.") },
            confirmButton = { TextButton(onClick = { vm.deletePackPath(rel); deleting = null }) { Text("Удалить", color = Studio.Red) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена", color = Studio.TextDim) } }
        )
    }
}
