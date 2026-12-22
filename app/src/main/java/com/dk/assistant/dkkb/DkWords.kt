package com.dk.assistant.dkkb

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.dk.assistant.typewriter.TwPredict
import com.dk.assistant.typewriter.TwPrefs

/**
 * 12 दिसंबर 2026 (मालिक: "KB2 में लिखते समय ऊपर सही शब्द का सुझाव आए, लिखा हुआ ही नहीं"):
 * KB2 का शब्दकोश - वही आम शब्द + अपना सीखा शब्दकोश जो KB1 ([TwPredict], [TwPrefs.loadDict]) का था.
 * एक बार पीछे (background thread) पढ़ा जाता है; तैयार होते ही [onReady] वाले सब बुलाए जाते हैं.
 */
object DkWords {
    @Volatile var predict: TwPredict? = null
        private set
    @Volatile var hinglish: List<String> = emptyList()
        private set
    private var loading = false
    private val waiting = ArrayList<() -> Unit>()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var dirty = false

    /** तैयार हो तो तुरंत, नहीं तो पढ़ना शुरू करके बाद में [cb] */
    fun load(c: Context, cb: () -> Unit) {
        if (predict != null) { cb(); return }
        synchronized(this) {
            waiting += cb
            if (loading) return
            loading = true
        }
        val app = c.applicationContext ?: c
        Thread({
            runCatching { build(app) }.onFailure { com.dk.assistant.Quiet.note(it) }
            main.post { done() }
        }, "dk-kb2-words").start()
    }

    /** test / तुरंत: इसी thread पर पढ़ना */
    fun loadNow(c: Context) {
        if (predict == null) build(c)
        done()
    }

    private fun build(c: Context) {
        val h = TwPrefs.hinglishWords(c)
        val p = TwPredict(TwPrefs.baseWords(c))
        runCatching { seed(p, TwPrefs.nextWordsText(c)) }
        runCatching { TwPrefs.loadDict(c, p) }
        hinglish = h
        predict = p
    }

    private fun done() {
        val list = synchronized(this) { loading = false; ArrayList(waiting).also { waiting.clear() } }
        list.forEach { runCatching { it() } }
    }

    /** शब्द सीखना (पासवर्ड / incognito खाने में बुलाया ही नहीं जाता) */
    fun learn(c: Context, prev: String?, w: String) {
        val p = predict ?: return
        if (!TwPrefs.on(c, TwPrefs.LEARN)) return
        p.learn(prev, w)
        dirty = true
    }

    fun forget(w: String) { predict?.forget(w); dirty = true }

    /** सीखा शब्दकोश फ़ाइल में (कीबोर्ड छिपते समय) */
    fun save(c: Context) {
        val p = predict ?: return
        if (!dirty) return
        dirty = false
        val app = c.applicationContext ?: c
        Thread({ runCatching { TwPrefs.saveDict(app, p) } }, "dk-kb2-dict").start()
    }

    /**
     * 15 दिसंबर 2026 (मालिक: "आगे का शब्द फटाफट - English और Hinglish"): पहले से भरे अगले-शब्द [p] में.
     * Hinglish पंक्तियाँ देवनागरी में भी (Hinglish मोड में स्पेस के बाद पिछला शब्द देवनागरी होता है).
     */
    fun seed(p: TwPredict, text: String) {
        for ((prev, next, hi) in TwPredict.parseSeed(text)) {
            p.addSeed(prev, next)
            if (!hi) continue
            val dev = com.dk.assistant.typewriter.TwTranslit.word(prev)
            if (dev != prev) p.addSeed(dev, next.map { com.dk.assistant.typewriter.TwTranslit.word(it) }, roman = prev)
        }
    }

    /** test */
    internal fun reset() { predict = null; hinglish = emptyList(); dirty = false }

    // ---- सुझाव (Android के बिना - JVM test)

    fun isWordChar(ch: Char) = ch.isLetterOrDigit() || ch == '\'' ||
        Character.getType(ch) == Character.NON_SPACING_MARK.toInt() || Character.getType(ch) == Character.COMBINING_SPACING_MARK.toInt()

    /** कर्सर से पहले का अधूरा शब्द */
    fun currentWord(before: String): String {
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        return before.substring(i)
    }

    /** [skip] अक्षर छोड़कर उससे पहले का शब्द (दो-शब्द जोड़े के लिए) */
    fun prevWord(before: String, skip: Int): String? {
        val b = before.dropLast(skip).trimEnd()
        if (b.isEmpty() || !isWordChar(b.last())) return null
        return currentWord(b).ifEmpty { null }
    }

    /**
     * ऊपर की पट्टी के 3 सुझाव (बाएँ से दाएँ, सबसे अच्छा पहले):
     * - Hinglish रोमन लिखते समय: देवनागरी विकल्प.
     * - शब्द अधूरा: पहले सही किया शब्द (ऑटो-करेक्ट, अगर गलती पक्की), फिर पूरे होने वाले शब्द.
     * - शब्द ख़त्म (स्पेस के बाद): अगला शब्द जो आप अक्सर लिखते हैं.
     * लिखा हुआ ही शब्द दोबारा नहीं दिखता.
     */
    fun suggestions(p: TwPredict?, hinglishList: List<String>, roman: String, before: String, autocorrect: Boolean, english: Boolean): List<String> {
        if (p == null) return emptyList()
        if (roman.isNotEmpty()) {
            // 15 दिसंबर 2026: पिछला शब्द (रचे जा रहे रोमन से पहले) - उसके बाद का आम अगला शब्द पहले
            val prev = prevWord(before, if (before.endsWith(roman)) roman.length else 0)
            val out = p.hinglish(roman, com.dk.assistant.typewriter.TwTranslit.options(roman), hinglishList,
                p.seedNextRoman(prev)) { com.dk.assistant.typewriter.TwTranslit.word(it) }.filter { it.isNotEmpty() }.toMutableList()
            // Hinglish में भी English की गलती: Hinglish शब्द नहीं + पक्का English सुधार = दूसरे खाने में ("helo" -> "hello")
            if (autocorrect && !com.dk.assistant.typewriter.TwTranslit.known(roman) && roman !in hinglishList) {
                val en = p.fix(roman) ?: p.close(roman, 1).firstOrNull()
                if (en != null && en !in out) out.add(minOf(1, out.size), en)
            }
            // 22 दिसंबर 2026 (मालिक: "हिंदी के 3-4 सुझाव हों"): पट्टी में रोमन अपना खाना लेता है = यहाँ सिर्फ़ देवनागरी, कम से कम 3
            out.removeAll { it.startsWith("\"") }
            out += com.dk.assistant.typewriter.TwTranslit.more(roman, out, HI_SLOTS - 1 - out.size)
            return out.distinct().take(HI_SLOTS - 1)
        }
        val word = currentWord(before)
        if (word.isEmpty()) return p.next(prevWord(before, 0), SLOTS)
        val list = p.suggest(word, prevWord(before, word.length), SLOTS + 1).toMutableList()
        val fix = if (autocorrect && english) p.fix(word) else null
        if (fix != null) { list.remove(fix); list.add(0, fix) }
        // 15 दिसंबर 2026 (मालिक: "English में गलत लिखा तो सही शब्द सुझाए"): कोई शब्द इसी से शुरू नहीं = 2 अक्षर तक की गलती वाले सही शब्द
        else if (autocorrect && english && list.none { it.lowercase().startsWith(word.lowercase()) }) {
            p.close(word, SLOTS).forEach { if (it !in list) list.add(it) }
        }
        // ऑटो-करेक्ट बंद = TwPredict.suggest का जोड़ा सुधार भी नहीं, सिर्फ़ लिखे से शुरू होने वाले शब्द
        else list.retainAll { it.lowercase().startsWith(word.lowercase()) }
        return list.filter { it.isNotEmpty() && it != word }.distinct().take(SLOTS)
    }

    const val SLOTS = 3
    /** 22 दिसंबर 2026: Hinglish में पट्टी = रोमन + 3 हिंदी */
    const val HI_SLOTS = 4

    /** 14 दिसंबर 2026 (मालिक: "खाली में the | to | I"): अंग्रेज़ी में कोई अनुमान न हो तो ये 3 */
    val STARTERS = listOf("the", "to", "I")

    /**
     * 14 दिसंबर 2026 (मालिक: "बाएँ खाने में जैसा लिखा वैसा ही \"tat\" - छूने पर बिना autocorrect वही; बीच-दाएँ 2 अनुमान"):
     * पट्टी के ठीक 3 खाने. [literal] = अभी लिखा अधूरा शब्द (या Hinglish का रोमन) - खाली नहीं तो पहला खाना "उद्धरण में",
     * बाकी 2 = [sug] में से (वही शब्द दोबारा नहीं). शब्द ख़त्म / कुछ नहीं लिखा = अगले शब्द के अनुमान, कम हों तो [STARTERS] (अंग्रेज़ी).
     */
    fun bar(sug: List<String>, literal: String, english: Boolean, slots: Int = SLOTS): List<String> {
        if (literal.isNotEmpty()) {
            // 22 दिसंबर 2026: उद्धरण वाला रोमन दोबारा नहीं (पहले \"kal\" | कल | \"kal\" = एक ही हिंदी दिखता था)
            val q = "\"$literal\""
            return listOf(q) + sug.filter { it.isNotEmpty() && it != literal && it != q }.distinct().take(slots - 1)
        }
        val out = sug.filter { it.isNotEmpty() }.distinct().take(SLOTS).toMutableList()
        if (english) {
            val extra = STARTERS.filter { w -> out.none { it.equals(w, ignoreCase = true) } }
            out += extra.take((SLOTS - out.size).coerceAtLeast(0))
        }
        return out
    }
}
