package com.dk.assistant.agentic

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.allRoots
import kotlinx.coroutines.delay

/**
 * 31 दिसंबर 2026 (मालिक: "कोई भी वेबसाइट लोड हो रही है तो उसे लोड होने दे, उसके बाद टैप करे - फटाफट नहीं"):
 * सामने ब्राउज़र हो तो अगला कदम तभी जब पेज थम जाए: लोडिंग पट्टी / स्पिनर न दिखे और दो बार पढ़ने पर पेज एक जैसा.
 * ज़्यादा से ज़्यादा [WebTap.LOAD_MAX_MS]. लौटाता है = कितने ms रुका.
 */
suspend fun DKAccessibilityService.waitPage(maxMs0: Long = WebTap.LOAD_MAX_MS, apps: Boolean = false): Long {
    val pkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Exception) { null }
    // 31 दिसंबर 2026 (मालिक: "बाकी ऐप में भी सही से"): ऐप के अंदर वाला काम = Flipkart / Amazon जैसे ऐप भी थमने तक (कम सीमा)
    val web = WebTap.browser(pkg)
    if (!web && !(apps && pkg != null && pkg != packageName)) return 0L
    val maxMs = if (web) maxMs0 else minOf(maxMs0, WebTap.APP_MAX_MS)
    val t0 = System.currentTimeMillis()
    var last = Int.MIN_VALUE
    var stableSince = 0L
    while (System.currentTimeMillis() - t0 < maxMs) {
        val p = pageProbe()
        val now = System.currentTimeMillis()
        val same = p.sig == last
        if (!same) stableSince = now
        last = p.sig
        if (WebTap.settled(p.loading, p.nodes, same) && now - stableSince >= WebTap.STABLE_MS) break
        // पेज के अंदर कोई हमेशा घूमने वाला निशान = पेज 3 सेकंड से जस का तस हो तो आगे (15 सेकंड हर कदम पर नहीं)
        if (p.nodes > 0 && same && now - stableSince >= WebTap.STUCK_SPINNER_MS) break
        delay(WebTap.POLL_MS)
    }
    val took = System.currentTimeMillis() - t0
    if (took > WebTap.POLL_MS * 2) DKLog.d("पेज लोड का इंतज़ार: $took ms ($pkg)")
    return took
}

private class Probe(val loading: Boolean, val nodes: Int, val sig: Int)

private fun DKAccessibilityService.pageProbe(): Probe {
    var loading = false
    var nodes = 0
    var sig = 17
    val r = Rect()
    val w = resources.displayMetrics.widthPixels
    val h = resources.displayMetrics.heightPixels
    fun walk(n: AccessibilityNodeInfo?, d: Int) {
        if (n == null || d > 40 || nodes > 1500) return
        if (n.isVisibleToUser) {
            val cls = n.className?.toString()
            if (WebTap.progressLike(cls, n.viewIdResourceName)) {
                n.getBoundsInScreen(r)
                // ब्राउज़र की ऊपर वाली पट्टी या पेज के बीच का बड़ा स्पिनर (पेज के अंदर की छोटी progress पट्टियाँ नहीं)
                if (r.width() > 0 && r.height() > 0 && (r.top < h / 4 || r.width() >= w / 8)) loading = true
            }
            val t = n.text?.toString() ?: n.contentDescription?.toString()
            if (!t.isNullOrBlank()) { nodes++; sig = sig * 31 + t.hashCode() }
        }
        for (i in 0 until n.childCount) walk(try { n.getChild(i) } catch (_: Exception) { null }, d + 1)
    }
    try {
        for (root in allRoots()) {
            if (root.packageName?.toString() == packageName) continue   // DK की अपनी पट्टी / चंदू नहीं गिनो
            walk(root, 0)
        }
    } catch (e: Exception) { Quiet.note(e) }
    return Probe(loading, nodes, sig)
}
