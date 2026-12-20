@file:OptIn(ExperimentalMaterial3Api::class)
package com.ultron.ai.ui.settings

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.datastore.preferences.core.Preferences
import com.ultron.ai.bubble.BubbleService
import com.ultron.ai.brain.Net
import com.ultron.ai.data.AppSettings
import com.ultron.ai.data.K
import com.ultron.ai.system.Perm
import com.ultron.ai.ui.components.*
import com.ultron.ai.ui.theme.AccentNames
import com.ultron.ai.ui.theme.UltronColors
import com.ultron.ai.ultron
import com.ultron.ai.voice.VoiceEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class SUi(
    val busy: Boolean = false, val message: String? = null, val connected: Boolean = false, val hasKey: Boolean = false,
    val hasYt: Boolean = false, val models: List<String> = emptyList(), val online: Boolean = true,
    val voices: List<Pair<String, String>> = emptyList()
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.ultron
    val settings = c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    private val _ui = MutableStateFlow(SUi())
    val ui: StateFlow<SUi> = _ui.asStateFlow()
    private val voice = VoiceEngine(app)

    init { refresh() }

    fun refresh() {
        _ui.update {
            it.copy(connected = c.keys.connected, hasKey = c.keys.geminiKey != null, hasYt = c.keys.youtubeKey != null,
                models = c.keys.models, online = Net.online(getApplication()))
        }
    }

    fun <T> put(key: Preferences.Key<T>, v: T) { viewModelScope.launch { c.settings.put(key, v) } }

    fun connect(key: String) {
        val k = key.trim()
        if (k.isEmpty()) { _ui.update { it.copy(message = "Pehle API key paste karo.") }; return }
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null) }
            val r = c.gemini.listModels(k)
            if (r.error == null) {
                c.keys.geminiKey = k; c.keys.connected = true; c.keys.models = r.models
                _ui.update { it.copy(busy = false, message = "Connected ✔  ${r.models.size} models mile.") }
            } else _ui.update { it.copy(busy = false, message = r.error) }
            refresh()
        }
    }

    fun test() {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true, message = null) }
            val r = c.gemini.listModels()
            if (r.error == null) {
                c.keys.connected = true; c.keys.models = r.models
                _ui.update { it.copy(busy = false, message = "Connection OK ✔  ${r.models.size} models.") }
            } else {
                c.keys.connected = false
                _ui.update { it.copy(busy = false, message = r.error) }
            }
            refresh()
        }
    }

    fun disconnect() {
        c.keys.geminiKey = null; c.keys.connected = false; c.keys.models = emptyList()
        _ui.update { it.copy(message = "Gemini disconnect ho gaya, key delete ho gayi.") }
        refresh()
    }

    fun saveYoutubeKey(k: String) {
        c.keys.youtubeKey = k.trim().ifEmpty { null }
        _ui.update { it.copy(message = if (k.isBlank()) "YouTube key hata di." else "YouTube key save ho gayi.") }
        refresh()
    }

    fun loadVoices() {
        viewModelScope.launch {
            repeat(6) {
                val v = voice.voices()
                if (v.isNotEmpty()) { _ui.update { s -> s.copy(voices = v) }; return@launch }
                delay(500)
            }
            _ui.update { it.copy(message = "Voices nahi mile. Phone me Google Text-to-speech engine check karo.") }
        }
    }

    fun testVoice() {
        val s = settings.value
        voice.speak("Arey bhai! Main Ultron hoon. Bol, kya mission hai aaj?", s.language, s.rate, s.pitch, s.voiceName) {}
    }

    fun clearHistory() { viewModelScope.launch { c.db.messages().clear(); _ui.update { it.copy(message = "Chat history delete ho gayi.") } } }

    fun deleteAll() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { c.db.clearAllTables() }
            c.settings.clearAll(); c.keys.clearAll()
            _ui.update { it.copy(message = "Saara data delete ho gaya.") }
            refresh()
        }
    }

    fun setMessage(m: String?) { _ui.update { it.copy(message = m) } }
    override fun onCleared() { voice.shutdown() }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onMemory: () -> Unit) {
    val vm: SettingsViewModel = viewModel()
    val ctx = LocalContext.current
    val st by vm.settings.collectAsState()
    val ui by vm.ui.collectAsState()
    var keyInput by remember { mutableStateOf("") }
    var ytInput by remember { mutableStateOf("") }
    var personaInput by remember(st.persona) { mutableStateOf(st.persona) }
    var cityInput by remember(st.city) { mutableStateOf(st.city) }
    var tick by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++; vm.refresh() }
    LaunchedEffect(Unit) { vm.loadVoices() }

    val overlayOk = remember(tick) { Perm.overlay(ctx) }
    val a11yOk = remember(tick) { Perm.accessibility(ctx) }
    val notifOk = remember(tick) { Perm.notifications(ctx) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    ScreenScaffold("Settings", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {

            Section("1. Gemini API") {
                val (txt, col) = when {
                    !ui.hasKey -> "Status: key set nahi hai" to UltronColors.Off
                    ui.connected -> "Status: connected ✔" to UltronColors.Ok
                    else -> "Status: key saved, connection test karo" to UltronColors.Warn
                }
                Text(txt, color = col)
                Text("Network: " + if (ui.online) "online" else "OFFLINE", fontSize = 12.sp, color = if (ui.online) UltronColors.Ok else UltronColors.Off)
                OutlinedTextField(
                    value = keyInput, onValueChange = { keyInput = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (ui.hasKey) "Nayi API key (saved: ••••)" else "Gemini API key") },
                    visualTransformation = PasswordVisualTransformation()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { vm.connect(keyInput); keyInput = "" }, enabled = !ui.busy) { Text("Connect") }
                    OutlinedButton(onClick = { vm.test() }, enabled = !ui.busy && ui.hasKey) { Text("Test") }
                    OutlinedButton(onClick = { vm.disconnect() }, enabled = ui.hasKey) { Text("Disconnect") }
                }
                if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                ui.message?.let { Text(it, fontSize = 12.sp, color = UltronColors.Warn) }
                Text(
                    "Key phone me Android Keystore se encrypted store hoti hai, source code me nahi. " +
                        "Dhyan: client-side key phone se seedha Google ko jaati hai; production/public app ke liye backend proxy use karo. " +
                        "Key AI Studio se lo: aistudio.google.com",
                    fontSize = 11.sp, color = UltronColors.TextDim
                )
            }

            Section("2. AI model & response") {
                val opts = (ui.models.ifEmpty { listOf(st.model) }).map { it to it }
                DropdownRow("Model", st.model, opts) { vm.put(K.model, it) }
                if (ui.models.isEmpty()) Text("Models list ke liye Connect/Test karo.", fontSize = 11.sp, color = UltronColors.TextDim)
                SliderRow("Creativity (temperature)", st.temperature, 0f..1.5f, fmt = { "%.2f".format(it) }) { vm.put(K.temperature, it) }
                SliderRow("Max reply tokens", st.maxTokens.toFloat(), 256f..8192f, fmt = { it.roundToInt().toString() }) { vm.put(K.maxTokens, it.roundToInt()) }
            }

            Section("3. Voice (male voice settings)") {
                SwitchRow("Replies bolkar sunao", null, st.speakReplies) { vm.put(K.speakReplies, it) }
                SliderRow("Speed", st.rate, 0.5f..1.8f, fmt = { "%.2f".format(it) }) { vm.put(K.rate, it) }
                SliderRow("Pitch (kam = bhaari awaaz)", st.pitch, 0.5f..1.5f, fmt = { "%.2f".format(it) }) { vm.put(K.pitch, it) }
                val vopts = listOf("" to "Auto (language default)") + ui.voices
                DropdownRow("Voice", vopts.firstOrNull { it.first == st.voiceName }?.second ?: "Auto", vopts) { vm.put(K.voiceName, it) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { vm.testVoice() }) { Text("Test voice") }
                    OutlinedButton(onClick = { vm.loadVoices() }) { Text("Voices refresh") }
                }
                Text("Android voice ka gender batata nahi. Alag voices try karo aur pitch kam rakho; male voice milne par wahi chuno.", fontSize = 11.sp, color = UltronColors.TextDim)
            }

            Section("4. Language") {
                DropdownRow("Bolne/sunne ki bhasha",
                    mapOf("hinglish" to "Hinglish", "hindi" to "Hindi", "english" to "English")[st.language] ?: "Hinglish",
                    listOf("hinglish" to "Hinglish", "hindi" to "Hindi", "english" to "English")) { vm.put(K.language, it) }
            }

            Section("5. AI personality") {
                SliderRow("Mazaak level (0 serious - 3 full roast)", st.humor.toFloat(), 0f..3f, steps = 2, fmt = { it.roundToInt().toString() }) { vm.put(K.humor, it.roundToInt()) }
                OutlinedTextField(personaInput, { personaInput = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Extra instructions (optional)") }, minLines = 2)
                Button(onClick = { vm.put(K.persona, personaInput.trim()) }) { Text("Save personality") }
            }

            Section("6. Memory") {
                SwitchRow("Personal memory use karo", "Saved yaadein Gemini ko bheji jaati hain", st.memoryEnabled) { vm.put(K.memoryEnabled, it) }
                SliderRow("Context: pichhle kitne turns", st.historyTurns.toFloat(), 4f..30f, fmt = { it.roundToInt().toString() }) { vm.put(K.historyTurns, it.roundToInt()) }
                OutlinedButton(onClick = onMemory) { Text("Memories dekho / hatao") }
            }

            Section("7. Voice activation") {
                SwitchRow("App kholte hi sunna shuru karo", null, st.autoListen) { vm.put(K.autoListen, it) }
                SwitchRow("Continuous conversation", "Jawab ke baad mic khud dobara chalu", st.continuous) { vm.put(K.continuous, it) }
                Text("Wake word (\"Hey Ultron\") abhi supported NAHI hai: Android background me mic sunne ki permission nahi deta.", fontSize = 11.sp, color = UltronColors.TextDim)
            }

            Section("8. Floating bubble") {
                SwitchRow("Floating ULTRON bubble", if (overlayOk) "Overlay permission: ON" else "Overlay permission chahiye", st.bubbleEnabled && overlayOk) { on ->
                    if (on) {
                        if (!Perm.overlay(ctx)) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                            vm.setMessage("Overlay permission allow karke wapas aao, phir switch ON karo.")
                        } else {
                            vm.put(K.bubbleEnabled, true)
                            ContextCompat.startForegroundService(ctx, Intent(ctx, BubbleService::class.java))
                        }
                    } else {
                        vm.put(K.bubbleEnabled, false)
                        ctx.stopService(Intent(ctx, BubbleService::class.java))
                    }
                }
            }

            Section("9. Accessibility permissions") {
                Text(if (a11yOk) "ULTRON Accessibility: ON ✔" else "ULTRON Accessibility: OFF", color = if (a11yOk) UltronColors.Ok else UltronColors.Off)
                Text("Isse scroll, back, recents aur 'tap on text' commands chalte hain. Sirf aapke command par kaam hota hai; tap actions pehle confirm maangte hain. Android Settings me aapko khud ON karna hoga.", fontSize = 11.sp, color = UltronColors.TextDim)
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Accessibility settings kholo") }
            }

            Section("10. Notifications") {
                Text(if (notifOk) "Notifications: ON ✔ (reminders chalenge)" else "Notifications: OFF", color = if (notifOk) UltronColors.Ok else UltronColors.Off)
                if (!notifOk) Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                }) { Text("Allow karo") }
            }

            Section("Smart features") {
                OutlinedTextField(cityInput, { cityInput = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Default city (weather)") })
                Button(onClick = { vm.put(K.city, cityInput.trim()) }) { Text("Save city") }
                OutlinedTextField(
                    ytInput, { ytInput = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (ui.hasYt) "YouTube Data API key (saved ••••)" else "YouTube Data API key (optional)") },
                    visualTransformation = PasswordVisualTransformation()
                )
                Button(onClick = { vm.saveYoutubeKey(ytInput); ytInput = "" }) { Text("Save YouTube key") }
                Text("Is key ke saath 'play X' seedha pehla video chalata hai. Bina key ke YouTube search results khulte hain.", fontSize = 11.sp, color = UltronColors.TextDim)
            }

            Section("11. Theme") {
                DropdownRow("Accent color", st.accent, AccentNames.map { it to it }) { vm.put(K.accent, it) }
            }

            Section("12. Privacy") {
                Text("Chat, notes, memories sirf aapke phone me hain. Gemini ko sirf wahi text jaata hai jo aap bhejte ho (aur memory ON ho to saved yaadein).", fontSize = 12.sp, color = UltronColors.TextDim)
                OutlinedButton(onClick = { vm.clearHistory() }) { Text("Chat history delete") }
                Button(onClick = { confirmDelete = true }, colors = ButtonDefaults.buttonColors(containerColor = UltronColors.Off, contentColor = Color.White)) { Text("Saara data + API keys delete") }
            }

            Section("13. About ULTRON") {
                Text("ULTRON AI 2.0 - Gemini powered male AI best friend.\nVersion 2.0 (stage-complete build)\nKotlin + Jetpack Compose + Room + DataStore.", fontSize = 13.sp)
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Sab kuch delete?") }, text = { Text("Chats, notes, memories, reminders, settings aur API keys hamesha ke liye hat jaayengi.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteAll() }) { Text("Haan, delete") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
    )
}
