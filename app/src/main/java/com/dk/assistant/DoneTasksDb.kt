package com.dk.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.dk.assistant.agent.master.DoneRules
import org.json.JSONArray

/**
 * 6 दिसंबर 2026 (मालिक: "हर पूरे काम को फ़ोन के लोकल डेटाबेस (Room/SQLite) में सेव करो, कम से कम पिछले 20, ऐप बंद होने पर भी").
 * [DoneTasks] की सूची अब SQLite में (एक पंक्ति = एक काम: क्रम, बोली बात, ऐप, सर्च / मैसेज / कॉल, समय, सफल/असफल).
 * पहली बार पुरानी SharedPreferences वाली सूची यहीं आ जाती है. भारी Room नहीं - सादा SQLiteOpenHelper ([TaskListDb] जैसा).
 */
object DoneTasksDb {
    private const val DB_NAME = "dk_done_tasks.db"
    private const val DB_VERSION = 1
    /** इतनी पंक्तियाँ फ़ोन में (मालिक: कम से कम 20) */
    const val KEEP_ROWS = 50

    private class Db(c: Context) : SQLiteOpenHelper(c, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE tasks(seq INTEGER PRIMARY KEY, said TEXT NOT NULL, app TEXT NOT NULL, kind TEXT NOT NULL, " +
                "query TEXT NOT NULL, contact TEXT NOT NULL, ok INTEGER NOT NULL DEFAULT 1, at INTEGER NOT NULL, json TEXT NOT NULL)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Volatile private var db: Db? = null
    private fun db(c: Context): SQLiteDatabase = (db ?: synchronized(this) { db ?: Db(c.applicationContext).also { db = it } }).writableDatabase

    /** पुराने से नए क्रम में */
    fun load(c: Context): List<DoneRules.Task> = try {
        db(c).rawQuery("SELECT json FROM tasks ORDER BY seq ASC", null).use { cur ->
            val a = JSONArray()
            while (cur.moveToNext()) a.put(org.json.JSONObject(cur.getString(0)))
            DoneRules.decode(a.toString())
        }
    } catch (e: Exception) { Quiet.note(e); emptyList() }

    fun add(c: Context, t: DoneRules.Task) {
        try {
            val json = JSONArray(DoneRules.encode(listOf(t))).getJSONObject(0).toString()
            db(c).insertWithOnConflict("tasks", null, ContentValues().apply {
                put("seq", t.seq); put("said", t.said); put("app", t.app); put("kind", t.kind.name); put("query", t.query)
                put("contact", t.contact); put("ok", if (t.ok) 1 else 0); put("at", t.at); put("json", json)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            db(c).execSQL("DELETE FROM tasks WHERE seq NOT IN (SELECT seq FROM tasks ORDER BY seq DESC LIMIT $KEEP_ROWS)")
        } catch (e: Exception) { Quiet.note(e) }
    }
}
