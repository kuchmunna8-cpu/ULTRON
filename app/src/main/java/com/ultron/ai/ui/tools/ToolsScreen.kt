@file:OptIn(ExperimentalMaterial3Api::class)
package com.ultron.ai.ui.tools

import android.app.Application
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultron.ai.brain.*
import com.ultron.ai.data.K
import com.ultron.ai.data.NoteEntity
import com.ultron.ai.data.ReminderEntity
import com.ultron.ai.ui.components.ScreenScaffold
import com.ultron.ai.ui.theme.UltronColors
import com.ultron.ai.ultron
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class FileItem(val name: String, val uri: Uri, val isDir: Boolean, val size: Long, val mime: String?)

data class ToolsUi(
    val weather: String = "", val translated: String = "", val vision: String = "",
    val attachLabel: String = "", val busy: Boolean = false, val calcHistory: List<String> = emptyList(),
    val files: List<FileItem> = emptyList(), val fileMsg: String = ""
)

class ToolsViewModel(private val app: Application) : AndroidViewModel(app) {
    private val c = app.ultron
    val notes = c.db.notes().all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val reminders = c.db.reminders().all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings = c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, com.ultron.ai.data.AppSettings())
    private val _ui = MutableStateFlow(ToolsUi())
    val ui: StateFlow<ToolsUi> = _ui.asStateFlow()
    private var attachment: Attachment? = null

    // Notes
    fun saveNote(n: NoteEntity?, title: String, body: String) {
        viewModelScope.launch {
            if (n == null) c.db.notes().insert(NoteEntity(title = title.ifBlank { "Untitled" }, body = body))
            else c.db.notes().update(n.copy(title = title.ifBlank { "Untitled" }, body = body, time = System.currentTimeMillis()))
        }
    }
    fun deleteNote(n: NoteEntity) { viewModelScope.launch { c.db.notes().delete(n) } }

    // Reminders
    fun addReminder(text: String, at: Long) { viewModelScope.launch { Reminders.add(app, text.ifBlank { "Reminder" }, at) } }
    fun deleteReminder(r: ReminderEntity) { viewModelScope.launch { Reminders.cancel(app, r.id); c.db.reminders().delete(r) } }

    // Calculator
    fun calc(expr: String) {
        val res = runCatching { Calc.format(Calc.eval(expr)) }.getOrElse { "Error: ${it.message}" }
        _ui.update { it.copy(calcHistory = (listOf("$expr = $res") + it.calcHistory).take(20)) }
    }
    fun openSystemCalc() { viewModelScope.launch { ActionExecutor.execute(app, PhoneAction("calculator")) } }

    // Weather
    fun weather(city: String) {
        val q = city.ifBlank { settings.value.city }
        if (q.isBlank()) { _ui.update { it.copy(weather = "Shehar ka naam daalo.") }; return }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val t = try { Weather.get(q) } catch (e: Exception) { "Mausam nahi mila: ${e.message}" }
            _ui.update { it.copy(busy = false, weather = t) }
        }
    }

    // Translator
    fun translate(text: String, target: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val r = c.assistant.oneShot(
                "Translate the following text into $target. Reply with only the translation.\n\n$text",
                "You are a precise translator. Output only the translated text, no notes."
            )
            _ui.update { it.copy(busy = false, translated = if (r is GeminiClient.Result.Ok) r.text else (r as GeminiClient.Result.Err).msg) }
        }
    }

    // Vision / PDF
    fun setAttachment(a: Attachment?, label: String) { attachment = a; _ui.update { it.copy(attachLabel = label, vision = "") } }
    fun setAttachmentError(msg: String) { _ui.update { it.copy(vision = msg) } }
    fun analyze(prompt: String) {
        val a = attachment ?: run { _ui.update { it.copy(vision = "Pehle image/PDF chuno.") }; return }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, vision = "") }
            val r = c.assistant.oneShot(prompt, "You are ULTRON, a helpful assistant. Explain in friendly Hinglish unless asked otherwise.", a)
            _ui.update { it.copy(busy = false, vision = if (r is GeminiClient.Result.Ok) r.text else (r as GeminiClient.Result.Err).msg) }
        }
    }

    // Files (SAF folder picked by user)
    fun setTree(uri: Uri) { viewModelScope.launch { c.settings.put(K.filesTree, uri.toString()); loadFiles(uri) } }
    fun loadFiles(uri: Uri? = null) {
        val tree = uri ?: settings.value.filesTree.takeIf { it.isNotBlank() }?.let { Uri.parse(it) } ?: return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                DocumentFile.fromTreeUri(app, tree)?.listFiles()?.map {
                    FileItem(it.name ?: "?", it.uri, it.isDirectory, it.length(), it.type)
                }?.sortedWith(compareBy({ !it.isDir }, { it.name.lowercase() })) ?: emptyList()
            }
            _ui.update { it.copy(files = list, fileMsg = if (list.isEmpty()) "Folder khaali hai ya permission nahi." else "") }
        }
    }
    fun deleteFile(f: FileItem) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { DocumentFile.fromSingleUri(app, f.uri)?.delete() ?: false }
            _ui.update { it.copy(fileMsg = if (ok) "${f.name} delete ho gaya." else "Delete nahi ho paya.") }
            loadFiles()
        }
    }
    fun summarizeFile(f: FileItem) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, fileMsg = "") }
            val mime = f.mime ?: ""
            val r: GeminiClient.Result? = withContext(Dispatchers.IO) {
                try {
                    when {
                        mime.startsWith("text/") -> {
                            val t = app.contentResolver.openInputStream(f.uri)?.use { it.readBytes().toString(Charsets.UTF_8) }?.take(30000) ?: ""
                            c.assistant.oneShot("Is file ka short summary Hinglish me do:\n\n$t", "You are ULTRON, a helpful assistant.")
                        }
                        mime == "application/pdf" || mime.startsWith("image/") -> {
                            val a = Media.fromUri(app, f.uri, mime)
                            if (a == null) null else c.assistant.oneShot("Is file ka short summary / description Hinglish me do.", "You are ULTRON, a helpful assistant.", a)
                        }
                        else -> null
                    }
                } catch (e: Exception) { GeminiClient.Result.Err("File read error: ${e.message}") }
            }
            val msg = when (r) {
                null -> "Ye file type (ya size >12MB) AI summary ke liye supported nahi."
                is GeminiClient.Result.Ok -> r.text
                is GeminiClient.Result.Err -> r.msg
            }
            _ui.update { it.copy(busy = false, fileMsg = "${f.name}:\n$msg") }
        }
    }
}

private val TABS = listOf("Notes", "Remind", "Calc", "Weather", "Translate", "Vision", "Files")

@Composable
fun ToolsScreen(onBack: () -> Unit) {
    val vm: ToolsViewModel = viewModel()
    var tab by remember { mutableIntStateOf(0) }
    ScreenScaffold("Tools", onBack) {
        ScrollableTabRow(selectedTabIndex = tab, containerColor = androidx.compose.ui.graphics.Color.Transparent, edgePadding = 8.dp) {
            TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
            when (tab) {
                0 -> NotesTab(vm)
                1 -> RemindTab(vm)
                2 -> CalcTab(vm)
                3 -> WeatherTab(vm)
                4 -> TranslateTab(vm)
                5 -> VisionTab(vm)
                else -> FilesTab(vm)
            }
        }
    }
}

@Composable
private fun NotesTab(vm: ToolsViewModel) {
    val notes by vm.notes.collectAsState()
    var editing by remember { mutableStateOf<NoteEntity?>(null) }
    var show by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { editing = null; title = ""; body = ""; show = true }) { Text("+ Nayi note") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(notes, key = { it.id }) { n ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = UltronColors.Surface),
                    onClick = { editing = n; title = n.title; body = n.body; show = true }
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(n.title, color = MaterialTheme.colorScheme.primary)
                        Text(n.body.take(120), fontSize = 12.sp, color = UltronColors.TextDim)
                    }
                }
            }
        }
    }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        title = { Text(if (editing == null) "Nayi note" else "Note edit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(body, { body = it }, label = { Text("Note") }, minLines = 4)
            }
        },
        confirmButton = { TextButton(onClick = { vm.saveNote(editing, title, body); show = false }) { Text("Save") } },
        dismissButton = {
            Row {
                editing?.let { n -> TextButton(onClick = { vm.deleteNote(n); show = false }) { Text("Delete") } }
                TextButton(onClick = { show = false }) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun RemindTab(vm: ToolsViewModel) {
    val ctx = LocalContext.current
    val list by vm.reminders.collectAsState()
    var text by remember { mutableStateOf("") }
    var mins by remember { mutableStateOf("10") }
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { text = it }, label = { Text("Kya yaad dilaun?") }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(mins, { mins = it.filter { c -> c.isDigit() } }, label = { Text("minute baad") }, modifier = Modifier.width(120.dp), singleLine = true)
            Button(onClick = { vm.addReminder(text, System.currentTimeMillis() + (mins.toLongOrNull() ?: 1L) * 60_000L); text = "" }) { Text("Set") }
            OutlinedButton(onClick = {
                val now = Calendar.getInstance()
                TimePickerDialog(ctx, { _, h, m ->
                    val cal = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
                        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
                    }
                    vm.addReminder(text, cal.timeInMillis); text = ""
                }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), false).show()
            }) { Text("Time chuno") }
        }
        Text("Reminder notification se aata hai (Notifications ON rakho). Phone restart par reminders dobara set karne padte hain.", fontSize = 11.sp, color = UltronColors.TextDim)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.id }) { r ->
                Card(colors = CardDefaults.cardColors(containerColor = UltronColors.Surface)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.text)
                            Text(fmt.format(Date(r.triggerAt)) + if (r.done) "  ✔ done" else "", fontSize = 12.sp, color = UltronColors.TextDim)
                        }
                        TextButton(onClick = { vm.deleteReminder(r) }) { Text("✕") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcTab(vm: ToolsViewModel) {
    val ui by vm.ui.collectAsState()
    var expr by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(expr, { expr = it }, label = { Text("Jaise: (12+8)*3 / 5^2 / 20% ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { vm.calc(expr) }, enabled = expr.isNotBlank()) { Text("=") }
            OutlinedButton(onClick = { vm.openSystemCalc() }) { Text("Phone calculator kholo") }
        }
        LazyColumn { items(ui.calcHistory) { Text(it, Modifier.padding(vertical = 2.dp)) } }
    }
}

@Composable
private fun WeatherTab(vm: ToolsViewModel) {
    val ui by vm.ui.collectAsState()
    val st by vm.settings.collectAsState()
    var city by remember(st.city) { mutableStateOf(st.city) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(city, { city = it }, label = { Text("Shehar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = { vm.weather(city) }, enabled = !ui.busy) { Text("Mausam batao") }
        if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (ui.weather.isNotEmpty()) Text(ui.weather)
        Text("Data: Open-Meteo (free, bina key).", fontSize = 11.sp, color = UltronColors.TextDim)
    }
}

@Composable
private fun TranslateTab(vm: ToolsViewModel) {
    val ui by vm.ui.collectAsState()
    val clip = LocalClipboardManager.current
    var text by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("Hindi") }
    var open by remember { mutableStateOf(false) }
    val langs = listOf("Hindi", "English", "Hinglish (Roman)", "Urdu", "Spanish", "French", "German", "Arabic", "Japanese", "Bengali", "Tamil")
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { text = it }, label = { Text("Text") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Target:")
            Box {
                OutlinedButton(onClick = { open = true }) { Text(target) }
                DropdownMenu(open, { open = false }) { langs.forEach { l -> DropdownMenuItem(text = { Text(l) }, onClick = { target = l; open = false }) } }
            }
            Button(onClick = { vm.translate(text, target) }, enabled = !ui.busy && text.isNotBlank()) { Text("Translate") }
        }
        if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (ui.translated.isNotEmpty()) {
            Text(ui.translated)
            TextButton(onClick = { clip.setText(AnnotatedString(ui.translated)) }) { Text("Copy") }
        }
    }
}

@Composable
private fun VisionTab(vm: ToolsViewModel) {
    val ctx = LocalContext.current
    val ui by vm.ui.collectAsState()
    var prompt by remember { mutableStateOf("Isme kya hai? Hinglish me samjhao.") }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val a = Media.fromUri(ctx, uri, null)
            if (a == null) vm.setAttachmentError("File padh nahi paya ya 12MB se badi hai.") else vm.setAttachment(a, "Image chuni gayi")
        }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) vm.setAttachment(Media.bitmapToAttachment(bmp), "Camera photo ready")
    }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val a = Media.fromUri(ctx, uri, "application/pdf")
            if (a == null) vm.setAttachmentError("PDF padh nahi paya ya 12MB se badi hai.") else vm.setAttachment(a, "PDF chuni gayi")
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { pickImage.launch("image/*") }) { Text("🖼 Image") }
            OutlinedButton(onClick = { takePhoto.launch(null) }) { Text("📷 Camera") }
            OutlinedButton(onClick = { pickPdf.launch("application/pdf") }) { Text("📄 PDF") }
        }
        if (ui.attachLabel.isNotEmpty()) Text("✔ ${ui.attachLabel}", color = UltronColors.Ok)
        OutlinedTextField(prompt, { prompt = it }, label = { Text("Kya poochna hai?") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { vm.analyze(prompt) }, enabled = !ui.busy) { Text("Gemini se poocho") }
            OutlinedButton(onClick = { prompt = "Is PDF ka short summary do: main points bullet me." }) { Text("PDF summary prompt") }
        }
        if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (ui.vision.isNotEmpty()) Text(ui.vision)
    }
}

@Composable
private fun FilesTab(vm: ToolsViewModel) {
    val ctx = LocalContext.current
    val ui by vm.ui.collectAsState()
    var confirm by remember { mutableStateOf<FileItem?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            vm.setTree(uri)
        }
    }
    LaunchedEffect(Unit) { vm.loadFiles() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { picker.launch(null) }) { Text("Folder chuno") }
            OutlinedButton(onClick = { vm.loadFiles() }) { Text("Refresh") }
        }
        Text("Sirf wahi folder dikhta hai jo aap khud allow karte ho.", fontSize = 11.sp, color = UltronColors.TextDim)
        if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (ui.fileMsg.isNotEmpty()) Text(ui.fileMsg, color = UltronColors.Warn, fontSize = 13.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(ui.files, key = { it.uri.toString() }) { f ->
                Card(colors = CardDefaults.cardColors(containerColor = UltronColors.Surface)) {
                    Column(Modifier.padding(10.dp)) {
                        Text((if (f.isDir) "📁 " else "📄 ") + f.name)
                        if (!f.isDir) {
                            Text("${f.size / 1024} KB  ${f.mime ?: ""}", fontSize = 11.sp, color = UltronColors.TextDim)
                            Row {
                                TextButton(onClick = {
                                    runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(f.uri, f.mime ?: "*/*")
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }) { Text("Open") }
                                TextButton(onClick = { vm.summarizeFile(f) }, enabled = !ui.busy) { Text("AI summary") }
                                TextButton(onClick = { confirm = f }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
        }
    }
    confirm?.let { f ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("File delete karun?") }, text = { Text("${f.name} hamesha ke liye hat jayegi.") },
            confirmButton = { TextButton(onClick = { vm.deleteFile(f); confirm = null }) { Text("Haan, delete") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } }
        )
    }
}
