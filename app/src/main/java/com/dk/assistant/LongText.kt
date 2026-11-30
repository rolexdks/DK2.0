package com.dk.assistant

/**
 * 30 नवंबर 2026 (मालिक: "लंबा टेक्स्ट चैट में पूरा मत उड़ेलो - डॉक या फ़ाइल में दो").
 * DK का कोई भी जवाब (सामान्य चैट, YouTube का पूरा टेक्स्ट, कोई भी एजेंट) [LIMIT_WORDS] से लंबा = चैट में सिर्फ़ छोटा
 * हिस्सा + "डॉक में खोलो" / "फ़ाइल में सेव करो" / "दोनों" ([LongTextCard]); डॉक = [LongTextActivity], फ़ाइल = [LongTextFile].
 *
 * Android import नहीं -> JVM test.
 */
object LongText {
    /** इतने शब्दों से ज़्यादा = लंबा (एक ही जगह - बाद में बदलना हो तो यहीं) */
    const val LIMIT_WORDS = 1500
    /** चैट में लंबे जवाब का इतना हिस्सा दिखे */
    const val PREVIEW_CHARS = 420
    /** डॉक स्क्रीन में एक हिस्सा (TextView) इतने अक्षर तक - लंबे टेक्स्ट पर ऐप न अटके */
    const val CHUNK_CHARS = 2_500

    /** DK खुद बोले/लिखे (DK की आवाज़ स्त्रीलिंग) */
    const val SAY = "यह काफ़ी लंबा है, इसका पूरा टेक्स्ट चैट में आराम से नहीं आ पाएगा। मैं इसे डॉक या फ़ाइल में दे रही हूँ।"
    const val ASK = "डॉक में दूँ या फ़ाइल में, या दोनों?"

    /** DK के सिस्टम प्रॉम्प्ट में ([DkPersona.finalBlock]) - हर जगह (चैट, Live, एजेंट) */
    const val RULE = "- LONG TEXT: if your full answer would be very long (about $LIMIT_WORDS+ words, e.g. a full video transcript, a long story or report), " +
        "still write the COMPLETE text (never cut it or turn it into a summary) - the app shows it as a doc / file with buttons. " +
        "In voice, just say: \"$SAY\" (do not read the whole thing aloud). If he already said doc / file / PDF / Word / txt, say that one.\n"

    enum class Choice { DOC, FILE, BOTH }
    enum class Format(val ext: String, val mime: String, val label: String) {
        TXT("txt", "text/plain", ".txt (सादा टेक्स्ट)"),
        DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", ".docx (Word)"),
        PDF("pdf", "application/pdf", ".pdf");
    }

    fun words(t: String): Int = t.split(Regex("\\s+")).count { it.any(Char::isLetterOrDigit) }

    fun isLong(t: String, limit: Int = LIMIT_WORDS): Boolean = t.length > limit * 3 && words(t) > limit

    /** चैट में दिखने वाला छोटा हिस्सा (शब्द के बीच में नहीं कटता) */
    fun preview(t: String, max: Int = PREVIEW_CHARS): String {
        val s = t.trim()
        if (s.length <= max) return s
        val cut = s.take(max)
        val at = cut.lastIndexOfAny(charArrayOf(' ', '\n', '।', '.'))
        return (if (at > max / 2) cut.take(at) else cut).trimEnd() + " …"
    }

    /** शीर्षक: YouTube वाली पहली लाइन ("वीडियो का पूरा टेक्स्ट: X (चैनल)") से X, "# X" heading, वरना पहली छोटी लाइन */
    fun title(t: String): String {
        val first = t.lineSequence().map { it.trim() }.firstOrNull { it.isNotBlank() }.orEmpty()
        val yt = Regex("^वीडियो (?:का पूरा टेक्स्ट|की पूरी स्क्रिप्ट|की समरी)\\s*:\\s*(.+)$").find(first)?.groupValues?.get(1)
        val raw = yt ?: first.removePrefix("#").removePrefix("#").removePrefix("#").trim()
        val clean = raw.replace(Regex("^(शीर्षक|title)\\s*[:：-]\\s*", RegexOption.IGNORE_CASE), "").trim()
        return clean.takeIf { it.length in 2..90 } ?: clean.take(60).ifBlank { "DK का जवाब" }
    }

    /** फ़ाइल का नाम: शीर्षक + तारीख ("Ramayan Katha 2026-11-30.pdf"); मना किए अक्षर हटे */
    fun fileName(title: String, date: String, f: Format): String {
        val base = title.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), " ").replace(Regex("\\s+"), " ").trim().take(60).trim().ifBlank { "DK" }
        return "$base $date.${f.ext}"
    }

    /** डॉक स्क्रीन के हिस्से: पैराग्राफ़ / लाइन पर काटो (शब्द नहीं टूटे); बहुत लंबी लाइन = शब्द पर */
    fun chunks(t: String, max: Int = CHUNK_CHARS): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        fun flush() { if (cur.isNotEmpty()) { out += cur.toString().trimEnd('\n'); cur.setLength(0) } }
        for (line in t.replace("\r", "").split('\n')) {
            var l = line
            while (l.length > max) {
                flush()
                val sp = l.lastIndexOf(' ', max).takeIf { it > max / 2 } ?: max
                out += l.take(sp); l = l.drop(sp).trimStart()
            }
            if (cur.length + l.length + 1 > max) flush()
            cur.append(l).append('\n')
        }
        flush()
        return out.ifEmpty { listOf("") }
    }

    private val DOC = Regex("(डॉक|डॉक्यूमेंट|डाक्यूमेंट|दस्तावेज़|दस्तावेज|\\bdoc\\b|document|ऐप में खोल|app me khol)", RegexOption.IGNORE_CASE)
    private val FILE = Regex("(फ़ाइल|फाइल|\\bfile\\b|\\.?txt|टीएक्सटी|pdf|पीडीएफ|docx|वर्ड फ़ाइल|वर्ड फाइल|word file|डाउनलोड|download|सेव कर|save)", RegexOption.IGNORE_CASE)
    private val BOTH = Regex("(दोनों|दोनो|both)", RegexOption.IGNORE_CASE)

    /** pure: आपकी बात में पहले से बताया कि डॉक / फ़ाइल / दोनों चाहिए? (null = नहीं बताया - बटन दिखाओ, पूछो) */
    fun choiceFrom(user: String): Choice? {
        val d = DOC.containsMatchIn(user); val f = FILE.containsMatchIn(user)
        return when {
            BOTH.containsMatchIn(user) && (d || f) -> Choice.BOTH
            d && f -> Choice.BOTH
            d -> Choice.DOC
            f -> Choice.FILE
            else -> null
        }
    }

    /** pure: फ़ाइल का फ़ॉर्मेट बताया? (pdf / word / docx / txt) - नहीं = null (डिफ़ॉल्ट .txt / पूछो) */
    fun formatFrom(user: String): Format? {
        val t = user.lowercase()
        return when {
            Regex("pdf|पीडीएफ").containsMatchIn(t) -> Format.PDF
            Regex("docx|\\bword\\b|वर्ड").containsMatchIn(t) -> Format.DOCX
            Regex("txt|टीएक्सटी|text file|टेक्स्ट फ़ाइल|टेक्स्ट फाइल").containsMatchIn(t) -> Format.TXT
            else -> null
        }
    }

    /** pure: सेव की गलती -> हिंदी में साफ़ संदेश (और यह कि टेक्स्ट सुरक्षित है) */
    fun errorText(msg: String, security: Boolean = false): String {
        val m = msg.lowercase()
        val why = when {
            "enospc" in m || "no space" in m || "space left" in m -> "फ़ोन में जगह कम है, इसलिए फ़ाइल सेव नहीं हो पाई"
            security || "permission" in m -> "फ़ाइल लिखने की इजाज़त नहीं मिली"
            else -> "फ़ाइल सेव नहीं हो पाई"
        }
        return "$why। आपका टेक्स्ट सुरक्षित है - \"पूरा कॉपी करो\" दबाकर कॉपी कर लीजिए, या \"जगह चुनकर सेव करो\" आज़माइए।"
    }
}
