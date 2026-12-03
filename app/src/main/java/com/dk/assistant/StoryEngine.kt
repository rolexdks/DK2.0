package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject

/**
 * 2 दिसंबर 2026 रात (मालिक: "DKAI STORY WRITER – ADVANCED STORY GENERATION & QUALITY IMPROVEMENT SYSTEM").
 * कहानी अब चरणों में: योजना ([StoryBible] - किरदार-प्रोफ़ाइल, गलती-परिणाम-सुधार का हिसाब, समय-रेखा, हर भाग की घटना)
 * → भाग-दर-भाग लिखना (हर भाग को उसकी घटना + पूरी योजना) → हर भाग की code से जाँच ([StoryCheck]) → बड़ी गड़बड़ = वही भाग एक बार सुधार
 * → पूरी कहानी की अलग AI जाँच ([StoryQuality]) → कमी वाले भाग (2 तक) सुधार → "Moral:" पक्का ([StoryMoral]).
 * यहाँ सिर्फ़ pure logic (prompt, JSON, जाँच) - AI कॉल StorySession में. JUnit: StoryEngineTest
 */

// ====================================================================== 1. कहानी की शैलियाँ (एक या कई)
enum class StoryStyle(val hi: String, val guide: String) {
    RURAL_FAMILY("ग्रामीण पारिवारिक भावनात्मक", "Rural family emotional: a village household, everyday warmth (chulha, courtyard, fields), parents' sacrifice, slow tender pace, emotion from small things."),
    PROPERTY("परिवार और संपत्ति का विवाद", "Family conflict and property drama: land/house/shop division, a will or debt, relatives taking sides, rising tension scene by scene, a family nearly breaking; NOT the usual father-three-sons-panchayat template."),
    RICH_POOR("गरीब बनाम अमीर", "Rich vs poor: a clear power gap (money, land, influence), humiliation and dignity, the poor side wins through courage, wit or unity - not luck."),
    JUSTICE("सामाजिक अन्याय और इंसाफ", "Social justice: a real injustice (wages, land, caste-free social pressure, false case, corruption), people afraid to speak, one person stands up, justice comes through effort and proof."),
    BETRAYAL("धोखा, लालच और विश्वासघात", "Betrayal and greed: a trusted person cheats, small clues planted early, the betrayal hurts personally, the greedy one pays a real price; reveal is gradual."),
    INSPIRATION("प्रेरणादायक", "Inspirational: a hard goal, repeated failures, small wins, a mentor or family support, a final effort; uplifting, hopeful pace."),
    MYSTERY("रहस्य और सस्पेंस", "Mystery and suspense: a strange event or question in the hook, clues in every part, red herrings that are fair, the truth comes in pieces; tight pace."),
    TRAGEDY("भावनात्मक दुखद", "Emotional tragedy: deep love first, then loss; quiet heavy moments, silence, regret; bittersweet dignity at the end."),
    BROTHERS("भाई-भाई और रिश्ते", "Brotherhood and relationships: siblings or close relatives, old wounds, jealousy and love together, misunderstanding, slow reconciliation shown by acts."),
    VILLAGE("गाँव, पंचायत और समाज", "Village and social drama: many village voices (mukhiya, elders, neighbours, women), public pressure and gossip, a community decision; panchayat may appear but must not be the automatic ending."),
    POVERTY("गरीब परिवार का संघर्ष", "Poverty and struggle: daily survival (school fees, treatment, food, debt), dignity and small joys inside poverty, real practical steps out of trouble."),
    MORAL("नैतिक शिक्षा", "Moral story: a clear choice between right and easy, the result of each choice is shown, the lesson grows out of the events.");

    companion object {
        const val MAX = 3
        fun parse(s: String?): List<StoryStyle> = s.orEmpty().split(',').mapNotNull { n -> values().firstOrNull { it.name == n.trim() } }.distinct().take(MAX)
        fun encode(l: List<StoryStyle>) = l.joinToString(",") { it.name }

        /** योजना + पहले भाग के लिए शैली के निर्देश (कई = मिलाकर) */
        fun extra(l: List<StoryStyle>): String = when {
            l.isEmpty() -> "\nSTORY STYLE: not chosen = AUTO (अपने-आप) - choose yourself the 1-2 styles that best fit the topic box, the title and the selected options, and follow them through the whole story."
            l.size == 1 -> "\nSTORY STYLE: ${l[0].hi} - ${l[0].guide} Let this style decide the language, events, emotions, characters and pace."
            else -> "\nSTORY STYLES (blend them naturally into ONE story; the first is the main colour):\n" +
                l.joinToString("\n") { "- ${it.hi}: ${it.guide}" }
        }
    }
}

// ====================================================================== 2. कहानी की योजना (story bible)
data class CharProfile(
    val name: String, val age: String = "", val family: String = "", val social: String = "", val money: String = "",
    val nature: String = "", val good: String = "", val flaws: String = "", val wants: String = "", val fears: String = "",
    val start: String = "", val change: String = "", val end: String = "", val purpose: String = "",
    /** 3 दिसंबर 2026 दोपहर (नियम 15): हालत - अंधा/बीमार/गरीब/अनपढ़..., क्या कर सकता है और क्या नहीं */
    val condition: String = "",
)

/** किसने कौन-सी गलती की - पूरी कहानी में उसी के नाम (code से जाँच) */
data class Mistake(val who: String, val what: String, val keywords: List<String>, val consequence: String = "", val redemption: String = "")

data class StoryBible(
    val title: String, val hook: String, val timeline: String, val characters: List<CharProfile>, val mistakes: List<Mistake>,
    val beats: List<String>, val turning: String = "", val climax: String = "", val resolution: String = "", val moral: String = "",
    /** 3 दिसंबर 2026: हर सुराग/शक और उसका जवाब ("सुराग → जवाब (भाग N)") - अंत तक सब सुलझें */
    val clues: List<String> = emptyList(),
    /** 3 दिसंबर 2026 सुबह (नियम 14): शीर्षक का वादा, पहला सवाल, चीज़ें किसकी, खलनायक, ट्विस्ट */
    val theme: String = "", val question: String = "", val objects: List<String> = emptyList(), val villain: String = "", val twist: String = "",
    /** 3 दिसंबर 2026 दोपहर (नियम 15): शीर्षक का केंद्र (चीज़/बात - शुरू, बीच, अंत में) और ~70% पर सबसे अंधेरा पल */
    val core: String = "", val darkest: String = "",
) {
    fun names() = characters.map { it.name }.filter { it.isNotBlank() }

    /** भाग n (1..) की घटना */
    fun beat(n: Int) = beats.getOrNull(n - 1).orEmpty()

    /** हर भाग की माँग में जाने वाली छोटी योजना (टोकन बचाने के लिए छोटी) */
    fun brief(): String = buildString {
        append("\nSTORY PLAN (your own plan - follow it strictly; never print it):")
        if (theme.isNotBlank()) append("\n- Theme (the story must truly be about the title): ").append(theme)
        if (hook.isNotBlank()) append("\n- Hook: ").append(hook)
        if (core.isNotBlank()) append("\n- Title core (show it in the opening, bring it back in the middle, give it the emotional payoff in the ending): ").append(core)
        if (question.isNotBlank()) append("\n- Central question (answer it clearly before the end): ").append(question)
        if (timeline.isNotBlank()) append("\n- Timeline: ").append(timeline)
        append("\n- CHARACTERS (same names, ages, relations everywhere):")
        characters.forEach { c ->
            append("\n  • ${c.name}" + listOf(c.age, c.family).filter { it.isNotBlank() }.joinToString(", ").let { if (it.isBlank()) "" else " ($it)" }
                + ": " + listOf(c.nature, c.money.let { if (it.isBlank()) "" else "आर्थिक: $it" }, c.flaws.let { if (it.isBlank()) "" else "कमी: $it" },
                    c.wants.let { if (it.isBlank()) "" else "चाहता: $it" }, c.fears.let { if (it.isBlank()) "" else "डर: $it" },
                    c.condition.let { if (it.isBlank()) "" else "हालत (क्या कर सकता/नहीं): $it" },
                    c.change.let { if (it.isBlank()) "" else "बदलाव (धीरे-धीरे): $it" }, c.purpose.let { if (it.isBlank()) "" else "कहानी में काम: $it" })
                    .filter { it.isNotBlank() }.joinToString("; "))
        }
        if (mistakes.isNotEmpty()) {
            append("\n- MISTAKE LEDGER (each mistake belongs ONLY to its doer - never give it to anyone else):")
            mistakes.forEach { m -> append("\n  • ${m.who}: ${m.what}" + (if (m.consequence.isNotBlank()) " → परिणाम: ${m.consequence}" else "") + (if (m.redemption.isNotBlank()) " → सुधार (काम से): ${m.redemption}" else "")) }
        }
        if (objects.isNotEmpty()) { append("\n- KEY OBJECTS (owner never changes without a shown reason):"); objects.forEach { append("\n  • ").append(it) } }
        if (villain.isNotBlank()) append("\n- Villain (strong; defeated in a real shown scene): ").append(villain)
        if (twist.isNotBlank()) append("\n- Twist (fair - plant its clues earlier): ").append(twist)
        if (turning.isNotBlank()) append("\n- Turning point: ").append(turning)
        if (darkest.isNotBlank()) append("\n- Darkest moment (near 70% of the story, all hope seems lost): ").append(darkest)
        if (climax.isNotBlank()) append("\n- Climax: ").append(climax)
        if (resolution.isNotBlank()) append("\n- Resolution: ").append(resolution)
        if (clues.isNotEmpty()) { append("\n- CLUE LEDGER (every clue must get its clear answer by the end):"); clues.forEach { append("\n  • ").append(it) } }
        if (moral.isNotBlank()) append("\n- Moral idea (the lesson the story must make felt - follow the USER SETTINGS MORAL LINE rule for whether a \"Moral:\" heading is written): ").append(moral)
        if (beats.isNotEmpty()) { append("\n- PART-BY-PART:"); beats.forEachIndexed { i, b -> append("\n  ${i + 1}. ").append(b) } }
    }

    fun toJson(): String = JSONObject().put("title", title).put("hook", hook).put("timeline", timeline)
        .put("characters", JSONArray().apply { characters.forEach { c -> put(JSONObject().put("name", c.name).put("age", c.age).put("family", c.family).put("social", c.social)
            .put("money", c.money).put("nature", c.nature).put("good", c.good).put("flaws", c.flaws).put("wants", c.wants).put("fears", c.fears)
            .put("start", c.start).put("change", c.change).put("end", c.end).put("purpose", c.purpose).put("condition", c.condition)) } })
        .put("mistakes", JSONArray().apply { mistakes.forEach { m -> put(JSONObject().put("who", m.who).put("what", m.what).put("keywords", JSONArray(m.keywords))
            .put("consequence", m.consequence).put("redemption", m.redemption)) } })
        .put("beats", JSONArray(beats)).put("turning_point", turning).put("climax", climax).put("resolution", resolution).put("moral", moral).put("clues", JSONArray(clues))
        .put("theme", theme).put("central_question", question).put("objects", JSONArray(objects)).put("villain", villain).put("twist", twist)
        .put("title_core", core).put("darkest", darkest).toString()

    companion object {
        /** AI का जवाब (JSON, आगे-पीछे फालतू टेक्स्ट भी हो सकता) -> योजना. किरदार न हों = null. भाग [total] के बराबर किए जाते हैं */
        fun parse(raw: String, total: Int): StoryBible? = try {
            val s = raw.replace(Regex("(?s)<think>.*?</think>"), "")
            val a = s.indexOf('{'); val b = s.lastIndexOf('}')
            if (a < 0 || b <= a) null else {
                val o = JSONObject(s.substring(a, b + 1))
                fun str(x: JSONObject, k: String) = x.opt(k)?.let { if (it is JSONArray) (0 until it.length()).joinToString(", ") { i -> it.optString(i) } else it.toString() }?.trim().orEmpty().let { if (it == "null") "" else it }
                val chars = o.optJSONArray("characters")?.let { arr -> (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i) }.map { c ->
                    CharProfile(str(c, "name"), str(c, "age"), str(c, "family"), str(c, "social"), str(c, "money"), str(c, "nature"), str(c, "good"),
                        str(c, "flaws"), str(c, "wants"), str(c, "fears"), str(c, "start"), str(c, "change"), str(c, "end"), str(c, "purpose"), str(c, "condition"))
                }.filter { it.name.isNotBlank() } }.orEmpty()
                if (chars.isEmpty()) null else {
                    val ms = o.optJSONArray("mistakes")?.let { arr -> (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i) }.map { m ->
                        val kw = m.optJSONArray("keywords")?.let { k -> (0 until k.length()).map { k.optString(it).trim() } } ?: str(m, "keywords").split(',').map { it.trim() }
                        Mistake(str(m, "who"), str(m, "what"), kw.filter { it.length >= 2 }.take(6), str(m, "consequence"), str(m, "redemption"))
                    }.filter { it.who.isNotBlank() && it.what.isNotBlank() } }.orEmpty()
                    val raw0 = o.optJSONArray("beats")?.let { arr -> (0 until arr.length()).map { arr.optString(it).trim() } }.orEmpty().filter { it.isNotBlank() }
                    StoryBible(str(o, "title"), str(o, "hook"), str(o, "timeline"), chars, ms, fit(raw0, total),
                        str(o, "turning_point"), str(o, "climax"), str(o, "resolution"), str(o, "moral"), clues(o),
                        str(o, "theme"), str(o, "central_question"), o.optJSONArray("objects")?.let { x -> (0 until x.length()).map { x.optString(it).trim() }.filter { it.isNotBlank() && it != "null" }.take(10) }.orEmpty(),
                        str(o, "villain"), str(o, "twist"), str(o, "title_core"), str(o, "darkest"))
                }
            }
        } catch (_: Exception) { null }

        /** "clues": ["…", …] या [{"clue","answer","part"}] -> "सुराग → जवाब (भाग N)" */
        private fun clues(o: JSONObject): List<String> {
            val a = o.optJSONArray("clues") ?: return emptyList()
            return (0 until a.length()).mapNotNull { i ->
                val c = a.optJSONObject(i)
                if (c == null) a.optString(i).trim().takeIf { it.isNotBlank() && it != "null" }
                else {
                    val q = c.optString("clue").trim(); val ans = c.optString("answer").trim(); val p = c.optString("part").trim()
                    if (q.isBlank()) null else q + (if (ans.isNotBlank()) " → $ans" else "") + (if (p.isNotBlank() && p != "null") " (भाग $p)" else "")
                }
            }.take(12)
        }

        /** घटनाएँ ठीक [total] - ज़्यादा = आख़िरी में जोड़ो, कम = खाली (उस भाग में AI खुद आगे बढ़ाए) */
        fun fit(b: List<String>, total: Int): List<String> = when {
            total <= 0 -> emptyList()
            b.size == total -> b
            b.size > total -> b.take(total - 1) + b.drop(total - 1).joinToString(" फिर ")
            else -> b + List(total - b.size) { "" }
        }
    }
}

/** योजना बनाने वाली माँग */
object StoryPlanner {
    val SYSTEM = """
You are the planning mind of a professional Hindi YouTube story script writer. Before any story is written you prepare a private STORY PLAN. Reply with ONLY one JSON object, no markdown, no explanation.
JSON keys:
"title": attractive Hindi title,
"hook": the opening hook - the EXACT first line of the story, really powerful in the story's language (a shock, a strange sight, a hard question or a sharp line of dialogue that stops the viewer from scrolling; an event, question, mystery or emotional situation that makes the viewer curious; new for this story; never a slow description),
"timeline": total time span of the story and its phases in Hindi (e.g. "3 महीने: पहला महीना - …; दूसरा - …; तीसरा - …") - the events of each phase must really fit that time,
"characters": array of the main and important supporting characters, each {"name","age","family","social","money","nature","good","flaws","wants","fears","start","change","end","purpose","condition"} (Hindi; "condition" = blind / sick / poor / illiterate / educated etc. and what this person CAN and CANNOT do - every line must obey it; "start"/"change"/"end" = behaviour at the start, how and WHY it changes slowly, personality at the end; "purpose" = what this character DOES for the story - no character only for a name),
"mistakes": array of every wrong act in the story, each {"who","what","keywords","consequence","redemption"} - "who" is exactly one character name, "keywords" 1-4 short Hindi words that will appear when this mistake is talked about (e.g. ["मिलावट","अनाज"]), "consequence" = real harm and how the truth comes out, "redemption" = what the doer DOES to repair it (accepts, apologises to the affected, repays loss, works honestly) - or the price he pays if he does not change,
"beats": array with EXACTLY the given number of parts; each item = what happens in that part (1-2 Hindi sentences), following: hook → introduction → main conflict → development → emotional moments → turning point → climax → resolution → ending (adapt to the story type, do not force),
"turning_point", "climax", "resolution": one Hindi sentence each,
"moral": the deep lesson of THIS story in one Hindi sentence (not generic like "लालच मत करो"),
"clues": array of EVERY mystery, clue or doubt the story will raise (a stranger, new money, a secret expense, an old matter...), each {"clue","answer","part"} - "answer" = the clear, believable truth behind it (illness, debt, being forced, a sacrifice...), "part" = the part number where it is answered; none may stay unanswered,
"theme": what the title promises in one Hindi sentence (the whole story must truly be about it; a "small mistake" title = a small, believable mistake),
"central_question": the question or mystery the first scene raises (answered clearly before the end),
"objects": array of key objects, each "चीज़ - किसकी - कहाँ रहती - कहानी में कब काम आती" (ownership never changes without a shown reason),
"villain": who he is, what he wants, the words that will make the audience angry, and the real shown scene that defeats him (never him simply giving up) - or "कोई नहीं" only if the story truly needs none,
"twist": the twist the reader cannot predict + the parts where its fair clues are planted earlier (10+ minutes: 2-3 twists, 20-30 minutes: 3-5 - list them all),
"title_core": the central object, phrase or idea of the title in 1-4 Hindi words (it appears in the opening, returns in the middle and gets its emotional payoff in the ending),
"darkest": the darkest moment near 70% of the story where all hope seems lost, and the believable way out that follows (one Hindi sentence).
Rules: original story, no copying; the timeline says clearly how much time passes between parts (days / months) so no one later says "कल" about an event a month old; anyone who disappears or hides something has a real, believable reason; each character's nature stays the same unless an event changes it; character change is gradual and caused by events; every supporting character has a purpose; every mistake has a consequence and its doer's own redemption or price; time span is realistic; no coincidence solves the conflict; do not repeat the usual template (father + three sons + land division + panchayat ending, greedy brother, etc.).
""".trim()

    fun request(topic: String, minutes: Int, total: Int, chars: Int?, genre: String, styles: List<StoryStyle>, shapeExtra: String, refExtra: String): String = buildString {
        append("कहानी का विषय / निर्देश: ").append(topic.trim().ifBlank { "(कोई विषय नहीं - खुद एक सच्चा, दिल को छूने वाला विषय चुनो)" })
        append("\nलंबाई: $minutes मिनट, कुल भाग (beats): $total")
        if (chars != null) append("\nकिरदार: ठीक $chars नाम वाले किरदार")
        if (genre.isNotBlank()) append("\nप्रकार: $genre")
        append(StoryStyle.extra(styles)).append(shapeExtra).append(refExtra)
        append("\n\nReturn ONLY the JSON plan with exactly $total beats.")
    }
}

// ====================================================================== 3. Moral: (अनिवार्य फ़ॉर्मेट)
object StoryMoral {
    const val HEAD = "Moral:"
    private val LINE = Regex("""^\s*[*#>\-•\s]*(moral|मोरल|मॉरल|सीख|शिक्षा|कहानी की सीख|नैतिक शिक्षा|सबक)\s*[*]*\s*[:：]\s*[*]*\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val END_HEAD = Regex("""^\s*[*#\s]*(समाप्त|समाप्ति|अंत|the end|end|निष्कर्ष|कहानी समाप्त)\s*[:：।.!]*\s*[*]*\s*$""", RegexOption.IGNORE_CASE)
    val GENERIC = listOf("हमेशा अच्छा बनो", "लालच मत करो", "माता-पिता का सम्मान करो", "लालच बुरी बला है", "सच्चाई की हमेशा जीत होती है",
        "बुरे काम का बुरा नतीजा", "हमें हमेशा सच बोलना चाहिए", "मेहनत का फल मीठा होता है")
    const val MIN_CHARS = 60

    fun isHead(label: String) = LINE.matches(label.trim() + ":")

    /** (कहानी, moral) - moral न मिले = (वैसा ही, "") */
    fun split(text: String): Pair<String, String> {
        val ls = text.lines()
        val i = ls.indexOfLast { LINE.matches(it) }
        if (i < 0) return text.trim() to ""
        val first = LINE.find(ls[i])?.groupValues?.get(2)?.trim().orEmpty()
        val moral = (listOf(first) + ls.drop(i + 1)).map { it.trim().trim('*') }.filter { it.isNotEmpty() }.joinToString("\n").trim()
        var story = ls.take(i)
        while (story.isNotEmpty() && (story.last().isBlank() || END_HEAD.matches(story.last()))) story = story.dropLast(1)
        return story.joinToString("\n").trim() to moral
    }

    /** "Moral:" ठीक इसी रूप में, अलग लाइन पर, सबसे आख़िर में */
    fun format(story: String, moral: String): String = if (moral.isBlank()) story.trim() else story.trim() + "\n\n" + HEAD + "\n" + moral.trim()

    /** बीच के भाग में moral = हटाओ (सिर्फ़ आख़िर में) */
    fun stripFromMiddle(text: String): String = split(text).first

    /** आम/छोटी सीख = दोबारा लिखवाओ */
    fun weak(moral: String): Boolean {
        val m = moral.trim()
        if (m.length < MIN_CHARS) return true
        val core = m.replace(Regex("[।.!\\s]+"), " ").trim()
        return GENERIC.any { g -> core == g || (core.length < g.length + 25 && core.contains(g)) }
    }

    fun request(bible: StoryBible?, title: String, ending: String): String =
        "कहानी \"$title\" पूरी हो चुकी है। इसका आख़िरी हिस्सा:\n<<<\n${ending.takeLast(2500)}\n>>>\n" +
            (bible?.moral?.takeIf { it.isNotBlank() }?.let { "योजना में सीख का विचार: $it\n" } ?: "") +
            "अब इस कहानी की गहरी, साफ़, असरदार सीख 2-4 वाक्यों में लिखो - कहानी की घटनाओं और किरदारों से जुड़ी हुई, आम बात नहीं (जैसे \"लालच मत करो\" नहीं). " +
            "पहली लाइन ठीक \"$HEAD\" और उसके नीचे सीख। और कुछ नहीं।"
}

// ====================================================================== 4. code से जाँच (हर भाग + पूरी कहानी)
object StoryCheck {
    const val SEVERE_LOW = 55      // इससे कम संवाद = नरेशन बहुत ज़्यादा
    const val SEVERE_HIGH = 93     // इससे ज़्यादा संवाद = नरेशन लगभग नहीं
    const val LATIN_MAX = 3
    private val LATIN = Regex("""\b[A-Za-z]{2,}\b""")
    /** साफ़ क़बूल (किसी भी गलती-शब्द के साथ) / "मैंने" सिर्फ़ गलती के मुख्य शब्द (पहला keyword) के साथ */
    private val CONFESS = listOf("मेरी गलती", "मेरी ग़लती", "हमरी गलती", "हमारी गलती", "मैंने ही", "मैने ही", "हमने ही", "मुझसे गलती", "हमसे गलती", "मुझसे ग़लती", "माफ़ कर", "माफ कर")
    private val I_DID = listOf("मैंने", "मैने", "हमने", "हम ने")
    private val TIME = Regex("""(दिन|हफ़्ते|हफ्ते|हफ़्ता|हफ्ता|महीने|महीना|महीनों|साल|बरस|मौसम)\s*(बाद|बीत|गुज़र|गुजर|निकल|हो गए|हो गया|बीते)""")
    private val SENT = Regex("""[^।!?\n]+[।!?]?""")
    /** इनकार, सवाल, शक = गलती का इल्ज़ाम नहीं (रहस्य में ग़लत शक कहानी का हिस्सा हो सकता) */
    private val DOUBT = Regex("""नहीं|नाहीं|न की|ना की|शक|शायद|लगता|क्या|कहीं|झूठ|इल्ज़ाम|इल्जाम|बदनाम""")

    data class Issue(val severe: Boolean, val text: String)

    /** कहानी में अंग्रेज़ी शब्द ("Moral" छोड़कर) */
    fun latin(text: String): List<String> = LATIN.findAll(text).map { it.value }.filter { !it.equals("Moral", true) }.distinct().toList()

    /** लेबल वाला बोलने वाला (नरेशन नहीं) */
    private fun speaker(line: String): String? {
        val t = line.trim()
        if (StoryCraft.isNarration(t) || StoryCraft.isCue(t)) return null
        return StoryCraft.names(t).firstOrNull()
    }

    private fun same(a: String, b: String): Boolean {
        val x = a.trim(); val y = b.trim()
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || x.startsWith(y) || y.startsWith(x) || x.split(' ').first() == y.split(' ').first()
    }

    /** योजना के किरदारों में है? */
    fun known(name: String, bible: StoryBible) = bible.names().any { same(it, name) }

    /**
     * गलती किसी और के नाम: (1) कोई दूसरा किरदार "मैंने…मिलावट" कहकर गलती माने; (2) वाक्य में "<दूसरा नाम> ने … मिलावट" और असली करने वाले का नाम नहीं.
     */
    fun misattributed(text: String, bible: StoryBible): List<String> {
        val out = LinkedHashSet<String>()
        val names = bible.names()
        for (m in bible.mistakes) {
            if (m.keywords.isEmpty()) continue
            for (line in text.lines()) {
                if (m.keywords.none { line.contains(it) }) continue
                val sp = speaker(line)
                val said = line.substringAfter(':', line)
                if (sp != null && !same(sp, m.who) && known(sp, bible) && (CONFESS.any { said.contains(it) } || (I_DID.any { said.contains(it) } && said.contains(m.keywords.first()))) && !said.contains(m.who.split(' ').first()) && !DOUBT.containsMatchIn(said))
                    out.add("$sp अपनी गलती की तरह \"${m.what}\" मान रहा है, पर यह गलती ${m.who} की है")
                for (s in SENT.findAll(said).map { it.value }) {
                    if (m.keywords.none { s.contains(it) } || s.contains(m.who.split(' ').first()) || s.trimEnd().endsWith("?") || DOUBT.containsMatchIn(s)) continue
                    names.filter { !same(it, m.who) }.firstOrNull { n -> s.contains(n.split(' ').first() + " ने") }?.let { n ->
                        out.add("\"${s.trim().take(70)}\" - यहाँ \"${m.what}\" $n के नाम है, पर यह गलती ${m.who} की है")
                    }
                }
            }
        }
        return out.toList().take(4)
    }

    /** इस भाग में बोलने वाले जो योजना में नहीं (अचानक आए किरदार) */
    fun strangers(text: String, bible: StoryBible): List<String> =
        text.lines().mapNotNull { speaker(it) }.distinct().filter { !known(it, bible) && !StoryMoral.isHead(it) }

    /** एक भाग की जाँच. severe = वही भाग एक बार दोबारा लिखवाओ */
    fun part(text: String, n: Int, total: Int, bible: StoryBible?, earlier: List<String>): List<Issue> {
        val out = mutableListOf<Issue>()
        val d = StoryCraft.dialogueShare(text)
        val words = StoryPlan.wordCount(text)
        if (words > 120 && d < SEVERE_LOW) out.add(Issue(true, "only about $d% dialogue - too much narration; bring it to about 70-80% dialogue"))
        if (words > 120 && d > SEVERE_HIGH) out.add(Issue(true, "about $d% dialogue and almost no narration - add 20-30% narration (place, thoughts, cause and result, mood) between dialogues"))
        val en = latin(text)
        if (en.size > LATIN_MAX) out.add(Issue(true, "English words used: ${en.take(8).joinToString()} - write them in Hindi"))
        else if (en.isNotEmpty()) out.add(Issue(false, "avoid English words: ${en.joinToString()}"))
        val rep = StoryCraft.repeats(earlier + text)
        if (rep.isNotEmpty()) out.add(Issue(rep.size >= 2, "repeated dialogue: " + rep.joinToString("; ") { r -> "\"${r.take(60)}\"" }))
        val cl = StoryCraft.cliches(text)
        if (cl.isNotEmpty()) out.add(Issue(false, "stock phrases: " + cl.joinToString()))
        // 3 दिसंबर 2026: लंबे संवाद, किताबी शब्द, महीना बीतने पर "कल"
        out.addAll(StoryFix.issues(text))
        // 3 दिसंबर 2026 सुबह (नियम 14): मराठी शब्द, सार-वाक्य, संवाद में नरेटर-वाक्य, दोहराई प्रतिक्रिया
        out.addAll(StoryReview.issues(text, earlier))
        if (bible != null) {
            misattributed(text, bible).forEach { out.add(Issue(true, "MISTAKE GIVEN TO THE WRONG PERSON: $it")) }
            val st = strangers(text, bible)
            if (st.isNotEmpty()) out.add(Issue(false, "new speaking characters not in the plan: ${st.joinToString()} - set them up properly or keep them minor"))
        }
        val (_, moral) = StoryMoral.split(text)
        if (n < total && moral.isNotBlank()) out.add(Issue(false, "moral written in a middle part (removed)"))
        if (n == total && moral.isBlank()) out.add(Issue(false, "no Moral: at the end"))
        return out
    }

    /** कम = बेहतर (बड़ी गड़बड़ 3 अंक) */
    fun score(issues: List<Issue>): Int = issues.size + 2 * issues.count { it.severe }

    fun note(issues: List<Issue>): String = if (issues.isEmpty()) "" else issues.joinToString("; ") { it.text }

    /** पूरी कहानी: AI जाँच के लिए code की पकड़ (समय-रेखा, बिना काम के किरदार, गलती का परिणाम, गलत नाम) */
    fun whole(parts: List<String>, bible: StoryBible?): List<String> {
        val all = parts.joinToString("\n")
        val out = mutableListOf<String>()
        val d = StoryCraft.dialogueShare(all)
        if (d < 65 || d > 85) out.add("कुल संवाद लगभग $d% (लक्ष्य 70-80%, नरेशन 20-30%)")
        if (bible == null) return out
        val unused = bible.names().filter { n -> !all.contains(n.split(' ').first()) }
        if (unused.isNotEmpty()) out.add("योजना के ये किरदार कहानी में आए ही नहीं: ${unused.joinToString()}")
        val months = Regex("""([0-9०-९]+|दो|तीन|चार|पाँच|पांच|छह|छः)\s*(महीने|महीना|साल)""").find(bible.timeline)
        if (months != null && TIME.findAll(all).count() < 2) out.add("योजना में समय \"${months.value}\" है, पर कहानी में समय बीतना (हफ़्ते/महीने बाद…) मुश्किल से दिखता है")
        val tail = parts.takeLast(2).joinToString("\n")
        bible.mistakes.filter { m -> !tail.contains(m.who.split(' ').first()) }.forEach { m -> out.add("${m.who} की गलती (\"${m.what}\") का परिणाम/सुधार आख़िरी हिस्से में नहीं दिखता") }
        parts.forEachIndexed { i, p -> misattributed(p, bible).forEach { out.add("भाग ${i + 1}: $it") } }
        // 3 दिसंबर 2026 सुबह (नियम 14): पहला सवाल / शीर्षक / दोहराई प्रतिक्रिया - AI जाँच के लिए
        if (bible.question.isNotBlank()) out.add("पहले सीन का सवाल - \"${bible.question}\" - क्या अंत से पहले साफ़ जवाब मिला? (B)")
        if (bible.theme.isNotBlank()) out.add("शीर्षक का वादा - \"${bible.theme}\" - क्या पूरी कहानी सच में इसी पर है? (A)")
        StoryReview.beatRepeats(parts).takeIf { it.isNotEmpty() }?.let { out.add("एक ही प्रतिक्रिया/सीन-संकेत बार-बार: " + it.joinToString("; ") + " (E)") }
        if (bible.clues.isNotEmpty()) out.add("योजना के सुराग - हर एक का साफ़ जवाब कहानी में मिला? जाँचो: " + bible.clues.joinToString("; "))
        return out
    }
}

// ====================================================================== 5. पूरी कहानी की अलग AI जाँच → सुधार
object StoryQuality {
    const val MAX_FIX = 2
    /** जाँच के लिए कहानी बहुत लंबी = हर भाग का शुरू + आख़िर (टोकन) */
    const val MAX_CHARS = 60000

    val SYSTEM = """
You are a strict senior script editor for Hindi YouTube story scripts. You get the writer's private plan, problems found by code, and the full story in numbered parts. Check silently:
narration/dialogue balance (about 20-30% narration, 70-80% dialogue); opening hook; unnecessary dialogue; missing narration detail; names and relations consistent; who made which mistake is clear and never given to someone else; every mistake shows its consequence; character change is gradual and natural; timeline and continuity (stated durations match the events); supporting characters have a purpose; climax is strong; every main problem is resolved; the moral is connected and strong and written at the very end under "Moral:"; no unnecessary repetition; nothing feels artificial or AI-written.
Also check (owner's rules, 3 December 2026): time order is clear and every scene starts with its time in narration, and nobody says "कल" about an event a month or more old; EVERY clue, mystery or doubt (stranger, new money, secret expense, old matter) is clearly answered by the end; a disappearance or secret has a real, believable reason (illness, debt, being forced, sacrifice), taking one's own thing is not called "चोरी", a long silence (e.g. six months) is believably explained; each character keeps his nature unless the story shows why it changes; dialogue lines are short (10-15 words) with no bookish words and each character sounds different; narration is short and simple; the ending is not forced or filmy, no character states the lesson, and the lesson does not go against the story (the one who broke trust does not preach trust); spelling is correct.
${StoryReview.AUDIT}
${StoryRetention.AUDIT}
${StoryDkWriter.AUDIT}
Reply with ONLY JSON: {"issues":[{"part":<number>,"problem":"<short Hindi>","fix":"<exact instruction in Hindi or English for rewriting that part>"}]} - only real problems that need a rewrite, most important first, at most 6. If the story is fine reply {"issues":[]}.
""".trim()

    fun story(parts: List<String>): String {
        val full = parts.mapIndexed { i, p -> "[भाग ${i + 1}]\n" + p.trim() }.joinToString("\n\n")
        if (full.length <= MAX_CHARS) return full
        val per = MAX_CHARS / parts.size.coerceAtLeast(1)
        return parts.mapIndexed { i, p -> "[भाग ${i + 1}]\n" + (if (p.length <= per) p.trim() else p.take(per * 2 / 3) + "\n…\n" + p.takeLast(per / 3)) }.joinToString("\n\n")
    }

    fun request(bible: StoryBible?, findings: List<String>, parts: List<String>): String = buildString {
        if (bible != null) append(bible.brief()).append("\n\n")
        if (findings.isNotEmpty()) append("CODE FOUND THESE POSSIBLE PROBLEMS (verify):\n").append(findings.joinToString("\n") { "- $it" }).append("\n\n")
        append("FULL STORY:\n<<<\n").append(story(parts)).append("\n>>>\nReturn only the JSON.")
    }

    data class Fix(val part: Int, val problem: String, val fix: String)

    /** code की पकड़ जिनमें भाग पता है ("भाग k: …") + गलती का परिणाम न दिखना (आख़िरी भाग) */
    fun codeFixes(findings: List<String>, total: Int): List<Fix> = findings.mapNotNull { f ->
        val m = Regex("""^भाग (\d+): (.+)$""").find(f)
        when {
            m != null -> m.groupValues[1].toIntOrNull()?.takeIf { it in 1..total }?.let { Fix(it, m.groupValues[2], "गलती सिर्फ़ उसी किरदार के नाम रहे जिसने की - नाम ठीक करो") }
            f.contains("परिणाम/सुधार") -> Fix(total, f, "दिखाओ कि गलती करने वाले ने नुकसान झेला/सच माना, माफ़ी माँगी, नुकसान भरा और काम से बदला")
            else -> null
        }
    }

    /** सुधरा भाग तभी लो जब छोटा न हुआ हो, जाँच में बिगड़ा न हो, और आख़िरी भाग में Moral बचा हो */
    fun better(old: String, new: String, k: Int, total: Int, bible: StoryBible?, parts: List<String>, opts: StoryOptions? = null): Boolean {
        if (new.isBlank() || StoryPlan.wordCount(new) * 10 < StoryPlan.wordCount(old) * 6) return false
        if (k == total && (opts?.moralLine ?: true) && StoryMoral.split(new).second.isBlank()) return false
        val before = parts.take(k - 1)
        // 3 दिसंबर 2026: फ़ॉर्म की settings (भाषा/अनुपात) के हिसाब से जाँच
        fun check(t: String) = StoryCheck.part(t, k, total, bible, before).let { i -> opts?.adjust(i, t, k) ?: i }
        return StoryCheck.score(check(new)) <= StoryCheck.score(check(old))
    }

    fun parse(raw: String, total: Int): List<Fix> = try {
        val s = raw.replace(Regex("(?s)<think>.*?</think>"), "")
        val a = s.indexOf('{'); val b = s.lastIndexOf('}')
        if (a < 0 || b <= a) emptyList() else {
            val arr = JSONObject(s.substring(a, b + 1)).optJSONArray("issues") ?: JSONArray()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
                val p = o.optInt("part", -1)
                if (p !in 1..total) null else Fix(p, o.optString("problem").trim(), o.optString("fix").trim())
            }.filter { it.problem.isNotBlank() || it.fix.isNotBlank() }
        }
    } catch (_: Exception) { emptyList() }

    /** किन भागों को सुधारना है (एक भाग की सारी बातें साथ), ज़्यादा से ज़्यादा [MAX_FIX] */
    fun pick(fixes: List<Fix>): Map<Int, List<Fix>> = fixes.groupBy { it.part }.entries.take(MAX_FIX).associate { it.key to it.value }

    /** एक भाग का सुधार - सिर्फ़ आस-पास के भाग (टोकन) + योजना */
    fun rewrite(bible: StoryBible?, parts: List<String>, part: Int, problems: List<String>): String = buildString {
        if (bible != null) append(bible.brief()).append("\n\n")
        parts.getOrNull(part - 2)?.let { append("[भाग ${part - 1} - पहले का, वैसा ही रहेगा]\n").append(it.takeLast(1500)).append("\n\n") }
        append("[भाग $part - इसे दोबारा लिखना है]\n").append(parts[part - 1]).append("\n\n")
        parts.getOrNull(part)?.let { append("[भाग ${part + 1} - बाद का, वैसा ही रहेगा]\n").append(it.take(1200)).append("\n\n") }
        append("Rewrite ONLY part $part of ${parts.size}, fixing: ").append(problems.joinToString("; ")).append(". ")
        append("Keep the same story events, names and length (about ${StoryPlan.wordCount(parts[part - 1])} words); it must connect smoothly with the parts before and after; same format (नरेशन: lines, name (tone): dialogue, sound cues in brackets); about 70-80% dialogue and 20-30% narration; no English words. ")
        append("Every dialogue at most 10-15 words, no bookish words, time of each scene clear in narration, every character keeps his nature. ")
        append(if (part == parts.size) "This is the LAST part: keep the ending and finish with a line \"Moral:\" and the moral under it." else "Do not write any moral in this part.")
        append(" Output only the rewritten story text of part $part - no heading, no notes.")
    }
}

/** लंबी कहानी में टोकन: भाग 1 + आख़िरी [KEEP] भाग पूरे; बीच के भाग = उनकी घटना + आख़िरी लाइनें (एक जोड़ी में) */
object StoryWindow {
    const val KEEP = 4
    const val TAIL = 220

    /** पूरे भेजे जाने वाले भाग (0 से) */
    fun keep(size: Int, keep: Int = KEEP): Set<Int> =
        if (size <= keep + 1) (0 until size).toSet() else (setOf(0) + (size - keep until size))

    /** बीच के छूटे भागों का छोटा सार (user, model) - कोई न छूटा = null */
    fun summary(parts: List<String>, keep: Set<Int>, bible: StoryBible?): Pair<String, String>? {
        val gone = parts.indices.filter { it !in keep }
        if (gone.isEmpty()) return null
        val a = gone.first() + 1; val b = gone.last() + 1
        val u = "Parts $a-$b are already written (shortened here to save space). What happened in them:\n" + gone.joinToString("\n") { i ->
            "भाग ${i + 1}: " + (bible?.beat(i + 1)?.takeIf { it.isNotBlank() }?.let { "$it | " } ?: "") + "अंत: …" + parts[i].trim().takeLast(TAIL).replace('\n', ' ')
        } + "\nRemember these events, names, relations and who did what."
        return u to "ठीक है — भाग $a से $b तक की घटनाएँ, नाम, रिश्ते और किसने क्या किया, सब वैसे ही आगे चलेंगे।"
    }
}

/** 2 दिसंबर 2026 रात: नियम 12 - पहले के नियमों से टकराव हो तो यही मान्य */
object StoryAdvanced {
    val RULES = """
12. DKAI ADVANCED STORY SYSTEM (2 December 2026, night) - OVERRIDES rules 1-11 wherever they differ
Work like a professional YouTube story script writer who keeps viewers from the first line to the last: original stories with emotion, family relations, village life, social problems, conflict, mystery, dramatic turns, character growth and a strong moral at the end.
NARRATION 20-30% / DIALOGUE 70-80% (a goal, not a rigid rule; it may shift a little with the scene): tell the story like a good YouTube story narrator, not only people talking. Narration (lines starting "नरेशन:") describes the village and surroundings, the characters' condition and life, what a character is thinking, natural transitions, the cause and result of events, emotional situations, weather, house, field, market, panchayat, and the mood of tension, fear, sorrow, joy and hope; it presents the big turns with impact. Never long runs of dialogue in a scene - put narration between dialogues to explain events and feelings.
DIALOGUE: short, natural, true to each person (poor, rich, elder, farmer, labourer, villager). Not everything must be explained in dialogue. Never make several characters say the same thing. Emotion without over-drama. Dialogue moves the story, never fills words.
CHARACTERS: follow the STORY PLAN's character profiles. A character's mistake NEVER moves to another character (if राघव mixed the grain, मोहन must never be said to have done it; the one who withheld wages is the one who confesses it). Change is gradual and caused by events - a greedy man does not turn good after one event; repentance shows in deeds, not only words; the wrong-doer faces the result of his acts.
MISTAKE → CONSEQUENCE → REDEMPTION: every mistake shows its harm to others, the truth coming out, the doer accepting it, apologising to those affected, repairing the loss where possible and earning trust back by acting rightly. Mere forgiveness is not enough - the change is proved by actions.
SUPPORTING CHARACTERS each have a purpose (a wife questions a wrong decision, an elder gives advice from experience, a labourer's condition makes the rich man see his wrong, a neighbour helps solve a problem, a woman saves the family from breaking).
REAL EMOTION: sorrow and poverty, family love, parents' sacrifice, tension between brothers, greed, betrayal, humanity, regret, struggle, hope, forgiveness and reform - each in the right place; not crying or shouting in every scene; include small real moments that make people feel human.
TIMELINE: if the story gives a time (e.g. three months), show that time passing through events and narration, phase by phase; every arrival or move of a character is explained.
RETENTION: a fresh hook from this story's own plot; main conflict set early; problems grow; small mysteries and new turns along the way; no unnecessary events; the climax is the result of the most important events; the ending resolves every main problem and shows how the characters changed - never an abrupt end.
MORAL - MUST FOLLOW: after the story ends, the very last thing in the LAST part is a line with exactly "Moral:" and below it the lesson in 2-4 short, clear, powerful lines tied to this story's events and characters - deep, not generic ("हमेशा अच्छा बनो", "लालच मत करो" are not enough). No other final heading or explanation before "Moral:", nothing after it, and no moral in any other part.
STRUCTURE (adapt to the story type, never forced): title → opening hook → introduction → main conflict → development → emotional moments → turning point → climax → resolution → ending → Moral:.
ORIGINALITY: a reference story may teach structure, balance, emotion, pace, growth, conflict, climax and moral quality - never copy its dialogues, names, order of events or plot. Do not keep repeating the same father, three sons, land division, greedy brother or panchayat ending.
""".trim()
}
