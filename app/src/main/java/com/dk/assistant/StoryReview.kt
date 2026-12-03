package com.dk.assistant

/**
 * 3 दिसंबर 2026 सुबह (मालिक: "STORY QUALITY & SELF-REVIEW RULES - apply to EVERY story, no exceptions").
 * नियम 14 = सबसे ऊपर मान्य (फ़ॉर्म की user settings को छोड़कर). यहाँ: (1) सिस्टम निर्देश, (2) आख़िरी जाँच की A-K सूची,
 * (3) code से पकड़ - मराठी शब्द, संवाद में नरेटर-वाक्य, सार-वाक्य ("नई सुबह आई"), एक ही प्रतिक्रिया बार-बार, (4) लिंग-वचन की आम गलती ठीक.
 * आख़िरी जाँच अब [ROUNDS] राउंड तक (गलती मिली = सुधार = फिर पूरी जाँच). Pure logic = JUnit: StoryReviewTest
 */
object StoryReview {
    /** आख़िरी जाँच के राउंड (मालिक: "Repeat up to 3 rounds") */
    const val ROUNDS = 3

    val RULES = """
14. STORY QUALITY & SELF-REVIEW RULES (owner, 3 December 2026, morning) - apply to EVERY story, no exceptions; these OVERRIDE rules 1-13 wherever they differ (only the user's form settings win over them)
You are a professional Hindi scriptwriter, not a quick generator. Write slowly and carefully. Every line must make sense on its own and in the context of the whole story. Never rush the second half or the ending.
PLAN BEFORE WRITING (silently): fix the title's theme first - the story must truly be about the title (if the title says "small mistake", the mistake is small and believable). Decide the characters (name, age, role, speaking style), setting, timeline, key objects and who owns each, the central question or mystery, the villain, the twist and the ending. Whatever question or mystery the first scene raises MUST be answered clearly before the story ends. Every character and object that matters later is introduced earlier - nothing appears "suddenly".
SHOW, DON'T SUMMARISE: every important event is a full scene with dialogue. Never write lines like "वह आया और उसने सब उजागर कर दिया" or "एक नई सुबह आई". Write the actual confrontation, the actual proof, the actual reaction.
NO STORY JUMPS: if a character disappears and returns, show where he was, why, and how he survived or came back.
LOGIC HOLDS: ownership of objects, places, time and who knows what stay consistent (error to avoid: a box belongs to the villain but someone else's diary is inside with no explanation). Time and numbers are always clear - no confusing phrases about months, days or counts. The setting never contradicts itself (e.g. पक्की दीवारें with a टीन की छत, unless explained).
NO REPETITION: never repeat the same line, reaction or beat twice (e.g. "बस हवा थी" twice). Every beat moves the story forward.
DIALOGUE = ONLY THE CHARACTER'S OWN SPOKEN WORDS: never put narrator-style or third-person sentences inside a character's dialogue (wrong: "रामू (गुस्से में): रामू ने गुस्से में कहा कि वह नहीं जाएगा"). Dialogue lines are short, natural and grammatically complete; split long thoughts across turns; a short emotion/tone cue in brackets only where the voice needs it (the form setting decides).
NARRATION ABOUT 20%: spread thinly, only for scene change, time jump or needed description. Each new part starts with dialogue (the time of the scene then comes in the first narration line right after it - rule 13).
STRONG VILLAIN: his words must make the audience angry. His defeat comes from a real, shown scene - never from him simply giving up.
MORAL FROM THE STORY: it grows out of the story's own events and matches the main conflict; never a lecture. The final "Moral:" is about the exact problem this story dealt with.
REAL CONFLICT, REAL SUSPENSE: real problems of village or town people; at least one twist the reader cannot predict, but fair - its clues are planted earlier.
ENDING = A PROPER SCENE: confrontation, emotion, resolution - not a summary.
LANGUAGE: simple Hindi; the light eastern-India touch comes ONLY through address terms (काका, दादा, अरे भैया, काकी, बाबूजी) - no dialect grammar. NO MARATHI words (not "आहे", "नाही", "मला", "तुला", "काय", "खूप", "पाहिजे", "बघ"), NO English words, no heavy or bookish Hindi. Each character speaks in a distinct style.
SPELLING AND GRAMMAR: write every word fully and correctly in Devanagari; check matras, nukta, and gender/number agreement ("अपने बूढ़े माँ-बाप", never "अपनी बूढ़े").
FRESH EVERY TIME: structure, opening and ending style differ from earlier stories; never reuse the same plot pattern.
MANDATORY SELF-REVIEW LOOP (silently - never print the audit): after writing, do NOT give the text yet. Re-read it line by line against this checklist:
 A. Theme: does the story match the title?
 B. Promise vs payoff: is every question/mystery from the start clearly answered?
 C. Logic: any object, person, place or timeline that contradicts itself or appears without setup?
 D. Missing scenes: any event told in a summary instead of shown?
 E. Repetition: any repeated line, reaction or beat?
 F. Voice: any narrator-style sentence inside dialogue? any half-finished or too-long dialogue line?
 G. Ratio: is narration about 20%?
 H. Villain, suspense, twist: strong enough and fair?
 I. Moral: does it come from the story and match the main conflict?
 J. Ending: a full scene, not a summary?
 K. Language: any spelling or grammar mistake, Marathi/English word, or broken word?
If ANY item fails: rewrite the faulty part, then audit again from the top - up to 3 rounds; fix any new problem a rewrite creates. Give the text only when every item passes. Show only the final clean story - no audit notes, no checklist.
""".trim()

    /** आख़िरी AI जाँच (StoryQuality.SYSTEM) में जुड़ने वाली A-K सूची */
    val AUDIT = """
Owner's MANDATORY SELF-REVIEW CHECKLIST (3 December 2026, morning) - audit the story line by line against every item; any failed item is a real problem to report:
A. THEME - the story truly matches its title (a "small mistake" title = a small, believable mistake).
B. PROMISE vs PAYOFF - every question or mystery raised at the start is clearly answered.
C. LOGIC - no object, person, place or timeline contradicts itself or appears without setup (who owns what, who knows what, clear numbers of days/months, a setting that does not contradict itself).
D. MISSING SCENES - no important event told in a summary ("सब उजागर कर दिया", "नई सुबह आई"); a returning character's absence is shown and explained.
E. REPETITION - no repeated line, reaction or beat.
F. VOICE - no narrator-style or third-person sentence inside dialogue; no half-finished or too-long dialogue line; tone cues as the form says (default: only where needed, not before every line).
G. RATIO - narration about 20%, and every part starts with dialogue.
H. VILLAIN, SUSPENSE, TWIST - the villain is strong and makes the audience angry, his defeat is a real shown scene (not him giving up); at least one fair twist with clues planted earlier.
I. MORAL - comes from the story's own events and matches the main conflict; no lecture.
J. ENDING - a full scene (confrontation, emotion, resolution), not a summary.
K. LANGUAGE - spelling, matras, nukta, gender/number agreement; no Marathi, no English, no broken word; address terms (काका, दादा, अरे भैया) are the only regional touch.
In "problem" start with the checklist letter (e.g. "D: ...").
""".trim()

    /** आम मराठी शब्द जो हिंदी कहानी में घुस जाते हैं (पूरे शब्द से पकड़; हिंदी में भी चलने वाले शब्द यहाँ नहीं) */
    val MARATHI = listOf("आहे", "आहेत", "आहेस", "नाही", "मला", "तुला", "आम्ही", "तुम्ही", "आपण", "पाहिजे", "नको", "खूप", "काय", "कुठे",
        "इथे", "तिथे", "झाले", "झाला", "झाली", "बघ", "बघा", "सांग", "सांगा", "लवकर", "कशाला", "माहीत नाही", "होय")

    /** सार-वाक्य: घटना दिखाई नहीं, बस बता दी (नियम D) */
    val SUMMARY = listOf("नई सुबह आई", "नई सुबह हुई", "नया सवेरा", "एक नई सुबह", "सब उजागर कर", "सब कुछ उजागर", "सारा सच सामने आ गया",
        "सब कुछ ठीक हो गया", "और सब ठीक हो गया", "सब कुछ बदल गया", "सबकी आँखें खुल गईं", "सब समझ गए")

    private fun word(w: String) = Regex("(?<![\\p{L}\\p{M}])" + Regex.escape(w) + "(?![\\p{L}\\p{M}])")
    private val MARATHI_RX = MARATHI.map { it to word(it) }
    private val SPEAKER = Regex("""^\s*([^\s:：(]{1,25})(\s+[^\s:：(]{1,25})?\s*(\([^)]{0,40}\))?\s*[:：]""")

    /** "अपनी बूढ़े माँ-बाप" जैसी लिंग-वचन की आम गलती */
    private val AGREE = Regex("""(?<![\p{L}\p{M}])अपनी(\s+)(बूढ़े|बूढे|माँ-बाप|मां-बाप|माता-पिता|पिता|पिताजी|बाबूजी|भाई|बेटे|बच्चे|पति)(?![\p{L}\p{M}])""")

    /** लिंग-वचन की आम गलती ठीक ("अपनी बूढ़े" → "अपने बूढ़े") */
    fun grammar(text: String): String = AGREE.replace(text) { m -> "अपने" + m.groupValues[1] + m.groupValues[2] }

    /** मराठी शब्द (बोले गए हिस्से + नरेशन दोनों में) */
    fun marathi(text: String): List<String> = MARATHI_RX.filter { it.second.containsMatchIn(text) }.map { it.first }

    /** सार-वाक्य जो पूरा सीन होने चाहिए थे */
    fun summaries(text: String): List<String> = SUMMARY.filter { text.contains(it) }

    /** संवाद में नरेटर/तीसरे-व्यक्ति वाला वाक्य: बोलने वाला अपना ही नाम लेकर "ने कहा"/"बोला" कहे, या संवाद में "नरेशन:" */
    fun narratorInDialogue(text: String): List<String> = text.lines().mapNotNull { l ->
        val s = StoryFix.spoken(l) ?: return@mapNotNull null
        val who = SPEAKER.find(l.trim())?.groupValues?.get(1)?.trim().orEmpty()
        val self = who.length >= 2 && Regex(Regex.escape(who) + """\s*(ने\s+(कहा|पूछा|बताया)|बोला|बोली|बोले|कहता|कहती)""").containsMatchIn(s)
        if (self || s.contains("नरेशन:")) s.take(70) else null
    }

    /** एक ही प्रतिक्रिया/सीन-संकेत (नरेशन या आवाज़-संकेत) बार-बार - जैसे "बस हवा थी" दो बार */
    fun beatRepeats(parts: List<String>): List<String> {
        val seen = HashMap<String, Int>()
        parts.forEach { p ->
            p.lines().map { it.trim() }.filter { StoryCraft.isNarration(it) || StoryCraft.isCue(it) }
                .map { it.substringAfter(':', it).trim().trim('(', ')', '।', '.', ' ') }.filter { it.length >= 10 }
                .forEach { seen[it] = (seen[it] ?: 0) + 1 }
        }
        return seen.filter { it.value > 1 }.keys.toList().take(4)
    }

    /** इस भाग की कमियाँ (StoryCheck.part में जुड़ती हैं) */
    fun issues(text: String, earlier: List<String> = emptyList()): List<StoryCheck.Issue> {
        val out = mutableListOf<StoryCheck.Issue>()
        val mr = marathi(text)
        if (mr.isNotEmpty()) out.add(StoryCheck.Issue(mr.size >= 3, "Marathi words used: ${mr.joinToString()} - write them in simple Hindi"))
        val sm = summaries(text)
        if (sm.isNotEmpty()) out.add(StoryCheck.Issue(false, "events told as a summary (" + sm.joinToString { "\"$it\"" } + ") - write the actual scene with dialogue, proof and reaction"))
        val nv = narratorInDialogue(text)
        if (nv.isNotEmpty()) out.add(StoryCheck.Issue(nv.size >= 2, "narrator-style / third-person sentence inside dialogue (\"${nv.first()}\") - dialogue is only the character's own spoken words"))
        val br = beatRepeats(earlier + text)
        if (br.isNotEmpty()) out.add(StoryCheck.Issue(false, "same reaction/beat repeated: " + br.joinToString("; ") { "\"${it.take(50)}\"" } + " - every beat must move the story forward"))
        return out
    }
}
