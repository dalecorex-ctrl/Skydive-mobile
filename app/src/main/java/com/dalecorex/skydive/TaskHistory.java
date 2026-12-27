package com.dalecorex.skydive;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.Date;

/** Small on-device audit trail. Tool arguments and returned data are intentionally not stored. */
public final class TaskHistory {
    private static final String PREFS = "skydive_task_history";
    private static final String KEY = "entries";
    private static final int MAX_ENTRIES = 100;

    private TaskHistory() { }

    public static synchronized void add(Context context, String tool, String status, String note) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray old;
        try { old = new JSONArray(prefs.getString(KEY, "[]")); }
        catch (Exception ignored) { old = new JSONArray(); }

        JSONArray updated = new JSONArray();
        try {
            JSONObject entry = new JSONObject();
            entry.put("time", System.currentTimeMillis());
            entry.put("tool", tool == null ? "unknown" : tool);
            entry.put("status", status == null ? "UNKNOWN" : status);
            entry.put("note", note == null ? "" : note);
            updated.put(entry);
            for (int i = 0; i < old.length() && updated.length() < MAX_ENTRIES; i++) {
                JSONObject existing = old.optJSONObject(i);
                if (existing != null) updated.put(existing);
            }
        } catch (Exception ignored) { }
        prefs.edit().putString(KEY, updated.toString()).apply();
    }

    public static String format(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray entries;
        try { entries = new JSONArray(prefs.getString(KEY, "[]")); }
        catch (Exception ignored) { entries = new JSONArray(); }
        if (entries.length() == 0) return "No saved task activity yet.";
        StringBuilder output = new StringBuilder();
        DateFormat format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
        for (int i = 0; i < entries.length(); i++) {
            JSONObject item = entries.optJSONObject(i);
            if (item == null) continue;
            if (output.length() > 0) output.append("\n\n");
            output.append(format.format(new Date(item.optLong("time"))))
                    .append("\n").append(item.optString("status", "UNKNOWN"))
                    .append(" • ").append(item.optString("tool", "unknown"));
            String note = item.optString("note", "");
            if (!note.isEmpty()) output.append("\n").append(note);
        }
        return output.toString();
    }
}
