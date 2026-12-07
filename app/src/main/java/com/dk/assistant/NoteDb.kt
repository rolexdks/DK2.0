package com.dk.assistant

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 7 दिसंबर 2026 (मालिक: DK की नोटबुक / हिसाब / सामान की लिस्ट): हर नोट फ़ोन के अंदर SQLite में
 * (किताब, लिखा, रकम, समय). सादा SQLiteOpenHelper - ऐप बंद / restart के बाद भी बचा रहे, कोई सर्वर नहीं.
 */
object NoteDb {
    private const val DB_NAME = "dk_notebook.db"
    private const val DB_VERSION = 1
    private const val T = "notes"

    private class Db(c: Context) : SQLiteOpenHelper(c, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE $T(id INTEGER PRIMARY KEY AUTOINCREMENT, book TEXT NOT NULL, text TEXT NOT NULL, amount REAL, at INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX notes_book ON $T(book, at)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Volatile private var db: Db? = null
    private fun db(c: Context): SQLiteDatabase = (db ?: synchronized(this) { db ?: Db(c.applicationContext).also { db = it } }).writableDatabase

    /** test: ऐप दोबारा खुलने जैसा */
    internal fun closeForTest() = synchronized(this) { try { db?.close() } catch (e: Exception) { Quiet.note(e) }; db = null }

    fun add(c: Context, n: NoteRules.Note): NoteRules.Note = synchronized(this) {
        try {
            val id = db(c).insert(T, null, ContentValues().apply {
                put("book", n.book); put("text", n.text); put("at", n.at)
                if (n.amount != null) put("amount", n.amount) else putNull("amount")
            })
            n.copy(id = id)
        } catch (e: Exception) { Quiet.note(e); n.copy(id = 0) }
    }

    fun book(c: Context, book: String): List<NoteRules.Note> = query(c, "book=?", arrayOf(book))

    fun all(c: Context): List<NoteRules.Note> = query(c, null, null)

    /** किताबें + कितनी एंट्री (नई पहले) */
    fun books(c: Context): List<Pair<String, Int>> = synchronized(this) {
        try {
            db(c).rawQuery("SELECT book, COUNT(*), MAX(at) m FROM $T GROUP BY book ORDER BY m DESC", null).use { cur ->
                buildList { while (cur.moveToNext()) add(cur.getString(0) to cur.getInt(1)) }
            }
        } catch (e: Exception) { Quiet.note(e); emptyList() }
    }

    fun delete(c: Context, id: Long) = synchronized(this) {
        try { db(c).delete(T, "id=?", arrayOf(id.toString())) } catch (e: Exception) { Quiet.note(e) }
        Unit
    }

    fun clear(c: Context, book: String): Int = synchronized(this) {
        try { db(c).delete(T, "book=?", arrayOf(book)) } catch (e: Exception) { Quiet.note(e); 0 }
    }

    private fun query(c: Context, where: String?, args: Array<String>?): List<NoteRules.Note> = synchronized(this) {
        try { db(c).query(T, null, where, args, null, null, "at ASC, id ASC").use { cur -> buildList { while (cur.moveToNext()) add(row(cur)) } } }
        catch (e: Exception) { Quiet.note(e); emptyList() }
    }

    private fun row(c: Cursor): NoteRules.Note {
        val ai = c.getColumnIndexOrThrow("amount")
        return NoteRules.Note(
            id = c.getLong(c.getColumnIndexOrThrow("id")), book = c.getString(c.getColumnIndexOrThrow("book")),
            text = c.getString(c.getColumnIndexOrThrow("text")), amount = if (c.isNull(ai)) null else c.getDouble(ai),
            at = c.getLong(c.getColumnIndexOrThrow("at")),
        )
    }
}
