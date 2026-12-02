package com.dk.assistant

/**
 * 2 दिसंबर 2026 (मालिक: "कोई फ़ीचर हटाना हो तो पहले पता चले कहाँ-कहाँ असर"): हटाने से पहले code से असर की सूची -
 * कोड, res (layout/drawable/menu), Manifest, strings/अनुवाद, tests में कहाँ-कहाँ इस्तेमाल. AI को खोज के चक्कर नहीं लगाने पड़ते.
 * हटाने के बाद: हटाई फ़ाइल का नाम कहीं और अब भी इस्तेमाल = push से पहले पक्की गलती ([dangling]).
 * backup branch पहले से हर काम की शुरुआत में बनती है (गिट: backup). JUnit: RemovalImpactDec2Test
 */
object RemovalImpact {
    enum class Where(val hi: String) { CODE("कोड"), RES("res (layout/drawable/menu)"), MANIFEST("Manifest"), STRINGS("strings / अनुवाद"), TESTS("tests"), OTHER("बाकी") }

    data class Hit(val path: String, val line: Int, val text: String, val where: Where, val term: String)

    const val MAX_HITS = 60
    private const val MIN_TERM = 4

    fun where(p: String): Where {
        val n = p.substringAfterLast('/')
        return when {
            p.contains("/src/test/") || p.contains("/src/androidTest/") || p.startsWith("test/") || p.startsWith("tests/") || n.startsWith("test_") -> Where.TESTS
            n == "AndroidManifest.xml" -> Where.MANIFEST
            n.startsWith("strings") || n.endsWith(".tsv") || p.contains("/values") && n.endsWith(".xml") -> Where.STRINGS
            p.contains("/res/") -> Where.RES
            n.substringAfterLast('.', "") in setOf("kt", "java", "js", "ts", "tsx", "jsx", "py", "dart", "html", "css") -> Where.CODE
            else -> Where.OTHER
        }
    }

    private val DECL = Regex("""(?m)^(?:\s{0,4})(?:public |internal |private |protected |abstract |open |data |sealed |enum |final |static |annotation |fun )*(?:class|object|interface)\s+([A-Za-z_]\w*)""")

    /** फ़ाइल के ऊपरी नाम (class/object/interface) + res फ़ाइल = R.<type>.<नाम> */
    fun names(path: String, content: String?): Set<String> {
        val out = linkedSetOf<String>()
        val n = path.substringAfterLast('/')
        val base = n.substringBefore('.')
        val res = Regex("""/res/(layout|drawable|menu|raw|xml|anim|mipmap|font|color)[^/]*/""").find(path)
        if (res != null) { out.add("R.${res.groupValues[1]}.$base"); out.add("@${res.groupValues[1]}/$base") }
        if (content != null && (n.endsWith(".kt") || n.endsWith(".java"))) DECL.findAll(content).forEach { out.add(it.groupValues[1]) }
        if (n.endsWith(".kt") || n.endsWith(".java")) out.add(base)
        return out.filter { it.length >= MIN_TERM }.toSet()
    }

    private val IDENT = Regex("""\b([A-Z][a-z0-9]+(?:[A-Z][A-Za-z0-9]*)+|[a-z]+(?:_[a-z0-9]+)+|[a-z]+[A-Z][A-Za-z0-9]*)\b""")
    private val QUOTED = Regex("""["“'`]([^"”'`\n]{4,60})["”'`]""")

    /** काम के शब्दों में से code वाले नाम (CamelCase, snake_case, "उद्धरण में") */
    fun terms(task: String): List<String> =
        (QUOTED.findAll(task).map { it.groupValues[1].trim() } + IDENT.findAll(task).map { it.groupValues[1] })
            .filter { it.length >= MIN_TERM }.distinct().take(8).toList()

    private fun rx(t: String) = Regex("""(?<![A-Za-z0-9_])""" + Regex.escape(t) + """(?![A-Za-z0-9_])""")

    fun find(ws: Map<String, String>, terms: Collection<String>, skip: Set<String> = emptySet(), max: Int = MAX_HITS): List<Hit> {
        val out = mutableListOf<Hit>()
        val rs = terms.associateWith { rx(it) }
        for ((p, c) in ws) {
            if (p in skip) continue
            if (rs.keys.none { c.contains(it) }) continue
            c.lineSequence().forEachIndexed { i, l ->
                for ((t, r) in rs) if (l.contains(t) && r.containsMatchIn(l)) { out.add(Hit(p, i + 1, l.trim().take(140), where(p), t)); break }
            }
            if (out.size >= max) break
        }
        return out.take(max)
    }

    /** स्क्रीन / AI के लिए: जगह के हिसाब से */
    fun report(hits: List<Hit>): String = if (hits.isEmpty()) "" else Where.values().mapNotNull { w ->
        val h = hits.filter { it.where == w }
        if (h.isEmpty()) null else "${w.hi} (${h.size}):\n" + h.take(12).joinToString("\n") { "  ${it.path}:${it.line} — ${it.text}" }
    }.joinToString("\n")

    /** हटाई फ़ाइलें (path -> पुराना content) जिनके नाम बाकी रिपो में अब भी इस्तेमाल हो रहे हैं */
    fun dangling(deleted: Map<String, String?>, ws: Map<String, String>): List<String> {
        val out = mutableListOf<String>()
        for ((p, old) in deleted) {
            val n = names(p, old)
            if (n.isEmpty()) continue
            find(ws, n, skip = deleted.keys, max = 5).forEach { h ->
                out.add("$p was DELETED but \"${h.term}\" is still used in ${h.path}:${h.line} (${h.text.take(80)}) — remove that use too, or keep the file")
            }
        }
        return out.distinct().take(20)
    }
}
