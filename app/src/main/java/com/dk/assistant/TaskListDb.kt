package com.dk.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 6 दिसंबर 2026 (मालिक: "हर काम पर GitHub में 'DK काम: ...' Issue बनता है - मुझे नहीं चाहिए").
 * कोडिंग टीम की काम-सूची (T1, T2... [IssueTasks.body] वाली ही शक्ल, ✔ समेत) फ़ोन के अपने SQLite में - ऐप क्रैश / बंद हो
 * तब भी अगली बार वही सूची पढ़कर पूरे काम छूटें, बाकी वहीं से. GitHub Issue सिर्फ़ Settings का स्विच
 * "काम-सूची GitHub Issue में दिखाओ" ([Prefs.coderIssueTasks], default बंद) चालू हो तब. पुराने Issue कभी नहीं मिटते.
 */
object TaskListDb {
    private const val DB_NAME = "dk_task_lists.db"
    private const val DB_VERSION = 1

    private class Db(c: Context) : SQLiteOpenHelper(c, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE lists(repo TEXT NOT NULL, k TEXT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, closed INTEGER NOT NULL DEFAULT 0, at INTEGER NOT NULL, PRIMARY KEY(repo, k))")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Volatile private var db: Db? = null
    private fun db(c: Context): SQLiteDatabase = (db ?: synchronized(this) { db ?: Db(c.applicationContext).also { db = it } }).writableDatabase

    /** उसी काम-सूची (key) का सहेजा विवरण - "" = नहीं (नई सूची). IO thread */
    fun load(c: Context, repo: String, key: String): String = try {
        db(c).rawQuery("SELECT body FROM lists WHERE repo=? AND k=?", arrayOf(repo, key)).use { if (it.moveToFirst()) it.getString(0) else "" }
    } catch (e: Exception) { Quiet.note(e); "" }

    /** हर कदम पर सहेजो (closed = सारे काम पूरे). IO thread */
    fun save(c: Context, repo: String, key: String, title: String, body: String, closed: Boolean) {
        try {
            db(c).insertWithOnConflict("lists", null, ContentValues().apply {
                put("repo", repo); put("k", key); put("title", title.take(200)); put("body", body)
                put("closed", if (closed) 1 else 0); put("at", System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_REPLACE)
            // बहुत पुरानी (90 दिन) पूरी हुई सूचियाँ हटें - फ़ोन भरे नहीं (GitHub पर कुछ नहीं मिटता)
            db(c).delete("lists", "closed=1 AND at<?", arrayOf((System.currentTimeMillis() - 90L * 24 * 3600_000L).toString()))
        } catch (e: Exception) { Quiet.note(e) }
    }
}
