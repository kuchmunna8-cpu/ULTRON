package com.ultron.ai.brain

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.ultron.ai.data.ReminderEntity
import com.ultron.ai.system.ReminderReceiver
import com.ultron.ai.system.UltronAccessibilityService
import com.ultron.ai.ultron

object Reminders {
    fun schedule(ctx: Context, id: Long, text: String, at: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, id.toInt(),
            Intent(ctx, ReminderReceiver::class.java).putExtra("text", text).putExtra("id", id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun cancel(ctx: Context, id: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, id.toInt(), Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
    }

    suspend fun add(ctx: Context, text: String, at: Long): Long {
        val id = ctx.ultron.db.reminders().insert(ReminderEntity(text = text, triggerAt = at))
        schedule(ctx, id, text, at)
        return id
    }
}

object ActionExecutor {
    private const val NEED_A11Y = "Is kaam ke liye Accessibility permission chahiye. Settings > Accessibility Permissions me ULTRON ko ON karo."

    fun needsConfirm(a: PhoneAction) = a.type == "click"

    fun describe(a: PhoneAction): String = when (a.type) {
        "click" -> "Screen par '${a.arg}' text wale button/item par tap karun?"
        else -> "${a.type} ${a.arg}".trim()
    }

    suspend fun execute(ctx: Context, a: PhoneAction): String = try {
        run(ctx, a)
    } catch (e: Exception) {
        "Action fail ho gaya: ${e.message}"
    }

    private suspend fun run(ctx: Context, a: PhoneAction): String {
        return when (a.type) {
            "open_app" -> {
                val i = findLaunch(ctx, a.arg)
                if (i != null && start(ctx, i)) "${a.arg} khol diya." else "'${a.arg}' naam ka app nahi mila."
            }
            "youtube" -> youtube(ctx, a)
            "open_url" -> {
                if (!a.arg.startsWith("http")) "Sirf http/https link khol sakta hoon."
                else if (openUri(ctx, a.arg, null)) "Link khol diya." else "Link nahi khul paya."
            }
            "web_search" ->
                if (openUri(ctx, "https://www.google.com/search?q=${Uri.encode(a.arg)}", null)) "Google pe '${a.arg}' search khol diya." else "Browser nahi khul paya."
            "alarm" -> {
                val i = Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, a.n).putExtra(AlarmClock.EXTRA_MINUTES, a.n2)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, a.arg.ifBlank { "Ultron alarm" })
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                if (start(ctx, i)) "Alarm %02d:%02d set ho gaya.".format(a.n, a.n2) else "Clock app alarm set nahi kar paya."
            }
            "timer" -> {
                val i = Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, a.n).putExtra(AlarmClock.EXTRA_MESSAGE, a.arg.ifBlank { "Ultron timer" })
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                if (start(ctx, i)) "Timer shuru." else "Clock app timer set nahi kar paya."
            }
            "reminder" -> {
                val mins = if (a.n > 0) a.n else 1
                Reminders.add(ctx, a.arg.ifBlank { "Reminder" }, System.currentTimeMillis() + mins * 60_000L)
                "Reminder set: '${a.arg}' ($mins minute baad). Notification permission ON honi chahiye."
            }
            "home" -> {
                if (start(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))) "Home screen." else "Home nahi ja paya."
            }
            "back" -> a11y { it.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) }
            "recents" -> a11y { it.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS) }
            "scroll_down" -> a11y { it.scroll(true) }
            "scroll_up" -> a11y { it.scroll(false) }
            "click" -> a11y { it.clickText(a.arg) }
            "camera" -> if (start(ctx, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))) "Camera khul gaya." else "Camera nahi khul paya."
            "settings" -> if (start(ctx, Intent(Settings.ACTION_SETTINGS))) "Phone settings khul gayi." else "Settings nahi khul paayi."
            "calculator" -> {
                val i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
                if (start(ctx, i)) "Calculator khul gaya." else "Calculator app nahi mila."
            }
            "dial" -> if (start(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(a.arg)}")))) "Dialer khol diya (call aap khud dabaoge)." else "Dialer nahi khul paya."
            else -> "Ye action ('${a.type}') mujhe support nahi hai."
        }
    }

    private fun a11y(block: (UltronAccessibilityService) -> Boolean): String {
        val s = UltronAccessibilityService.instance ?: return NEED_A11Y
        return if (block(s)) "Ho gaya." else "Screen par ye action nahi ho paya (koi scrollable/clickable item nahi mila)."
    }

    private suspend fun youtube(ctx: Context, a: PhoneAction): String {
        val q = a.arg.trim()
        if (q.startsWith("http")) {
            return if (openUri(ctx, q, "com.google.android.youtube")) "YouTube link khol diya." else "Link nahi khul paya."
        }
        var id: String? = null
        val key = ctx.ultron.keys.youtubeKey
        if (a.n == 1 && key != null) id = runCatching { YouTube.firstVideoId(q, key) }.getOrNull()
        val url = if (id != null) "https://www.youtube.com/watch?v=$id" else "https://www.youtube.com/results?search_query=${Uri.encode(q)}"
        val ok = openUri(ctx, url, "com.google.android.youtube")
        return when {
            !ok -> "YouTube/Browser nahi khul paya."
            id != null -> "'$q' chala diya."
            a.n == 1 && key == null -> "YouTube pe '$q' ke results khol diye. Seedha auto-play ke liye Settings me YouTube Data API key daalo."
            a.n == 1 -> "Video nahi mila ya API limit; results khol diye hain."
            else -> "YouTube pe '$q' search khol diya."
        }
    }

    private fun findLaunch(ctx: Context, name: String): Intent? {
        val pm = ctx.packageManager
        val n = name.lowercase().trim()
        if (n.isEmpty()) return null
        val list = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val best = list.map { it to it.loadLabel(pm).toString().lowercase() }
            .filter { it.second.contains(n) || (it.second.length >= 3 && n.contains(it.second)) }
            .minByOrNull { Math.abs(it.second.length - n.length) } ?: return null
        return pm.getLaunchIntentForPackage(best.first.activityInfo.packageName)
    }

    private fun start(ctx: Context, i: Intent): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i); true
    } catch (e: Exception) { false }

    private fun openUri(ctx: Context, url: String, pkg: String?): Boolean {
        if (pkg != null) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: ActivityNotFoundException) { /* fall back below */ }
        }
        return start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
