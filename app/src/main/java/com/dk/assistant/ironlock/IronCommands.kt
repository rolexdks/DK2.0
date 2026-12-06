package com.dk.assistant.ironlock

import com.dk.assistant.QuickCommands
import org.json.JSONObject

/**
 * 6 दिसंबर 2026 (मालिक): "डीके, आयरन लॉक ऑन करो, 20 मिनट टाइमर, 2 घंटे लॉक" - बोलकर चालू / तय करना.
 * "आयरन लॉक बंद करो" = सिर्फ़ लॉक लगने से पहले (लगने के बाद आवाज़ से नहीं - [IronLock.voice]).
 * Android import नहीं -> JVM test.
 */
object IronCommands {
    const val TYPE = "iron_lock"

    private val NAME = listOf("आयरन", "आइरन", "आयर्न", "ऑयरन", "iron", "आयरन लॉक")
    private val LOCK = listOf("लॉक", "लोक", "lock")
    private val ON = listOf("चालू", "ऑन", " on", "शुरू", "स्टार्ट", "start", "लगा", "लगाओ", "सेट", "set", "कर दो", "करो")
    private val OFF = listOf("बंद", "ऑफ", " off", "हटा", "रोको", "रोक दो", "stop", "cancel", "कैंसल", "रद्द")
    private val TIMER_W = listOf("टाइमर", "timer", "बाद", "में लगे", "के बाद")
    private val LOCK_W = listOf("लॉक", "lock", "के लिए", "तक", "लोक")
    private val HOUR_W = listOf("घंटे", "घंटा", "घंटों", "घण्टे", "घण्टा", "hour", "hours", "hr")
    private val MIN_W = listOf("मिनट", "मिनिट", "min", "minute", "minutes")

    private val NUM = mapOf(
        "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पांच" to 5, "पाँच" to 5, "छह" to 6, "छः" to 6, "सात" to 7, "आठ" to 8,
        "नौ" to 9, "दस" to 10, "पंद्रह" to 15, "पन्द्रह" to 15, "बीस" to 20, "पच्चीस" to 25, "तीस" to 30, "चालीस" to 40,
        "पैंतालीस" to 45, "पचास" to 50, "साठ" to 60, "आधा" to -30, "आधे" to -30, "डेढ़" to -90, "ढाई" to -150,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "ten" to 10, "fifteen" to 15, "twenty" to 20, "thirty" to 30
    )

    private val UNIT = Regex("(\\d+(?:\\.\\d+)?|[\\p{L}\\p{M}]+)\\s*(" + (HOUR_W + MIN_W).joinToString("|") + ")")

    data class Ask(val on: Boolean, val timerMin: Int, val lockMin: Int)

    fun ask(t0: String): Ask? {
        val t = " " + t0.lowercase().trim().trim('.', '।', '!', '?', ',') + " "
        if (NAME.none { t.contains(it) } || LOCK.none { t.contains(it) }) return null
        val off = OFF.any { t.contains(it) }
        val on = ON.any { t.contains(it) } || UNIT.containsMatchIn(t)
        if (!on && !off) return null
        if (off && !UNIT.containsMatchIn(t)) return Ask(false, 0, 0)
        var timer = 0; var lock = 0
        for (m in UNIT.findAll(t)) {
            val n = num(m.groupValues[1]) ?: continue
            val hours = m.groupValues[2] in HOUR_W
            val min = when {
                n < 0 -> if (hours) -n else -n / 60   // "आधा घंटा" = 30 मिनट, "डेढ़ घंटा" = 90
                hours -> (n * 60)
                else -> n
            }
            val after = t.substring(m.range.last + 1).take(16)
            val before = t.substring(0, m.range.first).trimEnd()
            // ठीक बाद वाला शब्द ("20 मिनट टाइमर", "2 घंटे के लिए") - कॉमा के बाद वाला अगली बात का है
            val a1 = after.trimStart(' ')
            val a2 = a1.removePrefix("का ").removePrefix("की ").removePrefix("के ")
            val immT = TIMER_W.any { a1.startsWith(it) || a2.startsWith(it) }
            val immL = LOCK_W.any { a1.startsWith(it) || a2.startsWith(it) }
            // ठीक पहले वाला ("टाइमर 10 मिनट", "लॉक 2 घंटे")
            val befT = before.endsWith("टाइमर") || before.endsWith("timer")
            val befL = LOCK.any { before.endsWith(it) }
            val ti = first(a1.substringBefore(','), TIMER_W)
            val li = first(a1.substringBefore(','), LOCK_W)
            val isTimer: Boolean
            val isLock: Boolean
            when {
                immT != immL && !(befT || befL) -> { isTimer = immT; isLock = immL }
                immT != immL && (immT == befT || immL == befL) -> { isTimer = immT; isLock = immL }
                (immT || immL) && (befT || befL) -> { isTimer = !hours; isLock = hours }
                befT != befL -> { isTimer = befT; isLock = befL }
                ti != null || li != null -> { isTimer = ti != null && (li == null || ti < li); isLock = !isTimer }
                else -> { isTimer = false; isLock = false }
            }
            when {
                isTimer && !isLock -> timer = min
                isLock && !isTimer -> lock = min
                hours && lock == 0 -> lock = min
                timer == 0 -> timer = min
                lock == 0 -> lock = min
            }
        }
        return Ask(true, if (timer > 0) IronRules.clampTimer(timer) else 0, if (lock > 0) IronRules.clampLock(lock) else 0)
    }

    private fun first(s: String, w: List<String>): Int? = w.mapNotNull { k -> s.indexOf(k).takeIf { it >= 0 } }.minOrNull()

    private fun num(s: String): Int? {
        s.toDoubleOrNull()?.let { d -> return if (d % 1.0 == 0.0) d.toInt() else -(d * 60).toInt() }
        return NUM[s]
    }

    fun parse(t: String): QuickCommands.Quick? {
        val a = ask(t) ?: return null
        val o = JSONObject().put("type", TYPE).put("on", a.on).put("timer_min", a.timerMin).put("lock_min", a.lockMin)
        return QuickCommands.Quick(o, "")
    }
}
