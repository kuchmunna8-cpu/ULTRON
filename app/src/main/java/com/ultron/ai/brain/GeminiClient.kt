package com.ultron.ai.brain

import com.ultron.ai.data.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

class GeminiClient(private val keys: SecureStore) {

    sealed class Result {
        data class Ok(val text: String) : Result()
        data class Err(val msg: String) : Result()
    }

    data class Part(val text: String? = null, val mime: String? = null, val b64: String? = null)
    data class Turn(val role: String, val parts: List<Part>)
    data class ModelsResult(val models: List<String>, val error: String?)

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
    private val base = "https://generativelanguage.googleapis.com/v1beta"
    private val json = "application/json".toMediaType()

    suspend fun generate(
        model: String, system: String, turns: List<Turn>,
        temperature: Float, maxTokens: Int, search: Boolean = false
    ): Result {
        val key = keys.geminiKey ?: return Result.Err(NO_KEY)
        val body = JSONObject().apply {
            put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            put("contents", JSONArray().apply {
                turns.forEach { t ->
                    put(JSONObject().put("role", t.role).put("parts", JSONArray().apply {
                        t.parts.forEach { p ->
                            if (p.b64 != null) put(JSONObject().put("inline_data", JSONObject().put("mime_type", p.mime).put("data", p.b64)))
                            else put(JSONObject().put("text", p.text ?: ""))
                        }
                    }))
                }
            })
            put("generationConfig", JSONObject().put("temperature", temperature.toDouble()).put("maxOutputTokens", maxTokens))
            if (search) put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        }
        val req = Request.Builder()
            .url("$base/models/$model:generateContent")
            .header("x-goog-api-key", key)
            .post(body.toString().toRequestBody(json)).build()
        return try {
            val (code, resp) = exec(req)
            if (code !in 200..299) return Result.Err(friendly(code, resp))
            parse(resp)
        } catch (e: CancellationException) { throw e
        } catch (e: IOException) { Result.Err("Internet connection issue: ${e.message}")
        } catch (e: Exception) { Result.Err("Unexpected error: ${e.message}") }
    }

    suspend fun listModels(keyOverride: String? = null): ModelsResult {
        val key = keyOverride ?: keys.geminiKey ?: return ModelsResult(emptyList(), NO_KEY)
        val req = Request.Builder().url("$base/models?pageSize=200").header("x-goog-api-key", key).build()
        return try {
            val (code, resp) = exec(req)
            if (code !in 200..299) return ModelsResult(emptyList(), friendly(code, resp))
            val arr = JSONObject(resp).optJSONArray("models") ?: JSONArray()
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val methods = m.optJSONArray("supportedGenerationMethods")
                var ok = false
                if (methods != null) for (j in 0 until methods.length()) if (methods.getString(j) == "generateContent") ok = true
                if (ok) out.add(m.getString("name").removePrefix("models/"))
            }
            out.sort()
            ModelsResult(out, null)
        } catch (e: CancellationException) { throw e
        } catch (e: IOException) { ModelsResult(emptyList(), "Internet connection issue: ${e.message}")
        } catch (e: Exception) { ModelsResult(emptyList(), "Unexpected error: ${e.message}") }
    }

    private suspend fun exec(req: Request): Pair<Int, String> = withContext(Dispatchers.IO) {
        http.newCall(req).execute().use { r -> r.code to (r.body?.string().orEmpty()) }
    }

    private fun parse(resp: String): Result {
        val j = JSONObject(resp)
        val cands = j.optJSONArray("candidates")
        if (cands == null || cands.length() == 0) {
            val reason = j.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            return Result.Err(if (reason.isNotEmpty()) "Gemini ne request block ki ($reason)." else "Gemini ne khaali jawab diya.")
        }
        val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) for (i in 0 until parts.length()) {
            val p = parts.getJSONObject(i)
            if (!p.optBoolean("thought", false)) sb.append(p.optString("text", ""))
        }
        val t = sb.toString().trim()
        return if (t.isEmpty()) Result.Err("Gemini ne khaali jawab diya (token limit badhao ya dobara try karo).") else Result.Ok(t)
    }

    private fun friendly(code: Int, body: String): String {
        val msg = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrNull() ?: body.take(200)
        return when {
            code == 400 && msg.contains("API key", true) -> "API key galat ya invalid hai."
            code == 401 || code == 403 -> "Permission / API key problem ($code): $msg"
            code == 404 -> "Model nahi mila. Settings me dusra model chuno. ($msg)"
            code == 429 -> "Rate limit ya quota khatam. Thodi der baad try karo."
            code >= 500 -> "Gemini server issue ($code). Baad me try karo."
            else -> "Error $code: $msg"
        }
    }

    companion object {
        const val NO_KEY = "Gemini API key set nahi hai. Settings > Gemini API me key daalo."
    }
}
