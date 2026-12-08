package com.dk.assistant

/**
 * 8 दिसंबर 2026 (मालिक): कोडिंग एजेंट में चुनी कंपनी ([CoderPick]) पहले. उसके सारे फ्री मॉडल / keys भी न चलें
 * (limit खत्म, key गलत, सर्वर बंद, नेट) = काम रुके नहीं - तुरंत अगली कंपनी (जिसकी key भरी है) का पहला फ्री मॉडल,
 * और चुनने वाले बटन पर वही कंपनी/मॉडल दिखे ([CoderPick.hopped]) ताकि साफ़ दिखे कि काम अब किस पर चल रहा है.
 *
 * एक काम के सारे सब-एजेंट (और [CoderAi.withThink] वाली कॉपी) यही एक [Hop] बाँटते हैं - एक बार बदली कंपनी पर ही आगे.
 * Pure हिस्सा ([attempt], [order]) JUnit से जाँचा जाता है.
 */
object CoderHop {

    /** [ids] = कंपनियाँ (पहली = चुनी), [chains] = उसी क्रम में उनकी कड़ी */
    class Hop(val ids: List<String>, val chains: List<CoderAi>, val moved: (String, String, String, String) -> Unit) {
        /** अभी कौन-सी कंपनी चल रही है ([ids] में) */
        @Volatile var active = 0

        fun run(first: CoderAi, call: (CoderAi) -> String): String {
            val all = listOf(first) + chains.drop(1)
            val start = active
            val (i, r) = attempt(all.size, start, { call(all[it]) })
            if (i != start) {
                active = i
                moved(ids[start], ids[i], all[i].model, lastWhy)
            }
            return r
        }

        @Volatile private var lastWhy = ""

        private fun <T> attempt(n: Int, start: Int, call: (Int) -> T): Pair<Int, T> =
            CoderHop.attempt(n, start, call) { _, e -> lastWhy = reason(e) }
    }

    /** चुनी कंपनी पहले, फिर बाकी तय क्रम में - सिर्फ़ जिनकी key भरी है ([ready]) */
    fun order(chosen: String, all: List<String>, ready: (String) -> Boolean): List<String> =
        listOf(chosen) + all.filter { it != chosen && ready(it) }

    /**
     * [start] से शुरू करके हर कंपनी एक बार (आख़िर के बाद फिर शुरू वाली तक). पहली सफल = (उसका नंबर, जवाब).
     * सब फेल = एक साफ़ गलती जिसमें हर कंपनी का कारण. काम रोका गया (thread interrupt) = तुरंत वही गलती आगे.
     */
    fun <T> attempt(n: Int, start: Int, call: (Int) -> T, failed: (Int, java.io.IOException) -> Unit = { _, _ -> }): Pair<Int, T> {
        require(n > 0)
        val errs = mutableListOf<Pair<Int, java.io.IOException>>()
        for (k in 0 until n) {
            val i = (start + k) % n
            try {
                return i to call(i)
            } catch (e: java.io.IOException) {
                if (Thread.currentThread().isInterrupted) throw e
                errs.add(i to e); failed(i, e)
            }
        }
        val last = errs.last().second
        if (n == 1) throw last
        val code = (last as? AiException)?.code ?: 0
        val msg = ALL_FAILED + "\n" + errs.joinToString("\n") { "• ${it.first + 1}: ${reason(it.second)}" } + "\n" + (last.message ?: "")
        throw if (code != 0) AiException(code, msg, (last as? AiException)?.retryAfter ?: 0) else java.io.IOException(msg, last)
    }

    const val ALL_FAILED = "चुनी कंपनी और बाकी सारी कंपनियाँ (जिनकी key भरी है) — किसी के फ्री मॉडल नहीं चले।"

    /** छोटा कारण (चैट में) */
    fun reason(e: Throwable?): String {
        val code = (e as? AiException)?.code ?: 0
        return when {
            code == 429 -> "limit खत्म"
            code == 401 || code == 403 -> "key गलत / इजाज़त नहीं"
            code == 404 -> "मॉडल नहीं मिला"
            code == 402 -> "credit खत्म"
            code >= 500 -> "सर्वर नहीं चल रहा"
            e is java.net.SocketTimeoutException -> "जवाब में बहुत देर (timeout)"
            e is java.io.IOException && code == 0 -> "नेट की दिक्कत"
            else -> "गलती"
        }
    }

    /** कंपनी बदलने की खबर (चैट / History) */
    fun text(from: String, to: String, model: String, why: String): String {
        val w = why.trim().trimEnd('।', '.')
        val tail = if (w.isBlank()) "" else " ($w)"
        return "🔁 ${CoderPick.short(from)} नहीं चली$tail — अब ${CoderPick.short(to)} · ${CoderPick.shortModel(model)} से काम जारी है।"
    }
}
