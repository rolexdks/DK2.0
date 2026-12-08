package com.dk.assistant.dkphone

import android.Manifest
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log

/** SMS पढ़ना / भेजना (content://sms + SmsManager) */
object SmsRepo {
    data class Msg(val id: Long, val threadId: Long, val address: String, val body: String, val time: Long, val type: Int, val read: Boolean) {
        val outgoing get() = type != Telephony.Sms.MESSAGE_TYPE_INBOX
    }
    data class Thread(val threadId: Long, val address: String, val last: Msg, val unread: Int, val count: Int)

    fun isDefault(c: Context) = Telephony.Sms.getDefaultSmsPackage(c) == c.packageName

    private val COLS = arrayOf(Telephony.Sms._ID, Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ)

    private fun query(c: Context, sel: String?, args: Array<String>?, limit: Int): List<Msg> {
        if (!PhoneRoles.has(c, Manifest.permission.READ_SMS)) return emptyList()
        val out = ArrayList<Msg>()
        runCatching {
            c.contentResolver.query(Telephony.Sms.CONTENT_URI, COLS, sel, args, Telephony.Sms.DATE + " DESC")?.use { cur ->
                while (cur.moveToNext() && out.size < limit) {
                    out += Msg(cur.getLong(0), cur.getLong(1), cur.getString(2) ?: "", cur.getString(3) ?: "", cur.getLong(4), cur.getInt(5), cur.getInt(6) == 1)
                }
            }
        }.onFailure { Log.w("DkSms", "query", it) }
        return out
    }

    /** सारी बातचीत (हर थ्रेड का आख़िरी संदेश) */
    fun threads(c: Context, scan: Int = 8000): List<Thread> {
        val all = query(c, null, null, scan)
        return all.groupBy { it.threadId }.map { (tid, l) ->
            Thread(tid, l.first().address, l.first(), l.count { !it.read && !it.outgoing }, l.size)
        }.sortedByDescending { it.last.time }
    }

    fun messages(c: Context, threadId: Long, address: String?): List<Msg> {
        val l = if (threadId > 0) query(c, "${Telephony.Sms.THREAD_ID}=?", arrayOf(threadId.toString()), 2000)
        else query(c, null, null, 4000).filter { PhoneRules.samePhone(it.address, address) || it.address.equals(address, true) }
        return l.reversed()
    }

    fun threadIdFor(c: Context, address: String): Long =
        runCatching { Telephony.Threads.getOrCreateThreadId(c, address) }.getOrDefault(0L)

    fun markRead(c: Context, threadId: Long) {
        if (!isDefault(c) || threadId <= 0) return
        runCatching {
            c.contentResolver.update(Telephony.Sms.CONTENT_URI, ContentValues().apply { put(Telephony.Sms.READ, 1); put(Telephony.Sms.SEEN, 1) },
                "${Telephony.Sms.THREAD_ID}=? AND ${Telephony.Sms.READ}=0", arrayOf(threadId.toString()))
        }
    }

    fun deleteThread(c: Context, threadId: Long): Boolean {
        if (!isDefault(c)) return false
        return runCatching { c.contentResolver.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms.THREAD_ID}=?", arrayOf(threadId.toString())) > 0 }.getOrDefault(false)
    }

    fun deleteMessage(c: Context, id: Long): Boolean {
        if (!isDefault(c)) return false
        return runCatching { c.contentResolver.delete(Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, id.toString()), null, null) > 0 }.getOrDefault(false)
    }

    /** आया SMS सिस्टम डेटाबेस में लिखो (डिफ़ॉल्ट मैसेज ऐप को यह खुद करना होता है) */
    fun insertInbox(c: Context, address: String, body: String, time: Long, sub: Int = -1): Uri? {
        if (!isDefault(c)) return null
        return runCatching {
            c.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address); put(Telephony.Sms.BODY, body); put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.DATE_SENT, time); put(Telephony.Sms.READ, 0); put(Telephony.Sms.SEEN, 0)
                if (sub >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, sub)
            })
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun manager(c: Context): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(SmsManager::class.java) else SmsManager.getDefault()

    /** SMS भेजो (लंबा हो तो कई हिस्सों में) - सफल हुआ तो true */
    fun send(c: Context, address: String, text: String): Boolean {
        if (address.isBlank() || text.isBlank() || !PhoneRoles.has(c, Manifest.permission.SEND_SMS)) return false
        return runCatching {
            val sm = manager(c)
            val parts = sm.divideMessage(text)
            var uri: Uri? = null
            if (isDefault(c)) {
                uri = c.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, ContentValues().apply {
                    put(Telephony.Sms.ADDRESS, address); put(Telephony.Sms.BODY, text); put(Telephony.Sms.DATE, System.currentTimeMillis()); put(Telephony.Sms.READ, 1)
                })
            }
            val sentPi = PendingIntent.getBroadcast(c, (System.nanoTime() and 0xffff).toInt(),
                Intent(c, DkPhoneActionReceiver::class.java).setAction(DkPhoneActionReceiver.SMS_SENT).putExtra("uri", uri?.toString()),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val sents = ArrayList<PendingIntent>().apply { repeat(parts.size) { add(sentPi) } }
            if (parts.size > 1) sm.sendMultipartTextMessage(address, null, parts, sents, null)
            else sm.sendTextMessage(address, null, text, sentPi, null)
            true
        }.getOrElse { Log.w("DkSms", "send", it); false }
    }

    /** वर्गीकरण - उपयोगकर्ता की बदली श्रेणी पहले */
    fun categorize(c: Context, address: String, body: String): SmsClassifier.Result {
        DkPhonePrefs.catOverride(c, address)?.let { return SmsClassifier.Result(it, otp = if (it == SmsClassifier.Cat.OTP) SmsClassifier.extractOtp(body) else null, verified = it == SmsClassifier.Cat.BANK, why = "आपकी चुनी श्रेणी") }
        return SmsClassifier.classify(address, body, ContactsRepo.isSaved(c, address))
    }
}
