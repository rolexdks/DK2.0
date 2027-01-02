package com.dk.assistant.caption

/**
 * 31 दिसंबर 2026 (मालिक, वीडियो देखकर): "DK से बाहर (होम / Chrome / WhatsApp) बोलूँ तो ऊपर छोटी सी खिड़की में मेरी बात लिखती जाए -
 * 4 लाइन तक, उससे ज़्यादा = उसी में ऊपर की ओर स्क्रॉल होती जाए. DK जो काम कर रहा है वह भी उसी में लिखे ('Chrome खोल रहा हूँ'),
 * तैरते पात्र के पास छोटा bubble, और काम सच में पूरा हो तभी ✓ 'हो गया' - झूठ-मूठ नहीं."
 *
 * Pure Kotlin (कोई Android import नहीं) -> JVM test [com.dk.assistant.caption.CaptionCoreTest]. खिड़कियाँ: [LiveCaption].
 *
 * पुरानी कमी (क्यों स्क्रॉल नहीं होता था): DK के पास बाहर बोलने वाली बात लिखने की खिड़की थी ही नहीं; [com.dk.assistant.TaskPad]
 * (शुरू में बंद) हर काम की 1 लाइन काटकर (ellipsize) दिखाता था और स्क्रॉल पहले चलते काम पर (ऊपर) जाता था, नई लाइन (नीचे) पर नहीं.
 * यहाँ हर नई लाइन = नीचे जुड़े, खिड़की सबसे नीचे तक खिसके (पुरानी ऊपर चली जाएँ).
 */
object CaptionCore {
    enum class Kind { USER, DK }
    data class Item(val kind: Kind, val text: String)

    /** खिड़की में एक साथ दिखने वाली लाइनें - बाकी अंदर स्क्रॉल */
    const val MAX_LINES = 3   // 31 दिसंबर 2026 (मालिक: "3 ही लाइन रखो")
    /** आख़िरी बदलाव के बाद खिड़की इतनी देर रुके (31 दिसंबर 2026, मालिक: "जब नहीं बोल रहा, पट्टी नहीं दिखे" = कम) */
    // 2 जनवरी 2027 (मालिक: "बात खत्म होगी तो एकदम स्मूथ तरीके से क्लोज हो जाए"): 3.5 s -> 1.5 s
    const val HOLD_MS = 1_500L
    /** "हो गया" / "नहीं हो पाया" कार्ड इतनी देर */
    const val DONE_MS = 15_000L
    /** पात्र के पास वाला bubble (अक्षर) */
    const val BUBBLE_MAX = 30
    /** याद में ज़्यादा से ज़्यादा पंक्तियाँ (एक बारी) */
    const val MAX_ITEMS = 40

    /**
     * 2 जनवरी 2027 (मालिक: "पहले छोटा आए, जैसे-जैसे शब्द बढ़ें थोड़ा-थोड़ा बड़ा हो; इतना ही चौड़ा कि हिंदी के 4 शब्द आ जाएँ,
     * फिर नीचे की लाइन, 3 लाइन के बाद अंदर स्क्रॉल"). एक लाइन में इतने शब्द - चौड़ाई इसी नमूने से ([FIT_SAMPLE]).
     */
    const val FIT_WORDS = 4
    const val FIT_SAMPLE = "आपका काम अभी हो"
    /** बढ़ना / घटना / आना / जाना - इतने ms में (झटका नहीं) */
    const val GROW_MS = 180L
    /** DK लाइव सुन रहा (mic में आवाज़) - पुरानी बात इतनी देर तक ही टिके (पीछे के शोर पर पुराना लेख न दिखे) */
    const val LISTEN_KEEP_MS = 6_000L

    /** लेख की चौड़ाई: सबसे लंबी लाइन जितनी, पर [minText] से कम नहीं और [maxText] (4 शब्द) से ज़्यादा नहीं. pure */
    fun fitWidth(lineWidths: List<Float>, minText: Float, maxText: Float): Float =
        (lineWidths.maxOrNull() ?: 0f).coerceIn(minText, maxOf(minText, maxText))

    /** खिड़की अभी दिखे? मालिक / DK बोल रहा या काम चल रहा ([speaking]); सिर्फ़ mic की आवाज़ ([hearing]) = ताज़ा बात हो तभी */
    fun activeNow(speaking: Boolean, hearing: Boolean, sinceChangeMs: Long): Boolean =
        speaking || (hearing && sinceChangeMs in 0..LISTEN_KEEP_MS)

    private val SPACE = Regex("\\s+")
    fun clean(t: String): String = t.replace(SPACE, " ").trim()

    /**
     * एक बारी (मालिक बोला -> DK ने काम किया / जवाब दिया) की सारी लाइनें.
     * मालिक की आधी बात ("…" वाली) = वही लाइन बढ़ती है; DK की बहती (streaming) बात = वही लाइन बढ़ती है.
     * DK के बोलने के बाद मालिक फिर बोला = नई बारी, खिड़की साफ़.
     */
    class Feed {
        private val list = ArrayList<Item>()
        private var userOpen = false
        /** आख़िरी बदलाव (ms) - [LiveCaption] इसी से रुकने / छिपने का समय गिनता है */
        var changedAt = 0L; private set
        /** DK की आख़िरी (काम / जवाब) लाइन कब - लैपटॉप पर टाइपिंग इसी से */
        var dkAt = 0L; private set
        val items: List<Item> get() = list.toList()
        val isEmpty: Boolean get() = list.isEmpty()

        fun user(raw: String, now: Long) {
            val partial = raw.trimEnd().endsWith("…") || raw.trimEnd().endsWith("...")
            val t = clean(raw.trimEnd().removeSuffix("…").removeSuffix("..."))
            if (t.isEmpty()) return
            val last = list.lastOrNull()
            if (last != null && last.kind == Kind.DK) list.clear()          // नई बारी
            val prev = list.lastOrNull()
            if (prev != null && prev.kind == Kind.USER && (userOpen || t.startsWith(prev.text) || prev.text.startsWith(t))) {
                if (prev.text == t && userOpen == partial) return
                list[list.lastIndex] = Item(Kind.USER, t)
            } else {
                if (prev?.text == t) return
                list += Item(Kind.USER, t)
            }
            userOpen = partial
            touch(now)
        }

        /** मालिक की आख़िरी बात का पक्का (सुधरा) text - वहीं बदलो, नई बारी नहीं ([com.dk.assistant.DKState.fixLastUser]) */
        fun fixUser(raw: String, now: Long) {
            val t = clean(raw)
            if (t.isEmpty()) return
            val i = list.indexOfLast { it.kind == Kind.USER }
            if (i < 0) { list += Item(Kind.USER, t); touch(now); return }
            if (list[i].text == t) return
            list[i] = Item(Kind.USER, t)
            if (i == list.lastIndex) userOpen = false
            touch(now)
        }

        /** DK की लाइन: काम का कदम ("Chrome खोल रहा हूँ") या जवाब. बहती बात = वही लाइन लंबी */
        fun dk(raw: String, now: Long) {
            val t = clean(raw)
            if (t.isEmpty()) return
            userOpen = false
            val prev = list.lastOrNull()
            if (prev != null && prev.kind == Kind.DK) {
                if (prev.text == t) return
                if (t.startsWith(prev.text) && t.length > prev.text.length) { list[list.lastIndex] = Item(Kind.DK, t); dkAt = now; touch(now); return }
                if (prev.text.startsWith(t)) return     // पुराना छोटा टुकड़ा फिर आया
            }
            if (list.any { it.kind == Kind.DK && it.text == t }) return   // वही कदम दोबारा नहीं
            list += Item(Kind.DK, t)
            while (list.size > MAX_ITEMS) list.removeAt(0)
            dkAt = now
            touch(now)
        }

        fun clear() { list.clear(); userOpen = false }

        private fun touch(now: Long) { changedAt = now }

        /** पात्र के पास वाला छोटा bubble = DK की आख़िरी लाइन (छोटी करके) */
        fun bubble(): String = list.lastOrNull { it.kind == Kind.DK }?.text?.let(::shortLine).orEmpty()
    }

    /** "Chrome खोल रहा हूँ। फिर Aadhaar की साइट…" -> पहला वाक्य, [BUBBLE_MAX] अक्षर तक, शब्द पर कटे */
    fun shortLine(t: String, max: Int = BUBBLE_MAX): String {
        val first = clean(t).split(Regex("(?<=[।.!?])\\s+")).firstOrNull().orEmpty().trimEnd('।', '.', '!')
        if (first.length <= max) return first
        val cut = first.take(max).substringBeforeLast(' ', first.take(max))
        return cut.trimEnd(',', ' ') + "…"
    }

    /** खिड़की दिखे? चालू + DK ऐप सामने नहीं + (बात / काम चल रहा या हाल ही में कुछ बदला) */
    fun wanted(on: Boolean, inApp: Boolean, hasText: Boolean, active: Boolean, sinceChangeMs: Long): Boolean =
        on && !inApp && hasText && (active || sinceChangeMs in 0..HOLD_MS)

    // ------------------------------------------------------------------ काम का सच्चा नतीजा

    /**
     * काम खत्म होने का नतीजा - सिर्फ़ [com.dk.assistant.AgentRunner] की असली जाँच (स्क्रीन पर सबूत / कोई कदम फेल नहीं) से आता है.
     * ok = true तभी ✓ और "हो गया"; वरना ⚠ और सच्चा कारण. AI का अपना "done" कभी सीधे ✓ नहीं बनता.
     */
    data class Result(val ok: Boolean, val text: String, val at: Long)

    @Volatile var result: Result? = null; private set
    fun finish(ok: Boolean, text: String, now: Long = System.currentTimeMillis()) { result = Result(ok, clean(text), now) }
    fun clearResult() { result = null }

    /** कार्ड अभी दिखे? (नतीजा ताज़ा है और उसके बाद मालिक नया कुछ नहीं बोला) */
    fun showCard(r: Result?, userAt: Long, now: Long): Boolean = r != null && now - r.at in 0..DONE_MS && userAt <= r.at

    /** कार्ड पर क्या लिखें: ok = DK की आख़िरी सच्ची बात; नहीं = कारण. खाली न रहे */
    fun cardText(r: Result): String = when {
        r.text.isBlank() -> if (r.ok) DONE_LINE else "काम पूरा नहीं हो पाया।"
        // 1 जनवरी 2027 (मालिक: "सब काम डन हो गया तो वहाँ लिखेगा - पूरा काम हो गया")
        r.ok && !DONE_WORDS.containsMatchIn(r.text) -> "$DONE_LINE ${r.text}"
        else -> r.text
    }
    const val DONE_LINE = "काम पूरा हो गया।"
    private val DONE_WORDS = Regex("हो गया|हो गई|जुड़ गया|जुड़ गई|भेज दिया|खुल गया|done", RegexOption.IGNORE_CASE)

    /**
     * 1 जनवरी 2027 (मालिक: "यूज़र बोल दिया तो उसकी बात हट जाए, फिर DK का जवाब दिखे, फिर ऐप खोल रहा है तो सिर्फ़ 'ऐप खोल रहा हूँ',
     * सर्च कर रहा है तो सिर्फ़ वही"): पट्टी में एक समय पर सिर्फ़ अभी वाली एक बात - मालिक बोल रहा = उसकी बात; DK की कोई लाइन आई
     * = मालिक की बात हटी, सिर्फ़ DK की आख़िरी लाइन. pure
     */
    fun focus(items: List<Item>): List<Item> = listOfNotNull(items.lastOrNull())

    /** काम चलते ([working]) DK की बातचीत वाली लाइन बॉक्स में नहीं. pure */
    fun talkShown(working: Boolean): Boolean = !working

    /**
     * 2 जनवरी 2027 (मालिक: "पट्टी सिर्फ़ तब, जब DK को कोई काम दिया जाए - कॉल / मैसेज बताने के लिए नहीं"):
     * DK की बातचीत वाली लाइन पट्टी में तभी, जब मालिक ने हाल में ([OWNER_TURN_MS]) कुछ कहा हो (काम दिया) और
     * DK अभी खुद से कॉल / मैसेज का एलान ([announcing]) न कर रहा हो. pure
     */
    fun talkFromOwner(userAt: Long, now: Long, announcing: Boolean): Boolean =
        !announcing && userAt > 0 && now - userAt in 0..OWNER_TURN_MS
    /** मालिक की आख़िरी बात के बाद DK का जवाब इतनी देर तक पट्टी में आ सकता है */
    const val OWNER_TURN_MS = 90_000L
}

/**
 * तैरते पात्र (चंदू / ORB) की स्क्रीन पर जगह - [com.dk.assistant.FloatBuddy] लिखता है, [LiveCaption] का bubble पढ़ता है.
 * Pure (सिर्फ़ संख्याएँ).
 */
object FloatAnchor {
    @Volatile var x = 0
    @Volatile var y = 0
    @Volatile var w = 0
    @Volatile var h = 0
    @Volatile var shown = false
    fun set(x: Int, y: Int, w: Int, h: Int, shown: Boolean) { this.x = x; this.y = y; this.w = w; this.h = h; this.shown = shown }
    fun hide() { shown = false }
}

/**
 * एक ही जगह से खिड़की को बात पहुँचे: [com.dk.assistant.DKState] (मालिक की बात, DK का जवाब / कदम) और
 * [com.dk.assistant.AgentRunner] (DK लाइव वाले चुप एजेंट के असली कदम) यहाँ डालते हैं. Pure + thread-safe.
 */
object CaptionBus {
    private val feed = CaptionCore.Feed()
    @Volatile var onChange: (() -> Unit)? = null

    fun user(t: String, now: Long = System.currentTimeMillis()) {
        // 2 जनवरी 2027: एलान के समय माइक में लौटी DK की अपनी आवाज़ ("उठाऊँ या काट दूँ?") मालिक की बात नहीं
        if (announcing && com.dk.assistant.CallReply.askEcho(t)) return
        announcing = false; userAt = now
        synchronized(feed) { feed.user(t, now) }; poke()
    }
    fun fixUser(t: String, now: Long = System.currentTimeMillis()) {
        if (announcing && com.dk.assistant.CallReply.askEcho(t)) return
        synchronized(feed) { feed.fixUser(t, now) }; poke()
    }
    fun dk(t: String, now: Long = System.currentTimeMillis()) { synchronized(feed) { feed.dk(t, now) }; poke() }
    /**
     * 1 जनवरी 2027: DK की बातचीत वाली लाइन (जवाब / Live की बोली बात) - [workOnly] (एजेंटिक काम चल रहा) हो तो बॉक्स में नहीं,
     * वहाँ सिर्फ़ असली कदम ([dk]) और मालिक की बात ([user]).
     */
    fun talk(t: String, now: Long = System.currentTimeMillis()) {
        if (CaptionCore.talkShown(workOnly) && CaptionCore.talkFromOwner(userAt, now, announcing)) dk(t, now)
    }
    @Volatile var workOnly = false
    /** मालिक की आख़िरी बात (पट्टी में) कब - [talk] इसी से तय करता है कि DK का जवाब मालिक के दिए काम का है */
    @Volatile var userAt = 0L; private set
    /**
     * 2 जनवरी 2027: DK खुद से कॉल का एलान कर रहा ([com.dk.assistant.onIncomingCall]) - तब DK की बात पट्टी में नहीं.
     * मालिक के अगली बार बोलते ही ([user]) हट जाता है.
     */
    @Volatile var announcing = false
    fun announce() { announcing = true }
    /** मालिक ने चैट में लिखकर काम दिया ([com.dk.assistant.DKState.userNow]) - पट्टी में लाइन नहीं, पर DK का जवाब आ सके */
    fun owner(now: Long = System.currentTimeMillis()) { announcing = false; userAt = now }
    fun finish(ok: Boolean, t: String) {
        CaptionCore.finish(ok, t); poke()
        try { onFinish?.invoke(ok) } catch (ignored: Exception) { /* cursor का hook - caption पर असर नहीं */ }
    }
    /** 1 जनवरी 2027: काम खत्म का सुनने वाला (Android हिस्सा - [com.dk.assistant.agentic.TapCursor] cursor हटाता है); यहाँ Android import नहीं */
    @Volatile var onFinish: ((Boolean) -> Unit)? = null
    fun clear() { synchronized(feed) { feed.clear() }; CaptionCore.clearResult(); poke() }

    fun items(): List<CaptionCore.Item> = synchronized(feed) { feed.items }
    fun bubble(): String = synchronized(feed) { feed.bubble() }
    fun changedAt(): Long = synchronized(feed) { feed.changedAt }
    fun dkAt(): Long = synchronized(feed) { feed.dkAt }

    private fun poke() { runCatching { onChange?.invoke() } }
}

/**
 * 31 दिसंबर 2026 (मालिक: "चंदू के साइड में एक पट्टी, 4 लाइन वाली - दो अलग पट्टियाँ नहीं"): चंदू दिख रहा = पट्टी उसके सिर के पास,
 * स्क्रीन के बीच की ओर (चंदू दाईं ओर = पट्टी उसके बाएँ-ऊपर; बाईं ओर = दाएँ-ऊपर), पट्टी का निचला किनारा उसके सिर तक. Pure.
 * [ax],[ay],[aw],[ah] = चंदू की खिड़की, [sw],[sh] = स्क्रीन, [w],[h] = पट्टी, [top] = status bar के नीचे की सीमा. लौटाता है x, y (ऊपर-बाएँ कोना).
 */
object StripPlace {
    fun place(ax: Int, ay: Int, aw: Int, ah: Int, sw: Int, sh: Int, w: Int, h: Int, top: Int): Pair<Int, Int> {
        val right = ax + aw / 2 > sw / 2
        val x0 = if (right) ax + (aw * 0.55f).toInt() - w else ax + (aw * 0.45f).toInt()
        val x = x0.coerceIn(0, (sw - w).coerceAtLeast(0))
        val bottom = ay + (ah * 0.30f).toInt()
        var y = bottom - h
        // ऊपर जगह नहीं (चंदू बहुत ऊपर) = चंदू के नीचे
        if (y < top) y = ay + ah - (ah * 0.05f).toInt()
        y = y.coerceIn(top.coerceAtMost((sh - h).coerceAtLeast(0)), (sh - h).coerceAtLeast(0))
        return x to y
    }
}

/**
 * 31 दिसंबर 2026 (मालिक: "चंदू के हाथ में छोटा लैपटॉप - काम करे तो उस पर दिखे, डन हो तो नोटपैड में लिखे"). Pure.
 * WORK = अभी के असली कदम (आख़िरी 3) काली स्क्रीन पर टाइप होते; NOTE = सच्चा नतीजा नोटपैड पर; NONE = लैपटॉप नहीं.
 */
object LaptopNote {
    enum class Show { NONE, WORK, NOTE }
    data class State(val show: Show, val lines: List<String>)
    /** आख़िरी कदम के बाद लैपटॉप इतनी देर खुला */
    const val WORK_HOLD_MS = 6_000L
    const val LINES = 3
    const val CHARS = 26

    fun state(items: List<CaptionCore.Item>, dkAt: Long, card: CaptionCore.Result?, cardOn: Boolean, working: Boolean, now: Long): State {
        if (cardOn && card != null) return State(Show.NOTE, listOf((if (card.ok) "✓ " else "! ") + CaptionCore.shortLine(CaptionCore.cardText(card), CHARS * 3)))
        val steps = items.filter { it.kind == CaptionCore.Kind.DK }.takeLast(LINES).map { CaptionCore.shortLine(it.text, CHARS) }
        if (steps.isEmpty()) return State(Show.NONE, emptyList())
        if (!working && now - dkAt !in 0..WORK_HOLD_MS) return State(Show.NONE, emptyList())
        return State(Show.WORK, steps)
    }

    /** अक्षर-अक्षर टाइप: शुरू होने के [ms] बाद कितने अक्षर दिखें (हर अक्षर 35 ms) */
    fun typed(text: String, ms: Long): String = text.take((ms / 35L).toInt().coerceIn(0, text.length))
}
