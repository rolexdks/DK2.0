package com.dk.assistant.biz

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 17 दिसंबर 2026 (Module 5): बिज़नेस डैशबोर्ड का SQLite (फ़ोन में, कहीं बाहर नहीं).
 * तालिकाएँ: calls (आए/गए), leads, customers, orders (ऑर्डर / बुकिंग), payments (जमा / उधार), queue (कॉल कतार).
 */
class BizDb private constructor(c: Context) : SQLiteOpenHelper(c.applicationContext, "dk_business.db", null, 1) {
    data class Row(val id: Long, val ts: Long, val a: String, val b: String, val c: String, val n: Long, val d: String)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE calls(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, dir TEXT, number TEXT, name TEXT, secs INTEGER, note TEXT)")
        db.execSQL("CREATE TABLE leads(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, name TEXT, phone TEXT, status TEXT, amount INTEGER, note TEXT)")
        db.execSQL("CREATE TABLE customers(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, name TEXT, phone TEXT, city TEXT, amount INTEGER, note TEXT)")
        db.execSQL("CREATE TABLE orders(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, name TEXT, item TEXT, status TEXT, amount INTEGER, note TEXT)")
        db.execSQL("CREATE TABLE payments(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, name TEXT, phone TEXT, kind TEXT, amount INTEGER, note TEXT)")
        db.execSQL("CREATE TABLE queue(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, name TEXT, phone TEXT, status TEXT, amount INTEGER, note TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit   // अभी v1 - कोई बदलाव नहीं

    /** हर तालिका के 6 कॉलम एक ही रूप में: (a, b, c, n, d) = तालिका के हिसाब से (नीचे [COLS]) */
    fun add(table: String, a: String, b: String = "", c: String = "", n: Long = 0, d: String = "", ts: Long = System.currentTimeMillis()): Long {
        val k = COLS.getValue(table)
        return writableDatabase.insert(table, null, ContentValues().apply {
            put("ts", ts); put(k[0], a); put(k[1], b); put(k[2], c); put(k[3], n); put(k[4], d)
        })
    }

    fun list(table: String, limit: Int = 200, where: String? = null, args: Array<String>? = null): List<Row> {
        val k = COLS.getValue(table)
        return readableDatabase.query(table, arrayOf("id", "ts") + k, where, args, null, null, "id DESC", limit.toString()).use { cur ->
            val out = ArrayList<Row>()
            while (cur.moveToNext()) out += Row(cur.getLong(0), cur.getLong(1), cur.getString(2).orEmpty(), cur.getString(3).orEmpty(),
                cur.getString(4).orEmpty(), cur.getLong(5), cur.getString(6).orEmpty())
            out
        }
    }

    fun count(table: String, where: String? = null, args: Array<String>? = null): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $table" + (where?.let { " WHERE $it" } ?: ""), args).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun sum(table: String, col: String, where: String, args: Array<String>): Long =
        readableDatabase.rawQuery("SELECT COALESCE(SUM($col),0) FROM $table WHERE $where", args).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun setStatus(table: String, id: Long, status: String) {
        val col = if (table == "calls") "note" else "status"
        writableDatabase.update(table, ContentValues().apply { put(col, status) }, "id=?", arrayOf(id.toString()))
    }

    fun delete(table: String, id: Long) { writableDatabase.delete(table, "id=?", arrayOf(id.toString())) }
    fun clear(table: String) { writableDatabase.delete(table, null, null) }

    companion object {
        /** तालिका -> (a, b, c, n, d) के असली कॉलम */
        val COLS = mapOf(
            "calls" to listOf("dir", "number", "name", "secs", "note"),
            "leads" to listOf("name", "phone", "status", "amount", "note"),
            "customers" to listOf("name", "phone", "city", "amount", "note"),
            "orders" to listOf("name", "item", "status", "amount", "note"),
            "payments" to listOf("name", "phone", "kind", "amount", "note"),
            "queue" to listOf("name", "phone", "status", "amount", "note"),
        )
        @Volatile private var inst: BizDb? = null
        fun get(c: Context): BizDb = inst ?: synchronized(this) { inst ?: BizDb(c).also { inst = it } }
    }
}
