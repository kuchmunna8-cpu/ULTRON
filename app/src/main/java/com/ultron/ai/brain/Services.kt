package com.ultron.ai.brain

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

object Net {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            it.body?.string().orEmpty()
        }
    }

    fun online(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val n = cm.activeNetwork ?: return false
        val c = cm.getNetworkCapabilities(n) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/** Open-Meteo: free, no API key. */
object Weather {
    suspend fun get(city: String): String {
        val g = JSONObject(Net.get("https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1&language=en"))
        val res = g.optJSONArray("results") ?: return "Bhai '$city' naam ka shehar nahi mila."
        val r = res.getJSONObject(0)
        val lat = r.getDouble("latitude"); val lon = r.getDouble("longitude")
        val place = r.optString("name") + (r.optString("country").let { if (it.isNotEmpty()) ", $it" else "" })
        val w = JSONObject(Net.get(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1"
        ))
        val cur = w.getJSONObject("current")
        val d = w.getJSONObject("daily")
        fun f(x: Double) = String.format(Locale.US, "%.0f", x)
        val max = d.getJSONArray("temperature_2m_max").optDouble(0)
        val min = d.getJSONArray("temperature_2m_min").optDouble(0)
        val rain = d.getJSONArray("precipitation_probability_max").optInt(0)
        return "$place: abhi ${f(cur.getDouble("temperature_2m"))}°C (feels like ${f(cur.getDouble("apparent_temperature"))}°C), " +
            "${describe(cur.getInt("weather_code"))}. Humidity ${cur.getInt("relative_humidity_2m")}%, hawa ${f(cur.getDouble("wind_speed_10m"))} km/h. " +
            "Aaj max ${f(max)}°C / min ${f(min)}°C, baarish ka chance $rain%."
    }

    private fun describe(c: Int) = when (c) {
        0 -> "saaf aasmaan"; 1, 2 -> "halke baadal"; 3 -> "baadal chhaye"
        45, 48 -> "kohra"; in 51..57 -> "bauchhar"; in 61..67 -> "baarish"
        in 71..77 -> "barfbaari"; in 80..82 -> "tez baarish ki fuhaar"; in 95..99 -> "toofan/bijli"
        else -> "mausam mila-jula"
    }
}

/** Optional: YouTube Data API v3 se pehla video id nikalna (user ki khud ki key). */
object YouTube {
    suspend fun firstVideoId(query: String, key: String): String? {
        val j = JSONObject(Net.get(
            "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=1&q=${Uri.encode(query)}&key=${Uri.encode(key)}"
        ))
        val items = j.optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        return items.getJSONObject(0).optJSONObject("id")?.optString("videoId")?.takeIf { it.isNotBlank() }
    }
}
