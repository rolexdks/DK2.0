package com.dk.assistant.dkphone

import android.Manifest
import android.content.Context
import android.provider.CallLog

/** कॉल इतिहास (READ_CALL_LOG / WRITE_CALL_LOG) */
object CallLogRepo {
    enum class Kind { IN, OUT, MISSED, REJECTED, BLOCKED, OTHER }

    data class Entry(val id: Long, val number: String, val name: String?, val time: Long, val durationSec: Long, val kind: Kind)

    fun kindOf(type: Int): Kind = when (type) {
        CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> Kind.IN
        CallLog.Calls.OUTGOING_TYPE -> Kind.OUT
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.VOICEMAIL_TYPE -> Kind.MISSED
        CallLog.Calls.REJECTED_TYPE -> Kind.REJECTED
        CallLog.Calls.BLOCKED_TYPE -> Kind.BLOCKED
        else -> Kind.OTHER
    }

    fun recent(c: Context, limit: Int = 300): List<Entry> {
        if (!PhoneRoles.has(c, Manifest.permission.READ_CALL_LOG)) return emptyList()
        val out = ArrayList<Entry>()
        runCatching {
            c.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.TYPE),
                null, null, CallLog.Calls.DATE + " DESC",
            )?.use { cur ->
                while (cur.moveToNext() && out.size < limit) {
                    out += Entry(cur.getLong(0), cur.getString(1) ?: "", cur.getString(2), cur.getLong(3), cur.getLong(4), kindOf(cur.getInt(5)))
                }
            }
        }
        return out
    }

    fun delete(c: Context, id: Long): Boolean {
        if (!PhoneRoles.has(c, Manifest.permission.WRITE_CALL_LOG)) return false
        return runCatching { c.contentResolver.delete(CallLog.Calls.CONTENT_URI, "${CallLog.Calls._ID}=?", arrayOf(id.toString())) > 0 }.getOrDefault(false)
    }

    fun deleteNumber(c: Context, number: String): Int {
        if (!PhoneRoles.has(c, Manifest.permission.WRITE_CALL_LOG)) return 0
        val ids = recent(c, 2000).filter { PhoneRules.samePhone(it.number, number) }.map { it.id }
        return ids.count { delete(c, it) }
    }
}
