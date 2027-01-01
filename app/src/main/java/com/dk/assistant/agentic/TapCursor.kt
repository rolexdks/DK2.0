package com.dk.assistant.agentic

import android.os.Handler
import android.os.Looper
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.Prefs
import com.dk.assistant.agent.hybrid.AgentCursor
import com.dk.assistant.element
import org.json.JSONObject

/**
 * 31 दिसंबर 2026 (मालिक: "DK के अंदर एक माउस का कर्सर ऐड करो - सेटिंग से बाय डिफ़ॉल्ट ऑफ़, साइज़ कम-ज़्यादा; DK जहाँ टैप करे,
 * वहीं जाकर टैप करे"): DK एजेंटिक मोड वाले कार्ड में स्विच ([AgenticCore.CURSOR_KEY]) + साइज़ ([AgenticCore.CURSOR_SIZE_KEY]).
 * चालू = DK की हर टैप / क्लिक / लिखने से पहले cursor उसी जगह तक सरकता है, फिर असली टैप. छूने लायक नहीं (FLAG_NOT_TOUCHABLE).
 * कुछ देर ([AgenticCore.CURSOR_HIDE_MS]) कोई कदम नहीं = छिप जाता है.
 */
object TapCursor {
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var cur: AgentCursor? = null
    @Volatile private var curSize = 0
    private val hider = Runnable { cur?.hide(); cur = null }

    fun on(s: DKAccessibilityService) = Prefs.bool(s, AgenticCore.CURSOR_KEY, false)

    /** 1 जनवरी 2027 (मालिक: "जहाँ टैप कर रहा है, तुरंत वहाँ दिखना चाहिए"): cursor का सफ़र छोटा (पहले 350ms) */
    const val FAST_MS = 160L

    /** असली टैप से पहले: cursor वहाँ तक ले जाओ (बंद हो / जगह न मिले = कुछ नहीं) */
    suspend fun before(s: DKAccessibilityService, a: JSONObject) {
        if (!on(s)) return
        val p = target(s, a) ?: return
        val size = AgenticCore.cursorSize(Prefs.int(s, AgenticCore.CURSOR_SIZE_KEY, AgenticCore.CURSOR_SIZE_DEF))
        main.removeCallbacks(hider)
        if (com.dk.assistant.caption.CaptionBus.onFinish == null) com.dk.assistant.caption.CaptionBus.onFinish = { ok -> done(if (ok) "हो गया" else "") }
        val c = cur?.takeIf { curSize == size } ?: run { cur?.hide(); AgentCursor(s, size).also { cur = it; curSize = size } }
        try { c.show(); c.label(labelFor(s, a)); c.moveTo(p.first, p.second, FAST_MS); c.pulse() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        main.postDelayed(hider, AgenticCore.CURSOR_HIDE_MS)
    }

    /**
     * 1 जनवरी 2027 (मालिक, "भविष्य" वाला वीडियो): जो कदम बोला / ऊपर लिखा, वही पूरा वाक्य cursor के बुलबुले में भी
     * ("Blinkit खोल रहा हूँ", "'biryani' लिख रहा हूँ"). cursor दिख रहा हो तभी; वह थोड़ा और देर रुकता है.
     */
    fun say(line: String) {
        val c = cur ?: return
        main.removeCallbacks(hider)
        c.label(line)
        main.postDelayed(hider, AgenticCore.CURSOR_HIDE_MS)
    }

    /** काम पूरा / रुका - "हो गया" थोड़ी देर दिखाकर cursor हटाओ */
    fun done(line: String = "") {
        val c = cur ?: return
        main.removeCallbacks(hider)
        if (line.isNotBlank()) c.label(line)
        main.postDelayed(hider, if (line.isNotBlank()) 2_500L else 600L)
    }

    /**
     * 1 जनवरी 2027 (मालिक, चरण 5): कैप्चा का खाना हाइलाइट - cursor वहाँ, अंगूठी + "कैप्चा भरिए" (cursor की सेटिंग बंद हो तब भी,
     * यह सिर्फ़ दिखाना है, टैप नहीं). [hold] बाद अपने-आप हटे.
     */
    suspend fun point(s: DKAccessibilityService, x: Int, y: Int, line: String, hold: Long = 60_000L) {
        try {
            val size = AgenticCore.cursorSize(Prefs.int(s, AgenticCore.CURSOR_SIZE_KEY, AgenticCore.CURSOR_SIZE_DEF))
            main.removeCallbacks(hider)
            val c = cur?.takeIf { curSize == size } ?: run { cur?.hide(); AgentCursor(s, size).also { cur = it; curSize = size } }
            c.show(); c.label(line); c.moveTo(x, y, FAST_MS); c.pulse()
            main.postDelayed(hider, hold)
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /** 1 जनवरी 2027: DK ने खुद (AI के कदम के बाहर) टैप किया - अंगूठी दिखाओ */
    fun clicked() { cur?.pulse() }

    /** Skydive जैसी पट्टी: अभी का काम ("\"Add to cart\" पर टैप", "लिख रहा हूँ", "स्क्रॉल") */
    private fun labelFor(s: DKAccessibilityService, a: JSONObject): String {
        val name = a.optInt("id", -1).takeIf { it >= 0 }?.let { id ->
            s.element(id)?.node?.let { n -> (n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: n.contentDescription?.toString()?.trim()).orEmpty() }
        }.orEmpty().replace(Regex("\\s+"), " ").take(18)
        return pillText(a.optString("type"), name)
    }

    /** pure: कदम + चीज़ का नाम -> पट्टी का छोटा लेबल */
    fun pillText(type: String, name: String): String = when (type) {
        "click", "tap" -> if (name.isNotBlank()) "\"$name\" पर टैप" else "टैप"
        "long_click" -> if (name.isNotBlank()) "\"$name\" दबाकर रखा" else "दबाकर रखा"
        "type" -> "लिख रहे"   // लिखा गया शब्द नहीं (पासवर्ड हो सकता है)
        "swipe" -> "स्क्रॉल"
        else -> ""
    }

    /** वेबसाइट वाला टैप असल में इस जगह (चीज़ का दिखता हिस्सा) - cursor भी ठीक वहीं */
    suspend fun at(s: DKAccessibilityService, x: Int, y: Int) {
        val c = cur ?: return
        if (!on(s)) return
        main.removeCallbacks(hider)
        try { c.show(); c.moveTo(x, y, FAST_MS); c.pulse() } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        main.postDelayed(hider, AgenticCore.CURSOR_HIDE_MS)
    }

    private fun target(s: DKAccessibilityService, a: JSONObject): Pair<Int, Int>? = when (a.optString("type")) {
        "tap" -> if (a.has("x") && a.has("y")) a.optDouble("x").toInt() to a.optDouble("y").toInt() else null
        "click", "long_click", "type" -> a.optInt("id", -1).takeIf { it >= 0 }?.let { id ->
            s.element(id)?.bounds?.takeIf { !it.isEmpty }?.let { it.centerX() to it.centerY() }
        }
        "swipe" -> if (a.has("x1") && a.has("y1")) a.optDouble("x1").toInt() to a.optDouble("y1").toInt() else null
        else -> null
    }
}
