package com.smitpark.ampssm

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

data class PrintJob(
    val id: Long,
    val widthMode: String,
    val title: String,
    val textContent: String,
    val status: String,
    val lastError: String,
    val attempts: Int,
    val createdAt: Long
)

/**
 * Lightweight SQLite-backed thermal print queue so failed receipts persist
 * when a Bluetooth printer runs out of paper or disconnects.
 */
class PrintQueueManager(context: Context) :
    SQLiteOpenHelper(context, "amps_print_queue.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS print_jobs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                width_mode TEXT NOT NULL,
                title TEXT NOT NULL,
                text_content TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                last_error TEXT DEFAULT '',
                attempts INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS print_jobs")
        onCreate(db)
    }

    fun enqueue(widthMode: String, title: String, textContent: String): Long {
        val cv = ContentValues().apply {
            put("width_mode", widthMode)
            put("title", title)
            put("text_content", textContent)
            put("status", "pending")
            put("last_error", "")
            put("attempts", 0)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("print_jobs", null, cv)
    }

    fun markPrinted(id: Long) {
        val cv = ContentValues().apply {
            put("status", "printed")
            put("last_error", "")
        }
        writableDatabase.update("print_jobs", cv, "id=?", arrayOf(id.toString()))
        pruneOldPrinted()
    }

    fun markFailed(id: Long, error: String) {
        writableDatabase.execSQL(
            "UPDATE print_jobs SET status='failed', last_error=?, attempts=attempts+1 WHERE id=?",
            arrayOf(error.take(240), id)
        )
    }

    fun getPendingOrFailed(limit: Int = 25): List<PrintJob> {
        val list = mutableListOf<PrintJob>()
        val cur = readableDatabase.rawQuery(
            "SELECT id, width_mode, title, text_content, status, last_error, attempts, created_at " +
                "FROM print_jobs WHERE status IN ('pending','failed') ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        )
        cur.use {
            while (it.moveToNext()) {
                list.add(
                    PrintJob(
                        id = it.getLong(0),
                        widthMode = it.getString(1),
                        title = it.getString(2),
                        textContent = it.getString(3),
                        status = it.getString(4),
                        lastError = it.getString(5) ?: "",
                        attempts = it.getInt(6),
                        createdAt = it.getLong(7)
                    )
                )
            }
        }
        return list
    }

    fun getPendingCount(): Int {
        val cur = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM print_jobs WHERE status IN ('pending','failed')",
            null
        )
        cur.use {
            return if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    fun getPendingJson(): String {
        val arr = JSONArray()
        for (j in getPendingOrFailed()) {
            arr.put(JSONObject().apply {
                put("id", j.id)
                put("width_mode", j.widthMode)
                put("title", j.title)
                put("status", j.status)
                put("last_error", j.lastError)
                put("attempts", j.attempts)
                put("created_at", j.createdAt)
            })
        }
        return arr.toString()
    }

    fun deleteJob(id: Long) {
        writableDatabase.delete("print_jobs", "id=?", arrayOf(id.toString()))
    }

    fun clearPending() {
        writableDatabase.delete("print_jobs", "status IN ('pending','failed')", null)
    }

    private fun pruneOldPrinted() {
        writableDatabase.execSQL(
            "DELETE FROM print_jobs WHERE status='printed' AND id NOT IN " +
                "(SELECT id FROM print_jobs WHERE status='printed' ORDER BY id DESC LIMIT 30)"
        )
    }
}
