package com.dk.assistant

/**
 * 3 दिसंबर 2026 दोपहर 2:37 (मालिक: नियम 7-11 - YouTube Audience Retention, प्राकृतिक संवाद और नरेशन, मौलिकता, पात्रों का विकास,
 * अंतिम स्क्रिप्ट ऑडिट; "लिखते समय भी और डबल चेक में भी"; "कोई भी भाषा हो - बोलचाल की भाषा, हुक एकदम दमदार";
 * "मिक्स वाली भाषा में सिर्फ़ टोन, वैसी भाषा नहीं").
 * लिखते वक़्त: [RULES] ([StoryCraft.system] में नियम 16 के बाद). आख़िरी जाँच: [AUDIT] ([StoryQuality.SYSTEM] + [StoryAudit] में).
 * Pure logic = JUnit: StoryRetentionTest
 */
object StoryRetention {
    val RULES = """
17. OWNER RULES 7-11 (3 December 2026, 2:37 PM) - for EVERY story in EVERY language (Hindi, Hindi + eastern, Bhojpuri, English or the user's own language); they OVERRIDE rules 1-16 wherever they differ; the USER STORY SETTINGS chosen in the form still win.
HOOK IN ANY LANGUAGE: the very first line is a really powerful hook - a shock, a strange sight, a hard question or a sharp line of dialogue that makes the viewer stop scrolling. Never a slow description, never "एक गाँव में..." / "Once upon a time" as the first line.
PLAN FIRST (3 December 2026, 3:42 PM): the full plan of the story (characters, every part's events, cause and effect, twist, climax, ending) is made BEFORE writing; while writing, follow the plan line by line and check it, so nothing breaks in logic and nothing appears suddenly that the plan or the earlier parts never set up.
7. YOUTUBE AUDIENCE RETENTION: keep the viewer curious at every important stage. No unnecessary narration, no saying the same thing twice, no stretched scenes. Every scene has a purpose in the story. Natural suspense between important events. The viewer must always want to know what happens next. Never add useless scenes only to make the story longer - if more length is needed, add a real event that moves the story.
8. NATURAL DIALOGUE AND NARRATION: dialogue simple, natural, everyday spoken language (in whichever language is chosen - the way real people talk, never bookish). Every character speaks according to his nature, age and social position (a child, an old farmer, a city officer and a greedy moneylender never sound the same). Never repeat the same kind of dialogue again and again. Characters never preach or give long sermons. Balance narration and dialogue. Show feelings through events and the characters' reactions, not only through words.
9. ORIGINALITY AND CREATIVITY: every new story has its own conflict, its own situations and its own twist. Never copy names, characters or events of old popular stories. Even a common idea gets a new angle and original events. Never use the same kind of climax in every story. A story may be inspired by something, but its telling and its events are original.
10. CHARACTER GROWTH: the main characters' behaviour changes naturally through the story. The villain's behaviour has a reason or a selfish motive behind it. Nobody becomes good or bad suddenly without a reason. At the end, show the results of the main characters' decisions.
11. FINAL SCRIPT AUDIT (silently, never print it): before giving the story, read the whole story again as an independent Script Editor and check: does the opening grab the viewer? does every scene move the story forward? does interest stay alive in the middle? is the dialogue natural to speak and to hear? is every character's behaviour believable? is there any repetition? is the climax powerful and logical? does the ending satisfy the viewer? does the lesson come out of the events? If anything is weak, fix it yourself first and only then give the final script.
""".trim()

    /** आख़िरी जाँच (लिखते वक़्त की [StoryQuality.SYSTEM] और "दोबारा जाँचो" दोनों) - मालिक के नियम 11 के 9 सवाल + 7-10 */
    val AUDIT = """
Owner's FINAL SCRIPT AUDIT (rules 7-11, 3 December 2026, 2:37 PM) - read as an independent Script Editor; any "no" is a real problem to report (start the problem with "R:"):
R1. Does the opening (the very first line) grab the viewer - a really powerful hook, whatever the language?
R2. Does every scene move the story forward (no useless scene added only for length, no stretched scene)?
R3. Does interest stay alive in the middle (natural suspense between important events, the viewer wants to know what comes next)?
R4. Is the dialogue natural to speak and hear - simple everyday spoken language, each character according to nature, age and social position, no preaching, no same kind of dialogue again and again?
R5. Is every character's behaviour believable - the villain has a reason or selfish motive, nobody turns good or bad suddenly without a reason, the main characters change naturally?
R6. Any repetition (same line, same thing said twice, same reaction)?
R7. Is the climax powerful and logical - and not the same kind of climax as a common old story (original conflict, situations and twist; no copied names or events)?
R8. Does the ending satisfy the viewer and show the results of the main characters' decisions?
R9. Does the lesson come out of the events (not a lecture)?
""".trim()

    /** उपदेश वाले संवाद (नियम 8 - पात्रों से उपदेश नहीं) */
    val PREACH = listOf("हमेशा याद रखना", "हमेशा याद रखो", "यही सच्चाई है", "यही जीवन है", "यही सीख है", "हमें चाहिए कि", "इंसान को चाहिए", "हमें कभी भी", "जीवन में हमेशा",
        "सच्चा धन", "असली दौलत", "सबसे बड़ा धन", "always remember", "the lesson is", "we should always", "in life we must")

    private fun dialogueLines(text: String) = text.lines().mapNotNull { StoryFix.spoken(it)?.trim() }.filter { it.isNotBlank() }

    /** उपदेश वाले संवाद */
    fun preachy(text: String): List<String> = dialogueLines(text).filter { l -> PREACH.any { l.contains(it, ignoreCase = true) } }

    private fun norm(l: String) = l.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), "").replace(Regex("\\s+"), " ").trim()

    /** एक ही संवाद (4+ शब्द) दो बार - नियम 7/8 (दोहराव) */
    fun repeated(text: String): List<String> = dialogueLines(text).map { norm(it) }.filter { it.split(' ').size >= 4 }
        .groupingBy { it }.eachCount().filter { it.value >= 2 }.keys.toList()

    /** पहली लाइन धीमी शुरुआत ("एक गाँव में...", "Once upon a time") - हुक नहीं */
    private val SLOW = listOf("एक गाँव में", "एक बार की बात", "बहुत समय पहले", "बहुत पुरानी बात", "किसी गाँव में", "once upon a time", "long ago", "in a small village")

    /** code वाली जाँच (लिखते वक़्त हर भाग + "दोबारा जाँचो") - [StoryOptions.adjust] से */
    fun issues(text: String, n: Int, hook: Boolean): List<StoryCheck.Issue> {
        val out = mutableListOf<StoryCheck.Issue>()
        if (hook && n == 1 && slowStart(text)) out.add(StoryCheck.Issue(true, "the first line is a slow start (like \"एक गाँव में...\" / \"Once upon a time\") - open with a really powerful hook: a shock, a strange sight, a hard question or a sharp line of dialogue"))
        val p = preachy(text)
        if (p.isNotEmpty()) out.add(StoryCheck.Issue(p.size >= 2, "${p.size} preaching dialogue line(s) (e.g. \"${p.first().take(60)}\") - characters never preach; show the lesson through events and reactions"))
        val r = repeated(text)
        if (r.isNotEmpty()) out.add(StoryCheck.Issue(false, "the same dialogue line used twice (\"${r.first().take(60)}\") - never repeat; every line must move the story"))
        return out
    }

    private val LABEL = Regex("^(narration|narrator|नरेशन|कथावाचक)\\s*[:：]")

    fun slowStart(text: String): Boolean {
        val first = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !StoryCraft.isCue(it) } ?: return false
        val t = LABEL.replace((if (StoryCraft.isNarration(first)) StoryCraft.stripNarr(first) else first).trim().lowercase(), "").trim()
        return SLOW.any { t.startsWith(it) }
    }
}
