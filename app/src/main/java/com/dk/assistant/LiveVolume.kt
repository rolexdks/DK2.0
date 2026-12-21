package com.dk.assistant

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * 21 दिसंबर 2026 (मालिक: "DK चालू रहे तो स्पीकर का वॉल्यूम एकदम कम हो जाता है; लाइव बंद होते ही वॉल्यूम जितना पहले था
 * उतना वापस. लाइव में यूज़र ने खुद कम किया = लाइव रहने तक कम, टूटते ही पहले जितना. कॉल का वॉल्यूम कभी कम नहीं"):
 * Live शुरू = मीडिया + कॉल की आवाज़ याद; जुड़ते समय फ़ोन ने (कॉल-mode / माइक के echo-cancel रास्ते से) घटा दी = वापस;
 * Live बंद = मीडिया ठीक पहले जितना, कॉल की आवाज़ पहले से कम हो तो पहले जितनी (कभी कम नहीं करते).
 */
object LiveVolumeRule {
    /** Live बंद: मीडिया पहले जितना (बदला हो तो). null = कुछ नहीं करना */
    fun restoreMusic(before: Int, now: Int): Int? = if (before < 0 || now == before) null else before

    /** कॉल की आवाज़: पहले से कम हुई = पहले जितनी; बराबर / ज़्यादा = छेड़ो मत (कभी कम नहीं) */
    fun keepCall(before: Int, now: Int): Int? = if (before < 0 || now >= before) null else before

    /** जुड़ते समय (यूज़र के बिना) मीडिया घटा = वापस; यूज़र ने DK से कहा हो तो नहीं */
    fun undoDrop(before: Int, now: Int, userAsked: Boolean): Int? = if (before < 0 || userAsked || now >= before) null else before

    /** जुड़ने के बाद इतनी देर में जाँच (फ़ोन का कॉल-रास्ता इतने में लग जाता है) */
    val SETTLE_MS = longArrayOf(1_500L, 4_000L)
}

object LiveVolume {
    @Volatile private var music = -1
    @Volatile private var call = -1
    private val h by lazy { Handler(Looper.getMainLooper()) }

    private fun am(c: Context): AudioManager? = try { c.applicationContext.getSystemService(AudioManager::class.java) } catch (e: Exception) { Quiet.note(e); null }
    private fun vol(a: AudioManager, s: Int) = try { a.getStreamVolume(s) } catch (e: Exception) { Quiet.note(e); -1 }
    private fun phoneCall(a: AudioManager) = try { a.mode == AudioManager.MODE_IN_CALL || a.mode == AudioManager.MODE_RINGTONE } catch (e: Exception) { Quiet.note(e); false }
    private fun set(a: AudioManager, s: Int, v: Int, why: String) = try {
        a.setStreamVolume(s, v, 0); DKLog.d("आवाज़: $why ($v)")
    } catch (e: Exception) { Quiet.note(e) }

    /** Live शुरू (हर दोबारा जुड़ने पर भी बुलाया जाता है - सिर्फ़ पहली बार याद) */
    @Synchronized fun start(c: Context) {
        if (music >= 0) return
        val a = am(c) ?: return
        music = vol(a, AudioManager.STREAM_MUSIC); call = vol(a, AudioManager.STREAM_VOICE_CALL)
        val app = c.applicationContext
        for (ms in LiveVolumeRule.SETTLE_MS) h.postDelayed({ settle(app) }, ms)
    }

    /** जुड़ते ही फ़ोन ने आवाज़ घटाई = वापस (यूज़र का बदलना बाद में - वह Live रहने तक वैसा ही) */
    @Synchronized private fun settle(c: Context) {
        if (music < 0) return
        val a = am(c) ?: return
        if (phoneCall(a)) return
        LiveVolumeRule.undoDrop(music, vol(a, AudioManager.STREAM_MUSIC), VolumeKeep.userAsked())?.let { set(a, AudioManager.STREAM_MUSIC, it, "Live जुड़ते ही मीडिया कम हुआ था - पहले जितना") }
        LiveVolumeRule.keepCall(call, vol(a, AudioManager.STREAM_VOICE_CALL))?.let { set(a, AudioManager.STREAM_VOICE_CALL, it, "कॉल की आवाज़ कम हुई थी - पहले जितनी") }
    }

    /** Live बंद: मीडिया ठीक पहले जितना, कॉल की आवाज़ कभी कम नहीं */
    @Synchronized fun end(c: Context) {
        val m = music; val k = call
        music = -1; call = -1
        if (m < 0) return
        val a = am(c) ?: return
        if (phoneCall(a)) return            // असली कॉल चल रही = फ़ोन का अपना रास्ता, छेड़ो मत
        LiveVolumeRule.restoreMusic(m, vol(a, AudioManager.STREAM_MUSIC))?.let { set(a, AudioManager.STREAM_MUSIC, it, "Live बंद - मीडिया पहले जितना") }
        LiveVolumeRule.keepCall(k, vol(a, AudioManager.STREAM_VOICE_CALL))?.let { set(a, AudioManager.STREAM_VOICE_CALL, it, "Live बंद - कॉल की आवाज़ पहले जितनी") }
    }
}

/**
 * 21 दिसंबर 2026 (मालिक): DK लाइव सिर्फ़ टैप (माइक) या वेक वर्ड से चालू - ऐप खोलने / अभिवादन से अपने-आप नहीं,
 * चाहे वेक वर्ड चालू हो या नहीं. चालू Live टूटा पड़ा हो तो ऐप खुलने पर फिर जुड़ना ठीक (वह यूज़र ने ही चालू किया था).
 */
object LiveOpenRule {
    fun noAutoStart(liveOn: Boolean): Boolean = !liveOn
}
