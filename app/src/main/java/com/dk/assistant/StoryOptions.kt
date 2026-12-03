package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil

/**
 * 3 दिसंबर 2026 (मालिक: "स्टोरी राइटर फ़ॉर्म में भाषा, लंबाई, प्रकार, टोन, अंत, संवाद/नरेशन अनुपात, जगह, ट्विस्ट,
 * हुक, भाव-संकेत - हर समूह के आख़िर में कस्टम; हर चुनाव कहानी सच में बदले, सिर्फ़ दिखावा नहीं").
 *
 * एक ही settings object: फ़ॉर्म की हर चीज़ यहीं इकट्ठी → (1) AI की हर माँग में सख़्त नियम ([rules], [reminder], [adapt]),
 * (2) code-जाँच ([adjust]: अनुपात लक्ष्य, भाषा, मराठी शब्द, भाव-संकेत, लंबी लाइन), (3) code-सुधार ([polish]: "..." हटाना, संकेत बंद).
 * कस्टम लिखा = वैसा ही (हूबहू) AI को. पहले से चुना कुछ नहीं = पुराना व्यवहार (हिन्दी, 80/20, AI खुद तय करे).
 */
data class StoryOptions(
    val language: String = LANG_HI,
    val languageCustom: String = "",
    /** "" = मिनट वाली पिल ([minutes]); [StoryOpt.Len.id]; [StoryOpt.EPIC]; [StoryOpt.CUSTOM] */
    val length: String = "",
    val lengthCustom: String = "",
    val minutes: Int = 10,
    /** "" = अपने-आप; प्रकार का नाम; [StoryOpt.CUSTOM] */
    val genre: String = "",
    val genreCustom: String = "",
    val tone: String = "",
    val toneCustom: String = "",
    val ending: String = "",
    val endingCustom: String = "",
    val ratio: String = "80",
    val ratioCustom: String = "",
    val setting: String = "",
    val settingCustom: String = "",
    val twist: String = "",
    val twistCustom: String = "",
    val hook: Boolean = true,
    val emotionCue: Boolean = true,
    /** null = AI खुद; 1-15 */
    val chars: Int? = null,
    val styles: List<StoryStyle> = emptyList(),
    /** मालिक: "Audience stays as it is" - 13+ ही */
    val audience: String = StoryOpt.AUDIENCE,
    /** 3 दिसंबर 2026 दोपहर (मालिक: "cue ONLY where the voice artist needs it, NOT before every line"): false = ज़रूरत पर (default), true = हर डायलॉग में */
    val cueEvery: Boolean = false,
    /** 3 दिसंबर 2026, 1 बजे (मालिक: "सीख अलग से लिखकर न बताई जाए - दृश्य या संवाद से अपने आप निकले"): false = कोई "Moral:" लाइन नहीं (default), true = आख़िर में "Moral:" */
    val moralLine: Boolean = false,
) {
    val english get() = language == LANG_EN
    /** हिन्दी/मिक्स/भोजपुरी = अंग्रेज़ी शब्द और मराठी शब्द की code-जाँच; English/कस्टम भाषा = नहीं */
    /** हिंदी + पूर्वी टोन / हिंदी-भोजपुरी मिक्स = एक जैसा हल्का पूर्वी लहजा (code-जाँच) */
    val eastern get() = language == LANG_EAST || language == LANG_MIX
    val hindiFamily get() = language == LANG_HI || language == LANG_EAST || language == LANG_MIX || language == LANG_BHO

    /** संवाद का लक्ष्य % (कस्टम में पहली संख्या, जैसे "65/35" → 65; समझ न आए = null, code-जाँच नहीं) */
    fun dialogueTarget(): Int? =
        if (ratio == StoryOpt.CUSTOM) StoryOpt.firstNumber(ratioCustom)?.takeIf { it in 0..100 } else ratio.toIntOrNull()?.coerceIn(0, 100)

    /** शब्दों का लक्ष्य: नई पिल (बहुत छोटी 150 … लंबी 1500) / कस्टम "500 शब्द"; मिनट वाली पिल = null (StoryPlan के हिसाब से) */
    fun targetWords(): Int? = when (length) {
        StoryOpt.CUSTOM -> StoryOpt.parseLength(lengthCustom)?.second
        StoryOpt.EPIC -> StoryOpt.EPIC_LEN.words
        else -> StoryOpt.LENS.firstOrNull { it.id == length }?.words
    }

    /** बटन पर दिखने वाले लगभग शब्द */
    fun approxWords(): Int = targetWords() ?: StoryPlan.words(minutes)

    fun genreText(): String = if (genre == StoryOpt.CUSTOM) genreCustom.trim() else genre

    private fun custom(t: String) = "the user's own words - follow EXACTLY as written: \"${t.trim()}\""

    fun languageText(): String = if (language == StoryOpt.CUSTOM) custom(languageCustom) else StoryOpt.LANGS.firstOrNull { it.id == language }?.prompt ?: StoryOpt.LANGS.first().prompt
    fun toneText(): String = pickText(tone, toneCustom, StoryOpt.TONES)
    fun endingText(): String = pickText(ending, endingCustom, StoryOpt.ENDINGS)
    fun settingText(): String = pickText(setting, settingCustom, StoryOpt.SETTINGS)
    fun twistText(): String = pickText(twist, twistCustom, StoryOpt.TWISTS)
    fun ratioText(): String {
        if (ratio == StoryOpt.CUSTOM) return custom(ratioCustom)
        val d = dialogueTarget() ?: 80
        return if (d >= 100) "Dialogue 100% / Narration 0% - DIALOGUE ONLY: no narration lines at all (no \"नरेशन:\"/\"Narration:\" lines); only dialogue lines and short sound cues in brackets"
        else "Dialogue $d% / Narration ${100 - d}%"
    }

    private fun pickText(id: String, typed: String, list: List<StoryOpt.Choice>): String = when (id) {
        "" -> ""
        StoryOpt.CUSTOM -> if (typed.isBlank()) "" else custom(typed)
        else -> list.firstOrNull { it.id == id }?.let { "${it.prompt} (${it.label})" } ?: ""
    }

    /** कहानी कितने मिनट की (शब्द चुने = 150 शब्द/मिनट से, EPIC = 25) */
    fun storyMinutes(): Int = if (length == StoryOpt.EPIC) 25 else targetWords()?.let { (it + StoryPlan.SPEAK_WPM / 2) / StoryPlan.SPEAK_WPM }?.coerceAtLeast(1) ?: minutes

    fun lengthText(): String = when (length) {
        StoryOpt.CUSTOM -> custom(lengthCustom) + (targetWords()?.let { " (about $it words in total)" } ?: " (about $minutes minutes, about ${StoryPlan.words(minutes)} words)")
        StoryOpt.EPIC -> "EPIC - about 20-30 minutes of story, written in many short parts that all continue one single story"
        else -> targetWords()?.let { "about $it words in total (about $minutes min)" } ?: "about $minutes minutes (about ${StoryPlan.words(minutes)} words)"
    }

    private fun yes(b: Boolean) = if (b) "ON" else "OFF"

    /** आख़िरी भाग की माँग: Moral लाइन ON = पुराना "Moral:" ब्लॉक, OFF = सीख किसी दृश्य/संवाद से, कोई "Moral:" नहीं */
    fun endNote(k: Int, total: Int): String = when {
        k < total -> "Do not write any moral in this part."
        moralLine -> "This is the LAST part: keep the ending and finish with a line \"Moral:\" and the moral under it."
        else -> NO_MORAL_END
    }

    /** पहले भाग + योजना की माँग में: सख़्त नियम (पहले के हर नियम से ऊपर) */
    fun rules(): String = buildString {
        append("\n\nUSER STORY SETTINGS - STRICT RULES (chosen by the user in the form; where they differ from ANY earlier rule, system rule, style or plan, THESE WIN):")
        append("\nWrite in ${languageText()}.")
        val g = genreText()
        append(" Genre: ").append(if (genre == StoryOpt.CUSTOM && g.isNotBlank()) custom(g) else g.ifBlank { "your choice (from the topic)" }).append(".")
        append(" Tone: ").append(toneText().ifBlank { "your choice (fitting the topic)" }).append(".")
        append(" Audience: ").append(StoryOpt.audienceRule(audience)).append(".")
        append(" Length: ").append(lengthText()).append(".")
        append(" Characters: ").append(chars?.let { "exactly $it named characters + narrator" } ?: "your choice + narrator").append(".")
        append(" Ending: ").append(endingText().ifBlank { "your choice" }).append(".")
        append(" Setting: ").append(settingText().ifBlank { "your choice" }).append(".")
        append(" ").append(ratioText()).append(" - follow this ratio closely in EVERY part.")
        append(" Twist level: ").append(twistText().ifBlank { "your choice" }).append(".")
        if (styles.isNotEmpty()) append(" Script type / style: ").append(styles.joinToString(" + ") { it.hi }).append(".")
        append("\n- LANGUAGE: ").append(StoryOpt.languageRule(language, languageCustom))
        if (endingText().isNotBlank()) append("\n- ENDING SETUP: the story must be built toward this ending from the very first part - plant the setup, clues and emotions early, so the ending feels earned. No sudden, unexplained ending.")
        if (twist == StoryOpt.TWIST_NONE) append("\n- NO TWIST: a straight, honest story - no surprise reveal, no last-minute turn.")
        // 3 दिसंबर 2026, 4:23 (मालिक): ट्विस्ट AUTOMATIC = अवधि के हिसाब से सवाल/ट्विस्ट की गिनती
        if (twist.isBlank()) append(StoryDkWriter.amountRule(storyMinutes()))
        append("\n- MORAL LINE: ").append(if (moralLine) "ON - after the story ends, write the line \"Moral:\" and the lesson under it (only once, at the very end)."
            else "OFF - NO \"Moral:\" heading and no lesson written separately anywhere; the lesson must come out of a scene or a dialogue by itself (this overrides every earlier rule that asks for a Moral: block).")
        append("\n- HOOK AT START: ").append(if (hook) "ON - the very first dialogue line must grab attention (a question, a shock, a strong emotion)." else "OFF - begin calmly and naturally, no special hook line.")
        append("\n- EMOTION CUE: ").append(when {
            emotionCue && cueEvery -> "ON (every line) - every dialogue line is \"Name (emotion): line\", e.g. ${if (english) "Ravi (angry): Where were you?" else "राघव (गुस्से में): तुम कहाँ थे?"}"
            emotionCue -> "ONLY WHERE NEEDED - put a short cue in brackets right after the name ONLY on lines where the voice artist needs it (roughly 1 line in 3-4), e.g. ${if (english) "Ravi (angry): Where were you?" else "राघव (गुस्से में): तुम कहाँ थे?"}; " +
                "all other lines are plain \"Name: line\"; vary the cues, never the same cue again and again; NOT before every line"
            else -> "OFF - dialogue lines are only \"Name: line\" - NO brackets after the name."
        })
        append("\n- WRITING: short natural dialogue lines (split a long thought into two lines); every line grammatically complete, never ending with \"...\"; ")
        append("narration thin and spread out (only at scene changes); no story jumps - show every beat; keep it unpredictable; EVERY part (including part 1, right after the title")
        append(if (english) " and the Characters list" else " and the पात्र-परिचय")
        append(") starts with a dialogue line.")
        if (english) append("\n- FORMAT IN ENGLISH: first line \"Title: <title>\", then \"Characters:\" list, narration lines start with \"Narration:\"" + (if (moralLine) ", the final heading stays exactly \"Moral:\" with the moral in English." else "."))
    }

    /** हर भाग की माँग में छोटी याद (लंबी कहानी में भी नियम न भूले) */
    fun reminder(n: Int, total: Int): String = buildString {
        append("\nUSER SETTINGS (strict): ${StoryOpt.shortLang(language, languageCustom)}; ${ratioText()}")
        endingText().takeIf { it.isNotBlank() }?.let { append("; ending: $it") }
        toneText().takeIf { it.isNotBlank() }?.let { append("; tone: $it") }
        append("; emotion cue ${if (emotionCue && !cueEvery) "only where the voice artist needs it (not every line)" else yes(emotionCue)}; start this part with a dialogue line.")
        if (n == total && !moralLine) append(" NO \"Moral:\" line - the lesson comes out of the last scene or a dialogue.")
        if (n == total && endingText().isNotBlank()) append(" ENDING OVERRIDE: this LAST part must land exactly on the chosen ending (${endingText()}), set up by the earlier parts - this replaces any \"heartfelt/resolve everything\" wording above.")
    }

    /** StoryPlan / StoryQuality की बनी-बनाई हिन्दी-बात इन settings के हिसाब से (भाषा, ट्विस्ट, हुक, अनुपात, अंत) */
    fun adapt(req: String, minutes: Int): String {
        var r = req
        if (english) r = r.replace(" Hindi words", " English words").replace("\"शीर्षक: <title>\"", "\"Title: <title>\"").replace("no English words", "100% English (no Hindi words)")
        else if (!hindiFamily) r = r.replace(" Hindi words", " words").replace("no English words", "language exactly as in USER SETTINGS")
        StoryOpt.twistCount(twist, minutes)?.let { r = r.replace("Twists: ${StoryPlan.twists(minutes)}.", "Twists: $it.") }
        if (twist == StoryOpt.CUSTOM && twistCustom.isNotBlank()) r = r.replace("Twists: ${StoryPlan.twists(minutes)}.", "Twists: ${custom(twistCustom)}.")
        if (!hook) r = r.replace("Then start the story with a strong hook.", "Then start the story calmly and naturally with a dialogue line (no special hook).")
        val d = dialogueTarget()
        if (ratio == StoryOpt.CUSTOM) r = r.replace("about 70-80% dialogue and 20-30% narration", ratioText())
        else if (d != null && d != 80) r = r.replace("about 70-80% dialogue and 20-30% narration", "about $d% dialogue and ${100 - d}% narration")
        // 3 दिसंबर 2026, 1 बजे (मालिक: "चुनी हुई लंबाई सच में लागू"): कस्टम "500 शब्द" जैसा शब्द-लक्ष्य = हर भाग की माँग भी उसी हिसाब से (मिनट गोल करने से ज़्यादा नहीं)
        targetWords()?.let { tw ->
            val total = StoryPlan.parts(minutes); val per = StoryPlan.perPart(minutes, total)
            val tp = ceil(tw.toDouble() / total).toInt()
            if (tp != per) r = r.replace(Regex("Write about $per (\\S+) words"), "Write about $tp \$1 words")
                .replace("(लगभग ${StoryPlan.words(minutes)} शब्द)", "(लगभग $tw शब्द)").replace("हर भाग लगभग $per शब्द", "हर भाग लगभग $tp शब्द")
        }
        if (!moralLine) r = r.replace(MORAL_ASK, NO_MORAL_ASK).replace(MORAL_KEEP, NO_MORAL_END)
        if (endingText().isNotBlank()) r = r.replace("bring the climax and a satisfying, heartfelt ending.", "bring the climax and the ending the user chose (${endingText()}), set up by the earlier parts.")
        return r
    }

    /** पिछले भाग का अनुपात लक्ष्य से दूर = अगले भाग में सुधार (80 = पुराना [StoryCraft.ratioNote]) */
    fun ratioNote(prev: String): String {
        val t = dialogueTarget() ?: return ""
        if (t == 80 && ratio != StoryOpt.CUSTOM) return StoryCraft.ratioNote(prev)
        if (prev.isBlank()) return ""
        val d = StoryCraft.dialogueShare(prev)
        return when {
            d < t - 8 -> " The previous part had only about $d% dialogue - this part MUST be about $t% dialogue and ${100 - t}% narration."
            t < 100 && d > t + 8 -> " The previous part had about $d% dialogue - too little narration; this part MUST be about $t% dialogue and ${100 - t}% narration."
            else -> ""
        }
    }

    /**
     * code-जाँच को इन settings के हिसाब से: अनुपात का लक्ष्य (80 = वही पुरानी 55/93 सीमा), English = अंग्रेज़ी-शब्द वाली जाँच नहीं पर
     * देवनागरी की जाँच, हिन्दी-परिवार = मराठी शब्द नहीं, भाव-संकेत ON = हर डायलॉग में, लंबी लाइन, भाग की शुरुआत डायलॉग से.
     */
    fun adjust(base: List<StoryCheck.Issue>, text: String, n: Int): List<StoryCheck.Issue> {
        val out = base.toMutableList()
        val words = StoryPlan.wordCount(text)
        val t = dialogueTarget()
        if (t != 80 || ratio == StoryOpt.CUSTOM) {
            out.removeAll { it.text.contains("% dialogue") }
            if (t != null && words > 120) {
                val d = StoryCraft.dialogueShare(text)
                if (d < t - 25) out.add(StoryCheck.Issue(true, "only about $d% dialogue - the user chose ${ratioText()}; bring it to about $t% dialogue"))
                else if (t < 100 && d > t + 13) out.add(StoryCheck.Issue(true, "about $d% dialogue - the user chose ${ratioText()}; add narration to about ${100 - t}%"))
                else if (kotlin.math.abs(d - t) > 10) out.add(StoryCheck.Issue(false, "about $d% dialogue, target is $t%"))
            }
        }
        if (!hindiFamily) out.removeAll { it.text.contains("English words") }
        if (english) {
            val dev = text.count { it in '\u0900'..'\u097F' }
            val letters = text.count { it.isLetter() || it in '\u0900'..'\u097F' }
            if (letters > 0 && dev * 100 / letters > 3) out.add(StoryCheck.Issue(true, "Hindi/Devanagari text used - the user chose English: write 100% simple English"))
        }
        if (hindiFamily) {
            val mr = StoryOpt.marathi(text)
            if (mr.isNotEmpty()) out.add(StoryCheck.Issue(mr.size >= 2, "Marathi words used: ${mr.joinToString()} - NO Marathi at all, use Hindi words"))
        }
        if (!moralLine) out.removeAll { it.text == "no Moral: at the end" }
        if (hindiFamily) {
            val f = StorySpell.foreign(text)
            if (f.isNotEmpty()) out.add(StoryCheck.Issue(true, "letters of another script (Urdu/Arabic or other) used: ${f.joinToString(" ")} - only Devanagari letters"))
            val br = StorySpell.broken(text)
            if (br.isNotEmpty()) out.add(StoryCheck.Issue(false, "broken words: " + br.take(3).joinToString { "\"$it\"" } + " - write the full, correct word"))
            val mx = StorySpell.mixed(text)
            if (mx.isNotEmpty()) out.add(StoryCheck.Issue(false, "same word spelled two ways: " + mx.take(3).joinToString() + " - use one spelling everywhere"))
        }
        if (eastern) {
            val nar = StoryDialect.narrationEast(text)
            if (nar.isNotEmpty()) out.add(StoryCheck.Issue(false, "eastern words in narration (\"${nar.first().take(50)}\") - narration only in simple Hindi, eastern touch only inside dialogue"))
            // 3 दिसंबर 2026, 2:37 (मालिक: "मिक्स में सिर्फ़ टोन, वैसी भाषा नहीं") - एक भी भोजपुरी क्रिया/सर्वनाम = गलती
            val hv = StoryDialect.bhojLines(text)
            if (hv.isNotEmpty()) out.add(StoryCheck.Issue(hv.size >= 2, "${hv.size} dialogue line(s) in heavy Bhojpuri (e.g. \"${hv.first().take(60)}\") - only the eastern TONE, not the Bhojpuri language: write Hindi words and Hindi grammar, keep only the eastern feel (काका, दादा, अरे भैया, a soft \"न\" / \"जी\" rhythm)"))
            val sh = StoryDialect.share(text)
            if (language == LANG_MIX && sh != null && sh < StoryDialect.MIX_MIN) out.add(StoryCheck.Issue(false, "almost no eastern touch ($sh% of dialogue lines) - keep a light eastern TONE, mainly through काका, दादा, अरे भैया"))
            if (sh != null && sh > StoryDialect.MIX_MAX) out.add(StoryCheck.Issue(false, "eastern words in $sh% of dialogue lines - too heavy; only a light eastern tone, Hindi words and grammar"))
        }
        if (language == LANG_BHO) {
            val heavy = text.lines().filter { StoryCraft.isNarration(it) && StoryOpt.bhojpuri(it) > 0 }
            if (heavy.isNotEmpty()) out.add(StoryCheck.Issue(false, "Bhojpuri in narration - keep narration in simple Hindi, Bhojpuri only inside dialogue"))
        }
        val dl = text.lines().map { it.trim() }.filter { l -> l.isNotEmpty() && !StoryCraft.isNarration(l) && !StoryCraft.isCue(l) && StoryCraft.names(l).isNotEmpty() && !StoryMoral.isHead(l.substringBefore(':')) }
        val cues = dl.count { StoryOpt.hasCue(it) }
        if (emotionCue && cueEvery && dl.size >= 4 && cues * 2 < dl.size) out.add(StoryCheck.Issue(false, "emotion cue missing - write every dialogue line as \"Name (emotion): line\""))
        if (emotionCue && !cueEvery && dl.size >= 6 && cues * 10 > dl.size * 8) out.add(StoryCheck.Issue(false, "emotion cue on almost every dialogue line - keep cues only where the voice artist needs them (about 1 line in 3-4) and vary them"))
        val banned = StoryVeteran.banned(text)
        if (banned.isNotEmpty()) out.add(StoryCheck.Issue(false, "banned cliché used: " + banned.joinToString { "\"$it\"" } + " - say it in a fresh, personal way or drop it"))
        if (StoryVeteran.narrationBlocks(text) > 0 && (dialogueTarget() ?: 80) >= 60) out.add(StoryCheck.Issue(false, "a block of narration (3+ narration lines together or one very long narration line) - break it up with dialogue"))
        val long = dl.filter { StoryPlan.wordCount(it.substringAfter(':')) > StoryOpt.LONG_LINE }
        if (long.isNotEmpty()) out.add(StoryCheck.Issue(false, "${long.size} very long dialogue line(s) - split long thoughts into two short lines"))
        val first = text.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() && !StoryCraft.isCue(it) }
        if (first != null && (StoryCraft.isNarration(first) || StoryCraft.names(first).isEmpty()) && n > 1) out.add(StoryCheck.Issue(false, "this part did not start with a dialogue line"))
        // 3 दिसंबर 2026, 2:37 (मालिक के नियम 7-11): दमदार हुक, उपदेश नहीं, दोहराव नहीं - हर भाषा में
        out.addAll(StoryRetention.issues(text, n, hook))
        // 3 दिसंबर 2026, 4:23 (मालिक का DK Story Writer spec): कैमरा/एडिटिंग निर्देश नहीं
        out.addAll(StoryDkWriter.issues(text))
        return out
    }

    /** code से पक्का: लाइन के आख़िर का "..." → पूरा वाक्य; भाव-संकेत OFF = "नाम (भाव):" → "नाम:" */
    fun polish(text: String): String = StoryReview.grammar(StoryFix.spell(if (hindiFamily) StorySpell.strip(text) else text)).lines().joinToString("\n") { l ->
        var x = l.trimEnd()
        if (x.endsWith("...") || x.endsWith("…")) x = x.trimEnd('.', '…', ' ').let { if (it.isEmpty()) it else it + if (english) "." else "।" }
        if (!emotionCue && !StoryCraft.isNarration(x)) x = StoryOpt.CUE_AFTER_NAME.replace(x) { m -> m.groupValues[1] + m.groupValues[2] }
        x
    }

    /** पिछली कहानियों वाली "जगह/अंत का रंग" की जगह मालिक का चुना (चुना हो तो) */
    fun pick(p: StoryCraft.Pick): StoryCraft.Pick = p.copy(
        setting = settingText().ifBlank { p.setting },
        ending = endingText().ifBlank { p.ending },
        // 3 दिसंबर 2026, 1 बजे: हुक OFF = कोई "शुरुआत" वाला चुनाव नहीं; ट्विस्ट "कोई नहीं" = मोड़ की किस्म नहीं (फ़ॉर्म सच में लागू)
        hook = if (hook) p.hook else "",
        twist = if (twist == StoryOpt.TWIST_NONE) "" else p.twist,
    )

    fun toJson(): String = JSONObject().apply {
        put("language", language); put("languageCustom", languageCustom); put("length", length); put("lengthCustom", lengthCustom); put("minutes", minutes)
        put("genre", genre); put("genreCustom", genreCustom); put("tone", tone); put("toneCustom", toneCustom); put("ending", ending); put("endingCustom", endingCustom)
        put("ratio", ratio); put("ratioCustom", ratioCustom); put("setting", setting); put("settingCustom", settingCustom); put("twist", twist); put("twistCustom", twistCustom)
        put("hook", hook); put("emotionCue", emotionCue); put("cueEvery", cueEvery); put("moralLine", moralLine); chars?.let { put("chars", it) }; put("styles", JSONArray(styles.map { it.name }))
    }.toString()

    companion object {
        const val LANG_HI = "hi"
        /** 3 दिसंबर 2026 दोपहर (मालिक): हिन्दी + पूर्वी टोन (यूपी-बिहार-झारखंड के गाँव/घर) - सिर्फ़ लहजा और वहाँ के शब्द */
        const val LANG_EAST = "east"
        const val LANG_EN = "en"
        const val LANG_MIX = "mix"
        const val LANG_BHO = "bho"

        /** [StoryPlan.request] / [StoryQuality.rewrite] की Moral वाली बात (Moral लाइन OFF = बदलो) */
        const val MORAL_ASK = "Then, as the very last thing, write a line with exactly \"Moral:\" and under it 2-4 strong lines of the story's own deep lesson (not generic). Nothing after the moral."
        const val NO_MORAL_ASK = "Do NOT write a \"Moral:\" line or any separate lesson - the lesson must come out of the last scene or a dialogue by itself. Nothing after the final scene."
        const val MORAL_KEEP = "This is the LAST part: keep the ending and finish with a line \"Moral:\" and the moral under it."
        const val NO_MORAL_END = "This is the LAST part: keep the ending; end on a scene, an image or a dialogue - NO \"Moral:\" heading and no lesson written separately."

        /** सेव की हुई (टूटी/पुरानी हो तो default) */
        fun fromJson(s: String?): StoryOptions {
            if (s.isNullOrBlank()) return StoryOptions()
            return try {
                val o = JSONObject(s)
                val st = o.optJSONArray("styles")
                val styles = (0 until (st?.length() ?: 0)).mapNotNull { i -> StoryStyle.values().firstOrNull { it.name == st?.optString(i) } }
                StoryOptions(
                    o.optString("language", LANG_HI), o.optString("languageCustom"), o.optString("length"), o.optString("lengthCustom"), o.optInt("minutes", 10).coerceIn(1, 60),
                    o.optString("genre"), o.optString("genreCustom"), o.optString("tone"), o.optString("toneCustom"), o.optString("ending"), o.optString("endingCustom"),
                    o.optString("ratio", "80"), o.optString("ratioCustom"), o.optString("setting"), o.optString("settingCustom"), o.optString("twist"), o.optString("twistCustom"),
                    o.optBoolean("hook", true), o.optBoolean("emotionCue", true), if (o.has("chars")) o.optInt("chars").takeIf { it in 1..15 } else null, styles,
                    StoryOpt.AUDIENCE, o.optBoolean("cueEvery", false), o.optBoolean("moralLine", false),
                )
            } catch (e: Exception) { StoryOptions() }
        }
    }
}

/** फ़ॉर्म की सूचियाँ (हिन्दी नाम स्क्रीन पर, अंग्रेज़ी निर्देश AI को) */
object StoryOpt {
    const val CUSTOM = "custom"
    const val AUDIENCE = "13+"
    const val TWIST_NONE = "none"
    const val LONG_LINE = 28
    const val PREF_KEY = "form_options"
    /** StorySession वाली ही prefs फ़ाइल */
    const val PREFS = "dk_story"

    data class Choice(val id: String, val label: String, val prompt: String)
    data class Len(val id: String, val label: String, val minutes: Int, val words: Int, val sub: String)

    val LANGS = listOf(
        Choice(StoryOptions.LANG_HI, "हिन्दी", "pure, simple Hindi (Devanagari) as people really speak it in villages, towns and cities - not bookish"),
        Choice(StoryOptions.LANG_EAST, "हिन्दी + पूर्वी टोन (यूपी-बिहार-झारखंड)", "simple spoken Hindi with only the tone of eastern UP, Bihar and Jharkhand villages (Devanagari) - not the Bhojpuri language"),
        Choice(StoryOptions.LANG_EN, "English", "simple, natural English - 100% English"),
        Choice(StoryOptions.LANG_MIX, "हिन्दी + पूर्वी (हिन्दी-भोजपुरी मिक्स)", "simple spoken Hindi with only a light eastern (Bhojpuri) TONE - Hindi words and grammar, eastern feel only through address words and rhythm"),
        Choice(StoryOptions.LANG_BHO, "भोजपुरी", "Bhojpuri (heavier, but only widely understood words)"),
    )

    fun languageRule(id: String, custom: String): String = when (id) {
        StoryOptions.LANG_EN -> "100% English everywhere - title, character list, narration, dialogue, emotion cues and the moral. Not a single Hindi word or Devanagari letter. This overrides every earlier \"pure Hindi / no English\" rule. Indian names are fine, written in English letters."
        StoryOptions.LANG_MIX -> "ONLY THE EASTERN TONE, NOT THE BHOJPURI LANGUAGE (owner, 3 December 2026): every sentence is written in simple everyday spoken Hindi - Hindi words and Hindi grammar - the SAME from the first part to the last. NARRATION ONLY in simple Hindi. " +
            "Inside dialogue the eastern feel comes from the TONE: address words (काका, दादा, अरे भैया, बबुआ, माई, बाबूजी), the warm village rhythm (\"चलो न\", \"अरे, जाने दो\", \"सुनो जी\"), and now and then one very common word like काहे or तनिक. " +
            "NO Bhojpuri verbs, pronouns or sentences (no बा, बाटे, गइल, भइल, आइल, कइल, हमनी, रउआ, रउरा, बानी, नइखे, हमार, तोहार). " + StoryOpt.SAME_VOICE + " NO Marathi words at all (no आहे, नाही, काय, मला, आणि)."
        StoryOptions.LANG_BHO -> "Dialogue mostly in Bhojpuri, but only widely understood, easy Bhojpuri words (काका, दादा, अरे भैया, का हो, रउआ, ना त, बा, हमनी) - nothing rare or regional-only. Narration in simple Hindi with a light Bhojpuri touch. NO Marathi words at all, no English words."
        StoryOptions.LANG_EAST -> "simple everyday spoken Hindi with ONLY the tone (लहजा) of eastern UP, Bihar and Jharkhand villages - Hindi words and Hindi grammar everywhere; the eastern feel only through tone inside dialogue: " +
            "address words (काका, दादा, अरे भैया, बबुआ, बिटिया, माई, बाबूजी, भउजी), the warm village rhythm (\"चलो न\", \"जाने दो\", \"का हुआ\") and now and then a very common household word (काहे, तनिक, दुआर, ओसारा). " +
            "NOT full Bhojpuri, Maithili or Magahi language - no बा, गइल, भइल, हमनी, रउरा, बाड़ऽ, बानी, नइखे - every listener across India must understand easily. Narration in simple spoken Hindi only. Not bookish. " +
            "Keep this light tone the same in every part. " + SAME_VOICE + " No Marathi words, no English words."
        CUSTOM -> "the user's own language instruction - follow EXACTLY: \"${custom.trim()}\"."
        else -> "pure, simple everyday Hindi in Devanagari, the way people really talk at home and in the market in villages, towns and cities - NOT bookish or literary " +
            "(e.g. \"घर चलो\", not \"गृह की ओर प्रस्थान करो\"); no Bhojpuri sentences, no Marathi words, no English words."
    }

    /** मालिक: "कोई पात्र कहीं पूरी हिंदी और कहीं भारी भोजपुरी न बोले; हर पात्र का लहजा दूसरों से थोड़ा अलग" */
    const val SAME_VOICE = "EVERY CHARACTER KEEPS ONE WAY OF SPEAKING through the whole story - nobody speaks pure Hindi in one scene and heavy Bhojpuri in another - and each character sounds a little different from the others (e.g. the elder uses a few more eastern words, the young one fewer)."

    fun shortLang(id: String, custom: String): String = when (id) {
        StoryOptions.LANG_EN -> "100% English"
        StoryOptions.LANG_MIX -> "simple spoken Hindi with only a light eastern TONE (not the Bhojpuri language) - narration simple Hindi only, eastern feel only in dialogue via काका/दादा/अरे भैया and rhythm, no Bhojpuri verbs/pronouns, same in every part, each character's way of speaking consistent, no Marathi"
        StoryOptions.LANG_BHO -> "Bhojpuri dialogue with only common words, narration simple Hindi, no Marathi"
        StoryOptions.LANG_EAST -> "simple spoken Hindi with only the eastern UP-Bihar-Jharkhand village tone (not the Bhojpuri language), narration simple Hindi, no Marathi/English"
        CUSTOM -> "language exactly: \"${custom.trim()}\""
        else -> "pure simple spoken Hindi (not bookish)"
    }

    /** बहुत छोटी / छोटी / मध्यम / लंबी (मिनट वाली 10-30 पिल के पहले) */
    val LENS = listOf(
        Len("vshort", "बहुत छोटी", 1, 150, "~1 मिनट · ~150 शब्द"),
        Len("short", "छोटी", 2, 300, "~2 मिनट · ~300 शब्द"),
        Len("medium", "मध्यम", 5, 750, "~5 मिनट · ~750 शब्द"),
        Len("long", "लंबी", 10, 1500, "~10 मिनट · ~1500 शब्द"),
    )
    const val EPIC = "epic"
    val EPIC_LEN = Len(EPIC, "एपिक", 25, 3750, "20-30 मिनट · कई छोटे भाग")

    /** कस्टम लंबाई: "7" / "7 मिनट" = मिनट; "500 शब्द" / "500 words" = शब्द → (मिनट, शब्द या null). गलत = null */
    fun parseLength(t: String): Pair<Int, Int?>? {
        val n = firstNumber(t) ?: return null
        val isWords = Regex("शब्द|word", RegexOption.IGNORE_CASE).containsMatchIn(t) || n > 60
        return if (isWords) {
            if (n !in 50..8400) null else ceil(n.toDouble() / StoryPlan.SPEAK_WPM).toInt().coerceIn(1, 60) to n
        } else if (n in 1..60) n to null else null
    }

    fun firstNumber(t: String): Int? {
        val d = t.map { c -> if (c in '०'..'९') '0' + (c - '०') else c }.joinToString("")
        return Regex("""\d+""").find(d)?.value?.take(6)?.toIntOrNull()
    }

    /** मौजूदा प्रकार ([StoryCraft.GENRES]) के बाद नए */
    val GENRES_EXTRA = listOf("भावनात्मक", "गाँव की ज़िंदगी", "सस्पेंस", "बदला", "दोस्ती", "अपराध", "सामाजिक मुद्दा", "कॉमेडी-ड्रामा", "प्रेरणादायक", "भूत-प्रेत / अलौकिक", "जासूसी")

    val TONES = listOf(
        Choice("emotional", "भावनात्मक", "emotional"),
        Choice("heart", "दिल छू लेने वाला", "heart-touching, warm, moves the listener"),
        Choice("dark", "डार्क", "dark, serious and heavy"),
        Choice("romantic", "रोमांटिक", "romantic, tender"),
        Choice("satire", "व्यंग्य", "sarcastic / satirical, sharp humour about society"),
        Choice("nostalgic", "पुरानी यादें", "nostalgic, remembering old days"),
        Choice("thrilling", "रोमांचक", "thrilling, edge-of-the-seat"),
        Choice("calm", "शांत / सुकून भरा", "calm and soothing"),
    )

    val ENDINGS = listOf(
        Choice("happy", "खुशहाल", "Happy ending"),
        Choice("sad", "दुखद", "Sad / tragic ending"),
        Choice("bitter", "खट्टा-मीठा", "Bittersweet ending - something won, something lost"),
        Choice("twist", "ट्विस्ट", "Twist ending - a turn set up by earlier clues"),
        Choice("shock", "चौंकाने वाला ट्विस्ट", "Shocking twist ending - a big surprise that still fits every earlier clue"),
        Choice("open", "खुला अंत", "Open ending - the listener decides what happens next"),
        Choice("cliff", "क्लिफ़हैंगर", "Cliffhanger - stop at the most tense moment"),
        Choice("moral", "सीख वाला", "Moral / lesson ending shown through the events"),
        Choice("emotional", "भावुक", "Emotional / heart-touching ending"),
        Choice("hope", "प्रेरक / उम्मीद भरा", "Inspiring / hopeful ending"),
        Choice("justice", "इंसाफ़ मिला", "Justice served - the wrongdoer faces the result"),
        Choice("revenge", "बदला पूरा", "Revenge completed"),
        Choice("reunion", "फिर से मिलन", "Reunion of separated people"),
        Choice("sacrifice", "बलिदान", "Sacrifice - someone gives up something big for others"),
        Choice("circular", "जहाँ शुरू, वहीं अंत", "Circular - ends at the same place/moment/line where it began, now with new meaning"),
        Choice("funny", "मज़ेदार अंत", "Funny ending"),
        Choice("mystery", "रहस्यमय / अनसुलझा", "Mysterious / unresolved ending"),
        Choice("reveal", "छुपा सच खुला", "Reveal ending - a hidden truth is revealed at the end"),
        Choice("cycle", "जीवन-चक्र / सोचने वाला", "Cycle-of-life / reflective ending"),
    )

    val RATIOS = listOf("60" to "60/40", "70" to "70/30", "80" to "80/20", "90" to "90/10", "100" to "100/0 (सिर्फ़ डायलॉग)")

    val SETTINGS = listOf(
        Choice("village", "गाँव", "Village"),
        Choice("city", "शहर", "City"),
        Choice("town", "छोटा कस्बा", "Small town"),
        Choice("mixed", "मिला-जुला", "Mixed (village and city)"),
    )

    val TWISTS = listOf(
        Choice(TWIST_NONE, "कोई नहीं", "None - no twist"),
        Choice("light", "हल्का", "Light - one small, gentle twist"),
        Choice("strong", "ज़बरदस्त", "Strong - big twists that change the story, each set up with clues"),
    )

    /** ट्विस्ट की गिनती (StoryPlan की "Twists: N" की जगह); अपने-आप/कस्टम = null */
    fun twistCount(id: String, minutes: Int): Int? = when (id) {
        TWIST_NONE -> 0
        "light" -> 1
        "strong" -> maxOf(2, StoryPlan.twists(minutes))
        else -> null
    }

    fun audienceRule(a: String): String = when (a) {
        "kids" -> "Kids - clean, simple, with a clear moral"
        "adults" -> "Adults - mature themes allowed but no vulgarity"
        else -> "Teen 13+ - no vulgar or adult content"
    }

    private val MARATHI = setOf("आहे", "आहेस", "आहात", "नाही", "नाहीस", "आणि", "मला", "तुला", "तुम्ही", "आम्ही", "काय", "होतं", "झालं", "इथे", "तिथे", "कुठे", "सांगा", "बघा", "करतोय", "जातोय", "माझा", "माझी", "तुझा", "तुझी")
    private val BHOJPURI = setOf("काका", "रउआ", "रउरा", "बा", "बाड़ऽ", "बाड़ू", "बानी", "हमनी", "का हो", "ना त", "अरे भैया", "जात", "कहत", "बाटे", "तनी", "लइका", "मेहरारू")
    private val SPLIT = Regex("""[\s,।॥!?.:;"“”'‘’()\[\]\-]+""")

    fun marathi(text: String): List<String> = text.split(SPLIT).filter { it in MARATHI }.distinct()
    fun bhojpuri(text: String): Int {
        val w = text.split(SPLIT).toSet()
        return BHOJPURI.count { b -> if (b.contains(' ')) text.contains(b) else b in w }
    }

    /** "नाम (भाव):" का (भाव) */
    val CUE_AFTER_NAME = Regex("""^(\s*[^\s:()"“]{1,20}(?:\s[^\s:()"“]{1,20})?)\s*\([^)]{0,40}\)\s*([:：])""")
    fun hasCue(line: String) = CUE_AFTER_NAME.containsMatchIn(line)
}
