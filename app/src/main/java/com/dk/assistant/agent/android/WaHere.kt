package com.dk.assistant.agent.android

import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.agent.core.ScreenObservation
import com.dk.assistant.agent.core.UiElement
import com.dk.assistant.agent.social.Platform
import com.dk.assistant.agent.social.WaScreen
import kotlinx.coroutines.delay

/**
 * 31 दिसंबर 2026 (मालिक: "किसी की चैट खुली है तो वो फिर से पीछे जाती है, सर्च करके भेजती है - चैट खुली है तो वहीं टाइप करके
 * उसी जगह तुरंत भेजो; डिलीट भी वहीं रहकर"): WhatsApp में वही चैट (या नाम नहीं बोला और कोई चैट खुली) सामने = उसी के लिखने के
 * खाने में लिखो, भेजें दबाओ, और चैट में अपना मैसेज दिखे तभी "भेज दिया". पुराना रास्ता (wa.me से फिर खोलना) तभी जब चैट नहीं खुली.
 */
object WaHereRule {
    /** यही चैट इस्तेमाल करें? [pkg] सामने वाला ऐप, [title] खुली चैट का नाम, [contact] मालिक ने जिसे कहा (खाली = जो खुली है) */
    fun useOpen(pkg: String, isChat: Boolean, title: String, contact: String): Boolean {
        if (!pkg.startsWith(Platform.WHATSAPP.pkg) || !isChat) return false
        if (contact.isBlank()) return title.isNotBlank()
        return WaScreen.nameMatches(contact, title)
    }

    /** भेजने के बाद: लिखने का खाना ख़ाली हुआ और मैसेज चैट में दिखा = सच में गया */
    fun sentSeen(screenTexts: List<String>, entryText: String, msg: String): Boolean {
        val m = msg.trim().take(60)
        if (m.isEmpty()) return false
        val entryEmpty = !entryText.trim().contains(m)
        return entryEmpty && screenTexts.any { it.contains(m) }
    }
}

object WaHere {
    private fun idEnds(e: UiElement, id: String) = e.viewId.endsWith(":id/$id")

    /** सामने खुली चैट (वही जिसे कहा) = इसका नाम, नहीं तो null */
    suspend fun openChat(svc: DKAccessibilityService, contact: String): String? {
        val o = AccessibilityScreenDriver(svc).capture() ?: return null
        val title = WaScreen.chatTitle(o)
        return if (WaHereRule.useOpen(o.pkg, WaScreen.isChat(o), title, contact)) title else null
    }

    /** खुली चैट में ही लिखकर भेजो. null = यहाँ नहीं हो सका (पुराना रास्ता चले); वरना Gemini के लिए JSON */
    suspend fun send(svc: DKAccessibilityService, contact: String, msg: String): String? {
        if (msg.isBlank()) return null
        val d = AccessibilityScreenDriver(svc)
        val o: ScreenObservation = d.capture() ?: return null
        val title = WaScreen.chatTitle(o)
        if (!WaHereRule.useOpen(o.pkg, WaScreen.isChat(o), title, contact)) return null
        val entry = o.elements.firstOrNull { idEnds(it, "entry") && it.editable } ?: return null
        com.dk.assistant.caption.CaptionBus.dk("$title की खुली चैट में लिख रहा हूँ")
        if (d.setText(o, entry, msg) != com.dk.assistant.agent.core.DriverResult.OK) return null
        delay(350)
        val o2 = d.capture() ?: return null
        val send = o2.elements.firstOrNull { idEnds(it, "send") } ?: return null
        com.dk.assistant.caption.CaptionBus.dk("भेज रहा हूँ")
        if (d.click(o2, send) != com.dk.assistant.agent.core.DriverResult.OK) return null
        var ok = false
        for (i in 0 until 8) {
            delay(350)
            val c = d.capture() ?: continue
            val et = c.elements.firstOrNull { idEnds(it, "entry") }?.text.orEmpty()
            if (WaHereRule.sentSeen(c.elements.filterNot { idEnds(it, "entry") }.map { it.text }, et, msg)) { ok = true; break }
        }
        DKLog.d("WhatsApp: खुली चैट में ही भेजा (${if (ok) "चैट में दिखा" else "पक्का नहीं"})")
        val j = org.json.JSONObject()
        return if (ok) j.put("status", "completed").put("message", "SENT in the chat that was already open ($title) - the message is visible in the chat. Tell the user briefly that it was sent.").toString()
        else j.put("status", "submitted_unverified").put("message", "Typed in the open chat of $title and pressed send, but the message was not seen in the chat - tell the user honestly it is not confirmed.").toString()
    }
}
