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
    /** 2 जनवरी 2027 (मालिक: "कीबोर्ड टैप पर लैग"): [words] के छोटे अक्षर पहले से - हर बटन पर 11 हज़ार बार lowercase() नहीं */
    private val lower = ArrayList<String>()
    /** शब्दकोश बदला तो बढ़े ([fix] का पिछला जवाब तभी तक) */
    private var ver = 0
    private var fixWord: String? = null
    private var fixVer = -1
    private var fixOut: String? = null
    private val user = HashMap<String, Int>()
    private val pairs = HashMap<String, HashMap<String, Int>>()
    /**
     * 15 दिसंबर 2026 (मालिक: "लिख रहा है तो आगे का शब्द फटाफट आए - English और Hinglish दोनों"):
     * पहले से भरे अगले-शब्द (assets/kb/next_words.txt) - पिछला शब्द -> अगले (सबसे आम पहले). अपना सीखा इनसे ऊपर.
     */
    private val seed = HashMap<String, MutableList<String>>()
    /** देवनागरी पिछला शब्द -> उसका रोमन (Hinglish मोड में अधूरे रोमन को अगले-शब्द से पूरा करने के लिए) */
    private val seedRoman = HashMap<String, String>()

    /** अगले-शब्द जोड़ो (पहले से हों तो पीछे, दोहराव नहीं) */
    fun addSeed(prev: String, next: List<String>, roman: String? = null) {
        val k = prev.trim().lowercase()
        if (k.isEmpty()) return
        val l = seed.getOrPut(k) { ArrayList() }
        next.map { it.trim() }.filter { it.isNotEmpty() && it !in l }.forEach { l.add(it) }
        if (roman != null && roman != k) seedRoman[k] = roman.lowercase()
    }

    /** पिछले शब्द के बाद के पहले-से-भरे अगले शब्द (देवनागरी पिछला = उसके रोमन वाले) - रोमन में */
    fun seedNextRoman(prev: String?): List<String> {
        val k = prev?.trim()?.lowercase() ?: return emptyList()
        return seed[seedRoman[k] ?: k].orEmpty()
    }

    init { base.forEach { addBase(it) } }

    fun addBase(w: String) {
        val k = w.trim()
        if (k.isEmpty() || rank.containsKey(k.lowercase())) return
        rank[k.lowercase()] = words.size
        words.add(k)
        lower.add(k.lowercase())
        ver++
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
        // 2 जनवरी 2027: पहले मेल देखो, फिर score - पहले हर शब्द का score (lowercase + 2 lookup) बनता था, मेल हो या न हो
        for (i in words.indices) if (lower[i].startsWith(p)) add(words[i], score(words[i]))
        for (w in user.keys) if (w.lowercase().startsWith(p)) add(w, score(w))
        after?.forEach { (w, c) -> if (w.lowercase().startsWith(p)) add(w, score(w) + c * 120.0) }
        // 15 दिसंबर 2026: पहले से भरे अगले-शब्द ("how a" -> "are", "kya k" -> "kar") - अपने सीखे से नीचे, आम शब्दों से ऊपर
        prev?.lowercase()?.let { seed[it] }?.forEachIndexed { i, w -> add(w, score(w) + SEED_BOOST / (1 + i * 0.35)) }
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
        // 2 जनवरी 2027: एक ही बटन पर suggest + DkWords दोनों पूछते हैं - वही शब्द, शब्दकोश न बदला = पिछला जवाब
        if (word == fixWord && ver == fixVer) return fixOut
        return fixNow(word).also { fixWord = word; fixVer = ver; fixOut = it }
    }

    private fun fixNow(word: String): String? {
        val c = correction(word) ?: return null
        val l = word.lowercase()
        if (CONTRACT.containsKey(l) || l == "i") return c
        val completes = lower.any { it.length > l.length && it.startsWith(l) } || user.keys.any { it.length > l.length && it.startsWith(l) }
        return if (!completes || near(l, c.lowercase()) >= 1.5) c else null
    }

    /**
     * Hinglish (रोमन लिखते समय): [exact] = लिखे का देवनागरी (बीच में), फिर आम Hinglish शब्द जो इसी से शुरू (पूरा शब्द),
     * आख़िर में लिखा हुआ वैसा ही ("\"kya\""). [hinglish] क्रम-सूची, [toDev] = रोमन -> देवनागरी.
     */
    fun hinglish(roman: String, exact: List<String>, hinglish: List<String>, context: List<String> = emptyList(), toDev: (String) -> String): List<String> {
        val r = roman.lowercase()
        // 2 जनवरी 2027: पहले छाँटो (startsWith), फिर क्रम - हर बटन पर पूरा सीखा शब्दकोश sort नहीं
        fun ok(it: String) = it.length > r.length && it.startsWith(r) && it.all { ch -> ch in 'a'..'z' }
        val more = (user.entries.filter { ok(it.key) }.sortedByDescending { it.value }.map { it.key } + hinglish.filter { ok(it) })
            .map(toDev).filter { it !in exact }.distinct()
        // 15 दिसंबर 2026: पिछले शब्द के बाद आम अगला शब्द इसी से शुरू हो ("क्या" के बाद "k" -> "कर") = सबसे पहले
        val ctx = context.firstOrNull { it.length > r.length && it.startsWith(r) && it.all { ch -> ch in 'a'..'z' } }?.let(toDev)
        if (ctx != null) return (listOfNotNull(ctx, exact.firstOrNull()) + "\"$roman\"").distinct().take(3)
        return (listOfNotNull(exact.firstOrNull(), more.firstOrNull() ?: exact.getOrNull(1)) + "\"$roman\"").distinct().take(3)
    }

    /** अगला शब्द: पिछले के बाद आप क्या लिखते हैं */
    fun next(prev: String?, n: Int = 3): List<String> {
        val k = prev?.lowercase() ?: return emptyList()
        val mine = pairs[k]?.entries?.sortedByDescending { it.value }?.map { special(it.key) }.orEmpty()
        // 15 दिसंबर 2026: अपने सीखे के बाद पहले से भरे अगले-शब्द, ताकि नए फ़ोन पर भी तुरंत आए
        return (mine + seed[k].orEmpty().map { special(it) }).distinct().take(n)
    }

    /**
     * 15 दिसंबर 2026 (मालिक: "English में गलत लिखा तो सही शब्द सुझाए"): 2 अक्षर तक की गलती वाले जाने शब्द
     * (छूटा / ज़्यादा / बदला / उलटा - Damerau). सिर्फ़ सुझाव-पट्टी के लिए, स्पेस पर अपने-आप नहीं बदलता ([fix] वैसा ही).
     * पहला अक्षर वही, लंबाई +-2, कम दूरी + आम शब्द पहले.
     */
    fun close(word: String, n: Int = 2): List<String> {
        val l = word.lowercase()
        if (l.length < 3 || l.any { it !in 'a'..'z' && it != '\'' } || known(l)) return emptyList()
        val maxD = if (l.length >= 5) 2 else 1
        val cand = ArrayList<Pair<String, Double>>()
        fun consider(w: String) {
            val c = w.lowercase()
            if (c.isEmpty() || c[0] != l[0] || kotlin.math.abs(c.length - l.length) > maxD || c.any { it !in 'a'..'z' && it != '\'' }) return
            val d = dist(l, c, maxD)
            if (d in 1..maxD) cand += c to score(c) / (d * d)
        }
        for (i in words.indices) { val c = lower[i]; if (c.isNotEmpty() && c[0] == l[0]) consider(words[i]) }
        user.keys.forEach { if (!rank.containsKey(it)) consider(it) }
        return cand.sortedByDescending { it.second }.map { likeCase(word, special(it.first)) }.distinct().take(n)
    }

    /** Damerau-Levenshtein (उलटे पास वाले अक्षर = 1), [max] से ज़्यादा = max+1 */
    private fun dist(a: String, b: String, max: Int): Int {
        val n = a.length; val m = b.length
        var pp = IntArray(m + 1); var p = IntArray(m + 1) { it }; var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var best = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(p[j] + 1, cur[j - 1] + 1, p[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, pp[j - 2] + 1)
                cur[j] = v
                if (v < best) best = v
            }
            if (best > max) return max + 1
            val t = pp; pp = p; p = cur; cur = t
        }
        return p[m]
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
        ver++
        val p = prev?.trim()?.lowercase().orEmpty()
        if (p.isNotEmpty() && p.length <= MAX_WORD) pairs.getOrPut(p) { HashMap() }.let { it[w] = (it[w] ?: 0) + 1 }
        prune()
    }

    fun forget(word: String) {
        val w = word.lowercase()
        ver++
        user.remove(w)
        pairs.remove(w)
        pairs.values.forEach { it.remove(w) }
    }

    fun clear() { user.clear(); pairs.clear(); ver++ }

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
        ver++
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
        /** पहले से भरे अगले-शब्द का सबसे ऊपर वाला कितना आगे (आम शब्द ~ 1000/(क्रम+20)) */
        const val SEED_BOOST = 160.0

        /**
         * next_words.txt पढ़ो: "पिछला<TAB>अगला<TAB>अगला..." ; "# ---- Hinglish" के बाद वाली पंक्तियाँ = Hinglish (third = true).
         */
        fun parseSeed(s: String): List<Triple<String, List<String>, Boolean>> {
            var hi = false
            val out = ArrayList<Triple<String, List<String>, Boolean>>()
            for (raw in s.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                if (line.startsWith("#")) {
                    if (line.contains("Hinglish", ignoreCase = true) && line.startsWith("# ----")) hi = true
                    continue
                }
                val f = line.split('\t', ' ').map { it.trim() }.filter { it.isNotEmpty() }
                if (f.size >= 2) out += Triple(f[0].lowercase(), f.drop(1), hi)
            }
            return out
        }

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
