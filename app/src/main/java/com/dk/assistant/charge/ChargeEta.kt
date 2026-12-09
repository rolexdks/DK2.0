package com.dk.assistant.charge

import java.util.Locale

/**
 * 9 दिसंबर 2026: पूरा चार्ज होने का बचा समय - सिर्फ़ इसी फ़ोन पर देखे गए % बदलाव से (कोई मनगढ़ंत मान नहीं).
 *
 * तरीका:
 * - चार्जिंग में हर बार % बढ़ने पर समय नोट. पहला बदलाव सिर्फ़ शुरुआत (उससे पहले वाला % कब शुरू हुआ पता नहीं).
 * - हर 1% में लगे मिनट का EMA (smoothing, α = 0.35); बहुत अलग मान (फ़ोन सोया था / बीच में भारी इस्तेमाल) 4x तक सीमित.
 * - कम से कम 2 पूरे % और 2 मिनट का डेटा होने तक = तैयार नहीं ("Calculating...").
 * - 80% के बाद Li-ion धीमी चार्ज होती है: अगर दर 80% से नीचे नापी गई थी तो 80-100 वाले हिस्से पर 1.6x.
 * - अभी वाला % बहुत देर से नहीं बदला = उतना समय भी जोड़कर (अनुमान अपने-आप बढ़ता है).
 * - चार्जर हटा / % घटा = सब रीसेट.
 */
class ChargeEta {
    private var lastPct = -1
    private var lastChangeMs = 0L
    private var firstChangeMs = 0L
    private var steps = 0
    private var emaMinPerPct = 0.0
    private var measuredBelow80 = false

    fun reset() {
        lastPct = -1; lastChangeMs = 0L; firstChangeMs = 0L; steps = 0; emaMinPerPct = 0.0; measuredBelow80 = false
    }

    /** हर BATTERY_CHANGED पर */
    fun feed(nowMs: Long, pct: Int, charging: Boolean) {
        if (!charging || pct < 0) { reset(); return }
        if (lastPct < 0) { lastPct = pct; return }
        if (pct < lastPct) { reset(); lastPct = pct; return }
        if (pct == lastPct) return
        if (lastChangeMs == 0L) {             // पहला बदलाव = घड़ी शुरू
            lastChangeMs = nowMs; firstChangeMs = nowMs; lastPct = pct; return
        }
        val gained = pct - lastPct
        val perPct = (nowMs - lastChangeMs) / 60_000.0 / gained
        if (perPct > 0) {
            emaMinPerPct = if (steps == 0) perPct else {
                val clipped = perPct.coerceIn(emaMinPerPct / 4, emaMinPerPct * 4)
                emaMinPerPct * (1 - ALPHA) + clipped * ALPHA
            }
            steps += gained
            if (lastPct < 80) measuredBelow80 = true
        }
        lastPct = pct; lastChangeMs = nowMs
    }

    fun ready(nowMs: Long): Boolean = steps >= 2 && nowMs - firstChangeMs >= 120_000 && emaMinPerPct > 0

    /** बचे मिनट या null (= अभी "Calculating...") */
    fun minutesLeft(nowMs: Long): Long? {
        if (lastPct >= 100) return 0
        if (!ready(nowMs)) return null
        val rate = emaMinPerPct
        val below80 = (80 - lastPct).coerceAtLeast(0)
        val above80 = 100 - lastPct - below80
        val slow = if (measuredBelow80) SLOW_AFTER_80 else 1.0
        var m = (below80 * rate + above80 * rate * slow)
        // अभी वाले 1% में जितना समय बीत चुका उसे घटाओ - पर अगर दर से ज़्यादा देर हो गई तो अनुमान बढ़ाओ
        val inThis = (nowMs - lastChangeMs) / 60_000.0
        val curRate = if (lastPct >= 80) rate * slow else rate
        m += if (inThis <= curRate) -inThis else (inThis - curRate)
        return kotlin.math.max(1L, kotlin.math.round(m).toLong())
    }

    companion object {
        const val ALPHA = 0.35
        const val SLOW_AFTER_80 = 1.6

        fun fmt(min: Long): String = String.format(Locale.US, "%02dh %02dm", min / 60, min % 60)
    }
}
