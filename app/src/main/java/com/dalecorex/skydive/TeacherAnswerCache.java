package com.dalecorex.skydive;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Private on-device cache of teacher-model answers.
 * This is answer retrieval, not a transformer KV cache or a local language model.
 */
public final class TeacherAnswerCache extends SQLiteOpenHelper {
    private static final String DB_NAME = "skydive_teacher_answers.db";
    private static final int DB_VERSION = 1;
    private static final int MAX_ROWS = 300;
    private static final long TTL_MS = 180L * 24 * 60 * 60 * 1000;
    private static final double MATCH_THRESHOLD = 0.72;
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "a","an","the","is","are","was","were","be","been","being","to","of","in","on","at",
            "for","from","with","and","or","but","about","how","what","when","where","why","who",
            "can","could","would","should","do","does","did","please","me","my","i","you","your"
    ));

    public static final class Hit {
        public final String question;
        public final String answer;
        public final String model;
        public final double confidence;
        Hit(String question, String answer, String model, double confidence) {
            this.question = question; this.answer = answer; this.model = model; this.confidence = confidence;
        }
    }

    public TeacherAnswerCache(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
        setWriteAheadLoggingEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE teacher_answers (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "question TEXT NOT NULL," +
                "normalized TEXT NOT NULL UNIQUE," +
                "answer TEXT NOT NULL," +
                "model TEXT NOT NULL," +
                "created_at INTEGER NOT NULL," +
                "last_used INTEGER NOT NULL," +
                "hits INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE INDEX teacher_answers_recent ON teacher_answers(last_used DESC)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Preserve existing entries; future schema changes must use explicit migrations.
    }

    public synchronized Hit find(String question) {
        String normalized = normalize(question);
        if (normalized.isEmpty()) return null;
        long now = System.currentTimeMillis();
        SQLiteDatabase db = getWritableDatabase();
        db.delete("teacher_answers", "created_at < ?", new String[]{String.valueOf(now - TTL_MS)});
        try (Cursor c = db.rawQuery("SELECT question, answer, model, normalized FROM teacher_answers ORDER BY last_used DESC LIMIT ?", new String[]{String.valueOf(MAX_ROWS)})) {
            Hit best = null;
            double bestScore = 0;
            while (c.moveToNext()) {
                String candidate = c.getString(3);
                double score = normalized.equals(candidate) ? 1.0 : similarity(normalized, candidate);
                if (score > bestScore) {
                    bestScore = score;
                    best = new Hit(c.getString(0), c.getString(1), c.getString(2), score);
                }
            }
            if (best != null && bestScore >= MATCH_THRESHOLD) {
                ContentValues update = new ContentValues();
                update.put("last_used", now);
                db.execSQL("UPDATE teacher_answers SET last_used=?, hits=hits+1 WHERE normalized=?",
                        new Object[]{now, normalize(best.question)});
                return best;
            }
            return null;
        }
    }

    public synchronized boolean save(String question, String answer, String model) {
        if (question == null || answer == null) return false;
        String q = question.trim();
        String a = answer.trim();
        String normalized = normalize(q);
        if (normalized.length() < 3 || a.isEmpty() || a.length() > 16000 || q.length() > 2000) return false;
        // Do not persist obvious credentials or direct contact details in this reusable answer cache.
        String sensitive = (q + " " + a).toLowerCase(Locale.ROOT);
        if (sensitive.matches("(?s).*\\b(password|passwd|api[_ -]?key|access[_ -]?token|secret|authorization: bearer)\\b.*") ||
                sensitive.matches("(?s).*\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b.*") ||
                sensitive.matches("(?s).*\\b(?:\\+?\\d[\\d ()-]{7,}\\d)\\b.*")) return false;
        long now = System.currentTimeMillis();
        ContentValues values = new ContentValues();
        values.put("question", q);
        values.put("normalized", normalized);
        values.put("answer", a);
        values.put("model", model == null ? "teacher-model" : model);
        values.put("created_at", now);
        values.put("last_used", now);
        SQLiteDatabase db = getWritableDatabase();
        db.insertWithOnConflict("teacher_answers", null, values, SQLiteDatabase.CONFLICT_REPLACE);
        db.execSQL("DELETE FROM teacher_answers WHERE id NOT IN (SELECT id FROM teacher_answers ORDER BY last_used DESC LIMIT ?)",
                new Object[]{MAX_ROWS});
        return true;
    }

    public synchronized int count() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM teacher_answers", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public synchronized void clear() {
        getWritableDatabase().delete("teacher_answers", null, null);
    }

    public synchronized String summary() {
        StringBuilder out = new StringBuilder();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT question, model, hits FROM teacher_answers ORDER BY last_used DESC LIMIT 20", null)) {
            while (c.moveToNext()) {
                if (out.length() > 0) out.append("\\n\\n");
                out.append("• ").append(c.getString(0)).append("\\n  ").append(c.getString(1))
                        .append(" · reused ").append(c.getInt(2)).append(" time(s)");
            }
        }
        return out.length() == 0 ? "No teacher answers cached yet." : out.toString();
    }

    private static String normalize(String value) {
        if (value == null) return "";
        return value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
    }

    private static double similarity(String a, String b) {
        Set<String> left = tokens(a), right = tokens(b);
        if (left.isEmpty() || right.isEmpty()) return 0;
        Set<String> intersection = new HashSet<>(left);
        intersection.retainAll(right);
        Set<String> union = new HashSet<>(left);
        union.addAll(right);
        double jaccard = (double) intersection.size() / union.size();
        double coverage = (double) intersection.size() / Math.min(left.size(), right.size());
        return Math.max(jaccard, coverage * 0.82);
    }

    private static Set<String> tokens(String value) {
        Set<String> result = new HashSet<>();
        for (String token : value.split(" ")) if (token.length() > 1 && !STOP.contains(token)) result.add(token);
        return result;
    }
}
