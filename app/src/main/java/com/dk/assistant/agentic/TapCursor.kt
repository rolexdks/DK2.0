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
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cur: AgentCursor? = null
    @Volatile private var curSize = 0
    private val hider = Runnable { cur?.hide(); cur = null }

    fun on(s: DKAccessibilityService) = Prefs.bool(s, AgenticCore.CURSOR_KEY, false)

    /** असली टैप से पहले: cursor वहाँ तक ले जाओ (बंद हो / जगह न मिले = कुछ नहीं) */
    suspend fun before(s: DKAccessibilityService, a: JSONObject) {
        if (!on(s)) return
        val p = target(s, a) ?: return
        val size = AgenticCore.cursorSize(Prefs.int(s, AgenticCore.CURSOR_SIZE_KEY, AgenticCore.CURSOR_SIZE_DEF))
        main.removeCallbacks(hider)
        val c = cur?.takeIf { curSize == size } ?: run { cur?.hide(); AgentCursor(s, size).also { cur = it; curSize = size } }
        try { c.show(); c.moveTo(p.first, p.second) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        main.postDelayed(hider, AgenticCore.CURSOR_HIDE_MS)
    }

    /** वेबसाइट वाला टैप असल में इस जगह (चीज़ का दिखता हिस्सा) - cursor भी ठीक वहीं */
    suspend fun at(s: DKAccessibilityService, x: Int, y: Int) {
        val c = cur ?: return
        if (!on(s)) return
        main.removeCallbacks(hider)
        try { c.show(); c.moveTo(x, y) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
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
