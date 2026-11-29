package com.dk.assistant

/**
 * 29 नवंबर 2026 (मालिक: "चैट पहले फ़ोन में डली API से - एक ऑल-राउंडर key हो या अलग-अलग काम की keys, किसी भी प्लान में,
 * पहली बार वाला user भी. उसके मॉडल जवाब न दें तो तुरंत मेरे बैकएंड से. कितनी देर में अपनी key फिर आज़माए, खुद देखो -
 * ताकि बैकएंड का खर्च कम रहे और user की बात कभी न रुके"):
 *
 * अपनी key(s) सबकी सब फ़ेल हुईं (limit / गलत key / कंपनी की गलती) = कुछ देर ([restMs]) चैट सीधे DK सर्वर से -
 * हर संदेश पर पहले अटकी key को मारकर (2-10 सेकंड की देरी) फिर सर्वर पर नहीं जाते. समय पूरा = अगला संदेश फिर अपनी key से
 * (जाँच). चल गई = सब साफ़; फिर फ़ेल = अगली बार ज़्यादा देर (सीढ़ी).
 *
 *  - मिनट वाली limit (429): 2 → 5 → 10 → 20 → 30 मिनट (Gemini की मिनट वाली limit 1 मिनट में लौटती है, पर बार-बार 429 =
 *    key थकी है; छोटी शुरुआत से अपनी key जल्दी लौटती है, सीढ़ी से सर्वर पर बार-बार की असफल जाँच नहीं)
 *  - रोज़ की limit: Google की अगली रीसेट तक, पर ज़्यादा से ज़्यादा 3 घंटे (गलत पहचान हो तो भी अपनी key लौटे)
 *  - गलत / बंद key (401 / 403): 15 मिनट (user key बदले तो अगली जाँच में चल जाती है)
 *  - मॉडल नहीं (404): 10 मिनट, कंपनी की अपनी गलती (5xx): 1 मिनट
 *  - नेट नहीं / key ही नहीं / रुकावट = कोई रोक नहीं (key नहीं = वैसे भी सीधे सर्वर, बिना देरी)
 *
 * Android import नहीं - JVM test ([OwnKeyRestTest]). समय फ़ोन में भी सेव ([Cooldown]) ताकि ऐप दोबारा खुले तो भी याद रहे.
 */
object OwnKeyRest {
    enum class Kind { MINUTE, DAILY, KEY, MODEL, SERVER }

    private const val MIN = 60_000L
    val LADDER_MS = longArrayOf(2 * MIN, 5 * MIN, 10 * MIN, 20 * MIN, 30 * MIN)
    const val DAILY_CAP_MS = 3 * 60 * MIN
    const val KEY_MS = 15 * MIN
    const val MODEL_MS = 10 * MIN
    const val SERVER_MS = 1 * MIN
    private const val SAVE = "own_chat_rest"

    /** pure: कितनी देर सर्वर से. [level] = लगातार कितनी बार फ़ेल (0 = पहली), [toReset] = रोज़ की limit लौटने में बचा समय */
    fun restMs(kind: Kind, level: Int, toReset: Long = DAILY_CAP_MS): Long = when (kind) {
        Kind.MINUTE -> LADDER_MS[level.coerceIn(0, LADDER_MS.size - 1)]
        Kind.DAILY -> toReset.coerceIn(LADDER_MS[0], DAILY_CAP_MS)
        Kind.KEY -> KEY_MS
        Kind.MODEL -> MODEL_MS
        Kind.SERVER -> SERVER_MS
    }

    /** pure: अपनी keys की गलती से रोक का प्रकार. null = रोक नहीं (नेट / key नहीं / रुकावट) */
    fun kindOf(e: Throwable?): Kind? {
        val list: List<Throwable> = when (e) {
            null -> return null
            is AllFailedException -> e.errors.map { it.second }
            else -> listOf(e)
        }
        if (list.isEmpty()) return null
        val kinds = list.map { one(it) }
        if (kinds.any { it == null }) return null           // कोई नेट की वजह से गिरा = सर्वर भी शायद न चले, रोक नहीं
        // सबसे हल्की रोक (कोई एक key जल्दी लौटेगी तो उसी समय फिर जाँच)
        return kinds.filterNotNull().minByOrNull { restMs(it, 0) }
    }

    private fun one(e: Throwable): Kind? {
        val x = e as? AiException ?: return null
        return when {
            RateLimit.daily(x) -> Kind.DAILY
            x.code == 429 -> Kind.MINUTE
            x.code == 401 || x.code == 403 -> Kind.KEY
            x.code == 404 || x.code == 400 -> Kind.MODEL
            x.code in 500..599 -> Kind.SERVER
            x.code == 0 && x.message.orEmpty().contains("khali") -> Kind.SERVER   // खाली जवाब
            else -> null
        }
    }

    @Volatile private var until = -1L
    @Volatile private var level = 0

    private fun saved(): Long = try { Cooldown.until(SAVE) } catch (_: Throwable) { 0L }

    /** अभी अपनी keys आराम में हैं (चैट सीधे सर्वर से)? */
    fun resting(now: Long = System.currentTimeMillis()): Boolean {
        if (until < 0L) until = saved()
        return now < until
    }

    /** कितना बचा (Settings / log) */
    fun leftMs(now: Long = System.currentTimeMillis()): Long = if (resting(now)) until - now else 0L

    /** अपनी keys सब फ़ेल - रोक लगाओ. लौटाता है कितनी देर (0 = रोक नहीं) */
    fun fail(e: Throwable?, now: Long = System.currentTimeMillis(), toReset: Long = RateLimit.nextUtcMidnight(now) - now): Long {
        val k = kindOf(e) ?: return 0L
        val ms = restMs(k, level, toReset)
        if (k == Kind.MINUTE) level++
        until = now + ms
        try { Cooldown.block(SAVE, ms) } catch (e: Throwable) { DKLog.caught("OwnKeyRest.fail", e) }
        return ms
    }

    /** अपनी key से जवाब आ गया - सब साफ़ */
    fun ok() {
        if (level == 0 && until <= 0L) return
        level = 0; until = 0L
        try { Cooldown.clear(SAVE) } catch (e: Throwable) { DKLog.caught("OwnKeyRest.ok", e) }
    }

    /** test / नई key डली */
    fun clear() { level = 0; until = 0L; try { Cooldown.clear(SAVE) } catch (e: Throwable) { DKLog.caught("OwnKeyRest.clear", e) } }
}
