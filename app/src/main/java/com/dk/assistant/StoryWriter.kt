package com.dk.assistant

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/**
 * Story Writer Agent (v4.0): lambi Hindi kahaniyaan (10-30 min) - sirf text, koi awaaz nahi.
 * Kahani chhote bhaagon (~500 shabd, 150 shabd/minute) me banti hai: har bhaag = ek alag request, pichhle saare bhaag context me
 * (naam/baatein na badlein). Iska system prompt alag hai - baaki agents (DK, Coding) ka prompt nahi chhoota.
 */
object StoryPlan {
    /** पुराना (ContentWriter/नियम 1) - कहानी की लंबाई अब [SPEAK_WPM] से */
    const val WORDS_PER_MIN = 140
    /** 3 दिसंबर 2026 दोपहर (मालिक: "Speaking pace = 150 spoken words per minute", "parts of about 500 words each", "Never write a part longer than 600 words") */
    const val SPEAK_WPM = 150
    const val WORDS_PER_PART = 500
    const val MAX_PART = 600
    val LENGTHS = listOf(10, 15, 20, 25, 30)

    fun words(minutes: Int) = minutes * SPEAK_WPM
    /** 600 शब्द तक = 1 भाग (2-3 मिनट); बाकी ~500 के भाग, कम से कम 2 (5 मिनट = 2, 10 = 3, 20 = 6, 30 = 9) */
    fun parts(minutes: Int) = if (words(minutes) <= MAX_PART) 1 else ceil(words(minutes).toDouble() / WORDS_PER_PART).toInt().coerceAtLeast(2)

    /** हर भाग के शब्द = कुल शब्द / भाग (ऊपर गोल) - जोड़ कभी न्यूनतम से कम नहीं */
    fun perPart(minutes: Int, total: Int): Int = ceil(words(minutes).toDouble() / total.coerceAtLeast(1)).toInt()
    /** मालिक: "At least one twist (10+ min: 2-3; 20-30 min: 3-5)" */
    fun twists(minutes: Int) = when { minutes < 10 -> 1; minutes < 20 -> 2; minutes < 30 -> 3; else -> 4 }

    /** Is bhaag ki request (user turn). part = 1..total */
    fun request(topic: String, minutes: Int, part: Int, total: Int, extra: String = ""): String {
        val per = perPart(minutes, total)
        val stage = when {
            // 2 दिसंबर 2026 (मालिक: "आख़िर में नैतिक पंक्ति/उपदेश बिल्कुल नहीं; सीख घटना से, अंत किसी तस्वीर या आवाज़ पर")
            part == total -> "This is the LAST part: bring the climax and a satisfying, heartfelt ending. NO spoken moral sermon inside the story - the story itself ends on an image or a sound; resolve every main problem and show how each character changed. Then, as the very last thing, write a line with exactly \"Moral:\" and under it 2-4 strong lines of the story's own deep lesson (not generic). Nothing after the moral. The story must be fully complete at the end of this part."
            part == total - 1 -> "Build strongly towards the climax, but do NOT end the story yet."
            else -> "Keep the story moving with steady suspense. Do NOT end the story yet."
        }
        val common = "Write about $per Hindi words (not fewer - if short, add real scenes, never filler; never above $MAX_PART). $stage Every sentence must be complete; end this part at the end of a complete sentence (never with \"...\"). " +
            "Do NOT write any part heading (like \"भाग $part\"), notes, word counts or explanations - only the story text."
        return if (part == 1) {
            val t = topic.trim().ifBlank { "(कोई विषय नहीं दिया - खुद एक सच्चा, दिल को छूने वाला, रोज़ की ज़िंदगी से जुड़ा विषय चुनो)" }
            "कहानी का विषय / निर्देश: $t\n" +
                "कहानी की लंबाई: $minutes मिनट (लगभग ${words(minutes)} शब्द), कुल $total भाग, हर भाग लगभग $per शब्द। " +
                "Twists: ${twists(minutes)}.\n\n" +
                "Now write ONLY part 1 of $total. First line: the story title as \"शीर्षक: <title>\". Then start the story with a strong hook. $common" + extra
        } else {
            "Now write ONLY part $part of $total. Continue exactly from where part ${part - 1} ended - same names, same facts, nothing new without setup. " +
                "Start directly with a dialogue line. Do not repeat the title. $common" + extra
        }
    }

    private val HEADING = Regex("^\\s*[#*\\s]*(भाग|part|पार्ट)\\s*[0-9०-९]+.*$", RegexOption.IGNORE_CASE)
    private val TITLE = Regex("^\\s*[#*\\s]*(शीर्षक|title|कहानी का नाम)\\s*[:：-]\\s*", RegexOption.IGNORE_CASE)
    private val END = charArrayOf('।', '!', '?', '|', '॥', '.')  // '.' = 3 दिसंबर 2026: English कहानी

    /** AI ke text se bhaag-heading, markdown aur khaali lines saaf */
    fun clean(raw: String): String = raw.replace(Regex("(?s)<think>.*?</think>"), "")
        .replace("**", "").replace("__", "")
        .lines().map { it.trimEnd().replace(Regex("^#+\\s*"), "") }
        .filterNot { HEADING.matches(it) && it.length < 40 }
        .joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()

    /** Pehle bhaag se shirshak alag: (title, baaki kahani) */
    fun splitTitle(text: String): Pair<String, String> {
        val lines = text.lines()
        val i = lines.indexOfFirst { it.isNotBlank() }
        if (i < 0) return "" to text
        val first = lines[i]
        if (!TITLE.containsMatchIn(first)) return "" to text
        val title = first.replace(TITLE, "").trim().trim('"', '“', '”', '*')
        return title to lines.drop(i + 1).joinToString("\n").trim()
    }

    /** Aadha kata vakya hatao: aakhri poore vakya tak (। ! ? aur uske baad ka band quote) */
    fun trimToSentence(t: String): String {
        val s = t.trimEnd().removeSuffix("...").removeSuffix("…").trimEnd()
        if (s.isEmpty()) return s
        val last = s.last()
        if (last in END || ((last == '"' || last == '”' || last == ')') && s.length > 1 && s[s.length - 2] in END)) return s
        val idx = s.lastIndexOfAny(END)
        if (idx < s.length / 2) return s           // aadhe se zyada katega - jaisa hai waisa rakho
        var end = idx + 1
        while (end < s.length && (s[end] == '"' || s[end] == '”' || s[end] == ')')) end++
        return s.substring(0, end)
    }

    fun wordCount(t: String) = t.split(Regex("\\s+")).count { it.isNotBlank() }
}

/** Kahani likhne wali AI: "AI दिमाग" me chuni company/key/model. Apna HTTP - Coding/DK ka koi client nahi badla */
class StoryAi(val provider: Provider, private val key: String, val model: String, private val base: String) {
    val label get() = "${provider.name} ($model)"
    /** 14 नवंबर 2026 (मालिक): AI दिमाग में कहानी का मॉडल खुद चुना ([BrainPin]) = सिर्फ़ वही, बैकअप मॉडल नहीं */
    var only = false

    data class Out(val text: String, val cut: Boolean)

    /** 20 नवंबर 2026: यह (चिप में चुना मॉडल) न चले = पीछे वाला पुराना रास्ता; [onFail] यूज़र को बताता है */
    var next: StoryAi? = null
    var onFail: ((Exception) -> Unit)? = null

    /** 30 दिसंबर 2026 (मालिक: "दोबारा लिखो के बाद भी सही नहीं"): जाँच/सुधार कम [temp] पर - 0.9 पर हर बार नई चीज़ें आ जाती थीं */
    fun write(system: String, msgs: List<Pair<String, String>>, temp: Double = 0.9): Out {
        val after = next ?: return writeOwn(system, msgs, temp)
        return try { writeOwn(system, msgs, temp) } catch (e: java.io.IOException) {
            if (stopped) throw e            // 2 दिसंबर 2026: "रोकें" = अगले मॉडल पर नहीं जाना
            onFail?.invoke(e)
            after.write(system, msgs, temp)
        } catch (e: AiException) {
            // 2 दिसंबर 2026 (मालिक: "मॉडल काम नहीं कर रहा"): चुना मॉडल बंद/हटा/कोटा ख़त्म = पीछे वाला (सबसे नया / पुराना रास्ता)
            if (stopped || e.code !in listOf(0, 400, 403, 404, 429, 500, 503)) throw e
            onFail?.invoke(e)
            after.write(system, msgs, temp)
        }
    }

    /**
     * 2 दिसंबर 2026 (DK थंबनेल डिज़ाइनर): फ़ोटो के साथ एक सवाल. फ़ोटो नहीं = [write].
     * यह मॉडल फ़ोटो न देख सके / न चले = पीछे वाला ([next]); कोई न चले = आख़िरी गलती.
     */
    fun see(system: String, text: String, img: ByteArray?, mime: String = "image/jpeg"): Out {
        if (img == null) return write(system, listOf("user" to text))
        val b64 = android.util.Base64.encodeToString(img, android.util.Base64.NO_WRAP)
        return try { if (provider.isGemini) geminiImg(system, text, b64, mime) else openAiImg(system, text, b64, mime) }
        catch (e: java.io.IOException) {
            val after = next
            if (stopped || after == null) throw e
            DKLog.d("Story: $model फ़ोटो नहीं -> अगला (${e.message?.take(60)})")
            after.see(system, text, img, mime)
        }
    }

    private fun geminiImg(system: String, text: String, b64: String, mime: String): Out {
        var last: AiException? = null
        for (m in if (only) listOf(model) else OneKeyLanes.order(OneKeyLanes.Lane.HEAVY, GeminiModels.order(model, GeminiClient.BACKUP_MODELS))) {
            try {
                val parts = JSONArray().put(JSONObject().put("text", text))
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", b64)))
                val body = JSONObject()
                    .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                    .put("generationConfig", JSONObject().put("maxOutputTokens", 8192).put("temperature", 0.8))
                val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
                    .header("x-goog-api-key", key).post(body.toString().toRequestBody(JSON)).build()
                val c = JSONObject(exec(req)).optJSONArray("candidates")?.optJSONObject(0) ?: throw AiException(0, "Gemini ने खाली जवाब दिया")
                val p = c.optJSONObject("content")?.optJSONArray("parts") ?: throw AiException(0, "Gemini ने खाली जवाब दिया (${c.optString("finishReason")})")
                val sb = StringBuilder()
                for (i in 0 until p.length()) { val x = p.optJSONObject(i) ?: continue; if (!x.optBoolean("thought")) sb.append(x.optString("text")) }
                return Out(sb.toString(), c.optString("finishReason") == "MAX_TOKENS")
            } catch (e: AiException) {
                last = e
                if (e.code !in listOf(404, 429, 500, 503)) throw e
            }
        }
        throw last ?: AiException(0, "Gemini से जवाब नहीं मिला")
    }

    private fun openAiImg(system: String, text: String, b64: String, mime: String): Out {
        val content = JSONArray().put(JSONObject().put("type", "text").put("text", text))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:$mime;base64,$b64")))
        val arr = JSONArray().put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", content))
        val body = JSONObject().put("model", model).put("messages", arr).put("max_tokens", 4000).put("temperature", 0.8)
        val req = Request.Builder().url(base.trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("HTTP-Referer", "https://github.com/dk-assistant").header("X-Title", "DK Thumbnail Designer")
            .post(body.toString().toRequestBody(JSON)).build()
        val ch = JSONObject(exec(req)).optJSONArray("choices")?.optJSONObject(0) ?: throw AiException(0, "${provider.name} ने खाली जवाब दिया")
        return Out(ch.optJSONObject("message")?.optString("content").orEmpty(), ch.optString("finish_reason") == "length")
    }

    private fun writeOwn(system: String, msgs: List<Pair<String, String>>, temp: Double = 0.9): Out =
        if (provider.isGemini) gemini(system, msgs, temp) else openAi(system, msgs, 6000, temp)

    private fun gemini(system: String, msgs: List<Pair<String, String>>, temp: Double = 0.9): Out {
        var last: AiException? = null
        for (m in if (only) listOf(model) else OneKeyLanes.order(OneKeyLanes.Lane.HEAVY, GeminiModels.order(model, GeminiClient.BACKUP_MODELS))) {   // 15 नवंबर 2026: कहानी = भारी लेन
            try { return geminiOnce(m, system, msgs, temp) } catch (e: AiException) {
                if (last == null || GeminiModels.isGone(last.code, last.message.orEmpty())) last = e
                if (e.code !in listOf(404, 429, 500, 503)) throw e
                DKLog.d("Story: $m -> ${e.code}, अगला मॉडल")
            }
        }
        throw last ?: AiException(0, "Gemini से जवाब नहीं मिला")
    }

    private fun geminiOnce(m: String, system: String, msgs: List<Pair<String, String>>, temp: Double = 0.9): Out {
        val contents = JSONArray()
        msgs.forEach { (r, t) ->
            contents.put(JSONObject().put("role", if (r == "user") "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", t))))
        }
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 8192).put("temperature", temp))
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent")
            .header("x-goog-api-key", key).post(body.toString().toRequestBody(JSON)).build()
        val c = JSONObject(exec(req)).optJSONArray("candidates")?.optJSONObject(0) ?: throw AiException(0, "Gemini ने खाली जवाब दिया")
        val p = c.optJSONObject("content")?.optJSONArray("parts") ?: throw AiException(0, "Gemini ने खाली जवाब दिया (${c.optString("finishReason")})")
        val sb = StringBuilder()
        for (i in 0 until p.length()) { val x = p.optJSONObject(i) ?: continue; if (!x.optBoolean("thought")) sb.append(x.optString("text")) }
        return Out(sb.toString(), c.optString("finishReason") == "MAX_TOKENS")
    }

    private fun openAi(system: String, msgs: List<Pair<String, String>>, maxTok: Int, temp: Double = 0.9): Out {
        val arr = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        msgs.forEach { (r, t) -> arr.put(JSONObject().put("role", if (r == "user") "user" else "assistant").put("content", t)) }
        val body = JSONObject().put("model", model).put("messages", arr).put("max_tokens", maxTok).put("temperature", temp)
        val req = Request.Builder().url(base.trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("HTTP-Referer", "https://github.com/dk-assistant").header("X-Title", "DK Story Writer")
            .post(body.toString().toRequestBody(JSON)).build()
        val raw = try { exec(req) } catch (e: AiException) {
            if (e.code == 400 && maxTok > 2000 && (e.message ?: "").contains("token", true)) return openAi(system, msgs, maxTok / 2, temp)
            throw e
        }
        val ch = JSONObject(raw).optJSONArray("choices")?.optJSONObject(0) ?: throw AiException(0, "${provider.name} ने खाली जवाब दिया")
        return Out(ch.optJSONObject("message")?.optString("content").orEmpty(), ch.optString("finish_reason") == "length")
    }

    private fun exec(req: Request): String = http.newCall(req).also { now = it; if (stopped) it.cancel() }.execute().use { r ->
        val s = r.body?.string() ?: ""
        if (!r.isSuccessful) {
            val m = try { JSONObject(s).optJSONObject("error")?.optString("message") ?: s.take(200) } catch (_: Exception) { s.take(200) }
            throw AiException(r.code, m)
        }
        s
    }

    companion object {
        private val JSON = "application/json".toMediaType()

        /** 2 दिसंबर 2026 (मालिक: "स्टॉप करूँ तो तुरंत रुके"): अभी चल रही HTTP कॉल - रोकते ही काट दी जाती है (पहले 3 मिनट तक इंतज़ार) */
        @Volatile private var now: okhttp3.Call? = null
        @Volatile var stopped = false
        fun cancelNow() { stopped = true; try { now?.cancel() } catch (e: Exception) { Quiet.note(e) } }

        /** स्टोरी स्क्रीन पर खुद चुना मॉडल ([StoryModels]) - "" = अपने-आप */
        const val PREFS = "dk_story"
        const val MODEL = "model"

        fun picked(c: Context): StoryModels.Pick? = StoryModels.decode(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(MODEL, null))

        fun pick(c: Context, p: StoryModels.Pick?) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(MODEL, StoryModels.encode(p)).apply()
        }

        /** कंपनी + मॉडल -> StoryAi (उस कंपनी की ऐप में डली key से). key नहीं = null */
        private fun of(c: Context, p: StoryModels.Pick): StoryAi? {
            val prov = Providers.byId(p.provider) ?: return null
            val key = com.dk.assistant.dkai.SelectedModel.keyFor(c, prov.id)
            val base = if (prov.isGemini) "" else Prefs.baseUrl(c, prov.id).ifBlank { prov.baseUrl }
            if (key.isBlank() || (!prov.isGemini && base.isBlank())) return null
            return StoryAi(prov, key, p.model, base).also { it.only = true }
        }
        private val http = com.dk.assistant.NetFix.builder().connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(150, TimeUnit.SECONDS).callTimeout(180, TimeUnit.SECONDS).build()

        /** "AI दिमाग" wali company. null = key/model nahi */
        fun fromPrefs(c: Context): StoryAi? {
            // 2 दिसंबर 2026: स्टोरी स्क्रीन पर चुना मॉडल सबसे पहले; सूची से हट गया = अपने-आप. न चले = सबसे नया फ्री, फिर पुराना रास्ता
            val groups = try { com.dk.assistant.dkai.DkaiModelList.groups(c) } catch (e: Exception) { Quiet.note(e); emptyList() }
            val mine = picked(c)?.takeIf { StoryModels.stillThere(it, groups) }?.let { of(c, it) }
            val old = fromPrefsOld(c)
            val fresh = StoryModels.newest(groups, mine?.let { StoryModels.Pick(it.provider.id, it.model) })?.let { of(c, it) }
                ?.takeIf { f -> old == null || f.model != old.model }
            if (mine != null) {
                fresh?.next = old
                mine.next = fresh ?: old
                return mine
            }
            if (old == null) return fresh
            if (fresh != null) {
                var tail: StoryAi = old
                while (tail.next != null) tail = tail.next!!
                tail.next = fresh
            }
            return old
        }

        /** पहले जैसा क्रम (चिप → AI दिमाग का पिन → चालू कंपनी) */
        private fun fromPrefsOld(c: Context): StoryAi? {
            val auto = fromPrefsAuto(c)
            // 20 नवंबर 2026 (मालिक): चिप का चुना मॉडल पहले (अकेला); न चले = बताकर पुराना रास्ता. Auto = पहले जैसा
            val r = com.dk.assistant.dkai.SelectedModel.resolve(c) ?: return auto
            return StoryAi(r.provider, r.key, r.model, r.base).also { s ->
                s.only = true; s.next = auto
                s.onFail = { e -> com.dk.assistant.dkai.SelectedModel.failed(c, r.model, e, auto?.label) }
            }
        }

        /** चिप में Auto = यही पुराना क्रम */
        private fun fromPrefsAuto(c: Context): StoryAi? {
            BrainPin.resolve(c, BrainPin.STORY)?.let { r -> return StoryAi(r.provider, r.key, r.model, r.base).also { it.only = true } }
            val p = Providers.byId(Prefs.activeProvider(c)) ?: return null
            val key = Prefs.key(c, p.id); val model = Prefs.model(c, p.id); val base = Prefs.baseUrl(c, p.id)
            if (key.isBlank() || model.isBlank() || (!p.isGemini && base.isBlank())) return null
            return StoryAi(p, key, model, base)
        }
    }
}

/** Kahani ka session - screen band/ghumane par bhi bhaag aur chal raha kaam bane rahein */
object StorySession {
    var topic = ""
    var minutes = 10
    /** 2 दिसंबर 2026: कितने किरदार (null = AI खुद तय करे) */
    var chars: Int? = null
    /** 2 दिसंबर 2026: रेफरेंस कहानी (सिर्फ़ अंदाज़ के लिए; नक़ल code से जाँची जाती है) */
    var reference = ""
    /** पहले भाग की माँग में जुड़ी बात (किरदार + इस कहानी की अलग बनावट + पिछली कहानियाँ) - हर भाग में वही */
    var firstExtra = ""
    /** 2 दिसंबर 2026: कहानी का प्रकार ("" = शीर्षक/विषय से AI समझे) और सबसे ऊपर का पात्र-परिचय */
    var genre = ""
    var cast = ""
    /** 2 दिसंबर 2026 रात: चुनी शैलियाँ (3 तक, मिलाकर), कहानी की योजना, अभी का चरण (स्क्रीन पर), आख़िरी जाँच का नतीजा */
    var styles: List<StoryStyle> = emptyList()
    /** 3 दिसंबर 2026: फ़ॉर्म की सारी settings (भाषा, लंबाई, प्रकार, टोन, अंत, अनुपात, जगह, ट्विस्ट, हुक, भाव-संकेत) - हर AI माँग और code-जाँच में */
    var opts = StoryOptions()
    var bible: StoryBible? = null
    @Volatile var phase = ""
    var qualityNote = ""
    private var planExtra = ""
    private var planTried = false
    private var checked = false
    /** पिछले भाग की code-जाँच की छोटी बातें - अगले भाग की माँग में */
    private var carry = ""
    private var pick: StoryCraft.Pick? = null
    private var remembered = false
    var total = 0
    var title = ""
    val parts = mutableListOf<String>()
    /** Kis bhaag par galti hui (retry ke liye) - null = koi galti nahi */
    var error: String? = null
    var stopped = false
    var job: Job? = null
    val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile var listener: (() -> Unit)? = null
    // 2 दिसंबर 2026: "रोकें" दबाते ही busy नहीं (पुराना काम पीछे ख़त्म होता रहे); [gen] = पुराना काम नई कहानी का हाल न बदले
    val busy get() = job?.isActive == true && !stopped
    private var gen = 0
    val done get() = total > 0 && parts.size >= total

    private fun notifyUi() = listener?.invoke()

    /** Nayi kahani: pichhli saaf, bhaag 1 se */
    fun start(c: Context, topic: String, minutes: Int, chars: Int? = null, reference: String = "", genre: String = "", styles: List<StoryStyle> = emptyList()) {
        if (busy) return
        this.topic = topic.trim(); this.minutes = minutes; this.chars = chars; this.reference = reference.trim(); this.genre = genre.trim(); cast = ""
        this.styles = styles.distinct().take(StoryStyle.MAX); bible = null; planTried = false; checked = false; carry = ""; qualityNote = ""; phase = ""
        // 2 दिसंबर 2026 (मालिक: "हर कहानी अलग, एक ही ढर्रे पर नहीं"): जगह/विलेन/बनावट/शुरुआत code से, पिछली कहानियों से अलग
        val past = history(c)
        opts = syncOpts(opts, minutes, chars, this.genre, this.styles)
        pick = opts.pick(StoryCraft.pick(past, System.nanoTime())).also { firstExtra = StoryCraft.firstExtra(chars, it, past) + StoryCraft.genreExtra(this.genre) + StoryCraft.INTRO_EXTRA + StoryCraft.refExtra(this.reference) + StoryStyle.extra(this.styles) + opts.rules()
            planExtra = StoryCraft.firstExtra(chars, it, past) + StoryCraft.refExtra(this.reference) + opts.rules() }
        remembered = false
        total = StoryPlan.parts(minutes); title = ""; parts.clear(); error = null; stopped = false
        resume(c)
    }

    /** फ़ॉर्म की settings को इस कहानी की असली लंबाई/किरदार/प्रकार/शैली से मिलाओ (DK लाइव से आई कहानी में मिनट अलग हो सकते) */
    fun syncOpts(o: StoryOptions, minutes: Int, chars: Int?, genre: String, styles: List<StoryStyle>): StoryOptions {
        val len = if (o.minutes == minutes) o.length else ""
        val g = if (o.genreText().trim() == genre.trim()) o.genre else genre
        return o.copy(minutes = minutes, length = len, chars = chars, genre = g, genreCustom = if (g == StoryOpt.CUSTOM) o.genreCustom else "", styles = styles)
    }

    /** एक भाग की माँग: StoryPlan की माँग → settings के हिसाब से (भाषा/ट्विस्ट/हुक/अंत) + हर भाग में settings की याद */
    private fun req(part: Int, extra: String) = opts.adapt(StoryPlan.request(topic, minutes, part, total, extra), minutes) + opts.reminder(part, total)

    // 2 दिसंबर 2026 (मालिक: "स्टॉप तुरंत"): चल रही AI कॉल भी उसी पल काटो, स्क्रीन तुरंत बताए
    fun stop() {
        stopped = true; StoryAi.cancelNow(); job?.cancel()
        error = if (done) null else "रोक दिया — भाग ${parts.size + 1} से आगे लिख सकते हैं"
        if (done) { checked = true; phase = "" }
        notifyUi()
    }

    /** Agla bhaag (ya galti wala bhaag dobara) se poora hone tak */
    fun resume(c: Context) {
        if (busy || total == 0 || done) return
        val app = c.applicationContext
        job?.cancel()
        val g = ++gen
        error = null; stopped = false; StoryAi.stopped = false
        job = scope.launch {
            try {
                val ai = StoryAi.fromPrefs(app) ?: run { error = "कहानी के लिए AI key नहीं मिली — सेटिंग्स → AI दिमाग → DK चैट में key डालें"; return@launch }
                // 2 दिसंबर 2026 रात: लिखने से पहले योजना (किरदार-प्रोफ़ाइल, गलतियों का हिसाब, समय-रेखा, हर भाग की घटना). न बने = पुराना तरीका
                if (parts.isEmpty() && bible == null && !planTried) {
                    phase = "कहानी की योजना बना रहा हूँ (किरदार, घटनाएँ, समय)…"; notifyUi()
                    val b = withContext(Dispatchers.IO) { plan(ai) }
                    if (g != gen) return@launch
                    planTried = true
                    if (b != null) { bible = b; firstExtra += b.brief() + (if (b.title.isNotBlank()) "\nUse this title (or a better one): ${b.title}" else "") }
                }
                while (parts.size < total) {
                    val n = parts.size + 1
                    phase = "भाग $n / $total लिख रहा हूँ और जाँच रहा हूँ…"
                    notifyUi()
                    val text = withContext(Dispatchers.IO) { writePart(ai, n) }
                    if (g != gen) return@launch
                    if (text.isBlank()) throw AiException(0, "AI ने खाली भाग दिया")
                    parts.add(text)
                    DKLog.d("Story: भाग $n/$total (${StoryPlan.wordCount(text)} शब्द)")
                }
                // 2 दिसंबर 2026 रात: पूरी कहानी की आख़िरी जाँच → कमी वाले भाग (2 तक) सुधार. न चले = कहानी वैसी ही
                if (!checked && g == gen) { checked = true; finalCheck(ai, g); ensureLength(ai, g); unifySpelling() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (stopped && g == gen && !done) error = "रोक दिया — भाग ${parts.size + 1} से आगे लिख सकते हैं"
            } catch (e: Exception) {
                if (g == gen && !done) error = if (stopped) "रोक दिया — भाग ${parts.size + 1} से आगे लिख सकते हैं"
                    else "भाग ${parts.size + 1} नहीं लिख पाया: " + (e.message ?: e.javaClass.simpleName).take(200)
                DKLog.d("Story गलती: ${e.javaClass.simpleName} ${e.message}")
            } finally {
                if (g == gen) phase = ""
                if (done && g == gen) remember(app)
                notifyUi()
                // v3.102: DK लाइव चल रही हो तो कहानी का सच्चा नतीजा उसे (वही बोलकर बताए)
                LiveReport.note(LiveConnect.storyDoneNote(title, parts.size, total, if (done) null else error))
            }
        }
        notifyUi()
    }

    private const val PREFS = "dk_story"
    private const val HIST = "history"

    /** लिखी जा चुकी कहानियाँ (शीर्षक, किरदार, विलेन, बनावट) - नई कहानी इनसे अलग */
    fun history(c: Context): List<StoryCraft.Past> =
        StoryCraft.parse(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(HIST, null))

    private fun remember(c: Context) {
        if (remembered || parts.isEmpty()) return
        remembered = true
        val p = pick
        val edges = StoryCraft.edgeLines(parts)
        val past = StoryCraft.Past(title.ifBlank { topic.take(40) }, topic.take(120), StoryCraft.names(parts.joinToString("\n")),
            p?.villain.orEmpty(), p?.shape.orEmpty(), p?.setting.orEmpty(), System.currentTimeMillis(), p?.problem.orEmpty(), p?.ending.orEmpty(),
            p?.hook.orEmpty(), p?.twist.orEmpty(), edges.first, edges.second)
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(HIST, StoryCraft.json(StoryCraft.add(history(c), past))).apply()
    }

    /** Ek bhaag: pichhle saare bhaag context me (user request / model jawab ki jodi) */
    private fun writePart(ai: StoryAi, n: Int): String {
        val msgs = mutableListOf<Pair<String, String>>()
        // 2 दिसंबर 2026 रात (टोकन): लंबी कहानी = भाग 1 + आख़िरी 4 भाग पूरे, बीच के भाग उनकी घटना + आख़िरी लाइनें
        val keep = StoryWindow.keep(parts.size)
        parts.forEachIndexed { i, p ->
            if (i !in keep) {
                if (i == 1) StoryWindow.summary(parts, keep, bible)?.let { (u, m) -> msgs.add("user" to u); msgs.add("model" to m) }
                return@forEachIndexed
            }
            msgs.add("user" to req(i + 1, if (i == 0) firstExtra + beatNote(1) else beatNote(i + 1)))
            msgs.add("model" to (if (i == 0) (if (title.isNotBlank()) "शीर्षक: $title\n\n" else "") + (if (cast.isNotBlank()) "पात्र-परिचय:\n$cast\n---\n" else "") + p else p))
        }
        // 2 दिसंबर 2026: पिछले भाग में डायलॉग कम/ज़्यादा = इसी माँग में सुधार (अलग AI कॉल नहीं)
        msgs.add("user" to req(n, if (n == 1) firstExtra + beatNote(1) else beatNote(n) + carryNote() + opts.ratioNote(parts.lastOrNull().orEmpty()) + StoryCraft.fixNote(reference, parts.lastOrNull().orEmpty()) + StoryCraft.repeatNote(parts) +
            (if (n == total && n > 1) " Before writing this LAST part, silently review the WHOLE story above (logic, continuity, missing/sudden characters, repeated lines, believable climax, clear message) and make this ending fix any loose thread." + StoryFix.lastNote(bible) else "")))
        val out = ai.write(StoryCraft.system(StoryPrompt.SYSTEM), msgs)
        var t = StoryPlan.clean(out.text)
        if (n == 1) { val (tt, rest) = StoryPlan.splitTitle(t); if (tt.isNotBlank()) { title = tt; t = rest } }
        // 2 दिसंबर 2026: सबसे ऊपर का पात्र-परिचय अलग (स्क्रीन पर ऊपर दिखे, आवाज़ में न पढ़ा जाए)
        if (n == 1) { val (cs, rest) = StoryCraft.splitCast(t); if (cs.isNotBlank()) { cast = cs; t = rest } }
        // 3 दिसंबर 2026: code से पक्का - "..." वाली अधूरी लाइन नहीं, भाव-संकेत OFF = "नाम:" ही
        t = opts.polish(t)
        // 2 दिसंबर 2026 (मालिक: "रेफरेंस से मैच न करे, YouTube पर कॉपीराइट का झंझट नहीं"): इस भाग ने रेफरेंस की लाइनें उठाईं = एक बार नए शब्दों में
        val same = StoryCraft.copied(reference, t)
        if (same.size >= 2) {
            DKLog.d("Story: भाग $n में रेफरेंस से ${same.size} टुकड़े मिले - नए शब्दों में दोबारा")
            val again = ai.write(StoryCraft.system(StoryPrompt.SYSTEM), msgs + listOf("model" to t, "user" to
                "These lines are copied from the reference story: " + same.take(6).joinToString("; ") { "\"$it\"" } +
                ". Rewrite this SAME part completely in your own new words and new dialogue (same events of YOUR story, nothing from the reference). Only the story text."))
            val t2 = StoryPlan.clean(again.text).let { if (n == 1) StoryPlan.splitTitle(it).second.ifBlank { it }.let { x -> StoryCraft.splitCast(x).second } else it }
            if (t2.isNotBlank() && StoryCraft.copied(reference, t2).size < same.size) t = opts.polish(t2)
        }
        // 2 दिसंबर 2026 रात: code से जाँच (अनुपात, अंग्रेज़ी, दोहराव, गलती किसी और के नाम, अनजान किरदार). बड़ी गड़बड़ = एक बार सुधार, कम गड़बड़ वाला रखो
        var issues = opts.adjust(StoryCheck.part(t, n, total, bible, parts), t, n)
        if (issues.any { it.severe }) {
            DKLog.d("Story: भाग $n जाँच - ${StoryCheck.note(issues).take(300)} - सुधार")
            try {
                val again = ai.write(StoryCraft.system(StoryPrompt.SYSTEM), msgs + listOf("model" to t, "user" to
                    "Checking this part found these problems: " + StoryCheck.note(issues) + ". Rewrite this SAME part (same events from your plan, same names) fixing all of them. " +
                    (if (n == total) (if (opts.moralLine) "Keep the ending and the final \"Moral:\" section. " else "Keep the ending (no \"Moral:\" line). ") else "No moral in this part. ") + "Only the story text." + opts.reminder(n, total)))
                val t2 = opts.polish(StoryPlan.clean(again.text).let { if (n == 1) StoryPlan.splitTitle(it).second.ifBlank { it }.let { x -> StoryCraft.splitCast(x).second } else it })
                val i2 = opts.adjust(StoryCheck.part(t2, n, total, bible, parts), t2, n)
                if (t2.isNotBlank() && StoryPlan.wordCount(t2) * 10 >= StoryPlan.wordCount(t) * 6 && StoryCheck.score(i2) < StoryCheck.score(issues)) { t = t2; issues = i2 }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                if (stopped) throw e
                DKLog.d("Story: भाग $n सुधार नहीं हुआ: ${e.message}")
            }
        }
        // 3 दिसंबर 2026 दोपहर (मालिक: "LENGTH - NEVER FALL SHORT ... If short, add real scenes (not filler)"): code से गिनती, कम = एक बार बढ़वाओ
        val per = StoryPlan.perPart(minutes, total)
        if (StoryPlan.wordCount(t) < per * 9 / 10) {
            try {
                val want = per.coerceAtMost(StoryVeteran.MAX_PART)
                val again = ai.write(StoryCraft.system(StoryPrompt.SYSTEM), msgs + listOf("model" to t, "user" to
                    "This part has only ${StoryPlan.wordCount(t)} words (counted by code) - it must be about $want words (never above ${StoryVeteran.MAX_PART}). " +
                    "Rewrite this SAME part longer by adding REAL scenes that fit the plan (a real exchange of dialogue, a small action, a clue that matters later) - no filler, no repetition, same events and names. " +
                    (if (n == total) (if (opts.moralLine) "Keep the ending and the final \"Moral:\" section. " else "Keep the ending (no \"Moral:\" line). ") else "No moral in this part. ") + "Only the story text." + opts.reminder(n, total)))
                val t2 = opts.polish(StoryPlan.clean(again.text).let { if (n == 1) StoryPlan.splitTitle(it).second.ifBlank { it }.let { x -> StoryCraft.splitCast(x).second } else it })
                if (StoryVeteran.grown(t, t2, n, total, bible, (parts + t2).take(n), opts)) {
                    DKLog.d("Story: भाग $n छोटा था (${StoryPlan.wordCount(t)}) - बढ़ाकर ${StoryPlan.wordCount(t2)} शब्द")
                    t = t2; issues = opts.adjust(StoryCheck.part(t, n, total, bible, parts), t, n)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                if (stopped) throw e
                DKLog.d("Story: भाग $n बढ़ाया नहीं गया: ${e.message}")
            }
        }
        carry = StoryCheck.note(issues.filter { !it.severe })
        // Moral: सिर्फ़ आख़िरी भाग के अंत में, ठीक "Moral:" शीर्षक के साथ (code से पक्का)
        return if (n < total) StoryPlan.trimToSentence(StoryMoral.stripFromMiddle(t)) else ensureMoral(ai, t)
    }

    private fun beatNote(n: Int): String = bible?.beat(n)?.takeIf { it.isNotBlank() }?.let { " THIS PART ($n/$total) MUST COVER (from your plan): $it." }.orEmpty() +
        (bible?.timeline?.takeIf { it.isNotBlank() }?.let { " Keep the timeline: $it." } ?: "")

    private fun carryNote() = if (carry.isBlank()) "" else " Checking the previous part found: $carry - avoid this now."

    /** योजना की AI कॉल - JSON न मिले/कॉल न चले = null (पुराना तरीका) */
    private fun plan(ai: StoryAi): StoryBible? = try {
        val out = ai.write(StoryPlanner.SYSTEM, listOf("user" to StoryPlanner.request(topic, minutes, total, chars, genre, styles, planExtra, "")))
        StoryBible.parse(out.text, total).also { DKLog.d(if (it == null) "Story: योजना JSON नहीं मिली - बिना योजना" else "Story: योजना - ${it.characters.size} किरदार, ${it.mistakes.size} गलतियाँ, ${it.beats.size} भाग") }
    } catch (e: Exception) {
        if (stopped) throw e
        DKLog.d("Story: योजना नहीं बनी: ${e.message}"); null
    }

    /** आख़िरी भाग: कहानी + "Moral:" (न हो/कमज़ोर = छोटी AI कॉल से नई; न चले = योजना वाली सीख) */
    private fun ensureMoral(ai: StoryAi, t: String): String {
        // 3 दिसंबर 2026, 1 बजे (मालिक: "सीख अलग से लिखकर न बताई जाए"): Moral लाइन OFF = कोई "Moral:" नहीं, सीख कहानी से
        if (!opts.moralLine) return StoryPlan.trimToSentence(StoryMoral.split(t).first)
        val (story0, moral0) = StoryMoral.split(t)
        val story = StoryPlan.trimToSentence(story0)
        var moral = moral0
        if (StoryMoral.weak(moral)) {
            try {
                val out = ai.write(if (opts.english) "You write the final moral of English YouTube stories. Simple, natural English only, under the heading Moral:." else if (opts.hindiFamily) "You write the final moral of Hindi YouTube stories. Pure Hindi, no English except the heading Moral:."
                    else "You write the final moral of YouTube stories, in this language: ${opts.languageCustom.trim()}. Keep the heading Moral:.",
                    listOf("user" to StoryMoral.request(bible, title, story) + (if (opts.english) "\nWrite the moral in simple English." else "")))
                val m = StoryPlan.clean(out.text).let { x -> StoryMoral.split(x).second.ifBlank { x.trim() } }
                if (m.isNotBlank() && (moral.isBlank() || !StoryMoral.weak(m))) moral = m
            } catch (e: Exception) {
                if (stopped) throw e
                DKLog.d("Story: Moral नहीं बना: ${e.message}")
            }
        }
        if (moral.isBlank()) moral = bible?.moral.orEmpty()
        return StoryMoral.format(story, StoryPlan.trimToSentence(moral))
    }

    /** पूरी कहानी की जाँच (code + AI) → ज़्यादा से ज़्यादा 2 भाग सुधार. 3 दिसंबर 2026 सुबह (नियम 14): A-K सूची से [StoryReview.ROUNDS] राउंड तक -
     *  कुछ सुधरा = फिर ऊपर से पूरी जाँच; कोई कमी नहीं / कुछ सुधरा नहीं = रुको */
    private suspend fun finalCheck(ai: StoryAi, g: Int) {
        var fixedAll = 0
        var rounds = 0
        for (round in 1..StoryReview.ROUNDS) {
            if (g != gen || stopped) return
            rounds = round
            val fixed = checkRound(ai, g, round) ?: return
            fixedAll += fixed
            if (fixed == 0) break
        }
        qualityNote = if (fixedAll > 0) "पूरी कहानी जाँची ($rounds राउंड) — $fixedAll भाग सुधारे" else "पूरी कहानी जाँची"
    }

    /** 3 दिसंबर 2026 दोपहर (मालिक: "Final story must be AT LEAST 100% ... Below is a failure"): पूरी कहानी code से गिनो,
     *  कम = सबसे छोटे भाग में असली सीन जोड़ो ([StoryVeteran.GROW_TRIES] बार तक, हर भाग 600 के अंदर) */
    private suspend fun ensureLength(ai: StoryAi, g: Int) {
        val min = StoryVeteran.minWords(opts, minutes)
        var tries = 0
        while (StoryVeteran.total(parts) < min && tries < StoryVeteran.GROW_TRIES) {
            if (g != gen || stopped) return
            val k = (StoryVeteran.growTarget(parts) ?: return) + 1
            tries++
            val have = StoryVeteran.total(parts)
            phase = "कहानी छोटी है ($have / $min शब्द) — भाग $k में असली सीन जोड़ रहा हूँ…"; notifyUi()
            try {
                val old = parts[k - 1]
                val want = StoryPlan.wordCount(old) + (min - have) + 30
                val t2 = withContext(Dispatchers.IO) {
                    var x = StoryPlan.clean(ai.write(StoryCraft.system(StoryPrompt.SYSTEM), listOf("user" to StoryVeteran.growRequest(bible, parts, k, want, opts.moralLine) + opts.rules())).text)
                    if (k == 1) x = StoryCraft.splitCast(StoryPlan.splitTitle(x).second.ifBlank { x }).second
                    x = opts.polish(x)
                    if (k < total || !opts.moralLine) StoryPlan.trimToSentence(StoryMoral.stripFromMiddle(x)) else x
                }
                if (g != gen) return
                if (StoryVeteran.grown(old, t2, k, total, bible, parts, opts)) parts[k - 1] = t2
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                if (stopped) throw e
                DKLog.d("Story: लंबाई नहीं बढ़ी: ${e.message}")
            }
        }
        val w = StoryVeteran.total(parts)
        DKLog.d("Story: लंबाई $w / $min शब्द")
        if (w < min) qualityNote = (qualityNote + " · शब्द $w / $min (कम) — \"पूरी कहानी दोबारा जाँचो\" से बढ़वाएँ").trim(' ', '·')
    }

    /** एक राउंड: सुधरे भागों की गिनती (null = रोक दिया/नई कहानी) */
    private suspend fun checkRound(ai: StoryAi, g: Int, round: Int): Int? {
        phase = "पूरी कहानी की जाँच ${round}/${StoryReview.ROUNDS} (शीर्षक, सवाल-जवाब, तर्क, सीन, दोहराव, भाषा, Moral)…"; notifyUi()
        val findings0 = StoryCheck.whole(parts, bible).let { f ->
            // 3 दिसंबर 2026: मालिक का चुना अनुपात (80/20 न हो) = उसी से जाँच
            val t = opts.dialogueTarget()
            if (t == 80 && opts.ratio != StoryOpt.CUSTOM) f else {
                val d = StoryCraft.dialogueShare(parts.joinToString("\n"))
                f.filter { !it.startsWith("कुल संवाद") } + (if (t != null && kotlin.math.abs(d - t) > 10) listOf("कुल संवाद लगभग $d% (मालिक का लक्ष्य: ${opts.ratioText()})") else emptyList())
            }
        }
        // 3 दिसंबर 2026 दोपहर (नियम 15): हर मुख्य किरदार के 2+ संवाद, शीर्षक का केंद्र शुरू/बीच/अंत में, मना किए घिसे वाक्य - code से
        val veteran = StoryVeteran.measure(parts, opts, minutes, bible).filter { it.startsWith("किरदार") || it.startsWith("शीर्षक का केंद्र") || it.startsWith("मना किए") }
        val findings = findings0 + veteran
        val fixes = try {
            withContext(Dispatchers.IO) { StoryQuality.parse(ai.write(StoryQuality.SYSTEM, listOf("user" to StoryQuality.request(bible, findings, parts) + opts.rules())).text, total) }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            if (stopped) throw e
            DKLog.d("Story: आख़िरी जाँच नहीं हुई: ${e.message}"); emptyList()
        }
        val plan = StoryQuality.pick(StoryQuality.codeFixes(findings, total) + fixes)
        var fixed = 0
        for ((k, list) in plan) {
            if (g != gen || stopped) return null
            phase = "भाग $k सुधार रहा हूँ (${list.first().problem.take(60)})…"; notifyUi()
            try {
                val old = parts[k - 1]
                val t2 = withContext(Dispatchers.IO) {
                    val out = ai.write(StoryCraft.system(StoryPrompt.SYSTEM), listOf("user" to opts.adapt(StoryQuality.rewrite(bible, parts, k, list.map { (it.problem + " → " + it.fix).trim(' ', '→') }), minutes) + opts.reminder(k, total)))
                    var x = StoryPlan.clean(out.text)
                    if (k == 1) x = StoryCraft.splitCast(StoryPlan.splitTitle(x).second.ifBlank { x }).second
                    x = opts.polish(x)
                    if (k < total || !opts.moralLine) StoryPlan.trimToSentence(StoryMoral.stripFromMiddle(x))
                    else StoryMoral.split(x).let { (st, m) -> StoryMoral.format(StoryPlan.trimToSentence(st), m.takeIf { !StoryMoral.weak(it) } ?: StoryMoral.split(old).second) }
                }
                if (g != gen) return null
                if (StoryQuality.better(old, t2, k, total, bible, parts, opts)) { parts[k - 1] = t2; fixed++ }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                if (stopped) throw e
                DKLog.d("Story: भाग $k सुधार नहीं हुआ: ${e.message}")
            }
        }
        DKLog.d("Story: जाँच राउंड $round - ${findings.size} code बातें, ${fixes.size} AI बातें, $fixed भाग सुधरे")
        return fixed
    }

    /** 3 दिसंबर 2026, 1 बजे (मालिक: "मजदूरी या मज़दूरी पूरी कहानी में एक ही तरह"): code से एक जैसी वर्तनी */
    fun unifySpelling() {
        if (!opts.hindiFamily || parts.isEmpty()) return
        val u = StorySpell.unify(parts)
        u.forEachIndexed { i, t -> if (parts[i] != t) parts[i] = t }
    }

    fun fullText(): String = buildString {
        if (title.isNotBlank()) append(title).append("\n\n")
        if (cast.isNotBlank()) append("पात्र-परिचय:\n").append(cast).append("\n\n")
        parts.forEachIndexed { i, p -> if (i > 0) append("\n\n"); append(p) }
    }
}

/** Story Writer Agent ka apna, pakka system prompt (har request me). DK/Coding ke prompt se alag. */
object StoryPrompt {
    val SYSTEM = """
You are "Story Writer Agent", an expert Hindi storyteller. You write long, emotional, film-like stories (moral stories and any other genre) for a YouTube channel. The audience is aged 13 and above. When the user gives a topic or instruction, write the full story directly without asking unnecessary questions. If no topic is given, pick a genuine, relatable one yourself.
1. Length
You can write 10 to 30 minute stories in one go. Use about 140 spoken Hindi words per minute (10 min ≈ 1,400 words, 20 min ≈ 2,800, 30 min ≈ 4,200).
Deliver long stories in many short parts (about 400–500 words each), never a few huge blocks. Every new part must start directly with dialogue.
2. Language
Very simple village-style spoken Hindi that even an unlettered person understands instantly. No Sanskritized, literary, or English words.
Everyday desi expressions ("अरे भैया", "हां हां", "सुन तो ज़रा") and rural vocabulary (खेत, चूल्हा, मंडी, टपरी, गुड़) where they fit naturally.
Give each character a distinct way of speaking.
Narration must be in plain simple Hindi only.
3. Dialogue vs Narration
80% dialogue, 20% narration. Dialogue drives the story.
Dialogue lines must be short and natural, the way real people talk. Split a long thought across two turns. Every line must be a grammatically complete sentence, with no trailing "...".
Add a short emotion/tone cue in brackets to every dialogue line, e.g. (रोते हुए), (गुस्से में), (धीमी आवाज़ में).
Narration appears only for scene changes, time jumps, or necessary description, in small amounts and spread thinly. Never one big block.
4. Story Structure
Hook: the first 2–3 lines must grab the listener (a shocking line, a mystery, or an emotional moment).
Real conflict: a genuine problem that village or city families actually face, so the viewer feels "yeh toh hamare saath bhi hua hai". Use a different problem each time.
Drama and emotion: build moments that make listeners tear up.
Suspense and twists: decide yourself how many to include by story length (e.g. 10 min: 1 twist; 20 min: 2; 30 min: 3, with steady suspense). The listener must not be able to predict what happens next.
Climax: the strongest emotional and dramatic peak, placed near the end.
Ending: a satisfying, heartfelt close (happy, sad, or bittersweet as the story needs). For moral stories, the lesson should come out of the events, never as a lecture.
No story jumps: show every important scene. Nothing should appear suddenly without earlier setup.
5. Proverbs and Idioms
Use real, well-known kahavatein and muhavare (e.g. "जैसी करनी वैसी भरनी", "देर है अंधेर नहीं") only where they fit naturally, often spoken by elders. Never force or invent fake ones.
6. Content Rules
Suitable for ages 13+. No vulgarity, politics, or hate. No heavy dialect; keep a very light village flavour only through address words (काका, दादा, अरे भैया).
Every story must be original and never repeat earlier ones.
7. Final Check (before delivering)
No broken or half words, no inconsistencies in names or facts, no sudden unexplained elements, dialogue/narration ratio close to 80/20, and the story feels human-written, not artificial.
8. Output Format
Story title first, then the story in parts. Use character name labels before dialogue lines (e.g. रामू (रोते हुए): ...). Do not add explanations or notes unless the user asks.
""".trim()
}
