package com.ultron.ai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import com.ultron.ai.brain.Assistant
import com.ultron.ai.brain.GeminiClient
import com.ultron.ai.data.AppDb
import com.ultron.ai.data.SecureStore
import com.ultron.ai.data.SettingsRepo

class UltronApp : Application() {
    lateinit var db: AppDb; private set
    lateinit var settings: SettingsRepo; private set
    lateinit var keys: SecureStore; private set
    lateinit var gemini: GeminiClient; private set
    lateinit var assistant: Assistant; private set

    override fun onCreate() {
        super.onCreate()
        db = Room.databaseBuilder(this, AppDb::class.java, "ultron.db").fallbackToDestructiveMigration().build()
        settings = SettingsRepo(this)
        keys = SecureStore(this)
        gemini = GeminiClient(keys)
        assistant = Assistant(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_BUBBLE, "Floating assistant", NotificationManager.IMPORTANCE_LOW))
    }

    companion object {
        const val CH_REMINDERS = "ultron_reminders"
        const val CH_BUBBLE = "ultron_bubble"
    }
}

val Context.ultron: UltronApp get() = applicationContext as UltronApp
