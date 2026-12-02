package com.dk.assistant

import org.json.JSONObject

/**
 * 2 दिसंबर 2026 (मालिक: "ऑडिट के लिए हर चीज़ AI से नहीं"): पूरे रिपो की जाँच code से - छुपी keys/token, TODO/FIXME,
 * बहुत बड़ी फ़ाइलें, कहीं इस्तेमाल न होने वाली class (dead code), tests की कमी, dependencies की सूची, debug log.
 * AI सिर्फ़ इस तैयार रिपोर्ट का छोटा सार (प्राथमिकता के साथ) लिखता है - एक कॉल. JUnit: CodeAuditDec2Test
 */
object CodeAudit {
    private val ASK = Regex("""(?i)\baudit\b|ऑडिट|पूरे?\s+(रिपो|कोड|प्रोजेक्ट)\s+(की|का)\s+(जाँच|जांच)""")

    private val CHANGE = Regex("""(?i)\bfix\b|ठीक|बनाओ|जोड़|हटा|बदल|सुधार|implement|\badd\b|\bremove\b|\bchange\b""")

    /** सिर्फ़ ऑडिट/जाँच माँगी (कुछ बदलना नहीं) */
    fun asks(task: String): Boolean = ASK.containsMatchIn(task) && !CHANGE.containsMatchIn(task)

    /** पक्की pattern - सिर्फ़ असली दिखने वाली keys (example/placeholder नहीं) */
    private val SECRETS = listOf(
        "Google API key" to Regex("""AIza[0-9A-Za-z_\-]{35}"""),
        "GitHub token" to Regex("""\b(?:ghp|gho|ghs|ghu)_[0-9A-Za-z]{36}\b|\bgithub_pat_[0-9A-Za-z_]{60,}"""),
        "OpenAI key" to Regex("""\bsk-(?:proj-)?[0-9A-Za-z_\-]{32,}"""),
        "AWS key" to Regex("""\bAKIA[0-9A-Z]{16}\b"""),
        "Slack token" to Regex("""\bxox[abposr]-[0-9A-Za-z-]{10,}"""),
        "Private key" to Regex("""-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----"""),
    )
    private val TODO = Regex("""\b(TODO|FIXME|HACK|XXX)\b""")
    private val DEBUG = Regex("""\b(console\.log|System\.out\.print|printStackTrace\(\)|print\()""")
    private val CLASS = Regex("""(?m)^(?:public |internal |abstract |open |data |sealed |final )*(?:class|object)\s+([A-Z]\w{3,})""")
    private val GRADLE_DEP = Regex("""(?m)^\s*(?:implementation|api|kapt|ksp|testImplementation|androidTestImplementation)\s*\(?\s*["']([^"']+)["']""")
    const val BIG_LINES = 1_500

    data class Report(val text: String, val secrets: Int, val todos: Int, val big: Int, val unused: Int, val deps: Int)

    private fun code(p: String) = p.substringAfterLast('.', "") in setOf("kt", "java", "js", "ts", "tsx", "jsx", "py", "dart", "html", "css", "xml", "gradle", "kts", "json", "yml", "yaml", "properties", "sh")
    private fun isTest(p: String) = RemovalImpact.where(p) == RemovalImpact.Where.TESTS

    fun run(ws: Map<String, String>, kind: ProjectKind.Kind): Report {
        val src = ws.filterKeys { code(it) }
        val secrets = mutableListOf<String>()
        var todos = 0; val todoAt = mutableListOf<String>()
        var debug = 0
        val big = mutableListOf<Pair<String, Int>>()
        for ((p, c) in src) {
            val lines = c.lines()
            if (lines.size > BIG_LINES) big.add(p to lines.size)
            lines.forEachIndexed { i, l ->
                SECRETS.forEach { (what, r) -> if (r.containsMatchIn(l)) secrets.add("$p:${i + 1} — $what") }
                if (TODO.containsMatchIn(l)) { todos++; if (todoAt.size < 8) todoAt.add("$p:${i + 1} — ${l.trim().take(90)}") }
                if (!isTest(p) && DEBUG.containsMatchIn(l)) debug++
            }
        }
        val unused = unusedClasses(src)
        val deps = deps(ws)
        val mainFiles = src.keys.count { !isTest(it) && it.substringAfterLast('.') in setOf("kt", "java", "js", "ts", "py", "dart") }
        val testFiles = src.keys.count { isTest(it) }
        val text = buildString {
            append("🧾 कोड ऑडिट (code से, ${src.size} फ़ाइलें, प्रोजेक्ट: ${kind.hi})\n")
            append("\n🔐 छुपी keys / token: ").append(if (secrets.isEmpty()) "कोई नहीं ✓" else "${secrets.size} ⚠\n" + secrets.take(10).joinToString("\n") { "  • $it" })
            append("\n\n🧪 tests: $testFiles test फ़ाइलें / $mainFiles code फ़ाइलें").append(if (testFiles == 0 && mainFiles > 0) " ⚠ कोई test नहीं" else "")
            append("\n\n📏 बहुत बड़ी फ़ाइलें (>$BIG_LINES लाइन): ").append(if (big.isEmpty()) "कोई नहीं ✓" else "${big.size}\n" +
                big.sortedByDescending { it.second }.take(8).joinToString("\n") { "  • ${it.first} (${it.second})" })
            append("\n\n💤 शायद इस्तेमाल नहीं होती class (dead code): ").append(if (unused.isEmpty()) "कोई नहीं ✓" else "${unused.size}\n" + unused.take(10).joinToString("\n") { "  • $it" })
            append("\n\n📝 TODO/FIXME: $todos").append(if (todoAt.isEmpty()) "" else "\n" + todoAt.joinToString("\n") { "  • $it" })
            append("\n\n🐞 debug print/log (tests के बाहर): $debug")
            append("\n\n📦 dependencies: ${deps.size}").append(if (deps.isEmpty()) "" else "\n" + deps.take(25).joinToString("\n") { "  • $it" })
        }
        return Report(text, secrets.size, todos, big.size, unused.size, deps.size)
    }

    /** class/object जिनका नाम उसकी अपनी फ़ाइल के बाहर कहीं नहीं (Manifest/XML/tests भी देखे) */
    fun unusedClasses(src: Map<String, String>): List<String> {
        val decl = src.filterKeys { (it.endsWith(".kt") || it.endsWith(".java")) && !isTest(it) }
            .flatMap { (p, c) -> CLASS.findAll(c).map { it.groupValues[1] to p }.toList() }
        if (decl.size > 3_000) return emptyList()
        return decl.filter { (name, home) ->
            val r = Regex("""(?<![A-Za-z0-9_])$name(?![A-Za-z0-9_])""")
            src.none { (p, c) -> p != home && c.contains(name) && r.containsMatchIn(c) } &&
                // उसी फ़ाइल में भी दूसरी जगह इस्तेमाल (ऊपर की घोषणा के अलावा) = इस्तेमाल
                r.findAll(src.getValue(home)).count() <= 1
        }.map { "${it.first} (${it.second})" }
    }

    fun deps(ws: Map<String, String>): List<String> {
        val out = linkedSetOf<String>()
        ws.forEach { (p, c) ->
            val n = p.substringAfterLast('/')
            if (n.startsWith("build.gradle")) GRADLE_DEP.findAll(c).forEach { out.add(it.groupValues[1]) }
            if (n == "package.json") try {
                val o = JSONObject(c)
                for (k in listOf("dependencies", "devDependencies")) o.optJSONObject(k)?.let { d -> d.keys().forEach { out.add("$it@${d.optString(it)}") } }
            } catch (e: Exception) { out.add("(package.json पढ़ा नहीं गया: ${e.message?.take(40)})") }
            if (n == "requirements.txt") c.lines().map { it.substringBefore('#').trim() }.filter { it.isNotBlank() }.forEach { out.add(it) }
        }
        return out.toList()
    }

    /** AI को सिर्फ़ तैयार रिपोर्ट - सार लिखने को (कोड नहीं भेजा जाता) */
    fun summaryAsk(task: String, report: String): String =
        "USER REQUEST: $task\n\nThis audit was computed by code (exact). Write ONLY a short simple-Hindi summary (max 10 lines): " +
            "the 3-5 most important problems first (secrets > missing tests > dead code > huge files), what to do for each, and what is fine. " +
            "Do not invent anything not in the report.\n\nAUDIT:\n" + report.take(12_000)
}
