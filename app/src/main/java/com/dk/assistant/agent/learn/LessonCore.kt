package com.dk.assistant.agent.learn

import com.dk.assistant.agent.shop.ShopCore
import org.json.JSONArray
import org.json.JSONObject

/**
 * 19 दिसंबर 2026 (मालिक: "लोकल मेमोरी -> निर्णय / स्पष्टीकरण -> काम -> Self-Reflection -> अगली बार वही सीख पहले"):
 * हाइब्रिड / वेबसाइट / शॉपिंग एजेंट के हर काम के बाद एक छोटी सीख ([Lesson]): किस ऐप / साइट पर, क्या माँगा, क्या चला (अच्छा रहा),
 * कहाँ दिक्कत आई, Vision की ज़रूरत पड़ी या नहीं. अगली बार उसी ऐप / साइट पर वही सीख AI के prompt में सबसे ऊपर ([block]) और
 * बार-बार tree / DOM में बटन न मिले तो सीधे Vision ([visionFirst]). शॉपिंग में बार-बार चुना ऐप = बिना पूछे वही ([preferredApp]).
 * सिर्फ़ फ़ोन पर (filesDir), कहीं भेजा नहीं जाता. pure Kotlin - JVM test ([com.dk.assistant.learn.LessonCoreTest]).
 */
object LessonCore {
    const val MAX_ALL = 150
    const val MAX_PER_KEY = 10
    const val SHOW = 4
    /** इतने मिलते शब्द (Jaccard) = वही काम -> नई सीख पुरानी की जगह, गिनती +1 */
    const val SAME_GOAL = 0.6

    enum class Kind { APP, WEB, SHOP }

    data class Lesson(
        val kind: Kind, val key: String, val goal: String, val ok: Boolean,
        val good: String, val trouble: String, val vision: Boolean, val steps: Int, val at: Long,
        val count: Int = 1,
        /** शॉपिंग: मालिक ने इस श्रेणी के लिए यही ऐप चुना ("GROCERY") */
        val pick: String = "",
    )

    fun words(s: String): Set<String> = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").split(' ')
        .filter { it.length >= 2 }.toSet()

    private fun jaccard(a: Set<String>, b: Set<String>): Double =
        if (a.isEmpty() || b.isEmpty()) 0.0 else a.intersect(b).size.toDouble() / a.union(b).size

    private val OK_RESULT = Regex("-> (?:ok|typed|pasted|clicked|done)|URL changed", RegexOption.IGNORE_CASE)
    private val BAD_RESULT = Regex("-> (?:.*fail|no input|not found|skipped|password box|no valid)", RegexOption.IGNORE_CASE)

    /** "3. CLICK @540,1200 \"Search\" [tree] -> ok" -> "CLICK \"Search\"" (बिंदु नहीं - हर फ़ोन पर अलग) */
    fun shortStep(line: String): String = line.substringBefore(" [").substringBefore(" ->")
        .replace(Regex("^\\d+\\.\\s*"), "").replace(Regex("\\s*@-?\\d+,-?\\d+"), "").replace(Regex("\\s*\\[\\d+]"), "").trim().take(60)

    /**
     * Self-Reflection: काम के कदम + नतीजा -> सीख. [trouble] = एजेंट ने आख़िर में जो बोला (रुकने की वजह, हिंदी).
     * पासवर्ड / OTP / PIN वाली कोई बात नहीं रखी जाती. pure
     */
    fun reflect(kind: Kind, key: String, goal: String, ok: Boolean, history: List<String>, trouble: String, vision: Boolean, at: Long, pick: String = ""): Lesson {
        val worked = history.filter { OK_RESULT.containsMatchIn(it) }.map(::shortStep).filter { it.isNotBlank() }.distinct().takeLast(4)
        val failed = history.filter { BAD_RESULT.containsMatchIn(it) }.map { shortStep(it) + " (" + it.substringAfterLast("-> ").take(30) + ")" }.distinct().takeLast(2)
        val good = clean(worked.joinToString(" → "))
        val bad = if (ok) clean(failed.joinToString("; ")) else clean((listOf(trouble.trim()).filter { it.isNotBlank() } + failed).joinToString("; "))
        return Lesson(kind, key.lowercase().trim(), clean(goal).take(120), ok, good.take(220), bad.take(220), vision, history.size, at, pick = pick)
    }

    private val SECRET = Regex("(?i)(?<![\\p{L}\\p{M}])(password|passcode|otp|pin|cvv|पासवर्ड|ओटीपी|पिन)(?![\\p{L}\\p{M}])\\s*[:=]?\\s*\\S+")
    private fun clean(s: String) = s.replace(SECRET, "$1 •••").replace(Regex("\\b\\d{4,}\\b"), "•••").replace(Regex("\\s+"), " ").trim()

    /** नई सीख जोड़ो: वही ऐप + वही काम + वही नतीजा = पुरानी की जगह (गिनती +1); हर ऐप की [MAX_PER_KEY], कुल [MAX_ALL]. pure */
    fun merge(list: List<Lesson>, l: Lesson): List<Lesson> {
        if (l.key.isBlank()) return list
        val w = words(l.goal)
        val i = list.indexOfFirst { it.kind == l.kind && it.key == l.key && it.ok == l.ok && it.pick == l.pick && jaccard(words(it.goal), w) >= SAME_GOAL }
        val out = list.toMutableList()
        if (i >= 0) { val old = out.removeAt(i); out += l.copy(count = old.count + 1) } else out += l
        val sameKey = out.filter { it.kind == l.kind && it.key == l.key }.sortedByDescending { it.at }
        val drop = sameKey.drop(MAX_PER_KEY).toSet()
        return out.filterNot { it in drop }.sortedBy { it.at }.takeLast(MAX_ALL)
    }

    private fun keyMatch(kind: Kind, saved: String, key: String): Boolean {
        val a = saved.lowercase(); val b = key.lowercase().trim()
        if (a.isBlank() || b.isBlank()) return false
        return a == b || kind == Kind.WEB && (b.endsWith(".$a") || a.endsWith(".$b"))
    }

    /** इस ऐप / साइट की सबसे काम की सीख: मिलता काम पहले, फिर जो चला, फिर ताज़ा. pure */
    fun relevant(list: List<Lesson>, kind: Kind, key: String, goal: String, n: Int = SHOW): List<Lesson> {
        val w = words(goal)
        return list.filter { it.kind == kind && keyMatch(kind, it.key, key) }
            .sortedWith(compareByDescending<Lesson> { jaccard(words(it.goal), w) >= 0.3 }.thenByDescending { it.ok }.thenByDescending { it.at })
            .take(n)
    }

    /** इस ऐप / साइट पर बार-बार tree / DOM में बटन नहीं मिले = सीधे screenshot. pure */
    fun visionFirst(list: List<Lesson>, kind: Kind, key: String): Boolean {
        val l = list.filter { it.kind == kind && keyMatch(kind, it.key, key) }.sortedByDescending { it.at }.take(5)
        return l.size >= 2 && l.count { it.vision } * 10 >= l.size * 6
    }

    /** AI prompt के लिए: पिछली सीख (अंग्रेज़ी निर्देश, बातें वैसी ही). खाली = "" pure */
    fun block(rel: List<Lesson>, visionFirst: Boolean = false): String {
        if (rel.isEmpty()) return ""
        val lines = rel.map { l ->
            if (l.ok) "- WORKED" + (if (l.count > 1) " (x${l.count})" else "") + ": \"${l.goal.take(60)}\" -> " + l.good.ifBlank { "done in ${l.steps} steps" }
            else "- FAILED: \"${l.goal.take(60)}\" -> " + l.trouble.ifBlank { "stopped" } + (if (l.good.isNotBlank()) " | steps that worked: ${l.good}" else "")
        }
        return "\nPAST EXPERIENCE on this app/site (earlier runs on this phone - repeat what WORKED, avoid what FAILED, do not repeat a failed step the same way):\n" +
            lines.joinToString("\n") +
            (if (visionFirst) "\n- On this app the buttons were often NOT in the UI tree / DOM: reply NEED_VISION early instead of guessing coordinates." else "")
    }

    /** शॉपिंग: इस श्रेणी के लिए आख़िरी 2 बार मालिक ने एक ही ऐप चुना और वह [installed] में है = वही (बिना पूछे). pure */
    fun preferredApp(list: List<Lesson>, cat: ShopCore.Category, installed: List<String>): String? {
        val picks = list.filter { it.kind == Kind.SHOP && it.pick == cat.name }.sortedByDescending { it.at }.take(2)
        if (picks.size < 2 || picks[0].key != picks[1].key) return null
        return picks[0].key.takeIf { it in installed }
    }

    /** शॉपिंग: इस ऐप की आख़िरी deep link वाली सीख में deep link से नतीजे नहीं खुले = अब सीधे ऐप + search box. pure */
    fun deepLinkBad(list: List<Lesson>, appId: String): Boolean =
        list.filter { it.kind == Kind.SHOP && it.key == appId.lowercase() && (it.good.contains("DEEPLINK") || it.trouble.contains("DEEPLINK")) }
            .maxByOrNull { it.at }?.trouble?.contains("DEEPLINK") == true

    // ------------------------------------------------------------------ फ़ाइल (JSON)
    fun encode(list: List<Lesson>): String = JSONArray().also { a ->
        list.forEach { l ->
            a.put(JSONObject().put("k", l.kind.name).put("key", l.key).put("g", l.goal).put("ok", l.ok).put("good", l.good).put("bad", l.trouble)
                .put("v", l.vision).put("s", l.steps).put("at", l.at).put("n", l.count).put("pick", l.pick))
        }
    }.toString()

    fun decode(raw: String?): List<Lesson> = try {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val kind = Kind.values().firstOrNull { it.name == o.optString("k") } ?: return@mapNotNull null
            Lesson(kind, o.optString("key"), o.optString("g"), o.optBoolean("ok"), o.optString("good"), o.optString("bad"),
                o.optBoolean("v"), o.optInt("s"), o.optLong("at"), o.optInt("n", 1).coerceAtLeast(1), o.optString("pick"))
        }
    } catch (_: Exception) { emptyList() }

    /** Settings में दिखाने के लिए एक पंक्ति (हिंदी) */
    fun hindi(l: Lesson): String = (if (l.ok) "✓ " else "✗ ") + l.key + ": " + l.goal.take(50) +
        (if (l.ok) (if (l.good.isNotBlank()) " → " + l.good.take(60) else "") else " → दिक्कत: " + l.trouble.take(60)) +
        (if (l.count > 1) " (×${l.count})" else "")

    // ------------------------------------------------------------------ चरण 2: विरोधाभास / अस्पष्टता
    enum class Doubt { VEG_PROFILE, VEG_BOTH, TWO_APPS, CHEAP_BEST, ON_OFF }

    data class Ask(val doubt: Doubt, val question: String, val apps: List<ShopCore.App> = emptyList())

    private val NONVEG = Regex("(?i)non[- ]?veg|नॉन[- ]?वेज|नान[- ]?वेज|मांसाहारी|चिकन|chicken|मटन|mutton|फ़िश|फिश|\\bfish\\b|अंडा|अंडे|\\beggs?\\b")
    private val NONVEG_WORDS = Regex("(?i)non[- ]?veg|नॉन[- ]?वेज|नान[- ]?वेज|मांसाहारी")
    private val VEG = Regex("(?i)(?<![\\p{L}\\p{M}-])(?:pure veg|veg|वेज)(?![\\p{L}\\p{M}])|शाकाहारी")
    private val VEG_PROFILE = Regex("(?i)शाकाहारी|vegetarian|\\bvegan\\b|मैं वेज|i am veg|i'm veg|नॉन[- ]?वेज नहीं|मांस नहीं|meat नहीं")
    private val CHEAP = Regex("(?i)सबसे सस्त\\p{M}*|cheapest|सस्ता वाला|सस्ती वाली|lowest price")
    private val BEST = Regex("(?i)सबसे अच्छ\\p{M}*|सबसे बढ़िया|\\bbest\\b|top rated|सबसे महँग\\p{M}*|सबसे महंग\\p{M}*|premium")
    private val ON = Regex("(?i)चालू कर|ऑन कर|\\bturn on\\b|\\bswitch on\\b")
    private val OFF = Regex("(?i)बंद कर|ऑफ कर|\\bturn off\\b|\\bswitch off\\b")
    private val OR = Regex("(?i) या | or | ya | अथवा ")

    private fun vegOnly(t: String): Boolean = VEG.findAll(t).any { m ->
        val before = t.substring(0, m.range.first).takeLast(5).lowercase()
        !before.endsWith("नॉन ") && !before.endsWith("नॉन-") && !before.endsWith("non ") && !before.endsWith("non-") && !before.endsWith("नान ")
    }

    /**
     * काम शुरू करने से पहले: बात में विरोधाभास / अस्पष्टता? (प्रोफ़ाइल [facts] = Memory की पक्की बातें)
     * - प्रोफ़ाइल: "मैं शाकाहारी हूँ" + नॉन-वेज खाना - वेज और नॉन-वेज दोनों - दो ऐप "या" से - सबसे सस्ता + सबसे अच्छा - चालू + बंद एक साथ.
     * null = सब साफ़. pure
     */
    fun clarify(goal: String, facts: List<String>): Ask? {
        val t = " $goal "
        val food = ShopCore.category(goal) == ShopCore.Category.FOOD || ShopCore.category(goal) == ShopCore.Category.GROCERY
        val nonVeg = NONVEG.containsMatchIn(t)
        if (food && nonVeg && vegOnly(t) && NONVEG_WORDS.containsMatchIn(t)) return Ask(Doubt.VEG_BOTH, "आपने वेज और नॉन-वेज दोनों कहा। वेज चाहिए या नॉन-वेज?")
        if (food && nonVeg && facts.any { VEG_PROFILE.containsMatchIn(it) })
            return Ask(Doubt.VEG_PROFILE, "आपकी प्रोफ़ाइल में लिखा है कि आप शाकाहारी हैं, पर इसमें नॉन-वेज है। क्या फिर भी यही मँगाऊँ?")
        val apps = ShopCore.APPS.filter { a -> a.words.any { goal.lowercase().contains(it) } }
            .let { l -> if (l.any { it.id == "instamart" }) l.filterNot { it.id == "swiggy" } else l }.distinctBy { it.id }
        if (apps.size >= 2 && OR.containsMatchIn(t))
            return Ask(Doubt.TWO_APPS, "आपने " + apps.joinToString(" और ") { it.name } + " दोनों कहे। किसमें करूँ?", apps)
        if (CHEAP.containsMatchIn(t) && BEST.containsMatchIn(t)) return Ask(Doubt.CHEAP_BEST, "सबसे सस्ता चाहिए या सबसे अच्छा?")
        if (ON.containsMatchIn(t) && OFF.containsMatchIn(t) && !Regex("(?i) और | फिर | then | and |,").containsMatchIn(t))
            return Ask(Doubt.ON_OFF, "चालू करूँ या बंद?")
        return null
    }

    /** जवाब से साफ़ बात; समझ न आए / मना = null (तब रुककर बताओ). pure */
    fun resolve(goal: String, ask: Ask, answer: String): String? {
        val a = answer.trim()
        if (a.isBlank()) return null
        return when (ask.doubt) {
            Doubt.VEG_PROFILE -> if (com.dk.assistant.agent.core.ConfirmGate.isYes(a)) goal else null
            Doubt.VEG_BOTH -> {
                val base = goal.replace(NONVEG_WORDS, " ").replace(VEG, " ").replace(Regex("\\s+"), " ").trim()
                when {
                    NONVEG_WORDS.containsMatchIn(a) -> "$base नॉन-वेज"
                    vegOnly(" $a ") -> "$base वेज"
                    else -> null
                }
            }
            Doubt.TWO_APPS -> ShopCore.pickAnswer(a, ask.apps)?.let { pick ->
                var g = goal
                ask.apps.filter { it.id != pick.id }.flatMap { it.words }.sortedByDescending { it.length }.forEach { g = g.replace(it, " ", ignoreCase = true) }
                g.replace(OR, " ").replace(Regex("\\s+"), " ").trim()
            }
            Doubt.CHEAP_BEST -> when {
                Regex("(?i)सस्त|cheap|कम दाम").containsMatchIn(a) -> goal.replace(BEST, " ").replace(Regex("\\s+"), " ").trim()
                Regex("(?i)अच्छ|बढ़िया|best|top|महँग|महंग").containsMatchIn(a) -> goal.replace(CHEAP, " ").replace(Regex("\\s+"), " ").trim()
                else -> null
            }
            Doubt.ON_OFF -> when {
                Regex("(?i)चालू|ऑन|\\bon\\b").containsMatchIn(a) -> goal.replace(OFF, " ").replace(Regex("\\s+"), " ").trim()
                Regex("(?i)बंद|ऑफ|\\boff\\b").containsMatchIn(a) -> goal.replace(ON, " ").replace(Regex("\\s+"), " ").trim()
                else -> null
            }
        }
    }

    const val SAY_UNCLEAR = "बात साफ़ नहीं हुई, इसलिए अभी रुक गया। साफ़ बताकर फिर से बोलिए।"
}
