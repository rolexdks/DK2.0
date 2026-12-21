package com.dk.assistant

/**
 * 2 दिसंबर 2026 (मालिक: "DK कोड एजेंट की चैट स्क्रीन में काम का लाइव दृश्य - हर कदम चैट में अपनी जगह पर").
 *
 * काम चलते समय क्या-क्या हो रहा है उसका छोटा, सीमित रिकॉर्ड - स्क्रीन ([CoderLiveView]) इसी को पढ़ती है.
 * Android-मुक्त (JVM test: CoderLiveTest). हर thread से सुरक्षित (synchronized). Memory सीमित:
 * ज़्यादा से ज़्यादा [MAX_EVENTS] घटनाएँ, सोच का टेक्स्ट आख़िरी [MAX_THINK] अक्षर, विवरण [MAX_DETAIL] अक्षर.
 * (crash की जाँच में बिना सीमा वाली चीज़ें ही memory भरती थीं - यहाँ कुछ भी बिना सीमा नहीं बढ़ता.)
 */
object CoderLive {
    const val MAX_EVENTS = 200
    const val MAX_THINK = 4000
    const val MAX_DETAIL = 600
    /** इंतज़ार वाली बदलती लाइन की पहचान ([waitLine]) */
    const val WAIT_TAG = "wait:"

    enum class Kind { STEP, TOOL, FILE, SHOT }

    /**
     * 6 दिसंबर 2026 (मालिक: "AI सच में सोच नहीं रहा तब भी 'thinking' लिखा रहता है"): अभी असल में क्या हो रहा है.
     * हर हालत सिर्फ़ असली घटना पर ([enter] … [leave]); कुछ नहीं चल रहा = [IDLE] = लेबल छिपा. "Thinking" कभी डिफ़ॉल्ट नहीं -
     * सिर्फ़ जब मॉडल का reasoning पाठ सच में आए ([reasoning]). जवाब का इंतज़ार = [WAITING_API].
     */
    enum class Phase { IDLE, WAITING_API, THINKING, READING_FILE, EDITING_FILE, WRITING_FILE, RUNNING_COMMAND, SEARCHING, DONE }
    /** MISSING (4 दिसंबर 2026) = फ़ाइल/चीज़ मौजूद नहीं (404) - असफलता नहीं, शांत रंग में "नई बनेगी" */
    enum class State { RUNNING, DONE, FAILED, MISSING }

    /** एक घटना. [id] बढ़ता नंबर (स्क्रीन पहचानती है क्या नया है); TOOL की [state] बाद में बदलती है */
    class Event(
        val id: Long, val kind: Kind, title: String, val detail: String = "",
        @Volatile var state: State = State.DONE, val ref: Long = 0L, val at: Long = System.currentTimeMillis()
    ) {
        /** 7 दिसंबर 2026: इंतज़ार वाली लाइन ([waitLine]) अपनी जगह बदलती है - बाकी लाइनें वैसी ही */
        @Volatile var title: String = title
            internal set
        /** 6 दिसंबर 2026: नतीजे का कारण (जैसे deleteRef का HTTP status + संदेश) - सिर्फ़ "नहीं हुआ" नहीं */
        @Volatile var note: String = ""
    }

    private val lock = Any()
    private val events = ArrayDeque<Event>()
    private var nextId = 1L
    private val think = StringBuilder()
    @Volatile var active = false
        private set
    /** "सोच रहा है…" अभी चल रही है (AI का जवाब आने तक) */
    @Volatile var thinking = false
        private set
    /** अभी की असली हालत (सबसे नई चलती घटना) + किस चीज़ पर (फ़ाइल / काम का नाम) */
    @Volatile var phase = Phase.IDLE
        private set
    @Volatile var phaseOf = ""
        private set
    /**
     * 21 दिसंबर 2026 (मालिक: "फ़ाइल देखे तो Reading, लिखे तो Writing, नई फ़ाइल = Creating new file, हटाए = Removing,
     * सोचे = Thinking, PR/रिपो देखे तो वह भी, और जब तक काम चले कुछ न कुछ दिखता रहे"): अभी के काम का साफ़ नाम ([verbFor]).
     * खाली = पुराना [phaseLabel]. [Phase] की सूची वही (पुराने tests) - नाम अलग से.
     */
    @Volatile var phaseVerb = ""
        private set
    private class Act(val key: Long, var p: Phase, val what: String, val verb: String = "")
    /** चलती घटनाएँ (एक के अंदर दूसरी: फ़ाइल पढ़ते समय GitHub कॉल) - सबसे नई ही दिखे, खत्म होते ही पिछली */
    private val acts = ArrayList<Act>()
    private var actKey = 0L
    private var apiAct = 0L

    private fun showPhase() {
        val a = acts.lastOrNull()
        phase = a?.p ?: if (active) Phase.IDLE else phase
        phaseOf = a?.what.orEmpty()
        // अंदर की GitHub कॉल (फ़ाइल पढ़ते समय getContent) = बाहर वाले काम का नाम ही ("Reading file X")
        phaseVerb = a?.verb?.ifBlank { acts.lastOrNull { it.verb.isNotBlank() }?.verb }.orEmpty()
    }

    /** असली काम शुरू (टूल कॉल). लौटाया key [leave] को दो - finally में, ताकि गलती/timeout पर भी लेबल न अटके */
    fun enter(p: Phase, what: String = "", verb: String = ""): Long = synchronized(lock) {
        if (!active || p == Phase.IDLE || p == Phase.DONE) return@synchronized 0L
        val k = ++actKey
        acts.add(Act(k, p, short(what), verb.take(80))); showPhase(); changed(); k
    }

    fun leave(key: Long) = synchronized(lock) {
        if (key == 0L) return@synchronized
        if (acts.removeAll { it.key == key }) { showPhase(); changed() }
    }

    /** [block] चलते समय यह हालत (खत्म / गलती = तुरंत हटे) */
    inline fun <T> doing(p: Phase?, what: String, verb: String = "", block: () -> T): T {
        val k = if (p == null) 0L else enter(p, what, verb)
        try { return block() } finally { leave(k) }
    }

    /**
     * 21 दिसंबर 2026: टूल -> स्क्रीन का साफ़ नाम (pure - JVM test). [isNew] = फ़ाइल अभी रिपो में नहीं (write = नई बनेगी),
     * [fix] = बग/गलती ठीक करने का काम (बदलाव = Debugging). "" = कोई खास नाम नहीं.
     */
    fun verbFor(tool: String, path: String, isNew: Boolean = false, fix: Boolean = false): String {
        val f = short(path)
        return when (tool) {
            "read" -> if (f.isBlank()) "Reading files" else "Reading file $f"
            "list" -> "Reading files"
            "grep", "search" -> "Searching code"
            "diff", "check" -> "Checking changes"
            "write" -> if (isNew) "Creating new file " + f.ifBlank { "file" } else (if (fix) "Debugging " else "Writing ") + f.ifBlank { "file" }
            "edit" -> (if (fix) "Debugging " else "Writing ") + f.ifBlank { "file" }
            "delete" -> "Removing " + f.ifBlank { "file" }
            "issue" -> "Reading issue " + f
            else -> ""
        }.trim()
    }

    /** GitHub कॉल का नाम ([GhName]) -> आम भाषा (pure): PR देखना / build देखना / issue / push / रिपो पढ़ना */
    fun ghVerb(name: String): String {
        val n = name.lowercase()
        return when {
            n.contains("pull") || n.contains("review") -> "Checking PR"
            n.contains("workflow") || n.contains("job") || n.contains("artifact") || n.contains("checkrun") || n.contains("release") -> "Checking build"
            n.contains("issue") -> "Checking issue"
            n.contains("codespace") -> "Starting workspace"
            n.startsWith("create") || n.startsWith("update") || n.startsWith("post") || n.startsWith("patch") || n.startsWith("put") || n.startsWith("delete") -> "Pushing to GitHub"
            else -> "Checking repo"
        }
    }

    /**
     * स्क्रीन की ऊपर वाली लाइन (pure). काम चल रहा है तो कभी खाली नहीं - इसलिए एनिमेशन लगातार चलता है,
     * काम खत्म ([end]) = active false = "" = एनिमेशन रुकता है. AI से अगला कदम पूछना = Thinking (मालिक, 21 दिसंबर).
     */
    fun screenLabel(p: Phase, verb: String, what: String, base: String): String = when {
        p == Phase.DONE -> ""
        verb.isNotBlank() -> verb
        p == Phase.WAITING_API || p == Phase.THINKING -> "Thinking"
        p == Phase.RUNNING_COMMAND -> ghVerb(what)
        base.isNotBlank() -> base
        else -> WORKING
    }
    const val WORKING = "Working"

    /** कोडिंग एजेंट का टूल -> हालत (pure - JVM test). null = कोई लेबल नहीं */
    fun phaseFor(tool: String): Phase? = when (tool) {
        "read", "list", "diff" -> Phase.READING_FILE
        "edit", "delete" -> Phase.EDITING_FILE
        "write" -> Phase.WRITING_FILE
        "grep", "search" -> Phase.SEARCHING
        else -> null
    }

    /** स्क्रीन की लाइन - सिर्फ़ असली हालत से. IDLE / DONE = "" (लेबल छिपाओ). pure */
    fun phaseLabel(p: Phase = phase, what: String = phaseOf): String = when (p) {
        Phase.IDLE, Phase.DONE -> ""
        Phase.WAITING_API -> WAIT_LABEL
        Phase.THINKING -> "Thinking"
        Phase.READING_FILE -> "Reading " + what.ifBlank { "files" }
        Phase.EDITING_FILE -> "Editing " + what.ifBlank { "file" }
        Phase.WRITING_FILE -> "Writing " + what.ifBlank { "file" }
        Phase.RUNNING_COMMAND -> "Running " + what.ifBlank { "command" }
        Phase.SEARCHING -> "Searching " + what.ifBlank { "code" }
    }
    const val WAIT_LABEL = "जवाब का इंतज़ार"

    private fun short(w: String): String = w.trim().trimEnd('/').substringAfterLast('/').take(60)

    /** "N कदम पूरे हुए" की सूची में हर कदम का असली प्रकार (pure): पढ़ा / बदला / चलाया / खोजा / बनाया / कदम */
    fun typeOf(e: Event): String = when (e.kind) {
        Kind.TOOL -> "चलाया"
        Kind.SHOT -> "बनाया"
        Kind.FILE -> when (e.title) { HOW_READ -> "पढ़ा"; HOW_NEW -> "खोजा"; else -> "बदला" }
        Kind.STEP -> stepType(e.title)
    }

    private fun stepType(t: String): String {
        val s = t.lowercase()
        return when {
            listOf("खोज", "search", "grep", "ढूँढ", "🔍").any { it in s } -> "खोजा"
            listOf("बदल", "लिख", "हटा", "जोड़", "edit", "write", "delete").any { it in s } -> "बदला"
            listOf("पढ़", "देख", "read", "list", "clone", "क्लोन").any { it in s } -> "पढ़ा"
            listOf("चला", "build", "बिल्ड", "commit", "push", "pr ", "pull request", "ci", "github", "📊", "जाँच", "test").any { it in s } -> "चलाया"
            else -> "कदम"
        }
    }

    /** सूची की लाइन: "[पढ़ा] फ़ाइल पढ़ी: X.kt" */
    fun typedLabel(e: Event): String = "[" + typeOf(e) + "] " + label(e).removePrefix("• ")

    /** हर बदलाव पर +1 - स्क्रीन सिर्फ़ तब दोबारा बनती है जब यह बदले */
    @Volatile var version = 0L
        private set
    @Volatile var listener: (() -> Unit)? = null

    private fun changed() { version++; try { listener?.invoke() } catch (e: Exception) { Quiet.note(e) } }

    /** कोडिंग एजेंट की हर फ़ाइल-लिखाई (CodeLive) = चैट में "फ़ाइल बदली" लाइन (एक ही बार जुड़ता है) */
    private val onWrite: (CodeLive.Write) -> Unit = { w ->
        if (w.who == CodeLive.WHO_CODER) file(w.path, if (w.deleted) HOW_DELETE else HOW_WRITE, w.id)
    }
    @Volatile private var hooked = false
    const val HOW_WRITE = "बदली"
    const val HOW_READ = "पढ़ी"
    const val HOW_DELETE = "हटाई"
    /** 4 दिसंबर 2026: लोकल copy + (ज़रूरत हो तो) GitHub में भी नहीं = गलती नहीं, नई फ़ाइल बनेगी (शांत रंग) */
    const val HOW_NEW = "नहीं मिली, नई बनेगी"

    // ------------------------------------------------------------------ 4 दिसंबर 2026: "पहले लोकल, फिर API" का हिसाब
    private val apiCalls = java.util.concurrent.atomic.AtomicInteger()
    private val localOps = java.util.concurrent.atomic.AtomicInteger()
    /** इस काम में अब तक की GitHub API कॉल (हर HTTP अनुरोध; retry भी) */
    val apiCount: Int get() = apiCalls.get()
    /** इस काम में फ़ोन की copy से हुए काम (पढ़ना/खोजना/grep) - इनमें API कॉल 0 */
    val localCount: Int get() = localOps.get()
    /** GitHub की हर असली HTTP कॉल पर (GitHub.runOnce) */
    fun countApi() { if (active) apiCalls.incrementAndGet() }
    /** फ़ोन की copy से हुआ काम (बिना API) */
    fun countLocal() { if (active) localOps.incrementAndGet() }
    /** काम के आख़िर की छोटी लाइन (pure - JVM test) */
    fun tally(api: Int = apiCount, local: Int = localCount): String =
        "📊 इस काम में GitHub API कॉल: $api • फ़ोन की copy से पढ़ना/खोजना: $local (इनमें API कॉल 0)"

    /** 6 दिसंबर 2026: हर फ़ाइल की 404/"नई बनेगी" लाइन नहीं - एक सार-लाइन (pure - JVM test) */
    fun checkedLine(total: Int, fresh: Int, changed: Int): String = "$total फ़ाइलें जाँची: $fresh नई, $changed बदली।"

    /** "🔍 फ़ाइल खोज रहा हूँ…" (लोकल, बिना API) */
    fun finding(name: String) = step("🔍 फ़ाइल खोज रहा हूँ… " + name.substringAfterLast('/'))

    /** कोडिंग का काम शुरू - पिछला लाइव दृश्य साफ़ */
    fun begin() = synchronized(lock) {
        if (!hooked) { hooked = true; CodeLive.listen(onWrite) }
        events.clear(); think.setLength(0); thinking = false; active = true
        acts.clear(); apiAct = 0L; phase = Phase.IDLE; phaseOf = ""; phaseVerb = ""
        apiCalls.set(0); localOps.set(0); changed()
    }

    /** काम खत्म: चलती औज़ार-लाइनें "पूरा हुआ" (बंद हुई), सोच का बॉक्स बंद */
    fun end() = synchronized(lock) {
        events.forEach { if (it.state == State.RUNNING) it.state = State.DONE }
        // 4 दिसंबर 2026: कितनी GitHub API कॉल लगीं (लक्ष्य: पढ़ने/खोजने में शून्य)
        if (active && (apiCalls.get() > 0 || localOps.get() > 0)) push(Kind.STEP, tally(), "", State.DONE, 0L)
        thinking = false; active = false
        acts.clear(); apiAct = 0L; phase = Phase.DONE; phaseOf = ""; phaseVerb = ""     // काम खत्म = लेबल तुरंत हटे
        changed()
    }

    private fun push(kind: Kind, title: String, detail: String, state: State, ref: Long): Event {
        val e = Event(nextId++, kind, title.take(300), detail.take(MAX_DETAIL), state, ref)
        events.addLast(e)
        while (events.size > MAX_EVENTS) events.removeFirst()
        changed()
        return e
    }

    /** एजेंट का एक कदम (छोटी हिंदी लाइन) - वही लाइन लगातार दो बार नहीं */
    fun step(line: String) = synchronized(lock) {
        if (!active) return@synchronized
        val t = line.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (t.isEmpty()) return@synchronized
        if (events.lastOrNull { it.kind == Kind.STEP }?.title == t) return@synchronized
        push(Kind.STEP, t, line.trim(), State.DONE, 0L); Unit
    }

    /** औज़ार चलना शुरू (जैसे GitHub listWorkflowRuns). लौटाया id [toolEnd] को दो. काम न चल रहा हो = 0 */
    fun toolStart(name: String, detail: String = ""): Long = synchronized(lock) {
        if (!active) return@synchronized 0L
        val id = push(Kind.TOOL, name, detail, State.RUNNING, 0L).id
        acts.add(Act(-id, Phase.RUNNING_COMMAND, name.take(60))); showPhase(); changed()
        id
    }

    /**
     * 7 दिसंबर 2026 (मालिक): नतीजे का इंतज़ार (polling) = एक ही लाइन, जो अपनी जगह बदलती है
     * ("… (5 बार देखा, 0:40)") - हर बार नई लाइन / हर बार "getContent — नहीं मिली" नहीं. [key] = किसका इंतज़ार
     */
    fun waitLine(key: String, text: String) = synchronized(lock) {
        if (!active) return@synchronized
        val tag = WAIT_TAG + key
        val e = events.lastOrNull { it.kind == Kind.STEP && it.detail == tag }
        if (e == null) push(Kind.STEP, text.take(MAX_DETAIL), tag, State.DONE, 0L) else e.title = text.take(MAX_DETAIL)
        changed()
    }

    /** [missing] = 404 (चीज़ मौजूद नहीं) - लाल "नहीं हुआ" नहीं, शांत "नहीं मिली" */
    fun toolEnd(id: Long, ok: Boolean, missing: Boolean = false, note: String = "") = synchronized(lock) {
        if (id == 0L) return@synchronized
        if (acts.removeAll { it.key == -id }) showPhase()
        val e = events.lastOrNull { it.id == id } ?: run { changed(); return@synchronized }
        e.note = note.take(MAX_DETAIL)
        e.state = if (ok) State.DONE else if (missing) State.MISSING else State.FAILED
        changed()
    }

    /** फ़ाइल लिखी/पढ़ी/हटाई. [writeId] = CodeLive की write (प्रीव्यू उसी से खुलता है; पढ़ने पर 0) */
    fun file(path: String, how: String, writeId: Long = 0L) = synchronized(lock) {
        if (!active) return@synchronized
        // एक ही फ़ाइल लगातार कई बार (हर टुकड़ा) = एक ही लाइन
        val last = events.lastOrNull()
        if (last != null && last.kind == Kind.FILE && last.detail == path && last.title.startsWith(how) && last.ref == writeId) return@synchronized
        push(Kind.FILE, how, path, State.DONE, writeId); Unit
    }

    /** स्क्रीनशॉट बना (चैट में इमेज कार्ड अलग से आता है - यहाँ सिर्फ़ कदम) */
    fun shot(name: String) {
        synchronized(lock) {
            if (!active) return
            push(Kind.SHOT, name, "", State.DONE, 0L)
        }
    }

    /** AI से पूछना शुरू = "सोच रहा है…" */
    fun thinkStart() {
        synchronized(lock) {
            if (!active) return
            thinking = true
            // 6 दिसंबर 2026: request भेजी, अभी कोई पाठ नहीं = "जवाब का इंतज़ार" (Thinking नहीं)
            acts.removeAll { it.key == apiAct }
            apiAct = ++actKey; acts.add(Act(apiAct, Phase.WAITING_API, "")); showPhase()
            changed()
        }
    }

    /** AI का जवाब/सोच आया - बॉक्स में (आख़िरी [MAX_THINK] अक्षर ही) */
    fun thinkText(t: String) = synchronized(lock) {
        if (!active) return@synchronized
        if (think.isNotEmpty()) think.append("\n\n")
        think.append(if (t.length > MAX_THINK) t.takeLast(MAX_THINK) else t)
        if (think.length > MAX_THINK) think.delete(0, think.length - MAX_THINK)
        changed()
    }

    /** मॉडल का असली reasoning/सोच पाठ आया = तभी "Thinking" (जवाब का बाकी हिस्सा आते ही [thinkEnd]) */
    fun reasoning(t: String) = synchronized(lock) {
        if (!active || t.isBlank()) return@synchronized
        acts.firstOrNull { it.key == apiAct }?.p = Phase.THINKING
        showPhase()
        if (think.isNotEmpty()) think.append("\n\n")
        think.append(if (t.length > MAX_THINK) t.takeLast(MAX_THINK) else t)
        if (think.length > MAX_THINK) think.delete(0, think.length - MAX_THINK)
        changed()
    }

    fun thinkEnd() {
        synchronized(lock) {
            val had = acts.removeAll { it.key == apiAct }
            apiAct = 0L
            if (had) showPhase()
            if (!thinking) {
                if (had) changed()
                return
            }
            thinking = false
            changed()
        }
    }

    // ------------------------------------------------------------------ स्क्रीन के लिए
    data class View(
        val done: List<Event>, val current: Event?, val running: List<Event>, val files: List<Event>,
        val think: String, val thinking: Boolean, val active: Boolean,
        /** सारी घटनाएँ समय के क्रम में (ज़्यादा से ज़्यादा [MAX_EVENTS]) */
        val all: List<Event> = emptyList(),
        /** 6 दिसंबर 2026: असली हालत (लेबल इसी से) */
        val phase: Phase = Phase.IDLE, val phaseOf: String = ""
    )

    /** स्क्रीन का हाल: पूरे हुए कदम (सिमटे), अभी का कदम, चलते/हाल के औज़ार, फ़ाइलें, सोच */
    fun view(maxTools: Int = 3, maxFiles: Int = 6): View = synchronized(lock) {
        val steps = events.filter { it.kind == Kind.STEP || it.kind == Kind.SHOT }
        val cur = if (active) steps.lastOrNull() else null
        val done = if (cur != null) steps.dropLast(1) else steps
        val tools = events.filter { it.kind == Kind.TOOL }
        val running = (tools.filter { it.state == State.RUNNING } + tools.takeLast(1)).distinctBy { it.id }.takeLast(maxTools)
        val files = events.filter { it.kind == Kind.FILE }.distinctBy { it.detail + "|" + it.title }.takeLast(maxFiles)
        View(done, cur, running, files, think.toString(), thinking, active, events.toList(), phase, phaseOf)
    }

    /** एक घटना की लाइन (pure - JVM test) */
    fun label(e: Event): String = when (e.kind) {
        Kind.STEP -> "• " + e.title
        Kind.SHOT -> "📸 स्क्रीनशॉट बना: " + e.title
        Kind.TOOL -> when (e.state) {
            State.RUNNING -> "GitHub… " + e.title
            State.DONE -> "GitHub • " + e.title + " — " + e.note.ifBlank { "पूरा हुआ" }
            State.FAILED -> "GitHub • " + e.title + " — नहीं हुआ" + if (e.note.isBlank()) "" else ": " + e.note
            State.MISSING -> "GitHub • " + e.title + " — " + if (e.title == "getContent") "फ़ाइल नहीं मिली, नई बनेगी" else "मौजूद नहीं (गलती नहीं)"
        }
        Kind.FILE -> if (e.title == HOW_NEW) "📄 फ़ाइल नहीं मिली, नई बनेगी: " + e.detail.substringAfterLast('/')
            else "फ़ाइल ${e.title}: " + e.detail.substringAfterLast('/')
    }

    /** शांत (गलती नहीं) लाइन? - स्क्रीन इसे धीमे नीले-धूसर रंग में दिखाती है, लाल में नहीं */
    fun calm(e: Event): Boolean = e.state == State.MISSING || (e.kind == Kind.FILE && e.title == HOW_NEW)

    fun clear() = synchronized(lock) {
        events.clear(); think.setLength(0); thinking = false; active = false; nextId = 1L
        acts.clear(); apiAct = 0L; phase = Phase.IDLE; phaseOf = ""; phaseVerb = ""; changed()
    }
}

/**
 * GitHub API का रास्ता → फ़ंक्शन का जाना-पहचाना नाम (स्क्रीन पर "GitHub… listWorkflowRuns").
 * Pure (JVM test). न पहचाना = "METHOD /छोटा-रास्ता".
 */
object GhName {
    fun of(method: String, path: String): String {
        val m = method.uppercase()
        val p = path.substringBefore('?').removePrefix("https://api.github.com").trimEnd('/')
        val r = p.removePrefix("/repos/").split('/').drop(2)   // owner/repo हटाकर
        val a = r.getOrNull(0).orEmpty()
        val b = r.getOrNull(2).orEmpty()
        val last = r.lastOrNull().orEmpty()
        if (!p.startsWith("/repos/")) return when {
            p == "/user/repos" || p.startsWith("/user/repos") -> "listReposForUser"
            p == "/user" -> "getAuthenticatedUser"
            // 7 दिसंबर 2026: एक codespace की हालत / चालू / बंद = सही नाम (पहले सब "listCodespaces")
            p.startsWith("/user/codespaces/") -> codespaceName(m, p)
            p.startsWith("/user/codespaces") -> if (m == "POST") "createCodespace" else "listCodespaces"
            p.startsWith("/graphql") -> "graphql"
            else -> "$m ${p.take(40)}"
        }
        if (r.isEmpty()) return if (m == "GET") "getRepo" else "$m repo"
        return when (a) {
            "actions" -> when {
                last == "logs" -> "downloadJobLogs"
                last == "cancel" -> "cancelWorkflowRun"
                last == "rerun" -> "reRunWorkflow"
                last == "rerun-failed-jobs" -> "reRunFailedJobs"
                last == "artifacts" -> "listWorkflowRunArtifacts"
                last == "jobs" -> "listJobsForWorkflowRun"
                last == "dispatches" -> "createWorkflowDispatch"
                r.getOrNull(1) == "runs" && r.size == 2 -> "listWorkflowRuns"
                r.getOrNull(1) == "runs" -> "getWorkflowRun"
                r.getOrNull(1) == "artifacts" -> "downloadArtifact"
                else -> "actions"
            }
            "pulls" -> when {
                r.size == 1 -> if (m == "POST") "createPullRequest" else "listPullRequests"
                last == "merge" -> "mergePullRequest"
                last == "files" -> "listPullRequestFiles"
                last == "update-branch" -> "updatePullRequestBranch"
                last == "reviews" -> "createReview"
                m == "PATCH" -> "updatePullRequest"
                else -> "getPullRequest"
            }
            "contents" -> when (m) { "PUT" -> "createOrUpdateFile"; "DELETE" -> "deleteFile"; else -> "getContent" }
            "git" -> when (r.getOrNull(1)) {
                "trees" -> if (m == "POST") "createTree" else "getTree"
                "blobs" -> if (m == "POST") "createBlob" else "getBlob"
                "commits" -> if (m == "POST") "createCommit" else "getCommit"
                "refs" -> when (m) { "POST" -> "createRef"; "PATCH" -> "updateRef"; "DELETE" -> "deleteRef"; else -> "getRef" }
                "ref" -> "getRef"
                else -> "git"
            }
            "branches" -> if (r.size == 1) "listBranches" else "getBranch"
            "zipball" -> "downloadZipball"
            "commits" -> if (b == "check-runs" || last == "check-runs") "listCheckRuns" else if (r.size == 1) "listCommits" else "getCommit"
            "compare" -> "compareCommits"
            "releases" -> if (last == "latest") "getLatestRelease" else "listReleases"
            "pages" -> if (m == "POST") "createPagesSite" else "getPages"
            "issues" -> if (last == "comments") "createIssueComment" else "issues"
            "codespaces" -> if (m == "POST") "createCodespace" else "listCodespaces"
            else -> "$m $a"
        }
    }

    private fun codespaceName(m: String, p: String): String = when {
        p.endsWith("/start") -> "startCodespace"
        p.endsWith("/stop") -> "stopCodespace"
        m == "DELETE" -> "deleteCodespace"
        else -> "getCodespace"
    }
}
