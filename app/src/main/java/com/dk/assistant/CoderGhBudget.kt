package com.dk.assistant

/**
 * 7 दिसंबर 2026 (मालिक: "एक फ़ाइल के लिए एक काम में GitHub कॉल की सीमा रखो - 2 बार से ज़्यादा नहीं.
 * एक जैसी विफलता 3 बार आए तो रुककर कारण जाँचो"). एक काम (task) की गिनती - [CodingAgent.reset] पर साफ़.
 *
 * - [allow]: इस फ़ाइल (repo@branch:path) को GitHub से माँगने की इजाज़त. [PER_PATH] बार के बाद नहीं.
 * - [failed]: एक जैसी गलती (HTTP code + कारण) की गिनती. [SAME_FAIL] बार = [GitHub.Err] (रुको, कारण बताओ).
 * Pure Kotlin - JUnit से जाँच.
 */
class CoderGhBudget(private val perPath: Int = PER_PATH, private val sameFail: Int = SAME_FAIL) {
    private val calls = HashMap<String, Int>()
    private val fails = HashMap<String, Int>()

    /** true = माँग सकते हो (गिनती +1). false = सीमा पूरी - GitHub से और नहीं */
    @Synchronized fun allow(key: String): Boolean {
        val n = calls[key] ?: 0
        if (n >= perPath) return false
        calls[key] = n + 1
        return true
    }

    /** अभी तक इस फ़ाइल के कितने कॉल */
    @Synchronized fun used(key: String): Int = calls[key] ?: 0

    /** एक गलती दर्ज. लौटाता है: यह गलती अब तक कितनी बार आई */
    @Synchronized fun failed(sig: String): Int {
        val n = (fails[sig] ?: 0) + 1
        fails[sig] = n
        return n
    }

    /** यह गलती [SAME_FAIL] बार आ चुकी = आगे मत माँगो */
    @Synchronized fun stopped(sig: String): Boolean = (fails[sig] ?: 0) >= sameFail

    @Synchronized fun clear() { calls.clear(); fails.clear() }

    /**
     * GitHub से एक फ़ाइल: सीमा जाँच -> [fetch] -> गलती गिनो. 404 = "फ़ाइल नहीं है" (null, गलती नहीं).
     * सीमा पूरी / एक जैसी गलती 3 बार = साफ़ हिंदी कारण वाला [GitHub.Err] (कोडिंग एजेंट इसे "GITHUB ERROR" दिखाता है).
     */
    fun read(key: String, fetch: () -> String?): String? {
        if (!allow(key)) throw GitHub.Err(LIMIT_CODE, limitText(key))
        return try { fetch() } catch (e: GitHub.Err) {
            if (e.code == 404) return null
            val s = sig(e.code, e.message.orEmpty())
            if (failed(s) >= sameFail) throw GitHub.Err(e.code, stopText(e.code, e.message.orEmpty()))
            throw e
        }
    }

    companion object {
        const val PER_PATH = 2
        const val SAME_FAIL = 3
        /** सीमा वाली गलती का code (HTTP नहीं) */
        const val LIMIT_CODE = 0

        /** एक जैसी गलती की पहचान: code + कारण के पहले शब्द (फ़ाइल का नाम/अंक हटाकर) */
        fun sig(code: Int, msg: String): String =
            "$code:" + msg.lowercase().replace(Regex("[0-9a-f]{7,}|\\d+"), "#").replace(Regex("\\S+/\\S+"), "~").take(60)

        fun limitText(key: String): String =
            "इस काम में ${key.substringAfterLast(':')} को GitHub से $PER_PATH बार माँग चुका - और नहीं (फ़ाइल फ़ोन की copy से / पहले पढ़ी शक्ल से लो)"

        fun stopText(code: Int, msg: String): String =
            "GitHub पर एक जैसी गलती $SAME_FAIL बार आई (HTTP $code: ${msg.take(80)}) - रुक गया. कारण जाँचो: token की इजाज़त, branch का नाम या नेटवर्क"
    }
}
