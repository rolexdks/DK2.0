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
    fun growRequest(bible: StoryBible?, parts: List<String>, k: Int, want: Int): String = buildString {
        if (bible != null) append(bible.brief()).append("\n\n")
        parts.getOrNull(k - 2)?.let { append("[भाग ${k - 1} - पहले का, वैसा ही रहेगा]\n").append(it.takeLast(1200)).append("\n\n") }
        append("[भाग $k - इसे लंबा करना है]\n").append(parts[k - 1]).append("\n\n")
        parts.getOrNull(k)?.let { append("[भाग ${k + 1} - बाद का, वैसा ही रहेगा]\n").append(it.take(1000)).append("\n\n") }
        val have = StoryPlan.wordCount(parts[k - 1])
        append("The story is shorter than the minimum for its duration. Part $k has $have words; rewrite ONLY part $k to about ${want.coerceAtMost(MAX_PART)} words ")
        append("(never above $MAX_PART) by adding REAL new beats that fit the plan - a short scene, a real exchange of dialogue, a small action or clue that matters later. ")
        append("NO filler, no repetition of earlier lines, no new main character without setup. Same events, names and facts; start and end at the same points so it joins the parts before and after. ")
        append("Same format (नरेशन: lines, \"नाम (संकेत): लाइन\" dialogue). ")
        append(if (k == parts.size) "This is the LAST part: keep the ending and the final \"Moral:\" block exactly at the end." else "No moral in this part.")
        append(" Output only the story text of part $k.")
    }

    /** बढ़ा हुआ भाग तभी लो जब सच में लंबा हुआ, सीमा में रहा, और जाँच में बिगड़ा नहीं */
    fun grown(old: String, new: String, k: Int, total: Int, bible: StoryBible?, parts: List<String>, opts: StoryOptions?): Boolean {
        val a = StoryPlan.wordCount(old); val b = StoryPlan.wordCount(new)
        if (new.isBlank() || b <= a + 20 || b > MAX_PART + 60) return false
        if (k == total && StoryMoral.split(new).second.isBlank()) return false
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

    /** एक भाग का नाप (बटन "इस पार्ट को जाँचो") */
    fun measurePart(text: String, n: Int, total: Int, perPart: Int, opts: StoryOptions, bible: StoryBible?, earlier: List<String>): List<String> {
        val out = mutableListOf<String>()
        val w = StoryPlan.wordCount(text)
        out.add("शब्द: $w (इस भाग का लक्ष्य लगभग $perPart, सीमा $MAX_PART)" + when { w < perPart * 9 / 10 -> " - कम"; w > MAX_PART -> " - ज़्यादा"; else -> " - ठीक" })
        opts.dialogueTarget()?.let { t -> val d = StoryCraft.dialogueShare(text); out.add("संवाद: लगभग $d% (चुना: $t%)" + if (kotlin.math.abs(d - t) > 3) " - फ़र्क़ 3% से ज़्यादा" else " - ठीक") }
        val (c, all) = cueShare(text)
        if (all > 0) out.add("(संकेत) वाली लाइनें: $c / $all")
        StoryFix.longLines(text).takeIf { it.isNotEmpty() }?.let { out.add("लंबे संवाद: ${it.size} (जैसे \"${it.first().take(60)}\")") }
        narrationBlocks(text).takeIf { it > 0 }?.let { out.add("नरेशन के ढेर: $it") }
        trailing(text).takeIf { it > 0 }?.let { out.add("\"...\" पर ख़त्म लाइनें: $it") }
        banned(text).takeIf { it.isNotEmpty() }?.let { out.add("मना किए घिसे वाक्य: " + it.joinToString()) }
        StoryCraft.cliches(text).takeIf { it.isNotEmpty() }?.let { out.add("घिसे वाक्य: " + it.joinToString()) }
        out.addAll(opts.adjust(StoryCheck.part(text, n, total, bible, earlier), text, n).map { (if (it.severe) "बड़ी कमी: " else "कमी: ") + it.text })
        return out.distinct()
    }

    /** पूरी कहानी का नाप (बटन "पूरी कहानी दोबारा जाँचो" + आख़िरी जाँच) */
    fun measure(parts: List<String>, opts: StoryOptions, minutes: Int, bible: StoryBible?): List<String> {
        val out = mutableListOf<String>()
        val w = total(parts); val min = minWords(opts, minutes)
        out.add("कुल शब्द (code से गिने): $w / कम से कम $min (${if (min > 0) w * 100 / min else 100}%)" + if (w < min) " - कम है, असली सीन जोड़ो" else " - ठीक")
        val all = parts.joinToString("\n")
        opts.dialogueTarget()?.let { t ->
            out.add("कुल संवाद: लगभग ${StoryCraft.dialogueShare(all)}% (चुना: $t%)")
            parts.forEachIndexed { i, p -> val d = StoryCraft.dialogueShare(p); if (StoryPlan.wordCount(p) > 120 && kotlin.math.abs(d - t) > 3) out.add("भाग ${i + 1}: संवाद लगभग $d% (चुना $t%, फ़र्क़ 3% से ज़्यादा)") }
        }
        val (c, n) = cueShare(all)
        if (n >= 8 && !opts.cueEvery && opts.emotionCue && c * 10 > n * 8) out.add("लगभग हर लाइन पर (संकेत): $c / $n - सिर्फ़ ज़रूरत वाली लाइनों पर रखो")
        if (bible != null) {
            dialogueCounts(parts, bible.names()).filter { it.value < 2 }.forEach { (k, v) -> out.add("किरदार $k के सिर्फ़ $v संवाद (कम से कम 2 चाहिए; उसका अंत भी दिखे)") }
            bible.core.takeIf { it.isNotBlank() }?.let { core -> coreSpots(parts, core)?.let { (a, b, e) ->
                if (!(a && b && e)) out.add("शीर्षक का केंद्र \"$core\" - शुरू: ${if (a) "हाँ" else "नहीं"}, बीच: ${if (b) "हाँ" else "नहीं"}, अंत: ${if (e) "हाँ" else "नहीं"}")
            } }
        }
        banned(all).takeIf { it.isNotEmpty() }?.let { out.add("मना किए घिसे वाक्य: " + it.joinToString()) }
        trailing(all).takeIf { it > 0 }?.let { out.add("\"...\" पर ख़त्म लाइनें: $it") }
        narrationBlocks(all).takeIf { it > 0 }?.let { out.add("नरेशन के ढेर: $it") }
        StoryFix.longLines(all).takeIf { it.isNotEmpty() }?.let { out.add("लंबे संवाद (15+ शब्द): ${it.size}") }
        if (opts.hindiFamily) StoryOpt.marathi(all).takeIf { it.isNotEmpty() }?.let { out.add("मराठी शब्द: " + it.joinToString()) }
        return out
    }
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
1) First one JSON object on its own: {"previous":[{"problem":"<short Hindi>","fixed":true|false}],"problems":[{"part":<number or 0 for the whole story>,"where":"<short Hindi>","what":"<short Hindi>","why":"<short Hindi>"}],"no_problem":true|false,"weakest":"<short Hindi - only when no_problem is true: which section you strengthened>"}
2) Then the corrected text - ONLY for parts you changed, each as:
$START<number>>>>
<full corrected text of that part, same format: नरेशन: lines, "नाम (संकेत): लाइन" dialogue>
$END
Rules: if you find NO real problem, set "no_problem": true, say nothing false, and only strengthen the weakest section (one part). Fix at most $MAX_PARTS parts per check, the most important first. A corrected part must keep the same events, names and facts, join smoothly with the parts before and after, never exceed 600 words, and must not make the story shorter than its minimum - if a fix removes words, add real scenes. The LAST part keeps the ending and the final "Moral:" block at the very end. Write the corrected text in the language chosen in the form.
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
""".trim()

    val PART_POINTS = """
CHECK ONLY THIS ONE PART: continuity with the earlier parts (names, facts, places, time), character/condition mismatches (e.g. an illiterate person reading), word count (MEASURED), long dialogue lines, narration blocks, clichés, lines trailing off with "...", over-used emotion cues, and whether the selected options are being followed in this part. Use "part": the part number for every problem.
""".trim()

    private fun previous(prev: List<String>) = if (prev.isEmpty()) "" else "\nPROBLEMS LISTED BY THE PREVIOUS CHECK (say for each whether it is now fixed):\n" + prev.joinToString("\n") { "- $it" } + "\n"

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
            if (fixed.isNotEmpty()) append("\nसुधरे भाग तैयार: ").append(fixed.keys.sorted().joinToString { "भाग $it" }).append(" — \"सुधार लगाओ\" दबाएँ\n")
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
            val prev = o.optJSONArray("previous")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { it.optString("problem").trim() to it.optBoolean("fixed") }
                .filter { it.first.isNotBlank() } }.orEmpty()
            Report(probs, prev, probs.isEmpty(), o.optString("weakest").trim().let { if (it == "null") "" else it }, fixed)
        } catch (_: Exception) { Report(emptyList(), emptyList(), false, "", fixed) }
    }

    /** सुधरा भाग तभी लगे जब खाली न हो, सीमा में हो, आख़िरी भाग का Moral बचा हो, और पूरी कहानी न्यूनतम से छोटी न हो */
    fun acceptable(parts: List<String>, k: Int, new: String, min: Int): Boolean {
        if (new.isBlank() || k !in 1..parts.size) return false
        if (StoryPlan.wordCount(new) > StoryVeteran.MAX_PART + 60) return false
        if (StoryPlan.wordCount(new) * 10 < StoryPlan.wordCount(parts[k - 1]) * 7) return false
        if (k == parts.size && StoryMoral.split(new).second.isBlank()) return false
        val after = StoryVeteran.total(parts) - StoryPlan.wordCount(parts[k - 1]) + StoryPlan.wordCount(new)
        return after >= min || after >= StoryVeteran.total(parts)
    }
}

/** बटन वाली जाँच का काम - स्क्रीन बंद/घूमने पर भी बना रहे */
object StoryAuditSession {
    /** -1 = पूरी कहानी; 0.. = भाग */
    @Volatile var running: Int? = null
    var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile var listener: (() -> Unit)? = null
    val busy get() = job?.isActive == true

    /** भाग (0..) / पूरी (-1) -> दिखने वाला नतीजा, सुधरे भाग, पिछली बातें */
    val shown = HashMap<Int, String>()
    val fixes = HashMap<Int, Map<Int, String>>()
    private val prev = HashMap<Int, List<String>>()
    var key = ""

    /** कहानी बदली (नई कहानी) = पुराने नतीजे साफ़ */
    fun sync(k: String) { if (k != key) { key = k; shown.clear(); fixes.clear(); prev.clear() } }

    fun stop() { StoryAi.cancelNow(); job?.cancel(); running = null; listener?.invoke() }

    fun start(c: Context, which: Int) {
        if (busy || StorySession.busy) return
        val s = StorySession
        if (s.parts.isEmpty() || (which >= 0 && which >= s.parts.size)) return
        val app = c.applicationContext
        running = which; shown.remove(which); fixes.remove(which)
        StoryAi.stopped = false
        val parts = s.parts.toList(); val opts = s.opts; val bible = s.bible; val minutes = s.minutes
        job = scope.launch {
            try {
                val ai = StoryAi.fromPrefs(app) ?: run { shown[which] = "AI key नहीं मिली — सेटिंग्स → AI दिमाग"; return@launch }
                val measured = if (which < 0) StoryVeteran.measure(parts, opts, minutes, bible)
                    else StoryVeteran.measurePart(parts[which], which + 1, parts.size, StoryPlan.perPart(minutes, parts.size), opts, bible, parts.take(which))
                val ask = if (which < 0) StoryAudit.wholeRequest(opts, bible, measured, prev[which].orEmpty(), s.title, parts)
                    else StoryAudit.partRequest(opts, bible, measured, prev[which].orEmpty(), parts, which + 1)
                val out = withContext(Dispatchers.IO) { ai.write(StoryAudit.SYSTEM, listOf("user" to ask)).text }
                val r = StoryAudit.parse(out, parts.size)
                val min = StoryVeteran.minWords(opts, minutes)
                val ok = r.fixed.filter { (k, t) -> (which < 0 || k == which + 1) && StoryAudit.acceptable(parts, k, opts.polish(t), min) }.mapValues { opts.polish(it.value) }
                shown[which] = r.copy(fixed = ok).text(measured)
                fixes[which] = ok
                prev[which] = r.problemLines()
                DKLog.d("Story जाँच ${if (which < 0) "पूरी" else "भाग ${which + 1}"}: ${r.problems.size} बातें, ${ok.size} सुधरे भाग")
            } catch (e: kotlinx.coroutines.CancellationException) {
                shown[which] = "जाँच रोक दी"
            } catch (e: Exception) {
                shown[which] = "जाँच नहीं हो पाई: " + (e.message ?: e.javaClass.simpleName).take(160)
            } finally { running = null; listener?.invoke() }
        }
        listener?.invoke()
    }

    /** "सुधार लगाओ" - सुधरे भाग कहानी में (कहानी उसी बीच बदली न हो) */
    fun apply(which: Int): Int {
        val f = fixes[which] ?: return 0
        val s = StorySession
        var n = 0
        f.forEach { (k, t) -> if (k in 1..s.parts.size) { s.parts[k - 1] = t; n++ } }
        fixes.remove(which)
        shown[which] = (shown[which].orEmpty().substringBefore("\nसुधरे भाग तैयार") + "\n\n✓ $n भाग सुधार दिए — चाहें तो फिर से जाँचें").trim()
        key = StoryDirector.key(s.title, s.parts)
        listener?.invoke()
        return n
    }
}
