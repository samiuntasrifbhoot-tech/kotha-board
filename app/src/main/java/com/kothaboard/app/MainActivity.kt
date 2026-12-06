package com.kothaboard.app

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * KothaBoard v0.2 (Phase 1) — AI Bangla voice dictation.
 * One big mic button: record -> AI cleans the speech -> copy / share /
 * edit, with a local history of past dictations. v0.2 adds an
 * auto-switch fallback chain: Gemini models rotate on quota errors
 * (flash-lite -> flash -> 2.0-flash), then the Groq backup provider
 * takes over, so a daily limit on one model never stops dictation.
 * The keyboard itself arrives in Phase 2 (see FEATURES.md).
 */
class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var micButton: Button
    private lateinit var engineText: TextView
    private lateinit var resultEdit: EditText
    private lateinit var historyList: ListView
    private lateinit var historyAdapter: ArrayAdapter<String>
    private val historyEntries = ArrayList<HistoryStore.Entry>()

    private var recorder: MediaRecorder? = null
    private var audioFile: File? = null
    private var recording = false
    private var processing = false

    private val ui = Handler(Looper.getMainLooper())
    private var elapsedSeconds = 0
    private val timerTick = object : Runnable {
        override fun run() {
            if (recording) {
                elapsedSeconds++
                statusText.text = "🔴 রেকর্ড হচ্ছে… $elapsedSeconds সেকেন্ড\nথামাতে আবার mic-এ চাপ দিন"
                ui.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        micButton = findViewById(R.id.micButton)
        engineText = findViewById(R.id.engineText)
        resultEdit = findViewById(R.id.resultEdit)
        historyList = findViewById(R.id.historyList)

        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        micButton.setOnClickListener { onMicTapped() }
        findViewById<Button>(R.id.copyButton).setOnClickListener { copyResult() }
        findViewById<Button>(R.id.shareButton).setOnClickListener { shareResult() }
        findViewById<Button>(R.id.clearHistoryButton).setOnClickListener {
            HistoryStore.clear(this)
            refreshHistory()
            toast("ইতিহাস মুছে ফেলা হয়েছে")
        }

        historyAdapter = ArrayAdapter(this, R.layout.item_history, ArrayList())
        historyList.adapter = historyAdapter
        historyList.setOnItemClickListener { _, _, position, _ ->
            val entry = historyEntries.getOrNull(position) ?: return@setOnItemClickListener
            resultEdit.setText(entry.text)
            resultEdit.setSelection(resultEdit.text.length)
            engineText.visibility = View.GONE
            statusText.text = "আগের লেখা খোলা হয়েছে — copy বা share করুন"
        }
        refreshHistory()
    }

    override fun onResume() {
        super.onResume()
        if (!recording && !processing && statusText.text.isNullOrBlank()) {
            statusText.text = defaultStatus()
        } else if (!recording && !processing) {
            if (!hasAnyKey()) {
                statusText.text = defaultStatus()
            }
        }
    }

    private fun hasAnyKey(): Boolean =
        Prefs.getGeminiKey(this).isNotEmpty() || Prefs.getGroqKey(this).isNotEmpty()

    private fun defaultStatus(): String =
        if (!hasAnyKey())
            "আগে Settings-এ আপনার ফ্রি Gemini API key বসান, তারপর mic চেপে কথা বলুন"
        else
            "mic চেপে কথা বলুন — AI গুছিয়ে লিখে দেবে"

    // ---------- recording ----------

    private fun onMicTapped() {
        if (processing) return
        if (recording) {
            stopRecordingAndTranscribe()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
            return
        }
        startRecording()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_AUDIO) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startRecording()
            } else {
                statusText.text = "মাইকের অনুমতি ছাড়া কথা রেকর্ড করা যাবে না। আবার mic চেপে অনুমতি দিন।"
            }
        }
    }

    private fun startRecording() {
        try {
            val file = File(cacheDir, "dictation.m4a")
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION") MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(16000)
            rec.setAudioChannels(1)
            rec.setAudioEncodingBitRate(64000)
            rec.setMaxDuration(MAX_DURATION_MS)
            rec.setOutputFile(file.absolutePath)
            rec.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED && recording) {
                    toast("সর্বোচ্চ ৫ মিনিট হয়ে গেছে — পাঠিয়ে দিচ্ছি")
                    stopRecordingAndTranscribe()
                }
            }
            rec.prepare()
            rec.start()
            recorder = rec
            audioFile = file
            recording = true
            elapsedSeconds = 0
            micButton.text = "⏹ থামান"
            statusText.text = "🔴 রেকর্ড হচ্ছে… 0 সেকেন্ড\nথামাতে আবার mic-এ চাপ দিন"
            ui.postDelayed(timerTick, 1000)
        } catch (e: Exception) {
            recording = false
            recorder = null
            statusText.text = "রেকর্ড শুরু করা যাচ্ছে না। ফোনটা একবার বন্ধ করে আবার খুলে চেষ্টা করুন।"
        }
    }

    private fun stopRecordingAndTranscribe() {
        val file = audioFile
        try {
            recorder?.stop()
        } catch (e: Exception) {
            // Recording too short / already stopped — handled below.
        }
        releaseRecorder()
        recording = false
        ui.removeCallbacks(timerTick)
        micButton.text = "🎤 বলতে চাপ দিন"

        if (file == null || !file.exists() || file.length() < 2000) {
            statusText.text = "রেকর্ডটা খুব ছোট হয়ে গেছে। আরেকটু লম্বা করে কথা বলুন।"
            return
        }

        if (!hasAnyKey()) {
            statusText.text =
                "আপনার কোনো API key বসানো নেই। উপরের Settings বাটনে চাপ দিয়ে ফ্রি Gemini key-টা বসান — তারপর বললেই লেখা হবে।"
            return
        }
        if (!isOnline()) {
            statusText.text = "ইন্টারনেট সংযোগ নেই। Wi-Fi বা মোবাইল ডাটা চালু করে আবার চেষ্টা করুন।"
            return
        }

        processing = true
        micButton.isEnabled = false
        statusText.text = "⏳ AI আপনার কথা গুছিয়ে লিখছে… একটু অপেক্ষা করুন"
        thread {
            val outcome = runDictationChain(file)
            ui.post {
                processing = false
                micButton.isEnabled = true
                when (outcome) {
                    is DictationOutcome.Done -> {
                        resultEdit.setText(outcome.text)
                        resultEdit.setSelection(resultEdit.text.length)
                        engineText.text = "লেখাটা এসেছে: ${outcome.engine} থেকে"
                        engineText.visibility = View.VISIBLE
                        HistoryStore.add(this, outcome.text)
                        refreshHistory()
                        statusText.text = "✅ হয়ে গেছে! লেখাটা নিচে — copy বা share করুন, চাইলে এখানেই ঠিক করে নিন"
                    }
                    is DictationOutcome.Failed -> {
                        statusText.text = "⚠️ " + outcome.bengaliMessage
                    }
                }
            }
        }
    }

    private sealed class DictationOutcome {
        data class Done(val text: String, val engine: String) : DictationOutcome()
        data class Failed(val bengaliMessage: String) : DictationOutcome()
    }

    /**
     * The auto-switch chain (blocking — background thread):
     * Gemini (models rotate internally on quota) -> Groq backup.
     * A non-quota Gemini failure (bad key, network) stops the chain —
     * switching providers cannot fix a wrong key.
     */
    private fun runDictationChain(file: File): DictationOutcome {
        val geminiKey = Prefs.getGeminiKey(this)
        val groqKey = Prefs.getGroqKey(this)

        if (geminiKey.isNotEmpty()) {
            when (val r = GeminiClient.transcribe(file, geminiKey)) {
                is GeminiClient.Result.Success ->
                    return DictationOutcome.Done(r.text, "Gemini")
                is GeminiClient.Result.Failure ->
                    return DictationOutcome.Failed(r.bengaliMessage)
                GeminiClient.Result.QuotaExhausted -> {
                    // All Gemini models hit today's limit — fall through
                    // to the Groq backup below.
                }
            }
        }

        if (groqKey.isNotEmpty()) {
            return when (val r = GroqClient.transcribeAndClean(file, groqKey)) {
                is GroqClient.Result.Success ->
                    DictationOutcome.Done(r.text, "Groq backup")
                is GroqClient.Result.Failure ->
                    DictationOutcome.Failed(r.bengaliMessage)
                GroqClient.Result.QuotaExhausted ->
                    DictationOutcome.Failed(
                        "আজকের দুটো ফ্রি limit-ই শেষ (Gemini আর Groq)। আগামীকাল আবার চলবে।"
                    )
            }
        }

        return DictationOutcome.Failed(
            if (geminiKey.isNotEmpty())
                "আজকের Gemini ফ্রি limit শেষ হয়ে গেছে। Settings-এ ফ্রি Groq backup key বসালে এমন দিনেও কাজ থামবে না — না বসালে আগামীকাল আবার চলবে।"
            else
                "কোনো key কাজ করছে না। Settings-এ গিয়ে key ঠিকমতো বসানো আছে কিনা দেখুন।"
        )
    }

    private fun releaseRecorder() {
        try {
            recorder?.release()
        } catch (e: Exception) {
            // ignore
        }
        recorder = null
    }

    override fun onDestroy() {
        if (recording) {
            try {
                recorder?.stop()
            } catch (e: Exception) {
                // ignore
            }
        }
        releaseRecorder()
        super.onDestroy()
    }

    // ---------- result actions ----------

    private fun copyResult() {
        val text = resultEdit.text.toString().trim()
        if (text.isEmpty()) {
            toast("আগে কিছু বলুন — লেখা এলে তারপর copy হবে")
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("KothaBoard", text))
        toast("লেখা copy হয়েছে — এখন যেকোনো অ্যাপে paste করুন")
    }

    private fun shareResult() {
        val text = resultEdit.text.toString().trim()
        if (text.isEmpty()) {
            toast("আগে কিছু বলুন — লেখা এলে তারপর share হবে")
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "লেখাটা পাঠান"))
    }

    // ---------- helpers ----------

    private fun refreshHistory() {
        historyEntries.clear()
        historyEntries.addAll(HistoryStore.load(this))
        val fmt = SimpleDateFormat("d MMM, h:mm a", Locale("bn", "BD"))
        historyAdapter.clear()
        historyAdapter.addAll(historyEntries.map { e ->
            val firstLine = e.text.replace("\n", " ").take(60)
            "🕐 ${fmt.format(Date(e.timestamp))}\n$firstLine…"
        })
        historyAdapter.notifyDataSetChanged()
        findViewById<TextView>(R.id.historyTitle).text =
            if (historyEntries.isEmpty()) "আগের লেখাগুলো (এখনো কিছু নেই)"
            else "আগের লেখাগুলো (চাপ দিলে খুলবে)"
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    companion object {
        private const val REQ_AUDIO = 1001
        private const val MAX_DURATION_MS = 5 * 60 * 1000
    }
}
