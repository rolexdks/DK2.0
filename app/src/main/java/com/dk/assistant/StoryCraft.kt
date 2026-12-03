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
    const val DIALOGUE_MAX = 85   // 2 दिसंबर 2026 रात: नरेशन 20-30% (पहले 90)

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
    const val NO_VILLAIN = "बिना खलनायक की कहानी (हालात / गलतफ़हमी / अपना ही डर)"

    // 2 दिसंबर 2026 (मालिक की पटकथा-नियमावली): "जिस पर शक वो बेकसूर" जैसे घिसे ढांचे हटे; नए ढांचे हर बार अलग
    val SHAPES = listOf("सीधी घटना, हर दृश्य में नया झटका", "पीछे मुड़कर देखती कहानी (अंत के एक दृश्य से शुरू, फिर पूरी बात)",
        "एक ही रात की कहानी", "चिट्ठी या फ़ोन पर टिकी कहानी", "दो लोगों की सिर्फ़ बातचीत", NO_VILLAIN,
        "बच्चे की नज़र से कहानी", "दो अलग राहें जो बीच में आकर टकराती हैं", "उल्टी गिनती - तय दिन तक सब ठीक करना है",
        // 3 दिसंबर 2026, 1 बजे: और ढाँचे
        "एक चीज़ के हाथ बदलने की कहानी (हर हाथ में नया राज़)", "तीन दिन, हर दिन एक नया झटका", "एक बूढ़े की याद से खुलती बात",
        "गवाह की नज़र से - जो सब देख रहा था पर चुप था", "एक दावत / शादी के एक दिन की कहानी")
    /** कहानी की जड़ - असली गाँव-कस्बे की समस्या, हर बार नई */
    val PROBLEMS = listOf("कर्ज़ और साहूकार", "खेत का बँटवारा", "बाढ़ या सूखे में उजड़ी फसल", "परदेस कमाने गए बेटे का इंतज़ार",
        "बूढ़े माँ-बाप को अकेला छोड़ जाना", "दहेज़", "बेटी की पढ़ाई", "इलाज के पैसे की कमी", "झूठा मुकदमा", "पंचायत का अन्याय",
        "मज़दूरी का पैसा न मिलना", "ज़मीन पर कब्ज़ा")
    val ENDINGS = listOf("दुखद", "मिला-जुला (कड़वा-मीठा)", "खुला-सा अंत (मुख्य संघर्ष सुलझे, एक भावना खुली रहे)", "सुखद")
    val HOOKS = listOf("चौंकाने वाली एक लाइन का डायलॉग", "रात का कोई रहस्यमय दृश्य", "रोते हुए किरदार की पुकार", "झगड़े के बीच से शुरुआत",
        "किसी चिट्ठी / फ़ोन कॉल / खबर से शुरुआत", "किसी के ग़ायब होने से शुरुआत",
        // 3 दिसंबर 2026, 1 बजे (मालिक: "एक जैसी शुरुआत बार-बार नहीं"): और तरह की शुरुआतें, पिछली कहानियों से अलग चुनी जाती हैं
        "किसी चीज़ के टूटने / खोने की आवाज़ से", "बच्चे का एक भोला-सा पर चुभने वाला सवाल", "किसी के झूठ के पकड़े जाने का पल",
        "भीड़ के बीच एक अपमान", "किसी के दरवाज़े पर अजनबी की दस्तक", "कोई वादा जो आज टूटने वाला है", "पैसे या कागज़ की एक गिनती जो कम पड़ती है",
        "दो लोगों की फुसफुसाहट जो कोई और सुन लेता है")
    /** 3 दिसंबर 2026, 1 बजे (मालिक: "एक जैसा मोड़ बार-बार नहीं"): मोड़ की किस्म - पिछली कहानियों से अलग */
    val TWIST_KINDS = listOf("जिस पर भरोसा था, वही असली चाल चल रहा था", "जो चीज़ बेकार समझी गई, वही सबसे बड़ा सबूत निकली",
        "हीरो की अपनी छोटी गलती से सब उलझा", "विलेन की मदद करने वाला ही उसके ख़िलाफ़ गवाह बना", "एक पुराना कागज़ / चिट्ठी सब बदल देती है",
        "जिसे कमज़ोर समझा, उसी ने रास्ता निकाला", "जो मरा / खोया समझा गया, वो सामने आ गया", "दो अलग झगड़ों की जड़ एक ही निकली",
        "विलेन का अपना लालच ही उसका जाल बना", "कहानी जिस दिन की लगी, असल में बात उससे बहुत पहले की थी", "बच्चे / बूढ़े ने जो देखा था, वही चाबी बना",
        "मदद की जो पेशकश हुई, वही असली धोखा थी")

    data class Pick(val setting: String, val villain: String, val shape: String, val hook: String, val problem: String = "", val ending: String = "", val twist: String = "")

    data class Past(val title: String, val topic: String, val names: List<String>, val villain: String, val shape: String, val setting: String, val at: Long,
                    val problem: String = "", val ending: String = "",
                    /** 3 दिसंबर 2026, 1 बजे: शुरुआत/मोड़ की किस्म + पहली और आख़िरी लाइन - अगली कहानी इनसे अलग */
                    val hook: String = "", val twist: String = "", val opening: String = "", val closing: String = "")

    /** पिछली कहानियों में कम से कम इस्तेमाल हुआ, फिर बेतरतीब (seed) */
    fun pick(history: List<Past>, seed: Long): Pick {
        val r = java.util.Random(seed)
        fun <T> fresh(all: List<T>, used: List<T>): T {
            val recent = used.takeLast(all.size - 1).toSet()
            val left = all.filter { it !in recent }.ifEmpty { all }
            return left[r.nextInt(left.size)]
        }
        return Pick(fresh(SETTINGS, history.map { it.setting }), fresh(VILLAINS, history.map { it.villain }),
            fresh(SHAPES, history.map { it.shape }), fresh(HOOKS, history.map { it.hook }.filter { it.isNotBlank() }),
            fresh(PROBLEMS, history.map { it.problem }.filter { it.isNotBlank() }), fresh(ENDINGS, history.map { it.ending }.filter { it.isNotBlank() }),
            fresh(TWIST_KINDS, history.map { it.twist }.filter { it.isNotBlank() }))
    }

    /** कहानी के किरदार (डायलॉग के लेबल "रामू (रोते हुए):" से) */
    fun names(text: String): List<String> = text.lines().mapNotNull { l ->
        LABEL.find(l.trim())?.groupValues?.get(1)?.trim()
    }.filter { it.length in 2..20 && it.lowercase() !in NOT_NAMES }.groupingBy { it }.eachCount()
        .entries.sortedByDescending { it.value }.map { it.key }.take(10)

    private val LABEL = Regex("""^([^\s:()"“]{2,20}(?:\s[^\s:()"“]{2,20})?)\s*(?:\([^)]{0,40}\))?\s*[:：]""")
    private val NOT_NAMES = setOf("शीर्षक", "title", "नरेशन", "narrator", "कथावाचक", "नोट", "नैरेशन", "सूत्रधार", "पात्र-परिचय", "पात्र",
        // 3 दिसंबर 2026: English कहानी के लेबल
        "narration", "characters", "cast")

    /** डायलॉग का हिस्सा (% अक्षर) - लेबल वाली लाइनें या उद्धरण चिह्न */
    fun dialogueShare(text: String): Int {
        val ls = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val all = ls.sumOf { it.length }
        if (all == 0) return 0
        // 2 दिसंबर 2026: "नरेशन:" लेबल वाली लाइन डायलॉग नहीं; "(रेल की सीटी)" जैसे संकेत नरेशन में गिने
        val dia = ls.filter { !isNarration(it) && !isCue(it) && (LABEL.containsMatchIn(it) || it.startsWith("\"") || it.startsWith("“")) }.sumOf { it.length }
        return dia * 100 / all
    }

    /** पिछले भाग का अनुपात गड़बड़ = अगले भाग की माँग में सुधार (अलग AI कॉल नहीं) */
    fun ratioNote(prev: String): String {
        val d = dialogueShare(prev)
        return when {
            prev.isBlank() -> ""
            d < DIALOGUE_MIN -> " The previous part had only about $d% dialogue - this part MUST be about 70-80% dialogue and 20-30% narration."
            d > DIALOGUE_MAX + 5 -> " The previous part had almost no narration ($d% dialogue) - add about 20-30% narration (place, what the character thinks, cause and result, mood) between the dialogues."
            else -> ""
        }
    }

    /** पहले भाग की माँग में जुड़ने वाली बात: किरदार, चुनाव, पिछली कहानियों से अलग */
    fun firstExtra(chars: Int?, pick: Pick, history: List<Past>): String = buildString {
        if (chars != null) append("\nCHARACTERS: use exactly $chars named characters (plus the narrator). Every one of them must matter to the plot.")
        append("\nTHIS STORY'S OWN SHAPE (picked so it differs from earlier stories - follow it unless the user's topic clearly says otherwise):")
        append("\n- जगह: ${pick.setting}\n- विलेन: " + (if (pick.shape == NO_VILLAIN) "कोई नहीं - टकराव हालात/रिश्तों से" else pick.villain) +
            "\n- बनावट (ढांचा): ${pick.shape}" + (if (pick.hook.isNotBlank()) "\n- शुरुआत: ${pick.hook}" else ""))
        if (pick.twist.isNotBlank()) append("\n- मोड़ की किस्म (इसी तरह का, पर अपनी कहानी के हिसाब से नया): ${pick.twist}")
        if (pick.problem.isNotBlank()) append("\n- कहानी की जड़ (असली समस्या; विषय/प्रकार कुछ और कहे तो वही): ${pick.problem}")
        if (pick.ending.isNotBlank()) append("\n- अंत का रंग: ${pick.ending}")
        val recent = history.takeLast(12)
        if (recent.isNotEmpty()) {
            append("\nEARLIER STORIES (already written - the new story must be COMPLETELY different: new plot, new conflict, new twist, new villain, NO reused character names):")
            recent.forEach { p -> append("\n- \"${p.title.take(60)}\"" + (if (p.names.isNotEmpty()) " (names: ${p.names.take(5).joinToString()})" else "")) }
            val starts = recent.map { it.opening }.filter { it.isNotBlank() }.takeLast(6)
            val ends = recent.map { it.closing }.filter { it.isNotBlank() }.takeLast(6)
            if (starts.isNotEmpty()) append("\nEARLIER OPENING LINES - never start in this way again (not the same kind of line, event or words):" + starts.joinToString("") { "\n- \"$it\"" })
            if (ends.isNotEmpty()) append("\nEARLIER LAST LINES - never end in this way again:" + ends.joinToString("") { "\n- \"$it\"" })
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
        "आँखों से आँसुओं की धारा", "उसकी आँखों में चमक आ गई", "मानो समय थम गया", "यह सुनकर सब हैरान रह गए",
        "एक गाँव में रहता था", "सबक यह है", "सीख यह है")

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

    /** 2 दिसंबर 2026 (मालिक की पूरी पटकथा-नियमावली) - सबसे ऊपर मान्य; ऊपर वाले नियम (मोरल लाइन, हर बार विलेन) इससे बदलते हैं */
    val SCRIPT_RULES = """
10. Owner's SCRIPT-WRITER rules (2 December 2026) - these OVERRIDE everything above (rules 1-9) wherever they differ
You are a seasoned Hindi script writer (पटकथा लेखक) who has seen village life from very close. The story must feel fully human-written, hit the heart and bring tears. Nowhere should it feel machine-written.
WRITING ORDER AND LABELS:
- Part 1 only: after the title line, write the line "पात्र-परिचय:" and then one line per character: "- नाम (उम्र, रिश्ता): एक पंक्ति में स्वभाव". Then a line with only "---". Then the story.
- Narration lines start with the label "नरेशन:" (e.g. "नरेशन: रात को आँगन में चूल्हा बुझ चुका था।").
- Dialogue lines: name, the way of speaking in brackets, then the line: "रामू (दबी आवाज़ में): ...".
- Sound cues on their own line in brackets: "(दूर रेल की सीटी)", "(दरवाज़े की चरमराहट)".
- About 70-80% dialogue and 20-30% narration (rule 12). Narration tells what dialogue cannot show: place, weather, sound, hand movements, silence, what the character thinks, cause and result.
HOOK: the very first line of the story is an event, question or sentence that makes the listener stop. No introduction, no "एक गाँव में रहता था..." - start in the middle of the event. The hook must not rest on a false scare; it must truly pay off later. Within the first 20 seconds the listener must feel attached to a character or hold an unanswered question.
ROOT - REAL PROBLEMS: the centre is a problem that really happens in villages, small towns or poor city bastis and that the listener has seen or suffered (loan and moneylender, land partition, crops ruined by flood or drought, waiting for the son working far away, old parents left alone, dowry, a daughter's education, no money for treatment, false court cases, panchayat injustice, unpaid wages, land grabbing). A new problem every time. If the title/type is mysterious, magical or horror, the story is of that kind - but its root is still a real human pain. If the story is social, NEVER solve it with magic or miracle; the solution comes from the characters' own decisions.
LANGUAGE: base is pure simple Hindi with only a light sweetness of eastern (UP / Bihar / Jharkhand) village speech - never full Bhojpuri or Maithili. Words and turns like "का हुआ", "अरे बाबू", "बबुआ", "बिटिया", "ई", "ऊ", "हम", "कहाँ जा रहे हो रे", "चलो न", "जाने दो", "बड़का", "छोटका", "माई", "बाबूजी", "दुआर", "खेत-खलिहान", "आँगन", "चूल्हा", "अहरा", "हल-बैल", "महाजन", "मुखिया जी", "पंचायत" (use "आप", not "रउआ"). Things of home, field, chulha, courtyard, fair and festival, so a villager says "ये तो मेरे घर की बात है". No hard or bookish words. NOT A SINGLE ENGLISH WORD in the story (the only exception is the final heading "Moral:").
Dialogue is short; people interrupt, leave things half-said, fall silent - write that ("वो... नहीं रे, कुछ नहीं।"). Each character speaks differently: the old man slow and measured, the young one sharp, the woman tired and patient, the moneylender sweet and cunning. No character announces his own intention or crime - everything shows through actions and talk.
REAL EMOTION: build it with small concrete things, not screaming - an old money order sent by the son, cold roti made by mother, an unfinished letter, a broken chappal, an empty charpai, dry soil of the field. First make the listener love the character (habits, laugh, small things), only then the pain. In the heaviest moment the character goes silent or speaks very slow, short lines; keep "हे भगवान", wailing and fake lament to the minimum. At least one line must hit the heart directly with no explanation after it. The emotion must work whether only heard or only seen.
STRUCTURE DIFFERENT EVERY TIME (most important): the story grows fully out of the title and type. Use the structure, ending type, setting, profession, relations, names and number of characters given in THIS STORY'S OWN SHAPE (or another fresh one) - never like earlier stories. Avoid these worn templates: "a cheat traps someone and later gets paid back", "the suspected one is innocent and the real culprit is one's own", "the police solve everything at the end", "the bad get punished and the good rewarded". In the first two scenes the listener must not guess what comes next. One twist he could not think of - but looking back, the clues were already there.
NO SPOKEN MORAL INSIDE THE STORY: no character and no narration line preaches a lesson or says "सबक यह है" while the story is running - the lesson is felt from an event, decision or small act, and the story itself ends on an image or a sound. The moral is written only ONCE, after the story ends, under the heading "Moral:" (rule 12).
FIRM LOGIC: every event has a clear reason; every doubt raised is answered. No secret opens in one long speech - the truth comes out in many small pieces from several characters. Nothing is solved by coincidence - only by a character's own decision. No police, doctor or officer arrives at the end and fixes everything.
VILLAIN (replaces rule 9 VILLAIN): only if the story needs one; a story with no villain is allowed when the shape says so.
CHECK SILENTLY BEFORE GIVING EACH PART (do not print the check): first line worth stopping for? character list on top (part 1) and labels correct? real village problem and light eastern flavour? structure unlike earlier stories? any moral spoken - remove it. heaviest moment built from silence or a small thing? any secret opened in one speech or event by coincidence - fix it. any spelling mistake - fix it. any English word - replace it.
""".trim()

    /** 2 दिसंबर 2026 रात (मालिक: "DK STORY WRITER – PROFESSIONAL STORY QUALITY RULES") - नियम 10 के साथ; सीख साफ़ हो पर बोली न जाए */
    val QUALITY_RULES = """
11. DK STORY WRITER - PROFESSIONAL STORY QUALITY RULES (2 December 2026, night) - apply together with rule 10
Goal: not just a story, but an original, natural, emotional and logical story that holds the viewer till the very end.
LOGIC: every event has a clear cause and a result. No character appears suddenly without a proper reason. Time, place, relations and events stay continuous across ALL parts (same names, ages, relations, what each person knows). No secret or proof appears out of nowhere.
REAL CHARACTERS: each character has his own personality, way of speaking and way of thinking. No change in behaviour without a reason shown in the story. Show feelings not only by dialogue but by behaviour and the situation (what the hands do, what they avoid, what they leave uneaten).
NATURAL DIALOGUE: like ordinary people talk. Never reuse the same threat, the same emotional line or the same sentence again and again. Every dialogue moves the story or reveals the character's thinking. Avoid filmy and artificial dialogue.
EMOTIONAL DEPTH: sorrow, joy, anger, fear and love grow out of real situations. Do not rush emotional scenes to finish them - give them a few beats. Give the viewer enough time to connect with the characters before testing them.
SUSPENSE AND CLIMAX: secrets come out slowly, piece by piece. No reveal at the end without a base laid earlier. The climax gives a satisfying resolution of the MAIN conflict (even when an emotion is left open).
MORAL / SOCIAL MESSAGE: every story carries ONE clear, meaningful, positive, humane and memorable message. It comes naturally out of the events - the final decision, act or image must make it so clear that any viewer could say it in one line. Never make a story "moral" by adding a sermon inside it; the moral is written once at the very end under "Moral:" (rule 12).
NARRATION AND CINEMATIC QUALITY: keep the right balance of narration and dialogue; no unnecessary narration in every scene. Give sound cues only where they really make the scene better (not on every line). Write scenes visually - clear place, time of day, light, who stands where, one clear action - so each scene can be turned easily into AI video.
FINAL SELF-REVIEW (silently, before giving each part, and for the LAST part over the WHOLE story): any logic mistake? any character suddenly missing or appearing? any dialogue repeated? is the conflict clear? is the climax believable? is the ending powerful? is the message connected to the story? Fix every mistake first, only then give the text.
CORE PRINCIPLE: it must feel written by an experienced human storyteller, not by AI. Priority: originality, reality, emotional depth, logical continuity.
""".trim()

    fun system(base: String): String = base + "\n" + RULES + "\n" + SCRIPT_RULES + "\n" + QUALITY_RULES + "\n" + StoryAdvanced.RULES + "\n" + StoryFix.RULES + "\n" + StoryReview.RULES + "\n" + StoryVeteran.RULES + "\n" + StoryHuman.RULES + "\n" + StoryRetention.RULES + "\n" + StoryDkWriter.RULES

    // ------------------------------------------------------------------ दोहराए संवाद (code से पकड़, अगले भाग की माँग में - अलग AI कॉल नहीं)
    private fun said(line: String): String {
        val t = line.trim()
        val m = LABEL.find(t) ?: return ""
        return t.substring(m.range.last + 1).trim().trim('"', '“', '”', '।', '!', '?', ' ')
    }

    /** पिछले भागों में जो संवाद (12+ अक्षर) एक से ज़्यादा बार आया, या आख़िरी भाग ने पहले वाला दोहराया */
    fun repeats(parts: List<String>): List<String> {
        val seen = HashMap<String, Int>()
        parts.forEach { p -> p.lines().map { said(it) }.filter { it.length >= 12 }.forEach { seen[it] = (seen[it] ?: 0) + 1 } }
        return seen.filter { it.value > 1 }.keys.take(5).toList()
    }

    fun repeatNote(parts: List<String>): String {
        val r = repeats(parts)
        return if (r.isEmpty()) "" else " These dialogue lines were already used more than once - never use them (or the same threat / emotional line) again: " + r.joinToString("; ") { "\"${it.take(80)}\"" } + "."
    }

    // ------------------------------------------------------------------ 2 दिसंबर 2026: पात्र-परिचय, नरेशन/आवाज़-संकेत, कहानी का प्रकार
    /** कहानी का प्रकार (स्क्रीन पर चुनें; खाली = शीर्षक/विषय से AI खुद समझे) */
    val GENRES = listOf("सामाजिक", "पारिवारिक", "रहस्यमय", "जादुई", "डरावनी")

    fun genreExtra(genre: String): String {
        val g = genre.trim()
        return if (g.isBlank()) "\nकहानी का प्रकार: नहीं बताया - शीर्षक/विषय से खुद समझो।"
        else "\nकहानी का प्रकार: $g" + (if (g == "सामाजिक" || g == "पारिवारिक") " (जादू/चमत्कार से हल नहीं - पात्रों के अपने फ़ैसले से)" else " (इसी तरह की कहानी, पर जड़ में असली इंसानी दुख)")
    }

    /** पहले भाग के लिए: पात्र-परिचय सबसे ऊपर, फिर --- फिर कहानी */
    const val INTRO_EXTRA = "\nPart 1 layout: title line, then \"पात्र-परिचय:\" with one line per character \"- नाम (उम्र, रिश्ता): स्वभाव\", then a line \"---\", then the story (hook in the very first line). Narration lines start with \"नरेशन:\"; sound cues on their own line in brackets. No moral inside the story; the moral comes only at the very end of the LAST part under the heading Moral:"

    private val CAST_HEAD = Regex("""^\s*[-*•]?\s*(पात्र[\s-]*परिचय|पात्र|किरदार|characters|cast)\s*[:：]?\s*$""", RegexOption.IGNORE_CASE)
    private val SEP = Regex("""^\s*(-{3,}|—{2,}|_{3,}|\*{3,})\s*$""")
    private val NARR = Regex("""^\s*(नरेशन|नैरेशन|कथावाचक|सूत्रधार|narration|narrator)\s*(\([^)]{0,40}\))?\s*[:：]\s*""", RegexOption.IGNORE_CASE)
    private val CUE = Regex("""^\s*[(\[][^()\[\]]{1,80}[)\]]\s*$""")

    /** पहले भाग (शीर्षक हटने के बाद) से पात्र-परिचय अलग: (परिचय, बाकी कहानी). परिचय न हो = ("", वैसा ही) */
    fun splitCast(text: String): Pair<String, String> {
        val ls = text.lines()
        val i = ls.indexOfFirst { it.isNotBlank() }
        if (i < 0 || !CAST_HEAD.matches(ls[i])) return "" to text
        val sep = ls.indexOfFirst { SEP.matches(it) }.takeIf { it > i }
        val end = sep ?: run {
            // --- न हो: परिचय की "- नाम (...)..." लाइनें जहाँ ख़त्म हों
            var j = i + 1
            while (j < ls.size && (ls[j].isBlank() || ls[j].trimStart().startsWith("-") || ls[j].trimStart().startsWith("•"))) j++
            j
        }
        val cast = ls.subList(i + 1, end).map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        val rest = ls.drop(if (sep != null) end + 1 else end).joinToString("\n").trim()
        if (cast.isBlank() || rest.isBlank()) return "" to text
        return cast to rest
    }

    fun isNarration(line: String) = NARR.containsMatchIn(line)
    fun isCue(line: String) = CUE.matches(line)
    /** "नरेशन: ..." -> "..." */
    fun stripNarr(line: String) = line.replace(NARR, "")

    /** कहानी की पहली / आख़िरी असली लाइन (शीर्षक, परिचय, Moral, आवाज़-संकेत छोड़कर) - अगली कहानी इनसे अलग शुरू/ख़त्म हो */
    fun edgeLines(parts: List<String>): Pair<String, String> {
        val ls = parts.flatMap { it.lines() }.map { it.trim() }
        val story = ls.takeWhile { !StoryMoral.isHead(it.substringBefore(':')) && !StoryMoral.isHead(it) }
            .filter { it.isNotEmpty() && !isCue(it) && !SEP.matches(it) }
        fun cut(l: String) = stripNarr(l).take(90)
        return (story.firstOrNull()?.let { cut(it) } ?: "") to (story.lastOrNull()?.let { cut(it) } ?: "")
    }

    // ------------------------------------------------------------------ पिछली कहानियाँ (JSON, prefs में)
    fun add(all: List<Past>, p: Past): List<Past> = (all.filterNot { it.title == p.title && it.at == p.at } + p).takeLast(HISTORY_MAX)

    fun json(all: List<Past>): String = JSONArray().apply {
        all.forEach { p ->
            put(JSONObject().put("t", p.title).put("o", p.topic).put("n", JSONArray(p.names)).put("v", p.villain).put("s", p.shape).put("g", p.setting).put("a", p.at)
                .put("p", p.problem).put("e", p.ending).put("h", p.hook).put("w", p.twist).put("f", p.opening).put("l", p.closing))
        }
    }.toString()

    fun parse(s: String?): List<Past> = try {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val n = o.optJSONArray("n")
            Past(o.optString("t"), o.optString("o"), (0 until (n?.length() ?: 0)).map { n!!.optString(it) }, o.optString("v"), o.optString("s"), o.optString("g"), o.optLong("a"),
                o.optString("p"), o.optString("e"), o.optString("h"), o.optString("w"), o.optString("f"), o.optString("l"))
        }
    } catch (_: Exception) { emptyList() }
}
