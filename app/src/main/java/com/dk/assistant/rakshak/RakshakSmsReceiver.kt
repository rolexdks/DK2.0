package com.dk.assistant.rakshak

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * 18 दिसंबर 2026: [Rakshak] - नया SMS आया. एक नंबर के कई हिस्से जोड़कर एक मैसेज. "HELP DK <पिन>" / "STOP DK <पिन>" हो तभी कुछ होता है
 * (बाकी SMS को DK न पढ़कर रखता है, न कहीं भेजता है).
 */
class RakshakSmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent?) {
        if (i?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!Rakshak.on(c)) return
        // DK प्रोटेक्टर: SMS आते ही सेवा जागे (ऐप बंद / Android ने रोका हो तब भी)
        if (!RakshakService.running) RakshakService.start(c.applicationContext)
        val parts = try { Telephony.Sms.Intents.getMessagesFromIntent(i) } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null } ?: return
        val byFrom = LinkedHashMap<String, StringBuilder>()
        parts.forEach { m -> val f = m?.originatingAddress ?: return@forEach; byFrom.getOrPut(f) { StringBuilder() }.append(m.messageBody.orEmpty()) }
        byFrom.forEach { (from, body) -> Rakshak.onSms(c, from, body.toString()) }
    }
}
