package com.dk.assistant.dkai.core

/**
 * 29 नवंबर 2026 (मालिक: "DK AI - ADVANCED 3D PARTICLE CORE ENGINE"): Core की हालत.
 * [prio] = कौन ऊपर: एक साथ दो हालत हों (जैसे बोलते समय याद सेव) तो बड़ा prio दिखता है, छोटा पीछे रुका रहता है
 * और ऊपर वाली ख़त्म होते ही अपने-आप लौट आता है.
 */
enum class CoreState(val prio: Int, val label: String) {
    IDLE(0, "IDLE"),
    CALM(10, "CALM"),
    ACTIVE(20, "ACTIVE"),
    THINKING(30, "THINKING"),
    PROCESSING(40, "PROCESSING"),
    LISTENING(50, "LISTENING"),
    MEMORY_RETRIEVING(60, "MEMORY"),
    MEMORY_SAVING(61, "MEMORY"),
    SPEAKING(70, "SPEAKING"),
    SECURE(80, "SECURE"),
}

/**
 * एक जगह से Core की हालत - सिर्फ़ असली घटनाओं से, कभी "अंदाज़े वाले टाइमर" से नहीं:
 *
 *  - **आधार हालत** ([setBase]): होम का असली voice status (DkaiCore.Status) - LISTENING / THINKING / SPEAKING / PROCESSING …
 *    [fromStatus] उसे Core की हालत में बदलता है. यह हर `render()` पर आता है (Live / माइक / TTS की असली हालत से).
 *  - **थोड़ी देर वाली हालत** ([begin] / [end]): याद सेव हो रही (MEMORY_SAVING), याद खोजी जा रही (MEMORY_RETRIEVING),
 *    सुरक्षा जाँच सच में चल रही (SECURE). जिस कोड में असली काम होता है वही [begin] करता है और काम ख़त्म होने पर
 *    (finally में) [end] - नतीजा [end] के `ok` में. SECURE की "सफल" चमक सिर्फ़ `ok = true` पर ([secureOk]).
 *  - **टाइमर सिर्फ़ दिखने के लिए**: फ़ोन पर याद 2 ms में सेव हो जाती है - इतनी छोटी हालत आँख को नहीं दिखती, इसलिए
 *    [end] के बाद भी हालत कम से कम [MIN_SHOW_MS] तक दिखती है. और [end] कभी न आए (crash) तो [MAX_HOLD_MS] बाद हटती है
 *    ताकि Core कभी अटके नहीं. हालत *तय* हमेशा घटना से होती है.
 *
 * Android import नहीं - JVM test ([DKCoreStateManagerTest]). सब फ़ील्ड @Volatile / synchronized: UI thread लिखता है,
 * GL thread हर frame [current] पढ़ता है (कोई allocation नहीं).
 */
object DKCoreStateManager {
    const val MIN_SHOW_MS = 900L
    const val MAX_HOLD_MS = 12_000L
    /** SECURE सफल होने पर "पक्का" वाली चमक कितनी देर (सफलता असली होने के बाद ही) */
    const val SECURE_OK_SHOW_MS = 1_400L

    private class Slot(var state: CoreState? = null, var since: Long = 0L, var endAt: Long = -1L, var ok: Boolean = false, var token: Int = 0)

    private val slots = Array(4) { Slot() }
    private var nextToken = 1
    @Volatile private var base: CoreState = CoreState.IDLE
    @Volatile private var lastSecureOkAt = -1L

    /** pure: होम का voice status (नाम से, ताकि यह फ़ाइल dkai पर निर्भर न हो) -> Core की हालत */
    fun fromStatus(status: String?): CoreState = when (status) {
        "SPEAKING" -> CoreState.SPEAKING
        "LISTENING" -> CoreState.LISTENING
        "THINKING" -> CoreState.THINKING
        "PROCESSING", "RESEARCHING" -> CoreState.PROCESSING
        "CONNECTING" -> CoreState.ACTIVE          // जाग रहा / जुड़ रहा
        "MUTED" -> CoreState.CALM                 // Live चालू, माइक बंद - DK आराम से, सुन नहीं रहा
        else -> CoreState.IDLE                    // READY / SETUP / OFFLINE
    }

    fun setBase(s: CoreState) { base = s }
    fun base(): CoreState = base

    /** असली काम शुरू - token लौटाता है (उसी से [end]) */
    @Synchronized fun begin(s: CoreState, now: Long): Int {
        val slot = slots.firstOrNull { it.state == null } ?: (slots.minByOrNull { it.since } ?: slots[0])
        slot.state = s; slot.since = now; slot.endAt = -1L; slot.ok = false
        slot.token = nextToken++
        if (nextToken == Int.MAX_VALUE) nextToken = 1
        return slot.token
    }

    /** असली काम ख़त्म ([ok] = सच में सफल) */
    @Synchronized fun end(token: Int, now: Long, ok: Boolean = true) {
        val slot = slots.firstOrNull { it.token == token && it.state != null } ?: return
        slot.endAt = maxOf(now, slot.since + MIN_SHOW_MS)
        slot.ok = ok
        if (slot.state == CoreState.SECURE && ok) lastSecureOkAt = now
    }

    /** सब हटाओ (test / ऐप बंद) */
    @Synchronized fun reset() {
        for (s in slots) { s.state = null; s.token = 0; s.endAt = -1L }
        base = CoreState.IDLE; lastSecureOkAt = -1L
    }

    /** अभी कौन सी हालत दिखे - सबसे ऊँचा prio (हर frame; allocation नहीं) */
    @Synchronized fun current(now: Long): CoreState {
        var best = base
        for (s in slots) {
            val st = s.state ?: continue
            val gone = (s.endAt >= 0 && now >= s.endAt) || now - s.since >= MAX_HOLD_MS
            if (gone) { s.state = null; s.token = 0; continue }
            if (st.prio > best.prio) best = st
        }
        return best
    }

    /** SECURE की "पक्का / सफल" चमक - सिर्फ़ जब असली जाँच ने `ok = true` बताया हो */
    fun secureOk(now: Long): Boolean = lastSecureOkAt >= 0 && now - lastSecureOkAt in 0..SECURE_OK_SHOW_MS

    /** छोटा रास्ता: कोई काम (याद सेव / खोज) Core पर दिखाओ - ok = काम ने सच बताया */
    inline fun <T> during(s: CoreState, block: () -> T): T {
        val t = begin(s, System.currentTimeMillis())
        var ok = false
        try { val r = block(); ok = true; return r } finally { end(t, System.currentTimeMillis(), ok) }
    }
}
