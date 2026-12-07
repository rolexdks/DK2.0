package com.dk.assistant.agent.core

import org.json.JSONObject

/**
 * 30 नवंबर 2026 (मालिक: "कोई भी काम ऐप के अंदर करे तो स्क्रीन देखता रहे - देखकर कौन-सा बटन कहाँ दबाना है, दबा सके"):
 * screenshot देखकर बटन की जगह. यहाँ सिर्फ़ सवाल + जवाब पढ़ना (pure - JVM test); screenshot/नेटवर्क [com.dk.assistant.agent.android.ScreenSeek].
 * जगह 0..1000 के पैमाने पर (Gemini का अपना तरीका) -> असली स्क्रीन pixels.
 */
object SeeTap {
    fun prompt(what: String, screenText: String): String = buildString {
        append("You are looking at a screenshot of an Android phone screen (attached). Find exactly ONE element: ").append(what.take(300)).append(".\n")
        append("On-screen text from the accessibility tree (may help):\n").append(screenText.take(2500).ifBlank { "(none)" }).append("\n\n")
        append("Reply with ONLY one JSON object, nothing else. If it is clearly visible: {\"found\":true,\"x\":<0-1000>,\"y\":<0-1000>} = the CENTER of that element, ")
        append("x from the left edge and y from the top edge, both on a 0-1000 scale of the screenshot. If it is not visible or you are not sure: {\"found\":false}. Never guess.")
    }

    /** जवाब -> स्क्रीन pixels (null = नहीं मिला / गड़बड़ जवाब) */
    fun parse(reply: String?, screenW: Int, screenH: Int): Pair<Int, Int>? {
        if (reply.isNullOrBlank() || screenW <= 0 || screenH <= 0) return null
        val a = reply.indexOf('{'); val b = reply.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        val o = try { JSONObject(reply.substring(a, b + 1)) } catch (_: Exception) { return null }
        if (!o.optBoolean("found", false)) return null
        var x = o.optDouble("x", Double.NaN); var y = o.optDouble("y", Double.NaN)
        if (x.isNaN() || y.isNaN()) {
            val p = o.optJSONArray("point") ?: return null     // Gemini का [y, x]
            if (p.length() < 2) return null
            y = p.optDouble(0, Double.NaN); x = p.optDouble(1, Double.NaN)
        }
        if (x.isNaN() || y.isNaN() || x < 0 || y < 0 || x > 1000 || y > 1000) return null
        return (x / 1000.0 * screenW).toInt().coerceIn(1, screenW - 1) to (y / 1000.0 * screenH).toInt().coerceIn(1, screenH - 1)
    }

    /**
     * AgentRunner: इस कदम पर screenshot भी भेजें? (स्क्रीन देखना चालू हो तब) - किसी दूसरे ऐप के अंदर काम चल रहा = हर कदम पर,
     * ताकि AI बटन/आइकन देखकर सही जगह दबाए. DK की अपनी स्क्रीन / खाली = पहले जैसा (सिर्फ़ माँगने पर या कम चीज़ें दिखें तब).
     */
    fun shotNow(asked: Boolean, elements: Int, pkg: String, ownPkg: String): Boolean =
        asked || elements < 4 || (pkg.isNotBlank() && pkg != ownPkg && pkg != "unknown")

    /**
     * 7 दिसंबर 2026 (मालिक: स्पीड, चरण 3a): हल्का तरीका - screenshot तभी जब AI ने need_screen माँगा या स्क्रीन पर 4 से कम चीज़ें
     * (सिर्फ़ "दूसरे ऐप में हूँ" से नहीं). [lean] = false पर ऊपर वाला पुराना नियम.
     */
    fun shotNow(asked: Boolean, elements: Int, pkg: String, ownPkg: String, lean: Boolean): Boolean =
        if (lean) asked || elements < 4 else shotNow(asked, elements, pkg, ownPkg)
}
