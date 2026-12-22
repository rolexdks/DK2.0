package com.dk.assistant.power

import android.content.Context
import android.os.PowerManager

/**
 * 22 दिसंबर 2026 (मालिक: "DK बहुत बैटरी खा रहा - जो लगातार चालू रहता है, ज़रूरत पर ही चले, बाकी समय अपने-आप बंद").
 *
 * जड़: Accessibility सेवा के अंदर तीन "हर सेकंड" वाले टाइमर स्क्रीन बंद होने पर भी चलते रहते थे
 * (वेक वर्ड का माइक CPU को जगाए रखता है, तो ये भी कभी सोते नहीं):
 *  - रील गिनती [com.dk.assistant.ReelWatch]: हर 1.5 सेकंड पूरी स्क्रीन का पेड़ माँगना, चाहे कोई भी ऐप सामने हो;
 *  - DK Island [com.dk.assistant.DKIsland]: हर 1-1.5 सेकंड पूरा हिसाब (notification / गाना / कॉल);
 *  - काम वाली पट्टी [com.dk.assistant.WorkAwake]: हर 0.9 सेकंड सामने वाला ऐप पूछना.
 * अब: स्क्रीन बंद = ये [SCREEN_OFF_MS] में एक बार (स्क्रीन चालू होते ही तुरंत फिर से); रील गिनती बिना रील वाले ऐप में धीमी
 * और रील वाला ऐप खुलते ही तुरंत ([com.dk.assistant.ReelWatch.poke]).
 */
object PowerTick {
    const val SCREEN_OFF_MS = 15_000L
    /** सामने इंस्टाग्राम / YouTube / फेसबुक नहीं - इतनी देर में एक बार (ऐप खुलते ही वैसे भी तुरंत) */
    const val REEL_IDLE_MS = 4_000L

    /** pure: अगला टिक कब - स्क्रीन बंद = कम से कम [SCREEN_OFF_MS] */
    fun next(screenOn: Boolean, wanted: Long): Long = if (screenOn) wanted else maxOf(wanted, SCREEN_OFF_MS)

    fun screenOn(c: Context): Boolean = try { c.getSystemService(PowerManager::class.java)?.isInteractive != false } catch (_: Exception) { true }
}
