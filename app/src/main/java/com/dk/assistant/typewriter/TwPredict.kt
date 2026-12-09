package com.dk.assistant.typewriter

/**
 * शब्द-सुझाव, अगला शब्द (predictive), ऑटो-करेक्ट और अपना शब्दकोश (सिर्फ़ फ़ोन में).
 *
 * - सुझाव: अधूरे शब्द से शुरू होने वाले शब्द - आपके अपने (ज़्यादा बार लिखे पहले) + आम शब्द ([base] की क्रम-सूची).
 * - अगला शब्द: पिछले शब्द के बाद आप जो लिखते हैं (दो-शब्द जोड़े) - खाली जगह पर.
 * - ऑटो-करेक्ट: शब्द किसी सूची में नहीं + एक अक्षर का फ़र्क (छूटा / ज़्यादा / बदला / उलटा) वाला जाना-पहचाना शब्द = वही.
 *   पास वाले बटन (QWERTY) की गलती को ज़्यादा भरोसा. पक्का न हो तो कुछ नहीं बदलता.
 * - सीखना सिर्फ़ तब जब [learn] बुलाया जाए - पासवर्ड / incognito खानों में सेवा इसे बुलाती ही नहीं ([TwPrivacy]).
 * Android import नहीं -> JVM test.
 */
class TwPredict(base: List<String>) {
    private val rank = HashMap<String, Int>()
    private val words = ArrayList<String>()
    private val user = HashMap<String, Int>()
    private val pairs = HashMap<String, HashMap<String, Int>>()

    init { base.forEach { addBase(it) } }

    fun addBase(w: String) {
        val k = w.trim()
        if (k.isEmpty() || rank.containsKey(k.lowercase())) return
        rank[k.lowercase()] = words.size
        words.add(k)
    }

    val userCount: Int get() = user.size

    /** swipe typing के लिए: आम शब्द (क्रम में) + अपने सीखे */
    fun vocabulary(): List<String> = words + user.entries.sortedByDescending { it.value }.map { it.key }.filter { !rank.containsKey(it) }

    fun known(w: String): Boolean = w.lowercase().let { rank.containsKey(it) || user.containsKey(it) }

    private fun score(w: String): Double {
        val l = w.lowercase()
        val r = rank[l]
        val base = if (r == null) 0.0 else 1000.0 / (r + 20)
        return base + (user[l] ?: 0) * 25.0
    }

    /** लिखे के हिसाब से बड़े-छोटे अक्षर: "Hel" -> "Hello", "HEL" -> "HELLO" */
    private fun likeCase(typed: String, w: String): String = when {
        typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> w.uppercase()
        typed.firstOrNull()?.isUpperCase() == true -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }

    /** n सुझाव. prefix खाली = अगला शब्द (prev के बाद) */
    fun suggest(prefix: String, prev: String?, n: Int = 3): List<String> {
        if (prefix.isEmpty()) return next(prev, n)
        val p = prefix.lowercase()
        val after = prev?.lowercase()?.let { pairs[it] }
        val cand = HashMap<String, Double>()
        fun add(w: String, s: Double) { if (w.lowercase().startsWith(p)) cand[w] = maxOf(cand[w] ?: 0.0, s) }
        for (w in words) add(w, score(w))
        for (w in user.keys) add(w, score(w))
        after?.forEach { (w, c) -> add(w, score(w) + c * 120.0) }
        val out = cand.entries.sortedByDescending { it.value }.map { likeCase(prefix, special(it.key)) }
            .filter { it.lowercase() != p || it != prefix }.distinct().take(n).toMutableList()
        // सुधार (अगर पक्का हो) सबसे पहले. 9 दिसंबर 2026: अधूरे शब्द का बेतुका सुधार नहीं ("wor" -> "for" नहीं, "work" आए)
        fix(prefix)?.let { c -> if (c !in out) out.add(0, c) }
        return out.take(n)
    }

    /**
     * 9 दिसंबर 2026 (मालिक: "सुझाव सही और अर्थपूर्ण, बेतुके शब्द नहीं"): [correction] तभी जब लिखा हुआ किसी जाने शब्द की
     * शुरुआत भी न हो, या गलती पक्की हो (पास वाला बटन / उलटे अक्षर / don't जैसे). वरना null - पूरा होने वाले शब्द ही दिखें.
     */
    fun fix(word: String): String? {
        val c = correction(word) ?: return null
        val l = word.lowercase()
        if (CONTRACT.containsKey(l) || l == "i") return c
        val completes = words.any { it.length > l.length && it.lowercase().startsWith(l) } || user.keys.any { it.length > l.length && it.startsWith(l) }
        return if (!completes || near(l, c.lowercase()) >= 1.5) c else null
    }

    /**
     * Hinglish (रोमन लिखते समय): [exact] = लिखे का देवनागरी (बीच में), फिर आम Hinglish शब्द जो इसी से शुरू (पूरा शब्द),
     * आख़िर में लिखा हुआ वैसा ही ("\"kya\""). [hinglish] क्रम-सूची, [toDev] = रोमन -> देवनागरी.
     */
    fun hinglish(roman: String, exact: List<String>, hinglish: List<String>, toDev: (String) -> String): List<String> {
        val r = roman.lowercase()
        val more = (user.entries.sortedByDescending { it.value }.map { it.key } + hinglish)
            .filter { it.length > r.length && it.startsWith(r) && it.all { ch -> ch in 'a'..'z' } }
            .map(toDev).filter { it !in exact }.distinct()
        return (listOfNotNull(exact.firstOrNull(), more.firstOrNull() ?: exact.getOrNull(1)) + "\"$roman\"").distinct().take(3)
    }

    /** अगला शब्द: पिछले के बाद आप क्या लिखते हैं */
    fun next(prev: String?, n: Int = 3): List<String> {
        val m = prev?.lowercase()?.let { pairs[it] } ?: return emptyList()
        return m.entries.sortedByDescending { it.value }.map { special(it.key) }.take(n)
    }

    private fun special(w: String) = if (w == "i") "I" else CONTRACT[w] ?: w

    /** ऑटो-करेक्ट: null = मत बदलो */
    fun correction(word: String): String? {
        if (word.length < 2 || word.any { !it.isLetter() && it != '\'' }) {
            return if (word == "i") "I" else null
        }
        val l = word.lowercase()
        CONTRACT[l]?.let { return likeCase(word, it) }
        if (l == "i") return "I"
        if (known(l) || word.any { it.code > 0x7F }) return null
        if (word.length > 1 && word.drop(1).any { it.isUpperCase() }) return null   // नाम / ब्रांड (iPhone, McD) छेड़ो मत
        var best: String? = null
        var bestS = 0.0
        for (c in edits1(l)) {
            if (!known(c)) continue
            val s = score(c) * near(l, c)
            if (s > bestS) { bestS = s; best = c }
        }
        return if (best != null && bestS >= MIN_SCORE) likeCase(word, special(best)) else null
    }

    /** पास वाले बटन की गलती = ज़्यादा भरोसा */
    private fun near(a: String, b: String): Double {
        if (a.length != b.length) return 1.0
        val i = a.indices.firstOrNull { a[it] != b[it] } ?: return 1.0
        if (i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i]) return 1.5   // उलटे अक्षर
        return if (neighbors(a[i], b[i])) 2.0 else 0.8
    }

    private fun edits1(w: String): Set<String> {
        val out = HashSet<String>()
        for (i in 0..w.length) {
            if (i < w.length) out.add(w.removeRange(i, i + 1))
            if (i < w.length - 1) out.add(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2))
            for (c in 'a'..'z') {
                if (i < w.length) out.add(w.substring(0, i) + c + w.substring(i + 1))
                out.add(w.substring(0, i) + c + w.substring(i))
            }
        }
        out.remove(w)
        return out
    }

    /** शब्द सीखो (prev = पिछला शब्द, दो-शब्द जोड़ा). खाली / अंक / बहुत लंबा = नहीं */
    fun learn(prev: String?, word: String) {
        val w = word.trim().lowercase()
        if (w.length < 2 || w.length > MAX_WORD || w.any { it.isDigit() }) return
        user[w] = (user[w] ?: 0) + 1
        val p = prev?.trim()?.lowercase().orEmpty()
        if (p.isNotEmpty() && p.length <= MAX_WORD) pairs.getOrPut(p) { HashMap() }.let { it[w] = (it[w] ?: 0) + 1 }
        prune()
    }

    fun forget(word: String) {
        val w = word.lowercase()
        user.remove(w)
        pairs.remove(w)
        pairs.values.forEach { it.remove(w) }
    }

    fun clear() { user.clear(); pairs.clear() }

    private fun prune() {
        if (user.size > MAX_USER) user.entries.sortedBy { it.value }.take(user.size - MAX_USER * 9 / 10).forEach { user.remove(it.key) }
        if (pairs.size > MAX_USER) pairs.entries.sortedBy { it.value.values.sum() }.take(pairs.size - MAX_USER * 9 / 10).forEach { pairs.remove(it.key) }
    }

    /** फ़ाइल में सेव: "w<TAB>शब्द<TAB>गिनती" और "p<TAB>पिछला<TAB>शब्द<TAB>गिनती" */
    fun export(): String = buildString {
        user.forEach { (w, c) -> append("w\t").append(w).append('\t').append(c).append('\n') }
        pairs.forEach { (p, m) -> m.forEach { (w, c) -> append("p\t").append(p).append('\t').append(w).append('\t').append(c).append('\n') } }
    }

    fun import(s: String) {
        for (line in s.lineSequence()) {
            val f = line.split('\t')
            when {
                f.size == 3 && f[0] == "w" -> f[2].toIntOrNull()?.let { user[f[1]] = it }
                f.size == 4 && f[0] == "p" -> f[3].toIntOrNull()?.let { c -> pairs.getOrPut(f[1]) { HashMap() }[f[2]] = c }
            }
        }
    }

    companion object {
        const val MAX_USER = 4000
        const val MAX_WORD = 30
        private const val MIN_SCORE = 6.0

        private val CONTRACT = mapOf(
            "dont" to "don't", "cant" to "can't", "wont" to "won't", "didnt" to "didn't", "doesnt" to "doesn't", "isnt" to "isn't",
            "im" to "I'm", "ive" to "I've", "ill" to "I'll", "id" to "I'd", "thats" to "that's", "whats" to "what's", "lets" to "let's",
            "youre" to "you're", "theyre" to "they're", "wasnt" to "wasn't", "arent" to "aren't", "couldnt" to "couldn't", "shouldnt" to "shouldn't",
            "wouldnt" to "wouldn't", "havent" to "haven't", "hasnt" to "hasn't", "itll" to "it'll", "youll" to "you'll",
        )

        private val ROWS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

        /** QWERTY पर पास-पास के बटन */
        fun neighbors(a: Char, b: Char): Boolean {
            val ra = ROWS.indexOfFirst { a in it }
            val rb = ROWS.indexOfFirst { b in it }
            if (ra < 0 || rb < 0 || kotlin.math.abs(ra - rb) > 1) return false
            val xa = ROWS[ra].indexOf(a) + ra * 0.5
            val xb = ROWS[rb].indexOf(b) + rb * 0.5
            return kotlin.math.abs(xa - xb) <= 1.0
        }

        /** सबसे आम अंग्रेज़ी पहले, फिर रोमन Hinglish, फिर बाकी अंग्रेज़ी, फिर हिंदी (क्रम = सुझाव की प्राथमिकता) */
        fun mergeBase(en: List<String>, hinglish: List<String>, hindi: List<String>, top: Int = TOP_EN): List<String> =
            en.take(top) + hinglish + en.drop(top) + hindi

        const val TOP_EN = 600

        /** सूची वाली फ़ाइल पढ़ो (# = टिप्पणी) */
        fun parseList(s: String): List<String> = s.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
    }
}
