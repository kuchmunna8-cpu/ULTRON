package com.ultron.ai.brain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhoneAction(val type: String, val arg: String = "", val n: Int = 0, val n2: Int = 0)

data class Local(
    val reply: String? = null,
    val action: PhoneAction? = null,
    val weatherCity: String? = null,
    val remember: String? = null
)

/** Offline basic commands: internet/Gemini ke bina bhi kaam karte hain. */
object LocalCommands {
    private val trailing = Regex("""(?:\s+(?:search|chalao|bajao|sunao|lagao|play|karo|kar|do|dikhao|dhundo|dhundho|find|chala|baja|de|dena|please|plz|bhai))+$""")
    private fun clean(q: String) = q.replace(trailing, "").trim()

    private fun yt(q: String, play: Boolean): Local {
        val query = clean(q)
        if (query.isEmpty() || query == "youtube") return Local("YouTube khol raha hoon, bhai!", PhoneAction("open_app", "youtube"))
        return Local(
            if (play) "Bilkul bhai! YouTube pe '$query' chala raha hoon." else "YouTube pe '$query' search kar raha hoon.",
            PhoneAction("youtube", query, if (play) 1 else 0)
        )
    }

    fun parse(raw: String): Local? {
        var t = raw.trim().lowercase(Locale.ROOT).trim { it in ".!?, " }
        t = t.replace(Regex("""^(?:hey |hi |ok |okay )?(?:ultron|bhai|yaar)[,\s]+"""), "")
        if (t.isEmpty()) return null

        Regex("""^(?:yaad rakho|yaad rakhna|remember that|remember)\s+(.+)$""").find(t)?.let {
            return Local(remember = it.groupValues[1])
        }

        if (t in setOf("home", "go home", "home screen", "home jao", "ghar jao", "home par jao"))
            return Local("Ye lo bhai, home screen.", PhoneAction("home"))
        if (t in setOf("back", "go back", "piche jao", "wapas jao", "back jao"))
            return Local("Peeche ja raha hoon.", PhoneAction("back"))
        if (t in setOf("recents", "recent apps", "recent apps kholo"))
            return Local("Recent apps dikha raha hoon.", PhoneAction("recents"))
        if (Regex("""^(scroll down|scroll neeche.*|neeche scroll.*|neeche karo)$""").matches(t))
            return Local("Neeche scroll kar raha hoon.", PhoneAction("scroll_down"))
        if (Regex("""^(scroll up|scroll upar.*|upar scroll.*|upar karo)$""").matches(t))
            return Local("Upar scroll kar raha hoon.", PhoneAction("scroll_up"))

        if (Regex("""\b(time kya|kitne baje|what time|current time|samay kya)\b""").containsMatchIn(t))
            return Local("Abhi ${SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Date())} ho raha hai, bhai.")
        if (Regex("""\b(aaj ki date|today'?s date|what'?s the date|aaj kya tarikh|date kya)\b""").containsMatchIn(t))
            return Local("Aaj ${SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date())} hai.")

        Regex("""timer.*?(\d+)\s*(second|sec|minute|min|ghanta|hour)""").find(t)?.let {
            val n = it.groupValues[1].toInt()
            val u = it.groupValues[2]
            val secs = n * if (u.startsWith("s")) 1 else if (u.startsWith("m")) 60 else 3600
            return Local("$n $u ka timer laga raha hoon.", PhoneAction("timer", "Ultron timer", secs))
        }
        Regex("""alarm.*?(\d{1,2})[:.](\d{2})\s*(am|pm)?""").find(t)?.let {
            val (h, m) = to24(it.groupValues[1].toInt(), it.groupValues[3]) to it.groupValues[2].toInt()
            return Local("Alarm %02d:%02d set kar raha hoon.".format(h, m), PhoneAction("alarm", "Ultron alarm", h, m))
        }
        Regex("""alarm.*?(\d{1,2})\s*(am|pm|baje)""").find(t)?.let {
            val h = to24(it.groupValues[1].toInt(), it.groupValues[2])
            return Local("Alarm %02d:00 set kar raha hoon.".format(h), PhoneAction("alarm", "Ultron alarm", h, 0))
        }

        Regex("""^(?:what'?s the |whats the |how'?s the )?(?:weather|mausam)(?:\s+(?:in|of|at|ka|ki|for))?\s*(.*)$""").find(t)?.let {
            return Local(weatherCity = it.groupValues[1].trim())
        }
        Regex("""^(.+?)\s+(?:ka|ki|me|mein)\s+(?:weather|mausam)(?:\s+.*)?$""").find(t)?.let {
            return Local(weatherCity = it.groupValues[1].trim())
        }

        Regex("""^youtube\s+(?:pe|par|me|mein|on)\s+(.+)$""").find(t)?.let {
            val g = it.groupValues[1]
            return yt(g, !Regex("""\b(search|dhundo|dhundho|find)\b""").containsMatchIn(g))
        }
        Regex("""^(?:search|find)\s+(.+?)\s+(?:on|in|par|pe)\s+youtube$""").find(t)?.let { return yt(it.groupValues[1], false) }
        Regex("""^play\s+(.+?)(?:\s+(?:on|in|par|pe)\s+youtube)?$""").find(t)?.let { return yt(it.groupValues[1], true) }
        Regex("""^(.+?)\s+(?:chalao|bajao|play karo|sunao|lagao|play kar do|chala do|baja do)(?:\s+(?:youtube\s+)?(?:pe|par))?$""").find(t)?.let {
            if (it.groupValues[1] != "youtube") return yt(it.groupValues[1], true)
        }

        Regex("""^(?:calculate|calc|solve|compute|hisab|hisaab|kitna hota hai|what is|what's|whats)\s+(.+)$""").find(t)?.let {
            val e = it.groupValues[1]
            if (e.any { c -> c.isDigit() }) {
                runCatching { Calc.eval(e) }.getOrNull()?.let { v -> return Local("$e = ${Calc.format(v)}") }
            }
        }
        if (Regex("""^[\d\s+\-*/().^x×÷%]+$""").matches(t) && t.any { it.isDigit() } && t.any { it in "+-*/^x×÷%" }) {
            runCatching { Calc.eval(t) }.getOrNull()?.let { v -> return Local("$t = ${Calc.format(v)}") }
        }

        val openRx = listOf(
            Regex("""^(?:please\s+)?(?:open|launch|start)\s+(.+)$"""),
            Regex("""^(.+?)\s+(?:kholo|khol do|khol de|khol dena|khol|open karo|open kar do|open kar de|chalu karo|chalu kar do|start karo)$""")
        )
        for (rx in openRx) rx.find(t)?.let { m -> openTarget(m.groupValues[1])?.let { return it } }
        return null
    }

    private fun to24(h: Int, suffix: String): Int = when {
        suffix == "pm" && h < 12 -> h + 12
        suffix == "am" && h == 12 -> 0
        else -> h % 24
    }

    private fun openTarget(raw: String): Local? {
        val name = raw.replace(Regex("""\b(the|app|application|ko|mujhe|please)\b"""), " ").replace(Regex("\\s+"), " ").trim()
        if (name.isEmpty() || name.contains(" and ") || name.contains(" aur ")) return null
        return when {
            name.contains("setting") -> Local("Phone settings khol raha hoon.", PhoneAction("settings"))
            name.contains("camera") -> Local("Camera khol raha hoon.", PhoneAction("camera"))
            name == "calculator" || name == "calc" -> Local("Calculator khol raha hoon.", PhoneAction("calculator"))
            else -> Local("Bilkul bhai! ${name.replaceFirstChar { it.uppercase() }} khol raha hoon.", PhoneAction("open_app", name))
        }
    }
}
