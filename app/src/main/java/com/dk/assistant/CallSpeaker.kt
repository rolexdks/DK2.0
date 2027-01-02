package com.dk.assistant

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * नवंबर 2026 (Live जाँच #1, जड़): speaker पर DK की आवाज़ USAGE_MEDIA पर + फ़ोन normal mode में = ज़्यादातर फ़ोनों का
 * hardware echo-cancel (AEC) DK की अपनी आवाज़ को माइक से नहीं हटाता. इसीलिए DK बोलते समय Gemini को खामोशी जाती थी
 * और बीच में टोकना caption के शब्दों पर टिका था (देर से रुकना / TV-पंखे पर गलत रुकना).
 *
 * "कॉल-mode स्पीकर" (सेटिंग, डिफ़ॉल्ट बंद): Live के समय फ़ोन MODE_IN_COMMUNICATION + बात का डिवाइस = फ़ोन का speaker,
 * DK की आवाज़ USAGE_VOICE_COMMUNICATION पर ([CallVoice.usage]) = AEC को DK की आवाज़ का reference मिलता है.
 * Bluetooth headset / असली फ़ोन कॉल = [BtAudio] / फ़ोन का अपना रास्ता, यह हाथ नहीं लगाता.
 */
object CallSpeakerRule {
    /**
     * 2 जनवरी 2027 (मालिक: "Bluetooth पर बीच में बोलूँ तो DK तुरंत रुकता है, फ़ोन के speaker पर नहीं रुकता"). जड़: Bluetooth पर
     * [BtAudio] कॉल वाला रास्ता लगाता है (फ़ोन का echo-cancel DK की अपनी आवाज़ माइक से हटाता है), speaker पर यह सेटिंग डिफ़ॉल्ट
     * बंद थी (और स्क्रीन से छुपी भी) = DK की गूँज आपकी आवाज़ जितनी तेज़ -> "यूज़र है?" की सीमा कभी पार नहीं होती. अब डिफ़ॉल्ट चालू.
     */
    const val DEFAULT_ON = true

    /** कॉल-mode स्पीकर लगाएँ? */
    fun want(prefOn: Boolean, bt: Boolean, phoneCall: Boolean): Boolean = prefOn && !bt && !phoneCall

    /**
     * 2 जनवरी 2027 (मालिक: "Live जुड़ता है तो कॉल मोड में जाता है, पर Live कटने पर कॉल मोड नहीं हटता - फ़ोन की असली आवाज़ ठीक से
     * नहीं आती"). जड़: [CallSpeaker.release] सिर्फ़ अपने `active` झंडे पर चलता था - झंडा पहले ही false (Bluetooth / कॉल / देर से आया
     * Bluetooth वाला apply) और फ़ोन MODE_IN_COMMUNICATION में अटका रह जाता था; connection टूटकर दोबारा जुड़ने की कोशिश (रुक-रुककर)
     * में भी कॉल मोड लगा रहता था. यह = Live बंद / टूटा होने पर फ़ोन कॉल मोड में अटका है? [touched] = कॉल मोड DK ने लगाया था
     * (WhatsApp जैसी दूसरी ऐप की कॉल का कॉल मोड कभी नहीं छेड़ना), कोई असली कॉल / Bluetooth वाला इस्तेमाल नहीं
     */
    fun stuck(mode: Int, touched: Boolean, active: Boolean, phoneCall: Boolean, btBusy: Boolean): Boolean =
        mode == AudioManager.MODE_IN_COMMUNICATION && touched && !active && !phoneCall && !btBusy

    /** connection टूटा और इतनी देर में नहीं जुड़ा = कॉल मोड हटाओ (जुड़ते ही फिर लगेगा); छोटी झपक में नहीं (आवाज़ न उछले) */
    const val DROP_RELEASE_MS = 2_500L
    /** Live बंद होने के बाद देर से आने वाले बदलाव के लिए एक और जाँच */
    const val AFTER_END_CHECK_MS = 1_500L

    /**
     * DK बोलते समय भी माइक की असली आवाज़ (full-duplex) ठीक है? सिर्फ़ जब कॉल-mode सच में लगा और फ़ोन का AEC चालू -
     * वरना DK की अपनी आवाज़ Gemini तक जाकर उसे खुद रोक देती (v3.9 वाली दिक्कत).
     */
    fun duplexOk(active: Boolean, aecOn: Boolean, disabledThisSession: Boolean): Boolean = active && aecOn && !disabledThisSession
}

object CallSpeaker {
    @Volatile var active = false
        private set
    private var prevMode = AudioManager.MODE_NORMAL
    private var prevSpeaker = false
    /** 2 जनवरी 2027: कॉल मोड DK ने लगाया और अभी normal पर नहीं लौटाया ([ensureNormal] सिर्फ़ तब छेड़े) */
    @Volatile private var touched = false

    private fun log(m: String) = DKLog.d("कॉल-mode स्पीकर: $m")

    fun prefOn(c: Context): Boolean = Prefs.bool(c, LiveSmooth.PREF_CALL_SPEAKER, CallSpeakerRule.DEFAULT_ON)

    private fun phoneCall(m: AudioManager) = try { m.mode == AudioManager.MODE_IN_CALL || m.mode == AudioManager.MODE_RINGTONE } catch (_: Exception) { false }

    /** Live शुरू / Bluetooth बदला / कॉल खत्म - जो सही हो वही लगाओ. लौटाता: अभी कॉल-mode स्पीकर चालू? */
    @Synchronized @Suppress("DEPRECATION")
    fun apply(c: Context, bt: Boolean): Boolean {
        val m = c.applicationContext.getSystemService(AudioManager::class.java) ?: return false
        return VolumeKeep.keepMedia(m) { applyOn(m, c, bt) }   // नवंबर 2026: mode बदलने से मीडिया वॉल्यूम न बदले
    }

    @Suppress("DEPRECATION")
    private fun applyOn(m: AudioManager, c: Context, bt: Boolean): Boolean {
        val want = CallSpeakerRule.want(prefOn(c), bt, phoneCall(m))
        if (want == active) return active
        // Bluetooth ने रास्ता ले लिया ([BtAudio] खुद कॉल वाला तरीका लगाता है) - उसका लगाया mode/डिवाइस मत छेड़ो
        if (!want && bt) { active = false; log("Bluetooth headset पर - कॉल-mode स्पीकर रुका"); return false }
        if (!want) { release(c); return false }
        try {
            prevMode = m.mode; prevSpeaker = m.isSpeakerphoneOn
            m.mode = AudioManager.MODE_IN_COMMUNICATION
            touched = true
            val ok = if (Build.VERSION.SDK_INT >= 31) {
                m.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    ?.let { m.setCommunicationDevice(it) } == true
            } else { m.isSpeakerphoneOn = true; true }
            if (!ok) { m.mode = prevMode; touched = false; log("फ़ोन ने speaker को बात का डिवाइस नहीं बनाने दिया - पहले जैसा (media)"); return false }
            active = true
            VolumeKeep.raiseCallVoice(m)
            log("चालू - echo-cancel पक्का (फ़ोन का माइक + speaker कॉल वाले तरीके पर)")
        } catch (e: Exception) {
            log("नहीं लगा: ${e.message}"); try { m.mode = prevMode } catch (e: Exception) { Quiet.note(e) }
            active = false
        }
        return active
    }

    /** असली फ़ोन कॉल आया: फ़ोन अपना रास्ता लगाता है - हम कुछ न छेड़ें, कॉल के बाद [apply] फिर से */
    @Synchronized fun pause(c: Context? = null) {
        if (!active) return
        active = false
        // नवंबर 2026 (मालिक: "रिंगटोन कम नहीं होनी चाहिए"): घंटी बजते समय हमारा कॉल-mode (MODE_IN_COMMUNICATION) लगा रहे
        // तो कई फ़ोन रिंगटोन धीमी (कॉल-वेटिंग जैसी) बजाते हैं -> घंटी पर हमारा mode हटाओ; कॉल के बाद [apply] फिर लगाता है.
        val m = c?.applicationContext?.getSystemService(AudioManager::class.java)
        if (m != null && !phoneCall(m)) VolumeKeep.keepMedia(m) {
            try {
                if (Build.VERSION.SDK_INT >= 31) m.clearCommunicationDevice() else m.isSpeakerphoneOn = prevSpeaker
                if (m.mode == AudioManager.MODE_IN_COMMUNICATION) m.mode = if (prevMode == AudioManager.MODE_IN_COMMUNICATION) AudioManager.MODE_NORMAL else prevMode
                touched = false
            } catch (e: Exception) { Quiet.note(e) }
        }
        log("फ़ोन कॉल - रुका (कॉल के बाद फिर)")
    }

    @Synchronized @Suppress("DEPRECATION")
    fun release(c: Context) {
        if (!active) return
        active = false
        val m = c.applicationContext.getSystemService(AudioManager::class.java) ?: return
        if (phoneCall(m)) return
        VolumeKeep.keepMedia(m) {
            try {
                if (Build.VERSION.SDK_INT >= 31) m.clearCommunicationDevice() else m.isSpeakerphoneOn = prevSpeaker
                if (m.mode == AudioManager.MODE_IN_COMMUNICATION) m.mode = if (prevMode == AudioManager.MODE_IN_COMMUNICATION) AudioManager.MODE_NORMAL else prevMode
                touched = false
            } catch (e: Exception) { Quiet.note(e) }
        }
        log("बंद - आवाज़ वापस normal (media)")
    }

    /** Live बंद / टूटा: झंडा कुछ भी कहे, फ़ोन कॉल मोड में अटका हो (और कोई असली कॉल / Bluetooth नहीं) = तुरंत normal ([CallSpeakerRule.stuck]) */
    @Synchronized @Suppress("DEPRECATION")
    fun ensureNormal(c: Context) {
        val m = c.applicationContext.getSystemService(AudioManager::class.java) ?: return
        val mode = try { m.mode } catch (_: Exception) { return }
        if (!CallSpeakerRule.stuck(mode, touched, active, phoneCall(m), BtAudio.busy())) return
        VolumeKeep.keepMedia(m) {
            try {
                if (Build.VERSION.SDK_INT >= 31) m.clearCommunicationDevice() else m.isSpeakerphoneOn = false
                m.mode = AudioManager.MODE_NORMAL
                touched = false
            } catch (e: Exception) { Quiet.note(e) }
        }
        log("कॉल मोड अटका था - हटाया, फ़ोन की आवाज़ normal (media)")
    }
}
