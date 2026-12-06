package com.kothaboard.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Local history of past dictations, stored only on-device (newest first). */
object HistoryStore {

    private const val PREFS = "kothaboard_history"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 50

    data class Entry(val timestamp: Long, val text: String)

    fun load(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Entry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Entry(o.optLong("ts", 0L), o.optString("text", "")))
            }
            out.filter { it.text.isNotBlank() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun add(context: Context, text: String) {
        val items = ArrayList(load(context))
        items.add(0, Entry(System.currentTimeMillis(), text))
        save(context, items.take(MAX_ITEMS))
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_ITEMS).apply()
    }

    private fun save(context: Context, items: List<Entry>) {
        val arr = JSONArray()
        for (e in items) {
            arr.put(JSONObject().put("ts", e.timestamp).put("text", e.text))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ITEMS, arr.toString()).apply()
    }
}
