package com.dk.assistant

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 7 दिसंबर 2026 (मालिक: रिमाइंडर / जन्मदिन): हर रिमाइंडर फ़ोन के अंदर SQLite में ([ReminderRules.Rem]).
 * सादा SQLiteOpenHelper (भारी Room नहीं) - ऐप बंद / फ़ोन restart / update के बाद भी बचा रहे, कोई सर्वर नहीं.
 */
object ReminderDb {
    private const val DB_NAME = "dk_reminders.db"
    private const val DB_VERSION = 2   // 2 = ask (DK बंद था तब बजा, बाद में पूछना)
    private const val T = "reminders"

    private class Db(c: Context) : SQLiteOpenHelper(c, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE $T(id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT NOT NULL, at INTEGER NOT NULL, rep TEXT NOT NULL, " +
                "kind TEXT NOT NULL, created INTEGER NOT NULL, done INTEGER NOT NULL DEFAULT 0, fired INTEGER NOT NULL DEFAULT 0, greeted INTEGER NOT NULL DEFAULT 0, ask INTEGER NOT NULL DEFAULT 0)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // पुराने रिमाइंडर बचे रहें - सिर्फ़ नया कॉलम जुड़े
            if (oldVersion < 2) db.execSQL("ALTER TABLE $T ADD COLUMN ask INTEGER NOT NULL DEFAULT 0")
        }
    }

    @Volatile private var db: Db? = null
    private fun db(c: Context): SQLiteDatabase = (db ?: synchronized(this) { db ?: Db(c.applicationContext).also { db = it } }).writableDatabase

    /** test: ऐप दोबारा खुलने जैसा (खुला DB बंद, फिर डिस्क से) */
    internal fun closeForTest() = synchronized(this) { try { db?.close() } catch (e: Exception) { Quiet.note(e) }; db = null }

    private fun values(r: ReminderRules.Rem) = ContentValues().apply {
        put("text", r.text); put("at", r.at); put("rep", r.rep.code); put("kind", r.kind.code); put("created", r.created)
        put("done", if (r.done) 1 else 0); put("fired", r.fired); put("greeted", r.greeted); put("ask", if (r.ask) 1 else 0)
    }

    /** नया = नई id के साथ लौटाता है (गलती = id 0) */
    fun add(c: Context, r: ReminderRules.Rem): ReminderRules.Rem = synchronized(this) {
        try { r.copy(id = db(c).insert(T, null, values(r))) } catch (e: Exception) { Quiet.note(e); r.copy(id = 0) }
    }

    fun put(c: Context, r: ReminderRules.Rem) = synchronized(this) {
        try { db(c).update(T, values(r), "id=?", arrayOf(r.id.toString())) } catch (e: Exception) { Quiet.note(e) }
        Unit
    }

    fun delete(c: Context, id: Long) = synchronized(this) {
        try { db(c).delete(T, "id=?", arrayOf(id.toString())) } catch (e: Exception) { Quiet.note(e) }
        Unit
    }

    fun get(c: Context, id: Long): ReminderRules.Rem? = synchronized(this) {
        try { db(c).query(T, null, "id=?", arrayOf(id.toString()), null, null, null).use { if (it.moveToFirst()) row(it) else null } }
        catch (e: Exception) { Quiet.note(e); null }
    }

    fun all(c: Context): List<ReminderRules.Rem> = synchronized(this) {
        try { db(c).query(T, null, null, null, null, null, "at ASC").use { cur -> buildList { while (cur.moveToNext()) add(row(cur)) } } }
        catch (e: Exception) { Quiet.note(e); emptyList() }
    }

    /** पूरे हो चुके (एक बार वाले, बज गए) इतने पुराने = हटाओ */
    fun sweepDone(c: Context, before: Long) = synchronized(this) {
        try { db(c).delete(T, "done=1 AND fired<?", arrayOf(before.toString())) } catch (e: Exception) { Quiet.note(e) }
        Unit
    }

    private fun row(c: Cursor) = ReminderRules.Rem(
        id = c.getLong(c.getColumnIndexOrThrow("id")), text = c.getString(c.getColumnIndexOrThrow("text")),
        at = c.getLong(c.getColumnIndexOrThrow("at")), rep = ReminderRules.Rep.of(c.getString(c.getColumnIndexOrThrow("rep"))),
        kind = ReminderRules.Kind.of(c.getString(c.getColumnIndexOrThrow("kind"))), created = c.getLong(c.getColumnIndexOrThrow("created")),
        done = c.getInt(c.getColumnIndexOrThrow("done")) == 1, fired = c.getLong(c.getColumnIndexOrThrow("fired")),
        greeted = c.getInt(c.getColumnIndexOrThrow("greeted")), ask = c.getInt(c.getColumnIndexOrThrow("ask")) == 1,
    )
}
