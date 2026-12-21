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
 * 8 दिसंबर 2026 (मालिक): "Custom API" - अपनी मर्ज़ी की OpenAI-compatible API (कोई भी कंपनी, /chat/completions).
 *
 * - Settings → AI दिमाग में एक ही बॉक्स: नाम / कंपनी, base URL, मॉडल का नाम, API key. Test (असली छोटी request) सफल = तभी Save.
 * - जितनी चाहें सेव (21 दिसंबर 2026 से कोई सीमा नहीं; पहले 10). हर सेव API एक कार्ड (नाम, कंपनी, मॉडल) + एक Remove (पूछकर; key पूरी मिटती है).
 * - सूची का क्रम = fallback का क्रम (ऊपर-नीचे खिसकाकर बदलता है). एक API में 429 / 401 / 403 / 5xx / timeout / नेट की
 *   गड़बड़ी = अपने-आप अगली ([CustomChain]); कौन चली और क्यों बदली = छोटा संदेश. लगातार [FAIL_LIMIT] बार फेल = [COOL_MS] छोड़ो.
 * - सुरक्षा: key सिर्फ़ फ़ोन में, "key_" वाले नाम से = [SecretPrefs] का ताला (AES-GCM, AndroidKeyStore). सूची (नाम / पता / मॉडल)
 *   अलग setting [LIST_PREF] में - उसमें key कभी नहीं. key कभी log में नहीं, DK सर्वर को कभी नहीं जाती.
 *
 * 7 दिसंबर वाली "हर हिस्से की अपनी एक कस्टम API" (slot) पहली बार खुलते ही इसी सूची में आ जाती है ([migrate]) - key वहीं रहती है.
 * Android पर निर्भर हिस्से ([load], [save], [client], [test] ...) के अलावा सब pure - unit test.
 */
object CustomApi {
    const val ID = "custom_api"
    const val TITLE = "कस्टम API"
    /** 21 दिसंबर 2026 (मालिक: "10 की लिमिट हटाओ, जितनी चाहूँ जोड़ूँ"): अब कोई सीमा नहीं (पहले 10) */
    const val MAX = Int.MAX_VALUE
    /** सूची (बिना key): JSON [{id, name, base, model}] - क्रम = fallback का क्रम */
    const val LIST_PREF = "custom_api_list_v2"
    /** लगातार इतनी बार फेल = कुछ देर छोड़ो */
    const val FAIL_LIMIT = 2
    const val COOL_MS = 5 * 60_000L
    const val FULL_TEXT = "कस्टम API नहीं जुड़ी — फिर कोशिश करें"

    /** key का नाम "key_" से शुरू = [SecretPrefs] के ताले में */
    fun keyPref(id: String) = "key_${ID}_$id"

    // 7 दिसंबर वाले पुराने slot (सिर्फ़ [migrate] के लिए)
    private const val OLD_ALL = "one"
    private val OLD_SLOTS: List<String> = listOf(OLD_ALL) + ApiScopes.ALL
    private fun oldBase(slot: String) = "${ID}_${slot}_base"
    private fun oldModel(slot: String) = "${ID}_${slot}_model"
    private fun oldName(slot: String) = "${ID}_${slot}_name"

    /** सूची की एक API (key नहीं) */
    data class Meta(val id: String, val name: String, val base: String, val model: String)

    /** चलाने लायक API (key के साथ - सिर्फ़ फ़ोन के अंदर) */
    data class Setup(val id: String, val name: String, val base: String, val key: String, val model: String) {
        override fun toString(): String = "Setup($id, $name, $base, $model, key=${if (key.isBlank()) "-" else "••••"})"
    }

    // ------------------------------------------------------------------ pure (JUnit)
    /**
     * लिखा पता → साफ़ base URL. पूरा ".../chat/completions" भी चलेगा. http(s):// नहीं = खाली (गलत).
     * "api.x.com/v1" (बिना https) = https:// जोड़ो.
     */
    fun normBase(raw: String?): String {
        var s = raw.orEmpty().trim()
        if (s.isEmpty()) return ""
        if (!s.contains("://")) s = "https://$s"
        s = s.trimEnd('/')
        if (!(s.startsWith("https://", true) || s.startsWith("http://", true))) return ""
        s = s.removeSuffix("/chat/completions").removeSuffix("/completions").trimEnd('/')
        return if (s.substringAfter("://").isBlank()) "" else s
    }

    /** पते का छोटा रूप: "https://api.x.com/v1" → "api.x.com" */
    fun host(base: String): String = base.substringAfter("://").substringBefore('/')

    /** कार्ड / सूची में नाम */
    fun label(s: Setup): String = s.name.ifBlank { host(s.base).ifBlank { TITLE } }
    fun label(m: Meta): String = m.name.ifBlank { host(m.base).ifBlank { TITLE } }

    /** कार्ड की दूसरी लाइन: कंपनी (पते से) • मॉडल */
    fun cardSub(m: Meta): String = "कंपनी: ${host(m.base)} • मॉडल: ${m.model}"

    /** स्क्रीन पर key ढकी हुई - असली अक्षर कभी नहीं */
    fun masked(key: String): String = if (key.isBlank()) "(key नहीं)" else "••••••••"

    fun parse(json: String?): List<Meta> {
        val arr = try { JSONArray(json.orEmpty().ifBlank { "[]" }) } catch (_: Exception) { return emptyList() }
        val out = ArrayList<Meta>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            val base = normBase(o.optString("base"))
            val model = o.optString("model").trim()
            if (id.isEmpty() || base.isEmpty() || model.isEmpty() || out.any { it.id == id }) continue
            out.add(Meta(id, o.optString("name").trim(), base, model))
        }
        return out.take(MAX)
    }

    /** सूची → JSON (key कभी नहीं) */
    fun encode(list: List<Meta>): String = JSONArray().also { a ->
        list.take(MAX).forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("base", it.base).put("model", it.model)) }
    }.toString()

    /** सेव सूची + ताले वाली key = चलाने लायक (क्रम वही) */
    fun setups(get: (String) -> String): List<Setup> = parse(get(LIST_PREF)).map { Setup(it.id, it.name, it.base, get(keyPref(it.id)).trim(), it.model) }

    /** और जुड़ सकती है? 21 दिसंबर 2026: हमेशा हाँ (कोई सीमा नहीं) */
    @Suppress("UNUSED_PARAMETER")
    fun canAdd(list: List<Meta>): Boolean = true

    /** नई API सूची के आख़िर में (भरी = वही सूची) */
    fun add(list: List<Meta>, m: Meta): List<Meta> = if (!canAdd(list) || list.any { it.id == m.id }) list else list + m

    fun remove(list: List<Meta>, id: String): List<Meta> = list.filter { it.id != id }

    /** ऊपर (-1) / नीचे (+1) खिसकाओ - fallback का क्रम */
    fun move(list: List<Meta>, id: String, delta: Int): List<Meta> {
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return list
        return list.toMutableList().also { val t = it[i]; it[i] = it[j]; it[j] = t }
    }

    /** नई id (सूची में पहले से न हो) */
    fun newId(list: List<Meta>, now: Long): String {
        var n = now
        while (true) {
            val id = "c" + java.lang.Long.toString(n, 36)
            if (list.none { it.id == id }) return id
            n++
        }
    }

    /** 7 दिसंबर वाले slot → नई सूची (पता + मॉडल भरे हों तभी; एक जैसे दोबारा नहीं). id = slot, ताकि key वहीं की वहीं */
    fun migrate(get: (String) -> String): List<Meta> {
        val out = ArrayList<Meta>()
        for (slot in OLD_SLOTS) {
            val base = normBase(get(oldBase(slot)))
            val model = get(oldModel(slot)).trim()
            if (base.isEmpty() || model.isEmpty()) continue
            if (out.any { it.base == base && it.model.equals(model, true) }) continue
            out.add(Meta(slot, get(oldName(slot)).trim(), base, model))
        }
        return out.take(MAX)
    }

    /** पुराने slot की settings के नाम (migrate के बाद मिटाने को). key_ वाले वही रहते हैं जो सूची में आए */
    fun oldPrefs(): List<String> = OLD_SLOTS.flatMap { listOf(oldBase(it), oldModel(it), oldName(it)) }
    fun oldKeys(): List<String> = OLD_SLOTS.map { keyPref(it) }

    /** बॉक्स के खानों की जाँच: "" = ठीक, नहीं तो छोटा कारण */
    fun problem(base: String, model: String): String = when {
        base.isBlank() -> "base URL भरें, जैसे https://api.example.com/v1"
        normBase(base).isEmpty() -> "base URL https:// से शुरू होना चाहिए, जैसे https://api.example.com/v1"
        model.isBlank() -> "मॉडल का नाम भरें"
        else -> ""
    }

    /** Test बटन: HTTP कोड → साफ़ कारण (0 = नेटवर्क की दिक्कत) */
    fun testError(code: Int): String = when (code) {
        401, 403 -> "गलत API key ($code) — key दोबारा जाँचें"
        404 -> "गलत base URL या मॉडल का नाम (404)"
        429 -> "सीमा पार (429) — इस key की limit अभी खत्म, थोड़ी देर बाद"
        0 -> "नेटवर्क की दिक्कत — इंटरनेट या base URL जाँचें"
        400, 422 -> "अनुरोध नहीं माना ($code) — मॉडल का नाम जाँचें"
        in 500..599 -> "उस कंपनी के सर्वर की गड़बड़ी ($code) — थोड़ी देर बाद"
        else -> "जवाब नहीं आया (कोड $code)"
    }

    /** इस गलती पर अगली API? (रुकावट / cancel = नहीं, बाकी सब = हाँ: 429, 401, 403, 404, 5xx, timeout, नेट, खाली जवाब) */
    fun next(e: Throwable): Boolean = e !is kotlinx.coroutines.CancellationException && e !is InterruptedException

    /** बदलने का छोटा कारण (user को) */
    fun why(e: Throwable): String {
        val code = (e as? AiException)?.code
        return when {
            code == 429 -> "सीमा पार (429)"
            code == 401 || code == 403 -> "key गलत ($code)"
            code == 404 -> "URL / मॉडल गलत (404)"
            code != null && code in 500..599 -> "सर्वर गड़बड़ ($code)"
            e is java.net.SocketTimeoutException || code == 504 -> "समय खत्म (timeout)"
            code == null && e is java.io.IOException -> "नेटवर्क की दिक्कत"
            else -> "नहीं चली" + if (code != null && code > 0) " ($code)" else ""
        }
    }

    /** छोटा संदेश: "कस्टम API: A नहीं चली (सीमा पार (429)) — B से जारी" */
    fun switchText(from: String, to: String?, why: String): String =
        "कस्टम API: $from नहीं चली ($why)" + if (to != null) " — $to से जारी" else " — DK सर्वर से जारी"

    /** काम → उसका हिस्सा */
    fun scopeOf(task: String): String = when (task) {
        AiRouter.Task.CODER, AiRouter.Task.HEAVY, ApiScopes.CODER -> ApiScopes.CODER
        AiRouter.Task.COMPUTER, ApiScopes.PC -> ApiScopes.PC
        AiRouter.Task.LIVE, AiRouter.Task.VOICE, ApiScopes.LIVE -> ApiScopes.LIVE
        else -> ApiScopes.CHAT
    }

    /** चलाने का क्रम: [first] (चुनी) सबसे पहले, फिर सूची का क्रम. कुछ देर छोड़ी हुई ([skip]) सबसे पीछे */
    fun runOrder(list: List<Setup>, first: String? = null, skip: (String) -> Boolean = { false }): List<Setup> {
        val head = list.filter { first != null && it.id == first }
        val all = head + list.filter { it !in head }
        val (fresh, cooled) = all.partition { !skip(it.id) }
        return fresh + cooled
    }

    /** [Providers.all] में नहीं - सिर्फ़ chain / health के लिए */
    fun provider(s: Setup) = Provider(ID, label(s), false, "अपनी API (कोई भी कंपनी)", s.base, s.model, false, "")

    /**
     * 21 दिसंबर 2026 (मालिक: "कोडिंग एजेंट में कस्टम पर क्लिक = नीचे मेरी जोड़ी सारी कंपनियाँ, कंपनी चुनो = सिर्फ़ उसी के मॉडल,
     * ताकि जाँच सकूँ कौन जवाब देता है"). कंपनी = एक नाम + पता (एक कस्टम प्रोवाइडर के सारे मॉडल एक कंपनी में).
     */
    data class Company(val key: String, val title: String, val host: String, val models: List<String>)

    fun companyKey(s: Setup): String = label(s).trim().lowercase() + "|" + host(s.base).lowercase()

    /** सेव क्रम में कंपनियाँ (हर एक के मॉडल, एक मॉडल एक बार) */
    fun companies(list: List<Setup>): List<Company> = list.groupBy { companyKey(it) }.map { (k, v) ->
        Company(k, label(v.first()), host(v.first().base), v.map { it.model }.distinctBy { it.lowercase() })
    }

    /** सिर्फ़ इस कंपनी की API ([key] खाली / अब नहीं = सारी, पहले जैसा) */
    fun ofCompany(list: List<Setup>, key: String): List<Setup> =
        list.filter { companyKey(it) == key }.ifEmpty { list }

    /** चुना मॉडल किस कस्टम API का (null = अब कहीं नहीं) */
    fun byModel(list: List<Setup>, model: String): Setup? = list.firstOrNull { it.model.equals(model.trim(), ignoreCase = true) }

    /** चैट की मॉडल सूची का हिस्सा (null = कोई कस्टम API नहीं) - एक मॉडल एक बार */
    fun group(list: List<Setup>): com.dk.assistant.dkai.ModelCatalog.Group? =
        if (list.isEmpty()) null else com.dk.assistant.dkai.ModelCatalog.Group(ID, "$TITLE (अपनी API)", list.distinctBy { it.model.lowercase() }.map { s ->
            com.dk.assistant.dkai.ModelCatalog.Entry(ID, s.model, s.model, label(s) + " • " + host(s.base) + CustomProvider.capsFor(s.base, s.model), false, false)
        })

    // ------------------------------------------------------------------ फ़ेल की गिनती (pure, याद में - कुछ देर छोड़ना)
    private val streak = ConcurrentHashMap<String, Int>()
    private val coolUntil = ConcurrentHashMap<String, Long>()
    fun cooling(id: String): Boolean = (coolUntil[id] ?: 0L) > System.currentTimeMillis()

    /** एक और फेल. true = अब [COOL_MS] छोड़ी गई */
    fun failed(id: String): Boolean {
        val n = (streak[id] ?: 0) + 1
        if (n < FAIL_LIMIT) { streak[id] = n; return false }
        streak.remove(id)
        coolUntil[id] = System.currentTimeMillis() + COOL_MS
        return true
    }

    fun worked(id: String) { streak.remove(id); coolUntil.remove(id) }

    internal fun resetForTest() { streak.clear(); coolUntil.clear() }

    // ------------------------------------------------------------------ Android
    /** सेव सूची (पहली बार = पुराने slot से [migrate]) */
    fun load(c: Context): List<Meta> {
        if (!Prefs.bool(c, MIGRATED_PREF, false)) migrateNow(c)
        if (!Prefs.bool(c, TO_PROVIDER_PREF, false)) toProvider(c)
        return parse(Prefs.raw(c, LIST_PREF))
    }

    private const val TO_PROVIDER_PREF = "custom_api_to_provider_dec15"

    /**
     * 15 दिसंबर 2026 (मालिक: "अलग कस्टम API हटाओ, एक ही कस्टम प्रोवाइडर"): पहले से सेव API (पता + key + मॉडल) एक बार
     * [CustomProvider] में - एक पता + एक key = एक प्रोवाइडर. key ताले से ताले में ([CustomProvider.keyPref]), पुरानी सूची और key मिटें.
     */
    private fun toProvider(c: Context) {
        try {
            val old = parse(Prefs.raw(c, LIST_PREF))
            val have = CustomProvider.decodeList(Prefs.str(c, CustomProvider.LIST_PREF, ""))
            val moved = CustomProvider.fromOldApis(old, { Prefs.raw(c, keyPref(it)) }, have.map { it.pid }.toSet())
            val next = have + moved.map { it.first }
            Prefs.edit(c) {
                if (moved.isNotEmpty()) putString(CustomProvider.LIST_PREF, CustomProvider.encodeList(next))
                moved.forEach { (d, k) -> if (k.isNotEmpty()) putString(CustomProvider.keyPref(d.pid), k) }
                old.forEach { remove(keyPref(it.id)) }
                putString(LIST_PREF, encode(emptyList()))
                putBoolean(TO_PROVIDER_PREF, true)
            }
            CustomProvider.remember(next)
            if (moved.isNotEmpty()) DKLog.d("पुरानी कस्टम API → कस्टम प्रोवाइडर: ${moved.size}")
        } catch (e: Exception) { Quiet.note(e) }
    }

    private const val MIGRATED_PREF = "custom_api_list_v2_done"

    private fun migrateNow(c: Context) {
        val get: (String) -> String = { Prefs.raw(c, it) }
        val have = parse(get(LIST_PREF))
        val list = if (have.isEmpty()) migrate(get) else have
        val keep = list.map { keyPref(it.id) }.toSet()
        Prefs.edit(c) {
            putString(LIST_PREF, encode(list))
            oldPrefs().forEach { remove(it) }
            oldKeys().filter { it !in keep }.forEach { remove(it) }
            putBoolean(MIGRATED_PREF, true)
        }
    }

    /** 12 दिसंबर 2026 (मालिक): पुरानी एक-मॉडल वाली API + "कस्टम प्रोवाइडर" स्क्रीन वाले हर मॉडल ([CustomProvider]) - सब पिकर यहीं से */
    fun setups(c: Context): List<Setup> = load(c).map { Setup(it.id, it.name, it.base, Prefs.raw(c, keyPref(it.id)), it.model) } +
        CustomProvider.setups(c)

    /** सेव (Test सफल होने के बाद): सूची के आख़िर में + key ताले में (कोई सीमा नहीं) */
    fun save(c: Context, name: String, base: String, model: String, key: String): Boolean {
        val list = load(c)
        if (!canAdd(list)) return false
        val m = Meta(newId(list, System.currentTimeMillis()), name.trim(), normBase(base), model.trim())
        Prefs.edit(c) { putString(LIST_PREF, encode(add(list, m))); putString(keyPref(m.id), key.trim()) }
        return true
    }

    /** Remove: सूची से हटाओ + key पूरी मिटाओ (और उसकी फ़ेल-याद) */
    fun delete(c: Context, id: String) {
        val list = load(c)
        Prefs.edit(c) { putString(LIST_PREF, encode(remove(list, id))); remove(keyPref(id)) }
        streak.remove(id); coolUntil.remove(id)
    }

    fun reorder(c: Context, id: String, delta: Int) {
        Prefs.edit(c) { putString(LIST_PREF, encode(move(load(c), id, delta))) }
    }

    /** इस हिस्से (चैट / कोडिंग / DK कंप्यूटर / fallback) में चुनने लायक - सारी सेव API, सेव क्रम में */
    @Suppress("UNUSED_PARAMETER")
    fun setups(c: Context, scope: String): List<Setup> = setups(c)

    fun ready(c: Context): Boolean = load(c).isNotEmpty() || CustomProvider.load(c).isNotEmpty()

    /** इस काम की कड़ी: सारी सेव API अपने क्रम में (एक फेल = अगली). कोई नहीं = null */
    @Suppress("UNUSED_PARAMETER")
    fun client(c: Context, task: String): AiClient? {
        val list = setups(c)
        if (list.isEmpty()) return null
        val app = c.applicationContext
        return CustomChain(list, null) { text -> tell(app, text) }
    }

    /** छोटा संदेश (स्क्रीन पर + toast) - key कभी नहीं, सिर्फ़ नाम */
    fun tell(c: Context, text: String) {
        try { DKState.hint(text) } catch (x: Exception) { Quiet.note(x) }
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try { UiLang.toast(c, text, android.widget.Toast.LENGTH_SHORT).show() } catch (x: Exception) { Quiet.note(x) }
        }
    }

    private val JSON = "application/json".toMediaType()
    private val http by lazy { NetFix.builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS).build() }

    /**
     * 13 दिसंबर 2026 (issue #663): key सिर्फ़ सादे अंग्रेज़ी अक्षर / अंक / चिह्न (ASCII 0x21-0x7E). "" = ठीक / खाली.
     * "•" मिला = स्क्रीन पर छुपी (••••) key कॉपी हो गई - असली key दोबारा चिपकाने को कहो. pure (JUnit)
     */
    fun keyProblem(key: String): String {
        val k = key.trim()
        val bad = k.firstOrNull { it.code !in 0x21..0x7E } ?: return ""
        return when {
            bad == '•' || bad == '●' -> "API key में छुपे अक्षर (•••) हैं — यह असली key नहीं, कंपनी की साइट से असली key कॉपी करके दोबारा चिपकाएँ"
            bad.isWhitespace() -> "API key के बीच में खाली जगह है — उसे हटाकर Test करें"
            else -> "API key में गलत अक्षर \"$bad\" है — सिर्फ़ अंग्रेज़ी अक्षर, अंक और चिह्न चलते हैं"
        }
    }

    /**
     * Test बटन (IO thread पर): एक असली छोटी request (max_tokens 5). "" = सफल, नहीं तो साफ़ कारण ([testError]).
     * key सिर्फ़ Authorization header में - log / संदेश में कभी नहीं.
     */
    fun test(base: String, model: String, key: String): String {
        problem(base, model).takeIf { it.isNotEmpty() }?.let { return it }
        // 13 दिसंबर 2026 (issue #663): key में "•" (छुपी key की कॉपी) / हिंदी / बीच की जगह = OkHttp header पर crash था
        keyProblem(key).takeIf { it.isNotEmpty() }?.let { return it }
        val body = JSONObject().put("model", model.trim()).put("max_tokens", 5)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Reply with one word: ok")))
        return try {
            val rq = Request.Builder().url(normBase(base) + "/chat/completions").post(body.toString().toRequestBody(JSON))
            if (key.isNotBlank()) rq.header("Authorization", "Bearer ${key.trim()}")
            http.newCall(rq.build()).execute().use { r ->
                if (!r.isSuccessful) return testError(r.code)
                val ok = try { JSONObject(r.body?.string().orEmpty()).optJSONArray("choices")?.length() ?: 0 } catch (_: Exception) { 0 }
                if (ok > 0) "" else "जवाब आया पर OpenAI-compatible नहीं लगा — base URL जाँचें"
            }
        } catch (e: java.io.IOException) { Quiet.note(e); testError(0)
        } catch (e: IllegalArgumentException) { Quiet.note(e); "base URL गलत है" }
    }
}

/**
 * सेव कस्टम API की कड़ी: क्रम से एक-एक; गलती (429 / 401 / 403 / 404 / 5xx / timeout / नेट / खाली) और अभी तक कुछ नहीं बोला =
 * अगली. कौन चली और क्यों बदली = [tell] (छोटा संदेश). लगातार फेल वाली कुछ देर पीछे ([CustomApi.failed]).
 * [first] = चुनी API सबसे पहले. सब फेल = आख़िरी गलती (आगे [CustomThenNext] DK सर्वर पर ले जाता है).
 * [make] = test में नकली client.
 */
class CustomChain(
    private val list: List<CustomApi.Setup>,
    private val first: String?,
    private val make: (CustomApi.Setup) -> AiClient = { s -> OpenAiCompatClient(CustomApi.label(s), s.base, s.key, s.model).apply { fast = true } },
    private val tell: (String) -> Unit,
) : AiClient {
    override val label: String = list.firstOrNull()?.let { CustomApi.label(it) } ?: CustomApi.TITLE

    private fun order() = CustomApi.runOrder(list, first) { CustomApi.cooling(it) }

    private fun run(call: (AiClient) -> String, sent: () -> Boolean): String {
        val steps = order()
        var last: Exception = AiException(503, "custom none")
        var prev: Pair<CustomApi.Setup, Exception>? = null
        for ((i, s) in steps.withIndex()) {
            try {
                val t = call(make(s)).ifBlank { throw AiException(502, "custom empty") }
                CustomApi.worked(s.id)
                prev?.let { (p, e) -> tell(CustomApi.switchText(CustomApi.label(p), CustomApi.label(s), CustomApi.why(e))) }
                return t
            } catch (e: Exception) {
                if (!CustomApi.next(e) || sent()) throw e
                CustomApi.failed(s.id)
                DKLog.d("कस्टम API ${CustomApi.label(s)}: ${CustomApi.why(e)}" + if (i < steps.lastIndex) " - अगली" else "")
                last = e; prev = s to e
            }
        }
        prev?.let { (p, e) -> tell(CustomApi.switchText(CustomApi.label(p), null, CustomApi.why(e))) }
        throw last
    }

    override fun complete(system: String, history: List<Turn>, prompt: String, imageB64: String?): String = run({ ai ->
        try { ai.complete(system, history, prompt, imageB64) } catch (e: AiException) {
            // फ़ोटो न समझने वाला मॉडल (400) = फ़ोटो के बिना एक बार
            if (imageB64 != null && e.code == 400) ai.complete(system, history, prompt, null) else throw e
        }
    }, { false })

    override fun stream(system: String, history: List<Turn>, prompt: String, onDelta: (String) -> Unit): String {
        var sent = false
        return run({ ai -> ai.stream(system, history, prompt) { sent = true; onDelta(it) } }, { sent })
    }
}

/**
 * कस्टम API पहले; उसकी कोई भी गलती और अभी तक कुछ नहीं बोला = चुपचाप [next] (DK सर्वर).
 * [next] null = कोई आगे नहीं, कस्टम API की ही गलती.
 */
class CustomThenNext(private val mine: AiClient, private val next: () -> AiClient?) : AiClient {
    override val label: String = mine.label

    override fun complete(system: String, history: List<Turn>, prompt: String, imageB64: String?): String = try {
        val t = try { mine.complete(system, history, prompt, imageB64) } catch (e: AiException) {
            // फ़ोटो न समझने वाला मॉडल (400) = फ़ोटो के बिना एक बार
            if (imageB64 != null && e.code == 400) mine.complete(system, history, prompt, null) else throw e
        }
        t.ifBlank { throw AiException(502, "custom empty") }
    } catch (e: Exception) {
        if (!CustomApi.next(e)) throw e
        (next() ?: throw e).complete(system, history, prompt, imageB64)
    }

    override fun stream(system: String, history: List<Turn>, prompt: String, onDelta: (String) -> Unit): String {
        var sent = false
        return try {
            mine.stream(system, history, prompt) { sent = true; onDelta(it) }.ifBlank { throw AiException(502, "custom empty") }
        } catch (e: Exception) {
            if (!CustomApi.next(e) || sent) throw e
            (next() ?: throw e).stream(system, history, prompt, onDelta)
        }
    }
}
