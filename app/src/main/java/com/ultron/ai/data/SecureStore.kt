package com.ultron.ai.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** API keys Android Keystore-backed EncryptedSharedPreferences me store hoti hain. */
class SecureStore(ctx: Context) {
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        ctx, "ultron_secure",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var geminiKey: String?
        get() = prefs.getString("gemini", null)?.takeIf { it.isNotBlank() }
        set(v) { prefs.edit().putString("gemini", v).apply() }

    var youtubeKey: String?
        get() = prefs.getString("youtube", null)?.takeIf { it.isNotBlank() }
        set(v) { prefs.edit().putString("youtube", v).apply() }

    var connected: Boolean
        get() = prefs.getBoolean("connected", false)
        set(v) { prefs.edit().putBoolean("connected", v).apply() }

    var models: List<String>
        get() = prefs.getString("models", "")!!.split("|").filter { it.isNotBlank() }
        set(v) { prefs.edit().putString("models", v.joinToString("|")).apply() }

    fun clearAll() { prefs.edit().clear().apply() }
}
