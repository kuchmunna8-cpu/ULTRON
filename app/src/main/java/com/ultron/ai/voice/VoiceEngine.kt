package com.ultron.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** TTS + STT wrapper. Sab methods main thread se call karo. */
class VoiceEngine(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private var pending: (() -> Unit)? = null
    private var recognizer: SpeechRecognizer? = null

    init {
        tts = TextToSpeech(ctx) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) { pending?.invoke(); pending = null }
        }
    }

    fun ttsReady() = ready

    /** Hindi + English voices. Android gender expose nahi karta, isliye user khud chunta hai. */
    fun voices(): List<Pair<String, String>> {
        if (!ready) return emptyList()
        return tts?.voices.orEmpty()
            .filter { it.locale.language == "hi" || it.locale.language == "en" }
            .sortedWith(compareBy({ it.locale.toString() }, { it.name }))
            .map { it.name to "${it.name} (${it.locale.displayName})" }
    }

    fun speak(text: String, lang: String, rate: Float, pitch: Float, voiceName: String, onDone: () -> Unit) {
        val clean = clean(text)
        if (clean.isBlank()) { onDone(); return }
                val run: () -> Unit = {
            val t = tts
            if (t == null) onDone() else {
                var set = false
                if (voiceName.isNotBlank()) {
                    t.voices?.firstOrNull { it.name == voiceName }?.let { t.setVoice(it); set = true }
                }
                if (!set) t.setLanguage(ttsLocale(lang))
                t.setSpeechRate(rate)
                t.setPitch(pitch)
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { main.post { onDone() } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { main.post { onDone() } }
                })
                t.speak(clean.take(3500), TextToSpeech.QUEUE_FLUSH, null, "ultron")
            }
        }
        if (ready) run() else pending = run
    }

    fun stopSpeaking() { pending = null; tts?.stop() }

    private fun ttsLocale(lang: String): Locale = when (lang) {
        "hindi" -> Locale("hi", "IN")
        else -> Locale("en", "IN")   // hinglish (Roman script) en-IN voice par behtar bolta hai
    }

    private fun clean(t: String): String = t
        .replace(Regex("```[\\s\\S]*?```"), " code screen par hai. ")
        .replace(Regex("https?://\\S+"), " link ")
        .replace(Regex("[*#_`>]"), "")
        .replace(Regex("[\\p{So}\\p{Cn}]"), "")
        .trim()

    // ---------------- Speech to text ----------------
    fun listen(
        localeTag: String,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onError: (Int) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onError(-1); return }
        stopListening()
        val r = SpeechRecognizer.createSpeechRecognizer(ctx)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) { onError(error) }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
            }
            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) onError(SpeechRecognizer.ERROR_NO_MATCH) else onFinal(t)
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        r.startListening(i)
    }

    fun stopListening() {
        recognizer?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
        recognizer = null
    }

    fun shutdown() {
        stopListening()
        tts?.stop(); tts?.shutdown(); tts = null
    }

    companion object {
        fun sttTag(lang: String) = if (lang == "english") "en-IN" else "hi-IN"
        fun errorText(code: Int): String = when (code) {
            -1 -> "Is phone par speech recognition service nahi hai (Google app / Speech Services install karo)."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mic permission nahi mili."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice recognition ke liye internet chahiye."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy hai, dobara try karo."
            else -> "Voice error ($code)."
        }
        fun isSilence(code: Int) = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
    }
}
