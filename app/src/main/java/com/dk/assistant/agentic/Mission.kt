package com.dk.assistant.agentic

import org.json.JSONArray
import org.json.JSONObject

/**
 * 2 जनवरी 2027 (मालिक, वीडियो: "एक बार में काम दूँ - WhatsApp से client का logo निकालो, Lovable पर Google से लॉगिन करो,
 * वेबसाइट बनाओ, publish करो, link client को WhatsApp पर भेजो - तो बारी-बारी खुद करे, हर काम दो बार जाँचे, और आख़िर में
 * पूरी रिपोर्ट दे. आवाज़ से भी, चैट में लिखकर भी. फिक्स हुक्म नहीं - कोई भी काम; जहाँ रोक है (पैसा / बैंक OTP) वहाँ रोक रहे").
 *
 * जड़: पुरानी कतार ([com.dk.assistant.TaskChain] / [com.dk.assistant.TaskRunQueue]) हर काम को अलग और आज़ाद मानती है
 * ("never merge two tasks") - पहले काम का नतीजा (डाउनलोड हुआ logo, publish हुआ link) अगले काम तक पहुँचता ही नहीं था, और
 * एक ही साइट का सिलसिला ([WorkFlow.oneFlow]) कई ऐप वाले काम को एक लंबा लक्ष्य बना देता था - न कदमों की सूची, न जाँच, न रिपोर्ट.
 *
 * अब "मिशन": एक-दूसरे से जुड़े कई कदम (कई ऐप / साइट, या वेबसाइट बनाकर कहीं डालना) ->
 *  1) योजना: AI से कदम-सूची ([PLAN_SYSTEM] / [parsePlan]); AI न चले = फ़ोन का अपना बँटवारा ([localPlan]).
 *  2) हर कदम एजेंट को, साथ में अब तक का सामान ([Carry]: link, फ़ाइल, नाम) - [stepNote].
 *  3) हर कदम के बाद दो बार जाँच ([VERIFY_SYSTEM], [merge]) - दोनों बार सबूत नहीं = दूसरे तरीके से फिर (कुल [MAX_TRIES]).
 *  4) ऊपर चिप-पट्टी ([chips]) और आख़िर में "✅ काम पूरा - क्या किया" वाली रिपोर्ट ([report]).
 * Android import नहीं -> JVM test (MissionJan02Test).
 */
object Mission {
    const val MAX_TRIES = 3
    const val MAX_STEPS = 12
    const val PLAN_WAIT_MS = 12_000L
    const val VERIFY_WAIT_MS = 10_000L
    const val VERIFY_GAP_MS = 1_500L
    /** DK लाइव: पूरा मिशन इतनी देर तक चल सकता है (वेबसाइट बनना / publish / upload लंबे होते हैं) */
    const val WAIT_MS = 40 * 60_000L
    /** एक कदम की सीमा (फिर रुककर सच बताओ) */
    const val STEP_WAIT_MS = 12 * 60_000L
    const val STATUS_KEY = "mission"

    enum class Kind { SCREEN, FORGE }

    data class Step(val n: Int, val chip: String, val goal: String, val check: String = "", val kind: Kind = Kind.SCREEN)

    enum class Verdict { OK, FAIL, UNKNOWN }

    data class Check(val verdict: Verdict, val proof: String = "")

    data class Result(val step: Step, val ok: Boolean, val said: String = "", val proof: String = "", val tries: Int = 1, val checked: Boolean = false)

    // ------------------------------------------------------------------ 0) कब मिशन

    private val APPS = linkedMapOf(
        "whatsapp" to listOf("whatsapp", "व्हाट्सऐप", "व्हाट्सएप", "वॉट्सऐप", "व्हाट्सअप", "वाट्सएप"),
        "instagram" to listOf("instagram", "इंस्टाग्राम", "इंस्टा"),
        "facebook" to listOf("facebook", "फेसबुक", "फ़ेसबुक"),
        "telegram" to listOf("telegram", "टेलीग्राम"),
        "youtube" to listOf("youtube", "यूट्यूब"),
        "gmail" to listOf("gmail", "जीमेल", "ईमेल", "email", "मेल कर"),
        "chrome" to listOf("chrome", "क्रोम", "browser", "ब्राउज़र", "ब्राउजर"),
        "gallery" to listOf("gallery", "गैलरी", "photos app", "फ़ोटोज़"),
        "drive" to listOf("google drive", "ड्राइव", "drive"),
        "lovable" to listOf("lovable", "लवेबल", "लवबल"),
        "github" to listOf("github", "गिटहब", "गिट हब"),
        "vercel" to listOf("vercel", "वर्सल", "वरसेल", "वर्सेल"),
        "netlify" to listOf("netlify", "नेटलिफाई", "नेटलीफाई"),
        "canva" to listOf("canva", "कैनवा"),
        "maps" to listOf("google maps", "मैप्स", "maps"),
        "amazon" to listOf("amazon", "अमेज़न", "अमेजन"),
        "flipkart" to listOf("flipkart", "फ्लिपकार्ट"),
        "blinkit" to listOf("blinkit", "ब्लिंकिट"),
        "zepto" to listOf("zepto", "ज़ेप्टो", "जेप्टो"),
        "swiggy" to listOf("swiggy", "स्विगी"),
        "zomato" to listOf("zomato", "ज़ोमैटो", "जोमैटो"),
        "chatgpt" to listOf("chatgpt", "चैटजीपीटी"),
        "dk" to listOf("dk forge", "डीके फोर्ज", "खुद वेबसाइट", "खुद ही वेबसाइट", "तुम वेबसाइट बनाओ", "तुम खुद"),
    )

    /** "उसे / उसका / वो फ़ोटो / वही / link / फ़ाइल / करके" = एक कदम का नतीजा अगले में जाता है */
    private val DEPEND = listOf(
        "उसे", "उसको", "उसका", "उसकी", "उसके", "उसमें", "उसमे", "उसी", "उन्हें", "उनको", "इसे", "इसको", "इसका", "इसकी", "वही", "वो फ़ोटो", "वो फोटो",
        "वह फ़ाइल", "वो फाइल", "लिंक", "फ़ाइल", "फाइल", "लोगो", "स्क्रीनशॉट", "डाउनलोड", "सेव कर", "अपलोड", "पब्लिश",
        "डिप्लॉय", "होस्ट", "पुश", "कॉपी", "पेस्ट", "करके", "कर के", "बनाकर", "बना के", "निकालकर", "निकाल के", "भेजकर",
        "usko", "uska", "uski", "uske", "usme", "usmein", "use karo", "use kar", "isko", "iska", "wahi", "wohi", "link", "file", "logo",
        "screenshot", "download", "save", "upload", "publish", "deploy", "host", "push", "copy", "paste", "karke", "kar ke", "banakar", "banake", "nikal",
        "and send it", "send it", "share it", "the link", "that file", "that photo",
    )

    /** खुद वेबसाइट / ऐप बनाकर कहीं डालना = हमेशा मिशन (कई कदम, एक का नतीजा अगले में) */
    private val BUILD = Regex("(वेबसाइट|website|वेब साइट|landing page|पोर्टफोलियो|portfolio|web ?app|साइट)\\s*(?:\\S+\\s*){0,6}?(बना|bana|build|create|तैयार)", RegexOption.IGNORE_CASE)
    private val SHIP = Regex("(github|गिटहब|vercel|वर्सल|वरसेल|वर्सेल|netlify|नेटलिफाई|lovable|लवेबल|deploy|डिप्लॉय|publish|पब्लिश|होस्ट|host|live कर|लाइव कर|upload|अपलोड|push|पुश)", RegexOption.IGNORE_CASE)
    private val VERBS = Regex("(करो|कर दो|करके|कर के|भेजो|भेज दो|खोलो|खोल के|खोलकर|बनाओ|बना दो|बनाकर|डालो|डाल दो|निकालो|निकाल|लगाओ|सेव|डाउनलोड|अपलोड|पब्लिश|लॉगिन|लॉग इन|साइन इन|" +
        "karo|kar do|karke|bhejo|bhej do|kholo|banao|bana do|banakar|dalo|nikalo|lagao|save|download|upload|publish|login|log in|sign in|send|open|create|build|deploy|push)",
        RegexOption.IGNORE_CASE)

    private fun low(s: String) = " " + s.lowercase().replace(Regex("\\s+"), " ").trim() + " "

    private fun hasWord(t: String, w: String): Boolean {
        val k = w.trim().lowercase()
        val ascii = k.all { it.code < 128 }
        return Regex("(?<![\\p{L}\\p{M}])" + Regex.escape(k) + if (ascii) "(?![a-z])" else "").containsMatchIn(t)
    }

    /** pure: बात में कौन-कौन से ऐप / साइट (अलग-अलग) */
    fun apps(raw: String): Set<String> {
        val t = low(raw)
        return APPS.filter { (_, ws) -> ws.any { hasWord(t, it) } }.keys
    }

    /** pure: कितने हुक्म (करो / भेजो / बनाओ ...) */
    fun verbs(raw: String): Int = VERBS.findAll(raw.lowercase()).count()

    /** pure: एक कदम का नतीजा अगले में जाता है? */
    fun depends(raw: String): Boolean { val t = low(raw); return DEPEND.any { hasWord(t, it) } }

    /** pure: वेबसाइट बनाकर कहीं (GitHub / Vercel / Netlify / Lovable / publish) */
    fun buildShip(raw: String): Boolean = BUILD.containsMatchIn(raw) && SHIP.containsMatchIn(raw)

    /**
     * pure: यह "मिशन" है? - (a) वेबसाइट बनाकर कहीं डालना, या (b) 2+ अलग ऐप / साइट + 2+ हुक्म + एक का नतीजा अगले में.
     * अलग-अलग, आपस में न जुड़े काम ("अलार्म लगाओ, गाना चलाओ, राहुल को मैसेज करो") = पुरानी कतार ही (वह वैसी ही रहती है).
     */
    fun detect(raw: String): Boolean {
        val t = raw.trim()
        if (t.length < 25) return false
        if (buildShip(t) && verbs(t) >= 1) return true
        return verbs(t) >= 2 && apps(t).size >= 2 && depends(t)
    }

    // ------------------------------------------------------------------ 1) योजना

    const val PLAN_SYSTEM = "You are the planner of DK, an Android phone agent that can do ANY task on the phone screen (any app, any website, " +
        "login with the saved Google account, download / upload files, copy links, fill forms, build websites, push to GitHub, deploy on Vercel / Netlify, " +
        "send messages). The owner gave ONE command (Hindi / Hinglish / English) that needs several connected steps. " +
        "Return ONLY JSON, no prose: {\"title\":\"short title\",\"steps\":[{\"n\":1,\"chip\":\"1-2 word label\",\"goal\":\"one clear, self-contained instruction for the phone agent, " +
        "in the owner's language, naming the app / website and exactly what to do\",\"check\":\"what must be visible on screen when this step is really done\"," +
        "\"kind\":\"screen|forge\"}]}. Rules: keep EVERY thing the owner asked, in his order; 2 to 10 steps; never invent work he did not ask for; " +
        "when a step needs something an earlier step produced (a downloaded photo / logo, a saved file, a published link, a name), say so in its goal " +
        "(e.g. 'use the logo downloaded in step 1', 'send the link from step 4'); one step per app / website phase (open + login + onboarding of the same site " +
        "can be one step). kind=\"forge\" ONLY when the owner wants DK ITSELF to write the website (no website builder named) - that step makes the HTML file; " +
        "later steps upload / push / deploy that file. Never plan any payment, money transfer or bank OTP step."

    fun planPrompt(raw: String): String = "Owner's command: \"${raw.trim().take(1500)}\""

    /** AI का JSON -> कदम (गड़बड़ / 2 से कम = null). ```json ``` लिपटा भी चलता है */
    fun parsePlan(s: String?): List<Step>? {
        if (s.isNullOrBlank()) return null
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        var arr: JSONArray? = null
        if (a >= 0 && b > a) arr = try { JSONObject(s.substring(a, b + 1)).optJSONArray("steps") } catch (_: Exception) { null }
        if (arr == null) {
            val x = s.indexOf('['); val y = s.lastIndexOf(']')
            if (x < 0 || y <= x) return null
            arr = try { JSONArray(s.substring(x, y + 1)) } catch (_: Exception) { null } ?: return null
        }
        val ar = arr ?: return null
        val out = ArrayList<Step>()
        for (i in 0 until ar.length()) {
            val o = ar.optJSONObject(i) ?: continue
            val goal = o.optString("goal").trim()
            if (goal.length < 3) continue
            val chip = o.optString("chip").trim().ifBlank { chipFor(goal) }.take(18)
            val kind = if (o.optString("kind").trim().equals("forge", true)) Kind.FORGE else Kind.SCREEN
            out += Step(out.size + 1, chip, goal.take(600), o.optString("check").trim().take(240), kind)
            if (out.size >= MAX_STEPS) break
        }
        return out.takeIf { it.size >= 2 }
    }

    private val SPLIT = Regex("\\s*(?:,\\s*(?:और\\s+)?(?:फिर|then|phir)?|।|;|\\s(?:और\\s+)?फिर\\s|\\sउसके\\s+बाद\\s|\\sइसके\\s+बाद\\s|\\sthen\\s|\\sand\\s+then\\s|\\sphir\\s|\\suske\\s+baad\\s)\\s*",
        RegexOption.IGNORE_CASE)

    /** pure: AI न चले - बोले गए क्रम से टुकड़े (हर टुकड़े में कोई हुक्म हो; बिना हुक्म वाला पिछले से जुड़े) */
    fun localPlan(raw: String): List<Step> {
        val parts = raw.split(SPLIT).map { it.trim().trim(',', '।', '.') }.filter { it.length >= 2 }
        val merged = ArrayList<String>()
        for (p in parts) if (merged.isEmpty() || verbs(p) > 0) merged += p else merged[merged.size - 1] = merged.last() + ", " + p
        val steps = merged.take(MAX_STEPS).mapIndexed { i, g -> Step(i + 1, chipFor(g), g, kind = if (forgeStep(g)) Kind.FORGE else Kind.SCREEN) }
        return if (steps.size >= 2) steps else listOf(Step(1, chipFor(raw), raw.trim()))
    }

    /** pure: DK खुद वेबसाइट लिखे (कोई बिल्डर साइट नहीं बोली) */
    fun forgeStep(goal: String): Boolean = BUILD.containsMatchIn(goal) && apps(goal).none { it in setOf("lovable", "canva", "chatgpt") } &&
        !Regex("(github|vercel|netlify|गिटहब|वर्सल|नेटलिफाई).*(पर|pe|on|में|me)\\s*(बना|bana|build|create)", RegexOption.IGNORE_CASE).containsMatchIn(goal)

    /** pure: कदम का छोटा नाम (चिप) - पहला ऐप, नहीं तो पहले 2 शब्द */
    fun chipFor(goal: String): String {
        val a = apps(goal).firstOrNull()
        if (a != null) return when (a) { "dk" -> "DK वेबसाइट"; else -> a.replaceFirstChar { it.uppercase() } }
        if (BUILD.containsMatchIn(goal)) return "वेबसाइट"
        return goal.trim().split(Regex("\\s+")).take(2).joinToString(" ").take(18)
    }

    // ------------------------------------------------------------------ 2) कदमों के बीच सामान (link / फ़ाइल / नाम)

    class Carry {
        val links = LinkedHashSet<String>()
        val files = LinkedHashSet<String>()
        val facts = ArrayList<String>()

        fun empty() = links.isEmpty() && files.isEmpty() && facts.isEmpty()

        fun text(): String = buildString {
            if (links.isNotEmpty()) append("LINKS: ").append(links.joinToString(" , ")).append('\n')
            if (files.isNotEmpty()) append("FILES ON THE PHONE: ").append(files.joinToString(" , ")).append('\n')
            facts.takeLast(8).forEach { append("- ").append(it).append('\n') }
        }.trim()
    }

    private val URL = Regex("(?:https?://)?(?:[a-z0-9-]+\\.)+(?:lovable\\.app|vercel\\.app|netlify\\.app|github\\.io|github\\.com/[\\w.-]+/[\\w.-]+|[a-z]{2,6})(?:/[\\w\\-./?%&=#+~]*)?",
        RegexOption.IGNORE_CASE)
    private val HOSTED = Regex("(lovable\\.app|vercel\\.app|netlify\\.app|github\\.io|github\\.com/|pages\\.dev|web\\.app|firebaseapp\\.com|\\.dev/projects/)", RegexOption.IGNORE_CASE)
    private val FILE = Regex("((?:Download|Downloads|DCIM|Pictures|WhatsApp|Documents)/[\\w\\-./ ]{1,120}\\.(?:png|jpe?g|webp|gif|pdf|html?|zip|mp4|txt|docx?|xlsx?))", RegexOption.IGNORE_CASE)

    /** pure: पाठ से link (सिर्फ़ host की हुई साइट / जो बोला गया पूरा https://) */
    fun links(text: String): List<String> = URL.findAll(text).map { it.value.trimEnd('.', ',', ')', '।') }
        .filter { it.startsWith("http", true) || HOSTED.containsMatchIn(it) }
        .map { if (it.startsWith("http", true)) it else "https://$it" }
        .distinct().take(5).toList()

    fun files(text: String): List<String> = FILE.findAll(text).map { it.value.trim() }.distinct().take(5).toList()

    /** pure: कदम के बाद एजेंट की बात + स्क्रीन से सामान उठाओ */
    fun absorb(c: Carry, step: Step, said: String, screen: String) {
        links(said).forEach { c.links.add(it) }
        links(screen).filter { HOSTED.containsMatchIn(it) }.forEach { c.links.add(it) }
        (files(said) + files(screen)).forEach { c.files.add(it) }
        val s = said.replace(Regex("\\s+"), " ").trim()
        if (s.isNotBlank()) c.facts += "step ${step.n} (${step.chip}) result: ${s.take(220)}"
    }

    // ------------------------------------------------------------------ 3) एजेंट के लिए कदम का नोट

    fun stepNote(raw: String, steps: List<Step>, i: Int, c: Carry, attempt: Int, why: String): String = buildString {
        val s = steps[i]
        append("MISSION MODE - you are doing step ${s.n} of ${steps.size} of ONE bigger command the owner gave.\n")
        append("OWNER'S FULL COMMAND: \"").append(raw.trim().take(900)).append("\"\n")
        append("THE PLAN: ").append(steps.joinToString(" | ") { "${it.n}) ${it.chip}" + if (it.n == s.n) " <- NOW" else "" }).append('\n')
        append("DO ONLY STEP ${s.n} NOW: ").append(s.goal).append('\n')
        if (s.check.isNotBlank()) append("THIS STEP IS DONE ONLY WHEN: ").append(s.check).append('\n')
        if (!c.empty()) append("WHAT EARLIER STEPS PRODUCED (use it, do not ask the owner again):\n").append(c.text()).append('\n')
        append("RULES: you can do ANY normal task on any app or website - do not refuse because it is new. Work step by step on the real screen, " +
            "wait for pages to load, close popups, use the Google account already on the phone for 'Sign in with Google' (pick the account, never type a password " +
            "you do not know). Answer a website's own questions sensibly from the owner's command. If a file must be uploaded, pick it from the phone's file picker " +
            "(Downloads / Recent / WhatsApp). If you create or see a link / file name that later steps need, WRITE IT in your final reply (full link). " +
            "Say \"done\" ONLY when the screen proves this step is complete. Payments, money transfer and bank OTP stay blocked - if the step needs them, stop and say so.")
        if (attempt > 1) append("\nATTEMPT $attempt of $MAX_TRIES - the last try did not pass the check (${why.take(160)}). Use a DIFFERENT way this time " +
            "(another button / menu, search inside the app, the website instead of the app, or start this step again from the beginning).")
    }

    // ------------------------------------------------------------------ 4) दो बार जाँच

    const val VERIFY_SYSTEM = "You check if ONE step of a phone task was really completed. You get the step, what the agent said, and the CURRENT screen text " +
        "(accessibility tree text). Reply ONLY JSON: {\"verdict\":\"ok|fail|unknown\",\"proof\":\"short reason in Hindi\"}. " +
        "ok = the screen clearly shows the step is done (e.g. message bubble sent, site published with a link, file saved / attached, logged in page). " +
        "fail = the screen clearly shows it is NOT done (error, still on the login / input page, nothing sent). unknown = the screen cannot show it either way " +
        "(e.g. a download that finished earlier, the app moved on). Never guess ok."

    fun verifyPrompt(s: Step, said: String, screenPkg: String, screen: String): String =
        "STEP: ${s.goal.take(500)}\nDONE WHEN: ${s.check.ifBlank { "the step's result is visible" }.take(240)}\nAGENT SAID: ${said.take(400)}\n" +
            "APP ON SCREEN: $screenPkg\nSCREEN TEXT:\n${screen.take(3500)}"

    fun parseVerdict(s: String?): Check {
        if (s.isNullOrBlank()) return Check(Verdict.UNKNOWN)
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        if (a < 0 || b <= a) return Check(Verdict.UNKNOWN)
        return try {
            val o = JSONObject(s.substring(a, b + 1))
            val v = when (o.optString("verdict").trim().lowercase()) { "ok", "yes", "done", "pass" -> Verdict.OK; "fail", "no", "failed" -> Verdict.FAIL; else -> Verdict.UNKNOWN }
            Check(v, o.optString("proof").trim().take(160))
        } catch (_: Exception) { Check(Verdict.UNKNOWN) }
    }

    /**
     * pure: दो जाँचों (थोड़ा रुककर, नई स्क्रीन पर) से आख़िरी फ़ैसला. कोई भी FAIL = FAIL; दोनों OK / OK + UNKNOWN = OK;
     * दोनों UNKNOWN = एजेंट का अपना नतीजा ([agentOk]) - पर तब "स्क्रीन पर सबूत नहीं दिखा" साफ़ लिखा जाता है.
     */
    fun merge(first: Check, second: Check, agentOk: Boolean): Check = when {
        first.verdict == Verdict.FAIL -> first
        second.verdict == Verdict.FAIL -> second
        first.verdict == Verdict.OK || second.verdict == Verdict.OK ->
            Check(Verdict.OK, listOf(first, second).first { it.verdict == Verdict.OK }.proof)
        agentOk -> Check(Verdict.UNKNOWN, "एजेंट ने पूरा बताया, स्क्रीन पर अलग से सबूत नहीं दिखा")
        else -> Check(Verdict.FAIL, "पूरा नहीं हुआ")
    }

    fun passed(c: Check, agentOk: Boolean): Boolean = c.verdict == Verdict.OK || (c.verdict == Verdict.UNKNOWN && agentOk)

    // ------------------------------------------------------------------ 5) चिप-पट्टी और रिपोर्ट

    /** pure: "✅ Logo → ⏳ Lovable → ▫️ Publish" - [done] = अब तक के नतीजे, [now] = चलता कदम (0-based, -1 = कोई नहीं) */
    fun chips(steps: List<Step>, done: List<Result>, now: Int): String = steps.mapIndexed { i, s ->
        val r = done.firstOrNull { it.step.n == s.n }
        val mark = when { r != null && r.ok -> "✅"; r != null -> "❌"; i == now -> "⏳"; else -> "▫️" }
        "$mark ${s.chip}"
    }.joinToString(" → ")

    fun startLine(n: Int, female: Boolean): String = "ठीक है, यह $n कदम का काम है। मैं एक-एक करके ${if (female) "करती" else "करता"} हूँ और हर कदम जाँचकर आख़िर में पूरी रिपोर्ट ${if (female) "दूँगी" else "दूँगा"}।"

    fun planText(title: String, steps: List<Step>): String = "📋 " + title.ifBlank { "मिशन" } + "\n" + steps.joinToString("\n") { "${it.n}. ${it.chip} - ${it.goal.take(120)}" }

    /** pure: आख़िरी रिपोर्ट (चैट में लिखी + बोली) */
    fun report(name: String, results: List<Result>, total: Int, c: Carry, stopped: Boolean = false): String {
        val who = name.trim().ifBlank { "बॉस" }
        val ok = results.count { it.ok }
        val head = when {
            results.isNotEmpty() && ok == total && !stopped -> "✅ काम पूरा हुआ, $who!"
            ok == 0 -> "❌ $who, यह काम पूरा नहीं हो पाया।"
            else -> "⚠️ $who, $total में से $ok कदम पूरे हुए।"
        }
        val sb = StringBuilder(head).append("\n\nक्या किया:")
        results.forEach { r ->
            sb.append("\n").append(r.step.n).append(". ").append(if (r.ok) "✅ " else "❌ ").append(r.step.chip).append(" - ")
            sb.append(if (r.ok) (r.said.ifBlank { r.step.goal }).replace(Regex("\\s+"), " ").take(160) else "नहीं हुआ: " + r.proof.ifBlank { "पूरा नहीं हुआ" }.take(140))
            if (r.ok && r.checked) sb.append(" (दो बार जाँचा)")
            if (r.tries > 1) sb.append(" [${r.tries} कोशिश]")
        }
        val left = total - results.size
        if (left > 0) sb.append("\n").append(if (stopped) "आपके कहने पर बाक़ी $left कदम रोक दिए।" else "बाक़ी $left कदम नहीं चले (पिछला कदम ज़रूरी था)।")
        if (c.links.isNotEmpty()) sb.append("\n\n🔗 लिंक: ").append(c.links.joinToString("  "))
        if (c.files.isNotEmpty()) sb.append("\n📁 फ़ाइल: ").append(c.files.joinToString(", "))
        return sb.toString()
    }

    /** pure: बोलने वाला छोटा रूप (लिंक / निशान नहीं) */
    fun spoken(name: String, results: List<Result>, total: Int, stopped: Boolean = false): String {
        val who = name.trim().ifBlank { "बॉस" }
        val ok = results.count { it.ok }
        val bad = results.filter { !it.ok }.joinToString(", ") { it.step.chip }
        return when {
            results.isNotEmpty() && ok == total && !stopped -> "$who, पूरा काम हो गया। सारे $total कदम जाँचकर पूरे किए, रिपोर्ट चैट में है।"
            ok == 0 -> "$who, माफ़ कीजिए, यह काम पूरा नहीं हो पाया। वजह रिपोर्ट में लिखी है।"
            else -> "$who, $total में से $ok कदम पूरे हुए" + (if (bad.isNotBlank()) ", $bad नहीं हो पाया" else "") + "। पूरी रिपोर्ट चैट में है।"
        }
    }

    /** pure: पिछला कदम नहीं हुआ - आगे का कदम उस पर टिका है? (तब आगे चलाना बेकार / गलत) */
    fun needsPrev(next: Step, prev: Step): Boolean {
        val g = low(next.goal)
        return Regex("(step\\s*${prev.n}|कदम\\s*${prev.n}|पिछल|ऊपर वाल|उसे|उसको|उसका|वही|वो\\s|that|the link|the file|the logo|लिंक|link|फ़ाइल|फाइल|file|लोगो|logo)", RegexOption.IGNORE_CASE)
            .containsMatchIn(g)
    }

    /** आख़िरी मिशन का बोलने वाला सार (DK लाइव को आख़िर में यही) */
    @Volatile var lastSpoken: String = ""

    /** DK लाइव: मिशन शुरू (अभी पूरा नहीं) */
    const val LIVE_STARTED = "MISSION STARTED - it is NOT finished yet (several connected steps; the phone does them one by one and checks each twice). " +
        "Say only \"ठीक है, कर रहा हूँ।\" (your own gender form) and stay quiet; every real step comes as a PHONE WORK UPDATE and the final report as a SYSTEM NOTE. " +
        "Never say anything is done before that note. Do not call phone_task again for this command."

    fun liveReport(spoken: String, full: String): String = "SYSTEM NOTE (this is not the user speaking): the MISSION is finished. Say this in your usual voice, nothing else: \"$spoken\" " +
        "(the written report with every step is already in the DK chat: ${full.replace("\n", " ").take(700)})"
}
