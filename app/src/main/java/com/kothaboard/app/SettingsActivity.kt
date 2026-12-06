package com.kothaboard.app

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast

/** Settings: the user's own free API keys (BYOK) — Gemini (main) and
 *  Groq (backup). Both stored only on this phone; each is used only for
 *  the user's own dictation calls to that provider. */
class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val keyEdit = findViewById<EditText>(R.id.keyEdit)
        keyEdit.setText(Prefs.getGeminiKey(this))
        val groqKeyEdit = findViewById<EditText>(R.id.groqKeyEdit)
        groqKeyEdit.setText(Prefs.getGroqKey(this))

        findViewById<Button>(R.id.saveKeyButton).setOnClickListener {
            val geminiKey = keyEdit.text.toString().trim()
            val groqKey = groqKeyEdit.text.toString().trim()
            Prefs.saveGeminiKey(this, geminiKey)
            Prefs.saveGroqKey(this, groqKey)
            val savedAny = geminiKey.isNotEmpty() || groqKey.isNotEmpty()
            Toast.makeText(
                this,
                if (savedAny) "✅ Key সেভ হয়েছে" else "দুটো key-ই মুছে ফেলা হয়েছে",
                Toast.LENGTH_LONG
            ).show()
            if (savedAny) finish()
        }
        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
    }
}
