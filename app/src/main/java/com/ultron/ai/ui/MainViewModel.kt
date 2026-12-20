package com.ultron.ai.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ultron.ai.brain.ActionExecutor
import com.ultron.ai.brain.Mode
import com.ultron.ai.brain.PhoneAction
import com.ultron.ai.data.AppSettings
import com.ultron.ai.data.MemoryEntity
import com.ultron.ai.ui.components.CoreState
import com.ultron.ai.ultron
import com.ultron.ai.voice.VoiceEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class DashUi(
    val state: CoreState = CoreState.IDLE,
    val partial: String = "",
    val status: String? = null,
    val pendingAction: PhoneAction? = null,
    val pendingMemory: String? = null,
    val webSearch: Boolean = false,
    val mode: Mode = Mode.CHAT,
    val connected: Boolean = false,
    val autoListenRequest: Boolean = false
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.ultron
    val voice = VoiceEngine(app)

    val settings = c.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val messages = c.db.messages().recent().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _ui = MutableStateFlow(DashUi(connected = c.keys.connected))
    val ui: StateFlow<DashUi> = _ui.asStateFlow()

    private var speakToken = 0
    private var silenceRetries = 0

    init {
        viewModelScope.launch {
            if (c.settings.current().autoListen) _ui.update { it.copy(autoListenRequest = true) }
        }
    }

    fun refreshConnection() { _ui.update { it.copy(connected = c.keys.connected) } }
    fun consumeAutoListen() { _ui.update { it.copy(autoListenRequest = false) } }
    fun setStatus(s: String?) { _ui.update { it.copy(status = s) } }
    fun setMode(m: Mode) { _ui.update { it.copy(mode = m) } }
    fun toggleWeb() { _ui.update { it.copy(webSearch = !it.webSearch) } }
    fun clearHistory() { viewModelScope.launch { c.db.messages().clear() } }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        interruptAudio()
        _ui.update { it.copy(state = CoreState.THINKING, partial = "", status = null) }
        viewModelScope.launch {
            val r = c.assistant.handle(t, _ui.value.mode, _ui.value.webSearch)
            if (r.isError) {
                _ui.update { it.copy(state = CoreState.IDLE, status = r.text) }
                return@launch
            }
            r.memoryProposal?.let { m -> _ui.update { it.copy(pendingMemory = m) } }
            r.action?.let { a ->
                if (ActionExecutor.needsConfirm(a)) _ui.update { it.copy(pendingAction = a) }
                else {
                    val s = ActionExecutor.execute(getApplication(), a)
                    _ui.update { it.copy(status = s) }
                }
            }
            speakReply(r.text)
        }
    }

    private fun speakReply(text: String) {
        val s = settings.value
        if (!s.speakReplies) { _ui.update { it.copy(state = CoreState.IDLE) }; afterSpeech(s); return }
        val tok = ++speakToken
        _ui.update { it.copy(state = CoreState.SPEAKING) }
        voice.speak(text, s.language, s.rate, s.pitch, s.voiceName) {
            if (tok == speakToken) { _ui.update { it.copy(state = CoreState.IDLE) }; afterSpeech(s) }
        }
    }

    private fun afterSpeech(s: AppSettings) { if (s.continuous && _ui.value.pendingAction == null) startListening() }

    fun toggleMic() {
        if (_ui.value.state == CoreState.LISTENING) { stopListening(); return }
        startListening()
    }

    fun startListening() {
        interruptAudio()
        _ui.update { it.copy(state = CoreState.LISTENING, partial = "", status = null) }
        voice.listen(VoiceEngine.sttTag(settings.value.language),
            onPartial = { p -> _ui.update { it.copy(partial = p) } },
            onFinal = { txt -> silenceRetries = 0; _ui.update { it.copy(partial = "") }; send(txt) },
            onError = { code -> onSttError(code) })
    }

    private fun onSttError(code: Int) {
        _ui.update { it.copy(state = CoreState.IDLE, partial = "") }
        if (VoiceEngine.isSilence(code)) {
            if (settings.value.continuous && silenceRetries < 2) {
                silenceRetries++
                viewModelScope.launch { delay(400); if (_ui.value.state == CoreState.IDLE) startListening() }
            }
        } else {
            silenceRetries = 0
            _ui.update { it.copy(status = VoiceEngine.errorText(code)) }
        }
    }

    fun stopListening() {
        voice.stopListening()
        _ui.update { it.copy(state = CoreState.IDLE, partial = "") }
    }

    /** Voice response interruption. */
    fun interruptAudio() {
        speakToken++
        voice.stopSpeaking()
        voice.stopListening()
    }

    fun stopAll() {
        interruptAudio()
        _ui.update { it.copy(state = CoreState.IDLE, partial = "") }
    }

    fun confirmAction(ok: Boolean) {
        val a = _ui.value.pendingAction ?: return
        _ui.update { it.copy(pendingAction = null) }
        if (!ok) { _ui.update { it.copy(status = "Theek hai bhai, action cancel kar diya.") }; return }
        viewModelScope.launch {
            val s = ActionExecutor.execute(getApplication(), a)
            _ui.update { it.copy(status = s) }
        }
    }

    fun confirmMemory(ok: Boolean) {
        val m = _ui.value.pendingMemory ?: return
        _ui.update { it.copy(pendingMemory = null) }
        if (ok) viewModelScope.launch { c.db.memories().insert(MemoryEntity(text = m)); _ui.update { it.copy(status = "Yaad rakh liya: $m") } }
    }

    override fun onCleared() { voice.shutdown() }
}
