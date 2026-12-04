package com.dk.assistant

/**
 * 4 दिसंबर 2026 (मालिक: "पहले लोकल, फिर API" - फ़ाइल खोजने का सही क्रम).
 *
 * फ़ोन में रखी रिपो की copy (zip snapshot की path-list + content) में फ़ाइल खोजना - कोई GitHub API कॉल नहीं, कोई AI नहीं.
 * क्रम (एक कदम पर न मिले तभी अगला):
 *  1. सटीक नाम / सटीक रास्ता
 *  2. बड़े-छोटे अक्षर का फ़र्क हटाकर (MainActivity = mainactivity)
 *  3. `_`, `-`, `.` और खाली जगह का फ़र्क हटाकर (Main_Activity = main-activity = MainActivity)
 *  4. दूसरे एक्सटेंशन से (.kt / .java / .js / .ts / .jsx / .tsx …)
 *  5. नाम के हिस्से से fuzzy (मिलते-जुलते नाम; हर शब्द नाम में हो)
 *  6. फ़ाइल के अंदर के शब्द से (class / object / fun / function / def का नाम)
 * आगे के कदम (दूसरी branch, GitHub API, AI से पूछना, "नई बनेगी") बुलाने वाला तय करता है - यहाँ सिर्फ़ लोकल.
 * Pure Kotlin (JVM test: LocalFindTest).
 */
object LocalFind {
    enum class How(val hindi: String) {
        EXACT("सटीक नाम"),
        CASE("बड़े-छोटे अक्षर छोड़कर"),
        SEPARATOR("_ - और खाली जगह छोड़कर"),
        EXTENSION("दूसरे एक्सटेंशन से"),
        FUZZY("मिलते-जुलते नाम से"),
        CONTENT("फ़ाइल के अंदर के नाम से"),
    }

    data class Hit(val path: String, val how: How)

    /** [hits] खाली = लोकल copy में कहीं नहीं. [tried] = कौन-कौन से कदम आज़माए (स्क्रीन/रिपोर्ट के लिए) */
    data class Result(val query: String, val hits: List<Hit>, val tried: List<How>) {
        val found: Boolean get() = hits.isNotEmpty()
        val best: Hit? get() = hits.firstOrNull()
    }

    /** कोड वाली फ़ाइलों के आम एक्सटेंशन - कदम 4 में आपस में बदले जाते हैं */
    val CODE_EXTS = listOf("kt", "java", "kts", "js", "ts", "jsx", "tsx", "mjs", "cjs", "py", "dart", "go", "rs", "swift", "xml", "json", "gradle", "html", "css")

    private val SEP = Regex("[_\\-\\s.]+")

    fun name(p: String) = p.trim().trimEnd('/').substringAfterLast('/')
    fun ext(p: String): String = name(p).let { n -> if ('.' in n.drop(1)) n.substringAfterLast('.').lowercase() else "" }
    fun stem(p: String): String = name(p).let { n -> if ('.' in n.drop(1)) n.substringBeforeLast('.') else n }
    /** बड़े-छोटे अक्षर + `_ - . खाली जगह` हटाकर */
    fun squash(s: String) = s.lowercase().replace(SEP, "")

    /** नाम के शब्द: camelCase, `_`, `-`, खाली जगह से (MainActivity -> main, activity) */
    fun words(s: String): List<String> = s.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").lowercase()
        .split(SEP).map { it.trim() }.filter { it.length >= 2 }

    /**
     * @param paths रिपो की सारी फ़ाइलें (लोकल copy)
     * @param content path -> text (कदम 6 के लिए). null लौटे = वह फ़ाइल छोड़ो
     */
    fun find(query: String, paths: Collection<String>, content: ((String) -> String?)? = null, max: Int = 5): Result {
        val q = query.trim().trimStart('/').removePrefix("./")
        val tried = mutableListOf<How>()
        if (q.isBlank()) return Result(query, emptyList(), tried)
        val all = paths.distinct()
        val hasDir = '/' in q
        val qName = name(q); val qStem = stem(q); val qExt = ext(q)
        fun done(how: How, hits: List<String>): Result? =
            if (hits.isEmpty()) null else Result(query, hits.distinct().sortedBy { it.length }.take(max).map { Hit(it, how) }, tried)

        // 1. सटीक
        tried.add(How.EXACT)
        done(How.EXACT, all.filter { it == q || (!hasDir && name(it) == qName) || (hasDir && it.endsWith("/$q")) })?.let { return it }
        // 2. बड़े-छोटे अक्षर
        tried.add(How.CASE)
        done(How.CASE, all.filter { it.equals(q, true) || (!hasDir && name(it).equals(qName, true)) || (hasDir && it.lowercase().endsWith("/" + q.lowercase())) })?.let { return it }
        // 3. `_ - . खाली जगह` (एक्सटेंशन वही)
        tried.add(How.SEPARATOR)
        val qs = squash(qStem)
        if (qs.isNotEmpty()) done(How.SEPARATOR, all.filter { p ->
            ext(p) == qExt && squash(stem(p)) == qs && (!hasDir || squash(p.substringBeforeLast('/', "")).endsWith(squash(q.substringBeforeLast('/', ""))))
        })?.let { return it }
        // 4. दूसरा एक्सटेंशन (या बिना एक्सटेंशन का नाम)
        tried.add(How.EXTENSION)
        if (qs.isNotEmpty()) done(How.EXTENSION, all.filter { p ->
            squash(stem(p)) == qs && ext(p) != qExt && (qExt.isEmpty() || ext(p) in CODE_EXTS || qExt !in CODE_EXTS)
        })?.let { return it }
        // 5. fuzzy: पूरा दबा हुआ नाम नाम के अंदर, या नाम के सारे शब्द फ़ाइल के नाम में
        tried.add(How.FUZZY)
        val qw = words(qStem)
        if (qs.length >= 3) {
            val fz = all.filter { p ->
                val ps = squash(stem(p))
                (ps.contains(qs) || (ps.length >= 4 && qs.contains(ps))) || (qw.size >= 2 && qw.all { w -> ps.contains(w) })
            }.sortedWith(compareBy({ kotlin.math.abs(squash(stem(it)).length - qs.length) }, { it.length }))
            if (fz.isNotEmpty()) return Result(query, fz.take(max).map { Hit(it, How.FUZZY) }, tried)
        }
        // 6. अंदर के नाम से (class/object/fun/… के नाम) - सिर्फ़ कोड जैसी फ़ाइलों में
        tried.add(How.CONTENT)
        if (content != null && qStem.length >= 3) {
            val names = (listOf(qStem, pascal(qStem), camel(qStem))).filter { it.isNotBlank() }.distinct().map { Regex.escape(it) }
            val rx = Regex("\\b(class|object|interface|fun|function|def|enum|struct|const|let|var|val|type)\\s+(" + names.joinToString("|") + ")\\b", RegexOption.IGNORE_CASE)
            val hits = mutableListOf<String>()
            for (p in all) {
                if (hits.size >= max) break
                if (ext(p) !in CODE_EXTS) continue
                val t = try { content(p) } catch (_: Exception) { null } ?: continue
                if (rx.containsMatchIn(t)) hits.add(p)
            }
            done(How.CONTENT, hits)?.let { return it }
        }
        return Result(query, emptyList(), tried)
    }

    /** main_activity / main-activity -> MainActivity */
    fun pascal(s: String) = words(s).joinToString("") { it.replaceFirstChar { c -> c.uppercase() } }
    fun camel(s: String) = pascal(s).replaceFirstChar { it.lowercase() }

    /** AI को भेजने लायक छोटी लाइन (मिला = "Did you mean"; न मिला = नई फ़ाइल वाली साफ़ बात) */
    fun hint(r: Result): String = if (r.found)
        "\nDid you mean: " + r.hits.joinToString { it.path } + " (found locally by: ${r.best!!.how.name.lowercase()})"
    else "\nNot in the local copy of the repo (searched: exact, ignore-case, ignore _/-/space, other extensions, fuzzy name, class/function names). " +
        "Treat it as a NEW file: create it with write if the task needs it."

    /** स्क्रीन की छोटी लाइन */
    fun screen(r: Result): String = if (r.found) "✓ फ़ाइल मिली (${r.best!!.how.hindi}): " + r.best!!.path.substringAfterLast('/')
        else "📄 फ़ाइल नहीं मिली, नई बनेगी: " + name(r.query)
}
