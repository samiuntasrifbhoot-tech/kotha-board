package com.kothaboard.app

import android.content.Context

/** On-device settings. The Gemini API key never leaves the phone except
 *  as the `x-goog-api-key` header on the user's own Gemini API calls. */
object Prefs {

    private const val PREFS = "kothaboard_settings"
    private const val KEY_GEMINI = "gemini_api_key"

    fun getGeminiKey(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GEMINI, "")?.trim() ?: ""

    fun saveGeminiKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_GEMINI, key.trim()).apply()
    }
}
