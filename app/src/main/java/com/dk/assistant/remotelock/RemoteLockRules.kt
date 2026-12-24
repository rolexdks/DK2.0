package com.dk.assistant.remotelock

/**
 * 24 दिसंबर 2026 (मालिक): DK रिमोट लॉक - किसी भी फ़ोन से WhatsApp पर "DK LOCK <कोड>" = यह फ़ोन लॉक,
 * "DK UNLOCK <कोड>" = यह फ़ोन अनलॉक. कोड = मालिक का अपना अलग कोड (फ़ोन के PIN से अलग), Settings में बदल सकते हैं.
 *
 * Android-free (JUnit से जाँचा जाता है).
 */
object RemoteLockRules {
    const val NAME = "DK रिमोट लॉक"
    const val LOCK_WORD = "DK LOCK"
    const val UNLOCK_WORD = "DK UNLOCK"
    const val CODE_MIN = 4
    const val CODE_MAX = 8
    /** इससे लंबा मैसेज = आम बातचीत (आदेश नहीं) */
    const val MAX_LEN = 40
    /** इतनी बार ग़लत कोड (एक भेजने वाले से) = [BLOCK_MS] तक अनदेखा */
    const val MAX_WRONG = 5
    const val BLOCK_MS = 60 * 60_000L

    const val LOCKED_MSG = "🔒 DK: फ़ोन लॉक कर दिया।"
    const val UNLOCKED_MSG = "🔓 DK: फ़ोन अनलॉक कर दिया।"
    const val ALREADY_OPEN_MSG = "🔓 DK: फ़ोन पहले से खुला है।"
    const val LOCK_FAIL_MSG = "⚠️ DK: फ़ोन लॉक नहीं हो पाया - DK की Accessibility बंद है।"
    const val NO_PIN_MSG = "⚠️ DK: फ़ोन नहीं खुला - फ़ोन का PIN / पैटर्न DK में सेव नहीं है (Settings → फ़ोन लॉक / अनलॉक)।"
    const val UNLOCK_FAIL_MSG = "⚠️ DK: फ़ोन नहीं खुल पाया।"

    sealed class Cmd {
        data class Lock(val code: String) : Cmd()
        data class Unlock(val code: String) : Cmd()
        object None : Cmd()
    }

    /** हिन्दी में लिखा "डीके लॉक" / "डीके अनलॉक" भी चले */
    private val LOCK_ALIASES = listOf("dklock", "डीकेलॉक", "डीकेलाक")
    private val UNLOCK_ALIASES = listOf("dkunlock", "डीकेअनलॉक", "डीकेअनलाक")

    /**
     * छोटे अक्षर, खाली जगह / चिह्न हटे, देवनागरी मात्राएँ बचीं, हिन्दी अंक (१२३) = 123.
     */
    fun norm(s: String): String {
        val b = StringBuilder()
        for (ch in s.lowercase()) {
            val t = Character.getType(ch)
            when {
                Character.isDigit(ch) -> b.append(Character.getNumericValue(ch).coerceIn(0, 9))
                Character.isLetter(ch) || t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt() -> b.append(ch)
            }
        }
        return b.toString()
    }

    /**
     * "DK LOCK 1234", "dklock1234", "Dk Lock", "DK UNLOCK 1234", "डीके अनलॉक 1234" → आदेश + कोड (कोड न हो = "").
     * आगे/पीछे कुछ और लिखा (आम बातचीत) = [Cmd.None].
     */
    fun parse(body: String?): Cmd {
        val raw = body?.trim().orEmpty()
        if (raw.isEmpty() || raw.length > MAX_LEN) return Cmd.None
        val n = norm(raw)
        // पहले अनलॉक ("dkunlock" में "dklock" नहीं, पर हिन्दी वाले के लिए क्रम पक्का)
        for (a in UNLOCK_ALIASES) if (n.startsWith(a)) return rest(n.removePrefix(a))?.let { Cmd.Unlock(it) } ?: Cmd.None
        for (a in LOCK_ALIASES) if (n.startsWith(a)) return rest(n.removePrefix(a))?.let { Cmd.Lock(it) } ?: Cmd.None
        return Cmd.None
    }

    /** आदेश के बाद: कुछ नहीं = "" ; सिर्फ़ अंक (हद तक) = कोड ; और कुछ = null (आदेश नहीं) */
    private fun rest(r: String): String? = when {
        r.isEmpty() -> ""
        r.length <= CODE_MAX && r.all { it in '0'..'9' } -> r
        else -> null
    }

    fun codeOk(code: String) = code.length in CODE_MIN..CODE_MAX && code.all { it in '0'..'9' }

    enum class Verdict { RUN, WRONG, IGNORE }

    /**
     * आदेश चलाएँ? अनलॉक = कोड हमेशा ज़रूरी. लॉक = कोड ज़रूरी, जब तक मालिक ने "लॉक बिना कोड" चालू न किया हो
     * (तब कोड लिखा हो तो वह भी सही होना चाहिए).
     * @param codeRight कोड सही है? (hash से जाँचा - यहाँ सिर्फ़ नतीजा)
     * @param blocked भेजने वाला अभी रोका हुआ (बहुत बार ग़लत)
     */
    fun verdict(cmd: Cmd, codeRight: Boolean, lockNoCode: Boolean, blocked: Boolean): Verdict {
        if (cmd is Cmd.None || blocked) return Verdict.IGNORE
        val code = when (cmd) { is Cmd.Lock -> cmd.code; is Cmd.Unlock -> cmd.code; else -> "" }
        if (cmd is Cmd.Lock && lockNoCode && code.isEmpty()) return Verdict.RUN
        if (code.isEmpty()) return Verdict.WRONG
        return if (codeRight) Verdict.RUN else Verdict.WRONG
    }

    /** ग़लत गिनती: (गिनती, कब तक रोका). [MAX_WRONG] पूरा = [BLOCK_MS] रोक, गिनती फिर 0 */
    fun wrong(count: Int, now: Long): Pair<Int, Long> {
        val c = count + 1
        return if (c >= MAX_WRONG) 0 to now + BLOCK_MS else c to 0L
    }

    fun blocked(until: Long, now: Long) = until > now

    /** लॉग / ख़बर में भेजने वाले का नाम-नंबर आधा छिपा */
    fun mask(who: String): String {
        val w = who.trim()
        return if (w.length <= 4) "••••" else w.take(2) + "•".repeat((w.length - 4).coerceAtMost(6)) + w.takeLast(2)
    }
}
