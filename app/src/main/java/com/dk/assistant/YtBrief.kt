package com.dk.assistant

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 30 नवंबर 2026 (मालिक: "DK के चैट में YouTube का लिंक पेस्ट करूँ तो वह वीडियो खोलकर पूरा समरी निकाल के दे -
 * या बोलूँ तो पूरे वीडियो में जो बोला गया, वह पूरा हिंदी में अच्छे से लिखकर (स्क्रिप्ट) दे"):
 *
 * Gemini खुद YouTube वीडियो देखता-सुनता है (file_data = वीडियो का लिंक) - फ़ोन पर वीडियो चलाने की ज़रूरत नहीं.
 * स्क्रिप्ट लंबी हो तो कई हिस्सों में (MAX_TOKENS = आगे से जारी).
 * यहाँ: लिंक पहचानना, सवाल, जवाब पढ़ना (pure - JVM test) + नेटवर्क (okhttp, Android नहीं).
 */
object YtBrief {
    /** TEXT (30 नवंबर 2026) = पूरे वीडियो का असली लिखा टेक्स्ट (ट्रांसक्रिप्ट), जैसा बोला गया - पहले YouTube के captions, न हों तो Gemini */
    enum class Mode { SUMMARY, SCRIPT, TEXT }
    /** [note] (30 नवंबर 2026) = यूज़र की ख़ास माँग: सिर्फ़ एक पात्र / नाम के बिना / अनुवाद - Gemini के सवाल में जुड़ता है */
    data class Req(val id: String, val mode: Mode, val english: Boolean = false, val note: String = "") { val url get() = "https://www.youtube.com/watch?v=$id" }

    private val ID = Regex("(?:youtube\\.com/(?:watch\\?(?:\\S*?&)?v=|shorts/|live/|embed/|v/)|youtu\\.be/)([A-Za-z0-9_-]{11})", RegexOption.IGNORE_CASE)
    private val SCRIPT = Regex("(स्क्रिप्ट|स्क्रिप्ट|script|ट्रांसक्रिप्ट|transcript|सबटाइटल|subtitle|बोला हुआ|बोले गए|बोली गई|शब्दशः|word by word|हर शब्द|पूरा बोला|क्या-क्या बोला|क्या क्या बोला|जो बोला)", RegexOption.IGNORE_CASE)
    private val SUMMARY = Regex("(समरी|सारांश|summary|summarize|summarise|निचोड़|निचोड|क्या बताया|क्या बोला|किस बारे|के बारे में क्या|मुख्य बात|key points|समझा)", RegexOption.IGNORE_CASE)
    private val THIS = Regex("(वीडियो|विडियो|video|लिंक|link|इस|इसका|इसकी|इसके|उस|उसका|उसकी)", RegexOption.IGNORE_CASE)
    /** लिंक के साथ ये = उसे खोलना/चलाना है (पुराना काम), समरी नहीं */
    private val PLAY = Regex("(चलाओ|चला दो|चलाइए|बजाओ|बजा दो|play|खोलो|खोल दो|ओपन|open|शेयर|share|भेजो|भेज दो|send|डाउनलोड|download|सेव|save)", RegexOption.IGNORE_CASE)
    /**
     * 30 नवंबर 2026 (मालिक: "इसका पूरा टेक्स्ट निकालकर दो, पूरा वीडियो का - तो टेक्स्ट निकालकर दे"): जड़ - [SCRIPT] / [SUMMARY] में
     * "टेक्स्ट / text" था ही नहीं, तो "पूरा टेक्स्ट दो" = समरी बन जाती थी (लिंक के साथ) या पहचानी ही नहीं जाती थी (बिना लिंक).
     * पक्के शब्द = हमेशा टेक्स्ट; "टेक्स्ट / लिखकर" अकेले = टेक्स्ट, पर साथ में "समरी" हो तो समरी ("समरी टेक्स्ट में दो").
     */
    private val TEXT_STRONG = Regex("(ट्रांसक्रिप्ट|ट्रांस्क्रिप्ट|transcript|ट्रांसक्रिप्शन|transcription|सबटाइटल|subtitle|कैप्शन|caption|शब्दशः|शब्द-शब्द|शब्द शब्द|word by word|word to word|वर्ड टू वर्ड|वर्ड बाय वर्ड|हर शब्द|हर एक शब्द|पूरा टेक्स्ट|पूरे टेक्स्ट|पूरी टेक्स्ट|पूरा text|full text|whole text|पूरा लिख|पूरी लिख|पूरा बोला|पूरी बात लिख)", RegexOption.IGNORE_CASE)
    private val TEXT_WEAK = Regex("(टेक्स्ट|टेक्सट|text|लिखकर|लिख कर|लिख के|लिखके|लिखित|written)", RegexOption.IGNORE_CASE)
    /** "हिंदी में" साफ़ माँगा = अनुवाद वाली स्क्रिप्ट ([Mode.SCRIPT]), असली भाषा वाला टेक्स्ट नहीं */
    private val HINDI = Regex("(हिंदी में|हिन्दी में|hindi me|hindi mein|in hindi|हिंदी मे)", RegexOption.IGNORE_CASE)
    private val ENGLISH = Regex("(english|इंग्लिश|अंग्रेज़ी|अंग्रेजी)", RegexOption.IGNORE_CASE)

    /**
     * 30 नवंबर 2026 (मालिक: "यूज़र खुद समरी दो न कहे, तब तक कभी समरी मत बनाओ"): सिर्फ़ लिंक = क्या करें.
     * ऐप चलते ही [linkMode] से TEXT (पूरा टेक्स्ट, पात्र-वार); JVM test / पुराना = SUMMARY.
     */
    @Volatile var linkDefault: Mode = Mode.SUMMARY
    fun linkMode(pref: String): Mode = if (pref.trim().equals("summary", true)) Mode.SUMMARY else Mode.TEXT

    private val ONLY = Regex("(?:सिर्फ़|सिर्फ|केवल|only)\\s+(.{1,40}?)\\s+(?:की|के|का)\\s+(?:बातें|बाते|बात|डायलॉग|संवाद|लाइनें|lines)", RegexOption.IGNORE_CASE)
    private val NO_NAMES = Regex("(नाम के बिना|बिना नाम|नाम हटा|नाम मत|without names?|no names?)", RegexOption.IGNORE_CASE)
    private val TRANSLATE = Regex("(?:(\\S+)\\s+में\\s+)?(?:अनुवाद|ट्रांसलेट|translate)(?:\\s+(?:it\\s+)?(?:to|into|में)\\s+(\\S+))?", RegexOption.IGNORE_CASE)
    private val LANGS = mapOf("हिंदी" to "Hindi", "हिन्दी" to "Hindi", "hindi" to "Hindi", "अंग्रेज़ी" to "English", "अंग्रेजी" to "English", "इंग्लिश" to "English",
        "english" to "English", "मराठी" to "Marathi", "marathi" to "Marathi", "गुजराती" to "Gujarati", "बंगाली" to "Bengali", "तमिल" to "Tamil",
        "तेलुगु" to "Telugu", "पंजाबी" to "Punjabi", "उर्दू" to "Urdu", "भोजपुरी" to "Bhojpuri")

    /** pure: "सिर्फ़ राम की बातें" / "नाम के बिना" / "मराठी में अनुवाद करो" -> Gemini के लिए साफ़ निर्देश ("" = कुछ नहीं) */
    fun note(t: String): String = buildString {
        ONLY.find(t)?.groupValues?.get(1)?.trim()?.trim('"', '\'', '“', '”')?.takeIf { it.isNotBlank() && !THIS.matches(it) }?.let {
            append("Write ONLY the lines spoken by \"").append(it).append("\" (skip every other speaker). ")
        }
        if (NO_NAMES.containsMatchIn(t)) append("Do NOT write speaker names - only the spoken lines, a new line whenever the speaker changes. ")
        TRANSLATE.find(t)?.let { m ->
            val w = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim().lowercase()
            val lang = LANGS[w] ?: LANGS.entries.firstOrNull { w.startsWith(it.key) }?.value ?: "Hindi"
            append("Translate every line faithfully into ").append(lang).append(" (keep speaker names as they are). ")
        }
    }.trim()

    /** आख़िरी पेस्ट किया वीडियो - "इसकी स्क्रिप्ट दो" बिना लिंक के */
    @Volatile private var last: String? = null
    @Volatile private var lastAt = 0L
    const val REMEMBER_MS = 45 * 60_000L

    fun videoId(t: String): String? = ID.find(t)?.groupValues?.get(1)

    /** pure: यह बात YouTube वीडियो की समरी/स्क्रिप्ट माँग है? (null = नहीं, पुराना रास्ता) */
    fun request(t: String, now: Long = System.currentTimeMillis(), linkDefault: Mode = this.linkDefault): Req? {
        val id = videoId(t)
        val summary0 = SUMMARY.containsMatchIn(t)
        val text = TEXT_STRONG.containsMatchIn(t) || (TEXT_WEAK.containsMatchIn(t) && !summary0)
        val script = SCRIPT.containsMatchIn(t) || text
        val summary = summary0
        val en = ENGLISH.containsMatchIn(t)
        val note = note(t)
        val mode = when { text && !HINDI.containsMatchIn(t) -> Mode.TEXT; script -> Mode.SCRIPT; summary || id == null -> Mode.SUMMARY
            note.isNotEmpty() -> Mode.TEXT; else -> linkDefault }
        if (id != null) {
            remember(id, now)
            val rest = ID.replace(t, " ").replace(Regex("https?://\\S*"), " ").trim()
            // सिर्फ़ लिंक पेस्ट = समरी (मालिक); लिंक + "चलाओ/खोलो/भेजो" (समरी/स्क्रिप्ट शब्द बिना) = पुराना काम
            if (!script && !summary && note.isEmpty() && PLAY.containsMatchIn(rest)) return null
            return Req(id, mode, en, note)
        }
        val l = last ?: return null
        if (now - lastAt > REMEMBER_MS) return null
        // 30 नवंबर 2026: बीच बातचीत "सिर्फ़ राम की बातें दो" / "मराठी में अनुवाद करो" = पिछला वीडियो, पूरा टेक्स्ट उसी माँग से
        if (note.isNotEmpty() && !summary && (ONLY.containsMatchIn(t) || THIS.containsMatchIn(t))) return Req(l, if (script) mode else Mode.TEXT, en, note)
        if (!(script || summary) || !THIS.containsMatchIn(t)) return null
        return Req(l, mode, en, note)
    }

    fun remember(id: String, now: Long = System.currentTimeMillis()) { last = id; lastAt = now }
    fun forget() { last = null; lastAt = 0L }

    fun prompt(r: Req): String = prompt0(r) + (if (r.note.isNotBlank()) "\nSPECIAL REQUEST from the user (follow it, it overrides the format above where they differ): " + r.note else "")

    private fun prompt0(r: Req): String = if (r.mode == Mode.SUMMARY) buildString {
        append("Watch and listen to this WHOLE YouTube video from start to end. Then write a complete, clear summary ")
        append(if (r.english) "in simple English. " else "in simple, natural Hindi (Devanagari script; keep common English words like app, phone as they are). ")
        append("Format (plain text, NO markdown symbols like * # or **, use • for points):\n")
        append("पहली लाइन: यह वीडियो किस बारे में है (1-2 वाक्य).\n")
        append("फिर 'मुख्य बातें:' - वीडियो के क्रम से हर ज़रूरी बात एक • पर, शुरू में [mm:ss] समय.\n")
        append("फिर 'ज़रूरी नाम / आँकड़े / तरीके:' (अगर हों).\n")
        append("आख़िर में 'नतीजा:' - वीडियो का निष्कर्ष / सीख 1-3 वाक्य.\n")
        append("Only what is really in the video - never add your own facts. If you cannot access or watch this video, reply with exactly: CANNOT_WATCH")
    } else if (r.mode == Mode.TEXT) buildString {
        // 30 नवंबर 2026 (मालिक के नियम): पात्र-वार पूरा टेक्स्ट - एक भी शब्द न छूटे, न बदले, भाषा वही; नाम गढ़ना नहीं
        append("Listen to this WHOLE YouTube video and write its FULL TRANSCRIPT, speaker by speaker, from the very first word to the very last. ")
        append(if (r.english) "Write it in English (translate other languages to English). " else "Keep the ORIGINAL spoken language exactly (Hindi in Devanagari script; Hinglish / English words exactly as spoken - do not translate). ")
        append(TEXT_RULES)
        append("If you cannot access or listen to this video, reply with exactly: CANNOT_WATCH")
    } else buildString {
        append("Watch and listen to this WHOLE YouTube video. Write the FULL SCRIPT = every word that is spoken, from the very start to the very end, ")
        append(if (r.english) "in English (translate other languages to English). " else "in Hindi, Devanagari script (if it is spoken in another language, translate it faithfully into natural Hindi; keep names and common English words). ")
        append("Do NOT summarise or skip anything. Put a time mark like [02:15] at the start of every new paragraph (about every 20-40 seconds). ")
        append("When the speaker changes, start the line with the speaker's name or 'वक्ता 1:' / 'वक्ता 2:'. Music only = [संगीत]. Important on-screen text = [स्क्रीन पर: ...]. ")
        append("Plain text, no markdown symbols. Start directly with the script. If you cannot access or watch this video, reply with exactly: CANNOT_WATCH")
    }

    /** पात्र-वार पूरे टेक्स्ट के पक्के नियम (Gemini से सुनकर भी, captions पर नाम लगाते समय भी) */
    const val TEXT_RULES = "Rules:\n" +
        "1. First a short intro, 2-3 lines: 'शीर्षक: <video title>' and 'बोलने वाले (<count>): <names>'. Then one empty line, then the text.\n" +
        "2. Use a person's name only if it is spoken in the video or shown on screen. Otherwise call them 'पात्र 1', 'पात्र 2'... NEVER invent names.\n" +
        "3. Format, in video order: '<speaker>: <exactly what they said, complete>'. Start a new line every time the speaker changes.\n" +
        "4. Do NOT summarise, shorten, rephrase, correct or skip ANY word. Do not change the language.\n" +
        "5. A word or line you cannot hear clearly = [अस्पष्ट]. Never guess.\n" +
        "6. A narrator / voice-over = 'सूत्रधार'.\n" +
        "7. Do NOT write music, background noise or sound effects. Only short cues that matter, like (हँसी) or (रोते हुए).\n" +
        "8. Plain text, no markdown symbols, no time marks.\n"

    /** captions मिले (हर शब्द, पर किसने बोला पता नहीं) = Gemini वीडियो सुनकर सिर्फ़ नाम लगाए, शब्द captions वाले ही */
    fun labelPrompt(r: Req, caps: String): String = buildString {
        append("Below are this YouTube video's own captions (every spoken word, in order, with [mm:ss] marks). Listen to the video and turn them into the FULL TRANSCRIPT, speaker by speaker. ")
        append("Use the caption words exactly - only fix words that are clearly mis-heard in the captions; never drop, shorten or translate anything")
        append(if (r.english) " (but write it in English). " else ". ")
        append(TEXT_RULES)
        if (r.note.isNotBlank()) append("SPECIAL REQUEST from the user (follow it): ").append(r.note).append("\n")
        append("If you cannot access this video, reply with exactly: CANNOT_WATCH\nCAPTIONS:\n\"\"\"\n").append(caps.take(120_000)).append("\n\"\"\"")
    }

    /** captions थे पर नाम नहीं लग पाए = साफ़ बताओ (गढ़ो मत) */
    const val NO_SPEAKERS = "(नोट: बोलने वालों के नाम पहचाने नहीं जा सके, इसलिए यह YouTube के अपने captions का पूरा टेक्स्ट है, बिना नाम के।)\n\n"

    fun more(r: Req, tail: String): String =
        "You were writing the full ${if (r.mode == Mode.TEXT) "transcript" else "script"} of this video and stopped here (last lines):\n\"\"\"${tail.takeLast(600)}\"\"\"\n" +
            "Continue EXACTLY from after these lines to the end of the video, same language and format. Do not repeat what is already written. " +
            "If the script was already complete, reply with exactly: END"

    fun body(r: Req, ask: String, maxTokens: Int): String {
        val parts = JSONArray()
            .put(JSONObject().put("file_data", JSONObject().put("file_uri", r.url)))
            .put(JSONObject().put("text", ask))
        return JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("maxOutputTokens", maxTokens).put("temperature", 0.2)
                .put("mediaResolution", "MEDIA_RESOLUTION_LOW"))      // लंबा वीडियो भी (बोली के लिए कम रिज़ॉल्यूशन काफ़ी)
            .toString()
    }

    data class Out(val text: String, val cut: Boolean)

    /** pure: Gemini का जवाब -> लिखा हुआ + कटा (MAX_TOKENS)? null = कुछ नहीं */
    fun parse(json: String): Out? {
        val c = try { JSONObject(json).optJSONArray("candidates")?.optJSONObject(0) } catch (_: Exception) { null } ?: return null
        val p = c.optJSONObject("content")?.optJSONArray("parts") ?: return null
        val txt = (0 until p.length()).joinToString("") { i -> p.optJSONObject(i)?.takeIf { !it.optBoolean("thought") }?.optString("text").orEmpty() }.trim()
        if (txt.isBlank()) return null
        return Out(clean(txt), c.optString("finishReason") == "MAX_TOKENS")
    }

    /** markdown निशान हटाओ (चैट में सादा) */
    fun clean(t: String): String = t.replace("**", "").replace(Regex("(?m)^#{1,6}\\s*"), "").replace(Regex("(?m)^\\s*[*-]\\s+"), "• ").trim()

    fun cannot(t: String?): Boolean = t == null || t.trim().startsWith("CANNOT_WATCH")

    /** बोलने के लिए छोटी लाइन (पूरा लेख चैट में) */
    fun spoken(r: Req, title: String, text: String, parts: Int): String {
        val name = title.takeIf { it.isNotBlank() }?.let { "\"${it.take(60)}\" " } ?: ""
        // 30 नवंबर 2026 (मालिक): लंबा = "यह काफ़ी लंबा है… डॉक या फ़ाइल में" (चैट में डॉक / फ़ाइल वाला कार्ड)
        if (r.mode != Mode.SUMMARY && LongText.isLong(text)) return "वीडियो ${name}का पूरा टेक्स्ट तैयार है। " + LongText.SAY
        if (r.mode == Mode.TEXT) return "वीडियो ${name}का पूरा टेक्स्ट चैट में लिख दिया है" + (if (parts > 1) " ($parts हिस्सों में)।" else "।") +
            " कॉपी करने के लिए उस मैसेज को दबाकर रखिए।"
        return if (r.mode == Mode.SCRIPT) "वीडियो ${name}की पूरी स्क्रिप्ट चैट में लिख दी है" + (if (parts > 1) " ($parts हिस्सों में)।" else "।")
        else "वीडियो ${name}की पूरी समरी चैट में लिख दी है। " + text.lineSequence().map { it.trim() }.firstOrNull { it.length > 15 }.orEmpty().take(220)
    }

    fun header(r: Req, title: String, channel: String): String = buildString {
        append(when (r.mode) { Mode.TEXT -> "वीडियो का पूरा टेक्स्ट"; Mode.SCRIPT -> "वीडियो की पूरी स्क्रिप्ट"; else -> "वीडियो की समरी" })
        if (title.isNotBlank()) append(": ").append(title)
        if (channel.isNotBlank()) append(" (").append(channel).append(")")
        append("\n").append(r.url).append("\n\n")
    }

    // ---------------- नेटवर्क
    private val http: OkHttpClient by lazy {
        NetFix.builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(300, TimeUnit.SECONDS).callTimeout(330, TimeUnit.SECONDS).build()
    }

    /** title, channel (oEmbed - बिना key) */
    fun meta(r: Req): Pair<String, String> = try {
        val u = "https://www.youtube.com/oembed?format=json&url=" + java.net.URLEncoder.encode(r.url, "UTF-8")
        http.newCall(Request.Builder().url(u).build()).execute().use { res ->
            if (!res.isSuccessful) "" to "" else JSONObject(res.body?.string().orEmpty()).let { it.optString("title") to it.optString("author_name") }
        }
    } catch (_: Exception) { "" to "" }

    private fun call(keys: List<String>, models: List<String>, json: String): Out? {
        for (key in keys.take(2)) for (m in models) {
            try {
                val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                    .header("x-goog-api-key", key).post(json.toRequestBody("application/json".toMediaType())).build()
                val out = http.newCall(req).execute().use { res -> if (res.isSuccessful) parse(res.body?.string().orEmpty()) else null }
                if (out != null) return out
            } catch (e: Exception) { Quiet.note(e) }
        }
        return null
    }

    /** पूरा काम: समरी या पूरी स्क्रिप्ट (कई हिस्से). [onPart] = अब तक का लिखा (चैट में दिखाने को). null = वीडियो नहीं देख पाया */
    fun run(keys: List<String>, models: List<String>, r: Req, ask: String = prompt(r), onPart: (String, Int) -> Unit = { _, _ -> }): Pair<String, Int>? {
        val first = call(keys, models, body(r, ask, if (r.mode != Mode.SUMMARY) 60_000 else 6_000)) ?: return null
        if (cannot(first.text)) return null
        val sb = StringBuilder(first.text)
        var parts = 1; var cut = first.cut
        while (r.mode != Mode.SUMMARY && cut && parts < MAX_PARTS) {
            onPart(sb.toString(), parts)
            val next = call(keys, models, body(r, more(r, sb.toString()), 60_000)) ?: break
            if (next.text.trim() == "END" || cannot(next.text)) break
            sb.append("\n").append(next.text); parts++; cut = next.cut
        }
        return sb.toString() to parts
    }

    const val MAX_PARTS = 5

    /** captions -> पात्र-वार (Gemini). null = नहीं हो पाया (तब [NO_SPEAKERS] + captions). बहुत छोटा जवाब = शब्द छूटे, नहीं माना */
    fun speakers(keys: List<String>, models: List<String>, r: Req, caps: String, onPart: (String, Int) -> Unit = { _, _ -> }): Pair<String, Int>? {
        if (keys.isEmpty()) return null
        val out = run(keys, models, r, labelPrompt(r, caps), onPart) ?: return null
        val need = if (r.note.isBlank()) LongText.words(caps) * 6 / 10 else 1
        return out.takeIf { LongText.words(it.first) >= need }
    }

    /** pure: player JSON में playabilityStatus = वीडियो खुलेगा ही नहीं? -> साफ़ हिंदी वजह (null = ठीक है) */
    fun blockReason(json: String): String? = try {
        val p = JSONObject(json).optJSONObject("playabilityStatus")
        val st = p?.optString("status").orEmpty()
        val why = p?.optString("reason").orEmpty()
        when {
            st.isBlank() || st == "OK" -> null
            st == "LOGIN_REQUIRED" && Regex("(?i)age|उम्र|sign in to confirm your age").containsMatchIn(why) -> "यह वीडियो उम्र-सीमा वाला है, बिना लॉगिन के इसे नहीं सुन पाई।"
            st == "LOGIN_REQUIRED" && Regex("(?i)private|निजी").containsMatchIn(why) -> "यह वीडियो प्राइवेट है, इसलिए इसका टेक्स्ट नहीं निकाल पाई।"
            st == "LOGIN_REQUIRED" -> null        // कभी-कभी बॉट-जाँच - Gemini से कोशिश होगी
            Regex("(?i)private").containsMatchIn(why) -> "यह वीडियो प्राइवेट है, इसलिए इसका टेक्स्ट नहीं निकाल पाई।"
            Regex("(?i)(unavailable|removed|deleted|does not exist|not available)").containsMatchIn(why) || st == "ERROR" -> "यह वीडियो YouTube पर मौजूद नहीं है या हटा दिया गया है। लिंक एक बार जाँच लीजिए।"
            st == "UNPLAYABLE" -> "यह वीडियो यहाँ नहीं चल सकता" + (if (why.isNotBlank()) " (YouTube: ${why.take(80)})" else "") + ", इसलिए टेक्स्ट नहीं निकाल पाई।"
            else -> null
        }
    } catch (e: Exception) { Quiet.note(e); null }

    /** [captions] के समय मिली रुकावट (वीडियो id -> वजह) */
    @Volatile private var blocked: Pair<String, String>? = null
    fun blockedFor(id: String): String? = blocked?.takeIf { it.first == id }?.second

    // ---------------- 30 नवंबर 2026: असली captions (YouTube का अपना लिखा टेक्स्ट) - Gemini key / अनुमान की ज़रूरत नहीं

    data class Track(val url: String, val lang: String, val auto: Boolean)

    const val YT_CLIENT_VERSION = "20.10.38"

    /** pure: player API की body (Android ऐप वाला client) */
    fun playerBody(id: String): String = JSONObject()
        .put("context", JSONObject().put("client", JSONObject().put("clientName", "ANDROID").put("clientVersion", YT_CLIENT_VERSION)
            .put("androidSdkVersion", 34).put("hl", "hi").put("gl", "IN")))
        .put("videoId", id).put("contentCheckOk", true).put("racyCheckOk", true).toString()

    /** pure: player JSON -> caption tracks */
    fun tracks(json: String): List<Track> = try {
        val a = JSONObject(json).optJSONObject("captions")?.optJSONObject("playerCaptionsTracklistRenderer")?.optJSONArray("captionTracks")
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
            val t = a.optJSONObject(i) ?: return@mapNotNull null
            val u = t.optString("baseUrl").takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            Track(u, t.optString("languageCode"), t.optString("kind") == "asr")
        }
    } catch (_: Exception) { emptyList() }

    /** pure: कौन सा track - English माँगा = en; नहीं तो हिंदी, फिर English, फिर जो हो. हाथ से लिखे (auto नहीं) पहले */
    fun pick(ts: List<Track>, english: Boolean): Track? {
        val order = if (english) listOf("en", "hi") else listOf("hi", "en")
        fun base(l: String) = l.substringBefore('-').lowercase()
        for (l in order) {
            ts.firstOrNull { base(it.lang) == l && !it.auto }?.let { return it }
            ts.firstOrNull { base(it.lang) == l }?.let { return it }
        }
        return ts.firstOrNull { !it.auto } ?: ts.firstOrNull()
    }

    /** pure: track URL -> json3 वाला URL */
    fun json3Url(u: String): String = u.replace(Regex("&fmt=[^&]*"), "") + "&fmt=json3"

    /** pure: captions (json3 या XML) -> [mm:ss] वाले पैराग्राफ़ (हर ~[paraMs]). खाली = कुछ नहीं */
    fun captionText(body: String, paraMs: Long = 30_000): String {
        val cues = ArrayList<Pair<Long, String>>()
        val b = body.trim()
        if (b.startsWith("{")) try {
            val ev = JSONObject(b).optJSONArray("events") ?: JSONArray()
            for (i in 0 until ev.length()) {
                val e = ev.optJSONObject(i) ?: continue
                val segs = e.optJSONArray("segs") ?: continue
                val t = (0 until segs.length()).joinToString("") { segs.optJSONObject(it)?.optString("utf8").orEmpty() }
                if (t.isNotBlank()) cues.add(e.optLong("tStartMs") to t)
            }
        } catch (_: Exception) { return "" }
        else {
            Regex("<text start=\"([\\d.]+)\"[^>]*>(.*?)</text>", RegexOption.DOT_MATCHES_ALL).findAll(b)
                .forEach { m -> cues.add((m.groupValues[1].toDoubleOrNull() ?: 0.0).times(1000).toLong() to unescape(m.groupValues[2])) }
            if (cues.isEmpty()) Regex("<p t=\"(\\d+)\"[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL).findAll(b)
                .forEach { m -> cues.add((m.groupValues[1].toLongOrNull() ?: 0L) to unescape(m.groupValues[2].replace(Regex("<[^>]+>"), ""))) }
        }
        if (cues.isEmpty()) return ""
        val sb = StringBuilder(); var paraAt = -paraMs; var line = StringBuilder()
        for ((at, raw) in cues) {
            val t = raw.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
            if (t.isEmpty()) continue
            if (at - paraAt >= paraMs) {
                if (line.isNotBlank()) sb.append(line.toString().trim()).append("\n\n")
                line = StringBuilder("[${mmss(at)}] "); paraAt = at
            }
            line.append(t).append(' ')
        }
        if (line.isNotBlank()) sb.append(line.toString().trim())
        return sb.toString().trim()
    }

    fun mmss(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60) }

    private fun unescape(t: String) = t.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }

    /** YouTube के अपने captions से पूरा टेक्स्ट. null = captions नहीं / नहीं मिले (तब Gemini) */
    fun captions(r: Req): String? = try {
        val req = Request.Builder().url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", "com.google.android.youtube/$YT_CLIENT_VERSION (Linux; U; Android 14) gzip")
            .post(playerBody(r.id).toRequestBody("application/json".toMediaType())).build()
        val t = http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) null else res.body?.string().orEmpty().let { j ->
                blocked = blockReason(j)?.let { r.id to it }
                pick(tracks(j), r.english)
            }
        }
        if (t == null) null else http.newCall(Request.Builder().url(json3Url(t.url)).build()).execute().use { res ->
            if (res.isSuccessful) captionText(res.body?.string().orEmpty()).takeIf { it.length > 40 } else null
        }
    } catch (e: Exception) { Quiet.note(e); null }
}
