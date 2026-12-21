package com.dk.assistant

/**
 * एक-दिमाग कोडर ([Solo]) की मदद - Android पर निर्भर नहीं, unit test होती है.
 *  - [compact]: पुराने बड़े नतीजे (पढ़ी फ़ाइलें / खोज) छोटे, ताकि बातचीत का context न भरे
 *  - [parseRead]: "path" / "path:120-260" वाली पढ़ने की माँग
 *
 * 21 दिसंबर 2026 (मालिक: "7 एजेंट वाला पुराना कोड हटा दो"): पुराने अलग डिबगर / प्लानर की जड़-जाँच (Seen, verify, anchors,
 * outline, block…) हटाई - अब एक ही एजेंट पढ़ता, ठीक करता और CI से जाँचता है.
 */
object SevenDebug {
    /**
     * पुराने बड़े नतीजे (पढ़ी फ़ाइलें / खोज) छोटे कर दो - वरना हर राउंड में सब दोबारा जाता है और छोटे मॉडल का context भर जाता है.
     * पहला संदेश (काम) और आख़िरी keepLast संदेश जैसे के तैसे. क्या पढ़ा था उसकी सूची बची रहती है.
     */
    fun compact(msgs: MutableList<Pair<String, String>>, keepLast: Int = 4, bigChars: Int = 3_000) {
        for (i in 1 until (msgs.size - keepLast)) {
            val (role, text) = msgs[i]
            // 21 दिसंबर 2026 (मालिक: "AI जवाब 77s में आया - बड़ा अनुरोध"): जड़ - कोडर के पुराने जवाब (पूरी फ़ाइल <<<FILE / बड़े
            // FIND-REPLACE) कभी छोटे नहीं होते थे, हर अगली कॉल में दोबारा जाते थे = अनुरोध हर जवाब के साथ बढ़ता और धीमा. अब कमांड-लाइनें
            // वैसी ही, सिर्फ़ घेरों के अंदर का कोड एक-लाइन ("N lines sent earlier")
            if (role != "user") {
                if (text.length > bigChars) msgs[i] = role to shortReply(text)
                continue
            }
            if (text.length <= bigChars || text.startsWith("(EARLIER RESULT")) continue
            val heads = text.lines().filter { it.startsWith("----- BEGIN") || it.startsWith("=== SEARCH") || it.endsWith("NOT FOUND -----") }
                .map { it.removePrefix("----- BEGIN ").removeSuffix(" -----").take(160) }
            msgs[i] = role to ("(EARLIER RESULT - shortened to save space; you already saw: " +
                heads.joinToString("; ").ifBlank { "a long result" } + ". Read it again only if you really need it.)")
        }
    }

    /** कोडर का पुराना जवाब: कमांड वैसी ही, <<<FIND/<<<REPLACE/<<<FILE के अंदर का कोड "(N lines sent earlier)" */
    fun shortReply(text: String): String {
        if (text.contains(" lines sent earlier)") || text.endsWith("(… rest of this earlier reply shortened)")) return text
        if (!text.contains("<<<")) return if (text.length > 1_500) text.take(1_500) + "\n(… rest of this earlier reply shortened)" else text
        val out = StringBuilder(); var inBlock = ""; var n = 0
        for (line in text.lines()) {
            val t = line.trim().trim('`').trim()
            if (inBlock.isEmpty()) {
                if (t == "<<<FIND" || t == "<<<REPLACE" || t.startsWith("<<<FILE")) { inBlock = t.removePrefix("<<<").substringBefore(' '); n = 0; out.append(line).append('\n') }
                else out.append(line).append('\n')
            } else if (t == "$inBlock>>>") {
                out.append("($n lines sent earlier)\n").append(line).append('\n'); inBlock = ""
            } else n++
        }
        if (inBlock.isNotEmpty()) out.append("($n lines sent earlier)\n")
        return out.toString().trimEnd()
    }

    // ------------------------------------------------------------------ पढ़ने की माँग
    data class ReadReq(val path: String, val from: Int? = null, val to: Int? = null)

    private val RANGE = Regex("""^(.+?)[:#]L?(\d+)\s*-\s*L?(\d+)$""")

    /** "path" / "path:120-260" / "path#L120-L260" */
    fun parseRead(entry: String): ReadReq {
        val t = entry.trim().removePrefix("./").removePrefix("/")
        val m = RANGE.find(t) ?: return ReadReq(t)
        val a = m.groupValues[2].toInt(); val b = m.groupValues[3].toInt()
        return ReadReq(m.groupValues[1].trim(), minOf(a, b).coerceAtLeast(1), maxOf(a, b))
    }
}
