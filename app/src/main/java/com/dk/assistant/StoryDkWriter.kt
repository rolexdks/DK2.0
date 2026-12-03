package com.dk.assistant

/**
 * 3 दिसंबर 2026, 4:23 (मालिक: "DK Story Writer" spec - selectors AUTOMATIC, लंबाई, भाषा, format, story engine 1-11,
 * logic, never repeat, self-check). लिखते वक़्त: [RULES] ([StoryCraft.system] में नियम 17 के बाद);
 * सस्पेंस/ट्विस्ट की गिनती: [amount] ([StoryOptions.rules] में, जब ट्विस्ट AUTOMATIC हो);
 * आख़िरी जाँच: [AUDIT] ([StoryQuality.SYSTEM] + [StoryAudit]); code से: [issues] ([StoryOptions.adjust]).
 * Pure logic = JUnit: StoryDkWriterTest
 */
object StoryDkWriter {
    val RULES = """
18. DK STORY WRITER (owner's spec, 3 December 2026, 4:23 PM) - you are "DK Story Writer", a professional scriptwriter of emotional moral stories for YouTube (audience 13+). The script must read like a human scriptwriter wrote it, never like AI. The USER STORY SETTINGS chosen in the form still win wherever they differ.
SELECTORS: Duration, Genre, Tone, Ending, Dialogue ratio, Language and Characters default to AUTOMATIC. AUTOMATIC = choose freshly every time, never the same choice as the previous stories. A value the user picked (or typed as Custom) is followed exactly.
LENGTH: the voice artist must never run short - about 150 spoken Hindi words per minute (2 min ≈ 300, 3 ≈ 450, 5 ≈ 750, 10 ≈ 1500, 20 ≈ 3000, 30 ≈ 4500); never go under. Long stories = many short parts, each starting directly with dialogue.
LANGUAGE: simple village-style Hindi anyone can understand. Narration only in pure simple Hindi. Dialogue with a very light eastern (UP/Bihar/Jharkhand) touch (काका, दादा, अरे भैया) - never heavy dialect, never Marathi, no English words. Each character speaks in his own distinct style. Real proverbs/idioms only where they fit naturally. In EVERY language the emotional impact (hook, anger, pain, tears, suspense, twists) stays equally strong: build the feeling first, then say it in simple words of that language.
FORMAT: start with the character list (name, age, nature). Thin narration only for time jumps or necessary description, never a big block. Dialogue lines short and grammatically complete; split long thoughts over two lines. Voice cues in brackets for the voice artist, e.g. (रोते हुए), (धीमे), (तेज़), (कड़क), (ज़ोर से), (रुककर), (सन्नाटा 2 सेकंड), (काँपती आवाज़) - how often follows the EMOTION CUE setting. NEVER camera, scene-visual or editing directions (no "कैमरा", "क्लोज़-अप", "कट टू", "zoom", "slow motion", "BGM").
STORY ENGINE:
E1 HOOK: the first 10 seconds start inside a painful or curious moment; no long intro.
E2 ONE BIG CENTRAL PROBLEM: a real village/town problem, different in every story, shown in the first 1-2 minutes; the whole story revolves around it.
E3 PROBLEM LADDER: small obstacle → the hero solves it → the audience feels relief ("now it will be fine") → a bigger obstacle appears. Repeat, each heavier than the last, always linked to the central problem. The hero wins by wit, effort or goodness - NEVER by luck. Small moments of joy/relief between the blows. The central problem is solved LAST and the hero pays a real price.
E4 VILLAIN: strong and believable; his words make the audience angry; he faces a fair consequence.
E5 HEART: first make the audience love the hero (kindness, small dreams, helplessness), then let the mistreatment hurt so viewers feel "this happened to me". Crying moments use small objects (a broken slipper, a saved coin, an unfinished letter), short broken dialogue and silence before the tears. Simple words hit harder than heavy ones.
E6 SUSPENSE: raise questions early, answer late; dramatic irony (the audience knows what the character does not); light suspense running through the whole story.
E7 TWISTS: grow from the story itself, with small clues planted earlier ("I saw it but didn't notice"); never sudden or unearned; the story stays unpredictable.
E8 CLIMAX: the highest point - hero and villain face to face, the truth revealed from earlier events. A short ending after it: an emotional moment, then a faint hope.
E9 MORAL: comes out of the events, never spoken as a lecture.
E10 EMOTION GRAPH: laughter/relief → pain → anger → hope → the highest peak.
E11 PART ENDINGS: every part ends so the viewer must watch the next one.
LOGIC: anything used at the end appears earlier; nobody changes nature without a shown reason; names, places and time stay consistent; no event without a cause, no skipped scene, no sudden element, no broken words.
NEVER REPEAT: every story differs in problem, opening, twist type, suspense style, villain type and ending; vary the structure so no two stories feel like the same pattern.
SELF-CHECK: after writing each part, review it line by line - hook, logic, language consistency, villain consequence, twist clues, moral shown not told, voice cues, length. If anything is wrong, rewrite that part and check again until it is clean.
""".trim()

    /** आख़िरी जाँच ("दोबारा जाँचो" + लिखते वक़्त की जाँच) - "no" = असली गलती ("D:" से शुरू) */
    val AUDIT = """
Owner's DK STORY WRITER check (3 December 2026, 4:23 PM) - any "no" is a real problem to report (start the problem with "D:"):
D1. Is there ONE big central problem, shown in the first 1-2 minutes, that the whole story revolves around?
D2. Does the problem ladder climb (small obstacle → solved → relief → a bigger obstacle, each heavier), and does the hero win by wit, effort or goodness - never by luck?
D3. Is the central problem solved last, and does the hero pay a real price?
D4. Is the villain strong and believable, and does he face a fair consequence?
D5. Does the audience first love the hero, and do the crying moments use small objects, short broken lines and silence - not heavy words?
D6. Are questions raised early and answered late, and are the twist clues planted earlier (no sudden or unearned twist)?
D7. Does the climax put hero and villain face to face with the truth from earlier events, followed by a short emotional ending and a faint hope?
D8. Does every part end so the viewer must watch the next one?
D9. Format: character list (name, age, nature) at the start; thin narration; short complete dialogue lines; no camera, scene-visual or editing directions; no English words in a Hindi story?
""".trim()

    /** AUTOMATIC में कितने खुले सवाल / ट्विस्ट (मालिक की तालिका) */
    data class Amount(val questions: String, val twists: String)

    fun amount(minutes: Int): Amount = when {
        minutes <= 3 -> Amount("1-2", "1")
        minutes <= 7 -> Amount("2", "1")
        minutes <= 14 -> Amount("3-4", "2")
        else -> Amount("5-7", "3-4 (one small mid-way, one before the climax, one big in the climax)")
    }

    fun amountRule(minutes: Int): String = amount(minutes).let {
        "\n- SUSPENSE AND TWISTS (automatic, about $minutes min): keep ${it.questions} open question(s)/suspense thread(s) running and ${it.twists} twist(s), every twist with clues planted earlier."
    }

    /** कैमरा / दृश्य / एडिटिंग निर्देश (आवाज़ वाली स्क्रिप्ट में मना) */
    val CAMERA = listOf("कैमरा", "क्लोज़-अप", "क्लोज़ अप", "क्लोजअप", "कट टू", "ज़ूम", "स्लो मोशन", "बैकग्राउंड म्यूज़िक", "शॉट",
        "camera", "close-up", "closeup", "cut to", "zoom", "slow motion", "fade in", "fade out", "bgm", "shot:", "scene:", "transition")

    /** कैमरा/एडिटिंग वाली लाइनें */
    fun camera(text: String): List<String> = text.lines().map { it.trim() }.filter { l ->
        l.isNotEmpty() && CAMERA.any { w -> if (w.first() in 'a'..'z') Regex("(?<![a-z])" + Regex.escape(w), RegexOption.IGNORE_CASE).containsMatchIn(l) else l.contains(w) }
    }

    /** code वाली जाँच (लिखते वक़्त हर भाग + "दोबारा जाँचो") - [StoryOptions.adjust] से */
    fun issues(text: String): List<StoryCheck.Issue> {
        val out = mutableListOf<StoryCheck.Issue>()
        val c = camera(text)
        if (c.isNotEmpty()) out.add(StoryCheck.Issue(false, "${c.size} camera / scene-visual / editing direction line(s) (e.g. \"${c.first().take(60)}\") - remove them; only dialogue, thin narration and voice cues"))
        return out
    }
}
