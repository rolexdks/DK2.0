package com.dk.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 7 दिसंबर 2026 (मालिक: "रिकॉर्ड सिर्फ़ फ़ोन के अंदर के डेटाबेस (Room / SQLite) में; कोई सर्वर नहीं, कोई नेटवर्क कॉल नहीं").
 * कोडिंग एजेंट के हर काम की एक पंक्ति ([CoderTaskRules.Rec]). सादा SQLiteOpenHelper (भारी Room नहीं - [DoneTasksDb] जैसा).
 * हर लिखाई उसी पल डिस्क पर (SQLite journal) = ऐप बंद / crash / फ़ोन restart पर भी बचा रहे.
 * बातचीत और चौकी अलग कॉलम में - सूची पढ़ते समय भारी हिस्से नहीं पढ़े जाते.
 */
object CoderTaskDb {
    private const val DB_NAME = "dk_coder_tasks.db"
    private const val DB_VERSION = 1

    private class Db(c: Context) : SQLiteOpenHelper(c, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE coder_tasks(id TEXT PRIMARY KEY, status TEXT NOT NULL, pr INTEGER NOT NULL DEFAULT 0, " +
                "created INTEGER NOT NULL, updated INTEGER NOT NULL, meta TEXT NOT NULL, chat TEXT NOT NULL DEFAULT '[]', ck TEXT NOT NULL DEFAULT '')")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Volatile private var db: Db? = null
    private fun db(c: Context): SQLiteDatabase = (db ?: synchronized(this) { db ?: Db(c.applicationContext).also { db = it } }).writableDatabase

    /** test: ऐप दोबारा खुलने जैसा (याद में खुला DB बंद, फिर डिस्क से) */
    internal fun closeForTest() = synchronized(this) { try { db?.close() } catch (e: Exception) { Quiet.note(e) }; db = null }

    fun put(c: Context, r: CoderTaskRules.Rec) = synchronized(this) {
        try {
            db(c).insertWithOnConflict("coder_tasks", null, ContentValues().apply {
                put("id", r.id); put("status", r.status.code); put("pr", r.prNum); put("created", r.created); put("updated", r.updated)
                put("meta", CoderTaskRules.metaJson(r)); put("chat", CoderTaskRules.chatJson(r.chat)); put("ck", r.ck)
            }, SQLiteDatabase.CONFLICT_REPLACE)
        } catch (e: Exception) { Quiet.note(e) }
        Unit
    }

    /** पूरा रिकॉर्ड (बातचीत + चौकी के साथ) */
    fun get(c: Context, id: String): CoderTaskRules.Rec? = try {
        db(c).rawQuery("SELECT meta, chat, ck FROM coder_tasks WHERE id = ?", arrayOf(id)).use { cur ->
            if (cur.moveToFirst()) CoderTaskRules.rec(cur.getString(0), cur.getString(1), cur.getString(2)) else null
        }
    } catch (e: Exception) { Quiet.note(e); null }

    /** सारे काम, नए पहले (बातचीत/चौकी के बिना - हल्का) */
    fun all(c: Context): List<CoderTaskRules.Rec> = try {
        db(c).rawQuery("SELECT meta FROM coder_tasks ORDER BY updated DESC", null).use { cur ->
            val out = ArrayList<CoderTaskRules.Rec>()
            while (cur.moveToNext()) CoderTaskRules.rec(cur.getString(0))?.let(out::add)
            out
        }
    } catch (e: Exception) { Quiet.note(e); emptyList() }

    fun delete(c: Context, id: String) = synchronized(this) {
        try { db(c).delete("coder_tasks", "id = ?", arrayOf(id)) } catch (e: Exception) { Quiet.note(e) }
        Unit
    }

    /** इस PR वाले सारे काम हटाओ (merge / बंद) */
    fun deleteByPr(c: Context, pr: Int): Int {
        if (pr <= 0) return 0
        return synchronized(this) { try { db(c).delete("coder_tasks", "pr = ?", arrayOf(pr.toString())) } catch (e: Exception) { Quiet.note(e); 0 } }
    }
}
