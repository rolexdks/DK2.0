package com.dk.assistant.agent.core

import org.json.JSONObject

/**
 * 16 दिसंबर 2026 (DK कंप्यूटर एजेंट ऑडिट): हर कदम के बाद "स्क्रीन पर असर हुआ?" की जाँच + अटकने की पहचान.
 *
 * जड़ (ऑडिट): AgentRunner के आम (गैर-ऑटोनोमस) loop में `AutoSafety.Stuck(3, Int.MAX_VALUE)` - सिर्फ़ लगातार 3 *ERROR* पकड़ता था.
 * AI वही बटन बार-बार दबाए और हर बार "clicked 5" (ok) आए पर स्क्रीन न बदले = पूरे 20 कदम बेकार, और काम "पूरा" भी बताया जा सकता था.
 * "वही कदम बार-बार" वाली गिनती वहाँ जानबूझकर बंद थी क्योंकि सिर्फ़ action देखती थी (अलग स्क्रीन पर वही id = झूठा अटकना).
 * यहाँ पहचान **स्क्रीन + कदम** दोनों से: वही स्क्रीन, वही कदम = सच में अटकना.
 *
 * pure Kotlin (Android नहीं) -> JVM unit test.
 */
class ProgressGuard(
    private val maxSameOnScreen: Int = 3,
    private val maxNoEffect: Int = 3,
) {
    enum class Verdict { OK, NO_EFFECT, STOP }

    data class Outcome(val verdict: Verdict, val note: String = "")

    private val sameCount = HashMap<String, Int>()
    private var noEffectStreak = 0
    private val screens = ArrayDeque<String>()

    /**
     * पिछले कदम(कदमों) का हिसाब: [before] = कदम से पहले की स्क्रीन का निशान, [after] = कदम के बाद की,
     * [actionKey] = कदम(कदमों) की पहचान ([keyOf]), [effectful] = कदम स्क्रीन बदलने वाला था, [failed] = किसी कदम ने ERROR दिया.
     */
    fun record(before: String, actionKey: String, effectful: Boolean, failed: Boolean, after: String): Outcome {
        if (actionKey.isBlank()) return Outcome(Verdict.OK)
        val k = "$before|$actionKey"
        val same = (sameCount[k] ?: 0) + 1
        sameCount[k] = same
        screens.addLast(after); while (screens.size > 8) screens.removeFirst()

        if (same >= maxSameOnScreen) return Outcome(Verdict.STOP,
            "एक ही स्क्रीन पर वही कदम $same बार हो चुका, फिर भी काम आगे नहीं बढ़ा")
        if (pingPong()) return Outcome(Verdict.STOP, "दो स्क्रीनों के बीच आगे-पीछे घूम रहा हूँ (loop), काम आगे नहीं बढ़ रहा")

        val noEffect = effectful && !failed && before == after
        noEffectStreak = if (noEffect) noEffectStreak + 1 else 0
        if (noEffectStreak >= maxNoEffect) return Outcome(Verdict.STOP,
            "लगातार $noEffectStreak कदमों के बाद भी स्क्रीन ज़रा नहीं बदली")
        if (noEffect) return Outcome(Verdict.NO_EFFECT, NO_EFFECT_NOTE)
        if (same == maxSameOnScreen - 1) return Outcome(Verdict.NO_EFFECT, REPEAT_NOTE)
        return Outcome(Verdict.OK)
    }

    /** A,B,A,B,A,B = बिना प्रगति के आगे-पीछे */
    private fun pingPong(): Boolean {
        if (screens.size < 6) return false
        val l = screens.toList().takeLast(6)
        val a = l[0]; val b = l[1]
        return a != b && l.withIndex().all { (i, s) -> s == if (i % 2 == 0) a else b }
    }

    companion object {
        const val NO_EFFECT_NOTE = "VERIFY: your last action returned ok but the SCREEN DID NOT CHANGE at all - it had NO EFFECT. " +
            "Do NOT repeat the same action. Re-read the CURRENT screen and try a different way (another element, scroll, back, " +
            "search inside the app, or {\"type\":\"look\"}). If the goal is already visible, finish with proof."
        const val REPEAT_NOTE = "VERIFY: you already did this exact action on this exact screen before. Doing it again will not help - " +
            "choose a DIFFERENT action, or stop and tell the user honestly what is blocking."

        /** स्क्रीन बदलने वाले कदम (इनके बाद स्क्रीन न बदले = असर नहीं) */
        val EFFECTFUL = setOf("click", "long_click", "tap", "enter", "back", "swipe", "scroll", "click_text")

        /** घड़ी (12:34) जैसी अपने-आप बदलती लिखावट निशान से बाहर - वरना हर बार "बदली" लगे */
        private val CLOCK = Regex("\\b\\d{1,2}:\\d{2}(:\\d{2})?\\s*(am|pm|AM|PM)?\\b")

        /** स्क्रीन का निशान: ऐप + पढ़ी लिखावट (घड़ी हटाकर) */
        fun screenSig(pkg: String, screenText: String): String =
            pkg + "#" + CLOCK.replace(screenText, "").hashCode().toString(16) + ":" + screenText.length / 16

        /** एक जवाब के सारे कदम -> एक पहचान ("look"/"ask"/"wait" जैसे बिना-असर कदम छोड़कर) */
        fun keyOf(actions: List<JSONObject>): String = actions.filter { it.optString("type") !in PASSIVE }.joinToString(";") { one(it) }

        fun effectful(actions: List<JSONObject>): Boolean = actions.any { a ->
            val t = a.optString("type")
            t in EFFECTFUL || (t == "steps" && a.optJSONArray("steps")?.let { st -> (0 until st.length()).any { st.optJSONObject(it)?.optString("type") in EFFECTFUL } } == true)
        }

        private val PASSIVE = setOf("look", "ask", "wait")

        private fun one(a: JSONObject): String {
            val t = a.optString("type")
            return when (t) {
                "click", "long_click" -> "$t:${a.optInt("id", -1)}"
                "type" -> "$t:${a.optInt("id", -1)}:${a.optString("text").hashCode()}"
                "tap" -> "$t:${a.optInt("x") / 24},${a.optInt("y") / 24}"
                "swipe" -> "$t:${a.optInt("x1") / 48},${a.optInt("y1") / 48}>${a.optInt("x2") / 48},${a.optInt("y2") / 48}"
                "scroll" -> "$t:${a.optString("direction", "down")}"
                else -> t + ":" + a.toString().hashCode().toString(16)
            }
        }
    }
}
