package com.dk.assistant.agentic

import com.dk.assistant.TaskQueue

/**
 * 1 जनवरी 2027 (मालिक, चरण 2: "काम की सूची - बाकी / चालू / पूरा / विफल / उपयोगकर्ता का इंतज़ार"):
 * कतार के हर काम की साफ़ हालत. pure - कोई Android चीज़ नहीं, JVM test से जाँच.
 * पूरा = फ़ोन ने किया और जाँच में दिखा ([com.dk.assistant.TaskChain.apply] के बाद का नतीजा), अंदाज़ा नहीं.
 */
object TaskBoard {
    enum class Status(val hi: String) {
        PENDING("बाकी"), RUNNING("चालू"), DONE("पूरा"), FAILED("विफल"), WAITING_USER("उपयोगकर्ता का इंतज़ार")
    }

    /**
     * i = काम का क्रम (0 से). oks = अब तक के नतीजे (क्रम से). asking = DK अभी मालिक से पूछ रहा है.
     * stopped = सूची रुक गई / ख़त्म - तब बचे काम "बाकी" ही रहते हैं (चालू नहीं).
     */
    fun statusOf(i: Int, oks: List<Boolean>, stopped: Boolean, asking: Boolean): Status {
        oks.getOrNull(i)?.let { return if (it) Status.DONE else Status.FAILED }
        if (i != oks.size || stopped) return Status.PENDING
        return if (asking) Status.WAITING_USER else Status.RUNNING
    }

    /** पुरानी पंक्ति ("✅ 1. अलार्म") के आगे हालत का शब्द: "✅ 1. अलार्म — पूरा" */
    fun withStatus(lines: List<String>, oks: List<Boolean>, stopped: Boolean, asking: Boolean): List<String> =
        lines.mapIndexed { i, l -> "$l — ${statusOf(i, oks, stopped, asking).hi}" }

    /** आख़िरी सार के लिए गिनती: "3 पूरा, 1 विफल, 1 बाकी" (शून्य वाली हालत नहीं) */
    fun counts(total: Int, oks: List<Boolean>): String {
        val done = oks.count { it }
        val bad = oks.count { !it }
        val left = (total - oks.size).coerceAtLeast(0)
        return listOfNotNull(
            done.takeIf { it > 0 }?.let { "$it ${Status.DONE.hi}" },
            bad.takeIf { it > 0 }?.let { "$it ${Status.FAILED.hi}" },
            left.takeIf { it > 0 }?.let { "$it ${Status.PENDING.hi}" }
        ).joinToString(", ")
    }

    private val SEND = Regex("(?i)(भेज|भेजो|भेजना|send|मैसेज|message|sms|msg|ईमेल|email|mail|पोस्ट|post)")

    /**
     * यह काम एक बार होने पर वापस नहीं होता (संदेश / SMS / ईमेल / पोस्ट भेजना) = दोबारा शुरू होने पर फिर नहीं
     * भेजना. मिटाना भी ऐसा ही ([TaskQueue.Kind.DELETE]).
     */
    fun sends(item: TaskQueue.Item): Boolean =
        item.kind == TaskQueue.Kind.WHATSAPP_SEND || item.kind == TaskQueue.Kind.DELETE || SEND.containsMatchIn(item.text)

    /** दोबारा शुरू होने पर जो काम पहले ही भेजा जा चुका था, उसका नतीजा (फ़ोन फिर से नहीं भेजता) */
    const val ALREADY_SENT = "ALREADY DONE: यह पहले ही भेजा जा चुका था - दोबारा नहीं भेजा"
}
