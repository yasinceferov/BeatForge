package com.beatforge.studio

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewTimeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.beatforge.studio.audio.ExportResult
import com.beatforge.studio.model.DemoProjects
import com.beatforge.studio.model.Track
import com.beatforge.studio.ui.AddDialog
import com.beatforge.studio.ui.KeyboardPanel
import com.beatforge.studio.ui.PianoRollScreen
import com.beatforge.studio.ui.PlaylistScreen
import com.beatforge.studio.ui.RackScreen
import com.beatforge.studio.ui.SampleBrowserScreen
import com.beatforge.studio.ui.TransportBar
import com.beatforge.studio.ui.components.MiniSlider
import com.beatforge.studio.ui.theme.BeatForgeTheme
import com.beatforge.studio.ui.theme.Studio
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val vm: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            BeatForgeTheme {
                Surface(Modifier.fillMaxSize(), color = Studio.Background) {
                    StudioApp(vm, onExit = { finish() })
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onAppStart()
    }

    override fun onStop() {
        if (!isChangingConfigurations) vm.onAppStop()
        super.onStop()
    }
}

private enum class DialogKind { NONE, BPM, SAVE, LOAD, EXIT }

@Composable
fun StudioApp(vm: StudioViewModel, onExit: () -> Unit) {
    val context = LocalContext.current
    var dialog by remember { mutableStateOf(DialogKind.NONE) }
    var trackMenu by remember { mutableStateOf<Track?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importSample(uri)
    }
    val multiImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importManySamples(uris)
    }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importZipPack(uri)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.importFolderPack(uri)
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startRecording() else vm.message = "Нет разрешения на микрофон"
    }
    val requestRecord: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            vm.startRecording()
        } else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    val launchImport: () -> Unit = {
        multiImportLauncher.launch(arrayOf("audio/*", "application/ogg"))
    }
    val launchZip: () -> Unit = {
        zipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
    }
    val launchFolder: () -> Unit = { folderLauncher.launch(null) }

    // Back: return to playlist first, then confirm exit (protects against accidental closing).
    BackHandler {
        if (vm.screen != Screen.PLAYLIST) vm.screen = Screen.PLAYLIST else dialog = DialogKind.EXIT
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Studio.Background)
            .safeDrawingPadding()
    ) {
        val landscape = maxWidth > maxHeight
        val compact = maxWidth < 600.dp

        Column(Modifier.fillMaxSize()) {
            TransportBar(
                vm,
                onBpmEdit = { dialog = DialogKind.BPM },
                onSave = { dialog = DialogKind.SAVE },
                onLoad = { vm.refreshLists(); dialog = DialogKind.LOAD },
                onExport = { vm.exportWav() }
            )
            Box(Modifier.fillMaxWidth().height(1.dp).background(Studio.Divider))
            if (landscape) {
                Row(Modifier.weight(1f)) {
                    NavRail(vm)
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Studio.Divider))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Box(Modifier.weight(1f)) { ScreenContent(vm, compact, launchImport, requestRecord, launchZip, launchFolder) { trackMenu = it } }
                        if (vm.keyboardOpen) KeyboardPanel(vm, compact)
                    }
                }
            } else {
                Box(Modifier.weight(1f)) {
                    ScreenContent(vm, compact, launchImport, requestRecord, launchZip, launchFolder) { trackMenu = it }
                }
                if (vm.keyboardOpen) KeyboardPanel(vm, compact)
                Box(Modifier.fillMaxWidth().height(1.dp).background(Studio.Divider))
                BottomNav(vm)
            }
        }

        // Snackbar-like message
        vm.message?.let { msg ->
            LaunchedEffect(msg) {
                delay(2600)
                if (vm.message == msg) vm.message = null
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (landscape) 16.dp else 70.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Studio.Card)
                    .clickable { vm.message = null }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(msg, color = Studio.Text, fontSize = 13.sp)
            }
        }
    }

    when (dialog) {
        DialogKind.BPM -> BpmDialog(vm.project.bpm, onDismiss = { dialog = DialogKind.NONE }) { vm.setBpm(it); dialog = DialogKind.NONE }
        DialogKind.SAVE -> SaveDialog(vm.project.name, onDismiss = { dialog = DialogKind.NONE }) { vm.saveProject(it); dialog = DialogKind.NONE }
        DialogKind.LOAD -> LoadDialog(vm, onDismiss = { dialog = DialogKind.NONE })
        DialogKind.EXIT -> AlertDialog(
            onDismissRequest = { dialog = DialogKind.NONE },
            containerColor = Studio.Card,
            title = { Text("Выйти из студии?") },
            text = { Text("Проект будет автоматически сохранён.") },
            confirmButton = { TextButton(onClick = { dialog = DialogKind.NONE; vm.autosave(); onExit() }) { Text("Выйти", color = Studio.Accent) } },
            dismissButton = { TextButton(onClick = { dialog = DialogKind.NONE }) { Text("Остаться", color = Studio.TextDim) } }
        )
        DialogKind.NONE -> {}
    }

    trackMenu?.let { t -> TrackMenuDialog(vm, t) { trackMenu = null } }

    if (vm.addDialogOpen) {
        AddDialog(vm, onImportFiles = launchImport, onImportZip = launchZip, onImportFolder = launchFolder, onRecord = {
            vm.browserTab = com.beatforge.studio.audio.SampleCategory.RECORDING; vm.screen = Screen.BROWSER
        })
    }

    vm.packBusy?.let { b ->
        AlertDialog(
            onDismissRequest = {},
            containerColor = Studio.Card,
            title = { Text("Импорт пака") },
            text = {
                Column {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp), color = Studio.Accent, trackColor = Studio.Divider)
                    Spacer(Modifier.height(8.dp))
                    Text(b, fontSize = 12.sp, color = Studio.TextDim)
                }
            },
            confirmButton = {}
        )
    }

    vm.exportProgress?.let { p ->
        AlertDialog(
            onDismissRequest = {},
            containerColor = Studio.Card,
            title = { Text("Экспорт WAV…") },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { p.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = Studio.Accent, trackColor = Studio.Divider
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${(p * 100).roundToInt()}%  ·  44100 Hz / 16-bit / stereo", fontSize = 12.sp, color = Studio.TextDim)
                }
            },
            confirmButton = {}
        )
    }

    vm.exportResult?.let { r -> ExportResultDialog(r) { vm.exportResult = null } }
}

@Composable
private fun ScreenContent(
    vm: StudioViewModel,
    compact: Boolean,
    onImport: () -> Unit,
    onRecord: () -> Unit,
    onImportZip: () -> Unit,
    onImportFolder: () -> Unit,
    onTrackMenu: (Track) -> Unit
) {
    // Exclude the editing area from system back/home edge gestures.
    Box(Modifier.fillMaxSize().systemGestureExclusion()) {
        when (vm.screen) {
            Screen.PLAYLIST -> PlaylistScreen(vm, compact, onTrackMenu)
            Screen.PIANO -> PianoRollScreen(vm, compact)
            Screen.RACK -> RackScreen(vm, compact)
            Screen.BROWSER -> SampleBrowserScreen(vm, compact, onImport, onRecord, onImportZip, onImportFolder)
        }
    }
}

private fun screenIcon(s: Screen): ImageVector = when (s) {
    Screen.PLAYLIST -> Icons.Filled.ViewTimeline
    Screen.PIANO -> Icons.Filled.Piano
    Screen.RACK -> Icons.Filled.Tune
    Screen.BROWSER -> Icons.Filled.LibraryMusic
}

@Composable
private fun NavRail(vm: StudioViewModel) {
    Column(
        Modifier.width(68.dp).fillMaxHeight().background(Studio.Panel).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Screen.entries.forEach { s -> NavItem(s, vm.screen == s, Modifier.fillMaxWidth()) { vm.screen = s } }
        KeysToggle(vm, Modifier.fillMaxWidth())
    }
}

@Composable
private fun BottomNav(vm: StudioViewModel) {
    Row(Modifier.fillMaxWidth().background(Studio.Panel).padding(vertical = 4.dp)) {
        Screen.entries.forEach { s -> NavItem(s, vm.screen == s, Modifier.weight(1f)) { vm.screen = s } }
        KeysToggle(vm, Modifier.weight(1f))
    }
}

@Composable
private fun KeysToggle(vm: StudioViewModel, modifier: Modifier) {
    val on = vm.keyboardOpen
    Column(
        modifier.clickable { if (on) vm.recordArmed = false; vm.keyboardOpen = !on }.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(10.dp))
                .background(if (on) Studio.Green.copy(alpha = 0.22f) else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 3.dp)
        ) { Icon(Icons.Filled.Piano, "Клавиши", tint = if (on) Studio.Green else Studio.TextDim, modifier = Modifier.size(22.dp)) }
        Text("Клавиши", fontSize = 10.sp, color = if (on) Studio.Text else Studio.TextDim, maxLines = 1)
    }
}

@Composable
private fun NavItem(s: Screen, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) Studio.Accent.copy(alpha = 0.2f) else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 3.dp)
        ) {
            Icon(screenIcon(s), s.title, tint = if (selected) Studio.Accent else Studio.TextDim, modifier = Modifier.size(22.dp))
        }
        Text(s.title, fontSize = 10.sp, color = if (selected) Studio.Text else Studio.TextDim, maxLines = 1)
    }
}

@Composable
private fun BpmDialog(current: Int, onDismiss: () -> Unit, onSet: (Int) -> Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    val value = text.toIntOrNull()
    val valid = value != null && value in 60..200
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Studio.Card,
        title = { Text("Темп (BPM)") },
        text = {
            Column {
                OutlinedTextField(
                    text, { text = it.filter(Char::isDigit).take(3) },
                    singleLine = true, isError = !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("От 60 до 200") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(70, 90, 120, 140, 174).forEach { b ->
                        TextButton(onClick = { text = b.toString() }) { Text("$b", color = Studio.Accent) }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSet(value ?: current) }) { Text("OK", color = if (valid) Studio.Accent else Studio.TextDim) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Studio.TextDim) } }
    )
}

@Composable
private fun SaveDialog(currentName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(if (currentName.startsWith("Demo:")) "Мой бит" else currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Studio.Card,
        title = { Text("Сохранить проект") },
        text = { OutlinedTextField(text, { text = it.take(40) }, singleLine = true, label = { Text("Название") }) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSave(text.trim()) }) { Text("Сохранить", color = Studio.Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Studio.TextDim) } }
    )
}

@Composable
private fun LoadDialog(vm: StudioViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Studio.Card,
        title = { Text("Открыть проект") },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item { Text("ДЕМО", fontSize = 10.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold) }
                items(DemoProjects.names) { name ->
                    ProjectRow(name, Icons.Filled.Star, Studio.Yellow, onClick = { vm.loadProject(name); onDismiss() })
                }
                item {
                    ProjectRow("Новый пустой проект", Icons.Filled.FolderOpen, Studio.Green, onClick = { vm.newProject(); onDismiss() })
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("МОИ ПРОЕКТЫ", fontSize = 10.sp, color = Studio.TextDim, fontWeight = FontWeight.Bold)
                }
                if (vm.savedProjects.isEmpty()) {
                    item { Text("Нет сохранённых проектов", fontSize = 12.sp, color = Studio.TextDim, modifier = Modifier.padding(vertical = 8.dp)) }
                }
                items(vm.savedProjects) { name ->
                    ProjectRow(name, Icons.Filled.FolderOpen, Studio.Accent,
                        onClick = { vm.loadProject(name); onDismiss() },
                        onDelete = { vm.deleteProject(name) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = Studio.TextDim) } }
    )
}

@Composable
private fun ProjectRow(name: String, icon: ImageVector, tint: Color, onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Studio.Panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(name, fontSize = 13.sp, color = Studio.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (onDelete != null) {
            Icon(Icons.Filled.Delete, "Удалить", tint = Studio.Red, modifier = Modifier.size(22.dp).clickable { onDelete() })
        }
    }
}

@Composable
private fun TrackMenuDialog(vm: StudioViewModel, track: Track, onDismiss: () -> Unit) {
    val t = vm.project.tracks.firstOrNull { it.id == track.id }
    if (t == null) {
        LaunchedEffect(track.id) { onDismiss() }
        return
    }
    var name by remember(t.id) { mutableStateOf(t.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (name != t.name) vm.renameTrack(t.id, name); onDismiss() },
        containerColor = Studio.Card,
        title = { Text("Дорожка · ${t.type.title}") },
        text = {
            Column {
                OutlinedTextField(name, { name = it.take(24) }, singleLine = true, label = { Text("Название") })
                Spacer(Modifier.height(10.dp))
                val pan = (t.pan * 100).roundToInt()
                Text("Панорама: ${when { pan < 0 -> "L${-pan}"; pan > 0 -> "R$pan"; else -> "C" }}", fontSize = 12.sp, color = Studio.TextDim)
                MiniSlider((t.pan + 1f) / 2f, { vm.setTrackPan(t.id, it * 2f - 1f) }, onStart = vm::beginEdit)
                Spacer(Modifier.height(6.dp))
                Text("Громкость: ${(t.volume * 100).roundToInt()}%", fontSize = 12.sp, color = Studio.TextDim)
                MiniSlider(t.volume, { vm.setTrackVolume(t.id, it) }, color = Color(t.color), onStart = vm::beginEdit)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        if (name != t.name) vm.renameTrack(t.id, name)
                        vm.selectedTrackId = t.id; vm.screen = Screen.RACK; onDismiss()
                    }) { Text("Открыть рэк", color = Studio.Accent) }
                    TextButton(onClick = { confirmDelete = true }) { Text("Удалить", color = Studio.Red) }
                }
                if (confirmDelete) {
                    Text("Удалить дорожку и все её клипы? (можно отменить через Undo)", fontSize = 12.sp, color = Studio.Red)
                    TextButton(onClick = { vm.deleteTrack(t.id); onDismiss() }) { Text("Да, удалить", color = Studio.Red) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name != t.name) vm.renameTrack(t.id, name); onDismiss() }) { Text("Готово", color = Studio.Accent) }
        }
    )
}

@Composable
private fun ExportResultDialog(r: ExportResult, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Studio.Card,
        title = { Text("Экспорт завершён") },
        text = { Text("Файл сохранён:\n${r.location}") },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "audio/wav"
                        putExtra(Intent.EXTRA_STREAM, r.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(Intent.createChooser(share, "Поделиться WAV")) }
                }) { Text("Поделиться", color = Studio.Accent) }
                TextButton(onClick = {
                    val open = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(r.uri, "audio/wav")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try { context.startActivity(open) } catch (_: ActivityNotFoundException) {
                        runCatching { context.startActivity(Intent.createChooser(open, "Открыть WAV")) }
                    }
                }) { Text("Открыть", color = Studio.Green) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = Studio.TextDim) } }
    )
}
