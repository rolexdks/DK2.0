package com.dk.assistant

/**
 * 15 दिसंबर 2026 (मालिक: "काम चलते समय स्क्रीन पर छोटा सा पॉपअप - DK का लोगो, नोटबुक की तरह काम लिखे जाएँ, हर काम के आगे
 * गोल निशान, काम हो जाए तो उसमें ✓, 4 लाइन तक दिखे बाकी अंदर ही स्क्रोल, नीचे Stop बटन; DK ऐप खुला हो तो नहीं").
 *
 * pure (Android नहीं = JVM test): [Book] = नोटबुक की पंक्तियाँ. हर टिक पर [Book.sync] असली चलते कामों ([Src]) से पंक्तियाँ बनाता/
 * बदलता है. काम हो गया = ✓ और [KEEP_MS] बाद पंक्ति धीरे से निकल जाती है (अगला काम उसी तरह आता है). [TaskPad] इसे स्क्रीन पर दिखाता है.
 */
object TaskPadCore {
    /** नोटबुक में एक साथ इतनी लाइन दिखें - बाकी उसी डिब्बे के अंदर स्क्रोल */
    const val VISIBLE_LINES = 4
    /** काम पूरा / रुका = इतनी देर ✓ / ✕ के साथ दिखे, फिर धीरे से हटे */
    const val KEEP_MS = 3_500L
    /** नोटबुक में ज़्यादा से ज़्यादा इतनी पंक्तियाँ (पुरानी खत्म वाली पहले हटें) */
    const val MAX_ROWS = 30

    enum class State(val mark: String, val hi: String) {
        PENDING("○", "बाकी है"),
        RUNNING("◌", "चल रहा है"),
        WAITING("◌", "आपका इंतज़ार"),
        DONE("✓", "हो गया"),
        FAILED("!", "नहीं हो पाया"),
        CANCELLED("✕", "रोक दिया");

        val active get() = this == PENDING || this == RUNNING || this == WAITING
    }

    /** अभी का एक असली काम (कतार का हिस्सा / फ़ोन वाला काम / DK कंप्यूटर…) */
    data class Src(val id: String, val title: String, val status: String, val state: State, val at: Long = 0L)

    data class Row(val id: String, val title: String, val status: String, val state: State, val at: Long, val endedAt: Long = 0L)

    private fun clean(t: String, max: Int) = t.replace(Regex("\\s+"), " ").trim().take(max)

    /** पंक्ति की दूसरी लाइन: असली कदम, न हो तो हालत ("चल रहा है" / "हो गया") */
    fun statusLine(r: Row): String = when {
        r.state == State.DONE || r.state == State.CANCELLED -> r.state.hi
        r.status.isNotBlank() -> r.status
        else -> r.state.hi
    }

    /** पॉपअप दिखे? DK ऐप सामने नहीं + नोटबुक में कुछ है + Settings में बंद नहीं */
    fun wanted(prefOn: Boolean, inApp: Boolean, rows: List<Row>): Boolean = prefOn && !inApp && rows.isNotEmpty()

    /** Stop बटन तभी काम का जब कुछ चल रहा हो */
    fun canStop(rows: List<Row>): Boolean = rows.any { it.state.active }

    /** डिब्बे की ऊँचाई कितनी लाइनों की: 1..[VISIBLE_LINES] (ज़्यादा = स्क्रोल) */
    fun lines(rows: List<Row>): Int = rows.size.coerceIn(1, VISIBLE_LINES)

    /** ऊपर लिखा: "DK • 2/5 काम" */
    fun header(rows: List<Row>): String {
        if (rows.isEmpty()) return "DK"
        val done = rows.count { it.state == State.DONE }
        return "DK • $done/${rows.size} काम"
    }

    /** TaskStatus की हालत -> नोटबुक की हालत */
    fun of(s: TaskStatus.State): State = when (s) {
        TaskStatus.State.RUNNING -> State.RUNNING
        TaskStatus.State.WAITING -> State.WAITING
        TaskStatus.State.DONE -> State.DONE
        TaskStatus.State.NOT_DONE, TaskStatus.State.FAILED -> State.FAILED
        TaskStatus.State.CANCELLED -> State.CANCELLED
    }

    /**
     * कतार ("ये करो, फिर वो करो"): हर बोला गया काम अलग पंक्ति. [texts] = सारे काम क्रम से, [results] = जो हो चुके (ok?),
     * [step] = अभी वाले काम का असली कदम.
     */
    fun queueRows(base: String, texts: List<String>, results: List<Boolean>, step: String, stopped: Boolean, whys: List<String> = emptyList()): List<Src> =
        texts.mapIndexed { i, t ->
            val st = when {
                i < results.size -> if (results[i]) State.DONE else State.FAILED
                stopped -> State.CANCELLED
                i == results.size -> State.RUNNING
                else -> State.PENDING
            }
            // 15 दिसंबर 2026: नहीं हुआ काम = वजह भी ("❌ नहीं हुआ - ऐप फ़ोन में नहीं मिला")
            Src("$base:$i", t, when { st == State.RUNNING -> step; st == State.FAILED -> whys.getOrNull(i).orEmpty(); else -> "" }, st)
        }

    /**
     * 15 दिसंबर 2026 (मालिक: "हर काम के आगे ⏳ चल रहा है / ✅ हुआ / ❌ नहीं हुआ"): दूसरी लाइन के आगे का निशान
     * (गोल घेरे वाला ✓ पहले जैसा)
     */
    fun emoji(s: State): String = when (s) {
        State.RUNNING, State.WAITING -> "⏳"
        State.DONE -> "✅"
        State.FAILED, State.CANCELLED -> "❌"
        State.PENDING -> "○"
    }

    /** दूसरी लाइन: "⏳ 2/4 • ..." / "✅ हो गया" / "❌ नहीं हो पाया - वजह" */
    fun badgeLine(r: Row, shown: String): String = "${emoji(r.state)} " +
        if (r.state == State.FAILED && r.status.isNotBlank()) "${State.FAILED.hi} - ${r.status}" else shown

    class Book {
        private val list = ArrayList<Row>()
        fun rows(): List<Row> = synchronized(this) { list.toList() }
        fun clear() = synchronized(this) { list.clear() }

        /**
         * असली काम [srcs] से नोटबुक बदलो. नया काम = नीचे जुड़े; चलता काम [srcs] से गायब = खत्म (✓, या "सब रोको" के बाद ✕).
         * [stoppedAt] = आख़िरी बार कब "सब काम रोको" / Stop बटन. return = पंक्तियाँ.
         */
        fun sync(srcs: List<Src>, now: Long, stoppedAt: Long = 0L): List<Row> = synchronized(this) {
            val seen = HashSet<String>()
            for (s in srcs) {
                if (s.title.isBlank() || !seen.add(s.id)) continue
                val i = list.indexOfFirst { it.id == s.id }
                val title = clean(s.title, 90)
                val status = clean(s.status, 120)
                if (i < 0) {
                    // पहले से खत्म काम (पॉपअप आने से पहले का) नोटबुक में नया न बने
                    if (s.state.active) list.add(Row(s.id, title, status, s.state, if (s.at > 0) s.at else now))
                    continue
                }
                val o = list[i]
                val ended = if (!s.state.active) (if (o.state.active || o.endedAt == 0L) now else o.endedAt) else 0L
                list[i] = o.copy(title = title, status = status.ifBlank { if (s.state.active) o.status else "" }, state = s.state, endedAt = ended)
            }
            for (i in list.indices) {
                val o = list[i]
                if (o.id in seen || !o.state.active) continue
                val st = if (stoppedAt > 0 && stoppedAt >= o.at) State.CANCELLED else State.DONE
                list[i] = o.copy(state = st, endedAt = now)
            }
            list.removeAll { !it.state.active && now - it.endedAt > KEEP_MS }
            while (list.size > MAX_ROWS) {
                val k = list.indexOfFirst { !it.state.active }
                if (k < 0) list.removeAt(0) else list.removeAt(k)
            }
            list.toList()
        }

        /** Stop बटन / "रुको" = हर चलती पंक्ति तुरंत ✕ (असली रोकना [StopAll.now] करता है) */
        fun stopAll(now: Long): List<Row> = synchronized(this) {
            for (i in list.indices) if (list[i].state.active) list[i] = list[i].copy(state = State.CANCELLED, endedAt = now)
            list.toList()
        }
    }
}
