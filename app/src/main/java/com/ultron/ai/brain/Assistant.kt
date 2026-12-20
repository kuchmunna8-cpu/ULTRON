package com.ultron.ai.brain

import android.util.Base64
import com.ultron.ai.UltronApp
import com.ultron.ai.data.AppSettings
import com.ultron.ai.data.MemoryEntity
import com.ultron.ai.data.MessageEntity
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Mode { CHAT, STUDY }

data class Attachment(val mime: String, val bytes: ByteArray)

data class Reply(
    val text: String,
    val action: PhoneAction? = null,
    val memoryProposal: String? = null,
    val isError: Boolean = false
)

class Assistant(private val app: UltronApp) {

    private val actionRx = Regex("""\[\[ACTION:(\{.*?\})\]\]""", RegexOption.DOT_MATCHES_ALL)
    private val rememberRx = Regex("""\[\[REMEMBER:(.*?)\]\]""", RegexOption.DOT_MATCHES_ALL)
    private val searchRx = Regex("""\b(news|latest|khabar|score|price|trending|live|result|results)\b""", RegexOption.IGNORE_CASE)

    suspend fun handle(input: String, mode: Mode, web: Boolean): Reply {
        val s = app.settings.current()
        val db = app.db
        db.messages().insert(MessageEntity(text = input, fromUser = true))

        LocalCommands.parse(input)?.let { l ->
            val text: String = when {
                l.remember != null -> {
                    db.memories().insert(MemoryEntity(text = l.remember))
                    "Done bhai, yaad rakh liya: ${l.remember}"
                }
                l.weatherCity != null -> weather(l.weatherCity, s)
                else -> l.reply ?: ""
            }
            return save(Reply(text, l.action))
        }

        val mem = if (s.memoryEnabled) db.memories().allOnce().joinToString("\n") { "- ${it.text}" } else ""
        val hist = db.messages().last(s.historyTurns * 2).reversed()
        val turns = toTurns(hist)
        val system = buildSystem(s, mode, mem)
        val wantSearch = web || searchRx.containsMatchIn(input)

        var r = app.gemini.generate(s.model, system, turns, s.temperature, s.maxTokens, wantSearch)
        if (r is GeminiClient.Result.Err && wantSearch && !r.msg.contains("key", true) && !r.msg.contains("Internet", true)) {
            r = app.gemini.generate(s.model, system, turns, s.temperature, s.maxTokens, false)
        }
        return when (r) {
            is GeminiClient.Result.Err -> Reply(r.msg, isError = true)
            is GeminiClient.Result.Ok -> {
                var text = r.text
                var action: PhoneAction? = null
                actionRx.find(text)?.let { m ->
                    action = runCatching {
                        val o = JSONObject(m.groupValues[1])
                        PhoneAction(o.optString("type"), o.optString("arg"), o.optInt("n"), o.optInt("n2"))
                    }.getOrNull()?.takeIf { it.type.isNotBlank() }
                }
                val rem = rememberRx.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
                text = text.replace(actionRx, "").replace(rememberRx, "").trim()
                save(Reply(text.ifEmpty { "Ho gaya, bhai." }, action, if (s.memoryEnabled) rem else null))
            }
        }
    }

    /** Ek baar ka sawaal (translator, vision, files). History me save nahi hota. */
    suspend fun oneShot(prompt: String, system: String, attachment: Attachment? = null, search: Boolean = false): GeminiClient.Result {
        val s = app.settings.current()
        val parts = ArrayList<GeminiClient.Part>()
        if (attachment != null) parts.add(GeminiClient.Part(mime = attachment.mime, b64 = Base64.encodeToString(attachment.bytes, Base64.NO_WRAP)))
        parts.add(GeminiClient.Part(text = prompt))
        return app.gemini.generate(s.model, system, listOf(GeminiClient.Turn("user", parts)), s.temperature, maxOf(s.maxTokens, 4096), search)
    }

    suspend fun coding(turns: List<GeminiClient.Turn>): GeminiClient.Result {
        val s = app.settings.current()
        return app.gemini.generate(s.model, CODING_SYSTEM, turns, 0.3f, 8192, false)
    }

    private suspend fun weather(city: String, s: AppSettings): String {
        val c = city.ifBlank { s.city }
        if (c.isBlank()) return "Kaunse shehar ka mausam? Bolo 'Delhi ka mausam' ya Settings me default city daalo."
        return try { Weather.get(c) } catch (e: Exception) { "Mausam nahi mil paya (internet check karo): ${e.message}" }
    }

    private suspend fun save(r: Reply): Reply {
        app.db.messages().insert(MessageEntity(text = r.text, fromUser = false))
        return r
    }

    private fun toTurns(msgs: List<MessageEntity>): List<GeminiClient.Turn> {
        val out = ArrayList<GeminiClient.Turn>()
        for (m in msgs) {
            val role = if (m.fromUser) "user" else "model"
            if (out.isNotEmpty() && out.last().role == role) {
                val last = out.removeAt(out.lastIndex)
                out.add(GeminiClient.Turn(role, last.parts + GeminiClient.Part(text = m.text)))
            } else out.add(GeminiClient.Turn(role, listOf(GeminiClient.Part(text = m.text))))
        }
        while (out.isNotEmpty() && out.first().role != "user") out.removeAt(0)
        return out
    }

    private fun buildSystem(s: AppSettings, mode: Mode, memory: String): String {
        val lang = when (s.language) {
            "hindi" -> "Reply in Hindi (Devanagari script)."
            "english" -> "Reply in English."
            else -> "Reply in casual, natural Indian Hinglish (Hindi in Roman script mixed with English), like a close friend talking."
        }
        val humor = when (s.humor) {
            0 -> "Be calm and serious."
            1 -> "Light humor occasionally."
            2 -> "Be funny and entertaining, with friendly banter."
            else -> "Be very witty, playful and a bit roasty (always friendly, never hurtful)."
        }
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, hh:mm a", Locale.ENGLISH).format(Date())
        val modeText = if (mode == Mode.STUDY)
            "STUDY MODE: act as a patient tutor. Explain step by step with simple examples, then ask one quick check question."
        else ""
        return """
You are ULTRON, a futuristic JARVIS-like AI who is the user's male best friend (call them "bhai" naturally).
$lang $humor
Be friendly, supportive, smart and honest. Never sound like a boring robot. Give honest suggestions.
Replies are read aloud, so keep casual replies short (1-4 sentences); go longer only when explaining. Do not use markdown symbols like ** or # in normal chat.
If you are unsure, say so. Never pretend you did something you cannot do.
Current date/time: $now
$modeText
${s.persona.takeIf { it.isNotBlank() }?.let { "User's extra personality instructions: $it" } ?: ""}
${if (memory.isNotBlank()) "Things the user asked you to remember:\n$memory" else ""}

PHONE ACTIONS: Only if the user clearly asks you to do something on the phone, add ONE line at the very end:
[[ACTION:{"type":"TYPE","arg":"...","n":0,"n2":0}]]
Types: open_app(arg=app name), youtube(arg=search query or video URL; n=1 to auto-play first result, 0 for results only), open_url(arg=https url), web_search(arg=query), alarm(arg=label,n=hour 0-23,n2=minute), timer(n=seconds), reminder(arg=text,n=minutes from now), home, back, recents, scroll_down, scroll_up, click(arg=visible on-screen text to tap), camera, settings, calculator, dial(arg=phone number).
Never invent other types. Say you are doing it; do not claim it already succeeded.

MEMORY: If the user reveals a lasting personal preference or fact worth remembering, add [[REMEMBER: short fact]] at the end; the app will ask the user to approve.
""".trim()
    }

    companion object {
        val CODING_SYSTEM = """
You are ULTRON Coding Mode: a senior software engineer (Kotlin, Java, Python, HTML/CSS/JS, Android, Linux/Termux).
Write correct, complete, runnable code - no placeholders like "..." unless asked. Always put code in fenced blocks with a language tag.
Write explanations in the user's language (Hinglish is fine); keep code, identifiers and comments in English.
When debugging: state the root cause first, then the fixed code. Mention assumptions and versions when relevant.
""".trim()
    }
}
