package com.ultron.ai.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("ultron_settings")

data class AppSettings(
    val model: String = "gemini-flash-latest",
    val temperature: Float = 0.8f,
    val maxTokens: Int = 2048,
    val language: String = "hinglish",   // hinglish | hindi | english
    val voiceName: String = "",
    val rate: Float = 1.0f,
    val pitch: Float = 0.8f,
    val speakReplies: Boolean = true,
    val humor: Int = 2,
    val persona: String = "",
    val memoryEnabled: Boolean = true,
    val historyTurns: Int = 12,
    val autoListen: Boolean = false,
    val continuous: Boolean = false,
    val bubbleEnabled: Boolean = false,
    val accent: String = "cyan",
    val city: String = "",
    val filesTree: String = ""
)

object K {
    val model = stringPreferencesKey("model")
    val temperature = floatPreferencesKey("temperature")
    val maxTokens = intPreferencesKey("maxTokens")
    val language = stringPreferencesKey("language")
    val voiceName = stringPreferencesKey("voiceName")
    val rate = floatPreferencesKey("rate")
    val pitch = floatPreferencesKey("pitch")
    val speakReplies = booleanPreferencesKey("speakReplies")
    val humor = intPreferencesKey("humor")
    val persona = stringPreferencesKey("persona")
    val memoryEnabled = booleanPreferencesKey("memoryEnabled")
    val historyTurns = intPreferencesKey("historyTurns")
    val autoListen = booleanPreferencesKey("autoListen")
    val continuous = booleanPreferencesKey("continuous")
    val bubbleEnabled = booleanPreferencesKey("bubbleEnabled")
    val accent = stringPreferencesKey("accent")
    val city = stringPreferencesKey("city")
    val filesTree = stringPreferencesKey("filesTree")
}

class SettingsRepo(private val ctx: Context) {
    val flow: Flow<AppSettings> = ctx.store.data.map { p ->
        val d = AppSettings()
        AppSettings(
            model = p[K.model] ?: d.model,
            temperature = p[K.temperature] ?: d.temperature,
            maxTokens = p[K.maxTokens] ?: d.maxTokens,
            language = p[K.language] ?: d.language,
            voiceName = p[K.voiceName] ?: d.voiceName,
            rate = p[K.rate] ?: d.rate,
            pitch = p[K.pitch] ?: d.pitch,
            speakReplies = p[K.speakReplies] ?: d.speakReplies,
            humor = p[K.humor] ?: d.humor,
            persona = p[K.persona] ?: d.persona,
            memoryEnabled = p[K.memoryEnabled] ?: d.memoryEnabled,
            historyTurns = p[K.historyTurns] ?: d.historyTurns,
            autoListen = p[K.autoListen] ?: d.autoListen,
            continuous = p[K.continuous] ?: d.continuous,
            bubbleEnabled = p[K.bubbleEnabled] ?: d.bubbleEnabled,
            accent = p[K.accent] ?: d.accent,
            city = p[K.city] ?: d.city,
            filesTree = p[K.filesTree] ?: d.filesTree
        )
    }

    suspend fun current(): AppSettings = flow.first()

    suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        ctx.store.edit { it[key] = value }
    }

    suspend fun clearAll() {
        ctx.store.edit { it.clear() }
    }
}
