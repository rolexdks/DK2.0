package com.dk.assistant

/**
 * 12 दिसंबर 2026 (मालिक: "बग फिक्स नहीं हो रहा तो अलग-अलग नीति बनाकर उसे ठीक ही कर दे").
 *
 * जड़: build/test fail के बाद हर राउंड में AI को लगभग वही बात जाती थी ("गलती ठीक करो"); वही जगह दोबारा fail होने पर ही
 * एक बार "दूसरी जड़ देखो / पूरी फ़ाइल दोबारा लिखो". यानी राउंड 2, 3, 4… में तरीका बदलता ही नहीं था, बस वही कोशिश दोहराई जाती -
 * और [FixLoop] की सीमा पर काम रुक जाता.
 *
 * अब हर fix-राउंड की अलग नीति (सीढ़ी) - पिछली नीति नहीं चली = अगली बिल्कुल अलग नीति. AI को साफ़ लिखकर दी जाती है
 * (टीम में डिबगर को, अकेले कोडर को उसके सुधार-संदेश में). सीमाएँ ([FixLoop]) वैसी ही. Pure (JUnit).
 */
object FixPolicy {
    data class Step(val name: String, val hi: String, val ai: String)

    val LADDER: List<Step> = listOf(
        Step("exact", "सटीक जड़",
            "STRATEGY 1 - EXACT ROOT CAUSE: read the exact error lines and the CURRENT file lines they point to; fix the real cause with the smallest correct change."),
        Step("reread", "फ़ाइल दोबारा पढ़कर दूसरी जड़",
            "STRATEGY 2 - DIFFERENT ROOT CAUSE: the previous idea was wrong. Re-read the whole failing file and every file it calls (real names, types, imports, resources, signatures). Assume the obvious cause is NOT it; find the cause the log really proves."),
        Step("pattern", "रिपो में चलता हुआ तरीका",
            "STRATEGY 3 - COPY A WORKING PATTERN: search the repo for code that already does the same thing and works (same API / same widget / same test style) and follow that exact pattern instead of inventing one."),
        Step("revert", "इस काम का बदलाव वापस, सरल तरीका",
            "STRATEGY 4 - RESET AND SIMPLIFY: put the failing file back to how it is on the base branch (keep only what the task truly needs) and implement the change again in the simplest possible way, in small steps."),
        Step("test", "test की असली माँग",
            "STRATEGY 5 - UNDERSTAND THE TEST: if a test fails, read the test itself line by line: what exact value/behaviour does it assert? Make the code satisfy that intent (never delete or weaken an old test unless the owner asked to change that feature)."),
        Step("isolate", "छोटे हिस्सों में बाँटो",
            "STRATEGY 6 - ISOLATE: split the change into the smallest independent pieces; keep the pieces that compile/pass, redo only the broken piece; add a tiny helper with a clear name if the logic is tangled."),
        Step("whole", "पूरा रास्ता दोबारा",
            "STRATEGY 7 - REDESIGN: list every assumption made so far and check each against the code; choose a different design for the failing part that avoids the problem entirely."),
    )

    /** fix-राउंड [round] (1 से) की नीति. वही जगह दोबारा fail ([repeat]) = कम से कम दूसरी नीति */
    fun forRound(round: Int, repeat: Boolean): Step {
        val i = (round - 1).coerceAtLeast(0).let { if (repeat) maxOf(it, 1) else it }
        return LADDER[i % LADDER.size]
    }

    /** AI को जाने वाली लाइनें: अभी की नीति + पहले आज़माई (वही दोबारा नहीं) */
    fun note(round: Int, repeat: Boolean): String {
        val s = forRound(round, repeat)
        val done = (1 until round).map { forRound(it, false).name }.distinct().filter { it != s.name }
        return s.ai + (if (done.isEmpty()) "" else "\nAlready tried strategies (do NOT repeat them): " + done.joinToString()) + "\n"
    }

    /** चैट में छोटी हिंदी लाइन */
    fun hi(round: Int, repeat: Boolean): String = "🧭 नीति ${LADDER.indexOf(forRound(round, repeat)) + 1}: " + forRound(round, repeat).hi
}
