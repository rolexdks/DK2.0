package com.dk.assistant

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

/**
 * 1 जनवरी 2027 (मालिक, एजेंटिक चरण 5 - पक्की रोक): [perform] की पहली जाँच. जिस बटन / खाने पर क्रिया होनी है उसका पूरा लिखा
 * (खुद का + दबने वाला ऊपर का डिब्बा + उसके अंदर के text) और अभी की स्क्रीन का लिखा [com.dk.assistant.agentic.MoneyLock.check] को.
 * कोई सेटिंग / अनुमति इसे बंद नहीं करती.
 */
internal fun DKAccessibilityService.moneyLock(a: JSONObject): String? = try {
    val pkg = currentPackage()
    val screen = elements.joinToString("\n") { nodeWords(it.node) }
    val r = com.dk.assistant.agentic.MoneyLock.check(a, moneyLabel(a), screen, pkg)
    if (r != null) DKLog.d("पैसे की रोक: ${a.optString("type")} रोका [$pkg]")
    r
} catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
    Quiet.note(e)
    // जाँच ही न हो पाए और स्क्रीन पैसे वाले ऐप की हो = रोको (शक हो तो रुको)
    if (com.dk.assistant.agentic.MoneyLock.moneyApp(currentPackage())) "${com.dk.assistant.agentic.MoneyLock.TAG}: ${com.dk.assistant.agentic.MoneyLock.HANDOVER}" else null
}

private fun nodeWords(n: AccessibilityNodeInfo?): String {
    if (n == null) return ""
    val hint = if (Build.VERSION.SDK_INT >= 26) n.hintText?.toString().orEmpty() else ""
    return listOf(n.text?.toString().orEmpty(), n.contentDescription?.toString().orEmpty(), hint).filter { it.isNotBlank() }.joinToString(" ")
}

private fun deepWords(n: AccessibilityNodeInfo?, depth: Int, out: StringBuilder) {
    if (n == null || depth > 3 || out.length > 400) return
    out.append(nodeWords(n)).append(' ')
    for (i in 0 until n.childCount) deepWords(n.getChild(i), depth + 1, out)
}

/** जिस चीज़ पर क्रिया होगी उसका लिखा (दबने वाला ऊपर का डिब्बा भी - \"₹499\" पर टैप असल में \"Place Order\" दबाता है) */
private fun DKAccessibilityService.moneyLabel(a: JSONObject): String {
    val node: AccessibilityNodeInfo? = when (a.optString("type")) {
        "click", "long_click", "type" -> if (a.has("id")) element(a.optInt("id", -1))?.node else null
        "tap" -> {
            val x = a.optDouble("x", Double.NaN); val y = a.optDouble("y", Double.NaN)
            if (x.isNaN() || y.isNaN()) null
            else elements.filter { it.bounds.contains(x.toInt(), y.toInt()) }.minByOrNull { it.bounds.width().toLong() * it.bounds.height() }?.node
        }
        else -> null
    }
    val sb = StringBuilder(a.optString("text")).append(' ')
    if (node != null) {
        deepWords(node, 0, sb)
        var p: AccessibilityNodeInfo? = node
        var up = 0
        while (p != null && !p.isClickable && up < 5) { p = p.parent; up++ }
        if (p != null && p != node) deepWords(p, 1, sb)
    }
    return sb.toString().trim()
}
