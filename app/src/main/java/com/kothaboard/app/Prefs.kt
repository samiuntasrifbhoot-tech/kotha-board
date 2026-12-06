package com.kothaboard.app

import android.content.Context

/** On-device settings. The API keys never leave the phone except as
 *  auth headers on the user's own API calls to that provider. */
object Prefs {

    private const val PREFS = "kothaboard_settings"
    private const val KEY_GEMINI = "gemini_api_key"
    private const val KEY_GROQ = "groq_api_key"

    fun getGeminiKey(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GEMINI, "")?.trim() ?: ""

    fun saveGeminiKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_GEMINI, key.trim()).apply()
    }

    fun getGroqKey(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GROQ, "")?.trim() ?: ""

    fun saveGroqKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_GROQ, key.trim()).apply()
    }
}
