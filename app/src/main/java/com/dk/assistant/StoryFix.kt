package com.dk.assistant

/**
 * 3 दिसंबर 2026 (मालिक: एक कहानी में मिली कमियाँ - समय उलझा, सुराग अधूरे, गायब होने की वजह कमज़ोर, स्वभाव बदला,
 * लंबे/किताबी संवाद, भारी नरेशन, फिल्मी अंत और उलटी सीख, वर्तनी की गलती). नियम 13 = सबसे ऊपर मान्य.
 * यहाँ: (1) सिस्टम निर्देश में जुड़ने वाले नियम, (2) code से पकड़ - लंबे संवाद, किताबी शब्द, समय बीतने के बाद "कल",
 * (3) आम वर्तनी की गलतियाँ code से ठीक. Pure logic = JUnit: StoryFixDec3Test
 */
object StoryFix {
    /** एक संवाद में ज़्यादा से ज़्यादा शब्द */
    const val MAX_WORDS = 15
    /** इतने या ज़्यादा लंबे संवाद = वही भाग एक बार दोबारा */
    const val LONG_SEVERE = 4

    val RULES = """
13. OWNER'S STORY FIX RULES (3 December 2026) - these OVERRIDE rules 1-12 wherever they differ
Keep the same format: dialogue as "नाम (भाव): संवाद" and narration lines as "नरेशन: ...".
TIME MUST BE CLEAR AND CORRECT: day, night, morning and the order of months stay clear and right in every part. Every scene starts with a narration line that says the time plainly (e.g. "नरेशन: अगली सुबह...", "नरेशन: एक महीने बाद, शाम को..."). If a month (or more) has passed since an event, no character calls that event "कल" - they say "पिछले महीने", "उस दिन", "महीना भर पहले". Never jump back and forth in time without saying so. (If a part must open with a dialogue line, give the time in the first narration line right after it.)
EVERY CLUE GETS AN ANSWER: before writing, make your own list of every mystery, clue and doubt the story will raise (a stranger, new money, a secret expense, an old matter, a hidden phone call...). By the end each one is answered clearly on screen. No clue is left hanging; never raise a clue you will not answer.
SOLID, BELIEVABLE REASONS: if a character disappears or hides something, the reason is real and easy to understand - illness, debt, being forced, or a big sacrifice for the family. Taking one's OWN thing is never called "चोरी". If someone stays out of touch for a long time (e.g. six months), give a reason a listener can believe (why no call, no letter, no message) and show it.
CHARACTER NATURE STAYS THE SAME: each character keeps the nature given in the character list from the first line to the last (an angry one stays angry, a calm one stays calm and wise, a scared one stays scared and emotional). Nature changes only when the story shows the reason for the change.
SHORT, SPOKEN DIALOGUE: every dialogue line has at most 10-15 words - split a longer thought into two turns. No bookish or heavy words (not "क्षमा प्रार्थी", "पर्दादारी", "तत्पश्चात", "किंतु", "अत्यंत"); use the words people really say ("माफ़ करना", "छुपाना", "उसके बाद", "पर", "बहुत"). Each character sounds different: the angry one speaks short and sharp, the calm one speaks softly, the scared one stammers and breaks off ("व... वो... भैया, मैं...").
SIMPLE NARRATION: narration is short and easy, with very few literary comparisons. It must be understood the first time it is heard, and it must show the scene (place, time, who does what).
ENDING AND LESSON: the ending must not feel forced or filmy; it grows from what the characters did. Inside the story nobody states the lesson - it is shown through a scene or a character's act. The lesson must never go against the story: a character who broke trust does not preach about trust. The final "Moral:" lines (rule 12) must match what really happened.
SPELLING: after writing, check every word for spelling mistakes and fix them (e.g. "रुआँसा", never "रुसासा").
FINAL CHECK BEFORE GIVING THE TEXT (silently, do not print it): is the time right everywhere (no "कल" after a month)? are all clues answered (in the last part: every clue of the whole story)? does every character keep his nature? is every dialogue short (10-15 words)? is the spelling right? If anything is wrong, fix it first, then give the story.
""".trim()

    /** किताबी शब्द -> बोलचाल वाला */
    val BOOKISH = linkedMapOf(
        "क्षमा प्रार्थी" to "माफ़ी चाहता हूँ", "क्षमाप्रार्थी" to "माफ़ी चाहता हूँ", "पर्दादारी" to "छुपाना", "तत्पश्चात" to "उसके बाद",
        "किंतु" to "पर", "किन्तु" to "पर", "परंतु" to "लेकिन", "परन्तु" to "लेकिन", "अत्यंत" to "बहुत", "अत्यन्त" to "बहुत",
        "निःसंदेह" to "बेशक", "सर्वप्रथम" to "सबसे पहले", "यद्यपि" to "हालाँकि", "तथापि" to "फिर भी", "उपरांत" to "के बाद",
        "क्रोधित" to "गुस्से में", "व्यथित" to "दुखी", "अश्रु" to "आँसू", "नेत्र" to "आँखें", "हृदय विदारक" to "दिल तोड़ने वाला",
    )

    /** आम वर्तनी की गलती -> सही (code से ठीक, हर भाग में) */
    val TYPOS = linkedMapOf(
        "रुसासा" to "रुआँसा", "रुसासी" to "रुआँसी", "रुआसा" to "रुआँसा", "रुआसी" to "रुआँसी", "रूआँसा" to "रुआँसा", "रूआँसी" to "रुआँसी",
        "उन्होने" to "उन्होंने", "बोहोत" to "बहुत", "आशिर्वाद" to "आशीर्वाद", "प्रशाद" to "प्रसाद",
    )

    private fun word(w: String) = Regex("(?<![\\p{L}\\p{M}])" + Regex.escape(w) + "(?![\\p{L}\\p{M}])")
    private val TYPO_RX = TYPOS.map { (k, v) -> word(k) to v }
    private val BOOK_RX = BOOKISH.map { (k, v) -> Triple(k, word(k), v) }
    private val KAL = word("कल")
    private val JUMP = Regex("""(महीने|महीना|महीनों|साल|बरस)\s*(बाद|बीत|गुज़र|गुजर|निकल|हो गए|हो गया|बीते)""")
    private val LABEL = Regex("""^\s*[^\s:：(]{1,25}(\s+[^\s:：(]{1,25})?\s*(\([^)]{0,40}\))?\s*[:：]\s*(.+)$""")

    /** वर्तनी की आम गलतियाँ ठीक */
    fun spell(text: String): String = TYPO_RX.fold(text) { t, (rx, v) -> rx.replace(t, v) }

    /** संवाद-लाइन का बोला हुआ हिस्सा (नरेशन / आवाज़-संकेत / Moral = null) */
    fun spoken(line: String): String? {
        val t = line.trim()
        if (t.isEmpty() || StoryCraft.isNarration(t) || StoryCraft.isCue(t) || StoryMoral.isHead(t.substringBefore(':'))) return null
        return LABEL.find(t)?.groupValues?.get(3)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun words(s: String) = s.split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }

    /** [MAX_WORDS] से लंबे संवाद */
    fun longLines(text: String, max: Int = MAX_WORDS): List<String> = text.lines().mapNotNull { spoken(it) }.filter { words(it) > max }

    /** किताबी शब्द (शब्द -> सुझाव) */
    fun bookish(text: String): List<Pair<String, String>> = BOOK_RX.filter { it.second.containsMatchIn(text) }.map { it.first to it.third }

    /** महीना/साल बीतने के बाद (उसी भाग में) कोई संवाद "कल" कहे */
    fun timeSlips(text: String): List<String> {
        val out = mutableListOf<String>()
        var jumped = false
        for (l in text.lines()) {
            if (StoryCraft.isNarration(l) && JUMP.containsMatchIn(l)) { jumped = true; continue }
            val s = spoken(l) ?: continue
            if (jumped && KAL.containsMatchIn(s)) out.add(s.take(70))
        }
        return out
    }

    /** इस भाग की कमियाँ (StoryCheck.part में जुड़ती हैं) */
    fun issues(text: String): List<StoryCheck.Issue> {
        val out = mutableListOf<StoryCheck.Issue>()
        val long = longLines(text)
        if (long.isNotEmpty()) out.add(StoryCheck.Issue(long.size >= LONG_SEVERE, "${long.size} dialogue lines are longer than $MAX_WORDS words (e.g. \"${long.first().take(70)}\") - keep every dialogue at 10-15 words, split long thoughts into two turns"))
        val b = bookish(text)
        if (b.isNotEmpty()) out.add(StoryCheck.Issue(b.size >= 3, "bookish words: " + b.joinToString { (w, s) -> "\"$w\" → \"$s\"" } + " - use everyday spoken words"))
        val k = timeSlips(text)
        if (k.isNotEmpty()) out.add(StoryCheck.Issue(false, "after a month/year has passed someone still says \"कल\" (\"${k.first()}\") - use \"उस दिन\" / \"पिछले महीने\""))
        return out
    }

    /** आख़िरी भाग की माँग में: हर सुराग का जवाब */
    fun lastNote(bible: StoryBible?): String {
        val c = bible?.clues.orEmpty()
        return if (c.isEmpty()) " In this LAST part make sure every clue and doubt raised in the story gets a clear answer."
        else " In this LAST part every clue must be answered clearly: " + c.joinToString("; ") + "."
    }
}
