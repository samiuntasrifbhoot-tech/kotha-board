package com.kothaboard.app

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast

/** Settings: the user's own free Google Gemini API key (BYOK).
 *  Stored only on this phone; used only for the user's own dictation calls. */
class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val keyEdit = findViewById<EditText>(R.id.keyEdit)
        keyEdit.setText(Prefs.getGeminiKey(this))

        findViewById<Button>(R.id.saveKeyButton).setOnClickListener {
            val key = keyEdit.text.toString().trim()
            Prefs.saveGeminiKey(this, key)
            Toast.makeText(
                this,
                if (key.isEmpty()) "Key মুছে ফেলা হয়েছে" else "✅ Key সেভ হয়েছে",
                Toast.LENGTH_LONG
            ).show()
            if (key.isNotEmpty()) finish()
        }
        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
    }
}
