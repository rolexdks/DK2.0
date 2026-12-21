package com.dk.assistant

import com.dk.assistant.Seven.Agent
import org.json.JSONObject

/** एजेंटों की AI - हर कॉल में उस एजेंट का अपना छोटा system prompt (कोडिंग एजेंट की अपनी API key से) */
interface TeamAi {
    suspend fun ask(agent: Agent, system: String, msgs: List<Pair<String, String>>): String
    /** user की फ़ोटो/वीडियो के साथ (मॉडल न देख सके तो बिना - लिखा विवरण फिर भी जाता है) */
    suspend fun askMedia(agent: Agent, system: String, msgs: List<Pair<String, String>>, media: List<CoderMedia>): String = ask(agent, system, msgs)
    /** एक request में यह मॉडल कितने अक्षर पढ़ सकता है - सब एजेंट इसी हिसाब से पूरी फ़ाइलें / पूरे log भेजते हैं */
    val budget: Int get() = CoderContext.DEFAULT_BUDGET
}

/** काम की फ़ाइलें: GitHub मोड = चुना रिपो/branch, नॉर्मल मोड = user के भेजे कोड + नई फ़ाइलें (फ़ोन की memory में) */
interface TeamFiles {
    suspend fun list(): List<String>
    /** अभी की हालत (लागू हो चुके बदलाव समेत). null = फ़ाइल नहीं */
    suspend fun read(path: String): String?
    /** काम शुरू होने से पहले की हालत */
    suspend fun original(path: String): String?
    suspend fun stage(path: String, content: String?)
    fun staged(): Map<String, String?>
    /** पूरा workspace (नाम-जाँच के लिए): path -> content, बदलाव समेत. null = नहीं दे सकते */
    suspend fun all(): Map<String, String>? = null
    /** snapshot में न आई (binary/बड़ी) फ़ाइलों के path - resource जाँच के लिए */
    suspend fun skippedPaths(): Set<String> = emptySet()
    /** all() पूरा रिपो है (GitHub मोड)? false = user की भेजी कुछ फ़ाइलें */
    val whole: Boolean get() = false
    /** v4.4: पूरे काम का हिसाब base branch (main) से - पहले के push/पिछली बार चला काम भी. "" = नहीं दे सकते */
    suspend fun footprint(): String = ""
    /** v4.4: build log की जड़ = इसी काम ने हटाई/आधी की फ़ाइल -> main से हूबहू वापस (staged). लौटाता है क्या वापस आया */
    suspend fun restoreDamaged(log: String): List<CodeGuard.Damage> = emptyList()
}

/** टेस्ट/बिल्ड का नतीजा. ok = null: नतीजा देख नहीं पाए (जैसे token में Actions की इजाज़त नहीं) */
data class TeamTest(val ok: Boolean?, val log: String, val url: String = "", val note: String = "", val stage: String = "") {
    companion object {
        /** PR से पहले, सिर्फ़ branch पर चला build (पास हो तभी PR) */
        const val BRANCH = "branch"
        /** PR का अपना चेक */
        const val PR = "pr"
    }
}

/** गिट एजेंट के हाथ (सिर्फ़ GitHub मोड) */
interface TeamGit {
    /** 8 दिसंबर 2026 (किफ़ायती मोड): काम शुरू होते ही Codespace गरम (इंतज़ार नहीं) ताकि push पर ठंडा शुरू न हो */
    suspend fun prewarm(onStep: (String) -> Unit) {}
    /** काम शुरू होने से पहले: backup branch (backup/dk-तारीख-समय) */
    suspend fun backup(task: String): String
    /** main से नई काम की branch (main पर कभी सीधे नहीं) */
    suspend fun branch(task: String): String
    /** बदलाव उसी branch पर push + (टेस्ट चलाने के लिए) draft PR + GitHub Actions का नतीजा */
    suspend fun pushAndTest(commit: String, title: String, summary: String, rootCause: String, onStep: (String) -> Unit): TeamTest
    /** टेस्ट पास: PR को review के लिए तैयार (draft हटाओ). merge कभी नहीं - वह सिर्फ़ user की मंज़ूरी से */
    suspend fun ready(): String
    val prUrl: String
    /** branch पर build पास होने के बाद PR खोलो (पहले नहीं). @return PR url, "" = नहीं बना (वजह prNote में) */
    suspend fun openPr(): String = prUrl
    /** PR क्यों नहीं बना / किस हाल में है */
    val prNote: String get() = ""
    /** 📒 काम-कॉपी (markdown) PR के विवरण में रखो - PR अभी न बना हो तो PR बनते ही उसमें */
    suspend fun saveNote(markdown: String) {}
    /** पहले से खुले PR का विवरण (उसमें पिछली काम-कॉपी). "" = PR नहीं / पढ़ नहीं पाया */
    suspend fun loadNote(): String = ""
    /** 2 दिसंबर 2026: काम-सूची वाला खुला GitHub Issue (निशान [IssueTasks.marker]) का विवरण. "" = नहीं */
    suspend fun issueLoad(key: String): String = ""
    /** काम-सूची Issue बनाओ/बदलो. @return Issue का link ("" = नहीं बना) */
    suspend fun issueSave(key: String, title: String, body: String, close: Boolean): String = ""
}

/**
 * 7 एजेंट, तय क्रम में. नया फ़ीचर: मैनेजर → गिट → प्लानर → (कोडर → रिव्यूअर → लागू)×कदम → टेस्टर → (डिबगर → प्लानर → …)* → गिट PR → रिपोर्ट.
 * बग: मैनेजर → गिट → डिबगर (जड़) → प्लानर (न्यूनतम सुधार) → कोडर/रिव्यूअर → टेस्टर → …
 * git = null → नॉर्मल मोड (गिट एजेंट बंद; बाकी क्रम वही).
 */
class SevenTeam(
    private val ai: TeamAi,
    private val files: TeamFiles,
    private val git: TeamGit?,
    /** true = पूरी टीम (मैनेजर की समझ/spec, नक्शा+खोज, जगह-जाँच, रिव्यूअर की परफॉरमेंस जाँच, टेस्टर की QA). false = पुराना छोटा क्रम जैसा का तैसा */
    private val full: Boolean = false,
    /** नवंबर 2026: काम ख़त्म = समझाने वाला असली diff पढ़कर AI से समझाए (क्या, क्यों, कैसे चलेगा, बग कहाँ था, कैसे जाँचें). false = सिर्फ़ पक्का ढाँचा */
    private val aiResult: Boolean = false,
    /** नवंबर 2026 (मालिक: "बहुत स्लो"): true = छोटे साफ़ बदलाव का अलग AI रिव्यू नहीं + AI सारांश 10 मिनट में एक बार ([CoderSpeed]). false = पुराना जैसा का तैसा */
    private val fast: Boolean = false,
    /** 6 दिसंबर 2026 (मालिक): इंटरनेट खोज - सिर्फ़ मालिक के लॉगिन पर ([com.dk.assistant.backend.OwnerWeb]). null = औज़ार दिखता ही नहीं, पहले जैसा */
    private val web: AgentWeb.Searcher? = null,
    ev: (Agent, String) -> Unit
) {
    private val sink = ev

    /** इस काम में कितनी इंटरनेट खोज हुईं (ज़्यादा से ज़्यादा [AgentWeb.MAX_PER_TASK]) */
    private var webUsed = 0
    /** prompt में खोज के नियम - सिर्फ़ जब [web] हो और खोज बची हों */
    private fun webRule(): String = if (web != null && webUsed < AgentWeb.MAX_PER_TASK) AgentWeb.rules(AgentWeb.MAX_PER_TASK - webUsed) else ""
    /** जवाब खोज की माँग है ({"web":…}) = खोज करके नतीजा (छोटा, "सिर्फ़ जानकारी" के घेरे में). माँग नहीं / [web] नहीं = null */
    private suspend fun webLookup(a: Agent, reply: String): String? {
        val w = web ?: return null
        val ask = AgentWeb.ask(reply) ?: return null
        if (webUsed >= AgentWeb.MAX_PER_TASK) return AgentWeb.noMore()
        webUsed++
        ev(a, "इंटरनेट पर देख रहा हूँ (${ask.mode}): " + ask.query.ifBlank { ask.url }.take(120))
        return try { w.search(ask) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { AgentWeb.failed(e.javaClass.simpleName) }
    }
    private fun ev(a: Agent, t: String) { memory.event(a.name, t); sink(a, t) }

    /**
     * नवंबर 2026 (मालिक: "मैनेजर पूरी बात याद रखेगा और सबको एक सारांश में समझा देगा"): पूरी टीम की साझा याददाश्त.
     * पहले हर एजेंट को सिर्फ़ उसका हिस्सा मिलता था (कोडर को कदम, रिव्यूअर को diff) - बाकी बात (user के असली शब्द, पिछली
     * गलतियाँ, CI ने क्या पकड़ा) उसे पता नहीं होती थी. अब हर AI कॉल में मैनेजर की यह कॉपी जाती है ([teamBrief]).
     */
    val memory = TeamMemory()
    val clock = CoderSpeed.Clock()

    /** यह ज़िम्मेदारी अभी स्क्रीन पर किस सदस्य के नाम से दिखे (7 + समझाने वाला) */
    fun shownAs(a: Agent): Seven.Member = a.member
    /** हर राउंड की जड़ (रुकना पड़े तो user को "क्या-क्या आज़माया") */
    private val tried = mutableListOf<String>()
    /** CI (Kotlin compiler) ने जो नाम "Unresolved reference" बताए + वे किस repo-class पर थे - अगले fix में वही/नया गढ़ा नाम पक्का रुके */
    private var ciProven = SevenSymbols.Proven()
    /**
     * report = पूरी तकनीकी रिपोर्ट (डिबग लॉग / PR के लिए).
     * short = यूज़र को दिखने वाली छोटी रिपोर्ट: हुआ/नहीं, API चली/नहीं, वजह, हल (ShortReport). खाली = report ही दिखाओ.
     */
    data class Outcome(val report: String, val files: Map<String, String?>, val testOk: Boolean?, val mode: Seven.Mode,
                       val answerOnly: Boolean = false, val short: String = "",
                       /** नवंबर 2026: merge से पहले चैट में पूरा ब्योरा ([MergeBrief]) - क्या कहा था, क्या बदला, कैसे चलेगा */
                       val brief: String = "")

    /** "आगे करो": पिछली बार टीम कहाँ तक पहुँची थी (null = नया काम) */
    var resumeFrom: TeamProgress? = null
    /** हर पड़ाव पर टीम की याद (ऐप इसे फ़ोन में रखती है) */
    var onProgress: ((TeamProgress) -> Unit)? = null
    private var prog = TeamProgress()
    private fun save(f: (TeamProgress) -> TeamProgress) {
        prog = f(prog).copy(changes = LinkedHashMap(changes), backup = backup, qaOk = qaOk,
            commit = commitMsg?.first.orEmpty(), title = commitMsg?.second.orEmpty())
        try { onProgress?.invoke(prog) } catch (e: Exception) { warn("प्रगति सेव", e) }
    }

    val mode get() = if (git != null) Seven.Mode.GITHUB else Seven.Mode.NORMAL
    private val changes = linkedMapOf<String, String>()
    private val bugs = mutableListOf<Seven.Bug>()
    private var backup = ""
    private var lastBlock = ""
    private var task = ""
    private var brief = ""
    private var acceptance = listOf<String>()
    private var passNote = ""
    private var lastTest: TeamTest? = null
    private var noCi = false
    private var commitMsg: Pair<String, String>? = null
    // 11-एजेंट
    private var spec = ""
    private var notTouch = listOf<String>()
    private var area = listOf<String>()
    private var repoMap: String? = null
    private var qaOk = false
    private var qaRounds = 0
    private val qaMiss = mutableListOf<String>()
    private var qaFix = ""
    private var qaChecks = listOf<String>()
    private val perfNotes = mutableListOf<String>()
    /** user की भेजी फ़ोटो/वीडियो (प्रॉम्प्ट इंजीनियर, प्लानर, डिबगर, QA इन्हें खुद देखते हैं) */
    var media: List<CoderMedia> = emptyList()
    /** फ़ोटो/वीडियो में क्या दिखा - लिखा हुआ, हर एजेंट को */
    private var mediaNotes = ""
    /** 📒 काम-कॉपी: क्या पढ़ा (फ़ाइल में क्या है), क्या हुआ, क्या बाकी - PR के विवरण में; अगले राउंड बार-बार वही कोड नहीं पढ़ते */
    val note = WorkNote()
    private var noteSaved = ""
    /** 8 दिसंबर 2026 (मालिक: "तेज़, सस्ता (कम टोकन)"): किफ़ायती मोड ([SevenRunner] Settings से भरता है). false = पुराना रास्ता जैसा का तैसा */
    var eco = false
    /** हर AI कॉल का हिसाब: कौन-सा एजेंट, कितना भेजा, सबसे बड़ा हिस्सा, असली usage - काम के अंत में तालिका */
    val callLog = CallLog()
    /** कोडर की छोटी याद (पढ़ी फ़ाइलें, बदला, fail) - ऐप फ़ोन पर रखती है ("आगे करो" पर वापस) */
    var onMem: ((String) -> Unit)? = null
    /** पिछली बार की कोडर-याद (आगे करो) */
    var memFrom = ""
    private val memRead = linkedMapOf<String, String>()
    private val memFail = mutableListOf<String>()
    private fun saveMem() {
        if (!eco) return
        val m = CoderEco.memoryText(memRead, changes.mapValues { it.value }, memFail)
        try { onMem?.invoke(m) } catch (e: Exception) { warn("कोडर-याद सेव", e) }
    }

    /** काम-कॉपी PR में लिखो (बदली हो तभी). गलती हो तो काम नहीं रुकता */
    private suspend fun pushNote() {
        val g = git ?: return
        val md = note.markdown()
        if (md == noteSaved) return
        try { g.saveNote(md); noteSaved = md } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { warn("काम-कॉपी सेव", e) }
    }

    /** प्लानर/डिबगर के लिए काम-कॉपी (नोट वाली फ़ाइलें बदली हैं या नहीं - अभी की content से) */
    private suspend fun notePrompt(): String {
        if (note.isEmpty) return ""
        val cur = note.files.keys.associateWith { p -> try { files.read(p) } catch (_: Exception) { null } }
        return note.forPrompt(cur)
    }

    // ---- पढ़ने की क्षमता: मॉडल जितना पढ़ सकता है उसी हिसाब से (पहले हर मॉडल पर एक जैसी छोटी सीमा थी)
    private val big get() = CoderEco.budget(ai.budget, eco).coerceAtLeast(CoderContext.MIN_BUDGET)
    /** एक फ़ाइल इतनी तक पूरी (बड़े मॉडल पर पूरी बड़ी फ़ाइल) */
    private val fileChars get() = maxOf(FILE_CHARS, big / 4)
    /**
     * नवंबर 2026 (मालिक: "coding agent slow"): एक बार में पढ़ने/खोजने की सीमा [CoderSpeed.LEAN_BUDGET] तक. पहले Gemini पर
     * 5 लाख अक्षर के हिसाब से प्लानर 3 लाख, डिबगर 2.5 लाख एक साथ पढ़ते थे = हर जवाब धीमा + हर-मिनट वाली limit (429) जल्दी.
     * एक पूरी फ़ाइल ([fileChars]) पहले जितनी ही - कोडर को फ़ाइल कभी अधूरी नहीं मिलती.
     */
    private val lean get() = CoderSpeed.lean(big)
    private val readBudget get() = maxOf(READ_BUDGET, lean * 6 / 10)
    private val listMax get() = maxOf(LIST_MAX, 2_000)
    private val mapChars get() = maxOf(24_000, lean / 8)
    /** पुराने पढ़े नतीजे कितने बड़े तक वैसे ही रहें */
    private fun compactOld(msgs: MutableList<Pair<String, String>>) =
        if (eco) CoderEco.compact(msgs)   // 8 दिसंबर 2026: आख़िरी 4 पूरे; पुराने बड़े नतीजे + AI के पुराने लंबे जवाब = code से बना एक-लाइन सार
        else SevenDebug.compact(msgs, keepLast = if (big >= 300_000) 6 else 4, bigChars = maxOf(3_000, big / 60))   // 21 दिसंबर: छोटा अनुरोध = तेज़ जवाब

    /** हर एजेंट की AI कॉल: टीम के नियम (सावधानी, पूरा पढ़ना, पूरा समझाकर आगे देना) + फ़ोटो/वीडियो का विवरण; देखने वाले एजेंटों को असली फ़ोटो भी */
    /** 13 नवंबर 2026 (मालिक: "सिंगल एजेंट फ़ोटो / वीडियो देखकर काम करे और समझाए"): सिंगल कोडर और समझाने वाला भी असली फ़ोटो / frame देखें */
    private fun seesMedia(a: Agent) = a in SEES_MEDIA || a == Agent.CODER || a == Agent.EXPLAINER

    private suspend fun aiAsk(a: Agent, system: String, msgs: List<Pair<String, String>>): String {
        val tb = teamBrief()
        val rules = if (a == Agent.CODER) "" else Seven.Prompts.RULES
        val mediaPart = if (mediaNotes.isNotBlank()) "\n\nUSER'S PHOTOS / VIDEO - what the prompt engineer saw in them (the user attached them to this task):\n$mediaNotes" else ""
        val briefPart = if (tb.isNotBlank()) "\n\n" + TeamMemory.HEADER + tb else ""
        val base = system + if (eco && a == Agent.CODER) CoderEco.SYSTEM_NOTE else ""
        // 8 दिसंबर 2026 (किफ़ायती मोड, cache के लायक): सिस्टम हर कॉल में एक जैसा; बदलने वाला TEAM BRIEF सिस्टम में नहीं, आख़िरी संदेश के साथ
        val sys = base + "\n\n" + rules + mediaPart + if (eco) "" else briefPart
        val send = if (eco && briefPart.isNotEmpty()) withBrief(msgs, briefPart) else msgs
        // 8 दिसंबर 2026 (किफ़ायती मोड): कोडर की कुल AI कॉल की सीमा - पहुँचते ही रुककर बताता है कहाँ तक हुआ
        if (eco && a == Agent.CODER && callLog.rows.count { it.agent == shownAs(Agent.CODER).hi } >= CoderEco.MAX_CALLS) throw CallCap()
        // 8 दिसंबर 2026 (मालिक: "असली गिनती"): हर हिस्से का साइज़
        val parts = ArrayList<Pair<String, Int>>()
        parts.add("सिस्टम" to base.length); parts.add("नियम" to rules.length); parts.add("फ़ोटो विवरण" to mediaPart.length); parts.add("TEAM BRIEF" to briefPart.length)
        msgs.forEachIndexed { i, (_, t) -> parts.add((if (i == 0) "पहला संदेश (" + CoderUsage.label(t) + ")" else CoderUsage.label(t)) to t.length) }
        val total = sys.length + send.sumOf { it.second.length }
        val old = msgs.drop(1).dropLast(1)
        DKLog.d("TokAudit call#${callLog.calls + 1} ${shownAs(a).hi}: system=${base.length} rules=${rules.length} media=${mediaPart.length} brief=${briefPart.length} " +
            "first=${msgs.firstOrNull()?.second?.length ?: 0} old=${old.size}msg/${old.sumOf { it.second.length }} last=${if (msgs.size > 1) msgs.last().second.length else 0} total=$total (≈${total / 3} tok)")
        val seq0 = CoderUsage.seq
        val t0 = clock.start()
        clock.sent(total)   // 2 दिसंबर 2026: कितना भेजा (≈ टोकन) - रिपोर्ट के लिए
        try {
            return if (media.isNotEmpty() && seesMedia(a)) ai.askMedia(a, sys, send, media) else ai.ask(a, sys, send)
        } finally {
            callLog.add(shownAs(a).hi, total, parts, if (CoderUsage.seq != seq0) CoderUsage.last else null)
            CoderSpeed.slowNote(shownAs(a).hi, clock.done(t0, shownAs(a).hi), total)?.let { sink(a, it) }   // सिर्फ़ स्क्रीन पर, टीम की याद में नहीं
        }
    }

    /** किफ़ायती मोड: TEAM BRIEF भेजी जाने वाली कॉपी के आख़िरी user संदेश के साथ (इतिहास में नहीं - अगली कॉल का prefix वही रहता है) */
    private fun withBrief(msgs: List<Pair<String, String>>, brief: String): List<Pair<String, String>> {
        if (msgs.isEmpty()) return listOf("user" to brief.trim())
        val l = msgs.last()
        return if (l.first == "user") msgs.dropLast(1) + (l.first to l.second + brief) else msgs + ("user" to brief.trim())
    }

    /** किफ़ायती मोड में कोडर की कॉल-सीमा पूरी */
    class CallCap : Exception("AI कॉल की सीमा (${CoderEco.MAX_CALLS}) पूरी")

    /**
     * मैनेजर की कॉपी हर एजेंट के लिए: छोटी हो तो पूरी; बड़ी हो तो मैनेजर (AI) एक बार छोटा सारांश लिखता है (याददाश्त बदले तभी
     * दोबारा), AI न लिख पाए तो पक्का छोटा रूप. user के अपने शब्द कभी गायब नहीं.
     */
    private fun teamBrief(): String {
        if (memory.isEmpty) return ""
        val max = TeamMemory.maxFor(big)
        val full = memory.full()
        if (full.length <= max) return full
        // 2 दिसंबर 2026 (मालिक नियम 4: "पूरा इतिहास नहीं, छोटा सार"): सार कोड से ही बनता है, सार के लिए अलग AI कॉल नहीं
        clock.briefSkipped(); return memory.short(max)
    }

    companion object {
        const val FILE_CHARS = 40_000          // एक फ़ाइल इससे बड़ी = anchor के आस-पास का हिस्सा
        const val READ_BUDGET = 150_000        // एक बार में इतना पढ़ें
        const val LIST_MAX = 800
        /** v3.6: प्रॉम्प्ट इंजीनियर का नक्शा (प्लानर/डिबगर को पूरा वाला ही) */
        const val PROMPT_MAP_CHARS = 30_000
        /** v5.1: समझाने वाले के खोज/पढ़ने के चक्कर */
        const val EXPLAIN_ROUNDS = 6      // नवंबर 2026 (तेज़): पहले 10 - हर चक्कर पूरी बातचीत दोबारा भेजता था
        /** गिट: रिपो में GitHub Actions का कोई workflow नहीं */
        const val NO_CI = "NO_CI"
        /** audit K3: ड्राई-रन का जवाब नहीं मिला - टेस्ट हुआ ही नहीं (पहले इसे "पास" मान लिया जाता था) */
        const val DRY_RUN_MISSING = "syntax जाँच पास, पर टेस्टर (AI ड्राई-रन) का जवाब 2 बार माँगने पर भी नहीं मिला — code बदला गया है लेकिन जाँचा नहीं गया। \"आगे करो\" से दोबारा जाँच करवाएँ या खुद चलाकर देखें।"
        /** ये एजेंट user की फ़ोटो/वीडियो खुद देखते हैं (बाकी को लिखा विवरण) */
        val SEES_MEDIA = setOf(Agent.PROMPT, Agent.PLANNER, Agent.DEBUGGER, Agent.QA)
        /** run() में मैनेजर ने कहा: यह रिपो/PR का सवाल है - जाँचकर्ता जवाब दे */
        const val STATUS_ASK = "\u0000STATUS_ASK"
    }

    // ------------------------------------------------------------------ समझ (मैनेजर + प्रॉम्प्ट इंजीनियर) - code छूने से पहले
    /**
     * मैनेजर काम का प्रकार पहचाने, प्रॉम्प्ट इंजीनियर user की बात को साफ़ spec में बदले (नक्शा + खोज से जगह ढूँढकर).
     * यहाँ कोई branch / बदलाव नहीं. नतीजा user को दिखाकर "हाँ" का इंतज़ार - फिर run(task, समझ).
     */
    suspend fun understand(userTask: String): SevenPlus.Understanding {
        task = userTask
        memory.userWords = userTask
        if (media.isNotEmpty()) seeMedia()
        ev(Agent.MANAGER, "काम समझ रहा हूँ…")
        val fileList = files.list()
        // 2 दिसंबर 2026 (मालिक नियम 2: "एक जैसे सवाल का पहले से सेव जवाब"): वही सवाल, वही रिपो/फ़ाइलें = सेव जवाब, कोई AI कॉल नहीं
        val askKey = AnswerCache.key(git?.let { "gh" } ?: "files", fileList.size.toString() + ":" + fileList.hashCode(), task)
        if (media.isEmpty()) AnswerCache.get(askKey)?.let { saved ->
            clock.saved("सेव जवाब")
            ev(Agent.MANAGER, "यही सवाल पहले पूछा था — सेव जवाब दे रहा हूँ (कोई AI कॉल नहीं)")
            return SevenPlus.Understanding(Seven.Kind.QUESTION, "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), saved, mediaNotes = mediaNotes)
        }
        // 2 दिसंबर 2026 (मालिक: "ऑडिट code से, AI सिर्फ़ सार"): सिर्फ़ ऑडिट माँगा = पूरी जाँच code से ([CodeAudit]), AI की एक ही कॉल (सार)
        if (media.isEmpty() && CodeAudit.asks(task)) return audit(askKey)
        val m = askJson(Agent.MANAGER, "USER REQUEST:\n$task\n" + (if (media.isNotEmpty()) CoderMedia.describe(media) + "\n" else "") +
            "\nMODE: $mode\nFILES IN WORKSPACE (${fileList.size}):\n" + digest(fileList))
        var kind = Seven.kindOf(m?.optString("kind"), task)
        // v5.1: "जांच करो / समझाओ" और कुछ बदलना नहीं = सवाल (समझाने वाला), बदलाव नहीं
        if ((kind == Seven.Kind.FEATURE || kind == Seven.Kind.BUG) && Seven.explainOnly(task)) {
            ev(Agent.MANAGER, "आपने सिर्फ़ समझाने/जाँचने को कहा है, कुछ बदलने को नहीं → कोड नहीं बदलेगा")
            kind = Seven.Kind.QUESTION
        }
        val brief0 = m?.optString("brief").orEmpty().trim()
        val acc0 = Seven.strings(m?.optJSONArray("acceptance"))
        if (kind == Seven.Kind.STATUS) {
            ev(Agent.MANAGER, "यह रिपो / PR / काम की हालत का सवाल है → ${Seven.INSPECTOR_HI} को सौंप रहा हूँ (वह GitHub खुद जाँचकर बताएगा)")
            return SevenPlus.Understanding(kind, brief0, "", "", emptyList(), emptyList(), emptyList(), emptyList(), mediaNotes = mediaNotes)
        }
        if (kind == Seven.Kind.QUESTION) {
            // सवाल = जवाब सिर्फ़ मैनेजर देता है और वहीं रुकता है (कोई branch / बदलाव / मंज़ूरी नहीं)
            var ans = m?.optString("answer").orEmpty().trim()
            if (ans.isBlank()) ans = askJson(Agent.MANAGER, "USER QUESTION:\n$task\n\nThis is a question (kind=question). Reply ONLY JSON {\"kind\":\"question\",\"answer\":\"simple Hindi answer\"}\n" +
                "FILES IN WORKSPACE (${fileList.size}):\n" + digest(fileList))?.optString("answer").orEmpty().trim()
            // v5.1 (मालिक: "कोडिंग एजेंट सवाल का जवाब अच्छे से नहीं देता"): मैनेजर काम समझाने वाले को सौंपता है - वह असली कोड पढ़कर गहराई से समझाता है
            val deep = explain(task, ans, Seven.handoff(m))
            if (deep != null && media.isEmpty()) AnswerCache.put(askKey, deep)
            if (deep != null) return SevenPlus.Understanding(kind, brief0, "", "", emptyList(), emptyList(), emptyList(), emptyList(), deep, mediaNotes = mediaNotes)
            ev(Agent.MANAGER, "यह सवाल है — जवाब मैं (मैनेजर) दे रहा हूँ, कोड नहीं बदलेगा")
            return SevenPlus.Understanding(kind, brief0, "", "", emptyList(), emptyList(), emptyList(), emptyList(), ans.ifBlank { Seven.NO_ANSWER_HI }, mediaNotes = mediaNotes)
        }
        val k = kind
        // v3.6 (owner: "मैनेजर समझाता नहीं"): काम के साथ पूछे सवालों का जवाब पहले - तुरंत दिखे (प्रॉम्प्ट इंजीनियर का इंतज़ार नहीं)
        val reply0 = m?.optString("reply").orEmpty().trim()
        if (reply0.isNotBlank()) ev(Agent.MANAGER, "आपके सवालों का जवाब:\n$reply0")
        // v5.1: काम के साथ "समझाओ" भी कहा = पहले समझाने वाला असली कोड से समझाए, फिर काम
        if (Seven.wantsExplain(task)) explain(task, reply0, Seven.handoff(m))?.let { ev(Agent.EXPLAINER, "समझ (असली कोड से):\n$it") }
        // 2 दिसंबर 2026 (मालिक: "छोटे साफ़ काम पर AI कम"): मैनेजर ने छोटे साफ़ काम की पूरी समझ (असली फ़ाइल समेत) दे दी = प्रॉम्प्ट इंजीनियर के चक्कर नहीं
        if (media.isEmpty() && !Seven.wantsExplain(task) && CallSaver.fastSpec(m, fileList)) {
            clock.saved("प्रॉम्प्ट इंजीनियर (छोटा साफ़ काम)")
            ev(Agent.MANAGER, "छोटा और साफ़ काम — समझ सीधे तैयार (प्रॉम्प्ट इंजीनियर की अलग कॉल नहीं) — आपकी मंज़ूरी का इंतज़ार")
            return SevenPlus.Understanding.parse(m, k, brief0, acc0).copy(mediaNotes = mediaNotes, reply = reply0)
        }
        ev(Agent.MANAGER, if (k == Seven.Kind.BUG) "यह बग ठीक करने का काम लगता है → पहले मैं आपकी बात साफ़ काम (spec) में बदलूँगा, फिर प्लानर जड़ ढूँढकर लिखेगा"
            else "यह नया फ़ीचर/बदलाव लगता है → पहले मैं साफ़ करूँगा कि ठीक-ठीक क्या और कहाँ, फिर प्लानर")
        ev(Agent.PROMPT, "आपकी बात को साफ़ काम में बदल रहा हूँ — रिपो का नक्शा देखकर जगह भी ढूँढ रहा हूँ…")
        val ws = try { workspace() } catch (_: Exception) { emptyMap() }
        val msgs = mutableListOf("user" to ("USER REQUEST (user's own words):\n$task\n" + (if (media.isNotEmpty()) CoderMedia.describe(media) + "\n" else "") +
            "\nMANAGER: kind=${k.name.lowercase()}" +
            (if (brief0.isNotBlank()) "; brief=$brief0" else "") + "\nMODE: $mode\n" +
            // v3.6: प्रॉम्प्ट इंजीनियर को छोटा नक्शा (पहले ~1 लाख+ अक्षर हर चक्कर = धीमे नेटवर्क पर मिनटों अटका) - ज़रूरत हो तो वह खोज/पढ़ लेता है
            ((if (eco) ecoPlaces(ws, task + "\n" + brief0, fileList) else null) ?:
            ("REPO MAP (file: classes / functions / ids):\n" + SevenPlus.RepoMap.build(ws, maxOf(PROMPT_MAP_CHARS, mapChars)) + "\nFILE LIST (${fileList.size}):\n" + fileList.take(listMax).joinToString("\n")))))
        for (round in 0..4) {
            if (round > 0) ev(Agent.PROMPT, "जवाब तैयार कर रहा हूँ… (चक्कर ${round + 1}/5)")
            val reply = aiAsk(Agent.PROMPT, Seven.Prompts.PROMPT, msgs)
            if (eco && round == 0) dropFullList(msgs, fileList)
            val terms = SevenPlus.RepoSearch.terms(reply)
            val reads = Seven.planReads(reply)
            if (round < 4 && terms != null) {
                ev(Agent.PROMPT, "रिपो में खोज रहा हूँ: " + terms.joinToString())
                msgs.add("model" to reply); msgs.add("user" to SevenPlus.RepoSearch.search(ws, terms) + "\nNow reply with the JSON, or search/read more.")
                continue
            }
            if (round < 4 && reads != null) {
                ev(Agent.PROMPT, "पढ़ रहा हूँ: " + reads.joinToString())
                msgs.add("model" to reply); msgs.add("user" to readFiles(reads) + "\nNow reply with the JSON, or search/read more.")
                continue
            }
            val o = Seven.json(reply)
            if (o != null && (o.has("understood") || o.has("spec"))) {
                val u = SevenPlus.Understanding.parse(o, k, brief0, acc0).copy(mediaNotes = mediaNotes, reply = reply0)
                ev(Agent.PROMPT, if (u.needsAnswer) "कुछ बातें साफ़ नहीं — आपसे पूछ रहा हूँ" else "समझ तैयार — आपकी मंज़ूरी का इंतज़ार")
                return u
            }
            msgs.add("model" to reply); msgs.add("user" to "Reply ONLY the JSON {\"understood\":…,\"spec\":…,\"acceptance\":[…],\"not_touch\":[…],\"area\":[…],\"questions\":[…]}")
        }
        ev(Agent.PROMPT, "पूरा spec नहीं बना — मैनेजर की समझ दिखा रहा हूँ")
        return SevenPlus.Understanding(k, brief0, brief0.ifBlank { task.take(WorkNote.TASK_MAX) }, brief0, acc0, emptyList(), emptyList(), emptyList(), mediaNotes = mediaNotes, reply = reply0)
    }

    /** किफ़ायती मोड: पूरा नक्शा/पूरी सूची सिर्फ़ पहले चक्कर में - फिर पहले संदेश से हटाकर छोटी सूची (चक्करों में बार-बार नहीं) */
    private fun dropFullList(msgs: MutableList<Pair<String, String>>, fileList: List<String>) {
        val t = msgs.firstOrNull()?.second ?: return
        val at = t.indexOf("REPO MAP (file: classes")
        if (at < 0 || t.contains("MAP OF THESE FILES")) return
        msgs[0] = "user" to (t.substring(0, at) + "(The full repo map and file list were shown in round 1 and are removed now to save space - search or read what you need.)\n" +
            "ALL FILES (${fileList.size}, short form):\n" + digest(fileList))
    }

    private suspend fun audit(askKey: String): SevenPlus.Understanding {
        ev(Agent.MANAGER, "🧾 ऑडिट: पूरा रिपो code से जाँच रहा हूँ (keys, tests, dead code, बड़ी फ़ाइलें, dependencies)…")
        val w = try { ws() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyMap() }
        val rep = CodeAudit.run(w, ProjectKind.detect(w.keys))
        clock.saved("ऑडिट (code से)")
        val sum = try { aiAsk(Agent.MANAGER, "You summarise an exact, code-computed audit for the owner in simple Hindi. Never invent findings.", listOf("user" to CodeAudit.summaryAsk(task, rep.text))).trim() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { warn("ऑडिट का सार", e); "" }
        val ans = (if (sum.isNotBlank() && !sum.startsWith("{")) "🧠 सार:\n$sum\n\n" else "") + rep.text
        AnswerCache.put(askKey, ans)
        return SevenPlus.Understanding(Seven.Kind.QUESTION, "", "", "", emptyList(), emptyList(), emptyList(), emptyList(), ans, mediaNotes = mediaNotes)
    }

    /**
     * v5.1: समझाने वाला - मैनेजर का सौंपा सवाल / "समझाओ" / "जांच करो"। असली कोड खोजता-पढ़ता है, फिर आसान हिंदी में
     * गहरा, step-by-step जवाब (फ़ाइल: function के साथ)। कोड कभी नहीं बदलता। AI न चले = null (मैनेजर का छोटा जवाब बचता है)।
     */
    private suspend fun explain(question: String, quick: String, handoff: String = ""): String? {
        ev(Agent.MANAGER, "यह समझाने का काम है → ${Agent.EXPLAINER.icon} ${Agent.EXPLAINER.hi} को सौंपा (असली कोड पढ़कर गहराई से समझाएगा, कोड नहीं बदलेगा)" +
            if (handoff.isNotBlank()) "\nमैंने सवाल ऐसे समझा:\n$handoff" else "")
        ev(Agent.EXPLAINER, "असली कोड ढूँढ रहा हूँ…")
        return try {
            val ws = try { workspace() } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; emptyMap() }
            val fileList = files.list()
            val msgs = mutableListOf("user" to ("OWNER'S QUESTION (his own words):\n$question\n" +
                (if (handoff.isNotBlank()) "\nMANAGER'S HANDOFF (the manager understood the question - explain EVERY point below, step by step, in full detail):\n$handoff\n" else "") +
                (if (quick.isNotBlank()) "\nMANAGER'S QUICK NOTE (may be incomplete - verify in the code):\n$quick\n" else "") +
                (if (mediaNotes.isNotBlank()) "\nPHOTO/VIDEO NOTES:\n$mediaNotes\n" else "") +
                "\n" + ((if (eco) ecoPlaces(ws, question + "\n" + handoff, fileList) else null) ?:
                ("REPO MAP (file: classes / functions / ids):\n" + SevenPlus.RepoMap.build(ws, maxOf(PROMPT_MAP_CHARS, mapChars)) +
                "\nFILE LIST (${fileList.size}):\n" + fileList.take(listMax).joinToString("\n")))))
            for (round in 0 until EXPLAIN_ROUNDS) {
                if (round > 0) ev(Agent.EXPLAINER, "पढ़ रहा हूँ और समझ जोड़ रहा हूँ… (चक्कर ${round + 1}/$EXPLAIN_ROUNDS)")
                val reply = aiAsk(Agent.EXPLAINER, Seven.Prompts.EXPLAINER, msgs)
                if (eco && round == 0) dropFullList(msgs, fileList)
                val last = round == EXPLAIN_ROUNDS - 1
                val terms = SevenPlus.RepoSearch.terms(reply)
                val reads = Seven.planReads(reply)
                if (!last && terms != null) {
                    ev(Agent.EXPLAINER, "रिपो में खोज रहा हूँ: " + terms.joinToString())
                    msgs.add("model" to reply); msgs.add("user" to SevenPlus.RepoSearch.search(ws, terms) + "\nSearch/read more, or give the full Hindi explanation now (plain text).")
                    continue
                }
                if (!last && reads != null) {
                    ev(Agent.EXPLAINER, "पढ़ रहा हूँ: " + reads.joinToString())
                    msgs.add("model" to reply); msgs.add("user" to readFiles(reads) + "\nSearch/read more, or give the full Hindi explanation now (plain text).")
                    continue
                }
                val t = reply.trim()
                if (terms == null && reads == null && t.length >= 20) { ev(Agent.EXPLAINER, "समझाना तैयार"); return t }
                msgs.add("model" to reply); msgs.add("user" to "Now give the complete explanation in simple Hindi as plain text with the headings (no JSON).")
            }
            // नवंबर 2026: आख़िरी चक्कर में भी खोज माँगी तो पहले खाली हाथ लौटता था - अब जितना पढ़ा उसी से पूरा जवाब
            val fin = aiAsk(Agent.EXPLAINER, Seven.Prompts.EXPLAINER, msgs + ("user" to "No more search/read. Using ONLY what you have read, give the complete explanation now in simple Hindi plain text with the headings (no JSON). Mark anything you could not read as \"पक्का नहीं\".")).trim()
            if (SevenPlus.RepoSearch.terms(fin) == null && Seven.planReads(fin) == null && fin.length >= 20) { ev(Agent.EXPLAINER, "समझाना तैयार"); fin } else null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ev(Agent.EXPLAINER, "⚠ गहराई से नहीं समझा पाया — मैनेजर का छोटा जवाब दिखा रहा हूँ"); null
        }
    }

    /**
     * नवंबर 2026: काम ख़त्म होने पर समझाने वाला - असली बदलाव (diff), मिली जड़, टेस्ट का नतीजा पढ़कर मालिक को समझाए.
     * कोड नहीं लिखता. AI न चले / जवाब बेकार = null (तब पक्का ढाँचा ही दिखता है - कुछ बनाया हुआ नहीं).
     */
    private suspend fun explainResult(testOk: Boolean?, problem: String, testNote: String): String? = try {
        ev(Agent.EXPLAINER, "असली बदलाव पढ़कर नतीजा समझा रहा हूँ…")
        val staged = files.staged()
        val user = buildString {
            append("OWNER'S REQUEST (his words):\n").append(task).append("\n")
            if (spec.isNotBlank()) append("SPEC (approved):\n").append(spec).append("\n") else if (brief.isNotBlank()) append("BRIEF: ").append(brief).append("\n")
            if (acceptance.isNotEmpty()) append("ACCEPTANCE:\n").append(acceptance.joinToString("\n") { "- $it" }).append("\n")
            if (notTouch.isNotEmpty()) append("MUST STAY UNCHANGED:\n").append(notTouch.joinToString("\n") { "- $it" }).append("\n")
            if (bugs.isNotEmpty()) append("BUGS FOUND BY THE DEBUGGER:\n").append(bugs.joinToString("\n") { "- what: ${it.what} | where: ${it.where} | root cause: ${it.rootCause} | fix: ${it.fix}" }).append("\n")
            append("CHANGED FILES (coder's note):\n").append(changes.entries.joinToString("\n") { "- ${it.key}: ${it.value}" }).append("\n")
            append("RESULT: ").append(when (testOk) { true -> "build/tests PASSED"; false -> "FAILED - $problem"; null -> "NOT CONFIRMED YET - ${problem.ifBlank { testNote }}" }).append("\n")
            if (qaChecks.isNotEmpty()) append("QA CHECKS:\n").append(qaChecks.take(8).joinToString("\n") { "- $it" }).append("\n")
            if (tried.isNotEmpty()) append("WHAT THE TEAM TRIED:\n").append(tried.takeLast(6).joinToString("\n") { "- $it" }).append("\n")
            append("\nREAL DIFF (- removed, + added):\n").append(if (staged.isEmpty()) "(no change)" else diffText(staged, maxOf(40_000, big / 5)))
        }
        val t = aiAsk(Agent.EXPLAINER, Seven.Prompts.RESULT, listOf("user" to user)).trim()
        if (Seven.json(t) != null || t.length < 60 || t.contains("```")) null else t
    } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null }

    /** प्रॉम्प्ट इंजीनियर पहले फ़ोटो/वीडियो ध्यान से देखे - जो दिखा वह लिखकर पूरी टीम को (जिनका मॉडल फ़ोटो न देख सके उन्हें भी) */
    private suspend fun seeMedia() {
        ev(Agent.PROMPT, "आपकी ${CoderMedia.chip(media).removePrefix("📎 ")} ध्यान से देख रहा हूँ" + if (media.any { it.isVideo }) " (वीडियो frame-दर-frame)…" else "…")
        mediaNotes = try {
            ai.askMedia(Agent.PROMPT, Seven.Prompts.MEDIA + "\n\n" + Seven.Prompts.RULES,
                listOf("user" to "USER REQUEST:\n$task\n\n" + CoderMedia.describe(media) + "\nDescribe them completely now."), media).trim()
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; "" }
        if (mediaNotes.isBlank()) { mediaNotes = CoderMedia.describe(media) + " (the model could not look at them)"; ev(Agent.PROMPT, "⚠ फ़ोटो/वीडियो नहीं देख पाया — सिर्फ़ आपके शब्दों से समझूँगा") }
        else ev(Agent.PROMPT, "फ़ोटो/वीडियो में देखा:\n" + mediaNotes.take(600))
    }

    /** पिछली बार CI fail होते समय की staged हालत (test की ईमानदारी जाँच के लिए) */
    private var failBase: Map<String, String?>? = null
    /** नवंबर 2026 (तेज़): failBase वाले commit का असली log - अगला सुधार उसी गलती पर निशाना लगाता है? ([FixAim]) */
    private var failLogCi = ""

    // 2 दिसंबर 2026: नक्शा फ़ाइल में भी सेव (वही फ़ाइलें = दोबारा नहीं बनता) - [CallSaver.map]
    /**
     * 8 दिसंबर 2026 (मालिक: "पहले कोड फ़ोन पर बिना AI के खोजे ... फिर सिर्फ़ 10-20 मिली हुई फ़ाइलों का छोटा नक्शा"; किफ़ायती मोड):
     * पूरे REPO MAP + पूरी फ़ाइल-सूची की जगह [CoderFind] से मिली फ़ाइलें + उनकी काम की लाइनें + उनका नक्शा + छोटी फ़ाइल-सूची.
     * कुछ न मिले = null (तब पुराना पूरा नक्शा, एक बार)
     */
    private fun ecoPlaces(ws: Map<String, String>, text: String, fileList: List<String>): String? {
        val picks = CoderFind.find(ws, text)
        if (picks.isEmpty()) return null
        ev(Agent.MANAGER, "🔎 फ़ोन पर खोज (बिना AI): ${picks.size} फ़ाइलें मिलीं — " + picks.take(5).joinToString { it.path.substringAfterLast('/') } + if (picks.size > 5) " …" else "")
        val s = CoderFind.hints(picks, ws) + "\nMAP OF THESE FILES (file: classes / functions / ids):\n" + CoderFind.smallMap(ws, picks) +
            "\nALL FILES (${fileList.size}, short form):\n" + digest(fileList) +
            "\n(The full repo map is not sent to save space - search or read more if these files are not enough.)"
        clock.saved("पूरा नक्शा (फ़ोन पर खोज)", (SevenPlus.RepoMap.build(ws, mapChars).length - s.length).coerceAtLeast(0))
        return s
    }

    private fun map(ws: Map<String, String>): String = repoMap ?: CallSaver.map(ws, mapChars, AnswerCache.dir) { SevenPlus.RepoMap.build(ws, mapChars) }.also { repoMap = it }

    /** @param pre user की मंज़ूर की हुई समझ (11-एजेंट). null = मैनेजर यहीं समझेगा (पुराना क्रम) */
    suspend fun run(userTask: String, pre: SevenPlus.Understanding? = null): Outcome {
        task = userTask
        memory.userWords = userTask
        val kind: Seven.Kind
        if (pre != null) {
            // 1. मैनेजर: समझ user ने मंज़ूर कर दी - वही spec सबको
            kind = pre.kind
            spec = pre.spec; brief = pre.spec.ifBlank { pre.brief }; acceptance = pre.acceptance; notTouch = pre.notTouch; area = pre.area
            memory.understanding = pre.brief; memory.spec = pre.spec; memory.acceptance = pre.acceptance; memory.notTouch = pre.notTouch
            if (pre.mediaNotes.isNotBlank()) mediaNotes = pre.mediaNotes
            ev(Agent.MANAGER, "आपकी मंज़ूरी मिली — मंज़ूर की हुई समझ के हिसाब से काम सौंप रहा हूँ")
        } else {
            // 1. मैनेजर: काम समझो
            ev(Agent.MANAGER, "काम समझ रहा हूँ…")
            val fileList = files.list()
            val m = askJson(Agent.MANAGER, "USER REQUEST:\n$task\n\nMODE: $mode\nFILES IN WORKSPACE (${fileList.size}):\n" + fileList.take(listMax).joinToString("\n"))
            kind = Seven.kindOf(m?.optString("kind"), task)
            if (kind == Seven.Kind.STATUS) return Outcome(STATUS_ASK, emptyMap(), null, mode, answerOnly = true)
            if (kind == Seven.Kind.QUESTION) {
                val ans = m?.optString("answer").orEmpty().trim()
                if (ans.isNotBlank()) {
                    ev(Agent.MANAGER, "यह सवाल है — कोड बदलने की ज़रूरत नहीं")
                    return Outcome(ans, emptyMap(), null, mode, answerOnly = true)
                }
            }
            brief = m?.optString("brief").orEmpty().trim()
            acceptance = Seven.strings(m?.optJSONArray("acceptance"))
            memory.understanding = brief; memory.acceptance = acceptance
        }
        val bug = kind == Seven.Kind.BUG
        isBug = bug
        // 📒 पहले से खुले PR की काम-कॉपी: पिछले राउंड/एजेंट ने जो पढ़ा और किया - वहीं से, शुरू से नहीं
        git?.let { g ->
            val old = try { WorkNote.fromBody(g.loadNote()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            if (old != null) {
                note.files.putAll(old.files); note.done.addAll(old.done); note.todo = old.todo; note.status = old.status; note.next = old.next
                ev(Agent.MANAGER, "📒 PR की काम-कॉपी मिली: ${old.files.size} फ़ाइलों के नोट, ${old.done.size} काम हो चुके" +
                    (if (old.todo.isNotEmpty()) ", ${old.todo.size} बाकी" else "") + " — जो पढ़ा जा चुका, शुरू से दोबारा नहीं पढ़ेंगे")
            }
        }
        note.task = task.take(WorkNote.TASK_MAX)
        // "आगे करो": जो हो चुका वह याद - दोबारा नहीं
        val r = resumeFrom?.takeIf { it.phase > TeamProgress.NONE }
        if (r != null) {
            prog = r
            changes.putAll(r.changes); backup = r.backup; qaOk = r.qaOk
            if (r.commit.isNotBlank()) commitMsg = r.commit to r.title.ifBlank { task.take(80) }
            ev(Agent.MANAGER, "↩ वहीं से आगे: " + r.hindi())
        } else ev(Agent.MANAGER, (if (bug) "यह बग ठीक करने का काम है → प्लानर को सौंपा: पहले जड़ (कारण) ढूँढकर लिखेगा, कारण पता होने के बाद ही कोडर"
            else "यह नया फ़ीचर/बदलाव है → प्लानर को सौंपा: पहले फ़ाइलें पढ़कर कारण/ज़रूरत लिखेगा, फिर कोडर") +
            if (acceptance.isNotEmpty()) "\nपूरा होने की शर्तें:\n" + acceptance.joinToString("\n") { "• $it" } else "")

        // 2. गिट: backup + नई branch (सिर्फ़ GitHub मोड). "आगे करो" पर पहले से बनी हैं - दोबारा नहीं
        git?.let { g ->
            if (r != null && r.phase >= TeamProgress.BRANCH) {
                g.branch(task)
            } else {
                backup = g.backup(task)
                ev(Agent.GIT, if (backup.isNotBlank()) "backup branch बनाई: $backup" else "backup branch नहीं बन पाई — फिर भी main को हाथ नहीं लगेगा")
                ev(Agent.GIT, "नई branch: ${g.branch(task)} — सारा काम इसी में, main अछूता")
            }
        }
        if (r == null) save { it.copy(phase = TeamProgress.BRANCH) }
        if (eco) {
            // 8 दिसंबर 2026 (मालिक: "Codespace को काम की शुरुआत में ही गरम करो"; "सोचने का स्तर और max_tokens: छोटे काम पर कम")
            git?.let { g -> try { g.prewarm { ev(Agent.GIT, it) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { warn("Codespace गरम", e) } }
            CoderEco.small = CoderEco.smallTask(task, area, acceptance, bug)
            if (CoderEco.small) ev(Agent.MANAGER, "छोटा साफ़ काम — कोडर कम सोचेगा और छोटा जवाब (CI fail हुआ तो पूरा)")
        }

        // 3. प्लान (बग: पहले डिबगर)
        var rootCause = r?.rootCause.orEmpty()
        val coded = prog.phase >= TeamProgress.CODED
        if (!coded) {
            // एक-दिमाग: पूरा काम एक ही एजेंट (खोज → पढ़ना → सारे बदलाव → जाँच), हाथ-बदली नहीं
            ev(Agent.CODER, "एक ही एजेंट पूरा काम करेगा: पहले कोड खोजकर पढ़ेगा, फिर सारे बदलाव, फिर खुद जाँच\n" + Solo.phasesText(git != null))
            // 2 दिसंबर 2026 (मालिक नियम 3): एक संदेश में कई काम = पहले पूरी सूची, हर काम की हालत स्क्रीन + सर्वर (काम की लाइन) पर
            taskList = TaskSplit.split(task)
            if (taskList.isNotEmpty()) { taskList = TaskSplit.mark(taskList, TaskSplit.RUNNING); ev(Agent.MANAGER, "📋 काम की सूची (${taskList.size}):\n" + TaskSplit.hindi(taskList)) }
            issueStart()
            val impact = removalImpact()
            // 8 दिसंबर 2026 (किफ़ायती मोड): पुराने PR की काम-कॉपी + कोडर की पिछली याद भी; पूरा REPO MAP नहीं - फ़ोन पर खोजी जगहें
            val past = if (!eco) "" else notePrompt().let { if (it.isNotBlank()) "\n\n$it" else "" } +
                if (memFrom.isNotBlank()) "\n\nCODER MEMORY FROM LAST TIME (verify - files may have changed since):\n$memFrom" else ""
            val order = Solo.firstOrder((if (taskList.isEmpty()) task else task + "\n\n" + (if (taskList.none { it.status == TaskSplit.DONE }) TaskSplit.forAi(taskList) else IssueTasks.forAi(taskList))) + (if (impact.isNotBlank()) "\n\n" + impact else "") + past, brief, spec, acceptance, notTouch, git != null, files.list().size,
                try { val w = ws(); (if (eco) ecoPlaces(w, task + "\n" + brief + "\n" + spec + "\n" + area.joinToString(" "), files.list()) else null) ?: map(w) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { "" })
            if (!soloWork(order)) return finish(false, lastBlock)
            if (!takeAdded()) return finish(false, lastBlock)
            save { it.copy(phase = TeamProgress.CODED, failLog = "", failUrl = "") }
        }

        // 4. टेस्टर ⇄ डिबगर चक्र
        // "आगे करो": पिछली जाँच पास थी = दोबारा नहीं; फ़ेल थी और code तब से नहीं बदला = वही log सीधे डिबगर को
        var passedBefore = r != null && prog.phase >= TeamProgress.PASSED
        var oldFail = if (r != null && !passedBefore && prog.failLog.isNotBlank()) TeamTest(false, prog.failLog, prog.failUrl) else null
        val sigs = mutableListOf<String>()
        val failLogs = mutableListOf<String>()
        while (true) {
            // काम के बीच user की जोड़ी बात: पहले वह, फिर नई जाँच (पुराना पास/फ़ेल अब पुराना)
            if ((inbox?.size ?: 0) > 0) {
                if (!takeAdded()) return finish(false, lastBlock)
                passedBefore = false; oldFail = null
            }
            val t = when {
                passedBefore -> { passedBefore = false; TeamTest(true, "", "", "पिछली बार build + tests पास हो चुके थे", if (git?.prUrl.isNullOrBlank()) TeamTest.BRANCH else "") }
                oldFail != null -> oldFail.also { oldFail = null }
                else -> test(rootCause)
            }
            lastTest = t
            note.state(when (t.ok) { true -> "build/tests पास ✓" + (if (t.url.isNotBlank()) " ${t.url}" else ""); false -> "build/tests fail ✗ — डिबगर जड़ ढूँढ रहा है" + (if (t.url.isNotBlank()) " ${t.url}" else ""); null -> "build/tests का नतीजा अभी नहीं — " + t.note.take(120) },
                when (t.ok) { true -> "PR तैयार करना, फिर merge आपकी हाँ से"; false -> "fail की जड़ ठीक करना"; null -> "checks पूरे होने पर नतीजा देखना" })
            pushNote()
            if (t.ok == true) {
                // QA: build पास - पर क्या काम सच में और पूरा हुआ? (PR से पहले)
                if (full && !qaOk) {
                    ciReal = t.url.isNotBlank()
                    val miss = qa()
                    if (miss.isNotEmpty()) {
                        qaRounds++
                        // AGENTS.md नियम 15: वही कमी 3 बार लगातार, या 8 राउंड = रुककर रिपोर्ट
                        qaMiss.add(miss.joinToString("; "))
                        tried.add("QA की कमी ठीक की: " + miss.joinToString("; ").take(120))
                        if (FixLoop.stuck(qaMiss)) return finish(false, "टेस्टर (QA जाँच) ने हूबहू वही कमी ${FixLoop.TEAM_SAME_LIMIT} बार लगातार बताई: " +
                            miss.joinToString("; ").take(300) + stuckNote(miss.joinToString("; ")))
                        if (FixLoop.capped(qaRounds)) return finish(false, "टेस्टर (QA जाँच) के ${FixLoop.TEAM_CAP} सुधार-राउंड के बाद भी कमी बाकी: " +
                            miss.joinToString("; ").take(300) + stuckNote(miss.joinToString("; ")))
                        ev(Agent.MANAGER, "टेस्टर (QA जाँच) ने कमी बताई — वही कोडर पूरा करेगा (राउंड $qaRounds)")
                        if (!soloWork("QA CHECK: THE TASK IS NOT COMPLETE OR WRONG. Missing:\n" + miss.joinToString("\n") { "- $it" } +
                                (if (qaFix.isNotBlank()) "\nQA suggested: $qaFix" else "") + "\nFix all of it, CHECK, then DONE.", Solo.FIX_TURNS)) return finish(false, lastBlock)
                        save { it.copy(phase = TeamProgress.CODED, failLog = "", failUrl = "") }
                        continue
                    }
                    qaOk = true
                }
                // build/tests (+QA) पास - "आगे करो" पर दोबारा नहीं चलेंगे
                if (t.stage != TeamTest.BRANCH || git?.prUrl?.isNotBlank() == true) save { it.copy(phase = TeamProgress.PASSED, failLog = "", failUrl = "") }
                passNote = t.note
                ev(Agent.TESTER, (if (t.stage == TeamTest.BRANCH) "✓ PR से पहले branch पर build + tests पास" else if (t.stage == TeamTest.PR) "✓ PR का चेक पास" else "✓ टेस्ट + बिल्ड पास") +
                    if (t.url.isNotBlank()) "\n${t.url}" else "")
                // गिट: build पास होने के बाद ही PR (पहले नहीं); फिर उसी PR का अपना चेक भी देखो
                val g = git
                if (g != null && g.prUrl.isBlank()) {
                    val url = g.openPr()
                    if (url.isBlank()) return finish(null, "build पास है पर PR नहीं बन पाया" + if (g.prNote.isNotBlank()) ": ${g.prNote}" else "", "")
                    ev(Agent.GIT, "build पास होने के बाद PR बनाया: $url")
                    pushNote()
                    if (t.stage == TeamTest.BRANCH) { ev(Agent.TESTER, "अब PR का अपना चेक देख रहा हूँ…"); continue }
                }
                break
            }
            if (t.ok == null) return finish(null, t.note.ifBlank { "टेस्ट का नतीजा नहीं मिला" })
            // फ़ेल log याद रखो: रुके तो "आगे करो" पर टेस्ट दोबारा नहीं, सीधे डिबगर
            save { it.copy(phase = TeamProgress.CODED, failLog = t.log.take(TeamProgress.MAX_LOG), failUrl = t.url) }
            val errs = errorLines(t.log)
            ev(Agent.TESTER, "✗ फ़ेल — log पढ़कर असली एरर डिबगर को दिया" + (if (errs.isNotBlank()) "\nअसली एरर:\n$errs" else "") + if (t.url.isNotBlank()) "\n${t.url}" else "")
            sigs.add(FixLoop.signature(t.log))
            // AGENTS.md नियम 15: वही गलती 3 बार लगातार (अटक गए) या 8 fix-राउंड = रुककर user को साफ़ रिपोर्ट
            when (FixLoop.nextTeam(sigs)) {
                FixLoop.Next.STOP_STUCK -> return finish(false, "वही गलती ${FixLoop.TEAM_SAME_LIMIT} बार लगातार लौटी, रणनीति बदलकर भी नहीं गई: ${sigs.last().take(200)}" +
                    stuckNote(sigs.last()))
                FixLoop.Next.STOP_CAP -> return finish(false, "${FixLoop.TEAM_CAP} fix-राउंड के बाद भी build/tests पास नहीं हुए (हर बार गलती बदलती रही): ${sigs.last().take(200)}" +
                    stuckNote(sigs.last()))
                FixLoop.Next.FIX_AGAIN -> {}
            }
            failLogs.add(t.log)
            // 8 दिसंबर 2026 (किफ़ायती मोड): CI fail = अब "छोटा काम" नहीं (पूरा सोचना / पूरी जवाब-सीमा), और कोडर की याद में
            if (eco) { CoderEco.small = false; memFail.add(errs.ifBlank { FixLoop.signature(t.log) }.lines().first()); saveMem() }
            memory.found("CI failed: " + (errs.ifBlank { FixLoop.signature(t.log) }).lines().take(3).joinToString(" / ").take(300))
            learnFromCi(t.log)
            // नवंबर 2026: "वही गलती" = हूबहू वही, या वही जगह (फ़ाइल/test) - शब्द चाहे अलग हों (PR #252: ui_en.tsv 5 बार)
            val exact = sigs.size >= 2 && sigs[sigs.size - 1] == sigs[sigs.size - 2]
            val repeat = exact || FixLoop.sameSpot(failLogs)
            if (repeat) ev(Agent.MANAGER, (if (exact) "वही गलती दोबारा आई" else "उसी जगह (${FixLoop.sites(t.log).take(3).joinToString().ifBlank { "वही फ़ाइल" }}) फिर fail — शब्द अलग पर गलती वही") +
                " — रणनीति बदल रहा हूँ: डिबगर दूसरी जड़ देखेगा, कोडर पूरी फ़ाइल दोबारा लिखेगा")
            // v4.4: पहले पक्की जाँच - एरर उन्हीं नामों के हैं जो इसी काम की हटाई/आधी फ़ाइल में थे? तो जड़ वही: main से हूबहू वापस
            val restored = try { files.restoreDamaged(t.log) } catch (_: Exception) { emptyList() }
            if (restored.isNotEmpty()) {
                restored.forEach { changes[it.path] = "main से हूबहू वापस (इसी काम ने ${if (it.removed) "हटा दी" else "आधी कर दी"} थी)" }
                ev(Agent.DEBUGGER, "असली जड़ मिली — इसी काम ने ये फ़ाइलें हटाई/आधी कर दी थीं, एरर इन्हीं के नामों के हैं:\n" +
                    restored.joinToString("\n") { "• ${it.path}" + if (it.names.isNotEmpty()) " (${it.names.take(5).joinToString()})" else "" } + "\nमुख्य branch से हूबहू वापस लाई — अब सिर्फ़ ज़रूरी छोटा बदलाव")
            }
            // 12 दिसंबर 2026 (मालिक: "अलग-अलग नीति बनाकर ठीक ही कर दे"): हर fix-राउंड की अलग नीति ([FixPolicy])
            val policy = FixPolicy.note(sigs.size, repeat)
            ev(Agent.MANAGER, FixPolicy.hi(sigs.size, repeat))
            // नवंबर 2026 (तेज़): "Unresolved reference" किसी R.<type>.x का है जो रिपो में है ही नहीं = पक्की जड़ + मौजूद नाम (AI अंदाज़ा नहीं)
            val resNote = resourceNote(t.log)
            if (resNote.isNotBlank()) ev(Agent.DEBUGGER, resNote.take(600))
            // एक-दिमाग: गलती उसी कोडर को, उसी बातचीत में - उसे पता है उसने क्या बदला और क्या पहले आज़माया
            soloFixes++
            tried.add("सुधार $soloFixes: " + (errs.ifBlank { FixLoop.signature(t.log) }).lines().first().take(150))
            ev(Agent.CODER, "✗ जाँच fail — वही कोडर असली गलती पढ़कर जड़ से ठीक कर रहा है (राउंड $soloFixes)")
            val extra = policy + (if (resNote.isNotBlank()) resNote + "\n" else "") + if (restored.isNotEmpty()) CodeGuard.damageNote(restored, "main") else ""
            if (!soloWork(Solo.failOrder(soloFixes, errs, lean(t.log), t.url, extra, tried.dropLast(1), repeat), Solo.FIX_TURNS))
                return finish(false, lastBlock)
            save { it.copy(phase = TeamProgress.CODED, failLog = "", failUrl = "") }
        }

        // 5. गिट: PR तैयार (merge नहीं)
        var pr = ""
        git?.let { g -> pr = g.ready(); ev(Agent.GIT, "PR तैयार: $pr — merge सिर्फ़ आपकी मंज़ूरी से") }
        return finish(true, "", pr)
    }

    /** नवंबर 2026 (मालिक): काम चलते समय user ने इसी काम में कुछ और जोड़ा - टीम उसे भी करे (स्क्रीन यहाँ डालती है) */
    var inbox: FollowUp.Inbox? = null

    /**
     * नवंबर 2026 (मालिक: "एक ही एजेंट सब काम कर लेगा... पूरा फिनिश करके ही दे"): एक ही एजेंट ([Solo]) पूरी बातचीत याद रखकर
     * खोजता, पढ़ता, बदलता, जाँचता है. पक्की जाँचें, CI, QA, गिट (branch/PR) और रिपोर्ट code से.
     * 21 दिसंबर 2026 (मालिक: "7 एजेंट वाला पुराना कोड हटा दो"): प्लानर → कोडर → रिव्यूअर → डिबगर वाला पुराना क्रम हटाया - अब सिर्फ़ यही.
     */
    /** एक-दिमाग वाले कोडर की पूरी बातचीत - हर राउंड (पहला काम, CI fail, QA कमी, नई बात) इसी में जुड़ता है */
    private val soloMsgs = mutableListOf<Pair<String, String>>()
    private var soloFixes = 0

    /**
     * एक-दिमाग वाला कोडर: order बातचीत में जोड़कर AI से कमांड लो, लागू करो, नतीजा वापस - DONE + पक्की जाँच साफ़ होने तक.
     * @return true = बदलाव तैयार (जाँच साफ़), false = नहीं हुआ (वजह [lastBlock] में)
     */
    /** इस काम में बग ठीक करना है (स्क्रीन पर बदलाव = "Debugging X") */
    private var isBug = false

    /**
     * 21 दिसंबर 2026 (मालिक: "फ़ाइल देखे तो Reading, लिखे तो Writing / Debugging, नई = Creating new file, हटाए = Removing"):
     * जड़ - एक-दिमाग कोडर के पढ़ना/खोजना/लिखना/जाँच कभी [CoderLive] को नहीं बताते थे, इसलिए AI कॉलों के बीच लेबल गायब और
     * एनिमेशन रुक जाता था. अब हर कदम अपनी हालत + साफ़ नाम के साथ (pure नाम: [CoderLive.verbFor]).
     */
    private suspend fun soloLive(a: Solo.Act): Long {
        val (tool, path) = when (a) {
            is Solo.Act.Read -> "read" to a.path
            is Solo.Act.Grep -> "grep" to a.pattern
            is Solo.Act.ListFiles -> "list" to a.prefix
            is Solo.Act.Edit -> "edit" to a.path
            is Solo.Act.Write -> "write" to a.path
            is Solo.Act.Delete -> "delete" to a.path
            is Solo.Act.Check -> "check" to ""
            else -> return 0L
        }
        val isNew = a is Solo.Act.Write && path !in files.list()
        val phase = if (tool == "check") CoderLive.Phase.READING_FILE else CoderLive.phaseFor(tool) ?: return 0L
        return CoderLive.enter(phase, path, CoderLive.verbFor(tool, path, isNew, isBug))
    }

    private suspend fun soloWork(order: String, turns: Int = Solo.MAX_TURNS): Boolean {
        soloMsgs.add("user" to order)
        val formatErrs = mutableListOf<String>()
        val checkErrs = mutableListOf<String>()
        // 25 नवंबर 2026 (मालिक: "खुद ही काम करे, फिर चेक करे, फिर रिव्यू करे, डीबग करके पूरा फिनिश करे"):
        // इस राउंड में एजेंट ने अपना diff खुद-रिव्यू के लिए देखा या नहीं
        var reviewed = false
        // 21 दिसंबर 2026 (मालिक: "DK एजेंट 45 जवाबों में काम पूरा नहीं कर पाया... एक काम दूँ तो पूरा करके ही दे"): जड़ - सीमा
        // पक्की थी; बड़ा काम (कई फ़ाइलें) चलते-चलते बीच में रुक जाता था, भले हर जवाब में काम आगे बढ़ रहा हो. अब सीमा पर पहुँचकर
        // देखते हैं: इस हिस्से में कुछ बदला/नया पढ़ा = काम बढ़ रहा है = और जवाब (ज़्यादा से ज़्यादा [Solo.EXTEND_MAX] बार), अटका = तब रुको
        var limit = turns
        var extended = 0
        var mark = soloMark()
        // बिना कमांड वाले जवाब जवाब-गिनती में नहीं (वे काम नहीं थे); अटकने पर एक बार साफ़ बातचीत से दोबारा
        var misses = 0
        var reset = false
        var turn = 0
        while (true) {
            if (turn >= limit) {
                val now = soloMark()
                if (now == mark || extended >= Solo.EXTEND_MAX) break
                extended++; mark = now; limit += Solo.EXTEND_TURNS
                ev(Agent.CODER, "काम बड़ा है और आगे बढ़ रहा है — रुक नहीं रहा, ${Solo.EXTEND_TURNS} जवाब और देकर वहीं से पूरा कर रहा हूँ")
            }
            turn++
            compactOld(soloMsgs)
            // 7 दिसंबर 2026 (मालिक का काम 3 "पहले docs पढ़ो" पर "AI ने 3 बार लगातार काम की कोई कमांड नहीं भेजी"): जड़ - एक-दिमाग
            // वाले कोडर को खोज का औज़ार ({"web":…}) न prompt में दिखता था, न उसका जवाब पहचाना जाता था; अब बाकी एजेंटों जैसा
            val reply = try { aiAsk(Agent.CODER, Solo.SYSTEM + webRule(), soloMsgs) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: CallCap) {
                // 8 दिसंबर 2026 (मालिक: "सीमा पर पहुँचकर मुझे बताओ कि कहाँ तक हुआ"): काम की याद सेव, "आगे करो" से वहीं से
                saveMem()
                lastBlock = "किफ़ायती मोड: इस काम में कोडर की ${CoderEco.MAX_CALLS} AI कॉल पूरी हुईं — यहीं रोका। अब तक: " +
                    (if (files.staged().isEmpty()) "कोई फ़ाइल नहीं बदली" else "${files.staged().size} फ़ाइलें बदलीं (" + files.staged().keys.take(6).joinToString { it.substringAfterLast('/') } + ")") +
                    (if (memRead.isNotEmpty()) ", ${memRead.size} फ़ाइलें पढ़ीं" else "") + ". \"आगे करो\" लिखें तो पढ़ी फ़ाइलों की याद के साथ यहीं से आगे"
                return false
            } catch (e: Exception) {
                lastBlock = "AI से जवाब नहीं मिला: " + (e.message ?: e.javaClass.simpleName).take(200); return false
            }
            // 7 दिसंबर 2026: खाली जवाब बातचीत में खाली नहीं (Gemini खाली part पर 400)
            val acts = Solo.parse(reply)
            // 21 दिसंबर 2026: बिना कमांड वाला लंबा जवाब (योजना / सोच) बातचीत में पूरा नहीं - हर अगली कॉल में वही दोबारा जाता था
            // (धीमा) और कमज़ोर मॉडल उसी ढंग की नकल करते थे (फिर बिना कमांड)
            soloMsgs.add("model" to if (acts.isEmpty()) Solo.missStub(reply) else reply.ifBlank { Solo.EMPTY_REPLY })
            if (acts.isEmpty()) {
                val found = webLookup(Agent.CODER, reply)
                if (found != null) { formatErrs.clear(); soloMsgs.add("user" to found + "\n" + Solo.AFTER_WEB); continue }
                formatErrs.add("no-command")
                if (++misses <= Solo.MISS_FREE) turn--   // काम नहीं हुआ = जवाब-गिनती नहीं घटी
                // 7 दिसंबर 2026 (मालिक): वजह साफ़ - AI ने असल में क्या भेजा (खाली / सिर्फ़ बातें) - टीम की याद में
                memory.found("Coder reply had no command (${formatErrs.size}): " + reply.take(300))
                DKLog.d("Coder: जवाब में कमांड नहीं (${formatErrs.size}): " + Solo.missSample(reply))
                if (FixLoop.stuck(formatErrs)) {
                    if (!reset) {
                        // 21 दिसंबर 2026: अटका = एक बार साफ़ शुरुआत: काम + अब तक क्या हुआ, बीच की लंबी बातचीत नहीं
                        reset = true; formatErrs.clear()
                        val first = soloMsgs.first()
                        soloMsgs.clear(); soloMsgs.add(first); soloMsgs.add("model" to Solo.SHORTENED)
                        soloMsgs.add("user" to Solo.freshStart(files.staged().keys, readSolo, order))
                        DKLog.d("Coder: ${FixLoop.TEAM_SAME_LIMIT} बार बिना कमांड - साफ़ बातचीत से दोबारा")
                        continue
                    }
                    if (Solo.miss(reply) == Solo.Miss.PROSE) ev(Agent.CODER, "AI का आख़िरी जवाब (कमांड नहीं): " + Solo.missSample(reply))
                    lastBlock = "AI ने ${FixLoop.TEAM_SAME_LIMIT} बार लगातार काम की कोई कमांड नहीं भेजी — " + Solo.missNote(reply); return false
                }
                // पहली बार चुपचाप दोबारा (स्क्रीन पर डर वाला ⚠ नहीं) - दूसरी बार से दिखे
                if (formatErrs.size >= 2) ev(Agent.CODER, "⚠ AI के जवाब में काम की कमांड नहीं थी (${formatErrs.size}/${FixLoop.TEAM_SAME_LIMIT}) — दोबारा साफ़ ढंग से माँग रहा हूँ")
                soloMsgs.add("user" to Solo.noAction(reply, formatErrs.size, task)); continue
            }
            formatErrs.clear()
            val out = StringBuilder()
            val did = mutableListOf<String>()
            var done: Solo.Act.Done? = null
            var turnRead = 0
            for (a in acts) {
                val liveKey = soloLive(a)
                try {
                when (a) {
                    is Solo.Act.Read -> {
                        val c = files.read(a.path)
                        if (c == null) out.append("----- ${a.path} NOT FOUND -----" + notFoundHint(a.path) + "\n")
                        else if (eco) turnRead += ecoRead(a, c, turnRead, out)
                        else { out.append(Solo.numbered(a.path, c, a.from, a.to, fileChars)).append('\n'); readSolo.add(a.path) }
                        did.add("📖 " + a.path.substringAfterLast('/') + (if (a.from != null) ":${a.from}-${a.to}" else ""))
                    }
                    is Solo.Act.Grep -> {
                        val hits = Solo.grep(ws(), a.pattern, a.under)
                        // 8 दिसंबर 2026 (किफ़ायती मोड): वही खोज, वही नतीजा, और पहला नतीजा अभी दिख रहा है = दोबारा नहीं भेजते
                        val gk = "${a.pattern}|${a.under}|${hits.hashCode()}"
                        val gMark = "=== SEARCH ${a.pattern}${if (a.under.isNotEmpty()) " IN ${a.under}" else ""} ("
                        if (eco && gk in soloGrepSeen && (CoderEco.stillVisible(soloMsgs, gMark) || out.contains(gMark))) {
                            out.append(CoderEco.alreadySearched(a.pattern)).append('\n'); did.add("🔁 " + a.pattern.take(40)); continue
                        }
                        if (eco) soloGrepSeen.add(gk)
                        out.append("=== SEARCH ${a.pattern}${if (a.under.isNotEmpty()) " IN ${a.under}" else ""} (${hits.size}${if (hits.size >= Solo.GREP_MAX) "+, narrow it" else ""}) ===\n")
                            .append(hits.joinToString("\n").ifBlank { "(nothing found)" }).append('\n')
                        did.add("🔎 " + a.pattern.take(40))
                    }
                    is Solo.Act.ListFiles -> {
                        val all = files.list().filter { a.prefix.isEmpty() || it.startsWith(a.prefix) }
                        out.append("=== FILES ${a.prefix.ifEmpty { "(all)" }} (${all.size}) ===\n").append(all.take(Solo.LIST_MAX).joinToString("\n"))
                            .append(if (all.size > Solo.LIST_MAX) "\n(… ${all.size - Solo.LIST_MAX} more - use a longer prefix)" else "").append('\n')
                        did.add("📂 " + a.prefix.ifEmpty { "सब फ़ाइलें" })
                    }
                    is Solo.Act.Edit, is Solo.Act.Write, is Solo.Act.Delete -> {
                        val path = when (a) { is Solo.Act.Edit -> a.path; is Solo.Act.Write -> a.path; else -> (a as Solo.Act.Delete).path }
                        val r = soloChange(a, path)
                        out.append(r).append('\n')
                        did.add((if (r.startsWith("OK")) "✏ " else "✗ ") + path.substringAfterLast('/'))
                    }
                    is Solo.Act.Check -> {
                        val probs = soloProblems()
                        out.append(if (probs.isEmpty()) "CHECK: clean ✓ (${files.staged().size} files changed)\n" else "CHECK FOUND PROBLEMS - fix them:\n" + probs.joinToString("\n") { "- $it" } + "\n")
                        did.add(if (probs.isEmpty()) "✓ जाँच साफ़" else "⚠ जाँच: ${probs.size} कमी")
                        // जाँच साफ़ = उसी नतीजे में अपना पूरा diff (अलग AI कॉल नहीं): एजेंट खुद रिव्यूअर बनकर DONE से पहले देखे
                        if (probs.isEmpty() && files.staged().isNotEmpty()) {
                            out.append("\nYOUR DIFF:\n").append(soloDiff()).append('\n').append(Solo.REVIEW_HINT).append('\n')
                            if (!reviewed) ev(Agent.CODER, "🔍 खुद-रिव्यू: अपना पूरा बदलाव (diff) दोबारा पढ़ रहा हूँ — हर माँगी बात और हर हटाई लाइन")
                            reviewed = true
                        }
                    }
                    is Solo.Act.Bad -> out.append("FORMAT PROBLEM: ${a.why}\n")
                    is Solo.Act.Ask -> {
                        lastBlock = "कोडर को आपसे एक बात जाननी है: " + a.question.take(400)
                        ev(Agent.CODER, "❓ " + a.question.take(400))
                        return false
                    }
                    is Solo.Act.Done -> done = a
                }
                } finally { CoderLive.leave(liveKey) }
            }
            if (did.isNotEmpty()) ev(Agent.CODER, did.take(12).joinToString(" • ") + if (did.size > 12) " • +${did.size - 12}" else "")
            val d = done
            if (d != null) {
                val probs = soloProblems().toMutableList()
                if (files.staged().isEmpty()) probs.add("NOTHING CHANGED: no file was changed yet - the task needs real code changes")
                // बड़ा बदलाव और एजेंट ने अपना diff अभी तक नहीं देखा = DONE से पहले एक पूरा खुद-रिव्यू + डिबग राउंड
                val diff = if (probs.isEmpty() && !reviewed) soloDiff() else ""
                if (probs.isEmpty() && !reviewed && (if (eco) Solo.needsOwnReviewEco(files.staged().size, Solo.changedLines(diff)) else Solo.needsOwnReview(files.staged().size, Solo.changedLines(diff)))) {
                    reviewed = true
                    ev(Agent.CODER, "🔍 खुद-रिव्यू + डिबग: ${files.staged().size} फ़ाइलों का पूरा बदलाव दोबारा जाँच रहा हूँ, फिर ही पूरा कहूँगा")
                    soloMsgs.add("user" to (out.toString().trim() + "\n\n" + Solo.reviewOrder(diff, acceptance)).trim())
                    continue
                }
                if (probs.isEmpty()) {
                    val title = d.title.ifBlank { task.lines().first().take(70) }.take(90)
                    commitMsg = ("DK: " + title).take(100) to title
                    files.staged().keys.forEach { p -> if (p !in changes) changes[p] = title }
                    if (d.summary.isNotBlank()) { soloSummary = d.summary; memory.found("Coder finished: ${d.summary.take(300)}") }
                    ev(Agent.CODER, "✓ बदलाव पूरे — ${files.staged().size} फ़ाइलें" + if (d.summary.isNotBlank()) "\n" + d.summary.take(600) else "")
                    return true
                }
                checkErrs.add(probs.joinToString(" | ").take(400))
                if (FixLoop.stuck(checkErrs) || FixLoop.capped(checkErrs.size)) {
                    lastBlock = "पक्की जाँच की कमी ठीक नहीं हुई: " + probs.joinToString("; ").take(300); return false
                }
                ev(Agent.CODER, "⚠ DONE से पहले पक्की जाँच ने ${probs.size} कमी पकड़ी — ठीक कर रहा हूँ")
                out.append("NOT DONE - the strict check found problems. Fix ALL of them, CHECK, then DONE again:\n").append(probs.joinToString("\n") { "- $it" }).append('\n')
            }
            val left = limit - turn
            // आगे और जवाब मिल सकते हैं (काम बढ़ रहा हो) = "जल्दी समेटो" वाली जल्दबाज़ी तभी, जब सच में आख़िरी हिस्सा हो
            val last = extended >= Solo.EXTEND_MAX || soloMark() == mark
            soloMsgs.add("user" to out.toString().trim().ifBlank { "(no output)" } + if (left <= Solo.WARN_LEFT && last) Solo.turnsLeft(left) else "")
        }
        lastBlock = "कोडर $turn जवाबों में काम पूरा नहीं कर पाया" + (if (extended > 0) " (सीमा $extended बार बढ़ाई, फिर भी काम आगे नहीं बढ़ा)" else "") + if (files.staged().isNotEmpty()) " (${files.staged().size} फ़ाइलें बदलीं, पर DONE नहीं हुआ)" else ""
        return false
    }

    /** काम कितना आगे बढ़ा: बदली फ़ाइलें (और उनका पाठ) + पढ़ी फ़ाइलें - बदला = प्रगति */
    private fun soloMark(): Int = files.staged().hashCode() * 31 + readSolo.size

    /** अब तक के सारे बदलाव का छोटा diff (खुद-रिव्यू के लिए) */
    private suspend fun soloDiff(max: Int = 24_000): String {
        val sb = StringBuilder()
        for ((p, c) in files.staged()) {
            if (sb.length > max) { sb.append("(more files - READ them)\n"); break }
            sb.append(Solo.miniDiff(p, files.original(p), c, maxOf(2_000, max / 4))).append("\n\n")
        }
        return sb.toString().trim()
    }

    /** इस काम में कोडर ने कौन-सी फ़ाइलें पढ़ीं - बिना पढ़े मौजूदा फ़ाइल पूरी दोबारा नहीं लिखनी */
    private val readSolo = mutableSetOf<String>()
    /** किफ़ायती मोड: पढ़े हिस्से (फ़ाइल + रेंज + content की पहचान → नतीजे की पहली लाइन) और की गई खोजें */
    private val soloReadSeen = mutableMapOf<String, String>()
    private val soloGrepSeen = mutableSetOf<String>()

    /**
     * 8 दिसंबर 2026 (मालिक: "एक READ में 30,000 अक्षर, बड़ी फ़ाइल पर पहले ढाँचा, एक जवाब के सारे READ 60,000, वही फ़ाइल दोबारा = पुराना"):
     * @return इस READ ने कितने अक्षर जोड़े
     */
    private fun ecoRead(a: Solo.Act.Read, c: String, used: Int, out: StringBuilder): Int {
        val key = CoderEco.readKey(a.path, c, a.from, a.to)
        val seen = soloReadSeen[key]
        if (seen != null && (CoderEco.stillVisible(soloMsgs, seen) || out.contains(seen))) {
            out.append(CoderEco.alreadyRead(a.path, a.from, a.to)).append('\n'); return 0
        }
        val piece = if (CoderEco.wantsOutline(a.path, c, a.from)) CoderEco.outline(a.path, c) else Solo.numbered(a.path, c, a.from, a.to, CoderEco.FILE_CHARS)
        if (used > 0 && used + piece.length > CoderEco.TURN_READ) { out.append(CoderEco.readCapped(a.path)).append('\n'); return 0 }
        out.append(piece).append('\n')
        val head = piece.lineSequence().first()
        if (head.startsWith("----- BEGIN")) {
            readSolo.add(a.path)
            soloReadSeen[key] = head
            val m = Regex("""\(lines (\d+)-(\d+) of (\d+)\)""").find(head)
            if (m != null) {
                memRead[a.path] = "lines ${m.groupValues[1]}-${m.groupValues[2]} of ${m.groupValues[3]}"
                note.read(a.path, c, m.groupValues[1].toInt(), m.groupValues[2].toInt())
            }
        } else memRead.putIfAbsent(a.path, "outline only")
        return piece.length
    }
    private var soloSummary = ""
    /** 2 दिसंबर 2026: एक संदेश के कई काम ([TaskSplit]) - खाली = एक ही काम */
    private var taskList: List<TaskSplit.Item> = emptyList()
    private var issueKey = ""

    /**
     * 2 दिसंबर 2026 (मालिक: "हर काम की हालत बैकएंड में, वहीं से आगे"): कई काम (2+) + GitHub मोड = सूची GitHub Issue में.
     * वही सूची पहले से हो = उसमें ✔ वाले काम पूरे मानो (AI को सिर्फ़ बाकी). सब code से, AI कॉल नहीं. कोई गलती = काम नहीं रुकता
     */
    private suspend fun issueStart() {
        val g = git ?: return
        if (taskList.size < TaskSplit.MIN_ITEMS) return
        try {
            issueKey = IssueTasks.key(taskList)
            val done = IssueTasks.done(g.issueLoad(issueKey))
            if (done.isNotEmpty()) {
                taskList = IssueTasks.apply(taskList, done)
                clock.saved("Issue से पूरे काम")
                ev(Agent.MANAGER, "↩ GitHub Issue में ये काम पहले से पूरे (✔): " + done.sorted().joinToString { "T$it" } + " — दोबारा नहीं करूँगा")
            }
            val url = g.issueSave(issueKey, IssueTasks.title(taskList), IssueTasks.body(taskList, issueKey), close = false)
            if (url.isNotBlank()) ev(Agent.MANAGER, "📋 काम की सूची GitHub Issue में: $url")
            else ev(Agent.MANAGER, "📋 काम की सूची फ़ोन में सेव (${taskList.size} काम) — ऐप बंद हो तब भी यहीं से आगे")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { warn("issue", e) }
    }

    /**
     * 2 दिसंबर 2026 (मालिक: "फ़ीचर हटाने से पहले असर की सूची"): हटाने वाला काम = काम के नामों (CamelCase / snake_case / "उद्धरण")
     * के हर इस्तेमाल की सूची code से (कोड, res, Manifest, strings, tests). AI को खोज के चक्कर नहीं. backup पहले ही बन चुका.
     */
    private suspend fun removalImpact(): String {
        if (!SafePr.removesOldFeature(task)) return ""
        val terms = RemovalImpact.terms(task)
        if (terms.isEmpty()) return ""
        val hits = try { RemovalImpact.find(ws(), terms) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { warn("असर की सूची", e); return "" }
        val rep = RemovalImpact.report(hits)
        if (rep.isBlank()) { ev(Agent.MANAGER, "🔎 हटाने का असर: \"${terms.joinToString()}\" रिपो में कहीं नहीं मिला"); return "" }
        clock.saved("असर की सूची (खोज)")
        ev(Agent.MANAGER, "🔎 हटाने से पहले असर (code से, ${hits.size} जगह)" + (if (backup.isNotBlank()) " — backup: $backup" else "") + ":\n" + rep.take(2_500))
        return "REMOVAL IMPACT (found by code - every place that uses it; remove/adjust ALL of them, nothing may stay broken):\n" + rep.take(6_000) + "\n\n"
    }

    private suspend fun issueEnd(ok: Boolean, pr: String) {
        val g = git ?: return
        if (issueKey.isBlank()) return
        try {
            val all = ok && taskList.all { it.status == TaskSplit.DONE }
            // 6 दिसंबर 2026 (मालिक): सारे काम पूरे = Issue अपने-आप बंद (स्विच चालू हो तब; फ़ोन वाली सूची भी "पूरी")
            val url = g.issueSave(issueKey, IssueTasks.title(taskList), IssueTasks.body(taskList, issueKey, pr.substringBefore(" (")), close = all)
            if (all) ev(Agent.MANAGER, if (url.isNotBlank()) "📋 सारे काम ✔ — GitHub Issue अपने-आप बंद कर दिया" else "📋 सारे काम ✔ (फ़ोन वाली काम-सूची पूरी)")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { warn("issue", e) }
    }

    /** 2 दिसंबर 2026 (मालिक नियम 4): fail पर सिर्फ़ गलती की लाइनें ±20 ([LogSlice]) - पूरा log नहीं */
    private fun lean(log: String): String = LogSlice.around(log).also { if (it.length < log.length) clock.saved("छोटा log", log.length - it.length) }

    /** 2 दिसंबर 2026: समझने वाली पहली कॉल में फ़ाइलों की पूरी सूची नहीं, फ़ोल्डर का छोटा नक्शा ([FileDigest]) */
    private fun digest(list: List<String>): String = FileDigest.of(list.take(listMax)).also { clock.saved("", list.take(listMax).sumOf { it.length + 1 } - it.length) }

    /** एक बदलाव लागू करो (सुरक्षित फ़ाइल / binary / बिना पढ़े पूरी फ़ाइल = मना). @return नतीजा AI के लिए ("OK …" या वजह) */
    private suspend fun soloChange(a: Solo.Act, path: String): String {
        if (!SafePr.askedFor(task, path) && SafePr.isProtected(path)) return "REFUSED $path: protected file (AGENTS.md) - the task did not ask for it"
        if (a !is Solo.Act.Delete && BinaryGuard.isBinary(path)) return "REFUSED $path: binary files (png/webp/jpg/mp3/font…) cannot be written as text. Use a vector drawable / shape XML in res/drawable or draw it in code."
        val cur = files.read(path)
        return when (a) {
            is Solo.Act.Delete -> {
                if (cur == null) "OK $path already does not exist"
                else {
                    // 15 नवंबर 2026 (मालिक: "push रोका: ui/Wallpapers.kt is still used by 9 file(s)" बार-बार): Solo कोडर का DELETE
                    // बिना जाँच stage होता था, फिर push का आख़िरी पहरा पूरा काम रोकता. अब पहले ही वही पक्की जाँच - AI को तुरंत वजह, वह FIND/REPLACE करे
                    val gone = files.staged().filterValues { it == null }.keys + path
                    val block = CodeGuard.deleteProblem(path, cur, ws(), gone)
                    if (block != null) { ev(Agent.REVIEWER, "✗ $path हटाना रोका: यह फ़ाइल अभी भी इस्तेमाल हो रही है"); "REFUSED $path: NOT deleted. $block" }
                    else { files.stage(path, null); changes[path] = "हटाई"; "OK deleted $path" }
                }
            }
            is Solo.Act.Write -> {
                if (cur != null && path !in readSolo && cur.length > 4_000) "REFUSED $path: it already exists and you did not READ it - READ it, then use FIND/REPLACE"
                else {
                    val bad = Syntax.check(path, a.content)
                    files.stage(path, a.content)
                    (if (cur == null) "OK created $path" else "OK rewrote $path") + " (${a.content.lines().size} lines)" + if (bad != null) " - WARNING: $bad" else ""
                }
            }
            is Solo.Act.Edit -> {
                if (cur == null) "FAILED $path: file does not exist (to create it use FILE: + <<<FILE)"
                else {
                    val r = Solo.apply(cur, a.pairs)
                    val now = r.content
                    if (now == null) "FAILED $path (nothing applied):\n" + r.errors.joinToString("\n") { "  - $it" }
                    else if (now == cur) "OK $path (no difference - the REPLACE was the same as FIND)"
                    else {
                        files.stage(path, now)
                        val bad = Syntax.check(path, now)
                        "OK edited $path (${a.pairs.size} change${if (a.pairs.size > 1) "s" else ""})" + if (bad != null) " - WARNING: $bad" else ""
                    }
                }
            }
            else -> "?"
        }
    }

    /** पक्की जाँच + नाम-जाँच (नया code जो नाम बुलाता है वह सच में है?) - सिर्फ़ इस काम की बदली फ़ाइलें */
    private suspend fun soloProblems(): List<String> {
        val staged = files.staged()
        if (staged.isEmpty()) return emptyList()
        val out = staticCheck(staged).toMutableList()
        for ((p, c) in staged) {
            if (c == null || !(p.endsWith(".kt") || p.endsWith(".java"))) continue
            names(p, files.original(p), c).filter { it.sure }.take(8).forEach { out.add("$p: NAME DOES NOT EXIST - " + it.english()) }
        }
        return out
    }

    /** जोड़ी गई बातें उसी एजेंट को (उसी बातचीत में). false = कोड बदलना fail */
    private suspend fun takeAdded(): Boolean {
        val add = inbox?.drain().orEmpty()
        if (add.isEmpty()) return true
        memory.userWords = memory.userWords.trim() + "\n\nUSER ADDED WHILE THE TEAM WAS WORKING (same task):\n" + add.joinToString("\n") { "- $it" }
        acceptance = acceptance + add
        memory.acceptance = acceptance
        task = task + "\n\n" + FollowUp.forAi(add)
        qaOk = false
        ev(Agent.MANAGER, "📩 आपकी नई बात मिली — इसी काम में जोड़ रहा हूँ:\n" + add.joinToString("\n") { "• $it" })
        return soloWork("THE USER ADDED THIS TO THE SAME TASK while you were working - do it too, keep everything already done:\n" +
            add.joinToString("\n") { "- $it" } + "\nThen CHECK and DONE.", Solo.FIX_TURNS)
    }

    /**
     * 4 दिसंबर 2026 ("पहले लोकल, फिर API"): फ़ाइल न मिली = पहले फ़ोन की copy में क्रम से खोज (सटीक → बड़े-छोटे → _ - →
     * एक्सटेंशन → fuzzy → अंदर का नाम), 0 API कॉल. मिली = AI को सही path; नहीं = "नई फ़ाइल" (गलती नहीं, स्क्रीन पर शांत रंग)
     */
    private suspend fun notFoundHint(p: String): String {
        CoderLive.finding(p)
        val paths = try { files.list() } catch (_: Exception) { emptyList() }
        val all = try { files.all() } catch (_: Exception) { null }
        val r = LocalFind.find(p, paths, all?.let { m -> { k: String -> m[k] } })
        CoderLive.countLocal()
        if (r.found) CoderLive.step(LocalFind.screen(r)) else CoderLive.file(p, CoderLive.HOW_NEW)
        return LocalFind.hint(r)
    }

    private suspend fun readFiles(paths: List<String>): String {
        var budget = readBudget
        val out = mutableListOf<String>()
        for (p in paths) {
            val c = files.read(p)
            out.add(when {
                c == null -> "----- $p : FILE NOT FOUND -----" + notFoundHint(p)
                budget <= 0 -> "----- $p : (skipped, read budget used) -----"
                else -> { val part = c.take(minOf(budget, fileChars)); budget -= part.length; note.read(p, c, 1, part.lines().size)
                    "----- BEGIN $p (${c.lines().size} lines)${if (part.length < c.length) " TRUNCATED" else ""} -----\n$part\n----- END $p -----" }
            })
        }
        return out.joinToString("\n\n")
    }

    // ------------------------------------------------------------------ डिबगर
    /** @param missing डिबगर: यह काम कोड में कहीं लिखा ही नहीं (टूटी लाइन नहीं, गायब हिस्सा) */
    data class Diag(val files: List<String>, val missing: Boolean = false)

    // ------------------------------------------------------------------ टेस्टर
    private suspend fun test(rootCause: String): TeamTest {
        ev(Agent.TESTER, "टेस्ट चला रहा हूँ…")
        val staged = files.staged()
        val stat = staticCheck(staged).toMutableList()
        // नवंबर 2026 (तेज़, feature/dk-1112-1236): सुधार ने गलती वाली लाइनें छुई ही नहीं (सिर्फ़ comment/दूसरी लाइनें) = push + CI का
        // 6-10 मिनट वाला राउंड नहीं; उसी असली गलती के साथ सीधे डिबगर को
        if (fast) failBase?.let { fb -> if (failLogCi.isNotBlank()) FixAim.missed(failLogCi, fb, staged)?.let { m ->
            stat.add(m)
            errorLines(failLogCi).takeIf { it.isNotBlank() }?.let { stat.add("EXACT ERROR LINES (previous build):\n$it") }
        } }
        if (stat.isNotEmpty()) return TeamTest(false, "STATIC CHECK FAILED:\n" + stat.joinToString("\n"))
        if (staged.isEmpty()) return TeamTest(false, "NOTHING CHANGED: no file was changed for the task")
        val g = git
        if (g != null) {
            val cm = commitMsg ?: run {
                val o = askJson(Agent.GIT, "TASK: $task\nCHANGES:\n" + changes.entries.joinToString("\n") { "${it.key}: ${it.value}" })
                (o?.optString("commit").orEmpty().ifBlank { "DK: " + task.take(60) } to o?.optString("title").orEmpty().ifBlank { task.take(80) })
                    .also { commitMsg = it }
            }
            val commit = cm.first; val title = cm.second
            ev(Agent.GIT, if (g.prUrl.isBlank()) "branch पर push — PR अभी नहीं, पहले build/tests" else "उसी PR की branch पर push, PR का चेक…")
            val tb = clock.start()
            val r = g.pushAndTest(commit, title, changes.entries.joinToString("\n") { "• ${it.key} — ${it.value}" }, rootCause) { ev(Agent.TESTER, it) }
            ev(Agent.TESTER, "⏱ push + build/tests: ${CoderSpeed.mins(clock.built(tb))}")
            // असली CI fail = यह हालत याद (अगले सुधार में "सीमा ढीली करके पास" पकड़ने को); पास = भूल जाओ
            when (r.ok) { false -> { failBase = HashMap(staged); failLogCi = r.log }; true -> { failBase = null; failLogCi = "" }; null -> {} }
            if (r.ok == null && r.log == NO_CI) {
                noCi = true
                ev(Agent.TESTER, "इस रिपो में GitHub Actions का कोई test/build नहीं — पहले पक्की (बिना AI) जाँच, फिर ड्राई-रन")
                kindCheck(staged)?.let { return it }
                return dryRun(staged, "रिपो में CI नहीं: syntax जाँच + ड्राई-रन")
            }
            return r
        }
        kindCheck(staged)?.let { return it }
        return dryRun(staged, "syntax जाँच + ड्राई-रन (फ़ोन पर build नहीं चलता)")
    }

    /**
     * 2 दिसंबर 2026 (मालिक: "जो code से हो सकता है उसके लिए API कॉल नहीं"): CI नहीं = AI ड्राई-रन से पहले प्रोजेक्ट की तरह
     * के हिसाब से पक्की जाँच ([ProjectKind.staticCheck]: HTML की टूटी लोकल फ़ाइलें, अधूरी HTML, package.json). गलती = AI कॉल के बिना fail.
     */
    private suspend fun kindCheck(staged: Map<String, String?>): TeamTest? {
        val all = try { files.list() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
        val kind = ProjectKind.detect(all)
        val bad = ProjectKind.staticCheck(staged, all)
        val cmds = ProjectKind.commands(kind, all)
        ev(Agent.TESTER, "प्रोजेक्ट: ${kind.hi}" + (if (cmds.isNotEmpty()) " — असली जाँच की commands: " + cmds.joinToString(" → ") else "") +
            if (bad.isEmpty()) "\n✓ पक्की जाँच साफ़ (AI के बिना)" else "")
        if (bad.isEmpty()) return null
        clock.saved("पक्की जाँच")
        return TeamTest(false, "STATIC CHECK FAILED (${kind.name}):\n" + bad.joinToString("\n"))
    }

    /**
     * push से पहले की पक्की जाँच (AI के बिना): syntax, पुराने tests हटे/कमज़ोर नहीं, सुरक्षित फ़ाइलें, UI text, गायब resource/view.
     * टेस्टर ([test]) और एक-दिमाग वाले कोडर की CHECK/DONE ([soloWork]) - दोनों यही इस्तेमाल करते हैं.
     */
    private suspend fun staticCheck(staged: Map<String, String?>): List<String> {
        val stat = mutableListOf<String>()
        // पहले पक्की जाँच: हर बदली फ़ाइल की syntax + पुराने tests हटे/कमज़ोर तो नहीं
        staged.forEach { (p, c) -> if (c != null) Syntax.check(p, c)?.let { stat.add("$p: $it") } }
        val orig = staged.keys.associateWith { files.original(it) }
        stat.addAll(SafePr.testGuard(staged, orig, SafePr.removesOldFeature(task)))
        // नवंबर 2026: पुराने test का assertion बदलना / test fail होने पर सीमा ढीली करना (PR #249) = रोक, code ठीक करो
        // 8 दिसंबर 2026: user ने यही व्यवहार बदलने को कहा हो तो उस बदले code वाले test के assertion बदल सकते हैं (बाकी पर रोक वैसी ही)
        stat.addAll(SafePr.oldAssertsChanged(staged, orig, SafePr.removesOldFeature(task), SafePr.changesBehaviour(task)))
        failBase?.let { stat.addAll(SafePr.goalposts(it, staged, task)) }
        // audit K2: आख़िरी पहरा - कोई सुरक्षित फ़ाइल किसी भी रास्ते से बदली हो (और माँगी न गई हो) तो push नहीं
        SafePr.blockedIn(staged.keys, task).forEach { stat.add("$it: PROTECTED FILE changed but the task did not ask for it — revert this file (AGENTS.md)") }
        stat.addAll(uiTextCheck(staged))
        stat.addAll(prAudit(staged))
        // 2 दिसंबर 2026: हटाई फ़ाइल का नाम (class / R.layout.x) बाकी रिपो में अब भी इस्तेमाल = push से पहले रोक (AI नहीं)
        val gone = staged.filterValues { it == null }.keys
        if (gone.isNotEmpty()) stat.addAll(RemovalImpact.dangling(gone.associateWith { files.original(it) }, ws()))
        return stat
    }

    /** फ़ोन पर build नहीं चलता: पक्की जाँच (हो चुकी) + टेस्टर का कोड को मन में चलाकर देखना */
    private suspend fun dryRun(staged: Map<String, String?>, note: String): TeamTest {
        val body = staged.entries.joinToString("\n\n") { (p, c) -> "----- $p -----\n" + (c ?: "(deleted)").take(fileChars) }
        val o = askJson(Agent.TESTER, "TASK: $task\nACCEPTANCE:\n" + acceptance.joinToString("\n") + "\nCHANGED FILES:\n$body")
            // audit K3: टेस्टर ने (2 बार माँगने पर भी) जवाब नहीं दिया = टेस्ट हुआ ही नहीं - "पास" नहीं मानना
            ?: return TeamTest(null, "", note = DRY_RUN_MISSING)
        val cases = Seven.strings(o.optJSONArray("cases"))
        if (cases.isNotEmpty()) ev(Agent.TESTER, "जाँचे गए हालात:\n" + cases.take(6).joinToString("\n") { "• $it" })
        return if (o.optBoolean("pass", false)) TeamTest(true, "", note = note)
        else TeamTest(false, "DRY-RUN TEST FAILED: " + o.optString("error").ifBlank { "tester found a failing case" })
    }

    // ------------------------------------------------------------------ QA एजेंट
    /** @return कमियाँ (खाली = काम पूरा और सही) */
    /** 2 दिसंबर 2026: इस बार असली CI (link वाला) पास हुआ - तभी AI QA छोड़ी जा सकती है */
    private var ciReal = false

    private suspend fun qa(): List<String> {
        val staged = files.staged()
        ev(Agent.QA, "build पास — अब जाँच रहा हूँ कि हर शर्त सच में पूरी हुई, कुछ नकली/अधूरा तो नहीं, पुराने फ़ीचर सलामत हैं…")
        val hard = mutableListOf<String>()
        staged.forEach { (p, c) -> if (c != null) hard.addAll(SevenPlus.Qa.scan(p, files.original(p), c)) }
        // 2 दिसंबर 2026 (मालिक: "AI कम"): सोलो + CI सच में पास + छोटा बदलाव + पक्की QA जाँच साफ़ = अलग AI QA नहीं
        if (fast && ciReal && CallSaver.qaQuick(staged.map { (p, c) -> Triple(p, files.original(p), c) }, hard, acceptance)) {
            clock.reviewSkipped(); clock.saved("AI QA (छोटा बदलाव, CI पास)")
            ev(Agent.QA, "✓ छोटा बदलाव, build/tests पास, पक्की QA जाँच साफ़ — अलग AI QA नहीं (तेज़)")
            return emptyList()
        }
        val o = askJson(Agent.QA, "USER REQUEST:\n$task\n" + (if (spec.isNotBlank()) "SPEC (approved by the user):\n$spec\n" else if (brief.isNotBlank()) "BRIEF: $brief\n" else "") +
            "ACCEPTANCE:\n" + acceptance.joinToString("\n") { "- $it" } + "\n" +
            (if (notTouch.isNotEmpty()) "MUST STAY UNCHANGED:\n" + notTouch.joinToString("\n") { "- $it" } + "\n" else "") +
            "DIFF:\n" + diffText(staged, maxOf(60_000, big / 4)) + "\n\nCHANGED FILES NOW:\n" +
            staged.entries.joinToString("\n\n") { (p, c) -> "----- $p -----\n" + (c ?: "(deleted)").take(maxOf(30_000, big / 6)) }.take(maxOf(90_000, big / 3)))
        qaChecks = Seven.strings(o?.optJSONArray("checks"))
        qaFix = o?.optString("fix").orEmpty().trim()
        if (qaChecks.isNotEmpty()) ev(Agent.QA, qaChecks.take(8).joinToString("\n") { "• $it" })
        val miss = hard.toMutableList()
        if (o != null && !o.optBoolean("pass", false)) miss.addAll(Seven.strings(o.optJSONArray("missing")).ifEmpty { listOf("QA ने काम अधूरा माना (वजह नहीं बताई)") })
        if (o == null && hard.isEmpty()) ev(Agent.QA, "AI QA का जवाब नहीं मिला — पक्की जाँच (अधूरा/नकली code नहीं) पास")
        if (miss.isEmpty()) ev(Agent.QA, "✓ QA पास — काम पूरा और सही") else ev(Agent.QA, "✗ कमी:\n" + miss.joinToString("\n") { "• ${it.take(200)}" })
        return miss.distinct()
    }

    /** हर बदली फ़ाइल: हटाई / जोड़ी लाइनें */
    private suspend fun diffText(staged: Map<String, String?>, max: Int): String = buildString {
        // v4.4: हटाई/आधी फ़ाइलें सबसे ऊपर, और हर फ़ाइल को बराबर हिस्सा - पहले एक हटाई फ़ाइल की लाइनें पूरी जगह खा जाती थीं,
        // बाकी हटाई फ़ाइलें (Prefs.kt, SettingsActivity.kt) डिबगर को दिखती ही नहीं थीं
        val rows = staged.entries.map { (p, c) -> Triple(p, c, files.original(p)) }
            .sortedByDescending { (_, c, b) -> if (b != null && c == null) 2 else if (CodeGuard.shrunk(b, c)) 1 else 0 }
        val per = (max / rows.size.coerceAtLeast(1)).coerceAtLeast(1_500)
        for ((p, c, before) in rows) {
            val start = length
            append("=== ").append(p).append(when {
                before == null -> " (NEW)"
                c == null -> " (DELETED - whole file, ${CodeGuard.lines(before)} lines were removed)"
                CodeGuard.shrunk(before, c) -> " (MOSTLY EMPTIED: ${CodeGuard.lines(before)} -> ${CodeGuard.lines(c)} lines)"
                else -> ""
            }).append(" ===\n")
            val b = before?.lines().orEmpty(); val a = c?.lines().orEmpty()
            val bs = b.toHashSet(); val asSet = a.toHashSet()
            if (c != null || before == null) {
                val fl = CodeGuard.flips(before, c)
                fl.takeIf { it.isNotEmpty() }?.let { f -> append("!! CONDITION FLIPPED (bug unless the task asks for it):\n"); f.forEach { append("!!   ").append(it).append('\n') } }
                CodeGuard.droppedGuards(before, c).filter { g -> fl.none { it.contains(g) } }.takeIf { it.isNotEmpty() }?.let { d ->
                    append("!! SAFETY / CONDITION REMOVED (check, retry, fallback or catch that no longer exists - a regression unless the task asks to remove it):\n")
                    d.forEach { append("!!   ").append(it).append('\n') }
                }
                b.filter { it !in asSet && it.isNotBlank() }.take(1500).forEach { append("- ").append(it).append('\n') }
                a.filter { it !in bs && it.isNotBlank() }.take(3000).forEach { append("+ ").append(it).append('\n') }
            } else b.filter { it.isNotBlank() }.take(15).forEach { append("- ").append(it).append('\n') }
            if (length - start > per) { setLength(start + per); append("\n…(more lines of $p - read the file)\n") }
            if (length > max) break
        }
    }.take(max)

    private var wsCache: Map<String, String>? = null
    /** पूरा workspace (खोज/नक्शे के लिए) - इस काम के बदलाव समेत */
    private suspend fun ws(): Map<String, String> {
        val base = wsCache ?: (try { workspace() } catch (_: Exception) { emptyMap() }).also { wsCache = it }
        val st = files.staged()
        if (st.isEmpty()) return base
        return HashMap(base).apply { st.forEach { (p, c) -> if (c == null) remove(p) else put(p, c) } }
    }

    // ------------------------------------------------------------------ नाम-जाँच (फ़ाइल पढ़कर, अंदाज़े से नहीं)
    private suspend fun workspace(): Map<String, String> = files.all() ?: run {
        val m = LinkedHashMap<String, String>()
        for (p in files.list().take(listMax)) files.read(p)?.let { m[p] = it }
        m
    }

    private suspend fun names(path: String, before: String?, after: String): List<SevenSymbols.Miss> = try {
        val ws = HashMap(workspace()); ws[path] = after
        SevenSymbols.check(path, before, after, ws, files.whole, ciProven)
    } catch (e: Throwable) { warn("नाम-जाँच ($path)", e); emptyList() }

    /**
     * 2 दिसंबर 2026 (मालिक: "Quiet.note() वाली जगहों में असली गलती दिखाओ"): जाँच का कोई हिस्सा टूटे तो काम चलता रहे,
     * पर गलती चुपचाप न निगले - Quiet में गिनती + स्क्रीन पर एक छोटी लाइन (हर जगह एक ही बार). OutOfMemoryError भी यहीं पकड़ी जाती है
     * (पहले `catch (e: Exception)` उसे नहीं पकड़ता था → ऐप बंद). रुकवाया गया काम (Cancellation) आगे जाता है.
     */
    private val warned = HashSet<String>()
    private fun warn(where: String, e: Throwable) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        if (e is OutOfMemoryError) SevenSymbols.clearCache()
        Quiet.note(e)
        if (synchronized(warned) { warned.add(where.substringBefore(" (")) }) ev(Agent.MANAGER, "⚠ $where नहीं हो पाई — ${e.javaClass.simpleName}" + (e.message?.let { ": " + it.take(140) } ?: "") + " (काम आगे चल रहा है)")
    }

    /**
     * नवंबर 2026 (feature/dk-user-correction-follow-this-1110-1139, 4 CI राउंड): compiler का "Unresolved reference: X" सबूत याद रखो.
     * उस समय की बदली फ़ाइलों में X किस repo-class पर बुलाया गया था -> उस class पर अगला अनजाना नाम भी पक्का रुकेगा
     * (पहले AI रिव्यूअर "Android parent class में होगा" मानकर पास कर देता था).
     */
    private suspend fun learnFromCi(log: String) {
        try {
            val staged = files.staged().filterValues { it != null }.mapValues { it.value!! }
            if (staged.isEmpty()) return
            val p = SevenSymbols.proven(log, staged, workspace())
            if (p.isEmpty) return
            ciProven = ciProven.plus(p)
            memory.found("Compiler proved these names do NOT exist (never use them): ${p.names.take(12).joinToString()}" +
                if (p.types.isNotEmpty()) " (on ${p.types.joinToString()})" else "")
            ev(Agent.REVIEWER, "CI ने ये नाम गढ़े हुए पकड़े: ${p.names.take(8).joinToString()}" +
                (if (p.types.isNotEmpty()) " — अब ${p.types.joinToString()} पर कोई भी अनजाना नाम push से पहले ही रुकेगा" else ""))
        } catch (e: Throwable) { warn("CI से सीख", e) }
    }

    /**
     * नवंबर 2026 (PR #252): layout या ui_en.tsv बदला हो तो UiTextTest वाली जाँच push से पहले यहीं (बिना CI, सेकंडों में).
     * पहले हर गायब शब्द के लिए ~10 मिनट का CI राउंड लगता था और हर राउंड में बस एक शब्द पता चलता था.
     * जिस रिपो में assets/ui_en.tsv नहीं, वहाँ कुछ नहीं.
     */
    private suspend fun uiTextCheck(staged: Map<String, String?>): List<String> {
        val touched = staged.keys.any { (it.contains("/res/layout/") && it.endsWith(".xml")) || it.endsWith("assets/ui_en.tsv") }
        if (!touched) return emptyList()
        return try {
            val list = files.list()
            val tsvPath = list.firstOrNull { it.endsWith("src/main/assets/ui_en.tsv") } ?: return emptyList()
            val tsv = files.read(tsvPath) ?: return emptyList()
            val layouts = LinkedHashMap<String, String>()
            for (p in list) if (p.contains("/main/res/layout/") && p.endsWith(".xml")) files.read(p)?.let { layouts[p] = it }
            val miss = UiText.missing(layouts, tsv)
            if (miss.isEmpty()) emptyList()
            else listOf("$tsvPath: ${miss.size} layout text का English नहीं (UiTextTest fail होगा). हर एक के लिए नई लाइन \"हिंदी<TAB>English\" जोड़ें " +
                "(पहले से मौजूद शब्द दोबारा न जोड़ें, layout का text न बदलें):\n" + miss.take(40).joinToString("\n"))
        } catch (e: Throwable) { warn("UI text जाँच", e); emptyList() }
    }

    /**
     * नवंबर 2026 (PR #252): पूरे बदलाव की पक्की जाँच (PrAudit) - दोहराए शब्द, गायब किए पुराने बटन, बेजान नए बटन,
     * बेकार layout/raw/drawable/dependency. पहले reviewer हर step अलग देखता था, ये पूरे PR को main के मुकाबले देखता है.
     */
    private suspend fun prAudit(staged: Map<String, String?>): List<String> = try {
        val base = files.all()
        val all = base?.let { HashMap(it).apply { staged.forEach { (p, c) -> if (c == null) remove(p) else put(p, c) } } }
        val low = task.lowercase()
        val hide = SafePr.removesOldFeature(task) || listOf("छिपा", "छुपा", "hide", "gone", "chhupa", "chupa").any { low.contains(it) }
        val orig = HashMap<String, String?>(); for (p in staged.keys) orig[p] = files.original(p)
        val audit = PrAudit.audit(staged, { p -> orig[p] }, all, hide)
        // नवंबर 2026: इस्तेमाल किया resource / custom View सच में है? नई फ़ाइल कहीं इस्तेमाल? बिन माँगी नई library?
        val refs = if (all == null || !files.whole) emptyList() else {
            val skipped = try { files.skippedPaths() } catch (_: Exception) { emptySet() }
            RefCheck.missingResources(staged, { p -> orig[p] }, all, skipped, hint = true) + RefCheck.missingViews(staged, { p -> orig[p] }, all) +
                RefCheck.deadNewCode(staged, { p -> orig[p] }, all)
        }
        (audit + refs + RefCheck.unaskedDependencies(staged, { p -> orig[p] }, task)).distinct()
    } catch (e: Throwable) { warn("PR की पूरी जाँच", e); emptyList() }

    /** CI log की गलती = रिपो में न मौजूद resource? (सिर्फ़ GitHub मोड, पूरा रिपो हो तब) */
    private suspend fun resourceNote(log: String): String = try {
        if (!files.whole) "" else RefCheck.ciMissing(log, ws(), try { files.skippedPaths() } catch (_: Exception) { emptySet() })
    } catch (e: Throwable) { warn("CI resource जाँच", e); "" }

    /** log से असली एरर लाइनें (Kotlin "e: file:line", error:, FAILED, Exception). नवंबर 2026: path रिपो वाले (CI/Codespace के नहीं) */
    private fun errorLines(log: String): String = log.lines().map { BuildLog.clean(it).trim() }.filter { l ->
        l.startsWith("e: ") || l.contains("error:", true) || l.contains("Unresolved reference") || l.contains("FAILED") ||
            l.contains("AssertionError") || l.contains("Exception:") || l.startsWith("STATIC CHECK") || l.startsWith("DRY-RUN") || l.startsWith("AUDIT ")
    }.distinct().take(8).joinToString("\n") { it.take(240) }

    // ------------------------------------------------------------------ मदद
    private suspend fun askJson(a: Agent, user: String): JSONObject? {
        val msgs = mutableListOf("user" to user)
        for (t in 0..1) {
            val reply = aiAsk(a, Seven.Prompts.of(a), msgs)
            Seven.json(reply)?.let { return it }
            // 8 दिसंबर 2026 (किफ़ायती मोड): पूरी request दोबारा नहीं - सिर्फ़ ग़लत जवाब + "सिर्फ़ सही JSON दो" (format सिस्टम में है)
            if (eco) { msgs.clear(); msgs.addAll(CoderEco.jsonRetry(reply)); continue }
            msgs.add("model" to reply); msgs.add("user" to "Reply ONLY valid JSON in the required format.")
        }
        return null
    }

    /** रुकना पड़ा (वही गलती 3 बार / 8 राउंड): क्या-क्या आज़माया + शक कहाँ है */
    private fun stuckNote(last: String): String = "\nक्या-क्या आज़माया:\n" +
        (tried.takeLast(10).ifEmpty { listOf("कोडर → रिव्यूअर → टेस्टर → डिबगर चक्र") }).joinToString("\n") { "• $it" } +
        "\nशक: जड़ शायद वह नहीं जो अब तक मानी गई (या ज़रूरी code/फ़ाइल रिपो में नहीं) — एरर: ${last.take(200)}" +
        // 8 दिसंबर 2026 (Edge Glow काम): पुराना unit test fail = अक्सर वह ठीक वही पुराना व्यवहार माँगता है जो आपने बदलने को कहा
        (if (Regex("""Test\b.*\bFAILED|AssertionError""").containsMatchIn(last))
            "\nसंभव वजह: कोई पुराना test अब भी वही पुराना व्यवहार माँग रहा है जो आपने बदलने को कहा था। ऐसा हो तो काम में साफ़ लिखें: " +
                "\"पुराना test भी नए व्यवहार के हिसाब से बदलो\" — तब एजेंट सिर्फ़ उसी बदले code वाले test की शर्तें बदल सकेगा" else "")

    private suspend fun finish(testOk: Boolean?, problem: String, pr: String = git?.prUrl.orEmpty()): Outcome {
        if (problem.isNotBlank()) ev(Agent.MANAGER, (if (testOk == null) "⚠ " else "✗ ") + problem)
        if (taskList.isNotEmpty()) {
            val before = taskList.filter { it.status == TaskSplit.DONE }.map { it.no }.toSet()
            taskList = IssueTasks.apply(TaskSplit.fromSummary(taskList, soloSummary, problem.isBlank() && testOk != false), before)
            ev(Agent.MANAGER, "📋 हर काम की हालत:\n" + TaskSplit.hindi(taskList))
            issueEnd(testOk == true, pr)
        }
        sink(Agent.MANAGER, clock.report())   // नवंबर 2026: समय कहाँ गया (अगली बार धीमेपन की वजह साफ़)
        when (testOk) {
            true -> note.state("✅ काम पूरा — build/tests पास, PR review के लिए तैयार", "merge सिर्फ़ आपकी हाँ से (\"हाँ, merge करो\")")
            false -> note.state("❌ रुका: " + problem.take(160), "\"आगे करो\" — यही काम-कॉपी पढ़कर वहीं से")
            null -> note.state("⏳ अधूरा: " + problem.take(160), "checks/नतीजा पूरा होने पर \"आगे करो\"")
        }
        pushNote()
        val lt = lastTest
        val chk = when {
            git == null -> null
            noCi -> Seven.CheckState.NONE
            testOk == true -> Seven.CheckState.PASS
            lt == null -> Seven.CheckState.NONE
            lt.ok == false -> Seven.CheckState.FAIL
            else -> Seven.CheckState.RUNNING
        }
        var rep = Seven.report(task, mode, changes.entries.map { it.key to it.value }, bugs, testOk,
            if (testOk == true) passNote else problem.take(300), pr, backup, chk, lt?.url.orEmpty(),
            if (changes.isEmpty() && pr.isBlank()) "कोई code नहीं बदला, इसलिए PR नहीं बना" else git?.prNote.orEmpty())
        if (full) {
            if (qaChecks.isNotEmpty()) rep += "\n\n✅ QA की जाँच (टेस्टर):\n" + qaChecks.take(8).joinToString("\n") { "• $it" }
            if (perfNotes.isNotEmpty()) rep += "\n\n⚡ परफॉरमेंस के सुझाव (रिव्यूअर, ज़रूरी नहीं):\n" + perfNotes.take(5).joinToString("\n") { "• $it" }
            if (testOk == true && git != null) rep += "\n\n🚀 डिप्लॉयमेंट (गिट/रिलीज़): \"हाँ, merge करो\" / \"Merge करें\" कहने पर ही — PR दोबारा जाँच → merge → APK build → " +
                "release में APK सच में है, यह पक्का करके version बताऊँगा। आपकी हाँ के बिना कुछ merge या release नहीं होगा।"
        }
        if (soloSummary.isNotBlank()) rep += "\n\n🧠 कोडर ने क्या किया:\n" + soloSummary.take(1_200)
        if (testOk != true && problem.isNotBlank()) rep += "\n\n• रुकने की वजह: $problem" +
            if (mode == Seven.Mode.GITHUB) "\n• main अछूता है${if (backup.isNotBlank()) ", backup: $backup" else ""}। आगे क्या करूँ, बताइए।" else ""
        // यूज़र को सिर्फ़ छोटी रिपोर्ट: हुआ/नहीं, API चली/नहीं, वजह, हल. पूरी रिपोर्ट (ऊपर) डिबग लॉग के लिए
        val why = if (testOk == true) "" else problem.ifBlank { lt?.note.orEmpty() }.ifBlank { lt?.log.orEmpty() }
        val short = ShortReport.text(testOk, why, pr.substringBefore(" ("), git != null)
        // v5.2: काम ख़त्म → मैनेजर समझाने वाले से नतीजा बतवाता है (असली नतीजे से, बिना AI - कुछ बनाया हुआ नहीं)
        val told = Seven.resultExplain(testOk, changes.entries.map { it.key to it.value }, bugs, problem, lt?.note.orEmpty(),
            tried, pr.substringBefore(" ("), git != null)
        ev(Agent.MANAGER, "काम ख़त्म → ${Seven.Member.EXPLAINER.label} नतीजा बताएगा")
        // नवंबर 2026 (मालिक): "समझाने वाला सिर्फ़ बदली फ़ाइल बताता है" - अब असली diff पढ़कर: क्या/क्यों बदला, कैसे चलेगा, बग कहाँ था, कैसे जाँचें
        // 7 दिसंबर 2026: 0 फ़ाइल बदली हो तो AI-समझाना नहीं - वह बिना diff के "यह कैसे काम करेगा" की मनगढ़ंत योजना लिखता था
        val deep = if (aiResult && changes.isNotEmpty()) explainResult(testOk, problem, lt?.note.orEmpty()) else null
        val shown = if (deep != null) "${Seven.Member.EXPLAINER.icon} ${Seven.Member.EXPLAINER.hi} — क्या हुआ, कैसे हुआ, आसान भाषा में:\n$deep\n\n$told" else told
        ev(Agent.EXPLAINER, shown)
        rep += "\n\n" + shown
        val brief = MergeBrief.text(short, task, changes.entries.map { it.key to it.value }, deep.orEmpty(), told.substringAfter('\n', told),
            testOk, pr.substringBefore(" ("), git != null, if (testOk == true) passNote else "", backup,
            coder = soloSummary, shots = if (changes.isEmpty()) "" else Shots.reportNote(changes.keys, git != null))
        // 8 दिसंबर 2026 (मालिक: "हर काम के अंत में तालिका ... चैट में दिखे और काम-कॉपी में भी"; किफ़ायती मोड)
        if (eco && callLog.calls > 0) {
            val tbl = callLog.table()
            ev(Agent.MANAGER, tbl + if (callLog.rows.any { it.u != null } && callLog.cacheUnknown()) "\n(इस provider ने cache hit की गिनती नहीं भेजी)" else "")
            note.calls = tbl
            pushNote()
            saveMem()
        }
        return Outcome(rep, files.staged(), testOk, mode, short = short, brief = brief)
    }
}

/** नॉर्मल मोड की फ़ाइलें: user के भेजे कोड (मूल) + इस काम में बदली/नई (फ़ोन की memory में) */
class MemoryFiles(initial: Map<String, String>) : TeamFiles {
    private val orig = LinkedHashMap(initial)
    private val stagedMap = linkedMapOf<String, String?>()
    override suspend fun list() = (orig.keys + stagedMap.filterValues { it != null }.keys).distinct().filter { stagedMap[it] != null || it !in stagedMap }
    override suspend fun read(path: String) = if (path in stagedMap) stagedMap[path] else orig[path]
    override suspend fun original(path: String) = orig[path]
    override suspend fun stage(path: String, content: String?) { stagedMap[path] = content }
    override fun staged(): Map<String, String?> = LinkedHashMap(stagedMap)
    override suspend fun all(): Map<String, String> = LinkedHashMap<String, String>().apply {
        putAll(orig); stagedMap.forEach { (p, c) -> if (c == null) remove(p) else put(p, c) }
    }
}
