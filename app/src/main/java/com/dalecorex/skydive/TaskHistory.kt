package com.dalecorex.skydive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

object TaskHistory {
    private const val PREFS = "skydive_task_history"
    private const val KEY = "entries"
    private const val MAX_ENTRIES = 100

    @Synchronized
    fun add(context: Context, tool: String?, status: String?, note: String?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try {
            JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        } catch (error: Exception) {
            JSONArray()
        }

        val updated = JSONArray()
        try {
            val entry = JSONObject()
            entry.put("time", System.currentTimeMillis())
            entry.put("tool", tool ?: "unknown")
            entry.put("status", status ?: "UNKNOWN")
            entry.put("note", note ?: "")
            updated.put(entry)
            for (i in 0 until old.length()) {
                if (updated.length() >= MAX_ENTRIES) break
                val existing = old.optJSONObject(i) ?: continue
                updated.put(existing)
            }
        } catch (error: Exception) {
        }
        prefs.edit().putString(KEY, updated.toString()).apply()
    }

    fun format(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entries = try {
            JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        } catch (error: Exception) {
            JSONArray()
        }
        if (entries.length() == 0) return "No saved task activity yet."
        val output = StringBuilder()
        val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            if (output.isNotEmpty()) output.append("\n\n")
            output.append(format.format(Date(item.optLong("time"))))
                .append("\n").append(item.optString("status", "UNKNOWN"))
                .append(" • ").append(item.optString("tool", "unknown"))
            val note = item.optString("note", "")
            if (note.isNotEmpty()) output.append("\n").append(note)
        }
        return output.toString()
    }
}
