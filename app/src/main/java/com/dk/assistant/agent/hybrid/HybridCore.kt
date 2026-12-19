package com.dk.assistant.agent.hybrid

import org.json.JSONArray
import org.json.JSONObject

/**
 * 19 दिसंबर 2026 (मालिक: MASTER PROMPT, मॉड्यूल 3 + 5): हाइब्रिड एजेंट के pure नियम (JVM test).
 * पहले UI tree (तेज़), बटन न मिले / tree खाली / मॉडल NEED_VISION कहे = screenshot देखकर (0..1000 -> असली pixels).
 * Android वाला हिस्सा [HybridAgent] / [HybridScreen] में.
 */
object HybridCore {
    /** एक काम में ज़्यादा से ज़्यादा कदम (API quota + अंतहीन चक्र से बचाव) */
    const val MAX_STEPS = 10
    /** दो screenshot के बीच कम से कम (Android की throttling) */
    const val SHOT_COOLDOWN_MS = 1200L
    /** हर कदम के बाद ऐप के ठहरने का इंतज़ार (1.5-2 सेकंड) */
    const val SETTLE_MS = 1700L
    /** cursor का एक जगह से दूसरी जगह जाना */
    const val CURSOR_MS = 350L
    const val TREE_MAX = 90

    enum class Act { CLICK, TYPE, SCROLL, BACK, DONE, NEED_VISION, TAKEOVER }

    data class Action(val act: Act, val x: Int = -1, val y: Int = -1, val text: String? = null, val statusHindi: String = "", val down: Boolean = true) {
        val hasPoint: Boolean get() = x >= 0 && y >= 0
    }

    /** स्क्रीन की एक काम की चीज़ (बटन / लिखने का खाना / scroll) - बीच का (x, y) pixels में */
    data class Node(val text: String, val desc: String, val id: String, val cls: String, val clickable: Boolean, val editable: Boolean,
                    val scrollable: Boolean, val x: Int, val y: Int, val password: Boolean = false)

    // ------------------------------------------------------------------ मॉड्यूल 5: हिंदी आवाज़
    const val SAY_START = "ठीक है, मैं काम शुरू कर रहा हूँ।"
    const val SAY_PATIENCE = "स्क्रीन समझने में थोड़ा समय लग रहा है, कृपया थोड़ा इंतज़ार करें, मैं काम पूरा कर रहा हूँ।"
    const val SAY_DONE = "काम पूरा हो गया है।"
    const val SAY_NOT_FOUND = "यह बटन नहीं मिल रहा है, कृपया इसे खुद सेलेक्ट करें।"

    /** 19 दिसंबर 2026 (Self-Correction Guardrail): लगातार इतनी नाकाम / बेअसर कोशिशें = रुककर मालिक को बताओ */
    const val FAIL_MAX = 3

    /** कदम का नतीजा नाकाम? ("ok" / "typed" / "pasted" = हुआ) */
    fun failed(result: String): Boolean = result !in setOf("ok", "typed", "pasted")

    /**
     * लगातार नाकाम / बेअसर कोशिशें गिनता है: कदम नाकाम हुआ, या वही कदम फिर से और स्क्रीन ज़रा भी नहीं बदली
     * (ऐप जवाब नहीं दे रहा). [FAIL_MAX] बार = true (रुको). pure
     */
    class Tries(private val max: Int = FAIL_MAX) {
        private var bad = 0
        private var lastSig = ""
        private var lastScreen = 0
        val count: Int get() = bad

        fun record(action: Action, screenSig: Int, result: String): Boolean {
            val sig = "${action.act}|${action.x / 25}|${action.y / 25}|${action.text.orEmpty()}"
            val same = sig == lastSig && screenSig == lastScreen && action.act != Act.SCROLL
            bad = if (failed(result) || same) bad + 1 else 0
            lastSig = sig
            lastScreen = screenSig
            return bad >= max
        }
    }
    const val SAY_LIMIT = "दस कदम हो गए पर काम पूरा नहीं हुआ, इसलिए मैं रुक गया हूँ। बाकी आप खुद कर लीजिए या दोबारा बोलिए।"
    const val SAY_PAY = "यह भुगतान या UPI PIN वाला कदम है। यह मैं खुद नहीं करूँगा, कृपया आगे का काम आप खुद कर लें।"
    const val SAY_SECURE = "यह स्क्रीन सुरक्षित है, इसलिए मैं इसे देख नहीं सकता। कृपया आगे का काम आप खुद कर लें।"
    const val SAY_OLD_ANDROID = "बटन स्क्रीन के ढाँचे में नहीं मिला, और स्क्रीन देखकर ढूँढना Android 11 से नीचे नहीं चलता। कृपया इसे खुद सेलेक्ट कर लें।"
    const val SAY_SHOT_OFF = "बटन स्क्रीन के ढाँचे में नहीं मिला। स्क्रीन देखकर ढूँढने के लिए सेटिंग्स में \"स्क्रीन देखना\" चालू करें, या इसे खुद सेलेक्ट कर लें।"
    const val SAY_NO_AI = "AI से जवाब नहीं मिल पाया, इसलिए काम रोक दिया।"

    // ------------------------------------------------------------------ UI tree -> छोटा JSON

    /** काम की चीज़ें -> छोटा JSON (पासवर्ड खाने का लिखा कभी नहीं). pure */
    fun treeJson(nodes: List<Node>, max: Int = TREE_MAX): String {
        val arr = JSONArray()
        nodes.asSequence().filter { it.clickable || it.editable || it.scrollable || it.text.isNotBlank() || it.desc.isNotBlank() }
            .take(max).forEachIndexed { i, n ->
                val o = JSONObject().put("i", i).put("x", n.x).put("y", n.y)
                if (n.text.isNotBlank() && !n.password) o.put("t", n.text.take(60))
                if (n.desc.isNotBlank()) o.put("d", n.desc.take(60))
                if (n.id.isNotBlank()) o.put("id", n.id.substringAfter(":id/").take(40))
                val k = buildString { if (n.clickable) append('c'); if (n.editable) append('e'); if (n.scrollable) append('s') }
                if (k.isNotEmpty()) o.put("k", k)
                if (n.password) o.put("pw", true)
                arr.put(o)
            }
        return arr.toString()
    }

    /** tree काम का है? (खाली / सिर्फ़ 1-2 चीज़ = WebView / custom UI -> screenshot) pure */
    fun treeUsable(nodes: List<Node>): Boolean = nodes.count { it.clickable || it.editable || it.text.isNotBlank() || it.desc.isNotBlank() } >= 3

    // ------------------------------------------------------------------ prompts

    const val SYSTEM = "You control an Android phone for the user, one step at a time. Reply with ONLY one JSON object, no markdown."

    private const val ACTION_SPEC = "Return {\"action\": \"CLICK\" | \"TYPE\" | \"SCROLL\" | \"BACK\" | \"DONE\" | \"NEED_VISION\" | \"TAKEOVER\", " +
        "\"x\": int, \"y\": int, \"text\": string or null, \"direction\": \"down\" | \"up\", \"status_hindi\": one short Hindi sentence telling the user what you are doing now}. " +
        "CLICK = tap at x,y. TYPE = put text into the input box at x,y (or the focused box if x,y are -1). SCROLL = swipe the list. " +
        "DONE = the user's goal is visibly complete on the screen (say what was done in status_hindi). " +
        "TAKEOVER = the next step is a payment, UPI PIN, card/CVV, OTP, password, login or a final 'Pay'/'Place order'/'Confirm payment' button - never press those yourself. " +
        "Only ONE action per reply. Never repeat an action that already failed in the history."

    /** मॉडल को: लक्ष्य + UI tree + अब तक के कदम. pure */
    fun treePrompt(goal: String, pkg: String, tree: String, history: List<String>, screenW: Int, screenH: Int): String = buildString {
        append("USER GOAL: ").append(goal.take(400)).append('\n')
        append("CURRENT APP: ").append(pkg.ifBlank { "unknown" }).append("; screen ").append(screenW).append('x').append(screenH).append(" px\n")
        append("PREVIOUS ACTIONS:\n").append(if (history.isEmpty()) "(none)" else history.takeLast(8).joinToString("\n")).append('\n')
        append("SCREEN UI TREE (JSON; x,y = element center in screen pixels; k: c=clickable e=editable s=scrollable; t=text d=description):\n")
        append(tree.take(9000)).append("\n\n")
        append(ACTION_SPEC).append(' ')
        append("Use x,y exactly from the UI tree. If the element you need is NOT in the tree (WebView, custom drawn UI, icon without label), ")
        append("reply {\"action\":\"NEED_VISION\",\"text\":\"<short English description of the element to find>\",\"status_hindi\":\"...\"}.")
    }

    /** screenshot के साथ: अगला कदम, जगह 0..1000 के पैमाने पर. pure */
    fun visionPrompt(goal: String, history: List<String>, lookFor: String?, treeText: String): String = buildString {
        append("You are looking at a screenshot of an Android phone (attached).\n")
        append("USER GOAL: ").append(goal.take(400)).append('\n')
        if (!lookFor.isNullOrBlank()) append("ELEMENT NEEDED NOW: ").append(lookFor.take(200)).append('\n')
        append("PREVIOUS ACTIONS:\n").append(if (history.isEmpty()) "(none)" else history.takeLast(8).joinToString("\n")).append('\n')
        if (treeText.isNotBlank()) append("Some on-screen text (may help): ").append(treeText.take(1500)).append('\n')
        append('\n').append(ACTION_SPEC).append(' ')
        append("IMPORTANT: here x and y are NORMALIZED to 0..1000 of the screenshot (x from the left edge, y from the top edge) and point to the CENTER of the element. ")
        append("Do not reply NEED_VISION. If the element is not visible, reply {\"action\":\"SCROLL\"} or {\"action\":\"TAKEOVER\",\"status_hindi\":\"...\"}.")
    }

    // ------------------------------------------------------------------ जवाब पढ़ना

    /** मॉडल का जवाब -> [Action]; बिगड़ा = null. pure */
    fun parseAction(raw: String?): Action? {
        val s = raw?.trim()?.removePrefix("```json")?.removePrefix("```")?.removeSuffix("```")?.trim().orEmpty()
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        val o = try { JSONObject(s.substring(a, b + 1)) } catch (_: Exception) { return null }
        val act = when (o.optString("action").trim().uppercase()) {
            "CLICK", "TAP" -> Act.CLICK
            "TYPE", "INPUT" -> Act.TYPE
            "SCROLL", "SWIPE" -> Act.SCROLL
            "BACK" -> Act.BACK
            "DONE", "FINISH" -> Act.DONE
            "NEED_VISION", "VISION" -> Act.NEED_VISION
            "TAKEOVER", "ASK_USER", "PAUSE" -> Act.TAKEOVER
            else -> return null
        }
        fun num(k: String): Int = o.optDouble(k, -1.0).let { if (it.isNaN()) -1 else it.toInt() }
        val text = if (o.has("text") && !o.isNull("text")) o.optString("text").takeIf { it.isNotEmpty() } else null
        val down = !o.optString("direction").equals("up", ignoreCase = true)
        return Action(act, num("x"), num("y"), text, o.optString("status_hindi").trim().take(160), down)
    }

    /**
     * मॉड्यूल 3 का ज़रूरी हिस्सा: Gemini का 0..1000 -> असली स्क्रीन pixels (x * width / 1000). गलत / बाहर = null. pure
     */
    fun scale(a: Action, screenW: Int, screenH: Int): Action? {
        if (screenW <= 0 || screenH <= 0) return null
        if (a.act != Act.CLICK && a.act != Act.TYPE) return a
        if (!a.hasPoint) return if (a.act == Act.TYPE) a else null
        if (a.x > 1000 || a.y > 1000) return null
        val px = (a.x.toLong() * screenW / 1000).toInt().coerceIn(1, screenW - 1)
        val py = (a.y.toLong() * screenH / 1000).toInt().coerceIn(1, screenH - 1)
        return a.copy(x = px, y = py)
    }

    /** UI tree वाला (x, y) स्क्रीन के अंदर? (बाहर = मॉडल ने अंदाज़ा लगाया, screenshot से पक्का करो) pure */
    fun inside(a: Action, screenW: Int, screenH: Int): Boolean = a.hasPoint && a.x in 1 until screenW && a.y in 1 until screenH

    /** CLICK का (x, y) tree की किसी असली चीज़ के पास है? (नहीं = बटन tree में है ही नहीं -> screenshot) pure */
    fun nearNode(a: Action, nodes: List<Node>, tol: Int = 60): Node? =
        nodes.filter { kotlin.math.abs(it.x - a.x) <= tol && kotlin.math.abs(it.y - a.y) <= tol }
            .minByOrNull { kotlin.math.abs(it.x - a.x) + kotlin.math.abs(it.y - a.y) }

    // ------------------------------------------------------------------ पैसे / PIN पर कभी अपने-आप नहीं

    private val PAY_SCREEN = Regex(
        "(?i)enter (your )?upi pin|upi pin|enter pin|mpin|cvv|card number|net ?banking|enter otp|one time password|" +
            "यूपीआई पिन|पिन डालें|पिन दर्ज|ओटीपी",
    )
    private val PAY_BUTTON = Regex(
        "(?i)^\\s*(pay|pay now|pay ₹.*|proceed to pay|place order|confirm (and )?pay|confirm order|confirm payment|complete payment|make payment|" +
            "buy now|slide to pay|swipe to pay|पे करें|भुगतान करें|भुगतान|ऑर्डर करें|ऑर्डर कन्फ़र्म|अभी खरीदें)\\s*$",
    )

    /** स्क्रीन पर UPI PIN / कार्ड / OTP माँगा जा रहा? (पासवर्ड खाना भी) pure */
    fun paymentScreen(nodes: List<Node>): Boolean =
        nodes.any { it.password } || nodes.any { PAY_SCREEN.containsMatchIn(it.text) || PAY_SCREEN.containsMatchIn(it.desc) }

    /** यह बटन भुगतान / अंतिम ऑर्डर वाला? pure */
    fun payButton(label: String): Boolean = label.isNotBlank() && PAY_BUTTON.containsMatchIn(label.trim().take(60))

    // ------------------------------------------------------------------ screenshot

    /** 1.2 सेकंड का अंतर - [now] बाहर से (test). pure */
    class ShotGate(private val gapMs: Long = SHOT_COOLDOWN_MS) {
        private var last = 0L
        /** अगला screenshot लेने से पहले कितना रुकना है */
        fun waitMs(now: Long): Long = if (last == 0L) 0L else (last + gapMs - now).coerceAtLeast(0L)
        fun taken(now: Long) { last = now }
    }

    /** लगभग पूरा काला screenshot = FLAG_SECURE (बैंक / पेमेंट / निजी स्क्रीन). [px] = कुछ नमूना pixels (ARGB). pure */
    fun looksBlack(px: IntArray): Boolean {
        if (px.isEmpty()) return true
        val dark = px.count { p -> val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF; r + g + b < 30 }
        return dark >= px.size * 0.98
    }

    /** इतिहास की एक पंक्ति (मॉडल को अगली बार). pure */
    fun historyLine(step: Int, a: Action, how: String, result: String): String =
        "$step. ${a.act}" + (if (a.hasPoint) " @${a.x},${a.y}" else "") + (a.text?.let { " \"${it.take(40)}\"" } ?: "") + " [$how] -> $result"
}
