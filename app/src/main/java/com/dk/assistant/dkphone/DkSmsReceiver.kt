package com.dk.assistant.dkphone

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.dk.assistant.R

/** SMS_DELIVER - सिर्फ़ डिफ़ॉल्ट मैसेज ऐप को मिलता है। सिस्टम खुद इसे चलाता है (DK की मुख्य सेवा बंद हो तब भी)। */
class DkSmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val msgs = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull() ?: return
        val sub = intent.getIntExtra("subscription", -1)
        msgs.groupBy { it.displayOriginatingAddress ?: it.originatingAddress ?: "" }.forEach { (addr, parts) ->
            val body = parts.joinToString("") { it.displayMessageBody ?: it.messageBody ?: "" }
            val time = parts.first().timestampMillis
            handle(c.applicationContext, addr, body, time, sub)
        }
    }

    companion object {
        const val KEY_REPLY = "dkp_reply"

        fun handle(c: Context, addr: String, body: String, time: Long, sub: Int = -1) {
            val res = SmsRepo.categorize(c, addr, body)
            val route = SmsRules.route(
                SmsRules.Input(
                    cat = res.cat, saved = ContactsRepo.isSaved(c, addr), numberBlocked = DkBlock.isBlocked(c, addr),
                    autoBlockSpam = DkPhonePrefs.on(c, DkPhonePrefs.SMS_AUTO_BLOCK, true), hidePromo = DkPhonePrefs.on(c, DkPhonePrefs.SMS_HIDE_PROMO),
                    unknownFolder = DkPhonePrefs.on(c, DkPhonePrefs.SMS_UNKNOWN_FOLDER), sender = addr,
                ),
            )
            if (route.box == SmsRules.Box.BLOCKED) {
                // ब्लॉक/स्पैम फ़ोल्डर - इनबॉक्स में नहीं, कोई सूचना/आवाज़ नहीं
                DkPhonePrefs.vaultAdd(c, addr, body, time, route.box, res.cat); return
            }
            SmsRepo.insertInbox(c, addr, body, time, sub)
            if (route.notify) notify(c, addr, body, res)
        }

        fun notify(c: Context, addr: String, body: String, res: SmsClassifier.Result) {
            CallHub.channels(c)
            val name = ContactsRepo.byNumber(c, addr)?.name ?: addr
            val tid = SmsRepo.threadIdFor(c, addr)
            val nid = 78000 + (PhoneRules.key(addr).ifEmpty { addr }.hashCode() and 0x3ff)
            val open = PendingIntent.getActivity(c, nid, DkSmsThreadActivity.intent(c, addr, tid), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            fun act(a: String, req: Int, mutable: Boolean = false) = PendingIntent.getBroadcast(c, nid * 10 + req,
                Intent(c, DkPhoneActionReceiver::class.java).setAction(a).putExtra("addr", addr).putExtra("tid", tid).putExtra("nid", nid).putExtra("otp", res.otp),
                (if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE) or PendingIntent.FLAG_UPDATE_CURRENT)
            val badge = when (res.cat) {
                SmsClassifier.Cat.BANK -> if (res.verified) " ✓ बैंक" else " बैंक"
                SmsClassifier.Cat.OTP -> " · OTP"
                SmsClassifier.Cat.SPAM -> " ⚠ संदिग्ध"
                else -> ""
            }
            val b = NotificationCompat.Builder(c, CallHub.CH_MISC).setSmallIcon(R.drawable.ic_dk)
                .setContentTitle(name + badge).setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE).setAutoCancel(true).setContentIntent(open)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
            res.otp?.let { b.addAction(R.drawable.dkp_copy, "कॉपी करें: $it", act(DkPhoneActionReceiver.COPY_OTP, 1)) }
            // जवाब सिर्फ़ असली नंबर को (कंपनी के हेडर AX-HDFCBK को जवाब नहीं जा सकता)
            if (addr.none { it.isLetter() }) {
                val ri = RemoteInput.Builder(KEY_REPLY).setLabel("जवाब लिखें").build()
                b.addAction(NotificationCompat.Action.Builder(R.drawable.dkp_send, "जवाब दें", act(DkPhoneActionReceiver.SMS_REPLY, 2, mutable = true))
                    .addRemoteInput(ri).setAllowGeneratedReplies(true).build())
            }
            b.addAction(R.drawable.dkp_check, "पढ़ लिया", act(DkPhoneActionReceiver.SMS_READ, 3))
            runCatching { NotificationManagerCompat.from(c).notify(nid, b.build()) }
        }
    }
}
