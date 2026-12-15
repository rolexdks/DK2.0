package com.dk.assistant

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 12 दिसंबर 2026 (मालिक: "कस्टम प्रोवाइडर - बिल्कुल Kilo Code की स्क्रीन जैसी"): एक प्रोवाइडर = ID, नाम, API का प्रकार,
 * base URL, (वैकल्पिक) key, कई मॉडल (हर एक का रीज़निंग / इमेज निशान) और (वैकल्पिक) headers.
 *
 * - सेव सूची: [LIST_PREF] (JSON, key कभी नहीं). key: [keyPref] = "key_..." नाम = [SecretPrefs] का ताला (AES-GCM, AndroidKeyStore).
 * - ड्राफ़्ट (अधूरी प्रति): हर बदलाव पर तुरंत फ़ोन की स्थायी मेमोरी में - [DRAFT_FILE] वाली अलग SharedPreferences (commit),
 *   उसकी key [draftKeyPref] ताले में. सिर्फ़ "सेव" सफल होने पर मिटता है ([clearDraft]) - पीछे जाने / बैकग्राउंड / ऐप बंद पर कभी नहीं.
 * - सेव के बाद हर मॉडल [CustomApi.setups] में आता है = चैट, कोडिंग एजेंट, DK Computer, लाइव - सब जगह के मॉडल-चयन में.
 * Android वाले हिस्से ([load], [save], [fetch], ड्राफ़्ट) छोड़कर सब pure (JVM test).
 */
object CustomProvider {
    const val LIST_PREF = "custom_provider_list_v1"
    const val DRAFT_FILE = "dk_custom_provider_draft"
    const val NEW = "new"
    const val MAX_MODELS = 300
    fun keyPref(pid: String) = "key_cprov_$pid"
    /** ड्राफ़्ट की key - "key_" से शुरू = ताले में */
    fun draftKeyPref(target: String) = "key_cprov_draft_$target"
    private fun draftPref(target: String) = "draft_$target"

    enum class ApiType(val id: String, val title: String, val example: String) {
        OPENAI("openai_compatible", "OpenAI Compatible (ओपनएआई जैसा)", "https://api.myprovider.com/v1"),
        OPENROUTER("openrouter", "OpenRouter", "https://openrouter.ai/api/v1"),
        ANTHROPIC("anthropic", "Anthropic (Claude)", "https://api.anthropic.com/v1"),
        GEMINI("gemini", "Google Gemini (OpenAI वाला रास्ता)", "https://generativelanguage.googleapis.com/v1beta/openai"),
        LOCAL("local", "Ollama / LM Studio (लोकल)", "http://192.168.1.5:11434/v1");

        companion object {
            fun of(id: String?): ApiType = values().firstOrNull { it.id == id } ?: OPENAI
        }
    }

    /**
     * 15 दिसंबर 2026 (मालिक): [price] = [FREE] / [PAID] / "" (कीमत पता नहीं = "Unknown"), [gen] = यह मॉडल तस्वीर **बनाता** है
     * (image generation; [image] = तस्वीर समझता है). दोनों API के /models जवाब से ([parseModels]).
     */
    data class ModelRow(val id: String, val name: String = "", val reasoning: Boolean = false, val image: Boolean = false,
                        val price: String = "", val gen: Boolean = false)
    data class Header(val name: String, val value: String)

    /** स्क्रीन की पूरी हालत (key अलग - ताले में) */
    data class Draft(
        val pid: String = "",
        val name: String = "",
        val api: String = ApiType.OPENAI.id,
        val base: String = "",
        val models: List<ModelRow> = emptyList(),
        val headers: List<Header> = emptyList(),
        /** 15 दिसंबर 2026 (मालिक): Test सफल = key पर ताला (🔒, ••••) - फ़िंगरप्रिंट / फ़ोन-लॉक से ही खुले */
        val locked: Boolean = false,
    ) {
        fun isEmpty(): Boolean = pid.isBlank() && name.isBlank() && base.isBlank() && models.isEmpty() && headers.isEmpty()
    }

    // ------------------------------------------------------------------ pure (JUnit)

    private val ID_OK = Regex("^[a-z0-9_-]+$")
    /** "सिर्फ़ छोटे अक्षर, अंक, हाइफ़न (-) या अंडरस्कोर (_)" */
    fun validId(pid: String): Boolean = ID_OK.matches(pid)

    const val ID_HINT = "सिर्फ़ छोटे अक्षर, अंक, हाइफ़न (-) या अंडरस्कोर (_)"

    fun encode(d: Draft): String = JSONObject().put("pid", d.pid).put("name", d.name).put("api", d.api).put("base", d.base)
        .put("models", JSONArray().also { a -> d.models.forEach { m -> a.put(JSONObject().put("id", m.id).put("name", m.name).put("r", m.reasoning).put("i", m.image).put("p", m.price).put("g", m.gen)) } })
        .put("headers", JSONArray().also { a -> d.headers.forEach { h -> a.put(JSONObject().put("n", h.name).put("v", h.value)) } })
        .put("lk", d.locked)
        .toString()

    fun decode(s: String?): Draft? = try {
        if (s.isNullOrBlank()) null else JSONObject(s).let { o ->
            val ms = o.optJSONArray("models") ?: JSONArray()
            val hs = o.optJSONArray("headers") ?: JSONArray()
            Draft(o.optString("pid"), o.optString("name"), ApiType.of(o.optString("api")).id, o.optString("base"),
                (0 until ms.length()).mapNotNull { i -> ms.optJSONObject(i)?.let { ModelRow(it.optString("id"), it.optString("name"), it.optBoolean("r"), it.optBoolean("i"),
                    priceId(it.optString("p")), it.optBoolean("g")) } },
                (0 until hs.length()).mapNotNull { i -> hs.optJSONObject(i)?.let { Header(it.optString("n"), it.optString("v")) } },
                o.optBoolean("lk"))
        }
    } catch (_: Exception) { null }

    fun encodeList(list: List<Draft>): String = JSONArray().also { a -> list.forEach { a.put(JSONObject(encode(it))) } }.toString()

    fun decodeList(s: String?): List<Draft> = try {
        val a = JSONArray(s.orEmpty().ifBlank { "[]" })
        (0 until a.length()).mapNotNull { i -> decode(a.optJSONObject(i)?.toString()) }.filter { validId(it.pid) }.distinctBy { it.pid }
    } catch (_: Exception) { emptyList() }

    /** सेव से पहले की जाँच: "" = ठीक, नहीं तो छोटा कारण. [taken] = दूसरे सेव प्रोवाइडर की ID */
    fun problem(d: Draft, taken: Set<String>): String {
        val models = cleanModels(d.models)
        return when {
            d.pid.isBlank() -> "प्रोवाइडर ID भरें"
            !validId(d.pid) -> "प्रोवाइडर ID: $ID_HINT"
            d.pid in taken -> "यह प्रोवाइडर ID पहले से है — दूसरी लिखें"
            d.name.isBlank() -> "डिस्प्ले नेम भरें"
            CustomApi.normBase(d.base).isEmpty() -> "बेस URL भरें, जैसे ${ApiType.of(d.api).example}"
            models.isEmpty() -> "कम से कम एक मॉडल जोड़ें (मॉडल लाओ / मॉडल जोड़ें)"
            d.headers.any { it.name.isNotBlank() && !HEADER_OK.matches(it.name.trim()) } -> "हेडर का नाम गलत है (सिर्फ़ अक्षर, अंक, -)"
            else -> ""
        }
    }
    private val HEADER_OK = Regex("^[A-Za-z0-9-]+$")

    /** खाली ID वाली पंक्ति हटाओ, एक ID एक बार */
    fun cleanModels(list: List<ModelRow>): List<ModelRow> =
        list.map { it.copy(id = it.id.trim(), name = it.name.trim()) }.filter { it.id.isNotEmpty() }.distinctBy { it.id }.take(MAX_MODELS)

    fun cleanHeaders(list: List<Header>): List<Header> =
        list.map { Header(it.name.trim(), it.value.trim()) }.filter { it.name.isNotEmpty() }.distinctBy { it.name.lowercase() }

    /** "सबके लिए रीज़निंग बदलो": कोई एक भी बंद = सब चालू; सब चालू = सब बंद */
    fun toggleAllReasoning(list: List<ModelRow>): List<ModelRow> { val on = list.any { !it.reasoning }; return list.map { it.copy(reasoning = on) } }
    fun toggleAllImage(list: List<ModelRow>): List<ModelRow> { val on = list.any { !it.image }; return list.map { it.copy(image = on) } }

    /** लाए गए मॉडल जोड़ो (पहले से जुड़े दोबारा नहीं, उनके निशान वैसे ही) */
    fun merge(have: List<ModelRow>, add: List<ModelRow>): List<ModelRow> = cleanModels(have + add.filter { a -> have.none { it.id == a.id } })

    /**
     * /models का जवाब → मॉडल. OpenAI जैसा {"data":[{id, name?}]}, Gemini जैसा {"models":[{name:"models/x", displayName}]},
     * या सीधी सूची. OpenRouter जैसी API बताए तो निशान भी: input_modalities में "image" = इमेज, supported_parameters में "reasoning" = रीज़निंग.
     */
    fun parseModels(body: String): List<ModelRow> {
        val root: Any = try { if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body) } catch (_: Exception) { return emptyList() }
        val arr = when (root) {
            is JSONArray -> root
            is JSONObject -> root.optJSONArray("data") ?: root.optJSONArray("models") ?: root.optJSONArray("result") ?: JSONArray()
            else -> JSONArray()
        }
        val out = ArrayList<ModelRow>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i)
            if (o == null) { arr.optString(i).takeIf { it.isNotBlank() }?.let { out.add(ModelRow(it)) }; continue }
            val id = o.optString("id").ifBlank { o.optString("name").removePrefix("models/") }.ifBlank { o.optString("model") }.trim()
            if (id.isEmpty()) continue
            val name = o.optString("display_name").ifBlank { o.optString("displayName") }.ifBlank { o.optString("name").takeIf { it != id && !it.startsWith("models/") }.orEmpty() }
            val mods = o.optJSONObject("architecture")?.optJSONArray("input_modalities")?.toString().orEmpty() +
                o.optJSONArray("input_modalities")?.toString().orEmpty() + o.optJSONArray("modalities")?.toString().orEmpty()
            val params = o.optJSONArray("supported_parameters")?.toString().orEmpty()
            val caps = o.optJSONObject("capabilities")
            val image = mods.contains("image") || caps?.optBoolean("vision") == true
            val reasoning = params.contains("reasoning") || caps?.optBoolean("reasoning") == true || o.optBoolean("thinking")
            out.add(ModelRow(id, name.trim(), reasoning, image, priceOf(o, id), makesImage(o, id)))
        }
        return cleanModels(out)
    }

    // ------------------------------------------------------------------ 15 दिसंबर 2026 (मालिक): Free / Paid, टिक, Test, इमेज

    const val FREE = "free"
    const val PAID = "paid"
    private fun priceId(s: String?): String = when (s) { FREE -> FREE; PAID -> PAID; else -> "" }

    private fun num(v: Any?): Double? = when (v) {
        null, JSONObject.NULL -> null
        is Number -> v.toDouble()
        else -> v.toString().trim().toDoubleOrNull()
    }

    /**
     * Free / Paid / "" (Unknown): मॉडल ID में ":free" = Free. API pricing दे और prompt व completion दोनों 0 = Free,
     * कोई एक भी 0 से ज़्यादा = Paid. pricing नहीं / अधूरी / -1 (OpenRouter का "auto") = Unknown.
     */
    fun priceOf(o: JSONObject, id: String): String {
        if (id.lowercase().contains(":free")) return FREE
        val p = o.optJSONObject("pricing") ?: return ""
        val a = num(p.opt("prompt") ?: p.opt("input"))
        val b = num(p.opt("completion") ?: p.opt("output"))
        return when {
            (a != null && a > 0) || (b != null && b > 0) -> PAID
            a == 0.0 && b == 0.0 -> FREE
            else -> ""
        }
    }

    /** बैज का नाम: "Free" (हरा) / "Paid" (नारंगी) / "Unknown" (धूसर) */
    fun badge(m: ModelRow): String = when (m.price) { FREE -> "Free"; PAID -> "Paid"; else -> "Unknown" }
    fun badgeColor(m: ModelRow): Int = when (m.price) { FREE -> 0xFF16A34A.toInt(); PAID -> 0xFFEA580C.toInt(); else -> 0xFF6B7280.toInt() }

    private val GEN_ID = Regex("(dall-?e|gpt-image|imagen|flux|stable-diffusion|sdxl|\\bsd3|seedream|ideogram|recraft|hidream|kolors|cogview|" +
        "playground-v|image-gen|-image$|-image-preview|-image-generation|text-to-image|t2i)")

    /** यह मॉडल तस्वीर बनाता है? API बताए (output_modalities / modality "->...image") या जाने-माने नाम (dall-e, imagen, flux ...) */
    fun makesImage(o: JSONObject, id: String): Boolean {
        val arch = o.optJSONObject("architecture")
        val out = arch?.optJSONArray("output_modalities")?.toString().orEmpty() + o.optJSONArray("output_modalities")?.toString().orEmpty()
        if (out.contains("image")) return true
        if (arch?.optString("modality").orEmpty().substringAfter("->", "").contains("image")) return true
        val l = id.lowercase()
        return !l.contains("embed") && GEN_ID.containsMatchIn(l)
    }

    enum class Filter(val title: String) { ALL("All"), FREE("Free"), PAID("Paid") }

    /** ऊपर का फ़िल्टर: All = सब (Unknown भी), Free = सिर्फ़ Free, Paid = सिर्फ़ Paid */
    fun filtered(list: List<ModelRow>, f: Filter): List<ModelRow> = when (f) {
        Filter.ALL -> list
        Filter.FREE -> list.filter { it.price == FREE }
        Filter.PAID -> list.filter { it.price == PAID }
    }

    /** टिक: चालू = चुने मॉडल में जुड़े, बंद = हटे (सिर्फ़ टिक वाले ही सेव) */
    fun tick(selected: List<ModelRow>, row: ModelRow, on: Boolean): List<ModelRow> =
        if (on) merge(selected, listOf(row)) else selected.filter { it.id != row.id }

    /** "Select All": दिख रहे (फ़िल्टर वाले) सब टिक */
    fun selectAll(selected: List<ModelRow>, visible: List<ModelRow>): List<ModelRow> = merge(selected, visible)

    /** "Clear": दिख रहे लाए गए मॉडल के टिक हटें; खुद जोड़े (मैनुअल) वैसे ही */
    fun clear(selected: List<ModelRow>, visible: List<ModelRow>): List<ModelRow> = selected.filter { s -> visible.none { it.id == s.id } }

    /** लाए गए मॉडल की ताज़ा जानकारी (Free/Paid, इमेज बनाना) पहले से चुने पर भी - मालिक के निशान (रीज़निंग / इमेज) वैसे ही */
    fun withInfo(selected: List<ModelRow>, fetched: List<ModelRow>): List<ModelRow> = selected.map { s ->
        fetched.firstOrNull { it.id == s.id }?.let { f -> s.copy(price = f.price, gen = s.gen || f.gen) } ?: s
    }

    /** Base URL + key भरते ही अपने-आप मॉडल लाओ? (लोकल में key नहीं चाहिए) */
    fun autoFetchReady(base: String, key: String, api: ApiType): Boolean =
        CustomApi.normBase(base).isNotEmpty() && (key.isNotBlank() || api == ApiType.LOCAL) && CustomApi.keyProblem(key).isEmpty()

    /** एक ही पता/key के लिए बार-बार न लाएँ (key का असली रूप नहीं - सिर्फ़ hash) */
    fun fetchSig(base: String, api: ApiType, key: String): String = CustomApi.normBase(base) + "|" + api.id + "|" + key.trim().hashCode()

    /** /models वाली जाँच का HTTP कोड → साफ़ कारण */
    fun testError(code: Int): String = when (code) {
        401, 403 -> "गलत API key ($code) — key दोबारा जाँचें"
        404 -> "गलत URL (404) — बेस URL जाँचें, जैसे https://api.example.com/v1"
        0 -> "नेटवर्क एरर — इंटरनेट या बेस URL जाँचें"
        else -> CustomApi.testError(code)
    }

    /** Test का नतीजा: ✅ / ❌ वजह */
    fun testText(f: Fetched): String = if (f.ok) "✅ API चल रहा है" + if (f.models.isNotEmpty()) " — ${f.models.size} मॉडल मिले" else ""
        else "❌ " + f.error

    const val MASK = "••••••••"

    // ---- इमेज बनाना (DK Computer / चैट / लाइव): कस्टम प्रोवाइडर का इमेज वाला मॉडल पहले, न हो / न चले = पुराना DK सर्वर

    data class ImageSetup(val setup: CustomApi.Setup, val api: ApiType, val price: String, val headers: List<Header>)

    /** टिक किए इमेज बनाने वाले मॉडल: Free पहले, फिर Unknown, फिर Paid */
    fun imageSetups(list: List<Draft>, key: (String) -> String): List<ImageSetup> = list.flatMap { p ->
        val base = CustomApi.normBase(p.base)
        cleanModels(p.models).filter { it.gen }.map { m ->
            ImageSetup(CustomApi.Setup("p_${p.pid}__${m.id}", p.name.ifBlank { p.pid }, base, key(p.pid).trim(), m.id), ApiType.of(p.api), m.price, p.headers)
        }
    }.sortedBy { when (it.price) { FREE -> 0; PAID -> 2; else -> 1 } }

    /** OpenRouter / Gemini जैसे chat वाले इमेज मॉडल पहले chat/completions; dall-e / gpt-image / imagen / flux = /images/generations */
    fun chatFirst(s: ImageSetup): Boolean {
        val l = s.setup.model.lowercase()
        if (Regex("(dall-?e|gpt-image|imagen|flux|stable-diffusion|sdxl|sd3|seedream|ideogram|recraft|hidream|kolors|cogview|playground)").containsMatchIn(l)) return false
        return s.api == ApiType.OPENROUTER || l.contains("gemini") || l.contains("-image")
    }

    fun imagesBody(model: String, prompt: String): String = JSONObject().put("model", model).put("prompt", prompt).put("n", 1).put("size", "1024x1024")
        .apply { if (!model.lowercase().contains("gpt-image")) put("response_format", "b64_json") }.toString()

    fun chatImageBody(model: String, prompt: String): String = JSONObject().put("model", model)
        .put("modalities", JSONArray().put("image").put("text"))
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Generate an image: $prompt"))).toString()

    /** जवाब में तस्वीर: (base64, url) - दोनों में से जो मिले. कुछ नहीं = null */
    fun parseImage(body: String): Pair<String?, String?>? {
        val o = try { JSONObject(body) } catch (_: Exception) { return null }
        o.optJSONArray("data")?.optJSONObject(0)?.let { d ->
            d.optString("b64_json").takeIf { it.isNotBlank() }?.let { return it to null }
            d.optString("url").takeIf { it.isNotBlank() }?.let { return fromUrl(it) }
        }
        val msg = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message") ?: return null
        msg.optJSONArray("images")?.optJSONObject(0)?.let { im ->
            (im.optJSONObject("image_url")?.optString("url") ?: im.optString("url")).takeIf { !it.isNullOrBlank() }?.let { return fromUrl(it) }
        }
        msg.optJSONArray("content")?.let { a ->
            for (i in 0 until a.length()) {
                val part = a.optJSONObject(i) ?: continue
                part.optJSONObject("image_url")?.optString("url")?.takeIf { it.isNotBlank() }?.let { return fromUrl(it) }
                (part.optJSONObject("inline_data") ?: part.optJSONObject("inlineData"))?.optString("data")?.takeIf { it.isNotBlank() }?.let { return it to null }
            }
        }
        return null
    }

    private fun fromUrl(u: String): Pair<String?, String?> =
        if (u.startsWith("data:")) u.substringAfter("base64,", "").takeIf { it.isNotBlank() } to null else null to u

    // ---- 15 दिसंबर 2026 (मालिक): पुरानी "कस्टम API" (एक-मॉडल वाली) → कस्टम प्रोवाइडर (एक ही जगह)

    /** पुराने पते से API का प्रकार */
    fun typeFor(base: String): ApiType {
        val h = CustomApi.host(base).lowercase()
        return when {
            h.contains("openrouter.ai") -> ApiType.OPENROUTER
            h.contains("generativelanguage.googleapis.com") -> ApiType.GEMINI
            h.contains("anthropic.com") -> ApiType.ANTHROPIC
            else -> ApiType.OPENAI
        }
    }

    /** नाम → साफ़ प्रोवाइडर ID (छोटे अक्षर, अंक, -, _), पहले से ली हुई न हो */
    fun slug(name: String, taken: Set<String>): String {
        val b = name.lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-', '_').take(30).ifBlank { "custom-api" }
        var id = b; var n = 2
        while (id in taken) { id = "$b-$n"; n++ }
        return id
    }

    /** एक पता + एक key = एक प्रोवाइडर (उसके सारे मॉडल). लौटाता है (प्रोवाइडर, उसकी key) */
    fun fromOldApis(old: List<CustomApi.Meta>, keyOf: (String) -> String, taken: Set<String>): List<Pair<Draft, String>> {
        val used = taken.toMutableSet()
        return old.groupBy { CustomApi.normBase(it.base) to keyOf(it.id).trim() }.mapNotNull { (bk, metas) ->
            val (base, key) = bk
            if (base.isEmpty()) return@mapNotNull null
            val name = metas.first().name.ifBlank { CustomApi.host(base) }
            val pid = slug(name.ifBlank { CustomApi.host(base) }, used).also { used.add(it) }
            Draft(pid, name, typeFor(base).id, base, cleanModels(metas.map { ModelRow(it.model) })) to key
        }
    }

    /** "मॉडल लाओ" का पता */
    fun modelsUrl(base: String): String = CustomApi.normBase(base) + "/models"

    /** API के प्रकार के हिसाब से auth headers + अपने headers */
    fun authHeaders(api: ApiType, key: String, headers: List<Header>): Map<String, String> {
        val m = LinkedHashMap<String, String>()
        if (key.isNotBlank()) {
            m["Authorization"] = "Bearer ${key.trim()}"
            if (api == ApiType.ANTHROPIC) m["x-api-key"] = key.trim()
            if (api == ApiType.GEMINI) m["x-goog-api-key"] = key.trim()
        }
        if (api == ApiType.ANTHROPIC) m["anthropic-version"] = "2023-06-01"
        cleanHeaders(headers).forEach { m[it.name] = it.value }
        return m
    }

    /** सेव प्रोवाइडर → चलाने लायक (हर मॉडल अलग) - चैट / कोडिंग / DK Computer / लाइव की सूची में */
    fun setupsOf(list: List<Draft>, key: (String) -> String): List<CustomApi.Setup> = list.flatMap { p ->
        val base = CustomApi.normBase(p.base)
        cleanModels(p.models).map { m -> CustomApi.Setup("p_${p.pid}__${m.id}", p.name.ifBlank { p.pid }, base, key(p.pid).trim(), m.id) }
    }

    /** चुनने की सूची की छोटी लाइन: "सोचने वाला • तस्वीर" */
    fun caps(m: ModelRow): String = listOfNotNull("रीज़निंग".takeIf { m.reasoning }, "इमेज".takeIf { m.image }).joinToString(" • ")

    // ------------------------------------------------------------------ headers + निशान (बिना Context - request बनाते समय)

    private val headersByBase = ConcurrentHashMap<String, Map<String, String>>()
    private val rowByModel = ConcurrentHashMap<String, ModelRow>()

    /** सेव सूची पढ़ते ही ताज़ा - OpenAiCompatClient / CoderAi अपनी request में ये headers जोड़ते हैं */
    fun remember(list: List<Draft>) {
        headersByBase.clear(); rowByModel.clear()
        for (p in list) {
            val b = CustomApi.normBase(p.base)
            val h = authHeaders(ApiType.of(p.api), "", p.headers)
            if (b.isNotEmpty() && h.isNotEmpty()) headersByBase[b] = h
            cleanModels(p.models).forEach { rowByModel["$b|${it.id}"] = it }
        }
    }

    /** इस पते के अपने headers (Authorization नहीं - वह client खुद लगाता है) */
    fun headersFor(baseUrl: String): Map<String, String> = headersByBase[CustomApi.normBase(baseUrl)].orEmpty()

    /** यह मॉडल तस्वीर नहीं समझता (मालिक ने इमेज का निशान नहीं लगाया)? अनजाना = false (पहले जैसा) */
    fun noImage(baseUrl: String, model: String): Boolean = rowByModel["${CustomApi.normBase(baseUrl)}|$model"]?.image == false

    /** पिकर की छोटी लाइन के आख़िर में: " • रीज़निंग • इमेज" (अनजाना = "") */
    fun capsFor(baseUrl: String, model: String): String =
        rowByModel["${CustomApi.normBase(baseUrl)}|$model"]?.let { caps(it) }?.takeIf { it.isNotEmpty() }?.let { " • $it" }.orEmpty()

    fun applyHeaders(b: Request.Builder, baseUrl: String): Request.Builder {
        headersFor(baseUrl).forEach { (k, v) -> b.header(k, v) }
        return b
    }

    // ------------------------------------------------------------------ Android: सेव सूची

    fun load(c: Context): List<Draft> = decodeList(Prefs.str(c, LIST_PREF, "")).also { remember(it) }

    fun setups(c: Context): List<CustomApi.Setup> = try { setupsOf(load(c)) { Prefs.raw(c, keyPref(it)) } } catch (e: Exception) { Quiet.note(e); emptyList() }

    /** सेव: [editing] = पुराना pid (बदलना), null = नया. "" = सफल, नहीं तो कारण */
    fun save(c: Context, d: Draft, key: String, editing: String?): String {
        val list = load(c)
        val taken = list.map { it.pid }.filter { it != editing }.toSet()
        problem(d, taken).takeIf { it.isNotEmpty() }?.let { return it }
        val clean = d.copy(pid = d.pid.trim(), name = d.name.trim(), base = CustomApi.normBase(d.base), models = cleanModels(d.models), headers = cleanHeaders(d.headers))
        val next = list.filter { it.pid != editing && it.pid != clean.pid } + clean
        Prefs.edit(c) {
            putString(LIST_PREF, encodeList(next))
            putString(keyPref(clean.pid), key.trim())
            if (editing != null && editing != clean.pid) remove(keyPref(editing))
        }
        remember(next)
        return ""
    }

    fun delete(c: Context, pid: String) {
        val next = load(c).filter { it.pid != pid }
        Prefs.edit(c) { putString(LIST_PREF, encodeList(next)); remove(keyPref(pid)) }
        remember(next)
    }

    // ------------------------------------------------------------------ Android: ड्राफ़्ट (हर बदलाव पर, स्थायी)

    private fun dsp(c: Context) = c.applicationContext.getSharedPreferences(DRAFT_FILE, Context.MODE_PRIVATE)

    fun saveDraft(c: Context, target: String, d: Draft) { dsp(c).edit().putString(draftPref(target), encode(d)).commit() }

    fun saveDraftKey(c: Context, target: String, key: String) { Prefs.edit(c) { putString(draftKeyPref(target), key) } }

    fun loadDraft(c: Context, target: String): Draft? = decode(dsp(c).getString(draftPref(target), null))

    fun loadDraftKey(c: Context, target: String): String? =
        if (Prefs.raw(c, draftKeyPref(target)).isEmpty() && loadDraft(c, target) == null) null else Prefs.raw(c, draftKeyPref(target))

    fun hasDraft(c: Context, target: String): Boolean = loadDraft(c, target)?.isEmpty() == false || Prefs.raw(c, draftKeyPref(target)).isNotEmpty()

    /** सिर्फ़ "सेव" सफल होने पर */
    fun clearDraft(c: Context, target: String) {
        dsp(c).edit().remove(draftPref(target)).commit()
        Prefs.edit(c) { remove(draftKeyPref(target)) }
    }

    // ------------------------------------------------------------------ Android: "मॉडल लाओ"

    private val http by lazy { NetFix.builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build() }

    /** [ok] = API ने 2xx दिया (key + URL चल रहे) - मॉडल न भी बताए तो */
    data class Fetched(val models: List<ModelRow>, val error: String, val ok: Boolean = error.isEmpty())

    /** IO thread पर. key सिर्फ़ header में - log / संदेश में कभी नहीं */
    fun fetch(base: String, api: ApiType, key: String, headers: List<Header>): Fetched {
        if (CustomApi.normBase(base).isEmpty()) return Fetched(emptyList(), "पहले बेस URL भरें, जैसे ${api.example}")
        CustomApi.keyProblem(key).takeIf { it.isNotEmpty() }?.let { return Fetched(emptyList(), it) }
        val rb = Request.Builder().url(modelsUrl(base)).get()
        authHeaders(api, key, headers).forEach { (k, v) -> rb.header(k, v) }
        return try {
            http.newCall(rb.build()).execute().use { r ->
                if (!r.isSuccessful) return Fetched(emptyList(), testError(r.code))
                val list = parseModels(r.body?.string().orEmpty())
                if (list.isEmpty()) Fetched(emptyList(), "इस API ने कोई मॉडल नहीं बताया — \"मॉडल जोड़ें\" से खुद लिखें", ok = true) else Fetched(list, "")
            }
        } catch (e: java.io.IOException) { Quiet.note(e); Fetched(emptyList(), testError(0))
        } catch (e: IllegalArgumentException) { Quiet.note(e); Fetched(emptyList(), "गलत URL — बेस URL जाँचें") }
    }

    // ------------------------------------------------------------------ Android: इमेज बनाना (IO thread)

    private val imgHttp by lazy { NetFix.builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).callTimeout(150, TimeUnit.SECONDS).build() }
    private val JSON_MT = "application/json".toMediaType()

    /** बनी तस्वीर + किस प्रोवाइडर / मॉडल से */
    class MadeImage(val bytes: ByteArray, val by: String, val model: String)

    fun imageReady(c: Context): Boolean = try { imageSetups(load(c)) { Prefs.raw(c, keyPref(it)) }.isNotEmpty() } catch (e: Exception) { Quiet.note(e); false }

    /**
     * टिक किए इमेज मॉडल क्रम से (Free पहले). कोई बना दे = तस्वीर; कोई मॉडल ही नहीं / सब फेल = null (तब पुराना DK सर्वर वाला रास्ता).
     * key सिर्फ़ header में - log में सिर्फ़ प्रोवाइडर का नाम और HTTP कोड.
     */
    fun makeImage(c: Context, prompt: String): MadeImage? {
        val list = try { imageSetups(load(c)) { Prefs.raw(c, keyPref(it)) } } catch (e: Exception) { Quiet.note(e); emptyList() }
        for (s in list) {
            val ways = if (chatFirst(s)) listOf(true, false) else listOf(false, true)
            for (chat in ways) {
                val bytes = try { oneImage(s, prompt, chat) } catch (e: Exception) { Quiet.note(e); DKLog.d("कस्टम इमेज ${s.setup.name}: ${e.javaClass.simpleName}"); null }
                if (bytes != null && bytes.size >= 200) return MadeImage(bytes, s.setup.name, s.setup.model)
            }
        }
        return null
    }

    private fun oneImage(s: ImageSetup, prompt: String, chat: Boolean): ByteArray? {
        val url = s.setup.base + if (chat) "/chat/completions" else "/images/generations"
        val body = if (chat) chatImageBody(s.setup.model, prompt) else imagesBody(s.setup.model, prompt)
        val rb = Request.Builder().url(url).post(body.toRequestBody(JSON_MT))
        authHeaders(s.api, s.setup.key, s.headers).forEach { (k, v) -> rb.header(k, v) }
        val (b64, link) = imgHttp.newCall(rb.build()).execute().use { r ->
            if (!r.isSuccessful) { DKLog.d("कस्टम इमेज ${s.setup.name}: HTTP ${r.code}"); return null }
            parseImage(r.body?.string().orEmpty()) ?: return null
        }
        if (!b64.isNullOrBlank()) return android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
        if (link.isNullOrBlank()) return null
        return imgHttp.newCall(Request.Builder().url(link).get().build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
    }
}
