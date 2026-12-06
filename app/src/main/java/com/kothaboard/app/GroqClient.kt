package com.kothaboard.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Backup dictation provider — Groq (free API key from console.groq.com),
 * used only when Gemini is quota-exhausted on every model, or when no
 * Gemini key is set. Two steps, both OpenAI-compatible:
 *   1. POST the recorded audio (AAC in an .m4a container — an accepted
 *      upload format) as multipart/form-data to
 *      /openai/v1/audio/transcriptions, model whisper-large-v3-turbo,
 *      language bn.
 *   2. Clean the raw transcript with a Groq chat model using the same
 *      cleanup rules as the Gemini prompt.
 */
object GroqClient {

    private const val TRANSCRIBE_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
    private const val CHAT_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val TRANSCRIBE_MODEL = "whisper-large-v3-turbo"
    private val CHAT_MODELS = listOf("openai/gpt-oss-20b", "openai/gpt-oss-120b")

    private val CLEANUP_PROMPT = """
        You are a text-cleaning engine for a Bengali dictation app.
        Below is a raw speech transcript. The speaker speaks Bangla
        (Bengali), often mixed with English words. Clean it up.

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
    """.trimIndent()

    sealed class Result {
        data class Success(val text: String) : Result()
        data class Failure(val bengaliMessage: String) : Result()

        /** Groq also returned 429 — both providers are done for today. */
        object QuotaExhausted : Result()
    }

    /** Blocking call — run from a background thread. */
    fun transcribeAndClean(audioFile: File, apiKey: String): Result {
        val raw = when (val r = transcribe(audioFile, apiKey)) {
            is StepResult.Ok -> r.text
            is StepResult.Fail -> return r.result
        }
        if (raw.isBlank()) {
            return Result.Failure("কথা ঠিকমতো শোনা যায়নি। একটু জোরে, পরিষ্কার করে আবার বলুন।")
        }
        return when (val r = clean(raw, apiKey)) {
            is StepResult.Ok ->
                if (r.text.isBlank()) Result.Success(raw.trim()) else Result.Success(r.text.trim())
            is StepResult.Fail -> r.result
        }
    }

    private sealed class StepResult {
        data class Ok(val text: String) : StepResult()
        data class Fail(val result: Result) : StepResult()
    }

    private fun transcribe(audioFile: File, apiKey: String): StepResult {
        return try {
            val boundary = "KothaBoardBoundary" + System.currentTimeMillis()
            val conn = (URL(TRANSCRIBE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            DataOutputStream(conn.outputStream).use { out ->
                writeField(out, boundary, "model", TRANSCRIBE_MODEL)
                writeField(out, boundary, "language", "bn")
                writeField(out, boundary, "response_format", "json")
                // File part: the app records AAC audio in an .m4a (MP4)
                // container; Groq accepts m4a uploads.
                out.writeBytes("--$boundary\r\n")
                out.writeBytes(
                    "Content-Disposition: form-data; name=\"file\"; filename=\"dictation.m4a\"\r\n"
                )
                out.writeBytes("Content-Type: audio/mp4\r\n\r\n")
                out.write(audioFile.readBytes())
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                return StepResult.Fail(failureForCode(code, isChat = false))
            }
            val responseText = conn.inputStream.bufferedReader().readText()
            val text = try {
                JSONObject(responseText).optString("text", "")
            } catch (e: Exception) {
                ""
            }
            StepResult.Ok(text)
        } catch (e: Exception) {
            StepResult.Fail(
                Result.Failure("ইন্টারনেটে সমস্যা হচ্ছে। সংযোগ ঠিক করে আবার চেষ্টা করুন।")
            )
        }
    }

    private fun writeField(out: DataOutputStream, boundary: String, name: String, value: String) {
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
        out.write(value.toByteArray(Charsets.UTF_8))
        out.writeBytes("\r\n")
    }

    private fun clean(rawText: String, apiKey: String): StepResult {
        for (model in CHAT_MODELS) {
            when (val r = cleanWithModel(rawText, apiKey, model)) {
                is StepResult.Ok -> return r
                is StepResult.Fail -> {
                    if (r.result is Result.QuotaExhausted) continue // try fallback model
                    return r
                }
            }
        }
        return StepResult.Fail(Result.QuotaExhausted)
    }

    private fun cleanWithModel(rawText: String, apiKey: String, model: String): StepResult {
        return try {
            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", CLEANUP_PROMPT))
                .put(JSONObject().put("role", "user").put("content", rawText))
            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.2)

            val conn = (URL(CHAT_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 90_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                return StepResult.Fail(failureForCode(code, isChat = true))
            }
            val responseText = conn.inputStream.bufferedReader().readText()
            val text = try {
                JSONObject(responseText)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "") ?: ""
            } catch (e: Exception) {
                ""
            }
            StepResult.Ok(text)
        } catch (e: Exception) {
            StepResult.Fail(
                Result.Failure("ইন্টারনেটে সমস্যা হচ্ছে। সংযোগ ঠিক করে আবার চেষ্টা করুন।")
            )
        }
    }

    private fun failureForCode(code: Int, isChat: Boolean): Result {
        return when (code) {
            401, 403 -> Result.Failure(
                "আপনার Groq API key-টা কাজ করছে না। Settings-এ গিয়ে key-টা ঠিকমতো বসানো আছে কিনা দেখুন।"
            )
            429 -> Result.QuotaExhausted
            400 -> Result.Failure(
                if (isChat) "লেখাটা গোছানো যায়নি। আরেকবার চেষ্টা করুন।"
                else "অডিওটা পাঠানো যায়নি (ফাইলটা হয়তো খুব বড় বা নষ্ট)। আরেকবার রেকর্ড করে চেষ্টা করুন।"
            )
            else -> Result.Failure(
                "ব্যাকআপ সার্ভারে সমস্যা হয়েছে (error $code)। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
            )
        }
    }
}
