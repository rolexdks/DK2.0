package com.dk.assistant.dkphone

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.dk.assistant.R

/** नोटिफ़िकेशन के बटन - उठाओ/काटो/स्पीकर, SMS जवाब, OTP कॉपी, "बाद में याद दिलाओ" */
class DkPhoneActionReceiver : BroadcastReceiver() {
    companion object {
        const val ANSWER = "com.dk.assistant.dkphone.ANSWER"
        const val DECLINE = "com.dk.assistant.dkphone.DECLINE"
        const val HANGUP = "com.dk.assistant.dkphone.HANGUP"
        const val SPEAKER = "com.dk.assistant.dkphone.SPEAKER"
        const val SMS_REPLY = "com.dk.assistant.dkphone.SMS_REPLY"
        const val SMS_READ = "com.dk.assistant.dkphone.SMS_READ"
        const val SMS_SENT = "com.dk.assistant.dkphone.SMS_SENT"
        const val COPY_OTP = "com.dk.assistant.dkphone.COPY_OTP"
        const val REMIND = "com.dk.assistant.dkphone.REMIND"

        /** "Remind Me" - X मिनट बाद वापस कॉल करने की याद */
        fun scheduleRemind(c: Context, number: String, minutes: Int) {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            val pi = PendingIntent.getBroadcast(c, number.hashCode(), Intent(c, DkPhoneActionReceiver::class.java).setAction(REMIND).putExtra("addr", number),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            am.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + minutes * 60_000L, pi)
        }
    }

    override fun onReceive(c: Context, i: Intent) {
        val addr = i.getStringExtra("addr") ?: ""
        val nid = i.getIntExtra("nid", 0)
        when (i.action) {
            ANSWER -> { DkPhoneApi.answer(); DkInCallActivity.open(c) }
            DECLINE -> DkPhoneApi.decline()
            HANGUP -> DkPhoneApi.end()
            SPEAKER -> DkPhoneApi.speaker()
            SMS_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence(DkSmsReceiver.KEY_REPLY)?.toString()
                if (!text.isNullOrBlank() && SmsRepo.send(c, addr, text)) {
                    SmsRepo.markRead(c, i.getLongExtra("tid", 0)); NotificationManagerCompat.from(c).cancel(nid)
                } else Toast.makeText(c, "जवाब नहीं गया", Toast.LENGTH_SHORT).show()
            }
            SMS_READ -> { SmsRepo.markRead(c, i.getLongExtra("tid", 0)); NotificationManagerCompat.from(c).cancel(nid) }
            COPY_OTP -> {
                val otp = i.getStringExtra("otp") ?: return
                c.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("OTP", otp))
                Toast.makeText(c, "OTP $otp कॉपी हो गया", Toast.LENGTH_SHORT).show()
                SmsRepo.markRead(c, i.getLongExtra("tid", 0)); NotificationManagerCompat.from(c).cancel(nid)
            }
            SMS_SENT -> {
                if (resultCode != android.app.Activity.RESULT_OK) {
                    i.getStringExtra("uri")?.let { u ->
                        runCatching { c.contentResolver.update(Uri.parse(u), android.content.ContentValues().apply { put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED) }, null, null) }
                    }
                    Toast.makeText(c, "SMS नहीं गया (नेटवर्क/सिम देखें)", Toast.LENGTH_LONG).show()
                }
            }
            REMIND -> {
                CallHub.channels(c)
                val name = ContactsRepo.byNumber(c, addr)?.name ?: addr
                val call = PendingIntent.getActivity(c, addr.hashCode(), Intent(c, DkPhoneActivity::class.java).setAction(Intent.ACTION_DIAL).setData(Uri.fromParts("tel", addr, null)),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val n = NotificationCompat.Builder(c, CallHub.CH_MISC).setSmallIcon(R.drawable.ic_dk)
                    .setContentTitle("याद दिलाना: $name को कॉल करें").setContentText(addr).setAutoCancel(true).setContentIntent(call).build()
                runCatching { NotificationManagerCompat.from(c).notify(77300 + (addr.hashCode() and 0xff), n) }
            }
        }
    }
}
