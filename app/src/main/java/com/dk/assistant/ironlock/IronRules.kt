package com.dk.assistant.ironlock

/**
 * 6 दिसंबर 2026 (मालिक): "DK आयरन लॉक" के सादे नियम (Android import नहीं -> JVM test).
 *
 * समय की जाँच ([Deadline]): लॉक का अंत दो घड़ियों में सेव होता है - दीवार की घड़ी (wall) और फ़ोन चालू होने के बाद की
 * घड़ी (elapsedRealtime, जिसे कोई बदल नहीं सकता). उसी boot में हमेशा elapsed से गिनती = सिस्टम घड़ी आगे-पीछे करने का
 * असर नहीं. restart के बाद wall से गिनती (बंद रहने का समय भी गिना जाता है) - पर घड़ी पीछे की गई हो या ऑटो-टाइम बंद हो
 * तो आख़िरी सेव बचा समय ([Deadline.lastLeft]) - फ़ोन जल्दी नहीं खुलता.
 */
object IronRules {
    const val MIN = 60_000L
    const val HOUR = 60 * MIN

    /** टाइमर (लॉक लगने से पहले) - मिनट */
    val TIMERS = listOf(10, 15, 20)
    /** लॉक की अवधि - मिनट */
    val LOCKS = listOf(30, 60, 120, 240, 300)
    const val TIMER_DEFAULT = 20
    const val LOCK_DEFAULT = 60
    const val TIMER_MAX = 24 * 60
    const val LOCK_MAX = 24 * 60
    /** इससे लंबे लॉक पर पहेली से जल्दी खुलना बंद (मालिक: "लंबी अवधि चुनने पर यह रास्ता बंद") */
    const val PUZZLE_MAX_MIN = 120
    const val EMG_COUNT_DEFAULT = 5
    const val EMG_MIN_DEFAULT = 10
    const val EMG_COUNT_MAX = 20
    const val EMG_MIN_MAX = 60
    /** सीक्रेट पिन: 5 बार गलत = 30 मिनट पिन बंद */
    const val PIN_TRIES = 5
    const val PIN_BLOCK_MS = 30 * MIN
    /** घड़ी इतनी से ज़्यादा बदली = छेड़छाड़ (history में) */
    const val TAMPER_MS = 2 * MIN

    enum class Phase { OFF, TIMER, LOCKED }

    /** लॉक कैसे खुला (history) */
    enum class How(val id: String, val hi: String) {
        TIME("time", "समय पूरा"), PIN("pin", "सीक्रेट पिन"), PUZZLE("puzzle", "पहेलियाँ");
        companion object { fun of(s: String?) = values().firstOrNull { it.id == s } ?: TIME }
    }

    fun clampTimer(m: Int) = m.coerceIn(1, TIMER_MAX)
    fun clampLock(m: Int) = m.coerceIn(1, LOCK_MAX)
    fun clampEmgCount(n: Int) = n.coerceIn(0, EMG_COUNT_MAX)
    fun clampEmgMin(m: Int) = m.coerceIn(1, EMG_MIN_MAX)

    /** पहेली वाला रास्ता इस लॉक पर खुला? */
    fun puzzleAllowed(puzzleOn: Boolean, lockMin: Int) = puzzleOn && lockMin <= PUZZLE_MAX_MIN

    /** "1 घंटा 20 मिनट" / "45 मिनट" */
    fun durLabel(min: Int): String {
        val h = min / 60; val m = min % 60
        return when {
            h == 0 -> "$m मिनट"
            m == 0 -> if (h == 1) "1 घंटा" else "$h घंटे"
            else -> "${if (h == 1) "1 घंटा" else "$h घंटे"} $m मिनट"
        }
    }

    /** काउंटडाउन "01:59:07" */
    fun clock(ms: Long): String {
        val s = ((ms.coerceAtLeast(0L) + 999) / 1000)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return "${two(h)}:${two(m)}:${two(sec)}"
    }

    private fun two(v: Long) = if (v < 10) "0$v" else v.toString()

    fun badge(left: Int, max: Int) = "इमरजेंसी: $left/$max"

    /**
     * एक अंत-समय, दोनों घड़ियों में. [boot] = Settings.Global.BOOT_COUNT (restart पहचानने को),
     * [lastLeft] = आख़िरी बार (हर टिक पर) सेव बचा समय, [lastWall] = तब की दीवार घड़ी.
     */
    data class Deadline(val endWall: Long, val endElapsed: Long, val boot: Int, val total: Long, val lastLeft: Long, val lastWall: Long) {
        fun str() = "$endWall,$endElapsed,$boot,$total,$lastLeft,$lastWall"

        companion object {
            fun start(ms: Long, wall: Long, elapsed: Long, boot: Int) = Deadline(wall + ms, elapsed + ms, boot, ms, ms, wall)
            fun parse(s: String?): Deadline? {
                val p = s?.split(',')?.mapNotNull { it.trim().toLongOrNull() } ?: return null
                if (p.size != 6) return null
                return Deadline(p[0], p[1], p[2].toInt(), p[3], p[4], p[5])
            }
        }
    }

    /**
     * अभी कितना समय बचा. उसी boot = सिर्फ़ elapsed (घड़ी बदलने का असर नहीं).
     * restart के बाद: ऑटो-टाइम चालू और घड़ी पीछे नहीं गई = wall से (बंद रहने का समय भी कटा);
     * वरना आख़िरी सेव बचा समय (जल्दी नहीं खुलता).
     */
    fun left(d: Deadline, wall: Long, elapsed: Long, boot: Int, autoTime: Boolean): Long {
        if (boot == d.boot && boot >= 0 && elapsed >= 0) return (d.endElapsed - elapsed).coerceIn(0L, d.total)
        val back = wall < d.lastWall
        if (!autoTime || back) return d.lastLeft.coerceIn(0L, d.total)
        return (d.endWall - wall).coerceIn(0L, d.lastLeft.coerceIn(0L, d.total))
    }

    /** टिक पर: बचा समय सेव (restart के बाद काम आए) */
    fun tick(d: Deadline, left: Long, wall: Long) = d.copy(lastLeft = left.coerceIn(0L, d.total), lastWall = maxOf(wall, d.lastWall))

    /** उसी boot में दीवार की घड़ी कितनी खिसकी (wall - elapsed का अंतर बदला) */
    fun drift(d: Deadline, wall: Long, elapsed: Long, boot: Int): Long {
        if (boot != d.boot) return 0L
        return (wall - elapsed) - (d.endWall - d.endElapsed)
    }

    fun tampered(d: Deadline, wall: Long, elapsed: Long, boot: Int) = kotlin.math.abs(drift(d, wall, elapsed, boot)) > TAMPER_MS

    /**
     * इमरजेंसी गिनती रात 12 बजे शून्य. [savedDay]/[today] = yyyyMMdd. घड़ी आगे करके गिनती न लौटे:
     * नया दिन तभी माना जब ऑटो-टाइम चालू हो, या पिछली बार से असल में (elapsed) [MIN_DAY_GAP] बीत चुका हो.
     */
    fun newDay(savedDay: Int, today: Int, autoTime: Boolean, sinceMs: Long): Boolean {
        if (today <= savedDay) return false
        return autoTime || sinceMs < 0 || sinceMs >= MIN_DAY_GAP
    }

    const val MIN_DAY_GAP = 4 * HOUR

    /** पिन रुका है? (5 बार गलत = 30 मिनट) */
    fun pinBlocked(fails: Int) = fails >= PIN_TRIES

    /** ये DK आवाज़ / एजेंट वाले काम लॉक में भी चलें - बाकी मना */
    val ALLOWED_ACTIONS = setOf(
        "answer_call", "end_call", "who_calls", "speaker", "call_contact", "call_last", "dial", "open_dialer", "call_log",
        "volume", "torch", "alarm", "set_alarm", "timer", "lock", IronCommands.TYPE
    )

    fun actionAllowed(type: String) = type in ALLOWED_ACTIONS

    const val DENY_SAY = "ERROR_DENIED: बॉस, अभी DK आयरन लॉक लगा है - सिर्फ़ कॉल, 112 और अलार्म चलेंगे। कोई और ऐप खोलना हो तो लॉक स्क्रीन पर \"इमरजेंसी उपयोग\" दबाएँ।"

    /** लॉक के दौरान सामने आ सकने वाले ऐप (कॉल, डायलर, अलार्म) - नाम के हिस्से से पहचान */
    private val CALL_PKGS = listOf("dialer", "incallui", "telecom", "contacts", "phone", "emergency")
    private val CLOCK_PKGS = listOf("deskclock", "clock", "alarm")

    /** DK खुद (ओवरले / लॉक स्क्रीन) यहाँ नहीं गिना जाता - उसकी घटना [IronLock.onFg] में अनदेखी होती है */
    fun allowedFg(pkg: String, dialer: String?): Boolean {
        if (pkg.isEmpty()) return false
        if (pkg == dialer) return true
        val p = pkg.lowercase()
        return CALL_PKGS.any { p.contains(it) } || CLOCK_PKGS.any { p.contains(it) }
    }
}
