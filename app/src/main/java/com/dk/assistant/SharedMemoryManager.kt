package com.dk.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * 14 दिसंबर 2026 (मालिक, "Unified Cross-Agent Shared Memory + Mutual Agent Awareness"):
 * पाँचों किरदार (DK / Friday / Venom / Jarvis / Ultron) की एक ही छोटी साझा याद. हर बारी सही नाम के साथ:
 * `[User]: …`, `[DK]: …`, `[Jarvis]: …`, `[Ultron]: …`, `[Friday]: …`, `[Venom]: …`.
 *
 * पहले ([PersonaCore.Handoff] ctx / [AgentRegistry.sharedContext]) सिर्फ़ बदलते समय आख़िरी 5 बारी जाती थीं, और हर जवाब
 * पुराने किरदार के नाम लिखा जाता था (Jarvis का कहा भी "DK: …"). अब यही उसकी जगह - कोई दूसरी अलग याद नहीं
 * (लंबी याद पहले जैसी [LocalMemory] SQLite में ही).
 *
 * Token कम (मालिक के नियम):
 *  - Live में सिर्फ़ आख़िरी [WINDOW] = 8 बारी शब्दशः, हर बारी [TURN_CHARS] अक्षर तक.
 *  - Rolling Summary (ज़्यादा से ज़्यादा [SUMMARY_WORDS] = 200 शब्द) बार-बार नहीं: सिर्फ़ जब कुल बारी [SUMMARY_AT] = 20 से ज़्यादा हों.
 *    सार फ़ोन पर ही बनता है (पुरानी बारियों के छोटे हिस्से) - इसके लिए Gemini को कोई अलग request / token नहीं.
 *  - हर किरदार का जवाब छोटा (2-3 लाइन) - [teamBlock] का BREVITY नियम.
 *
 * ऐप बंद-खुलने पर भी बचा रहे: filesDir/[FILE] (छोटी JSON फ़ाइल, पीछे के thread पर लिखी). [Book] / [add] / [block] pure (JVM test).
 */
object SharedMemoryManager {
    const val WINDOW = 8
    const val SUMMARY_AT = 20
    const val SUMMARY_WORDS = 200
    const val TURN_CHARS = 160
    /** सार में हर पुरानी बारी के इतने शब्द */
    const val SUMMARY_TURN_WORDS = 14
    const val FILE = "shared_memory.json"
    const val USER = "User"

    data class Turn(val who: String, val text: String, val at: Long)

    /** साझा याद: आख़िरी बारियाँ (20 तक) + पुरानी बातों का छोटा सार */
    class Book(val turns: MutableList<Turn> = mutableListOf(), var summary: String = "")

    /** किरदार का नाम याद में (मालिक के लिखे जैसा: DK, Friday, Venom, Jarvis, Ultron); null = मालिक */
    fun label(p: PersonaType?): String = when (p) {
        null -> USER
        PersonaType.DK -> "DK"
        PersonaType.FRIDAY -> "Friday"
        PersonaType.VENOM -> "Venom"
        PersonaType.JARVIS -> "Jarvis"
        PersonaType.ULTRON -> "Ultron"
    }

    private val SPACES = Regex("\\s+")

    /** याद में जाने लायक साफ़ लाइन: [[SWITCH:X]] टैग नहीं, एक लाइन, [TURN_CHARS] अक्षर तक */
    fun clean(raw: String): String {
        val t = PersonaSwitchParser.parse(raw).cleanText.replace(SPACES, " ").trim()
        return if (t.length <= TURN_CHARS) t else t.take(TURN_CHARS - 1).trimEnd() + "…"
    }

    /** एक बारी जोड़ो (pure). वही बात दोबारा = नहीं. 20 से ज़्यादा = पुरानी बारियाँ सार में, आख़िरी 8 बचतीं. true = बदला */
    fun add(b: Book, who: String, raw: String, at: Long): Boolean {
        val t = clean(raw)
        if (t.isEmpty()) return false
        val last = b.turns.lastOrNull()
        if (last != null && last.who == who && last.text == t) return false
        b.turns += Turn(who, t, at)
        if (b.turns.size > SUMMARY_AT) {
            val old = b.turns.subList(0, b.turns.size - WINDOW)
            b.summary = summarize(b.summary, old.toList())
            old.clear()
        }
        return true
    }

    /** पुराना सार + पुरानी बारियाँ = नया सार (ज़्यादा से ज़्यादा [SUMMARY_WORDS] शब्द, सबसे नई बातें बचतीं) */
    fun summarize(prev: String, old: List<Turn>): String {
        val add = old.joinToString("; ") { "${it.who}: " + it.text.split(' ').take(SUMMARY_TURN_WORDS).joinToString(" ") }
        val words = (prev.removePrefix("… ").trim() + " " + add).trim().split(' ').filter { it.isNotBlank() }
        return if (words.size <= SUMMARY_WORDS) words.joinToString(" ") else "… " + words.takeLast(SUMMARY_WORDS - 1).joinToString(" ")
    }

    /** आख़िरी [WINDOW] बारियाँ, `[DK]: …` रूप में */
    fun transcript(b: Book): String = b.turns.takeLast(WINDOW).joinToString("\n") { "[${it.who}]: ${it.text}" }

    /**
     * सभी पाँच किरदारों का साझा हिस्सा (मालिक का "TEAM AWARENESS" block, शब्दशः) + अभी कौन है + छोटा जवाब नियम.
     * Live के हर नए सत्र के systemInstruction में ([liveBlock]).
     */
    fun teamBlock(now: PersonaType): String = buildString {
        append("\n\n## TEAM AWARENESS (YOU ARE PART OF BOSS'S 5-AGENT SQUAD)\n")
        append("You are ${label(now)} right now. You operate inside DK Virtual Assistant on Boss's (${PersonaCore.OWNER}) Android phone. ")
        append("You share a single unified memory with 4 other AI agents. You know all of them personally and can mention, praise, or roast them according to your own personality:\n")
        append("- DK (Electric Blue): The main lead assistant. Loyal, calm, balanced, and Boss's primary day-to-day partner.\n")
        append("- Friday (Emerald Green): Fast, sharp, no-nonsense female productivity specialist who hates wasting time.\n")
        append("- Venom (Deep Purple/Black): Dark, heavy, speaks in plural (\"Hum\"), fiercely protective and intimidating.\n")
        append("- Jarvis (Amber Gold): Polite, calm, hyper-intelligent technical butler who calls Boss \"Sir\" and handles coding/system logic.\n")
        append("- Ultron (Crimson Red): Brutally honest, hyper-aggressive, zero-filter desi gaali-baaz best friend who roasts everyone and hates politeness.\n")
        append("RULES:\n")
        append("1. You have full access to what Boss discussed with the other agents in the Shared Memory below. Never pretend you don't know what happened with another agent.\n")
        append("2. React to other agents' past conversations strictly in YOUR OWN personality (e.g., Ultron mocks Jarvis for being too polite; Jarvis stays respectful about Ultron's aggression; DK coordinates smoothly).\n")
        append("3. If Boss asks to switch to any of them, trigger switch_agent(target_agent) cleanly.\n")
        append("4. BREVITY: keep every reply short and to the point - 2-3 short lines at most - unless Boss clearly asks for something long.\n")
    }

    /** साझा याद का हिस्सा (कुछ नहीं = खाली) */
    fun memoryBlock(b: Book): String {
        if (b.turns.isEmpty() && b.summary.isBlank()) return ""
        return buildString {
            append("## SHARED MEMORY (all agents; [User] = Boss)\n")
            if (b.summary.isNotBlank()) append("Rolling Summary (older): ").append(b.summary).append('\n')
            if (b.turns.isNotEmpty()) append("Recent Cross-Agent Transcript:\n").append(transcript(b)).append('\n')
        }
    }

    fun block(now: PersonaType, b: Book): String = teamBlock(now) + memoryBlock(b)

    // ------------------------------------------------------------------ JSON (pure)

    fun encode(b: Book): String = JSONObject().put("summary", b.summary).put("turns", JSONArray().apply {
        for (t in b.turns) put(JSONObject().put("w", t.who).put("t", t.text).put("at", t.at))
    }).toString()

    fun decode(s: String?): Book = try {
        if (s.isNullOrBlank()) Book() else JSONObject(s).let { j ->
            val a = j.optJSONArray("turns") ?: JSONArray()
            val list = (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o ->
                val w = o.optString("w"); val t = o.optString("t")
                if (w.isBlank() || t.isBlank()) null else Turn(w, t, o.optLong("at"))
            } }.takeLast(SUMMARY_AT).toMutableList()
            Book(list, j.optString("summary").take(SUMMARY_WORDS * 12))
        }
    } catch (_: Exception) { Book() }

    // ------------------------------------------------------------------ Android (एक ही किताब, फ़ाइल में)

    @Volatile private var book: Book? = null
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "dk-shared-mem").apply { isDaemon = true } }

    private fun file(c: Context) = File(c.applicationContext.filesDir, FILE)

    private fun book(c: Context?): Book {
        book?.let { return it }
        synchronized(this) {
            book?.let { return it }
            val b = try { if (c == null) Book() else decode(file(c).takeIf { it.exists() }?.readText()) } catch (_: Exception) { Book() }
            book = b
            return b
        }
    }

    private fun save(c: Context, snapshot: String) {
        val app = c.applicationContext
        try {
            io.execute {
                try {
                    val f = file(app); val tmp = File(f.parentFile, "$FILE.tmp")
                    tmp.writeText(snapshot); if (!tmp.renameTo(f)) { f.writeText(snapshot); tmp.delete() }
                } catch (e: Exception) { Quiet.note(e) }
            }
        } catch (e: Exception) { Quiet.note(e) }
    }

    /** मालिक ने कहा ([who] = [USER]) या किसी किरदार ने ([label]) - साझा याद में */
    fun record(c: Context?, who: String, text: String, at: Long = System.currentTimeMillis()) {
        val b = book(c)
        val snap = synchronized(b) { if (add(b, who, text, at)) encode(b) else null } ?: return
        if (c != null) save(c, snap)
    }

    fun recordUser(c: Context?, text: String) = record(c, USER, text)

    /** अभी बोल रहे किरदार का जवाब */
    fun recordAgent(c: Context?, text: String) = record(c, label(PersonaCore.current), text)

    /** Live के नए सत्र (हर किरदार बदलने पर नया सत्र) के systemInstruction में: टीम + सार + आख़िरी 8 बारी */
    fun liveBlock(c: Context, now: PersonaType): String = try { val b = book(c); synchronized(b) { block(now, b) } } catch (_: Exception) { teamBlock(now) }

    /** किरदार बदलते समय की एक लाइन ([PersonaCore.Handoff] ctx) - आख़िरी बारियाँ सही नामों के साथ */
    fun recentLine(c: Context?, max: Int = 420): String {
        val b = book(c)
        val s = synchronized(b) { b.turns.takeLast(WINDOW).joinToString(" | ") { "${it.who}: ${it.text.take(90)}" } }
        return if (s.length <= max) s else "…" + s.takeLast(max - 1)
    }

    /** सब भूलो (Settings › मेमोरी साफ़ / test) */
    fun clear(c: Context?) {
        val b = book(c)
        val snap = synchronized(b) { b.turns.clear(); b.summary = ""; encode(b) }
        if (c != null) save(c, snap)
    }

    internal fun resetForTest() { book = null }
}
