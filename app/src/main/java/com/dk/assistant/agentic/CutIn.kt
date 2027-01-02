package com.dk.assistant.agentic

/**
 * 2 जनवरी 2027 (मालिक): "कोई काम कर रहा है और मैं बीच में बोलूँ - उसी काम की बात हो तो उसी काम में करे; दूसरे काम की बात हो
 * तो पूछे: ये काम पहले करूँ या अभी वाला पूरा करके? जो बोलूँ वही पहले."
 * पहले: चलते काम के बीच दूसरा काम आया = चलता काम चुपचाप कट जाता था (AgentRunner.run -> job.cancel), पूछे बिना.
 * Pure logic (Android import नहीं) - JVM test (CutInJan02Test).
 */
object CutIn {
    /** पूछा हुआ सवाल इतनी देर तक जवाब का इंतज़ार करे */
    const val KEEP_MS = 90_000L
    /** "बाद में" वाला काम: चलता काम ज़्यादा से ज़्यादा इतना (फिर भी न थमे = तब भी शुरू) */
    const val AFTER_WAIT_MS = 15 * 60_000L

    enum class Order { FIRST, AFTER, DROP }

    /** उसी चलते काम की बात (सुधार / जोड़ / "उसमें", "वहीं", "की जगह"...) */
    private val SAME = Regex(
        "(उसमें|उसी|इसी|इसमें|वहीं|वहाँ|वहां|उसे|इसे|उसको|इसको|उसका|उसकी|की जगह|के बजाय|बल्कि|गलत|ग़लत|सही करो|बदल|भी\\s|" +
            "usme|usi\\b|isi\\b|isme|wahi|wahan|instead|rather|also\\b|bhi\\b|badal|galat|sahi karo|change it)",
        RegexOption.IGNORE_CASE,
    )

    /**
     * नई बात चलते काम से जुड़ी है? [curApp] / [newApp] = बात में बोला ऐप (न बोला = ""), [sameWords] = ऊपर वाले शब्द आए.
     * नया ऐप बोला और वह चलते काम वाले से अलग = दूसरा काम (भले "भी" बोला हो - "YouTube पर भी गाना चलाओ").
     */
    fun related(cur: String, new: String, curApp: String, newApp: String): Boolean {
        if (cur.isBlank()) return false
        if (newApp.isNotBlank() && curApp.isNotBlank()) return newApp.equals(curApp, true)
        if (newApp.isNotBlank()) return false
        return SAME.containsMatchIn(" $new ")
    }

    private val DROP = Regex("(मत करो|रहने दो|छोड़ो|छोड़ दो|नहीं करना|नहीं चाहिए|cancel|rehne do|chhodo|mat karo|nahi karna)", RegexOption.IGNORE_CASE)
    private val AFTER = Regex(
        "(बाद में|पूरा करके|पूरा कर के|पूरा होने|खत्म करके|ख़त्म करके|खत्म होने|उसके बाद|इसके बाद|चलने दो|पहले वाला|पहले वो|पहले अभी वाला|" +
            "baad me|baad mein|pura karke|poora karke|khatam karke|uske baad|chalne do|after|later|finish)",
        RegexOption.IGNORE_CASE,
    )
    private val FIRST = Regex(
        "(नया पहले|नया वाला पहले|पहले ये|पहले यह|पहले नया|पहले इसे|अभी करो|अभी ये|तुरंत|फ़ौरन|फौरन|रोक|पहले करो|हाँ पहले|" +
            "pehle ye|pehle naya|abhi karo|turant|first|now\\b|rok)",
        RegexOption.IGNORE_CASE,
    )

    /** मालिक का जवाब -> क्रम; समझ न आए = null (तब नई बात को नया हुक्म मानो) */
    fun order(answer: String): Order? {
        val a = " ${answer.trim()} "
        return when {
            DROP.containsMatchIn(a) -> Order.DROP
            AFTER.containsMatchIn(a) -> Order.AFTER
            FIRST.containsMatchIn(a) -> Order.FIRST
            else -> null
        }
    }

    fun fresh(at: Long, now: Long): Boolean = at > 0L && now - at in 0..KEEP_MS

    /** DK लाइव (Gemini) को: मालिक से यही पूछो */
    fun askNote(cur: String, new: String): String =
        "ORDER_ASK (nothing new started, the current task keeps running): the phone is busy with \"${cur.take(80)}\". " +
            "Ask the owner exactly this in Hindi, nothing else: \"बॉस, अभी '${cur.take(50)}' चल रहा है। " +
            "नया काम '${new.take(50)}' पहले करूँ (अभी वाला रोककर), या अभी वाला पूरा करके बाद में करूँ?\" " +
            "Then call phone_task again with his answer in his own words (e.g. 'पहले ये करो' / 'बाद में करो' / 'रहने दो')."

    fun firstNote(new: String): String =
        "ORDER_OK: the owner chose the new task first - the old task was stopped and \"${new.take(60)}\" is starting now."

    const val AFTER_NOTE = "ORDER_OK: the new task will start right after the current one finishes. " +
        "Say only \"ठीक है, अभी वाला पूरा करके यह करूँगी।\" - no tool call."
    const val DROP_NOTE = "ORDER_OK: the owner dropped the new task; the current task keeps running. Say only \"ठीक है।\" - no tool call."

    fun afterDoneNote(new: String, result: String): String =
        "SYSTEM NOTE (not from the user): the second task \"${new.take(60)}\" (done after the first, as the owner asked) " +
            "finished. Result: ${result.take(400)}. Tell the owner in one short Hindi sentence - no tool call."

    /** उसी काम का सुधार / जोड़: एजेंट को चलते काम का संदर्भ */
    fun sameNote(cur: String): String =
        "NOTE: This message is a correction / addition to the task that was running: \"${cur.take(200)}\". " +
            "Continue THAT task with this change (do not start over from scratch, keep what is already done)."
}
