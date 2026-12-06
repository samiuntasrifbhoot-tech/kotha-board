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
 * model gemini-2.5-flash-lite, `x-goog-api-key` header, generateContent.
 *
 * The recorded audio is sent as inline base64; the prompt instructs the
 * model to return ONLY the cleaned, punctuated text.
 */
object GeminiClient {

    private const val MODEL = "gemini-2.5-flash-lite"
    private const val URL_STR =
        "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"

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
    }

    /** Blocking call — run from a background thread. */
    fun transcribe(audioFile: File, apiKey: String): Result {
        return try {
            val audioB64 = Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)

            val audioPart = JSONObject()
                .put("mime_type", "audio/mp4")
                .put("data", audioB64)
            val parts = JSONArray()
                .put(JSONObject().put("text", PROMPT))
                .put(JSONObject().put("inline_data", audioPart))
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                .put("generationConfig", JSONObject().put("temperature", 0.2))

            val conn = (URL(URL_STR).openConnection() as HttpURLConnection).apply {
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
                return Result.Failure(messageForHttpError(code, errBody))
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

    private fun messageForHttpError(code: Int, body: String): String {
        return when (code) {
            400 -> "অডিওটা পাঠানো যায়নি (ফাইলটা হয়তো খুব বড় বা নষ্ট)। আরেকবার রেকর্ড করে চেষ্টা করুন।"
            401, 403 -> "আপনার Gemini API key-টা কাজ করছে না। Settings-এ গিয়ে key-টা ঠিকমতো বসানো আছে কিনা দেখুন।"
            429 -> "আজকের ফ্রি limit শেষ হয়ে গেছে। আগামীকাল আবার চলবে।"
            else -> "AI সার্ভারে সমস্যা হয়েছে (error $code)। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
        }
    }
}
