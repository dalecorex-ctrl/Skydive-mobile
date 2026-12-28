package com.dalecorex.skydive

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

class TeacherAnswerCache(context: Context) : SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {
    data class Hit(val question: String, val answer: String, val model: String, val confidence: Double)

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE teacher_answers (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "question TEXT NOT NULL," +
                "normalized TEXT NOT NULL UNIQUE," +
                "answer TEXT NOT NULL," +
                "model TEXT NOT NULL," +
                "created_at INTEGER NOT NULL," +
                "last_used INTEGER NOT NULL," +
                "hits INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE INDEX teacher_answers_recent ON teacher_answers(last_used DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    }

    @Synchronized
    fun find(question: String): Hit? {
        val normalized = normalize(question)
        if (normalized.isEmpty()) return null
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.delete("teacher_answers", "created_at < ?", arrayOf((now - TTL_MS).toString()))
        db.rawQuery("SELECT question, answer, model, normalized FROM teacher_answers ORDER BY last_used DESC LIMIT ?", arrayOf(MAX_ROWS.toString())).use { cursor ->
            var best: Hit? = null
            var bestScore = 0.0
            while (cursor.moveToNext()) {
                val candidate = cursor.getString(3)
                val score = if (normalized == candidate) 1.0 else similarity(normalized, candidate)
                if (score > bestScore) {
                    bestScore = score
                    best = Hit(cursor.getString(0), cursor.getString(1), cursor.getString(2), score)
                }
            }
            val hit = best
            if (hit != null && bestScore >= MATCH_THRESHOLD) {
                db.execSQL("UPDATE teacher_answers SET last_used=?, hits=hits+1 WHERE normalized=?", arrayOf<Any>(now, normalize(hit.question)))
                return hit
            }
            return null
        }
    }

    @Synchronized
    fun save(question: String?, answer: String?, model: String?): Boolean {
        if (question == null || answer == null) return false
        val q = question.trim()
        val a = answer.trim()
        val normalized = normalize(q)
        if (normalized.length < 3 || a.isEmpty() || a.length > 16000 || q.length > 2000) return false
        val sensitive = (q + " " + a).lowercase(Locale.ROOT)
        if (Regex("(?s).*\\b(password|passwd|api[_ -]?key|access[_ -]?token|secret|authorization: bearer)\\b.*").matches(sensitive) ||
                Regex("(?s).*\\b[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}\\b.*").matches(sensitive) ||
                Regex("(?s).*\\b(?:\\+?\\d[\\d ()-]{7,}\\d)\\b.*").matches(sensitive)) return false
        val now = System.currentTimeMillis()
        val values = ContentValues()
        values.put("question", q)
        values.put("normalized", normalized)
        values.put("answer", a)
        values.put("model", model ?: "teacher-model")
        values.put("created_at", now)
        values.put("last_used", now)
        val db = writableDatabase
        db.insertWithOnConflict("teacher_answers", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        db.execSQL("DELETE FROM teacher_answers WHERE id NOT IN (SELECT id FROM teacher_answers ORDER BY last_used DESC LIMIT ?)", arrayOf<Any>(MAX_ROWS))
        return true
    }

    @Synchronized
    fun count(): Int {
        getReadableDatabase().rawQuery("SELECT COUNT(*) FROM teacher_answers", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    @Synchronized
    fun clear() {
        writableDatabase.delete("teacher_answers", null, null)
    }

    @Synchronized
    fun summary(): String {
        val out = StringBuilder()
        getReadableDatabase().rawQuery("SELECT question, model, hits FROM teacher_answers ORDER BY last_used DESC LIMIT 20", null).use { cursor ->
            while (cursor.moveToNext()) {
                if (out.isNotEmpty()) out.append("\n\n")
                out.append("• ").append(cursor.getString(0)).append("\n  ").append(cursor.getString(1))
                    .append(" · reused ").append(cursor.getInt(2)).append(" time(s)")
            }
        }
        return if (out.isEmpty()) "No teacher answers cached yet." else out.toString()
    }

    companion object {
        private const val DB_NAME = "skydive_teacher_answers.db"
        private const val DB_VERSION = 1
        private const val MAX_ROWS = 300
        private const val TTL_MS = 180L * 24 * 60 * 60 * 1000
        private const val MATCH_THRESHOLD = 0.72
        private val STOP = setOf(
            "a", "an", "the", "is", "are", "was", "were", "be", "been", "being", "to", "of", "in", "on", "at",
            "for", "from", "with", "and", "or", "but", "about", "how", "what", "when", "where", "why", "who",
            "can", "could", "would", "should", "do", "does", "did", "please", "me", "my", "i", "you", "your"
        )

        private fun normalize(value: String?): String {
            if (value == null) return ""
            return value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().replace(Regex("\\s+"), " ")
        }

        private fun similarity(a: String, b: String): Double {
            val left = tokens(a)
            val right = tokens(b)
            if (left.isEmpty() || right.isEmpty()) return 0.0
            val intersection = left.toMutableSet()
            intersection.retainAll(right)
            val union = left.toMutableSet()
            union.addAll(right)
            return intersection.size.toDouble() / union.size
        }

        private fun tokens(value: String): Set<String> {
            return value.split(" ").filter { it.length > 1 && it !in STOP }.toSet()
        }
    }
}
