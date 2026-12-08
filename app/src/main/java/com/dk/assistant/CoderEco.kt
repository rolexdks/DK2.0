package com.dk.assistant

import org.json.JSONObject

/**
 * 8 दिसंबर 2026 (मालिक: "DK कोडिंग एजेंट को तेज़, सस्ता (कम टोकन) और ग़लतियों से सुरक्षित बनाओ"):
 * "किफ़ायती मोड" (Settings → कोडिंग एजेंट). बंद = हर चीज़ पहले जैसी (पुराना रास्ता, कोई बदलाव नहीं).
 * यहाँ कोई AI कॉल नहीं - सब pure code (JVM test: CoderEcoTest).
 *
 *  - [budget]: एक request की सीमा 5 लाख की जगह 1.5 लाख अक्षर
 *  - [compact]: आख़िरी 4 संदेश पूरे; पुराने बड़े नतीजे और AI के पुराने लंबे जवाब (FILE वाला पूरा कोड) code से बने एक छोटे सार में
 *  - [outline]: बड़ी फ़ाइल (30 हज़ार अक्षर से बड़ी) पर पहले सिर्फ़ ढाँचा (class/fun + लाइन नंबर), फिर AI लाइन-रेंज माँगे
 *  - [CoderFind]: "कहाँ है" वाली खोज फ़ोन पर बिना AI (नाम के रूप, मिलता-जुलता नाम, फ़ाइल के अंदर का टेक्स्ट)
 *  - [CoderUsage] / [CallLog]: API का असली usage (input/output/cache hit) + हर कॉल का हिस्सा-दर-हिस्सा साइज़
 */
object CoderEco {
    /** Settings की चाबी - default चालू */
    const val PREF = "coder_eco"
    /** चलते काम का स्विच ([SevenRunner] काम शुरू होते ही Settings से भरता है). JVM tests में default बंद = पुराना रास्ता */
    @Volatile var on = false
    /** छोटा साफ़ काम (कम सोच + छोटा max_tokens) - [SevenTeam] तय करता है, CI fail होते ही false */
    @Volatile var small = false

    /** एक request की सीमा (पहले deepseek-v4 / Gemini = 5,00,000) */
    const val BUDGET = 150_000
    /** एक READ में एक फ़ाइल (पहले 1,25,000) */
    const val FILE_CHARS = 30_000
    /** एक जवाब के सारे READ मिलाकर */
    const val TURN_READ = 60_000
    /** इतने आख़िरी संदेश पूरे (पहले 8) */
    const val KEEP_LAST = 4
    /** इससे बड़ा पुराना नतीजा/जवाब = एक छोटा सार (पहले 12,500, और AI के जवाब कभी नहीं) */
    const val BIG_CHARS = 4_000
    /** एक काम में कोडर की कुल AI कॉल (पहले 45 + 8×30 = 285 तक). सीमा पर रुककर बताता है कहाँ तक हुआ - "आगे करो" से वहीं से */
    const val MAX_CALLS = 150
    /** छोटा काम = कम max_tokens */
    const val SMALL_MAX_TOKENS = 8_000
    /** ढाँचे (outline) की सीमा */
    const val OUTLINE_CHARS = 9_000
    /** एक लाइन-रेंज कितनी लंबी माँगने को कहें */
    const val RANGE_HINT = 400

    fun budget(b: Int, eco: Boolean = on): Int = if (eco) minOf(b, BUDGET) else b

    /** सिस्टम प्रॉम्प्ट में (हमेशा एक जैसा - cache के लायक) */
    const val SYSTEM_NOTE = "\n\nSAVING RULES (lean mode)\n" +
        "- A READ of a file bigger than $FILE_CHARS characters returns only its OUTLINE (classes / functions with line numbers). " +
        "Then READ only the line ranges you need (READ: path:120-400). One reply may read at most $TURN_READ characters in total.\n" +
        "- Do not READ or GREP the same thing twice: an unchanged file you already read is answered with \"ALREADY READ\" - use the earlier result.\n" +
        "- Old results are shortened to one line to save space; READ again only what you really need.\n" +
        "- LIKELY PLACES in the first message were found by code search on the phone - start there, verify by READ.\n"

    // ------------------------------------------------------------------ पुरानी बातचीत छोटी
    /**
     * पहला संदेश (काम) और आख़िरी [keepLast] संदेश जैसे के तैसे. उससे पुराने: [bigChars] से बड़े नतीजे (user) और AI के
     * लंबे जवाब (model) code से बने छोटे सार में (उसी जगह - एक बार छोटा हुआ तो फिर नहीं बदलता = cache का prefix टिका रहता है).
     */
    fun compact(msgs: MutableList<Pair<String, String>>, keepLast: Int = KEEP_LAST, bigChars: Int = BIG_CHARS) {
        for (i in 1 until (msgs.size - keepLast)) {
            val (role, text) = msgs[i]
            if (text.length <= bigChars || text.startsWith(EARLIER)) continue
            msgs[i] = role to if (role == "user") resultSummary(text) else replySummary(text)
        }
    }

    const val EARLIER = "(EARLIER "

    private val BEGIN = Regex("""^----- BEGIN (.+?) \(lines (\d+)-(\d+) of (\d+)\) -----""")
    private val SEARCH = Regex("""^=== SEARCH (.+?) \((\d+)\+?[^)]*\) ===""")

    /** टूल के पुराने नतीजे का सार (code से): कौन-सी फ़ाइल कितनी लाइन, खोज के कितने नतीजे किन फ़ाइलों में, क्या बदला */
    fun resultSummary(text: String): String {
        val out = ArrayList<String>()
        val lines = text.lines()
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            val b = BEGIN.find(l)
            val s = SEARCH.find(l)
            when {
                b != null -> out.add("read ${b.groupValues[1]} lines ${b.groupValues[2]}-${b.groupValues[3]} of ${b.groupValues[4]}")
                l.startsWith("----- ") && l.contains(" OUTLINE ") -> out.add("outline of " + l.removePrefix("----- ").substringBefore(" OUTLINE "))
                l.startsWith("----- ") && l.contains("NOT FOUND") -> out.add(l.removePrefix("----- ").removeSuffix(" -----").take(120))
                s != null -> {
                    val hitFiles = LinkedHashSet<String>()
                    var j = i + 1
                    while (j < lines.size && !lines[j].startsWith("=== ") && !lines[j].startsWith("----- ")) {
                        lines[j].substringBefore(':').takeIf { it.contains('/') || it.contains('.') }?.let { hitFiles.add(it) }; j++
                    }
                    out.add("search ${s.groupValues[1].take(60)}: ${s.groupValues[2]} hits" +
                        if (hitFiles.isNotEmpty()) " in " + hitFiles.take(6).joinToString(", ") { it.substringAfterLast('/') } + if (hitFiles.size > 6) " +${hitFiles.size - 6}" else "" else "")
                }
                l.startsWith("=== FILES") -> out.add("listed " + l.removePrefix("=== FILES ").removeSuffix(" ===").take(80))
                l.startsWith("OK ") || l.startsWith("FAILED ") || l.startsWith("REFUSED ") -> out.add(l.take(160))
                l.startsWith("CHECK: clean") -> out.add("CHECK clean")
                l.startsWith("CHECK FOUND PROBLEMS") -> out.add("CHECK found problems: " + lines.drop(i + 1).takeWhile { it.startsWith("- ") }.take(3).joinToString(" | ") { it.removePrefix("- ").take(100) })
                l.startsWith("YOUR DIFF") -> out.add("your diff was shown")
                l.startsWith("CI / ") || l.startsWith("BUILD") || l.startsWith("CI FAILED") || l.startsWith("TEST/BUILD FAILED") -> out.add(l.take(120))
            }
            i++
        }
        val body = out.distinct().take(25).joinToString("; ").ifBlank { "a long result (" + text.length + " chars): " + text.lineSequence().firstOrNull().orEmpty().take(120) }
        return "${EARLIER}RESULT - shortened by code to save space: $body. READ again only what you really need.)"
    }

    /** AI के पुराने लंबे जवाब का सार: कमांड बचें, FILE / FIND / REPLACE का पूरा कोड नहीं - सिर्फ़ कितनी लाइनें */
    fun replySummary(text: String): String {
        val out = ArrayList<String>()
        val lines = text.lines()
        var i = 0
        var file = ""
        var pairs = 0
        fun flush() {
            if (file.isNotEmpty() && pairs > 0) out.add("FILE $file: $pairs FIND/REPLACE edit(s)")
            file = ""
            pairs = 0
        }
        while (i < lines.size) {
            val t = lines[i].trim()
            when {
                t.startsWith("FILE:") -> { flush(); file = t.removePrefix("FILE:").trim() }
                t == "<<<FIND" -> { pairs++; i = skipTo(lines, i, "FIND>>>") }
                t == "<<<REPLACE" -> i = skipTo(lines, i, "REPLACE>>>")
                t == "<<<FILE" -> { val end = skipTo(lines, i, "FILE>>>"); out.add("FILE $file: full content (${end - i - 1} lines)"); file = ""; pairs = 0; i = end }
                t.startsWith("READ:") || t.startsWith("GREP:") || t.startsWith("LIST:") || t.startsWith("DELETE:") -> { flush(); out.add(t.take(160)) }
                t == "CHECK" -> { flush(); out.add("CHECK") }
                t.startsWith("DONE:") -> { flush(); out.add(t.take(120)) }
            }
            i++
        }
        flush()
        val body = out.take(30).joinToString("; ").ifBlank { lines.firstOrNull { it.isNotBlank() }.orEmpty().take(200) }
        return "${EARLIER}YOUR REPLY - shortened by code: $body)"
    }

    private fun skipTo(lines: List<String>, from: Int, end: String): Int {
        var j = from + 1
        while (j < lines.size && lines[j].trim() != end) j++
        return j.coerceAtMost(lines.size - 1)
    }

    // ------------------------------------------------------------------ बड़ी फ़ाइल का ढाँचा
    private val DECL = Regex("""^\s*(?:(?:private|internal|public|protected|override|open|abstract|data|sealed|inline|suspend|enum|annotation|inner|companion|const|operator|infix|static|final|export|async|default)\s+)*(class|object|interface|fun|def|function|enum)\b\s*[\w<>.`]*""")
    private val CODE = setOf("kt", "kts", "java", "js", "ts", "tsx", "jsx", "py", "go", "rs", "swift", "dart", "c", "cpp", "h", "cs", "php", "rb")

    fun isCode(path: String) = path.substringAfterLast('.', "").lowercase() in CODE

    /** फ़ाइल [FILE_CHARS] से बड़ी और पूरी माँगी गई = ढाँचा देना है? (कोड फ़ाइल ही; बाकी पहले जैसी कटकर) */
    fun wantsOutline(path: String, content: String, from: Int?): Boolean = from == null && content.length > FILE_CHARS && isCode(path)

    /** "----- path OUTLINE (N lines, M chars) -----" + हर class/fun की लाइन + कैसे रेंज माँगें */
    fun outline(path: String, content: String): String {
        val lines = content.split("\n")
        val sb = StringBuilder("----- $path OUTLINE (${lines.size} lines, ${content.length} chars - too big for one READ) -----\n")
        var cut = false
        for ((i, l) in lines.withIndex()) {
            if (!DECL.containsMatchIn(l)) continue
            val t = l.trimEnd().take(150)
            val row = "${i + 1}| $t\n"
            if (sb.length + row.length > OUTLINE_CHARS) { cut = true; break }
            sb.append(row)
        }
        if (cut) sb.append("(outline cut - GREP inside this file for more names)\n")
        sb.append("Now READ only the ranges you need, e.g. READ: $path:1-$RANGE_HINT (about $RANGE_HINT lines each).\n----- END $path -----")
        return sb.toString()
    }

    /** एक फ़ाइल के पढ़े हिस्से की पहचान (वही फ़ाइल, वही रेंज, content बदला नहीं = दोबारा पूरा नहीं भेजना) */
    fun readKey(path: String, content: String, from: Int?, to: Int?): String = "$path|${from ?: 0}-${to ?: 0}|${content.length}|${content.hashCode()}"

    /** पहले वाला नतीजा अभी भी बातचीत में पूरा दिख रहा है? (छोटा नहीं हुआ) */
    fun stillVisible(msgs: List<Pair<String, String>>, marker: String): Boolean =
        msgs.any { (r, t) -> r == "user" && !t.startsWith(EARLIER) && t.contains(marker) }

    fun alreadyRead(path: String, from: Int?, to: Int?): String =
        "----- $path${if (from != null) " (lines $from-$to)" else ""} ALREADY READ in an earlier result above and UNCHANGED since - use that result, do not read it again -----"

    fun alreadySearched(pattern: String): String =
        "=== SEARCH $pattern ALREADY DONE above with the same result - use that result, do not search it again ==="

    fun readCapped(path: String): String =
        "----- $path NOT READ NOW: this reply already read $TURN_READ characters - READ it in your next reply (or only a line range) -----"

    // ------------------------------------------------------------------ कोडर की छोटी याद ("आगे करो" के लिए)
    /** कौन-सी फ़ाइल पढ़ी (लाइनें), क्या बदला, क्या fail हुआ - पूरी बातचीत नहीं. 4,000 अक्षर तक */
    fun memoryText(read: Map<String, String>, changed: Map<String, String>, failed: List<String>): String {
        val sb = StringBuilder()
        if (read.isNotEmpty()) sb.append("READ BEFORE: ").append(read.entries.take(30).joinToString("; ") { "${it.key} (${it.value})" }).append('\n')
        if (changed.isNotEmpty()) sb.append("CHANGED BEFORE: ").append(changed.entries.take(30).joinToString("; ") { "${it.key}: ${it.value.take(80)}" }).append('\n')
        if (failed.isNotEmpty()) sb.append("FAILED BEFORE: ").append(failed.takeLast(4).joinToString(" | ") { it.take(160) }).append('\n')
        return sb.toString().take(4_000)
    }

    /** CI के नतीजे का अगला पूछना: पहला मिनट 8 सेकंड, फिर 3 मिनट तक 15, फिर 30 (पहले हमेशा 12) */
    fun pollMs(elapsedMs: Long): Long = when {
        elapsedMs < 60_000 -> 8_000
        elapsedMs < 180_000 -> 15_000
        else -> 30_000
    }

    /** छोटा साफ़ काम? (कम सोच / कम max_tokens). बग, बड़ा spec, कई फ़ाइलें = नहीं */
    fun smallTask(task: String, area: List<String>, acceptance: List<String>, bug: Boolean): Boolean =
        !bug && task.length <= 400 && area.size in 1..2 && acceptance.size <= 3

    /** JSON दोबारा माँगना: पूरी request नहीं, सिर्फ़ ग़लत जवाब + छोटा आदेश */
    fun jsonRetry(bad: String): List<Pair<String, String>> = listOf("user" to
        ("Your previous reply was not valid JSON. Here it is:\n" + bad.take(6_000) +
            "\n\nReply ONLY that answer again as valid JSON in the required format - nothing else."))
}

/** API के जवाब का असली usage (input / output / cache hit टोकन) - हर provider के नाम से */
object CoderUsage {
    data class U(val input: Int, val output: Int, val cacheHit: Int)

    @Volatile var last: U? = null; private set
    @Volatile var seq: Long = 0; private set

    fun record(u: U?) {
        if (u == null) return
        last = u
        seq++
    }

    /** OpenAI जैसा: usage.prompt_tokens / completion_tokens; cache = prompt_cache_hit_tokens (DeepSeek) या prompt_tokens_details.cached_tokens */
    fun openAi(o: JSONObject?): U? {
        val u = o?.optJSONObject("usage") ?: return null
        val inp = u.optInt("prompt_tokens", -1)
        if (inp < 0) return null
        val hit = when {
            u.has("prompt_cache_hit_tokens") -> u.optInt("prompt_cache_hit_tokens")
            u.optJSONObject("prompt_tokens_details")?.has("cached_tokens") == true -> u.optJSONObject("prompt_tokens_details")!!.optInt("cached_tokens")
            u.has("cached_tokens") -> u.optInt("cached_tokens")
            else -> -1
        }
        return U(inp, u.optInt("completion_tokens"), hit)
    }

    /** Gemini: usageMetadata.promptTokenCount / candidatesTokenCount (+ thoughtsTokenCount) / cachedContentTokenCount */
    fun gemini(o: JSONObject?): U? {
        val u = o?.optJSONObject("usageMetadata") ?: return null
        val inp = u.optInt("promptTokenCount", -1)
        if (inp < 0) return null
        return U(inp, u.optInt("candidatesTokenCount") + u.optInt("thoughtsTokenCount"), if (u.has("cachedContentTokenCount")) u.optInt("cachedContentTokenCount") else -1)
    }

    fun logLine(model: String, u: U): String = "TokAudit usage $model: in=${u.input} out=${u.output} cacheHit=" + if (u.cacheHit < 0) "?" else u.cacheHit.toString()

    /** एक संदेश का नाम (सबसे बड़ा हिस्सा बताने को) */
    fun label(text: String): String = when {
        text.startsWith(CoderEco.EARLIER) -> "पुराना सार"
        text.contains("FILE LIST (") -> "पूरी फ़ाइल-सूची"
        text.contains("REPO MAP") -> "REPO MAP"
        text.contains("REAL DIFF") || text.contains("YOUR DIFF") -> "diff"
        text.contains("----- BEGIN ") -> "READ " + text.substringAfter("----- BEGIN ").substringBefore(" (").substringAfterLast('/').take(40)
        text.contains(" OUTLINE (") -> "ढाँचा"
        text.contains("=== SEARCH") -> "खोज का नतीजा"
        text.contains("FAILED") || text.contains("error:") -> "fail log"
        else -> "संदेश"
    }
}

/** एक काम की हर AI कॉल: कौन, कितना भेजा, सबसे बड़ा हिस्सा, असली usage. अंत में तालिका (चैट + काम-कॉपी) */
class CallLog {
    data class Row(val n: Int, val agent: String, val chars: Int, val biggest: String, val biggestChars: Int, val u: CoderUsage.U?)

    val rows = ArrayList<Row>()
    val calls get() = rows.size

    fun add(agent: String, chars: Int, parts: List<Pair<String, Int>>, u: CoderUsage.U?) {
        val big = parts.maxByOrNull { it.second }
        rows.add(Row(rows.size + 1, agent, chars, big?.first.orEmpty(), big?.second ?: 0, u))
    }

    /** टोकन: असली (usage) हो तो वही, वरना ≈ अक्षर/3 */
    fun tokens(r: Row): Int = r.u?.input ?: (r.chars / 3)

    fun total(): Int = rows.sumOf { tokens(it) }
    fun avg(): Int = if (rows.isEmpty()) 0 else total() / rows.size
    fun cacheHit(): Int = rows.sumOf { (it.u?.cacheHit ?: 0).coerceAtLeast(0) }
    /** usage तो आया पर किसी कॉल में cache hit नहीं / provider बताता ही नहीं */
    fun cacheUnknown(): Boolean = rows.none { (it.u?.cacheHit ?: -1) >= 0 }

    /** चैट + काम-कॉपी के लिए तालिका (Markdown). ज़्यादा कॉल = पहली 40 + आख़िरी 10 */
    fun table(): String {
        if (rows.isEmpty()) return ""
        val real = rows.any { it.u != null }
        val sb = StringBuilder("📊 इस काम की AI कॉल: ${rows.size} • कुल भेजे ${fmt(total())} टोकन • औसत ${fmt(avg())}/कॉल" +
            (if (real) "" else " (≈ अक्षर/3 — provider ने असली गिनती नहीं भेजी)") +
            (if (real && !cacheUnknown()) " • cache hit ${fmt(cacheHit())}" else if (real) " • cache hit: provider नहीं बताता" else "") + "\n\n")
        sb.append("| # | एजेंट | भेजे टोकन | cache | सबसे बड़ा हिस्सा |\n|---|---|---|---|---|\n")
        val show = if (rows.size <= 50) rows else rows.take(40) + rows.takeLast(10)
        var gap = rows.size > 50
        for (r in show) {
            if (gap && r.n > 40) { sb.append("| … | ${rows.size - 50} कॉल और | | | |\n"); gap = false }
            sb.append("| ${r.n} | ${r.agent} | ${if (r.u != null) fmt(r.u.input) else "≈" + fmt(r.chars / 3)} | " +
                (if (r.u == null || r.u.cacheHit < 0) "–" else fmt(r.u.cacheHit)) + " | ${r.biggest} (≈${fmt(r.biggestChars / 3)}) |\n")
        }
        return sb.toString().trim()
    }

    private fun fmt(n: Int): String = if (n >= 1000) String.format(java.util.Locale.US, "%.1fk", n / 1000.0) else n.toString()
}

/**
 * "कहाँ है" वाली खोज फ़ोन पर, बिना AI: काम के शब्द → नाम के सारे रूप (CamelCase / snake_case / छोटे-बड़े अक्षर),
 * फ़ाइल का नाम, मिलता-जुलता नाम (1-2 अक्षर का फ़र्क), फ़ाइल के अंदर का टेक्स्ट. सबसे मिलती 10-20 फ़ाइलें + उनकी सबसे काम की लाइनें.
 */
object CoderFind {
    data class Pick(val path: String, val score: Int, val lines: List<Pair<Int, String>>)

    const val MAX = 20
    const val HINT_CHARS = 9_000
    const val MAP_CHARS = 9_000

    private val STOP = setOf(
        "the", "and", "for", "with", "this", "that", "from", "into", "when", "then", "than", "make", "made", "add", "fix", "bug", "new", "old",
        "code", "file", "files", "app", "please", "not", "all", "any", "only", "also", "use", "used", "using", "show", "set", "get", "put",
        "karo", "kardo", "kar", "karna", "karke", "hai", "hain", "mein", "main", "aur", "nahi", "nahin", "wala", "wali", "wale", "bhi", "jab", "kya",
        "kaise", "kyun", "ek", "do", "teen", "sab", "sabhi", "jaise", "agar", "toh", "phir", "abhi", "kuch", "par", "pe", "se", "ko", "ka", "ki", "ke",
        "dk", "agent", "coding", "coder", "task", "work", "feature", "change", "remove", "delete", "button", "screen", "setting", "settings", "test", "tests",
    )
    private val WORD = Regex("""[A-Za-z][A-Za-z0-9_]{2,}""")
    private val FILE_NAME = Regex("""[\w-]+\.(?:kt|kts|java|xml|js|ts|py|json|md|yml|yaml|gradle)""")

    /** काम से खोज के शब्द (नाम, उद्धरण, CamelCase/snake_case, फ़ाइल-नाम) - छोटे/आम शब्द नहीं */
    fun terms(task: String): List<String> {
        val out = LinkedHashSet<String>()
        FILE_NAME.findAll(task).forEach { out.add(it.value.substringBeforeLast('.')) }
        RemovalImpact.terms(task).forEach { out.add(it) }
        WORD.findAll(task).map { it.value }.filter { it.lowercase() !in STOP && it.length >= 3 }.forEach { out.add(it) }
        return out.filter { it.length >= 3 }.take(12)
    }

    /** एक शब्द के रूप: EdgeGlow ↔ edge_glow ↔ edgeGlow ↔ edgeglow ↔ EDGE_GLOW */
    fun variants(t: String): Set<String> {
        val parts = t.split('_', '-', ' ').filter { it.isNotEmpty() }
            .flatMap { p -> p.split(Regex("(?<=[a-z0-9])(?=[A-Z])")) }.map { it.lowercase() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return setOf(t.lowercase())
        val camel = parts.first() + parts.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) }
        return linkedSetOf(t.lowercase(), parts.joinToString(""), parts.joinToString("_"), camel.lowercase())
    }

    /** दो शब्दों में अक्षरों का फ़र्क (मिलता-जुलता नाम) - छोटे शब्दों पर जल्दी */
    fun near(a: String, b: String, max: Int = 2): Boolean {
        if (kotlin.math.abs(a.length - b.length) > max) return false
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var best = cur[0]
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                best = minOf(best, cur[j])
            }
            if (best > max) return false
            System.arraycopy(cur, 0, prev, 0, cur.size)
        }
        return prev[b.length] <= max
    }

    /** सबसे मिलती फ़ाइलें. कोई शब्द नहीं / कुछ नहीं मिला = खाली (तब पुराना पूरा नक्शा) */
    fun find(ws: Map<String, String>, task: String, max: Int = MAX): List<Pick> {
        val ts = terms(task)
        if (ts.isEmpty()) return emptyList()
        val forms = ts.associateWith { variants(it) }
        val picks = ArrayList<Pick>()
        for ((p, src) in ws) {
            val base = p.substringAfterLast('/').substringBeforeLast('.').lowercase()
            val baseFlat = base.replace("_", "").replace("-", "")
            val low = src.lowercase()
            var score = 0
            var matched = 0
            val hitLines = ArrayList<Pair<Int, String>>()
            for ((_, vs) in forms) {
                var s = 0
                for (v in vs) {
                    val vf = v.replace("_", "")
                    if (baseFlat == vf) s += 30 else if (baseFlat.contains(vf) && vf.length >= 4) s += 14
                    else if (vf.length >= 5 && near(baseFlat, vf)) s += 8
                    if (p.lowercase().contains(v) && s == 0) s += 4
                }
                val v0 = vs.firstOrNull { low.contains(it) }
                if (v0 != null) {
                    var n = 0; var at = low.indexOf(v0)
                    while (at >= 0 && n < 12) { n++; at = low.indexOf(v0, at + v0.length) }
                    s += n
                }
                if (s > 0) { matched++; score += s }
            }
            if (score == 0) continue
            score += (matched - 1).coerceAtLeast(0) * 6
            if (p.contains("/test/")) score /= 2
            // सबसे काम की लाइनें (जहाँ ज़्यादा शब्द मिले)
            val all = forms.values.flatten().filter { it.length >= 3 }
            src.lineSequence().forEachIndexed { i, l ->
                if (hitLines.size >= 4) return@forEachIndexed
                val ll = l.lowercase()
                if (all.any { ll.contains(it) }) hitLines.add(i + 1 to l.trim().take(160))
            }
            picks.add(Pick(p, score, hitLines))
        }
        return picks.sortedWith(compareByDescending<Pick> { it.score }.thenBy { it.path }).take(max)
    }

    /** firstOrder / प्रॉम्प्ट इंजीनियर के लिए: मिली फ़ाइलें + लाइनें */
    fun hints(picks: List<Pick>, ws: Map<String, String>, maxChars: Int = HINT_CHARS): String {
        if (picks.isEmpty()) return ""
        val sb = StringBuilder("LIKELY PLACES (found by code search on the phone, no AI - verify by READ):\n")
        for (k in picks) {
            val n = ws[k.path]?.count { it == '\n' }?.plus(1) ?: 0
            val block = "${k.path} ($n lines)\n" + k.lines.joinToString("") { (ln, t) -> "  $ln: $t\n" }
            if (sb.length + block.length > maxChars) break
            sb.append(block)
        }
        return sb.toString()
    }

    /** सिर्फ़ मिली फ़ाइलों का नक्शा (पूरे रिपो का नहीं) */
    fun smallMap(ws: Map<String, String>, picks: List<Pick>, maxChars: Int = MAP_CHARS): String =
        SevenPlus.RepoMap.build(picks.mapNotNull { k -> ws[k.path]?.let { k.path to it } }.toMap(), maxChars)
}
