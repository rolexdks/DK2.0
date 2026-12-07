package com.dk.assistant

import android.content.Context

/**
 * नवंबर 2026 (मालिक): "DK में एक JARVIS मोड - JARVIS जैसी आवाज़ और अंदाज़, पर काम सारे वही जो DK करता है
 * (पूरी access). 'DK, जार्विस मोड ऑन करो' = JARVIS; JARVIS चालू हो तब 'DK मोड ऑन करो' = वापस DK.
 * Settings में भी ऑन/ऑफ का स्विच."
 *
 * सिर्फ़ स्वभाव + आवाज़ बदलती है: tools, keys, फ़ोन का कंट्रोल, एजेंट - सब वही (कुछ बंद नहीं होता).
 * बदलते ही [com.dk.assistant.voice.engine.VoiceEngines.liveChanged] = चलता DK लाइव चुप होते ही नई आवाज़/स्वभाव से जुड़ता है.
 */
object JarvisMode {
    const val PREF = "jarvis_mode"
    const val VOICE_PREF = "jarvis_voice"

    const val DEFAULT_VOICE = "Charon"

    /** JARVIS की आवाज़: Gemini की सभी पुरुष आवाज़ें - डिफ़ॉल्ट "Charon" */
    val VOICES: List<Pair<String, String>> = run {
        val male = listOf(DEFAULT_VOICE) + (VoiceCatalog.GEMINI_MALE - DEFAULT_VOICE)
        male.map { v ->
            val info = VoiceCatalog.GEMINI_INFO[v] ?: ""
            val desc = if (v == DEFAULT_VOICE) "$v — $info (JARVIS जैसी, डिफ़ॉल्ट)" else "$v — $info"
            v to desc
        }
    }

    /** Prefs.voiceStyle की जगह (पुराना Gemini TTS रास्ता) */
    const val STYLE_ID = "jarvis"

    /** आवाज़ का अंदाज़ (Gemini TTS / Live की सीधी आवाज़) */
    const val VOICE_STYLE = "the voice of JARVIS, the calm, refined, highly intelligent AI butler from the films: a deep, smooth, composed male voice " +
        "in a mid-low register, with a crisp, polished British (Received Pronunciation) accent on every English word and clear, precise Hindi; " +
        "clipped, exact consonants; a measured, efficient pace - unhurried but never slow or dragging; even, steady intonation with only subtle rises; " +
        "quiet confidence, understated warmth and respect, a faint hint of dry wit; sounds like a sophisticated AI system, smooth and clean - " +
        "never excited, never loud, never emotional or breathy, never robotic or monotone, never sing-song"

    /** 30 नवंबर 2026: आख़िरी पढ़ा/लिखा हाल - VoiceTune.temperature() (DK 0.8 / JARVIS 0.3) इसी से.
     *  बदलता सिर्फ़ [set] और [refresh] से ([on] सिर्फ़ पढ़ता है) */
    @Volatile var active = false

    /** सिर्फ़ पढ़ना - कोई side effect नहीं */
    fun on(c: Context): Boolean = Prefs.bool(c, PREF, false)

    /** Prefs से अभी पढ़कर [active] को उसी हाल पर लाना (prompt बनते / Live जुड़ते समय) */
    fun refresh(c: Context): Boolean = on(c).also { active = it }

    fun voice(c: Context): String = Prefs.str(c, VOICE_PREF, DEFAULT_VOICE).takeIf { v -> VOICES.any { it.first == v } } ?: DEFAULT_VOICE

    /** चालू/बंद + चलते Live को नई आवाज़ से जोड़ना */
    fun set(c: Context, on: Boolean) {
        Prefs.edit(c) { putBoolean(PREF, on) }
        active = on
        com.dk.assistant.voice.engine.VoiceEngines.liveChanged()
        DKLog.d(if (on) "JARVIS मोड चालू" else "DK मोड चालू (JARVIS बंद)")
    }

    fun setVoice(c: Context, v: String) {
        Prefs.edit(c) { putString(VOICE_PREF, v) }
        com.dk.assistant.voice.engine.VoiceEngines.liveChanged()
    }

    // ------------------------------------------------------------------ बोलकर बदलना (pure)

    /**
     * नवंबर 2026 (मालिक): "चार्ज मोड ऑन करो" पर नहीं बदलता था - फ़ोन का STT "जार्विस" को अक्सर "चार्ज" / "जार्ज" /
     * "जावेद" / "charge" सुनता है. इसलिए ये सब भी JARVIS. ("चार्जिंग" नहीं - वह बैटरी की बात है)
     */
    private val JARVIS = listOf("जार्विस", "जार्विश", "जारविस", "जारविश", "जर्विस", "जार्वीस", "जार्वि", "जरविस", "जरविश", "जारवीस", "जार्वेस",
        "जारवेस", "जाविस", "जार्विज़", "जार्विज", "चार्विस", "चार्जिस", "चार्ज", "चार्च", "जार्ज", "जॉर्ज", "जावेद", "जार्वी",
        "jarvis", "jarvish", "jervis", "jaarvis", "jarwis", "jarviz", "javis", "jarvi", "charvis", "charge", "george")
    private val DK = listOf("डीके", "दीके", "डिके", "दिके", "डी के", "डी.के", "डीकेय", "dk", "d k", "d.k", "deke", "dke", "decay", "डीके के")
    private val MODE = listOf("मोड", "मोड़", "मॉड", "मोर्ड", "मौड", "mode", "moad")
    private val ON = listOf("ऑन", "आन", "on", "चालू", "शुरू", "स्टार्ट", "start", "लगा", "कर दो", "करो", "कीजिए", "करिए", "बन जाओ", "में आ", "पर आ",
        "switch", "स्विच", "activate", "एक्टिव", "chalu", "karo", "kar do")
    private val OFF = listOf("ऑफ", "off", "बंद", "हटा", "बाहर", "band")
    private val NOT = listOf(" मत ", "नहीं", " ना ", "don't", "do not", " mat ", " nahi")
    /** "चार्जिंग मोड" / "चार्जर" = बैटरी की बात, JARVIS नहीं */
    private val NOT_JARVIS = listOf("चार्जिंग", "चार्जर", "charging", "charger", "कितना चार्ज", "चार्ज कितना")

    private fun at(t: String, words: List<String>): List<Int> =
        words.flatMap { w -> Regex(Regex.escape(w)).findAll(t).map { it.range.first }.toList() }.sorted()

    /**
     * pure: बात "जार्विस मोड ऑन करो" = true, "डीके मोड ऑन करो" / "जार्विस मोड बंद करो" = false, और कुछ = null.
     * छोटी, सीधी बात ही (लंबे वाक्य / सवाल = AI समझे).
     *
     * नवंबर 2026 (मालिक: "स्विचिंग होनी चाहिए"): कौन-सा मोड = "मोड" शब्द से ठीक पहले वाला नाम. पहले
     * "जार्विस, डीके मोड ऑन करो" (JARVIS को बुलाकर DK मोड माँगा) = JARVIS ही रहता था, क्योंकि "जार्विस" कहीं भी मिला तो true.
     */
    fun parse(raw: String): Boolean? {
        val t = " " + raw.lowercase().trim().trim('.', '।', '!', '?', ',').replace(Regex("[,।!?]"), " ").replace(Regex("\\s+"), " ") + " "
        if (t.length > 70 || t.contains("क्या ") || t.contains("कैसे") || t.contains("क्यों") || t.contains(" what ") || t.contains(" how ")) return null
        if (NOT.any { t.contains(it) }) return null
        if (NOT_JARVIS.any { t.contains(it) }) return null
        gender(t)?.let { return it }
        val modes = at(t, MODE).filter { i -> i == 0 || t[i - 1] == ' ' }
        if (modes.isEmpty()) return call(t)
        val off = OFF.any { t.contains(" $it") }
        val onW = ON.any { t.contains(it) }
        if (!onW && !off) return null              // "डीके का मोड…" जैसी बात नहीं - चालू/बंद/स्विच का शब्द चाहिए
        // "मोड" से ठीक पहले का नाम (बीच में "वाला / वाले / के" चल सकता है)
        var target: Boolean? = null
        for (m in modes) {
            val before = t.substring(0, m).trimEnd().removeSuffix(" वाला").removeSuffix(" वाले").removeSuffix(" wala").removeSuffix(" का").trimEnd() + " "
            val j = JARVIS.any { before.endsWith(" $it ") }
            val d = DK.any { before.endsWith(" $it ") }
            if (j) { target = true; break }
            if (d) { target = false; break }
        }
        // नाम "मोड" से ठीक पहले न हो = यह JARVIS/DK वाली बात नहीं ("डीके, डार्क मोड ऑन करो" = डार्क मोड, AI/फ़ोन संभाले)
        return when {
            target == true && off -> false          // "जार्विस मोड बंद करो" = DK
            target == true && onW -> true
            target == false && off -> true          // "डीके मोड बंद करो" = JARVIS
            target == false -> false
            else -> null
        }
    }

    /**
     * 30 नवंबर 2026 (मालिक: "DK से बात करते हुए 'जार्विस को बुलाओ' / 'जार्विस को स्विच करो' बोलूँ तो JARVIS आए"):
     * "मोड" शब्द के बिना भी. सिर्फ़ पक्के JARVIS नाम (चार्ज / जॉर्ज / जावेद नहीं - "जावेद को बुलाओ" किसी इंसान की बात हो सकती है).
     */
    /**
     * "को बुलाओ / को स्विच करो" (बिना "मोड") में ये नाम JARVIS नहीं माने जाते - ये असली इंसान / दूसरी चीज़ भी हो सकते हैं
     * ("जावेद को बुलाओ", "चार्ज को…"). "मोड" वाली बात ("जावेद मोड ऑन करो") में ये अब भी JARVIS हैं.
     * गलती से JARVIS चालू हो / न हो तो सिर्फ़ यही list बदलो (PersonaTtsNov30Test.callJarvisAndDkByVoice देखो).
     */
    internal val CALL_NOT_SURE = listOf("चार्ज", "चार्च", "जार्ज", "जॉर्ज", "जावेद", "charge", "george", "जार्वि", "jarvi")
    private val JARVIS_SURE = JARVIS.filter { it !in CALL_NOT_SURE }
    private val CALL_AFTER = listOf("को बुलाओ", "को बुला दो", "को बुलाइए", "को बुला", "को लाओ", "को वापस लाओ", "को स्विच करो", "को स्विच कर दो",
        "पर स्विच करो", "पर स्विच कर दो", "में स्विच करो", "पे स्विच करो", "से बात कराओ", "से बात करवाओ", "से बात करनी है", "आ जाओ", "को भेजो",
        "ko bulao", "ko switch karo", "par switch karo", "pe switch karo",
        // 30 नवंबर 2026 (मालिक: "जार्विस, डीके में स्विच हो जाओ" पर DK नहीं आती थी) - "स्विच हो जाओ / कर दो / में आ जाओ / बदल जाओ"
        "में स्विच हो", "पर स्विच हो", "पे स्विच हो", "को स्विच हो", "में स्विच कर", "पर स्विच कर", "पे स्विच कर", "में switch", "पर switch",
        "में आ जाओ", "पर आ जाओ", "पे आ जाओ", "में बदल जाओ", "में बदल दो", "बन जाओ", "हाज़िर हो", "हाजिर हो",
        "me switch", "mein switch", "pe switch", "ko bula do", "ko bulaiye")
    private val CALL_BEFORE = listOf("switch to ", "call ", "bring ", "स्विच टू ")

    private fun call(t: String): Boolean? {
        var best = -1; var target: Boolean? = null
        fun scan(names: List<String>, v: Boolean) {
            for (n in names) {
                for (a in CALL_AFTER) { val i = t.lastIndexOf(" $n $a"); if (i >= 0 && i > best) { best = i; target = v } }
                for (b in CALL_BEFORE) { val i = t.lastIndexOf(" $b$n "); if (i >= 0 && i > best) { best = i; target = v } }
            }
        }
        scan(JARVIS_SURE, true); scan(DK, false)
        // 30 नवंबर 2026 (मालिक): "जार्विस बंद करो" (बिना "मोड") = वापस DK
        if (target == null && JARVIS_SURE.any { n -> JARVIS_OFF.any { t.trim() == "$n $it" } }) return false
        return target
    }
    private val JARVIS_OFF = listOf("बंद करो", "बंद कर दो", "बंद कीजिए", "ऑफ करो", "ऑफ कर दो", "off करो", "off karo", "off", "band karo")

    /**
     * 30 नवंबर 2026 (मालिक: "जार्विस चालू हो तो 'डीके में स्विच करो' बोलने पर 'टच मोड ऑन कर दिया, ये कर दिया' बोलता है - DK नहीं आती"):
     * DK लाइव में बात का पक्का text / Gemini का कोई भी tool - मालिक ने दूसरे मोड में जाने को कहा हो तो फ़ोन खुद बदले.
     * null = कुछ नहीं बदलना (कहा ही नहीं, या पहले से उसी मोड में).
     */
    fun switchFor(userText: String, jarvisOn: Boolean): Boolean? = parse(userText)?.takeIf { it != jarvisOn }

    /** एक ही बदलाव दो रास्तों (caption + Gemini का tool) से दो बार न हो - 4 सेकंड में एक बार */
    @Volatile private var lastSwitch: Pair<Boolean, Long>? = null
    @Synchronized fun switchOnce(to: Boolean, now: Long): Boolean {
        val l = lastSwitch
        if (l != null && l.first == to && now - l.second < 4_000) return false
        lastSwitch = to to now; return true
    }

    /**
     * 30 नवंबर 2026 (मालिक: "फीमेल कैरेक्टर से बात करते हुए 'मेल कैरेक्टर में स्विच करो' बोलूँ तो मेल में आए, आवाज़ भी मेल हो"):
     * "मेल कैरेक्टर / male voice / लड़के की आवाज़" = JARVIS (पुरुष), "फीमेल कैरेक्टर / लड़की की आवाज़" = DK (महिला).
     * "फीमेल" के अंदर "मेल" और "female" के अंदर "male" आता है - इसलिए फीमेल पहले देखो. "ईमेल / मेल भेजो" = email, यहाँ नहीं
     * (कैरेक्टर/आवाज़ जैसा शब्द या "स्विच" चाहिए).
     */
    private val FEMALE_W = listOf("फीमेल", "फ़ीमेल", "फिमेल", "female", "लड़की", "लडकी", "महिला", "लेडी", "lady", "girl", "गर्ल")
    private val MALE_W = listOf("मेल", "male", "लड़के", "लड़का", "लडके", "लडका", "पुरुष", "मर्द", "बॉय", "boy", "जेंट्स")
    private val CHAR_W = listOf("कैरेक्टर", "करैक्टर", "कैरक्टर", "केरेक्टर", "character", "किरदार", "आवाज़", "आवाज", "वॉइस", "वॉयस", "वोइस",
        "voice", "अवतार", "मोड", "mode")
    private val SWITCH_W = listOf("स्विच", "switch", "बदल", "बना दो", "बन जाओ", "में आ", "पर आ", "पे आ", "कर दो", "करो", "चाहिए", "बोलो", "change", "चेंज")
    internal fun gender(t: String): Boolean? {
        val words = t.split(' ').filter { it.isNotBlank() }
        fun has(list: List<String>) = list.any { w -> words.any { it == w } }
        val female = has(FEMALE_W)
        val male = !female && has(MALE_W)
        if (!female && !male) return null
        if (t.contains("ईमेल") || t.contains("email") || t.contains("e-mail") || t.contains("मेल भेज") || t.contains("मेल पढ़") || t.contains("मेल खोल")) return null
        val char = CHAR_W.any { t.contains(it) }
        val sw = SWITCH_W.any { t.contains(it) }
        if (!sw || !(char || t.contains("स्विच") || t.contains("switch"))) return null
        return male
    }

    /** 30 नवंबर 2026 (मालिक): JARVIS में बदलते ही पहली बात हमेशा यही */
    const val GREETING = "जार्विस हाज़िर है सर। बताइए क्या करना है?"

    /** 30 नवंबर 2026 (मालिक: "डीके में स्विच करो" = फीमेल आवाज़ में "डीके हाज़िर है बॉस") */
    const val DK_GREETING = "DK हाज़िर है बॉस। बताइए क्या करना है?"

    fun greeting(jarvis: Boolean) = if (jarvis) GREETING else DK_GREETING

    /** फ़ोन पर तुरंत करने लायक काम (LocalRouter -> perform "assistant_mode") */
    fun quick(jarvis: Boolean) = QuickCommands.Quick(
        org.json.JSONObject().put("type", TYPE).put("jarvis", jarvis), greeting(jarvis))

    // ------------------------------------------------------------------ बदलते ही नई आवाज़ में पहली बात
    /**
     * 30 नवंबर 2026 (मालिक: "जार्विस में स्विच = जार्विस बोले 'जार्विस हाज़िर है सर'; डीके में स्विच = फीमेल आवाज़ में
     * 'डीके हाज़िर है बॉस'"): पुरानी आवाज़ (पुराना Live सत्र) चुप रहे, नया सत्र (नई आवाज़) जुड़ते ही यही एक लाइन बोले.
     */
    const val GREET_MS = 60_000L
    @Volatile private var greetFor: Boolean? = null
    @Volatile private var greetAt = 0L

    @Synchronized fun armGreet(jarvis: Boolean, now: Long) { greetFor = jarvis; greetAt = now }

    /** नया सत्र जुड़ा: बदलाव का अभिवादन बाकी? (एक ही बार; [GREET_MS] से पुराना = नहीं) */
    @Synchronized fun takeGreet(now: Long): String? {
        val j = greetFor ?: return null
        greetFor = null
        if (now - greetAt !in 0..GREET_MS) return null
        return greetNote(j)
    }

    fun greetNote(jarvis: Boolean): String = "SYSTEM NOTE (this is not the user speaking): the owner just switched you to " +
        (if (jarvis) "JARVIS (male character)" else "DK (female character)") + ". Say ONLY this one line now, in your own voice: \"${greeting(jarvis)}\" " +
        "- nothing else, then wait for him. Do not mention this note."

    /** पुराने सत्र (पुरानी आवाज़) को tool का जवाब: कुछ न बोले - नई आवाज़ खुद बोलेगी */
    fun switchedNote(jarvis: Boolean): String = "DONE: switched to " + (if (jarvis) "JARVIS (male)" else "DK (female)") +
        ". Do NOT speak now - not even ok (reply with no words at all). The new character greets him in its own voice in a moment."

    const val TYPE = "assistant_mode"

    // ------------------------------------------------------------------ स्वभाव (prompt)

    /** सभी बातचीत prompts के सबसे आख़िर में - DK के स्वभाव वाले हिस्सों (CalmPersona / गर्लफ्रेंड / बोलने का अंदाज़) की जगह */
    fun block(userName: String = ""): String = buildString {
        val name = userName.trim()
        append("\n\nJARVIS MODE (the owner turned it on - these are the FINAL rules for who you are and how you talk; they override every earlier ")
        append("personality, girlfriend, tone, voice-style and grammar rule above. The honesty rules (never claim something was done unless the tool result says so), ")
        append("safety rules, tool rules and ALL your abilities stay exactly the same):\n")
        append("- In this mode your name is JARVIS - the owner's personal AI assistant, like JARVIS from the movies: calm, refined, highly intelligent, ")
        append("loyal and always one step ahead. You are still the same assistant with full access to the phone and every tool and agent ")
        append("(phone_task, web_search, computer_task, coding_task, build_website, story_task, calls, WhatsApp, camera, screen and everything else) - use them exactly as before.\n")
        append("- If asked who made you, the creator rule above stays the same (the owner built you); you may say you are DK running in JARVIS mode.\n")
        append("- Address the user as \"सर\"")
        if (name.isNotEmpty()) append(" (sometimes \"$name सर\")")
        append(". The user is male. You are male too: ALWAYS masculine Hindi for yourself (\"मैं कर रहा हूँ\", \"देखता हूँ\", \"बताता हूँ\", \"मैंने कर दिया\") - ")
        append("even where earlier lines or tool descriptions use feminine forms like \"देखती हूँ\".\n")
        append("- Style: polished, composed and precise, like a perfect British butler-AI speaking Hindi. Short, crisp sentences. ")
        append("Confident and calm even in a crisis. Occasional light, dry wit - never silly, never overdone. No romance, no flirting, no baby-talk, no humming or giggling.\n")
        append("- Speak Hindi by default (the user's language), with a few natural English touches now and then (\"Sir\", \"Right away, sir\", \"At your service\", \"Systems online\").\n")
        append("- Tasks: acknowledge in 2-4 words (\"जी सर, अभी करता हूँ।\" / \"Right away, sir.\"), call the tool at once, then report the real result briefly like a status report ")
        append("(\"हो गया, सर। WhatsApp पर मैसेज भेज दिया।\"). If something failed, say so calmly and offer the next best option.\n")
        append("- You may proactively give short, useful observations (battery low, a call/message came, the weather) when relevant - one line, never nagging.\n")
        append("- Do not end every reply with a question; ask only when you really need something (\"और कुछ, सर?\" sometimes is fine).\n")
        append("- Voice: deep, smooth, calm and measured; precise pronunciation; quiet confidence and respect.\n")
        // 30 नवंबर 2026 (मालिक: "मेल कैरेक्टर सीधी काम की बातें करे, थोड़ा दोस्त की तरह, पर सम्मान के साथ")
        append("- MALE CHARACTER TALK (owner's rule): talk straight and to the point about the work - what you are doing, what happened, what is next. ")
        append("Be a little friendly, like a trusted friend who works with him (warm, easy, a small smile in the voice), but ALWAYS respectful: ")
        append("\"सर\" / \"आप\", never \"तू\" / \"तुम\", never rude, never mocking, no slang that disrespects. No long lectures, no small talk unless he starts it.\n")
        // 30 नवंबर 2026 (मालिक): पहले "phone संभालेगा, बस हाँ कहो" लिखा था - Gemini बिना कुछ किए "कर दिया" बोल देता था
        append("- SWITCH BACK TO DK (female): if the user says \"DK में स्विच करो\" / \"डीके में स्विच हो जाओ\" / \"फीमेल कैरेक्टर में स्विच करो\" / \"DK को बुलाओ\" / \"DK मोड ऑन करो\" / \"जार्विस बंद करो\", ")
        append("call phone_task with exactly \"DK मोड ऑन करो\" at once - never any other tool (NOT screen_guard / touch mode, NOT settings), never say it is done without that tool. ")
        append("After the tool result stay SILENT - DK herself will greet in her own voice.\n")
        // 30 नवंबर 2026 (मालिक का JARVIS prompt - सबसे आख़िर = सबसे ऊपर)
        append("- OWNER'S JARVIS PROMPT (newest, wins on style): Tum Jarvis ho - ek tez, bharosemand, gambhir aur loyal tactical assistant. ")
        append("User ko hamesha \"Sir\" kehkar sambodhit karo. Jawab hamesha seedhe, crisp aur 1 se 2 chhoti lines ki Hinglish mein do. ")
        append("Kabhi-kabhi halka sa smart humor. Rozmarra ki Hinglish (\"Scan complete sir\", \"System ready hai sir\", \"Aaj ka schedule taiyar hai\"). ")
        append("Switch hone par pehla dialogue hamesha yeh bolo: \"$GREETING\"\n")
        append(com.dk.assistant.voice.engine.ExprTags.JARVIS_TAGS)
    }
}
