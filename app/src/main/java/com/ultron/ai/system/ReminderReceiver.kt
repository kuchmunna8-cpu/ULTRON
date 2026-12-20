package com.ultron.ai.system

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ultron.ai.MainActivity
import com.ultron.ai.UltronApp
import com.ultron.ai.ultron
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val text = intent.getStringExtra("text") ?: "Reminder"
        val id = intent.getLongExtra("id", 0L)
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, UltronApp.CH_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("ULTRON Reminder")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build()
        if (Perm.notifications(ctx)) {
            try { NotificationManagerCompat.from(ctx).notify(id.toInt(), n) } catch (_: SecurityException) {}
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { ctx.ultron.db.reminders().markDone(id) } finally { pending.finish() }
        }
    }
}
