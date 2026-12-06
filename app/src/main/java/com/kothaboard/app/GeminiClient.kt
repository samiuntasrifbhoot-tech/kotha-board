package com.kothaboard.app

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * AI dictation client — calls the Google Gemini API directly with the
 * user's OWN free API key (Google AI Studio), stored only on-device.
 * Same wiring pattern as the Quran Vocab app's AI Tutor (v1.5.1):
 * `x-goog-api-key` header, generateContent, inline base64 audio.
 *
 * v0.2: model rotation. Models are tried in order with the SAME key;
 * a 429 / quota error moves on to the next model. Any other error
 * (e.g. a bad key, 401/403) stops immediately — rotating cannot fix it.
 * If every model is quota-exhausted, [Result.QuotaExhausted] is
 * returned so the caller can fall back to the Groq backup provider.
 */
object GeminiClient {

    private val MODELS = listOf(
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash",
        "gemini-2.0-flash"
    )

    const val NOT_HEARD_MARKER = "[শোনা যায়নি]"

    val PROMPT = """
        You are a speech-cleaning engine for a Bengali dictation app.
        Transcribe the attached audio recording and clean it up.

        The speaker speaks Bangla (Bengali), often mixed with English words.

        Rules:
        1. Write the Bangla parts in Bengali script. Keep English words that
           the speaker actually said in English, written in Latin script.
        2. Remove fillers and hesitations (উম্‌, আহ্‌, মানে, ইয়ে, uh, um),
           stutters, and accidental repetitions of the same word or phrase.
        3. If the speaker corrects themselves mid-sentence, keep ONLY the
           final corrected version and drop the earlier attempt.
        4. Add correct punctuation (।, ,, ?, !) and sentence breaks. Start a
           new paragraph when the topic clearly changes.
        5. Do NOT add, invent, summarise or explain anything. Do not wrap the
           result in quotes or headings.
        6. Return ONLY the cleaned text, nothing else.
        7. If the audio is silent or unintelligible, return exactly:
           $NOT_HEARD_MARKER
    """.trimIndent()

    sealed class Result {
        data class Success(val text: String) : Result()
        data class Failure(val bengaliMessage: String) : Result()

        /** Every model returned 429/quota — caller should try the backup. */
        object QuotaExhausted : Result()
    }

    /** Blocking call — run from a background thread. */
    fun transcribe(audioFile: File, apiKey: String): Result {
        val audioB64 = try {
            Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
        } catch (e: Exception) {
            return Result.Failure("অডিওটা পড়া যায়নি। আরেকবার রেকর্ড করে চেষ্টা করুন।")
        }

        for (model in MODELS) {
            when (val r = transcribeWithModel(audioB64, apiKey, model)) {
                is Result.Success -> return r
                is Result.Failure -> return r
                Result.QuotaExhausted -> continue // try the next model
            }
        }
        return Result.QuotaExhausted
    }

    private fun transcribeWithModel(audioB64: String, apiKey: String, model: String): Result {
        return try {
            val audioPart = JSONObject()
                .put("mime_type", "audio/mp4")
                .put("data", audioB64)
            val parts = JSONArray()
                .put(JSONObject().put("text", PROMPT))
                .put(JSONObject().put("inline_data", audioPart))
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                .put("generationConfig", JSONObject().put("temperature", 0.2))

            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 90_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = try {
                    conn.errorStream?.bufferedReader()?.readText() ?: ""
                } catch (e: Exception) {
                    ""
                }
                if (code == 429 || isQuotaError(errBody)) {
                    return Result.QuotaExhausted
                }
                return Result.Failure(messageForHttpError(code))
            }

            val responseText = conn.inputStream.bufferedReader().readText()
            val text = extractText(responseText)
            when {
                text == null ->
                    Result.Failure("AI কোনো লেখা দেয়নি। আরেকবার চেষ্টা করুন।")
                text.trim() == NOT_HEARD_MARKER ->
                    Result.Failure("কথা ঠিকমতো শোনা যায়নি। একটু জোরে, পরিষ্কার করে আবার বলুন।")
                text.isBlank() ->
                    Result.Failure("AI কোনো লেখা দেয়নি। আরেকবার চেষ্টা করুন।")
                else -> Result.Success(text.trim())
            }
        } catch (e: Exception) {
            Result.Failure("ইন্টারনেটে সমস্যা হচ্ছে। সংযোগ ঠিক করে আবার চেষ্টা করুন।")
        }
    }

    private fun isQuotaError(body: String): Boolean {
        if (body.isEmpty()) return false
        return try {
            val status = JSONObject(body).optJSONObject("error")?.optString("status") ?: ""
            status == "RESOURCE_EXHAUSTED"
        } catch (e: Exception) {
            body.contains("RESOURCE_EXHAUSTED") || body.contains("quota", ignoreCase = true)
        }
    }

    private fun extractText(responseJson: String): String? {
        return try {
            val root = JSONObject(responseJson)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts") ?: return null
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val t = parts.getJSONObject(i).optString("text", "")
                if (t.isNotEmpty()) sb.append(t)
            }
            sb.toString()
        } catch (e: Exception) {
            null
        }
    }

    private fun messageForHttpError(code: Int): String {
        return when (code) {
            400 -> "অডিওটা পাঠানো যায়নি (ফাইলটা হয়তো খুব বড় বা নষ্ট)। আরেকবার রেকর্ড করে চেষ্টা করুন।"
            401, 403 -> "আপনার Gemini API key-টা কাজ করছে না। Settings-এ গিয়ে key-টা ঠিকমতো বসানো আছে কিনা দেখুন।"
            else -> "AI সার্ভারে সমস্যা হয়েছে (error $code)। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
        }
    }
}
