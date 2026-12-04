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

    enum class Kind { STEP, TOOL, FILE, SHOT }
    /** MISSING (4 दिसंबर 2026) = फ़ाइल/चीज़ मौजूद नहीं (404) - असफलता नहीं, शांत रंग में "नई बनेगी" */
    enum class State { RUNNING, DONE, FAILED, MISSING }

    /** एक घटना. [id] बढ़ता नंबर (स्क्रीन पहचानती है क्या नया है); TOOL की [state] बाद में बदलती है */
    class Event(
        val id: Long, val kind: Kind, val title: String, val detail: String = "",
        @Volatile var state: State = State.DONE, val ref: Long = 0L, val at: Long = System.currentTimeMillis()
    )

    private val lock = Any()
    private val events = ArrayDeque<Event>()
    private var nextId = 1L
    private val think = StringBuilder()
    @Volatile var active = false
        private set
    /** "सोच रहा है…" अभी चल रही है (AI का जवाब आने तक) */
    @Volatile var thinking = false
        private set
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

    /** "🔍 फ़ाइल खोज रहा हूँ…" (लोकल, बिना API) */
    fun finding(name: String) = step("🔍 फ़ाइल खोज रहा हूँ… " + name.substringAfterLast('/'))

    /** कोडिंग का काम शुरू - पिछला लाइव दृश्य साफ़ */
    fun begin() = synchronized(lock) {
        if (!hooked) { hooked = true; CodeLive.listen(onWrite) }
        events.clear(); think.setLength(0); thinking = false; active = true
        apiCalls.set(0); localOps.set(0); changed()
    }

    /** काम खत्म: चलती औज़ार-लाइनें "पूरा हुआ" (बंद हुई), सोच का बॉक्स बंद */
    fun end() = synchronized(lock) {
        events.forEach { if (it.state == State.RUNNING) it.state = State.DONE }
        // 4 दिसंबर 2026: कितनी GitHub API कॉल लगीं (लक्ष्य: पढ़ने/खोजने में शून्य)
        if (active && (apiCalls.get() > 0 || localOps.get() > 0)) push(Kind.STEP, tally(), "", State.DONE, 0L)
        thinking = false; active = false; changed()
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
        push(Kind.TOOL, name, detail, State.RUNNING, 0L).id
    }

    /** [missing] = 404 (चीज़ मौजूद नहीं) - लाल "नहीं हुआ" नहीं, शांत "नहीं मिली" */
    fun toolEnd(id: Long, ok: Boolean, missing: Boolean = false) = synchronized(lock) {
        if (id == 0L) return@synchronized
        val e = events.lastOrNull { it.id == id } ?: return@synchronized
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

    fun thinkEnd() {
        synchronized(lock) {
            if (!thinking) return
            thinking = false
            changed()
        }
    }

    // ------------------------------------------------------------------ स्क्रीन के लिए
    data class View(
        val done: List<Event>, val current: Event?, val running: List<Event>, val files: List<Event>,
        val think: String, val thinking: Boolean, val active: Boolean,
        /** सारी घटनाएँ समय के क्रम में (ज़्यादा से ज़्यादा [MAX_EVENTS]) */
        val all: List<Event> = emptyList()
    )

    /** स्क्रीन का हाल: पूरे हुए कदम (सिमटे), अभी का कदम, चलते/हाल के औज़ार, फ़ाइलें, सोच */
    fun view(maxTools: Int = 3, maxFiles: Int = 6): View = synchronized(lock) {
        val steps = events.filter { it.kind == Kind.STEP || it.kind == Kind.SHOT }
        val cur = if (active) steps.lastOrNull() else null
        val done = if (cur != null) steps.dropLast(1) else steps
        val tools = events.filter { it.kind == Kind.TOOL }
        val running = (tools.filter { it.state == State.RUNNING } + tools.takeLast(1)).distinctBy { it.id }.takeLast(maxTools)
        val files = events.filter { it.kind == Kind.FILE }.distinctBy { it.detail + "|" + it.title }.takeLast(maxFiles)
        View(done, cur, running, files, think.toString(), thinking, active, events.toList())
    }

    /** एक घटना की लाइन (pure - JVM test) */
    fun label(e: Event): String = when (e.kind) {
        Kind.STEP -> "• " + e.title
        Kind.SHOT -> "📸 स्क्रीनशॉट बना: " + e.title
        Kind.TOOL -> when (e.state) {
            State.RUNNING -> "GitHub… " + e.title
            State.DONE -> "GitHub • " + e.title + " — पूरा हुआ"
            State.FAILED -> "GitHub • " + e.title + " — नहीं हुआ"
            State.MISSING -> "GitHub • " + e.title + " — " + if (e.title == "getContent") "फ़ाइल नहीं मिली, नई बनेगी" else "मौजूद नहीं (गलती नहीं)"
        }
        Kind.FILE -> if (e.title == HOW_NEW) "📄 फ़ाइल नहीं मिली, नई बनेगी: " + e.detail.substringAfterLast('/')
            else "फ़ाइल ${e.title}: " + e.detail.substringAfterLast('/')
    }

    /** शांत (गलती नहीं) लाइन? - स्क्रीन इसे धीमे नीले-धूसर रंग में दिखाती है, लाल में नहीं */
    fun calm(e: Event): Boolean = e.state == State.MISSING || (e.kind == Kind.FILE && e.title == HOW_NEW)

    fun clear() = synchronized(lock) { events.clear(); think.setLength(0); thinking = false; active = false; nextId = 1L; changed() }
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
}
