package com.dk.assistant

/**
 * 3 दिसंबर 2026 दोपहर 1 बजे (मालिक: "टेम्पलेट सिर्फ़ अवधि और लंबाई तय करे, ढाँचा हर बार नया; अनुभवी लेखक जैसी कहानी;
 * हिंदी + पूर्वी 80/20, नरेशन सिर्फ़ सरल हिंदी, हर पात्र की बोली एक जैसी; वर्तनी एक जैसी, उर्दू/अनजान अक्षर नहीं;
 * "दोबारा जाँचो" बटन हरा/लाल, लाल = "दोबारा लिखो" - सिर्फ़ गलत हिस्सा, अपने-आप फिर जाँच, 3 बार तक").
 * Pure logic = JUnit: StoryRecheckTest
 */
object StoryHuman {
    /** नियम 16 - [StoryCraft.system] में नियम 15 के बाद (पुराना [StoryPrompt.SYSTEM] वैसा ही) */
    val RULES = """
16. OWNER RULES FOR EVERY TEMPLATE (3 December 2026, 1 PM) - they OVERRIDE rules 1-15 wherever they differ; the USER STORY SETTINGS chosen in the form still win.
TEMPLATE = ONLY DURATION AND LENGTH: a chosen template / length pill decides only how long the story is. The STRUCTURE is new every time - never the same kind of opening, the same kind of turn or the same kind of ending as earlier stories (see EARLIER STORIES and THIS STORY'S OWN SHAPE).
WRITE LIKE AN EXPERIENCED WRITER telling what he has himself seen and heard - small true details of real people (a habit, a way of standing, what they keep in a pocket), never a machine template.
IN EVERY STORY: the very FIRST line is a sharp hook. At least one twist the viewer could not guess beforehand (its clue planted earlier). The villain is strong and his own words make the viewer angry; at the end he is punished or exposed in a scene that is SHOWN. Every character has a job in the plot - nobody is there only to cry or to watch. The timeline is clear: morning / evening / night and which day are always clear ("अगली सुबह", "तीसरे दिन शाम"), never confusing. The central object of the story (e.g. रोटी) stands for ONE meaning from start to end - its meaning never changes in the middle. No jumps - whatever happens is shown. The lesson is NEVER written separately (unless the USER SETTINGS turn the "Moral:" line ON) - it comes out of a scene or a dialogue. Narration very little and spread thinly across the story; show the feeling, never name it. Every dialogue a complete, short, natural sentence.
SPELLING: one spelling for each word through the WHOLE story (if "मज़दूरी", then "मज़दूरी" everywhere - never sometimes "मजदूरी"). Only Devanagari letters in a Hindi story - never an Urdu/Arabic letter (like "د") or any other script's letter, never a broken half word.
HINDI + EASTERN (when the form chooses it): ONLY THE TONE, NOT THE LANGUAGE (owner, 2:37 PM) - every sentence is simple spoken Hindi (Hindi words, Hindi grammar), the same light eastern tone in every part; narration ONLY in simple Hindi; the eastern feel only inside dialogue - mainly address words like "काका", "दादा", "अरे भैया" and the warm village rhythm; no Bhojpuri verbs or pronouns (बा, गइल, हमनी, रउआ); never a Marathi word. No character speaks pure Hindi in one place and heavy Bhojpuri in another - each character's way of speaking stays the same through the whole story, and each sounds a little different from the others.
""".trim()
}

/** वर्तनी: नुक़्ता वाले/बिना नुक़्ता वाले रूप एक जैसे, अनजान लिपि के अक्षर, टूटे शब्द */
object StorySpell {
    private val FOREIGN = Regex("[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFC\u0980-\u0DFF\uFFFD\u200B\u2060\uFEFF]")
    private val WORD = Regex("[\u0900-\u097F]+")
    /** क़ ख़ ग़ ज़ फ़ (एक अक्षर वाले रूप) -> अक्षर + ़ (ड़/ढ़ अलग अक्षर हैं - उन्हें नहीं छूते) */
    private val PRE = mapOf('\u0958' to "क\u093C", '\u0959' to "ख\u093C", '\u095A' to "ग\u093C", '\u095B' to "ज\u093C", '\u095E' to "फ\u093C")
    private val OPTIONAL = Regex("(?<=[कखगजफ])\u093C")
    /** जिनका नुक़्ता से मतलब बदलता है (राज/राज़, सजा/सज़ा, खाना/ख़ाना) - इन्हें एक नहीं करते */
    private val KEEP = setOf("राज", "सजा", "सजाया", "सजी", "सजे", "खाना", "खाने", "जरा", "गज", "फन", "बाग")
    private val BROKEN = listOf(
        Regex("(?<![\u0900-\u097F])[\u093C\u093E-\u094D\u0951-\u0957\u0962\u0963]"),   // शब्द मात्रा/हलंत से शुरू
        Regex("[\u0915-\u0939]\u094D(?![\u0900-\u097F\u200C\u200D])"),               // शब्द हलंत पर ख़त्म
        Regex("[\u093E-\u094C]{2,}"),                                                   // दो मात्राएँ साथ
    )

    fun foreign(text: String): List<String> = FOREIGN.findAll(text).map { it.value }.distinct().toList()
    fun strip(text: String): String = text.replace(FOREIGN, "")

    private fun decompose(s: String) = buildString { s.forEach { append(PRE[it] ?: it.toString()) } }
    private fun key(w: String) = OPTIONAL.replace(decompose(w), "")

    /** एक ही शब्द के दो रूप: key -> (रूप -> गिनती) */
    fun variants(text: String): Map<String, Map<String, Int>> {
        val m = HashMap<String, HashMap<String, Int>>()
        WORD.findAll(text).forEach { r ->
            val f = decompose(r.value); val k = key(f)
            if (k !in KEEP) m.getOrPut(k) { HashMap() }.merge(f, 1) { x, y -> x + y }
        }
        return m.filter { it.value.size > 1 }
    }

    /** सबसे ज़्यादा आया रूप (बराबर = नुक़्ता वाला) */
    private fun winner(forms: Map<String, Int>) = forms.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length }).first().key

    /** "मजदूरी / मज़दूरी" जैसे शब्द पूरी कहानी में एक जैसे (भाग वैसे ही, सिर्फ़ वर्तनी) */
    fun unify(parts: List<String>): List<String> {
        val v = variants(parts.joinToString("\n"))
        if (v.isEmpty()) return parts
        val win = v.mapValues { winner(it.value) }
        return parts.map { p -> WORD.replace(p) { r -> win[key(r.value)] ?: r.value } }
    }

    /** स्क्रीन के लिए: "मजदूरी / मज़दूरी" */
    fun mixed(text: String): List<String> = variants(text).values.map { it.keys.sortedBy { k -> k.length }.joinToString(" / ") }

    /** टूटे शब्द (आस-पास का टुकड़ा) */
    fun broken(text: String): List<String> = BROKEN.flatMap { rx ->
        rx.findAll(text).map { m -> text.substring((m.range.first - 6).coerceAtLeast(0), (m.range.last + 6).coerceAtMost(text.length - 1) + 1).trim() }.toList()
    }.distinct()
}

/** हिंदी + पूर्वी: नरेशन में पूर्वी नहीं, भारी भोजपुरी नहीं, हर पात्र की बोली एक जैसी, 80/20 के आस-पास */
object StoryDialect {
    val HEAVY = setOf("बा", "बाड़ऽ", "बाड़ू", "बाड़े", "बाड़", "बानी", "हमनी", "रउआ", "रउरा", "बाटे", "बाटी", "गइल", "भइल", "आइल", "कइल", "गइनी",
        "कहलस", "देखलस", "नइखे", "नइखी", "जाईं", "रहल", "तोहरा", "हमरा", "ओकरा", "लइका", "मेहरारू", "कवन")
    private val LIGHT = setOf("काहे", "काहें", "तनिक", "तनी", "हमार", "तोहार", "बबुआ", "माई", "भउजी", "दुआर", "ओसारा", "बड़का", "छोटका", "ई", "ऊ")
    private val ADDRESS = setOf("काका", "दादा", "भैया", "भइया", "बाबूजी", "बिटिया", "अम्मा", "काकी", "चाचा")
    private val PHRASES = listOf("का हो", "ना त", "चलो न", "अरे बाबू")
    private val SPLIT = Regex("""[\s,।॥!?.:;"“”'‘’()\[\]\-]+""")
    const val MIX_MIN = 8
    const val MIX_MAX = 45

    private fun words(l: String) = l.split(SPLIT).filter { it.isNotBlank() }
    fun heavy(line: String) = words(line).count { it in HEAVY }
    fun eastern(line: String): Boolean = words(line).any { it in HEAVY || it in LIGHT || it in ADDRESS } || PHRASES.any { line.contains(it) }

    private fun speaker(l: String): String? = StoryFix.spoken(l)?.let { l.trim().substringBefore(':').substringBefore('(').trim().takeIf { it.isNotBlank() } }
    private fun dialogue(text: String) = text.lines().mapNotNull { l -> speaker(l)?.let { it to StoryFix.spoken(l).orEmpty() } }

    /** नरेशन की लाइनें जिनमें पूर्वी शब्द (नाम वाले "रामू काका" नहीं गिनते) */
    fun narrationEast(text: String): List<String> = text.lines().filter { l ->
        StoryCraft.isNarration(l) && StoryCraft.stripNarr(l).let { t -> words(t).any { it in HEAVY || it in LIGHT } || PHRASES.any { t.contains(it) } }
    }.map { it.trim() }

    /** भारी भोजपुरी वाले संवाद (2+ भारी शब्द) */
    /** एक भी भारी भोजपुरी शब्द (बा, गइल, हमनी...) वाली संवाद लाइन - मिक्स/पूर्वी में "सिर्फ़ टोन" */
    fun bhojLines(text: String): List<String> = dialogue(text).filter { heavy(it.second) >= 1 }.map { "${it.first}: ${it.second}" }

    fun heavyLines(text: String): List<String> = dialogue(text).filter { heavy(it.second) >= 2 }.map { "${it.first}: ${it.second}" }

    /** पूर्वी लहजे वाले संवाद % (कम संवाद = null) */
    fun share(text: String): Int? {
        val d = dialogue(text)
        if (d.size < 10) return null
        return d.count { eastern(it.second) } * 100 / d.size
    }

    /** पात्र जो कहीं भारी भोजपुरी और कहीं बिलकुल सादी हिंदी बोले */
    fun drift(parts: List<String>): List<String> = dialogue(parts.joinToString("\n")).groupBy({ it.first }, { it.second }).filter { (_, ls) ->
        ls.any { heavy(it) >= 1 } && ls.count { !eastern(it) } >= 3 && ls.count { !eastern(it) } * 10 >= ls.size * 6
    }.keys.toList()
}

/** "दोबारा जाँचो" बटन: हरा/लाल, किस भाग को दोबारा लिखना है */
object StoryRecheck {
    /** लिखते वक़्त की जाँच के राउंड */
    const val MAX_ROUNDS = 3
    const val GREEN = 0xFF2E7D32.toInt()
    const val RED = 0xFFC62828.toInt()
    const val CHECK = "दोबारा जाँचो"
    const val WHOLE = "पूरी कहानी दोबारा जाँचो"
    const val REWRITE = "दोबारा लिखो"

    /** 3 दिसंबर 2026, 3:42 (मालिक): "दोबारा लिखो" एक बार दबाया = अपने-आप लिखो → पूरा भाग जाँचो → ✓, कम से कम इतने बार (या जितने भाग) */
    const val FIX_ROUNDS_MIN = 5
    fun fixRounds(parts: Int): Int = maxOf(FIX_ROUNDS_MIN, parts)

    /** 30 दिसंबर 2026 (मालिक: "दोबारा लिखो के बाद भी सही नहीं"): जाँच / सुधार की temperature (कहानी लिखना 0.9 ही) */
    const val AUDIT_TEMP = 0.3
    const val FIX_TEMP = 0.6
    /** एक भाग के सुधार की कोशिशें (हर नामंज़ूर कोशिश की वजह अगली में AI को) */
    const val FIX_TRIES = 3

    /** जाँच के "previous" में "#N ..." = भेजी गई N-वीं लाइन (हूबहू), ताकि merge उसी बात पर ✓/✗ लगाए */
    fun byId(previous: List<Pair<String, Boolean>>, sent: List<String>): List<Pair<String, Boolean>> = previous.map { (p, ok) ->
        val m = Regex("^#(\\d+)\\s*").find(p)
        val n = m?.groupValues?.get(1)?.toIntOrNull()
        (if (n != null && n in 1..sent.size) sent[n - 1] else if (m != null) p.substring(m.range.last + 1) else p) to ok
    }.filter { it.first.isNotBlank() }

    /** नामंज़ूर सुधार की वजह (AI के लिए अंग्रेज़ी) → यूज़र के लिए छोटा हिंदी */
    fun whyHindi(why: String): String = when {
        why.isBlank() -> ""
        why.contains("cut off") -> "AI का जवाब बीच में कट गया"
        why.contains("more than") -> "सुधरा भाग ${StoryVeteran.MAX_PART} शब्द से लंबा था"
        why.contains("cut short") -> "सुधरा भाग बहुत छोटा था"
        why.contains("Moral") -> "आख़िरी भाग का Moral गायब था"
        why.contains("whole story fell") -> "कहानी न्यूनतम शब्दों से छोटी हो जाती"
        else -> "AI ने खाली जवाब दिया"
    }

    /** एक गलती की लाइन (✗ बाकी / ✓ ठीक). [part] 0 = पूरी कहानी, [code] = code का नाप (AI नहीं) */
    data class Item(val part: Int, val text: String, val fixed: Boolean = false, val code: Boolean = false) {
        fun line() = (if (fixed) "✓ " else "✗ ") + (if (part > 0) "भाग $part" else "पूरी कहानी") + ": " + text
    }

    /** पहली जाँच की सूची: AI की हर गलती (कहाँ + क्या टूटा/क्या कमी) + code की हर असली गलती */
    fun items(problems: List<StoryAudit.Problem>, findings: List<Finding>): List<Item> {
        val a = problems.map { Item(it.part, (if (it.where.isNotBlank()) "(${it.where.take(40)}) " else "") + it.what.take(160) + (if (it.why.isNotBlank()) " — क्यों: " + it.why.take(100) else "")) }
        val b = findings.filter { it.bad }.map { Item(it.part, it.text.take(160), code = true) }
        val out = ArrayList<Item>()
        (a + b).forEach { x -> if (out.none { same(it, x) }) out.add(x) }
        return out
    }

    /** मिलान के लिए: अंक/चिह्न हटे, शुरू के 24 अक्षर (AI थोड़ा अलग लिखे तब भी वही गलती) */
    private fun norm(t: String) = t.replace(Regex("\\(.*?\\)|[0-9०-९]+|[^\\p{L}\\p{M}]+"), "").lowercase().take(24)
    fun similar(a: String, b: String): Boolean { val x = norm(a); val y = norm(b); return x.length >= 4 && y.length >= 4 && (x.startsWith(y.take(12)) || y.startsWith(x.take(12))) }
    private fun same(a: Item, b: Item) = a.part == b.part && a.code == b.code && similar(a.text, b.text)

    /**
     * दोबारा लिखने + दोबारा जाँचने के बाद सूची: जो ठीक हुआ उस पर उसी जगह ✓, नई गलती नीचे ✗.
     * [scope] = जाँचे गए भाग (null = पूरी कहानी जाँची), [previous] = AI का फ़ैसला (पुरानी बात, ठीक हुई?).
     */
    fun merge(old: List<Item>, fresh: List<Item>, previous: List<Pair<String, Boolean>>, scope: Set<Int>?): List<Item> {
        val out = old.map { o ->
            if (o.fixed || (scope != null && o.part !in scope)) o
            else if (o.code) {
                // code वाली पूरी-कहानी की गलती भाग की जाँच से नहीं नपती
                if (scope != null && o.part == 0) o else o.copy(fixed = fresh.none { same(it, o) })
            } else {
                val verdict = previous.firstOrNull { similar(it.first.substringAfter(": "), o.text) || similar(it.first, o.text) }?.second
                o.copy(fixed = verdict ?: if (scope != null && o.part == 0) false else fresh.none { same(it, o) })
            }
        }.toMutableList()
        fresh.forEach { f -> if (out.none { !it.fixed && same(it, f) }) out.add(f) }
        return out
    }

    fun open(items: List<Item>) = items.filter { !it.fixed }
    fun lightOf(items: List<Item>): Light = if (items.any { !it.fixed }) Light.RED else Light.GREEN

    /** अगला भाग (1..): पहले वह भाग जिसमें ✗ बचा हो; सिर्फ़ पूरी-कहानी वाली गलती बची = आख़िरी भाग. 0 = कुछ नहीं बचा */
    fun nextPart(items: List<Item>, total: Int): Int {
        val o = open(items)
        return o.map { it.part }.filter { it in 1..total }.minOrNull() ?: if (o.isNotEmpty() && total > 0) total else 0
    }

    /** भाग [k] को सुधारने के लिए बातें (उसकी अपनी + पूरी कहानी वाली, अगर और भाग में कुछ नहीं बचा) */
    fun forPart(items: List<Item>, k: Int, total: Int): List<Item> {
        val o = open(items)
        val own = o.filter { it.part == k }
        val whole = o.filter { it.part == 0 || it.part !in 1..total }
        return if (own.isNotEmpty() && o.any { it.part in 1..total && it.part != k }) own else own + whole
    }

    /** स्क्रीन पर पूरी सूची: ऊपर गिनती, फिर हर लाइन ✗/✓ */
    fun board(items: List<Item>): String {
        val ok = items.count { it.fixed }; val left = items.size - ok
        return (if (items.isEmpty()) StoryAudit.NONE else "✓ ठीक: $ok · ✗ बाकी: $left") + "\n\n" + items.joinToString("\n") { it.line() }
    }

    /** बटन के नीचे का छोटा सार (बाकी ✗ पहले) */
    fun brief(items: List<Item>, max: Int = 5): String {
        val o = open(items)
        val head = "✓ ${items.size - o.size} ठीक · ✗ ${o.size} बाकी"
        return head + "\n" + o.take(max).joinToString("\n") { it.line().take(110) } + if (o.size > max) "\n…और ${o.size - max}" else ""
    }

    enum class Light { NONE, GREEN, RED }

    /** code का नाप: [bad] = असली गलती (बटन लाल); बाकी सिर्फ़ जानकारी. [part] 0 = पूरी कहानी */
    data class Finding(val text: String, val bad: Boolean = false, val part: Int = 0)

    fun light(problems: List<StoryAudit.Problem>, findings: List<Finding>): Light =
        if (problems.isEmpty() && findings.none { it.bad }) Light.GREEN else Light.RED

    /** लाल बटन के नीचे छोटे में: कौन-सी गलती किस जगह */
    fun summary(problems: List<StoryAudit.Problem>, findings: List<Finding>, max: Int = 5): String {
        val a = problems.map { (if (it.part > 0) "भाग ${it.part}" else "पूरी कहानी") + (if (it.where.isNotBlank()) " (${it.where.take(30)})" else "") + ": " + it.what.take(70) }
        val b = findings.filter { it.bad }.map { (if (it.part > 0) "भाग ${it.part}: " else "") + it.text.take(80) }
        val all = (a + b).distinct()
        return all.take(max).joinToString("\n") { "• $it" } + if (all.size > max) "\n• …और ${all.size - max}" else ""
    }

    /** दोबारा लिखने वाले भाग (1..): भाग वाला बटन = वही भाग; पूरी कहानी = गलती वाले भाग (सबसे ज़्यादा गलती पहले), कोई जगह न हो = आख़िरी भाग */
    fun targets(which: Int, total: Int, problems: List<StoryAudit.Problem>, findings: List<Finding>): List<Int> {
        if (which >= 0) return listOf(which + 1)
        val hits = (problems.map { it.part } + findings.filter { it.bad }.map { it.part }).filter { it in 1..total }
        val t = hits.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(StoryAudit.MAX_PARTS)
        return t.ifEmpty { if (total > 0) listOf(total) else emptyList() }
    }

    /** भाग k के लिए गलतियों की सूची (उस भाग की + पूरी कहानी वाली) */
    fun problemsFor(k: Int, problems: List<StoryAudit.Problem>, findings: List<Finding>): List<String> =
        (problems.filter { it.part == k || it.part == 0 }.map { it.line() } + findings.filter { it.bad && (it.part == k || it.part == 0) }.map { it.text }).distinct()

    /** सिर्फ़ गलत भाग दोबारा लिखने की माँग (बाकी कहानी वैसी ही) */
    fun rewriteRequest(opts: StoryOptions, bible: StoryBible?, parts: List<String>, k: Int, problems: List<String>, min: Int, note: String = ""): String = buildString {
        append(opts.rules()).append("\n\n")
        if (bible != null) append(bible.brief()).append("\n\n")
        // 30 दिसंबर 2026 (मालिक: "दोबारा लिखो के बाद भी सही नहीं"): असली वजह - AI को सिर्फ़ पिछले भाग के आख़िरी 1500 अक्षर दिखते थे,
        // तो पूरी कहानी वाली गलती (दोहराव, पहले बोया सुराग, ट्विस्ट, विलेन का अंत, भावना) वह ठीक कर ही नहीं सकता था. अब पहले के सारे भाग
        // (जाँच जितने ही, 9000 अक्षर) और बाद के हर भाग की शुरुआत
        val before = parts.take(k - 1)
        if (before.isNotEmpty()) append("[भाग 1-${k - 1} - पहले के, वैसे ही रहेंगे]\n").append(before.joinToString("\n\n").takeLast(9000)).append("\n\n")
        append("[भाग $k - सिर्फ़ इसे दोबारा लिखना है]\n").append(parts[k - 1]).append("\n\n")
        parts.getOrNull(k)?.let { append("[भाग ${k + 1} - बाद का, वैसा ही रहेगा]\n").append(it.take(1200)).append("\n\n") }
        parts.drop(k + 1).forEachIndexed { i, p -> append("[भाग ${k + 2 + i} की शुरुआत - वैसा ही रहेगा]\n").append(p.take(400)).append("\n\n") }
        val have = StoryPlan.wordCount(parts[k - 1])
        append("The recheck found these problems. Rewrite ONLY part $k of ${parts.size} and fix EVERY one of them:\n")
        problems.forEach { append("- ").append(it).append('\n') }
        // 3 दिसंबर 2026, 3:42 (मालिक: "सच में ठीक करे, सिर्फ़ इधर-उधर न करे")
        append("Really FIX each problem at its place (change what is broken, add what is missing) - do not just reorder or reword the same sentences. Never bring in a new character, object, power or event that the earlier parts never set up. ")
        append("Keep everything that is already right: same events, names, facts and timeline; start and end at the same points so it joins the parts before and after. ")
        append("If a problem is a missing suspense, twist clue, emotion or payoff, write that actual moment in THIS part (dialogue + reaction), never a summary line. ")
        append(StoryRepeat.avoidNote(parts))
        // 30 दिसंबर 2026: पहले "कम से कम $have" (अक्सर 580+) और 660 पर नामंज़ूर = नया सीन जुड़ते ही सुधार फेंका जाता
        val slack = (StoryVeteran.total(parts) - min).coerceAtLeast(0)
        val lo = maxOf(have * 8 / 10, have - slack).coerceAtMost(StoryVeteran.MAX_PART - 40)
        append("Length: between $lo and ${StoryVeteran.MAX_PART} words (now $have) - if you add a scene, tighten weaker lines; the whole story must stay at least $min words. ")
        append("Same format (नरेशन: lines, \"नाम (संकेत): लाइन\" dialogue). One spelling for every word, only Devanagari letters in a Hindi story. ")
        append(opts.endNote(k, parts.size))
        if (note.isNotBlank()) append(" YOUR LAST TRY WAS REJECTED because $note. Fix that too.")
        append(" Output only the rewritten story text of part $k - no heading, no notes.")
    }
}
