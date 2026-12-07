package com.dk.assistant

import android.content.Context

/**
 * 7 दिसंबर 2026 (मालिक: "हर API वाली जगह एक कस्टम API - किसी भी कंपनी की"): अपनी API (OpenAI जैसा /chat/completions).
 * हर हिस्से (DK लाइव / DK चैट / कोडिंग एजेंट / DK कंप्यूटर) की अपनी + ऑल-राउंडर ("एक key से सब") वाली एक.
 * भरना: पता (Base URL), मॉडल का नाम, API key (और चाहें तो नाम). कोई key code में नहीं - सब फ़ोन की setting में (key ताले में).
 *
 * क्रम ([AiRouter.client]): उस हिस्से की अपनी डली keys → कस्टम API → One AI → DK सर्वर. कस्टम API न चले = चुपचाप अगला.
 * कौन-सी कस्टम API: पहले उसी हिस्से की, फिर ऑल-राउंडर वाली, फिर किसी और हिस्से की (जो भरी हो).
 * Android पर निर्भर हिस्से ([client], [ready]) के अलावा सब pure - unit test.
 */
object CustomApi {
    const val ID = "custom_api"
    const val TITLE = "कस्टम API"
    /** ऑल-राउंडर (एक key से सब) वाली जगह */
    const val ALL = "one"
    val SLOTS: List<String> = listOf(ALL) + ApiScopes.ALL

    /** key का नाम "key_" से शुरू = [SecretPrefs] के ताले में */
    fun keyPref(slot: String) = "key_${ID}_$slot"
    fun basePref(slot: String) = "${ID}_${slot}_base"
    fun modelPref(slot: String) = "${ID}_${slot}_model"
    fun namePref(slot: String) = "${ID}_${slot}_name"

    data class Setup(val slot: String, val name: String, val base: String, val key: String, val model: String)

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

    /** इस जगह की कस्टम API (पता + मॉडल दोनों भरे हों तभी). key खाली भी चलेगी (कुछ API बिना key) */
    fun setup(slot: String, get: (String) -> String): Setup? {
        val base = normBase(get(basePref(slot)))
        val model = get(modelPref(slot)).trim()
        if (base.isEmpty() || model.isEmpty()) return null
        return Setup(slot, get(namePref(slot)).trim(), base, get(keyPref(slot)).trim(), model)
    }

    /**
     * किस क्रम में ढूँढें. [oneKey] null = पुराना (उसी हिस्से की → ऑल-राउंडर → बाकी).
     * 7 दिसंबर 2026 (मालिक): ऑल-राउंडर वाली कस्टम API "एक key से सब" के अंदर है -
     * एक-key मोड चालू = सिर्फ़ वही (अलग हिस्से तब दिखते ही नहीं); बंद = सिर्फ़ हिस्सों वाली (ऑल-राउंडर वाली नहीं).
     */
    fun order(scope: String, oneKey: Boolean? = null): List<String> = when (oneKey) {
        true -> listOf(ALL)
        false -> (listOf(scope) + ApiScopes.ALL).distinct()
        null -> (listOf(scope, ALL) + ApiScopes.ALL).distinct()
    }

    /** इस काम (task या scope) की कस्टम API, null = कहीं नहीं भरी */
    fun pick(task: String, get: (String) -> String, oneKey: Boolean? = null): Setup? =
        order(OneAi.scopeOf(task), oneKey).firstNotNullOfOrNull { setup(it, get) }

    /** Settings / chain में दिखने वाला नाम */
    fun label(s: Setup): String = s.name.ifBlank { TITLE }

    /** [Providers.all] में नहीं (वह सूची वैसी ही) - सिर्फ़ chain / health के लिए */
    fun provider(s: Setup) = Provider(ID, label(s), false, "अपनी API (कोई भी कंपनी)", s.base, s.model, false, "")

    /**
     * 7 दिसंबर 2026 (मालिक: "कहीं भी डाली कस्टम API का मॉडल, मॉडल चुनने की सूची में दिखे"): इस मोड में भरी सारी
     * कस्टम API (उसी हिस्से की पहले), एक मॉडल एक बार. चैट की चिप और कोडिंग एजेंट की कंपनी/मॉडल सूची यही दिखाती हैं.
     */
    fun listed(scope: String, get: (String) -> String, oneKey: Boolean?): List<Setup> =
        order(scope, oneKey).mapNotNull { setup(it, get) }.distinctBy { it.model.lowercase() }

    /** चुना मॉडल किस कस्टम API का (null = अब कहीं नहीं भरा) */
    fun byModel(list: List<Setup>, model: String): Setup? = list.firstOrNull { it.model.equals(model.trim(), ignoreCase = true) }

    /** पते का छोटा रूप: "https://api.x.com/v1" → "api.x.com" */
    fun host(base: String): String = base.substringAfter("://").substringBefore('/')

    /** चैट की मॉडल सूची का हिस्सा (null = कोई कस्टम API नहीं भरी) */
    fun group(list: List<Setup>): com.dk.assistant.dkai.ModelCatalog.Group? =
        if (list.isEmpty()) null else com.dk.assistant.dkai.ModelCatalog.Group(ID, "$TITLE (अपनी API)", list.map { s ->
            com.dk.assistant.dkai.ModelCatalog.Entry(ID, s.model, s.model, label(s) + " • " + host(s.base), false, false)
        })

    /** कहीं भी कोई कस्टम API भरी है? */
    fun any(get: (String) -> String): Boolean = SLOTS.any { setup(it, get) != null }

    /** Settings में पता जाँचो: "" = ठीक, नहीं तो छोटा कारण */
    fun problem(base: String, model: String): String = when {
        base.isBlank() && model.isBlank() -> ""
        normBase(base).isEmpty() -> "पता (Base URL) https:// से शुरू होना चाहिए, जैसे https://api.example.com/v1"
        model.isBlank() -> "मॉडल का नाम भी भरें"
        else -> ""
    }

    // ---- Android
    fun client(c: Context, task: String): AiClient? = pick(task, { Prefs.raw(c, it) }, Prefs.oneKeyOn(c))?.let { s ->
        OpenAiCompatClient(label(s), s.base, s.key, s.model).apply { fast = true }
    }

    /** इस फ़ोन पर इस हिस्से के लिए भरी कस्टम API ([listed]) */
    fun setups(c: Context, scope: String): List<Setup> = listed(scope, { Prefs.raw(c, it) }, Prefs.oneKeyOn(c))

    fun ready(c: Context): Boolean = order(ApiScopes.CHAT, Prefs.oneKeyOn(c)).let { o -> o.any { setup(it) { k -> Prefs.raw(c, k) } != null } }
}

/**
 * कस्टम API पहले; उसकी कोई भी गलती (key / पता / मॉडल / limit / नेट) और अभी तक कुछ नहीं बोला = चुपचाप [next] (One AI / DK सर्वर).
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
        if (!OneAi.next(e)) throw e
        (next() ?: throw e).complete(system, history, prompt, imageB64)
    }

    override fun stream(system: String, history: List<Turn>, prompt: String, onDelta: (String) -> Unit): String {
        var sent = false
        return try {
            mine.stream(system, history, prompt) { sent = true; onDelta(it) }.ifBlank { throw AiException(502, "custom empty") }
        } catch (e: Exception) {
            if (!OneAi.next(e) || sent) throw e
            (next() ?: throw e).stream(system, history, prompt, onDelta)
        }
    }
}
