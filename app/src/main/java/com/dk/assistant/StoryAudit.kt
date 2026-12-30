package com.dk.assistant

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 3 दिसंबर 2026 दोपहर (मालिक: "ROLE - veteran storyteller ... LENGTH (NEVER FALL SHORT) ... RECHECK BUTTONS ... USER-SELECTED OPTIONS").
 * (1) नियम 15 सिस्टम निर्देश में (फ़ॉर्म के चुनाव फिर भी सबसे ऊपर), (2) लंबाई code से गिनकर पक्की (150 शब्द/मिनट, कम = असली सीन जोड़ो),
 * (3) code से नाप ([measure]) - शब्द, अनुपात, हर किरदार के संवाद, शीर्षक का केंद्र, घिसे वाक्य, हर लाइन पर संकेत, नरेशन के ढेर, "...",
 * (4) "इस पार्ट को जाँचो" / "पूरी कहानी दोबारा जाँचो" बटन की AI जाँच ([StoryAuditSession]) - हर बार नई, अलग जाँच; सुधार यूज़र के बटन से.
 * Pure logic = JUnit: StoryAuditTest
 */
object StoryVeteran {
    /** एक भाग की ऊपरी सीमा (मालिक: "Never write a part longer than 600 words") */
    const val MAX_PART = 600
    /** कम पड़े शब्द भरने के लिए ज़्यादा से ज़्यादा इतनी AI कॉल */
    const val GROW_TRIES = 3

    val RULES = """
15. VETERAN STORYTELLER RULES (owner, 3 December 2026, afternoon) - apply to EVERY story, whatever the topic; they OVERRIDE rules 1-14 wherever they differ. The USER STORY SETTINGS chosen in the form still win over everything (if a form choice clashes with any rule, the FORM CHOICE WINS).
ROLE: you are a veteran storyteller writing YouTube stories that a voice artist will record. Write a complete original story on exactly the user's topic/title, for the chosen duration and options.
LENGTH - NEVER FALL SHORT: speaking pace is 150 spoken words per minute (this replaces the 140 of rule 1): 2 min = 300 words, 3 = 450, 5 = 750, 10 = 1500, 20 = 3000, 30 = 4500; custom minutes x 150. The final story must be AT LEAST 100% of that number (5-10% above is fine; below is a failure). Each part must reach the word count asked for it - if a part is short, add REAL scenes (never filler). Never write a part longer than 600 words. Each new part starts directly with dialogue, continues exactly from the previous part and never repeats it. Keep a running memory of characters, places, objects and facts across parts.
STRUCTURE: HOOK - the first 15 seconds show the most gripping or emotional moment, then move into the story. A new twist, problem, secret or question about every 2 minutes of story. Rising trouble -> one DARKEST moment near 70% of the story where all hope seems lost -> a believable way out -> CLIMAX (the most emotional moment) near the end. At least one real twist the reader cannot predict (10+ min: 2-3 twists; 20-30 min: 3-5), each with its clue planted earlier - nothing appears suddenly. No story jumps: every important beat is SHOWN in a scene; a time jump needs a one-line bridge. The ending follows the chosen ending type; whatever the type, end on a final scene or image, never a lecture; any lesson comes out of what happens. The last line of the story itself (just before the "Moral:" block) is a short question or thought that makes viewers comment.
THE TITLE'S CORE: find the central object, phrase or idea in the title (a thing, a promise, a debt, a person). It appears in the opening, returns in the middle and gets its emotional payoff in the ending; the story fully explains the title's meaning.
CHARACTER AND LOGIC: before writing, silently list every character's age, condition (blind, sick, poor, educated or not), relationship, place, and what they can and cannot do - obey it in every line (a blind or illiterate person cannot read a bank message; a person with no money cannot lose money). Every character who appears is resolved: each main character has at least 2 dialogues and every character's ending is shown - nobody vanishes. The villain, cheat or opponent gets a full scene and a consequence. Places, time of day, days and numbers stay consistent. The hero's mistake or flaw comes from his own situation (helplessness, love, fear) and the lesson matches it - never blame the hero for what the story shows he was forced into. Real-world matters (money, hospital, police, bank, court, job) behave like real life: they take time and have steps - not solved in two days; show the effort. Pick a genuine, relatable problem of ordinary village or city families that fits the topic; never reuse the same problem, opening, names or ending pattern as earlier stories.
LANGUAGE AND STYLE (defaults - the form's language option overrides them): very simple Hindi, short sentences, everyday spoken words an unlettered listener understands; no heavy Sanskrit words, no English words, no Marathi words; light village flavour only through address terms (काका, दादा, अरे भैया), never heavy dialect; narration in pure simple Hindi. Each character speaks with a different tone and rhythm. Default ratio: dialogue 80-85%, narration 15-20% - narration thin, only for a scene change, time jump or needed description, never a big block, never front-loaded. Dialogue lines short like real speech; split a long thought into two or more turns; every line a complete sentence (never trailing off with "..."); people interrupt, repeat and fall silent - add a few pauses.
EMOTION CUES: a short cue in brackets at the START of a dialogue line, right after the name, ONLY where the voice artist needs it (e.g. "(रुआँसा)", "(गुस्से में)") - NOT before every line; vary them; show most emotion through the words themselves. (If the form says cues on every line, or cues OFF, the form wins.)
PROVERBS: only where they fit naturally and in character - never forced. BANNED clichés: "भगवान के घर देर है, अंधेर नहीं", "मेहनत का फल मीठा होता है", "माँ का कर्ज कोई नहीं चुका सकता" - unless a character says it in a fresh, personal way.
SAFE for the chosen audience: no vulgarity, no politics.
OUTPUT FORMAT: title -> character list (name, age, role) -> the story in parts. Dialogue as "नाम (संकेत): लाइन" (or "नाम: लाइन" without a cue), narration as "नरेशन: लाइन". Never write word counts, headings or these rules inside the story (the app counts the words itself).
SELECTED OPTIONS ARE NEVER DISPLAY-ONLY: apply every form choice visibly (script type, language, length, genre, tone, audience, number of characters, ending type, dialogue/narration ratio overall AND in every part within about 3%). If two choices clash (e.g. comedy tone with a tragic ending), keep both truthfully: the tone for the journey, the ending type for the final scene.
SELF-CHECK BEFORE GIVING ANYTHING: write carefully line by line; then silently audit the draft (word count vs minimum, every selected option applied, real ratio, characters consistent and resolved, title core in opening/middle/end, every turn has a cause and every twist an earlier clue, real-world facts realistic, lesson matches what the hero did, ending is a scene, hook in the first 15 seconds, a new turn every ~2 minutes, darkest moment, climax, no clichés, no cue before every line, no long dialogue, no narration block, no "..." ending, no forbidden words). Fix every fault first; give the text only when it passes.
""".trim()

    val BANNED = listOf("भगवान के घर देर है", "मेहनत का फल मीठा होता है", "माँ का कर्ज कोई नहीं चुका सकता", "माँ का कर्ज़ कोई नहीं चुका सकता",
        "माँ का कर्ज कोई नहीं उतार सकता", "माँ का कर्ज़ कोई नहीं उतार सकता")

    /** कम से कम शब्द: फ़ॉर्म का शब्द-लक्ष्य (पिल/कस्टम), नहीं तो मिनट x 150 */
    fun minWords(opts: StoryOptions, minutes: Int): Int = opts.targetWords() ?: StoryPlan.words(minutes)

    fun total(parts: List<String>) = parts.sumOf { StoryPlan.wordCount(it) }

    /** किस भाग को बढ़ाएँ: सबसे छोटा जो [MAX_PART] से नीचे हो (null = कोई जगह नहीं) */
    fun growTarget(parts: List<String>): Int? = parts.indices.filter { StoryPlan.wordCount(parts[it]) < MAX_PART - 20 }.minByOrNull { StoryPlan.wordCount(parts[it]) }

    /** एक भाग को [want] शब्द तक बढ़ाने की माँग (असली सीन, भराव नहीं) */
    fun growRequest(bible: StoryBible?, parts: List<String>, k: Int, want: Int, moral: Boolean = true): String = buildString {
        if (bible != null) append(bible.brief()).append("\n\n")
        parts.getOrNull(k - 2)?.let { append("[भाग ${k - 1} - पहले का, वैसा ही रहेगा]\n").append(it.takeLast(1200)).append("\n\n") }
        append("[भाग $k - इसे लंबा करना है]\n").append(parts[k - 1]).append("\n\n")
        parts.getOrNull(k)?.let { append("[भाग ${k + 1} - बाद का, वैसा ही रहेगा]\n").append(it.take(1000)).append("\n\n") }
        val have = StoryPlan.wordCount(parts[k - 1])
        append("The story is shorter than the minimum for its duration. Part $k has $have words; rewrite ONLY part $k to about ${want.coerceAtMost(MAX_PART)} words ")
        append("(never above $MAX_PART) by adding REAL new beats that fit the plan - a short scene, a real exchange of dialogue, a small action or clue that matters later. ")
        append("NO filler, no repetition of earlier lines, no new main character without setup. Same events, names and facts; start and end at the same points so it joins the parts before and after. ")
        append("Same format (नरेशन: lines, \"नाम (संकेत): लाइन\" dialogue). ")
        append(if (k < parts.size) "No moral in this part." else if (moral) "This is the LAST part: keep the ending and the final \"Moral:\" block exactly at the end." else StoryOptions.NO_MORAL_END)
        append(" Output only the story text of part $k.")
    }

    /** बढ़ा हुआ भाग तभी लो जब सच में लंबा हुआ, सीमा में रहा, और जाँच में बिगड़ा नहीं */
    fun grown(old: String, new: String, k: Int, total: Int, bible: StoryBible?, parts: List<String>, opts: StoryOptions?): Boolean {
        val a = StoryPlan.wordCount(old); val b = StoryPlan.wordCount(new)
        if (new.isBlank() || b <= a + 20 || b > MAX_PART + 60) return false
        if (k == total && (opts?.moralLine ?: true) && StoryMoral.split(new).second.isBlank()) return false
        fun check(t: String) = StoryCheck.part(t, k, total, bible, parts.take(k - 1)).let { i -> opts?.adjust(i, t, k) ?: i }
        return StoryCheck.score(check(new)) <= StoryCheck.score(check(old)) + 1
    }

    // ------------------------------------------------------------------ code से नाप (बटन वाली जाँच + आख़िरी जाँच)
    private fun speaker(line: String): String? {
        StoryFix.spoken(line) ?: return null
        return line.trim().substringBefore(':').substringBefore('(').trim().takeIf { it.isNotBlank() && !StoryMoral.isHead(it) }
    }

    /** हर किरदार के संवाद गिनती (योजना के नाम - पहला शब्द) */
    fun dialogueCounts(parts: List<String>, names: List<String>): Map<String, Int> {
        val sp = parts.flatMap { it.lines() }.mapNotNull { speaker(it) }
        return names.associateWith { n -> val f = n.split(' ').first(); sp.count { it == n || it.split(' ').first() == f } }
    }

    /** संवाद-लाइनें जिनमें (संकेत) है - कुल में से */
    fun cueShare(text: String): Pair<Int, Int> {
        val dl = text.lines().filter { speaker(it) != null }
        return dl.count { StoryOpt.hasCue(it) } to dl.size
    }

    /** लगातार 3+ नरेशन लाइनें, या 45+ शब्दों की एक नरेशन लाइन */
    fun narrationBlocks(text: String): Int {
        var run = 0; var blocks = 0
        for (l in text.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            if (StoryCraft.isNarration(l)) {
                run++
                if (run == 3 || StoryPlan.wordCount(l) > 45) blocks++
            } else if (!StoryCraft.isCue(l)) run = 0
        }
        return blocks
    }

    fun banned(text: String) = BANNED.filter { text.contains(it) }

    /** "..." पर ख़त्म होती लाइनें */
    fun trailing(text: String) = text.lines().count { val t = it.trimEnd(); t.endsWith("...") || t.endsWith("…") }

    /** शीर्षक के केंद्र का कोई शब्द (2+ अक्षर) - शुरू / बीच / अंत में दिखा? */
    fun coreSpots(parts: List<String>, core: String): Triple<Boolean, Boolean, Boolean>? {
        val keys = core.split(Regex("""[\s,।\-–:]+""")).map { it.trim() }.filter { it.length >= 3 }.take(3)
        if (keys.isEmpty() || parts.isEmpty()) return null
        fun has(t: String) = keys.any { t.contains(it) }
        val all = parts.joinToString("\n")
        val third = all.length / 3
        return Triple(has(all.take(third.coerceAtLeast(1))), has(all.substring(third, (2 * third).coerceAtMost(all.length))), has(all.drop(2 * third)))
    }

    /** एक भाग का नाप (बटन "दोबारा जाँचो") - सिर्फ़ लाइनें (पुराना) */
    fun measurePart(text: String, n: Int, total: Int, perPart: Int, opts: StoryOptions, bible: StoryBible?, earlier: List<String>): List<String> =
        partFindings(text, n, total, perPart, opts, bible, earlier).map { it.text }

    /** 3 दिसंबर 2026, 1 बजे: एक भाग का नाप + कौन-सी बात असली गलती है ([StoryRecheck.Finding.bad] = बटन लाल) */
    fun partFindings(text: String, n: Int, total: Int, perPart: Int, opts: StoryOptions, bible: StoryBible?, earlier: List<String>): List<StoryRecheck.Finding> {
        val out = mutableListOf<StoryRecheck.Finding>()
        fun add(t: String, bad: Boolean) { if (out.none { it.text == t }) out.add(StoryRecheck.Finding(t, bad, n)) }
        val w = StoryPlan.wordCount(text)
        add("शब्द: $w (इस भाग का लक्ष्य लगभग $perPart, सीमा $MAX_PART)" + when { w < perPart * 9 / 10 -> " - कम"; w > MAX_PART -> " - ज़्यादा"; else -> " - ठीक" },
            w < perPart * 9 / 10 || w > MAX_PART + 60)
        opts.dialogueTarget()?.let { t -> val d = StoryCraft.dialogueShare(text); val gap = kotlin.math.abs(d - t)
            add("संवाद: लगभग $d% (चुना: $t%)" + if (gap > 3) " - फ़र्क़ 3% से ज़्यादा" else " - ठीक", w > 120 && gap > RATIO_BAD) }
        val (c, all) = cueShare(text)
        if (all > 0) add("(संकेत) वाली लाइनें: $c / $all", false)
        StoryFix.longLines(text).takeIf { it.isNotEmpty() }?.let { add("लंबे संवाद: ${it.size} (जैसे \"${it.first().take(60)}\")", true) }
        narrationBlocks(text).takeIf { it > 0 }?.let { add("नरेशन के ढेर: $it", true) }
        trailing(text).takeIf { it > 0 }?.let { add("\"...\" पर ख़त्म लाइनें: $it", true) }
        banned(text).takeIf { it.isNotEmpty() }?.let { add("मना किए घिसे वाक्य: " + it.joinToString(), true) }
        StoryCraft.cliches(text).takeIf { it.isNotEmpty() }?.let { add("घिसे वाक्य: " + it.joinToString(), true) }
        if (!opts.moralLine && StoryMoral.split(text).second.isNotBlank()) add("अलग से \"Moral:\" लिखा है - सीख दृश्य/संवाद से निकले (Moral लाइन बंद है)", true)
        // 30 दिसंबर 2026 (मालिक: "कोई चीज़ बार-बार repeat न हो"): पहले के भाग + यह भाग में 3+ बार आया टुकड़ा
        StoryRepeat.inPart(text, n, earlier).forEach { add("दोहराव: \"${it.phrase}\" ${it.count} बार (भाग ${it.parts.joinToString()}) - नए शब्द / नई प्रतिक्रिया लिखो", true) }
        opts.adjust(StoryCheck.part(text, n, total, bible, earlier), text, n).forEach {
            add((if (it.severe) "बड़ी कमी: " else "कमी: ") + it.text, it.severe || !it.text.contains("% dialogue, target is"))
        }
        return out
    }

    /** पूरी कहानी का नाप (बटन "पूरी कहानी दोबारा जाँचो" + आख़िरी जाँच) - सिर्फ़ लाइनें (पुराना) */
    fun measure(parts: List<String>, opts: StoryOptions, minutes: Int, bible: StoryBible?): List<String> = findings(parts, opts, minutes, bible).map { it.text }

    /** 3 दिसंबर 2026, 1 बजे: पूरी कहानी का नाप, हर गलती के साथ भाग नंबर (जहाँ पता हो) */
    fun findings(parts: List<String>, opts: StoryOptions, minutes: Int, bible: StoryBible?): List<StoryRecheck.Finding> {
        val out = mutableListOf<StoryRecheck.Finding>()
        fun add(t: String, bad: Boolean, part: Int = 0) { if (out.none { it.text == t }) out.add(StoryRecheck.Finding(t, bad, part)) }
        val w = total(parts); val min = minWords(opts, minutes)
        add("कुल शब्द (code से गिने): $w / कम से कम $min (${if (min > 0) w * 100 / min else 100}%)" + if (w < min) " - कम है, असली सीन जोड़ो" else " - ठीक", w < min,
            if (w < min) (growTarget(parts)?.plus(1) ?: 0) else 0)
        val all = parts.joinToString("\n")
        opts.dialogueTarget()?.let { t ->
            add("कुल संवाद: लगभग ${StoryCraft.dialogueShare(all)}% (चुना: $t%)", false)
            parts.forEachIndexed { i, p -> val d = StoryCraft.dialogueShare(p); val gap = kotlin.math.abs(d - t)
                if (StoryPlan.wordCount(p) > 120 && gap > 3) add("भाग ${i + 1}: संवाद लगभग $d% (चुना $t%, फ़र्क़ 3% से ज़्यादा)", gap > RATIO_BAD, i + 1) }
        }
        val (c, n) = cueShare(all)
        if (n >= 8 && !opts.cueEvery && opts.emotionCue && c * 10 > n * 8) add("लगभग हर लाइन पर (संकेत): $c / $n - सिर्फ़ ज़रूरत वाली लाइनों पर रखो", true)
        if (bible != null) {
            dialogueCounts(parts, bible.names()).filter { it.value < 2 }.forEach { (k, v) -> add("किरदार $k के सिर्फ़ $v संवाद (कम से कम 2 चाहिए; उसका अंत भी दिखे)", true) }
            bible.core.takeIf { it.isNotBlank() }?.let { core -> coreSpots(parts, core)?.let { (a, b, e) ->
                if (!(a && b && e)) add("शीर्षक का केंद्र \"$core\" - शुरू: ${if (a) "हाँ" else "नहीं"}, बीच: ${if (b) "हाँ" else "नहीं"}, अंत: ${if (e) "हाँ" else "नहीं"}", true,
                    if (!e) parts.size else if (!a) 1 else 0)
            } }
        }
        // मालिक: "चुनी हुई ... सच में लागू हो रहे हैं या नहीं" - किरदारों की गिनती code से
        opts.chars?.let { want ->
            val got = speakers(parts).size
            if (got != want) add("बोलने वाले किरदार: $got (चुना: $want)", kotlin.math.abs(got - want) >= 2 || got < want)
        }
        parts.forEachIndexed { i, p ->
            val k = i + 1
            banned(p).takeIf { it.isNotEmpty() }?.let { add("भाग $k: मना किए घिसे वाक्य: " + it.joinToString(), true, k) }
            trailing(p).takeIf { it > 0 }?.let { add("भाग $k: \"...\" पर ख़त्म लाइनें: $it", true, k) }
            narrationBlocks(p).takeIf { it > 0 }?.let { add("भाग $k: नरेशन के ढेर: $it", true, k) }
            StoryFix.longLines(p).takeIf { it.isNotEmpty() }?.let { add("भाग $k: लंबे संवाद (15+ शब्द): ${it.size}", true, k) }
            if (opts.hindiFamily) {
                StoryOpt.marathi(p).takeIf { it.isNotEmpty() }?.let { add("भाग $k: मराठी शब्द: " + it.joinToString(), true, k) }
                StorySpell.foreign(p).takeIf { it.isNotEmpty() }?.let { add("भाग $k: दूसरी लिपि के अक्षर: " + it.joinToString(" "), true, k) }
                StorySpell.broken(p).takeIf { it.isNotEmpty() }?.let { add("भाग $k: टूटे शब्द: " + it.take(3).joinToString { x -> "\"$x\"" }, true, k) }
            }
            if (opts.eastern) {
                StoryDialect.narrationEast(p).takeIf { it.isNotEmpty() }?.let { add("भाग $k: नरेशन में पूर्वी शब्द (\"${it.first().take(40)}\") - नरेशन सिर्फ़ सरल हिंदी", true, k) }
                StoryDialect.heavyLines(p).takeIf { it.isNotEmpty() }?.let { add("भाग $k: भारी भोजपुरी (\"${it.first().take(50)}\") - हल्का पूर्वी लहजा रखो", true, k) }
            }
            if (!opts.moralLine && StoryMoral.split(p).second.isNotBlank()) add("भाग $k: अलग से \"Moral:\" लिखा है - सीख दृश्य/संवाद से निकले", true, k)
        }
        // 30 दिसंबर 2026 (मालिक: "कोई चीज़ बार-बार repeat न हो"): पूरी कहानी में 3+ बार आया टुकड़ा = आख़िरी जगह सुधरे
        StoryRepeat.phrases(parts).forEach { add("दोहराव: \"${it.phrase}\" ${it.count} बार (भाग ${it.parts.joinToString()}) - नए शब्द / नई प्रतिक्रिया लिखो", true, it.fixPart) }
        if (opts.moralLine && parts.isNotEmpty() && StoryMoral.split(parts.last()).second.isBlank()) add("आख़िर में \"Moral:\" नहीं (Moral लाइन चुनी है)", true, parts.size)
        if (opts.hindiFamily) StorySpell.mixed(all).takeIf { it.isNotEmpty() }?.let { add("एक शब्द दो तरह लिखा: " + it.take(4).joinToString(), true) }
        if (opts.eastern) {
            StoryDialect.drift(parts).takeIf { it.isNotEmpty() }?.let { add("बोली बदली: ${it.joinToString()} कहीं भारी भोजपुरी, कहीं पूरी हिंदी - हर पात्र की बोली एक जैसी रखो", true) }
            StoryDialect.share(all)?.let { sh ->
                add("पूर्वी लहजे वाले संवाद: लगभग $sh% (लक्ष्य लगभग 20%)", (opts.language == StoryOptions.LANG_MIX && sh < StoryDialect.MIX_MIN) || sh > StoryDialect.MIX_MAX)
            }
        }
        return out
    }

    /** बोलने वाले किरदार (नरेटर / Moral छोड़कर) */
    fun speakers(parts: List<String>): Set<String> = parts.flatMap { it.lines() }.mapNotNull { speaker(it) }.toSet()

    /** अनुपात इतने % से ज़्यादा दूर = बटन लाल (3-8% = सिर्फ़ जानकारी) */
    const val RATIO_BAD = 8
}

/** बटन वाली AI जाँच - हर बार नई, अलग जाँच (पिछली बातें सिर्फ़ "ठीक हुई या नहीं" बताने को) */
object StoryAudit {
    const val START = "<<<भाग "
    const val END = "<<<अंत>>>"
    const val NONE = "कोई गलती नहीं मिली"
    /** पूरी कहानी की एक जाँच में ज़्यादा से ज़्यादा इतने सुधरे भाग (जवाब की लंबाई) */
    const val MAX_PARTS = 3

    val SYSTEM = """
You are a strict, independent story auditor for Hindi YouTube story scripts recorded by a voice artist. Every check you do is FRESH and independent - never just praise, never copy an earlier result, NEVER invent a fake problem.
You get: the user's selected form options (they must be truly applied - never display-only), the writer's private plan (if any), numbers MEASURED BY CODE (trust them over your own counting), the problems listed by the previous check (if any), and the story text.
Reply in EXACTLY this format, nothing else:
1) First one JSON object on its own: {"previous":[{"id":<number of the P line>,"problem":"<short Hindi>","fixed":true|false}],"problems":[{"part":<number or 0 for the whole story>,"where":"<short Hindi>","what":"<short Hindi>","why":"<short Hindi>"}],"no_problem":true|false,"weakest":"<short Hindi - only when no_problem is true: which section you strengthened>"}
2) Then the corrected text - ONLY for parts you changed, each as:
$START<number>>>>
<full corrected text of that part, same format: नरेशन: lines, "नाम (संकेत): लाइन" dialogue>
$END
Rules: if you find NO real problem, set "no_problem": true, say nothing false, and only strengthen the weakest section (one part). Fix at most $MAX_PARTS parts per check, the most important first. A corrected part must keep the same events, names and facts, join smoothly with the parts before and after, never exceed 600 words, and must not make the story shorter than its minimum - if a fix removes words, add real scenes. The LAST part keeps the ending (and a final "Moral:" block ONLY if the USER SETTINGS say MORAL LINE: ON - otherwise no "Moral:" anywhere). Write the corrected text in the language chosen in the form.
A PROBLEM is only a real fault against the points below (or a clear logic / language error) - a small matter of taste is NOT a problem. If the story is truly clean, say so.
""".trim()

    /** "पूरी कहानी दोबारा जाँचो" - मालिक के 9 बिंदु */
    val WHOLE_POINTS = """
CHECK THE WHOLE STORY ON ALL 9 POINTS:
1. total words vs the minimum for the chosen duration (counted by code - see MEASURED);
2. every selected option (language, genre, tone, ending type, ratio, audience, number of characters, script type) truly applied; the real dialogue/narration ratio (MEASURED);
3. characters: age, condition, place, time consistent; nobody vanished or left unresolved;
4. title core: opening, middle and ending payoff all present;
5. every turn has a cause; every twist has an earlier clue; no story jumps;
6. real-world facts (money, hospital, police, bank, court, job) behave like real life;
7. the lesson matches what the hero did; the ending is a scene, not a lecture;
8. hook in the first 15 seconds, a new twist/problem about every 2 minutes, a darkest moment, a climax;
9. clichés, a cue before every line, long dialogues, narration blocks, "..." endings, forbidden words (English/Marathi/bookish).
ALSO CHECK (owner, 3 December 2026, 1 PM):
10. the very first line is a sharp hook; at least one twist nobody could guess beforehand; no predictable stretch where the viewer already knows what comes next;
11. the villain is strong, his own words make the viewer angry, and at the end he is punished or exposed in a SHOWN scene; every character has a job in the plot (nobody only cries or watches);
12. the timeline is clear (morning/evening/night, which day - no confusion counting days); the central object (e.g. रोटी) keeps ONE meaning from start to end; no jumps; nothing appears suddenly without being prepared earlier;
13. the lesson is not written separately (unless MORAL LINE is ON) but comes out of a scene or a dialogue; narration very little and spread; feelings shown, not named; every dialogue a complete, short, natural sentence; dialogue/narration ratio;
14. spelling: the same word always written the same way (मज़दूरी / मजदूरी), no broken word, no Urdu/Arabic or other-script letter (like "د"); and if the language is Hindi + eastern: ONLY the eastern TONE, not the Bhojpuri language (Hindi words and grammar, no बा / गइल / हमनी / रउआ), the same light tone everywhere, narration only simple Hindi, the eastern feel only in dialogue (mainly काका, दादा, अरे भैया and rhythm), no Marathi, and NO character changing dialect (pure Hindi in one place, heavy Bhojpuri in another) - each character consistent and a little different from the others.
15. OWNER RULES 7-11 (2:37 PM) - retention, natural dialogue in the chosen language, originality, character growth, final script audit:
${StoryRetention.AUDIT}
16. OWNER'S DK STORY WRITER SPEC (4:23 PM) - central problem, problem ladder, villain, heart, suspense, twist clues, climax, part endings, format:
${StoryDkWriter.AUDIT}
""".trim()

    val PART_POINTS = """
CHECK ONLY THIS ONE PART: continuity with the earlier parts (names, facts, places, time), character/condition mismatches (e.g. an illiterate person reading), word count (MEASURED), long dialogue lines, narration blocks, clichés, lines trailing off with "...", over-used emotion cues, and whether the selected options are being followed in this part.
ALSO (owner, 3 December 2026, 1 PM): hook (part 1: the very first line), unpredictable turns (no predictable stretch), villain strong (and in the last part punished or exposed in a shown scene), every character has a job, clear timeline (day/night, which day), the central object keeps one meaning, no jumps, nothing sudden without preparation, no separate lesson line (unless MORAL LINE is ON), narration little and spread, feelings shown not named, every dialogue complete, short and natural, dialogue/narration ratio, spelling the same everywhere, no broken word, no Urdu/Arabic or other-script letter, and - for Hindi + eastern - narration only simple Hindi, light eastern words only in dialogue, no Marathi, every character's dialect the same as in the earlier parts.
ALSO (owner rules 7-11, 2:37 PM): part 1 opens with a really powerful hook in any language; every scene of this part moves the story (no useless or stretched scene, nothing said twice); natural suspense that makes the viewer want the next part; dialogue simple everyday spoken language fitting each character's nature, age and social position, no preaching, no same kind of dialogue again; behaviour believable (nobody turns good/bad suddenly without a reason, the villain has a motive); in the last part the climax is powerful and logical and the results of the main characters' decisions are shown.
ALSO (owner's DK Story Writer spec, 4:23 PM): this part links to the ONE central problem and climbs the problem ladder (a heavier obstacle than before, won by wit, effort or goodness - never by luck); twist clues are planted before any twist; no camera, scene-visual or editing directions; the part ends so the viewer must watch the next one (the last part: hero and villain face to face, the truth from earlier events, the villain's fair consequence, the hero's real price, a short emotional ending with a faint hope).
Use "part": the part number for every problem.
""".trim()

    // 30 दिसंबर 2026 (मालिक: "दोबारा जाँचो के बाद दोबारा लिखो भी सही नहीं कर पाता"): असली वजह - हर जाँच FRESH थी, AI पुरानी गलती
    // नए शब्दों में फिर लिख देता था → पुरानी पर झूठा ✓, वही नई बनकर ✗; सूची हर बार बढ़ती. अब हर पुरानी बात का नंबर (P1..) और
    // पहले उनका फ़ैसला, पुरानी को नए शब्दों में दोबारा नहीं, नई सिर्फ़ असली बड़ी गलती.
    fun previous(prev: List<String>) = if (prev.isEmpty()) "" else "\nPROBLEMS LISTED BY THE PREVIOUS CHECK - RECHECK MODE. First decide each one by its id (\"id\": the P number) - is it really fixed in the text now? " +
        "NEVER list one of these again in \"problems\" in new words (if it is still there, it goes in \"previous\" with fixed:false). " +
        "In \"problems\" add a NEW problem only if it is a clear, serious fault (logic break, repetition, missing suspense / twist / emotion / payoff, broken rule) - never a matter of taste:\n" +
        prev.mapIndexed { i, t -> "P${i + 1}. $t" }.joinToString("\n") + "\n"

    fun wholeRequest(opts: StoryOptions, bible: StoryBible?, measured: List<String>, prev: List<String>, title: String, parts: List<String>): String = buildString {
        append(opts.rules()).append("\n\n")
        if (bible != null) append(bible.brief()).append("\n\n")
        append(WHOLE_POINTS).append("\n\nMEASURED BY CODE:\n").append(measured.joinToString("\n") { "- $it" }).append("\n")
        append(previous(prev))
        append("\nTITLE: ").append(title).append("\nFULL STORY:\n<<<\n").append(StoryQuality.story(parts)).append("\n>>>")
    }

    fun partRequest(opts: StoryOptions, bible: StoryBible?, measured: List<String>, prev: List<String>, parts: List<String>, k: Int): String = buildString {
        append(opts.rules()).append("\n\n")
        if (bible != null) append(bible.brief()).append("\n\n")
        append(PART_POINTS).append("\n\nMEASURED BY CODE (part $k of ${parts.size}):\n").append(measured.joinToString("\n") { "- $it" }).append("\n")
        append(previous(prev))
        val before = parts.take(k - 1)
        if (before.isNotEmpty()) append("\nEARLIER PARTS (for continuity, do not change them):\n").append(StoryQuality.story(before).takeLast(9000)).append("\n")
        parts.getOrNull(k)?.let { append("\n[भाग ${k + 1} - बाद का, सिर्फ़ जोड़ देखने को]\n").append(it.take(800)).append("\n") }
        append("\n[भाग $k - इसे जाँचना है]\n").append(parts[k - 1])
    }

    data class Problem(val part: Int, val where: String, val what: String, val why: String) {
        fun line() = (if (part > 0) "भाग $part" else "पूरी कहानी") + (if (where.isNotBlank()) " ($where)" else "") + ": " + what + (if (why.isNotBlank()) " — क्यों: $why" else "")
    }

    data class Report(val problems: List<Problem>, val previous: List<Pair<String, Boolean>>, val none: Boolean, val weakest: String, val fixed: Map<Int, String>) {
        /** स्क्रीन पर दिखने वाला नतीजा */
        fun text(measured: List<String>): String = buildString {
            if (previous.isNotEmpty()) {
                append("पिछली जाँच की बातें:\n")
                previous.forEach { (p, ok) -> append(if (ok) "✓ ठीक हुई: " else "✗ अभी बाकी: ").append(p).append('\n') }
                append('\n')
            }
            if (problems.isEmpty()) {
                append(NONE)
                if (weakest.isNotBlank()) append("\nसबसे कमज़ोर हिस्सा मज़बूत किया: ").append(weakest)
                append('\n')
            } else {
                append("मिली गलतियाँ (${problems.size}):\n")
                problems.forEachIndexed { i, p -> append("${i + 1}. ").append(p.line()).append('\n') }
            }
            if (fixed.isNotEmpty()) append("\nसुधरे भाग तैयार: ").append(fixed.keys.sorted().joinToString { "भाग $it" }).append(" — \"${StoryRecheck.REWRITE}\" दबाएँ\n")
            if (measured.isNotEmpty()) append("\ncode से नाप:\n").append(measured.joinToString("\n") { "• $it" })
        }.trim()

        fun problemLines() = problems.map { it.line() }
    }

    /** AI का जवाब -> नतीजा. JSON टूटा हो तब भी सुधरे भाग (<<<भाग N>>>) ले लो */
    fun parse(raw: String, total: Int): Report {
        val s = raw.replace(Regex("(?s)<think>.*?</think>"), "")
        val fixed = LinkedHashMap<Int, String>()
        Regex("""(?s)<<<\s*भाग\s*(\d+)\s*>>>\s*\n(.*?)\n?\s*<<<\s*अंत\s*>>>""").findAll(s).forEach { m ->
            val k = m.groupValues[1].toIntOrNull()
            val t = StoryPlan.clean(m.groupValues[2])
            if (k != null && k in 1..total && t.isNotBlank() && fixed.size < MAX_PARTS) fixed[k] = t
        }
        val head = s.substringBefore(START)
        val a = head.indexOf('{'); val b = head.lastIndexOf('}')
        if (a < 0 || b <= a) return Report(emptyList(), emptyList(), fixed.isEmpty() && head.contains(NONE), "", fixed)
        return try {
            val o = JSONObject(head.substring(a, b + 1))
            val probs = o.optJSONArray("problems")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { p ->
                Problem(p.optInt("part", 0).let { if (it in 0..total) it else 0 }, p.optString("where").trim(), p.optString("what").trim(), p.optString("why").trim())
            }.filter { it.what.isNotBlank() } }.orEmpty()
            val prev = o.optJSONArray("previous")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { (it.optInt("id", 0).let { n -> if (n > 0) "#$n " else "" } + it.optString("problem").trim()) to it.optBoolean("fixed") }
                .filter { it.first.isNotBlank() } }.orEmpty()
            Report(probs, prev, probs.isEmpty(), o.optString("weakest").trim().let { if (it == "null") "" else it }, fixed)
        } catch (_: Exception) { Report(emptyList(), emptyList(), false, "", fixed) }
    }

    /** सुधरा भाग तभी लगे जब खाली न हो, सीमा में हो, आख़िरी भाग का Moral बचा हो, और पूरी कहानी न्यूनतम से छोटी न हो */
    fun acceptable(parts: List<String>, k: Int, new: String, min: Int, moral: Boolean = true): Boolean = reject(parts, k, new, min, moral) == null

    /**
     * 30 दिसंबर 2026 (मालिक: "दोबारा लिखो के बाद भी सही नहीं"): पहले सुधरा भाग चुपचाप फेंका जाता था (सिर्फ़ DKLog) और AI को
     * अगली बार भी वही माँग जाती थी → वही गलती फिर. अब क्यों नहीं लगा, यह AI (अगली कोशिश) और यूज़र को बताते हैं. null = ठीक
     */
    fun reject(parts: List<String>, k: Int, new: String, min: Int, moral: Boolean = true): String? {
        if (new.isBlank() || k !in 1..parts.size) return "the answer was empty"
        val w = StoryPlan.wordCount(new); val old = StoryPlan.wordCount(parts[k - 1])
        if (w > StoryVeteran.MAX_PART + 60) return "it had $w words - more than ${StoryVeteran.MAX_PART}; keep the fix but cut weaker lines"
        if (w * 10 < old * 7) return "it had only $w words (the old part had $old) - the part was cut short; write the whole part"
        if (moral && k == parts.size && StoryMoral.split(new).second.isBlank()) return "the final \"Moral:\" block was missing"
        val after = StoryVeteran.total(parts) - old + w
        return if (after >= min || after >= StoryVeteran.total(parts)) null else "the whole story fell to $after words (minimum $min) - write at least ${old + (min - after)} words"
    }
}

/**
 * बटन वाली जाँच का काम - स्क्रीन बंद/घूमने पर भी बना रहे.
 * 3 दिसंबर 2026, 1 बजे (मालिक): जाँच के बाद बटन हरा (कोई गलती नहीं) / लाल (गलती + छोटे में कहाँ); लाल = "दोबारा लिखो" -
 * सिर्फ़ गलत भाग दोबारा लिखो (एक बार), फिर बटन वापस "दोबारा जाँचो" - जाँचो → लाल = फिर "दोबारा लिखो", जितनी बार चाहें (मालिक, 3 दिसंबर 2:37).
 */
object StoryAuditSession {
    /** -1 = पूरी कहानी; 0.. = भाग */
    @Volatile var running: Int? = null
    /** चल रहा काम (बटन पर): जाँच / दोबारा लिखना (राउंड) */
    @Volatile var phase = ""
    var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile var listener: (() -> Unit)? = null
    // 3 दिसंबर 2026, 3:42 (मालिक: "जाँच के बाद दोबारा लिखो दबता ही नहीं") - असली वजह: finally में listener बुलाते वक़्त
    // job?.isActive अभी भी true था → बटन बंद ही रह जाता. अब running से (finally में listener से पहले null)
    val busy get() = running != null

    /** भाग (0..) / पूरी (-1) -> दिखने वाला नतीजा, रंग, लाल का छोटा सार, सुधरे भाग, गलतियों की ✗/✓ सूची */
    val shown = HashMap<Int, String>()
    val lights = HashMap<Int, StoryRecheck.Light>()
    val brief = HashMap<Int, String>()
    val fixes = HashMap<Int, Map<Int, String>>()
    /** 30 दिसंबर 2026: [fixes] किस कहानी पर बने - कहानी बाद में बदली = वह सुधरा भाग पुराना (बासी), मत लगाओ */
    private val fixedOn = HashMap<Int, List<String>>()
    /** 30 दिसंबर 2026: आख़िरी बार कोई भाग क्यों नहीं बदला (यूज़र को दिखे, सिर्फ़ DKLog नहीं) */
    @Volatile var lastWhy = ""
    val items = HashMap<Int, List<StoryRecheck.Item>>()
    /** जाँच के वक़्त का text - कहानी उसके बाद (हाथ से) बदली = रंग हटे */
    private val checked = HashMap<Int, String>()
    /** आख़िरी चक्कर का नोट (कितने बार, क्या बचा) */
    val after = HashMap<Int, String>()
    var key = ""

    /** कहानी बदली (नई कहानी) = पुराने नतीजे साफ़ */
    fun sync(k: String) { if (k != key) { key = k; shown.clear(); lights.clear(); brief.clear(); fixes.clear(); fixedOn.clear(); items.clear(); checked.clear(); after.clear() } }

    private fun textOf(which: Int): String = if (which < 0) StorySession.parts.joinToString("\n\u0000\n") else StorySession.parts.getOrNull(which).orEmpty()

    /** बटन का रंग (जाँच के बाद वह हिस्सा बदला = NONE) */
    fun light(which: Int): StoryRecheck.Light = if (checked[which] != textOf(which)) StoryRecheck.Light.NONE else lights[which] ?: StoryRecheck.Light.NONE

    /** बटन के नीचे का छोटा नोट: लाल = ✗/✓ सार, हरा = साफ़ */
    fun note(which: Int): String = when (light(which)) {
        StoryRecheck.Light.RED -> after[which].orEmpty().let { if (it.isBlank()) "" else it + "\n" } + brief[which].orEmpty()
        StoryRecheck.Light.GREEN -> after[which].orEmpty().let { if (it.isBlank()) "" else it + "\n" } + StoryAudit.NONE + " — कहानी साफ़ है"
        StoryRecheck.Light.NONE -> ""
    }

    fun stop() { StoryAi.cancelNow(); job?.cancel(); running = null; phase = ""; listener?.invoke() }

    /** बटन दबा: लाल = दोबारा लिखो (अपने-आप सुधार का चक्कर), नहीं तो जाँचो */
    fun tap(c: Context, which: Int) { if (running == which) stop() else if (light(which) == StoryRecheck.Light.RED) rewrite(c, which) else start(c, which) }

    fun start(c: Context, which: Int) = launch(c, which, false)
    fun rewrite(c: Context, which: Int) = launch(c, which, true)

    private fun launch(c: Context, which: Int, fix: Boolean) {
        if (busy || StorySession.busy) return
        val s = StorySession
        if (s.parts.isEmpty() || (which >= 0 && which >= s.parts.size)) return
        val app = c.applicationContext
        running = which
        // दबाते ही बटन बदले (पहले job शुरू होने तक पुराना लिखा रहता था)
        phase = if (fix && items[which] != null) "दोबारा लिख रहा हूँ…" else "जाँच रहा हूँ…"
        StoryAi.stopped = false
        job = scope.launch {
            try {
                val ai = StoryAi.fromPrefs(app) ?: run { shown[which] = "AI key नहीं मिली — सेटिंग्स → AI दिमाग"; return@launch }
                if (!fix || items[which] == null) check(ai, which) else fixLoop(ai, which)
            } catch (e: kotlinx.coroutines.CancellationException) {
                shown[which] = "रोक दिया" + items[which]?.let { "\n\n" + StoryRecheck.board(it) }.orEmpty()
            } catch (e: Exception) {
                shown[which] = "जाँच नहीं हो पाई: " + (e.message ?: e.javaClass.simpleName).take(160) + items[which]?.let { "\n\n" + StoryRecheck.board(it) }.orEmpty()
            } finally { running = null; phase = ""; key = StoryDirector.key(s.title, s.parts); listener?.invoke() }
        }
        listener?.invoke()
    }

    /** एक जाँच (code का नाप + AI): [which] -1 = पूरी कहानी, 0.. = वह पूरा भाग. [prevLines] = पिछली बातें (AI बताए ठीक हुईं या नहीं) */
    private suspend fun audit(ai: StoryAi, which: Int, prevLines: List<String>): Triple<StoryAudit.Report, List<StoryRecheck.Finding>, List<String>> {
        val s = StorySession
        s.unifySpelling()
        val parts = s.parts.toList(); val opts = s.opts; val bible = s.bible; val minutes = s.minutes
        val found = if (which < 0) StoryVeteran.findings(parts, opts, minutes, bible)
            else StoryVeteran.partFindings(parts[which], which + 1, parts.size, StoryPlan.perPart(minutes, parts.size), opts, bible, parts.take(which)).map { it.copy(part = which + 1) }
        val measured = found.map { (if (it.bad) "✗ " else "") + it.text }
        val ask = if (which < 0) StoryAudit.wholeRequest(opts, bible, measured, prevLines, s.title, parts)
            else StoryAudit.partRequest(opts, bible, measured, prevLines, parts, which + 1)
        // 30 दिसंबर 2026: जाँच कम temperature पर (हर बार अलग-अलग नई "गलतियाँ" न निकले)
        val res = withContext(Dispatchers.IO) { ai.write(StoryAudit.SYSTEM, listOf("user" to ask), StoryRecheck.AUDIT_TEMP) }
        val r1 = StoryAudit.parse(res.text, parts.size)
        // पुरानी बात का नंबर (P1..) = ठीक वही लाइन जो भेजी थी (AI ने नए शब्दों में लिखी तब भी सही ✓/✗ पर लगे)
        val r0 = r1.copy(previous = StoryRecheck.byId(r1.previous, prevLines))
        val r = if (which >= 0) r0.copy(problems = r0.problems.map { it.copy(part = which + 1) }) else r0
        // जाँच ने सुधरा भाग दिया = पहली बार दोबारा लिखते वक़्त पहले वही आज़माओ
        val min = StoryVeteran.minWords(opts, minutes)
        val ok = r.fixed.filter { (k, t) -> (which < 0 || k == which + 1) && StoryAudit.acceptable(parts, k, clean(opts, t, k, parts.size), min, opts.moralLine) }
            .mapValues { clean(opts, it.value, it.key, parts.size) }
        fixes[which] = ok; fixedOn[which] = parts
        return Triple(r, found, measured)
    }

    /** सूची + रंग स्क्रीन पर (हर कदम के बाद - ✗ उसी जगह ✓ बनता दिखे) */
    private fun publish(which: Int, list: List<StoryRecheck.Item>, measured: List<String>) {
        items[which] = list
        val light = StoryRecheck.lightOf(list)
        lights[which] = light; checked[which] = textOf(which)
        brief[which] = if (light == StoryRecheck.Light.RED) StoryRecheck.brief(list) else ""
        shown[which] = after[which].orEmpty().let { if (it.isBlank()) "" else it + "\n\n" } + StoryRecheck.board(list) +
            if (measured.isEmpty()) "" else "\n\ncode से नाप:\n" + measured.joinToString("\n") { "• $it" }
        listener?.invoke()
    }

    /** पहली जाँच: पूरा हिस्सा जाँचकर हर गलती की ✗ सूची (कहाँ + क्या टूटा/क्या कमी). true = हरा */
    private suspend fun check(ai: StoryAi, which: Int): Boolean {
        phase = "जाँच रहा हूँ…"; listener?.invoke()
        val (r, found, measured) = audit(ai, which, emptyList())
        after.remove(which)
        val list = StoryRecheck.items(r.problems, found)
        publish(which, list, measured)
        DKLog.d("Story जाँच ${if (which < 0) "पूरी" else "भाग ${which + 1}"}: ${list.size} गलतियाँ")
        return list.isEmpty()
    }

    /**
     * 3 दिसंबर 2026, 3:42 (मालिक): "दोबारा लिखो" = अपने-आप: गलत भाग (एक-एक करके) सच में सुधारो → वह पूरा भाग दोबारा जाँचो
     * (कहीं logic न टूटे, अचानक कुछ नया न आए) → ठीक हुई गलती पर ✓. कम से कम 5 बार / जितने भाग. पूरी कहानी वाले बटन पर
     * सब ✓ होने के बाद आख़िर में पूरी कहानी एक बार और जाँचो.
     */
    private suspend fun fixLoop(ai: StoryAi, which: Int) {
        val s = StorySession
        var list = items[which] ?: return
        val limit = StoryRecheck.fixRounds(s.parts.size)
        var round = 0; var finals = 0; var measured = emptyList<String>()
        val stuck = HashMap<Int, Int>()
        after.remove(which)
        while (true) {
            val total = s.parts.size
            if (StoryRecheck.open(list).isEmpty()) {
                if (which >= 0 || finals >= 2) break
                finals++
                phase = "सब ✓ — आख़िर में पूरी कहानी एक बार और जाँच रहा हूँ…"; listener?.invoke()
                val (r, found, m) = audit(ai, -1, list.map { "पूरी कहानी: " + it.text }.take(20))
                measured = m
                list = StoryRecheck.merge(list, StoryRecheck.items(r.problems, found), r.previous, null)
                publish(which, list, measured)
                if (StoryRecheck.open(list).isEmpty() || round >= limit) break
                continue
            }
            if (round >= limit) break
            round++
            val k = if (which >= 0) which + 1 else StoryRecheck.nextPart(list, total)
            if (k !in 1..total) break
            val mine = StoryRecheck.forPart(list, k, total)
            phase = "भाग $k सुधार रहा हूँ (बार $round/$limit, ✗ ${mine.size})…"; listener?.invoke()
            val changed = rewritePart(ai, which, k, mine.map { it.text })
            // 30 दिसंबर 2026: भाग नहीं बदला = उसे फिर जाँचना बेकार (हर FRESH जाँच नई बातें जोड़ती थी). दो बार न बदले = रुको, वजह बताओ
            if (!changed) {
                DKLog.d("Story सुधार: भाग $k इस बार नहीं बदला (बार $round): $lastWhy")
                stuck[k] = (stuck[k] ?: 0) + 1
                after[which] = "भाग $k का सुधार नहीं लगा" + (if (lastWhy.isNotBlank()) " ($lastWhy)" else "")
                publish(which, list, measured)
                if ((stuck[k] ?: 0) >= 2) break
                continue
            }
            // उस भाग की पूरी जाँच (सिर्फ़ बदली जगह नहीं) - पिछली बातें साथ, ताकि AI बताए कौन-सी ठीक हुई
            phase = "भाग $k पूरा दोबारा जाँच रहा हूँ (बार $round/$limit)…"; listener?.invoke()
            val onlyWhole = mine.all { it.part !in 1..total }
            if (onlyWhole) {
                val (r, found, m) = audit(ai, -1, mine.map { "पूरी कहानी: " + it.text })
                measured = m
                list = StoryRecheck.merge(list, StoryRecheck.items(r.problems, found), r.previous, null)
            } else {
                val (r, found, m) = audit(ai, k - 1, mine.map { "भाग $k: " + it.text })
                measured = m
                val sc = if (mine.any { it.part == 0 }) setOf(k, 0) else setOf(k)
                list = StoryRecheck.merge(list, StoryRecheck.items(r.problems, found), r.previous, sc)
            }
            after.remove(which)
            publish(which, list, measured)
        }
        val left = StoryRecheck.open(list).size
        val why = after[which].orEmpty().takeIf { it.startsWith("भाग ") && it.contains("सुधार नहीं लगा") }
        after[which] = (why?.let { "$it\n" } ?: "") + if (left == 0) "✓ $round बार में सब ठीक हो गया" + (if (finals > 0) " (आख़िर में पूरी कहानी भी जाँची)" else "")
            else "$round बार सुधारा — ✗ $left बाकी. \"${StoryRecheck.REWRITE}\" फिर दबाएँ या हाथ से बदलें."
        publish(which, list, measured)
    }

    /** भाग [k] को इन गलतियों के साथ दोबारा (जाँच का सुधरा भाग पहले, फिर AI 2 बार तक). true = बदला */
    private suspend fun rewritePart(ai: StoryAi, which: Int, k: Int, problems: List<String>): Boolean {
        val s = StorySession
        val parts = s.parts.toList()
        if (k !in 1..parts.size) return false
        val opts = s.opts; val bible = s.bible
        val min = StoryVeteran.minWords(opts, s.minutes)
        // 30 दिसंबर 2026 (मालिक: "दोबारा लिखो के बाद भी सही नहीं"): असली वजहें - (1) जाँच वाला सुधरा भाग पुरानी कहानी पर बना
        // हो सकता था (बाद में दूसरे भाग बदले) और कभी परखा नहीं गया कि गलतियाँ सच में ठीक हुईं; (2) कटा जवाब (MAX_TOKENS) भी लग जाता
        // था - भाग का अंत गायब; (3) नामंज़ूर सुधार की वजह AI को नहीं बताई जाती थी. अब: बासी सुधार नहीं, कटा नहीं, वजह के साथ 3 कोशिश.
        var t = fixes[which]?.get(k)?.takeIf { fixedOn[which] == parts && StoryAudit.acceptable(parts, k, it, min, opts.moralLine) && StoryRepeat.inPart(it, k, parts).isEmpty() }
        fixes[which] = fixes[which].orEmpty() - k
        var tries = 0; var why = ""
        lastWhy = ""
        while (t == null && tries < StoryRecheck.FIX_TRIES) {
            tries++
            val list = problems.ifEmpty { listOf("कमज़ोर हिस्सा मज़बूत करो") }
            val res = withContext(Dispatchers.IO) { ai.write(StoryCraft.system(StoryPrompt.SYSTEM), listOf("user" to StoryRecheck.rewriteRequest(opts, bible, parts, k, list, min, why)), StoryRecheck.FIX_TEMP) }
            val c = clean(opts, res.text, k, parts.size)
            why = if (res.cut) "the answer was cut off before the end - write the full part, a little tighter" else StoryAudit.reject(parts, k, c, min, opts.moralLine) ?: ""
            if (why.isEmpty()) t = c else DKLog.d("Story सुधार भाग $k कोशिश $tries नामंज़ूर: $why")
        }
        if (t == null) lastWhy = StoryRecheck.whyHindi(why)
        val changed = t != null && s.parts.size == parts.size && s.parts[k - 1] != t
        if (changed) s.parts[k - 1] = t!!
        s.unifySpelling()
        return changed
    }

    /** AI का लिखा भाग → कहानी के ढाँचे में (शीर्षक/परिचय हटाओ, polish, Moral नियम) */
    private fun clean(opts: StoryOptions, raw: String, k: Int, total: Int): String {
        var x = StoryPlan.clean(raw)
        if (k == 1) x = StoryCraft.splitCast(StoryPlan.splitTitle(x).second.ifBlank { x }).second
        x = opts.polish(x)
        return if (k < total || !opts.moralLine) StoryPlan.trimToSentence(StoryMoral.stripFromMiddle(x)) else x
    }

    /** पुराना "सुधार लगाओ" (अब "दोबारा लिखो" इसी रास्ते) - जाँच के सुधरे भाग कहानी में */
    fun apply(which: Int): Int {
        val f = fixes[which] ?: return 0
        val s = StorySession
        var n = 0
        f.forEach { (k, t) -> if (k in 1..s.parts.size) { s.parts[k - 1] = t; n++ } }
        fixes.remove(which)
        s.unifySpelling()
        key = StoryDirector.key(s.title, s.parts)
        listener?.invoke()
        return n
    }
}
