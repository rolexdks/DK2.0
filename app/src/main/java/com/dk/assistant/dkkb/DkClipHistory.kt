package com.dk.assistant.dkkb

import android.content.Context
import com.dk.assistant.typewriter.TwClip
import com.dk.assistant.typewriter.TwClipStore
import java.util.concurrent.Executors

/**
 * 22 दिसंबर 2026 (मालिक: "जो भी कॉपी करके रखा है, सब एक बटन पर दिखे; पिन करो तो 7 दिन, नहीं तो 24 घंटे में हटे"):
 * DK कीबोर्ड 2 का क्लिपबोर्ड इतिहास - [DkClipboard] की हर नई कॉपी (टेक्स्ट / इमेज / स्क्रीनशॉट) यहाँ भी.
 * सिर्फ़ इसी फ़ोन की निजी फ़ाइल ([TwClipStore], filesDir) में - कहीं भेजा नहीं जाता. पासवर्ड जैसा / "sensitive" = रखा ही नहीं ([TwClip.add]).
 * फ़ाइल पढ़ना / लिखना अलग thread पर - टाइपिंग नहीं रुकती; पैनल खुले तभी सूची बनती है (बैटरी पर कुछ नहीं).
 */
class DkClipHistory(private val context: Context, private val now: () -> Long = System::currentTimeMillis) {
    val clip = TwClip(TwClip.HISTORY_MAX, TwClip.HISTORY_TTL_MS, TwClip.PIN_TTL_MS, now).apply {
        onDropped = { gone -> gone.image?.let { p -> if (p != keepImage) io.execute { TwClipStore.delete(p) } } }
    }
    private val io by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "dk-kb2-cliphist").apply { isDaemon = true } } }
    private var loaded = false
    /** अभी चिप में दिख रही इमेज - उसकी फ़ाइल न मिटे */
    var keepImage: String? = null

    private fun ensure() {
        if (loaded) return
        loaded = true
        TwClipStore.load(context, clip)
    }

    fun items(): List<TwClip.Item> { ensure(); return clip.items() }

    fun addText(t: String) { ensure(); if (clip.add(t, false) != null) save() }

    fun addImage(path: String, shot: Boolean) { ensure(); clip.addImage(path, shot); save() }

    fun pin(id: Long, on: Boolean) { ensure(); clip.pin(id, on); save() }

    fun remove(id: Long) { ensure(); clip.removeItem(id); save() }

    /** सब हटाओ - पिन वाले रहते हैं */
    fun clear() { ensure(); clip.clear(); save() }

    private fun save() {
        val json = clip.export()
        io.execute { TwClipStore.write(context, json) }
    }
}
