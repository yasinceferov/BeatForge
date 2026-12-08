package com.beatforge.studio.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beatforge.studio.StudioViewModel
import com.beatforge.studio.audio.SampleCategory
import com.beatforge.studio.audio.SampleEntry
import com.beatforge.studio.model.TrackColors
import com.beatforge.studio.model.TrackType
import com.beatforge.studio.ui.theme.Studio

private enum class AddTab(val title: String, val icon: ImageVector) {
    INSTRUMENTS("Инструменты", Icons.Filled.Piano),
    BUILTIN("Звуки", Icons.Filled.LibraryMusic),
    MY("Мои", Icons.Filled.GraphicEq),
    PACKS("Паки", Icons.Filled.Inventory2)
}

/**
 * The "+" dialog (like FL Studio Mobile's "Add instrument / sample"):
 * choose a synth or drum kit, or pick ANY sound (built-in, own, recorded, from a pack) —
 * it becomes a playable instrument and the piano keyboard opens right away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddDialog(
    vm: StudioViewModel,
    onImportFiles: () -> Unit,
    onImportZip: () -> Unit,
    onImportFolder: () -> Unit,
    onRecord: () -> Unit
) {
    var tab by remember { mutableStateOf(AddTab.INSTRUMENTS) }
    var picked by remember { mutableStateOf<SampleEntry?>(null) }

    LaunchedEffect(Unit) { vm.refreshLists() }

    Dialog(
        onDismissRequest = { vm.stopPreview(); vm.addDialogOpen = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Studio.Background)
                .border(1.dp, Studio.Divider, RoundedCornerShape(12.dp))
        ) {
            // header
            Row(
                Modifier.fillMaxWidth().background(Studio.Panel).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Add, null, tint = Studio.Accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Добавить на дорожку", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Studio.Text, modifier = Modifier.weight(1f))
                Icon(
                    Icons.Filled.Close, "Закрыть", tint = Studio.TextDim,
                    modifier = Modifier.size(32.dp).clip(RoundedCornerShape(16.dp)).clickable { vm.stopPreview(); vm.addDialogOpen = false }.padding(5.dp)
                )
            }
            // tabs
            Row(Modifier.fillMaxWidth().background(Studio.Panel)) {
                AddTab.entries.forEach { t ->
                    val sel = t == tab
                    Column(
                        Modifier.weight(1f).clickable { tab = t; picked = null }.padding(top = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(t.icon, null, tint = if (sel) Studio.Accent else Studio.TextDim, modifier = Modifier.size(18.dp))
                        Text(t.title, fontSize = 11.sp, color = if (sel) Studio.Text else Studio.TextDim, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (sel) Studio.Accent else Color.Transparent))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    AddTab.INSTRUMENTS -> InstrumentGrid(vm)
                    AddTab.BUILTIN -> SoundList(vm, vm.builtinEntries, picked, { picked = it }, null)
                    AddTab.MY -> SoundList(
                        vm, vm.userEntries + vm.recEntries, picked, { picked = it },
                        emptyHint = "Пока пусто. Импортируйте файлы или запишите звук.",
                        top = {
                            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                RackButton(Icons.Filled.Add, "Файлы…", onClick = onImportFiles)
                                RackButton(Icons.Filled.Mic, "Запись", Studio.Red) { vm.addDialogOpen = false; onRecord() }
                            }
                        }
                    )
                    AddTab.PACKS -> PackPicker(vm, picked, { picked = it }, onImportZip, onImportFolder)
                }
            }
            // bottom action bar for a picked sound
            val p = picked
            if (p != null && tab != AddTab.INSTRUMENTS) {
                Row(
                    Modifier.fillMaxWidth().background(Studio.Panel).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Нажмите «Добавить» — звук появится на пианино", fontSize = 10.sp, color = Studio.TextDim)
                    }
                    RackButton(Icons.Filled.PlayArrow, "Слушать", Studio.Green) { vm.previewId(p.id) }
                    Spacer(Modifier.width(6.dp))
                    Row(
                        Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Studio.Accent)
                            .clickable { vm.stopPreview(); vm.addSampleInstrument(p.id, p.name) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Piano, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Добавить", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }
            }
        }
    }
}

@Composable
private fun InstrumentGrid(vm: StudioViewModel) {
    val items = listOf(
        Triple(TrackType.SYNTH_LEAD, "Играйте мелодию: пила + фильтр", 0),
        Triple(TrackType.SYNTH_BASS, "Мощный бас на квадрате", 1),
        Triple(TrackType.PAD, "Мягкий пэд с реверберацией", 2),
        Triple(TrackType.DRUMS, "6 падов: Kick, Snare, Hat, Open, Clap, 808", 3),
        Triple(TrackType.SAMPLER, "Пустой сэмплер (выберите звук позже)", 4)
    )
    LazyColumn(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(items) { (type, desc, idx) ->
            val c = Color(TrackColors.palette[(vm.project.tracks.size + idx) % TrackColors.palette.size])
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Studio.Card)
                    .border(1.dp, Studio.Divider, RoundedCornerShape(8.dp))
                    .clickable { vm.addInstrument(type) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(c.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                    Icon(trackIcon(type), null, tint = c, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(type.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Studio.Text)
                    Text(desc, fontSize = 11.sp, color = Studio.TextDim)
                }
                Icon(Icons.Filled.Add, null, tint = Studio.Accent)
            }
        }
    }
}

@Composable
private fun SoundList(
    vm: StudioViewModel,
    entries: List<SampleEntry>,
    picked: SampleEntry?,
    onPick: (SampleEntry) -> Unit,
    emptyHint: String?,
    top: (@Composable () -> Unit)? = null
) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        if (top != null) item { top() }
        if (entries.isEmpty() && emptyHint != null) {
            item { Text(emptyHint, color = Studio.TextDim, fontSize = 12.sp, modifier = Modifier.padding(12.dp)) }
        }
        items(entries, key = { it.id }) { e ->
            SoundRow(e.name, picked?.id == e.id, Icons.Filled.GraphicEq) {
                onPick(e); vm.previewId(e.id)
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SoundRow(name: String, selected: Boolean, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Studio.Accent.copy(alpha = 0.18f) else Studio.Card)
            .border(1.dp, if (selected) Studio.Accent else Studio.Divider, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) Studio.Accent else Studio.TextDim, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(name, fontSize = 13.sp, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackPicker(
    vm: StudioViewModel,
    picked: SampleEntry?,
    onPick: (SampleEntry) -> Unit,
    onImportZip: () -> Unit,
    onImportFolder: () -> Unit
) {
    LaunchedEffect(Unit) { vm.refreshPacks() }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item {
            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RackButton(Icons.Filled.FolderZip, "Импорт ZIP", onClick = onImportZip)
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
                    Text("/ " + vm.packPath.replace("/", " / "), fontSize = 12.sp, color = Studio.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            item {
                Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RackButton(Icons.Filled.Piano, "Драм-кит из папки", Studio.Green) { vm.drumKitFromFolder(vm.packPath) }
                }
            }
        }
        if (vm.packNodes.isEmpty()) {
            item {
                Text(
                    if (vm.packPath.isEmpty()) "Паков пока нет.\nИмпортируйте ZIP-архив или целую папку со звуками — все файлы (wav/mp3/ogg/m4a/flac) добавятся сразу, с сохранением папок."
                    else "Папка пуста",
                    color = Studio.TextDim, fontSize = 12.sp, modifier = Modifier.padding(12.dp)
                )
            }
        }
        items(vm.packNodes, key = { it.relPath }) { n ->
            if (n.isDir) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(6.dp)).background(Studio.Card)
                        .border(1.dp, Studio.Divider, RoundedCornerShape(6.dp))
                        .clickable { vm.openPackDir(n.relPath) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Folder, null, tint = Studio.Yellow, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(n.name, fontSize = 13.sp, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${n.childCount}", fontSize = 11.sp, color = Studio.TextDim)
                }
            } else {
                SoundRow(n.name, picked?.id == n.sampleId, Icons.Filled.GraphicEq) {
                    onPick(vm.library.entryFor(n.sampleId)); vm.previewId(n.sampleId)
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}
