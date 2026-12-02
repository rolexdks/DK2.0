package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject

/**
 * 2 दिसंबर 2026 (मालिक: "आवाज़ Gemini या ऑफ़लाइन - खुद चुनूँ; कस्टम मिनट / किरदार; हर कहानी अलग; 80% डायलॉग 20% नरेशन;
 * मुहावरे ठूँसे नहीं; किताबी भाषा नहीं, गाँव-देहात + पूरब (UP/बिहार/झारखंड) का मेल; लंबाई के हिसाब से ट्विस्ट-सस्पेंस, क्लाइमेक्स,
 * ताकतवर विलेन, आख़िर में पावरफुल मोरल; कभी एक ही ढर्रे पर नहीं").
 * पुराना [StoryPrompt.SYSTEM] वैसा ही (test ताला) - ये नियम उसके ऊपर जुड़ते हैं; विविधता/पिछली कहानियाँ/डायलॉग-अनुपात code से.
 * JUnit: StoryCraftDec2Test
 */
object StoryCraft {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 60
    const val MAX_CHARS = 15
    const val HISTORY_MAX = 40
    const val DIALOGUE_MIN = 70
    const val DIALOGUE_MAX = 90

    /** कहानी की आवाज़ किससे: AUTO = पहले जैसा (फ़ोन वाली मौजूद हो तो वही, नहीं तो Gemini) */
    enum class Tts(val hi: String) { AUTO("अपने-आप"), GEMINI("Gemini"), OFFLINE("ऑफ़लाइन (फ़ोन)") }

    fun tts(s: String?): Tts = Tts.values().firstOrNull { it.name == s } ?: Tts.AUTO

    private fun digits(s: String): Int? {
        val d = s.map { ch -> if (ch in '०'..'९') '0' + (ch - '०') else ch }.joinToString("").filter { it.isDigit() }
        return d.take(4).toIntOrNull()
    }

    /** "5", "५ मिनट", "2 min" -> मिनट (1-60); ग़लत = null */
    fun minutes(s: String): Int? = digits(s)?.takeIf { it in MIN_MINUTES..MAX_MINUTES }

    /** किरदार (1-15); खाली/ग़लत = null (AI खुद तय करे) */
    fun chars(s: String): Int? = digits(s)?.takeIf { it in 1..MAX_CHARS }

    // ------------------------------------------------------------------ हर कहानी अलग (code से चुनाव, पिछली से न टकराए)
    val SETTINGS = listOf("पूरब के किसी गाँव का टोला", "छोटा कस्बा और उसकी हाट", "शहर की मज़दूर बस्ती", "रेलवे स्टेशन के पास की बस्ती",
        "नदी किनारे का गाँव (बाढ़ का डर)", "ईंट-भट्ठे वाला इलाका", "सरकारी स्कूल वाला गाँव", "मंडी और आढ़तियों का बाज़ार",
        "गाँव से शहर आया परिवार", "पहाड़ी-जंगल से सटा गाँव (झारखंड जैसा)", "मेले-ठेले वाला कस्बा", "ढाबा और हाईवे")
    val VILLAINS = listOf("सूदखोर महाजन", "लालची सगा रिश्तेदार (ज़मीन-जायदाद के लिए)", "धोखेबाज़ ठेकेदार", "ढोंगी बाबा",
        "दबंग मुखिया का बेटा", "जलनखोर पड़ोसी", "मोबाइल/ऑनलाइन ठग गिरोह", "भ्रष्ट बाबू/दलाल", "दहेज का लोभी परिवार",
        "मीठा बोलने वाला दोस्त जो पीठ में छुरा घोंपे", "नकली दवा/मिलावट करने वाला व्यापारी", "बच्चों से काम कराने वाला सेठ")
    val SHAPES = listOf("सीधी कहानी, हर भाग में नया झटका", "शुरुआत अंत के एक दृश्य से, फिर पीछे से पूरी बात (फ़्लैशबैक)",
        "दो अलग राहें जो बीच में आकर टकराती हैं", "एक राज़ जो धीरे-धीरे खुलता है", "उल्टी गिनती - तय दिन तक सब ठीक करना है",
        "जिस पर सबको शक, वह बेकसूर निकले", "छोटी-सी गलती से बिगड़ती बात, फिर सुधार की लड़ाई")
    val HOOKS = listOf("चौंकाने वाली एक लाइन का डायलॉग", "रात का कोई रहस्यमय दृश्य", "रोते हुए किरदार की पुकार", "झगड़े के बीच से शुरुआत",
        "किसी चिट्ठी / फ़ोन कॉल / खबर से शुरुआत", "किसी के ग़ायब होने से शुरुआत")

    data class Pick(val setting: String, val villain: String, val shape: String, val hook: String)

    data class Past(val title: String, val topic: String, val names: List<String>, val villain: String, val shape: String, val setting: String, val at: Long)

    /** पिछली कहानियों में कम से कम इस्तेमाल हुआ, फिर बेतरतीब (seed) */
    fun pick(history: List<Past>, seed: Long): Pick {
        val r = java.util.Random(seed)
        fun <T> fresh(all: List<T>, used: List<T>): T {
            val recent = used.takeLast(all.size - 1).toSet()
            val left = all.filter { it !in recent }.ifEmpty { all }
            return left[r.nextInt(left.size)]
        }
        return Pick(fresh(SETTINGS, history.map { it.setting }), fresh(VILLAINS, history.map { it.villain }),
            fresh(SHAPES, history.map { it.shape }), fresh(HOOKS, emptyList()))
    }

    /** कहानी के किरदार (डायलॉग के लेबल "रामू (रोते हुए):" से) */
    fun names(text: String): List<String> = text.lines().mapNotNull { l ->
        LABEL.find(l.trim())?.groupValues?.get(1)?.trim()
    }.filter { it.length in 2..20 && it.lowercase() !in NOT_NAMES }.groupingBy { it }.eachCount()
        .entries.sortedByDescending { it.value }.map { it.key }.take(10)

    private val LABEL = Regex("""^([^\s:()"“]{2,20}(?:\s[^\s:()"“]{2,20})?)\s*(?:\([^)]{0,40}\))?\s*[:：]""")
    private val NOT_NAMES = setOf("शीर्षक", "title", "नरेशन", "narrator", "कथावाचक", "नोट")

    /** डायलॉग का हिस्सा (% अक्षर) - लेबल वाली लाइनें या उद्धरण चिह्न */
    fun dialogueShare(text: String): Int {
        val ls = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val all = ls.sumOf { it.length }
        if (all == 0) return 0
        val dia = ls.filter { LABEL.containsMatchIn(it) || it.startsWith("\"") || it.startsWith("“") }.sumOf { it.length }
        return dia * 100 / all
    }

    /** पिछले भाग का अनुपात गड़बड़ = अगले भाग की माँग में सुधार (अलग AI कॉल नहीं) */
    fun ratioNote(prev: String): String {
        val d = dialogueShare(prev)
        return when {
            prev.isBlank() -> ""
            d < DIALOGUE_MIN -> " The previous part had only about $d% dialogue - this part MUST be about 80% dialogue and only 20% narration."
            d > DIALOGUE_MAX + 5 -> " The previous part had almost no narration ($d% dialogue) - keep about 20% short narration for scene changes."
            else -> ""
        }
    }

    /** पहले भाग की माँग में जुड़ने वाली बात: किरदार, चुनाव, पिछली कहानियों से अलग */
    fun firstExtra(chars: Int?, pick: Pick, history: List<Past>): String = buildString {
        if (chars != null) append("\nCHARACTERS: use exactly $chars named characters (plus the narrator). Every one of them must matter to the plot.")
        append("\nTHIS STORY'S OWN SHAPE (picked so it differs from earlier stories - follow it unless the user's topic clearly says otherwise):")
        append("\n- जगह: ${pick.setting}\n- विलेन: ${pick.villain}\n- बनावट: ${pick.shape}\n- शुरुआत: ${pick.hook}")
        val recent = history.takeLast(12)
        if (recent.isNotEmpty()) {
            append("\nEARLIER STORIES (already written - the new story must be COMPLETELY different: new plot, new conflict, new twist, new villain, NO reused character names):")
            recent.forEach { p -> append("\n- \"${p.title.take(60)}\"" + (if (p.names.isNotEmpty()) " (names: ${p.names.take(5).joinToString()})" else "")) }
        }
    }

    // ------------------------------------------------------------------ रेफरेंस कहानी: सिर्फ़ अंदाज़, नक़ल नहीं (code से जाँच)
    const val REF_MAX = 6000
    const val COPY_WORDS = 7

    /** पहले भाग की माँग में रेफरेंस (लंबी हो तो शुरुआत + आख़िर) */
    fun refExtra(ref: String): String {
        val r = ref.trim()
        if (r.isBlank()) return ""
        val cut = if (r.length <= REF_MAX) r else r.take(REF_MAX * 2 / 3) + "\n…\n" + r.takeLast(REF_MAX / 3)
        return "\nREFERENCE STORY FROM THE USER (style/genre inspiration ONLY - follow rule 9 REFERENCE STORY: everything new, nothing copied):\n<<<\n$cut\n>>>"
    }

    private fun words(t: String) = t.lowercase().split(Regex("""[\s\p{Punct}।॥“”"'‘’]+""")).filter { it.isNotBlank() }

    /** रेफरेंस से हूबहू उठाए टुकड़े (लगातार [COPY_WORDS] शब्द एक जैसे) */
    fun copied(ref: String, text: String, n: Int = COPY_WORDS): List<String> {
        if (ref.isBlank() || text.isBlank()) return emptyList()
        val rw = words(ref); val tw = words(text)
        if (rw.size < n || tw.size < n) return emptyList()
        val grams = HashSet<String>()
        for (i in 0..rw.size - n) grams.add(rw.subList(i, i + n).joinToString(" "))
        val out = LinkedHashSet<String>()
        var i = 0
        while (i <= tw.size - n) {
            val g = tw.subList(i, i + n).joinToString(" ")
            if (g in grams) { out.add(g); i += n } else i++
        }
        return out.toList()
    }

    /** AI जैसे लगने वाले घिसे वाक्यांश */
    val CLICHES = listOf("एक बार की बात है", "बहुत समय पहले की बात", "दिल को छू लेने वाला", "दिल को छू लेने वाली", "इस कहानी से हमें यह सीख मिलती है",
        "आँखों से आँसुओं की धारा", "उसकी आँखों में चमक आ गई", "मानो समय थम गया", "यह सुनकर सब हैरान रह गए")

    fun cliches(text: String): List<String> = CLICHES.filter { text.contains(it) }

    /** पिछले भाग की कमियाँ (नक़ल / घिसे वाक्य) -> अगले भाग की माँग में (अलग AI कॉल नहीं) */
    fun fixNote(ref: String, prev: String): String {
        val c = copied(ref, prev).take(4); val k = cliches(prev)
        return (if (c.isNotEmpty()) " Some lines matched the reference story (" + c.joinToString("; ") { "\"$it\"" } + ") - from now on write everything in new words." else "") +
            (if (k.isNotEmpty()) " Avoid stock AI phrases like " + k.joinToString { "\"$it\"" } + "." else "")
    }

    /** मालिक के नए नियम - पुराने [StoryPrompt.SYSTEM] के बाद जुड़ते हैं, टकराव में यही मान्य */
    val RULES = """
9. Owner's rules (December 2026) - these OVERRIDE anything above where they differ
LANGUAGE: Zero bookish/literary (किताबी) Hindi - not even a little. Write the everyday Hindi that people in villages and small towns really speak. Add only a LIGHT touch of the UP / Bihar / Jharkhand TONE (a word or turn of phrase here and there in some characters' dialogue, e.g. "काहे", "तनिक", "भइया", "अम्मा", "का हुआ", "चलो न") - just the flavour. Do NOT write in Bhojpuri or any full dialect, and do not fill lines with dialect words; the story stays in plain spoken Hindi that every Hindi listener understands. Narration in plain spoken Hindi.
DIALOGUE 80% / NARRATION 20%: hold this in EVERY part, not just overall.
PROVERBS / IDIOMS: only where a character would really say it in that moment (usually an elder, in anger, or at a turning point). At most about one per part, often none. If it does not fit naturally, leave it out - the reader must never feel it was forced in.
VILLAIN: every story has one strong, believable villain (or a powerful opposing force) with a clear motive and real power over the hero; the villain's plans create the suspense and twists. No cartoon villain.
SUSPENSE AND TWISTS: by length - very short (1-3 min): one sharp turn; about 5 min: 1 twist; 10 min: 1-2; 20 min: 2; 30 min or more: 3 or more, each set up earlier. Suspense in every part.
CLIMAX AND MORAL: a strong climax near the end, then the ending, then ONE short, powerful moral (1-2 lines) that comes out of the events - never a long lecture.
WRITE LIKE A PROFESSIONAL HUMAN STORY WRITER, never like an AI: think like a seasoned writer - know each character's past, want and fear before they speak; show, don't tell; let people interrupt each other, leave things unsaid, joke in sad moments, repeat a word when angry; mix very short and longer lines; use small concrete details of that place (smell of the chulha, mud after rain, the bus horn, the phone with a cracked screen). Avoid AI habits: no stock openings like "एक बार की बात है" / "बहुत समय पहले", no "दिल को छू लेने वाला", no characters announcing their feelings in full sentences, no neat summary after every scene, no same emotion cue again and again, no perfectly balanced lists of three, no lecture before the end.
REFERENCE STORY (only if the user gives one): take ONLY its genre, mood, kind of emotion and pace as inspiration. Everything else must be NEW and yours: new title, new names, new place, new conflict, new villain, new dialogue, new twists, new suspense, new climax and a new moral. Never copy or lightly re-word any sentence, dialogue, scene order or twist from it - the new story must not match it anywhere, so it is fully original and safe to publish on YouTube (no copyright problem).
NEVER THE SAME PATTERN: do not reuse the usual template (poor hero - rich villain - sudden help - happy end). Change the conflict, the setting, the structure, who the hero is (child, woman, elder, young man...), and the kind of ending each time.
""".trim()

    fun system(base: String): String = base + "\n" + RULES

    // ------------------------------------------------------------------ पिछली कहानियाँ (JSON, prefs में)
    fun add(all: List<Past>, p: Past): List<Past> = (all.filterNot { it.title == p.title && it.at == p.at } + p).takeLast(HISTORY_MAX)

    fun json(all: List<Past>): String = JSONArray().apply {
        all.forEach { p ->
            put(JSONObject().put("t", p.title).put("o", p.topic).put("n", JSONArray(p.names)).put("v", p.villain).put("s", p.shape).put("g", p.setting).put("a", p.at))
        }
    }.toString()

    fun parse(s: String?): List<Past> = try {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val n = o.optJSONArray("n")
            Past(o.optString("t"), o.optString("o"), (0 until (n?.length() ?: 0)).map { n!!.optString(it) }, o.optString("v"), o.optString("s"), o.optString("g"), o.optLong("a"))
        }
    } catch (_: Exception) { emptyList() }
}
