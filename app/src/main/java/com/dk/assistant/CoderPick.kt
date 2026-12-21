package com.dk.assistant

import android.content.Context
import com.dk.assistant.dkai.DkaiKit
import com.dk.assistant.dkai.DkaiModelList
import java.util.Locale

/**
 * 1 दिसंबर 2026 (मालिक): कोडिंग एजेंट की स्क्रीन पर "कंपनी + मॉडल" चुनने वाले दो छोटे बटन.
 *
 * नियम (मालिक के शब्द):
 *  - बायाँ बटन = कंपनी (Google Gemini / Groq / OpenRouter / Z.ai / NVIDIA / कस्टम API), और "कोई नहीं (पहले जैसा)".
 *  - दायाँ बटन = उसी कंपनी के सिर्फ़ फ्री मॉडल (ऐप की ताज़ा सूची या कंपनी की API से), कंपनी बदलने पर पहला फ्री मॉडल डिफ़ॉल्ट.
 *  - चुने होने पर पूरा काम (मैनेजर, प्लानर, कोडर, टेस्टर, डिबगर - सब) उसी कंपनी के उसी मॉडल से, उसी की सेव key से.
 *  - limit / कोटा / गलती = पहले उसी कंपनी के बाकी फ्री मॉडल / keys. 8 दिसंबर 2026 (मालिक): वो भी सब फेल = काम रुके नहीं,
 *    तुरंत अगली कंपनी (जिसकी key भरी है) का पहला फ्री मॉडल ([CoderHop]) - बटन पर भी वही कंपनी/मॉडल दिखता है ([hopped]).
 *  - कुछ न चुना ("कोई नहीं") = बिल्कुल पहले जैसा (पुरानी API और ऑटो-स्विच).
 *  - चुनाव ऐप बंद होकर खुलने पर भी सेव; History में कंपनी/मॉडल और बदलाव दर्ज.
 *
 * Pure हिस्सा ([label], [order], [plan], [switchText]) JUnit से जाँचा जाता है (Android की ज़रूरत नहीं).
 */
object CoderPick {

    /** "कोई नहीं (पहले जैसा)" - खाली = चयन बंद */
    const val NONE = ""

    /** बटन/सूची का क्रम - मालिक का बताया क्रम */
    /** 7 दिसंबर 2026 (मालिक): अपनी कस्टम API ([CustomApi]) - सूची में तभी दिखे जब कहीं भरी हो */
    const val CUSTOM = CustomApi.ID

    val COMPANIES = listOf("gemini", "groq", "openrouter", "zai", "nvidia")

    /** सूची में सब: ऊपर की कंपनियाँ + अपनी कस्टम API (आख़िर में) */
    val ALL_COMPANIES = COMPANIES + CUSTOM

    /** सूची में "कोई नहीं" के बाद वाला विकल्प */
    const val NONE_LABEL = "कोई नहीं (पहले जैसा)"

    private const val P_COMPANY = "coder_pick_company"
    private const val P_MODEL = "coder_pick_model"
    /** 2 दिसंबर 2026 (मालिक): Gemini की कौन-सी key (1-5) - 0 = पहली मौजूद key */
    private const val P_KEY = "coder_pick_key"
    /** 21 दिसंबर 2026 (मालिक): कस्टम में चुनी कंपनी ([CustomApi.companyKey]) - खाली = सारी कस्टम (पहले जैसा) */
    private const val P_CUSTOM_CO = "coder_pick_custom_co"

    /** कोडिंग एजेंट की Gemini key के slot (Settings में Key 1 … Key 5) */
    val GEMINI_SLOTS = listOf("gemini", "gemini2", "gemini3", "gemini4", "gemini5")

    /** स्क्रीन पर बदलाव (मॉडल/key अपने-आप बदली) - [CodingActivity] बटन ताज़ा करता है. main thread पर बुलाया जाता है */
    @Volatile var changed: (() -> Unit)? = null

    /** एक बार में इतने मॉडल तक (कंपनी के सारे फ्री, बहुत लंबी सूची नहीं) */
    const val MAX_MODELS = 12

    // ------------------------------------------------------------------ pure (JUnit)

    /** पूरा नाम (सूची में) */
    fun label(id: String): String = when (id) {
        CUSTOM -> CustomApi.TITLE
        else -> if (CoderBackend.isId(id)) CoderBackend.label(id) else Providers.byId(id)?.name ?: id
    }

    /** बटन पर छोटा नाम (जगह कम है, "DK CODING AGENT" कटे नहीं) */
    fun short(id: String): String = when (id) {
        "gemini" -> "Gemini"
        "groq" -> "Groq"
        "openrouter" -> "OpenRouter"
        "zai" -> "Z.ai"
        "nvidia" -> "NVIDIA"
        CUSTOM -> "कस्टम"
        else -> if (CoderBackend.isId(id)) CoderBackend.short(id) else label(id)
    }

    /** बटन पर मॉडल का छोटा नाम: "google/gemma-4-31b-it:free" → "gemma-4-31b-it:free" */
    fun shortModel(m: String): String {
        val t = m.trim().substringAfterLast('/')
        return if (t.length <= 16) t else t.take(15) + "…"
    }

    /** चुना मॉडल सबसे पहले, फिर उसी कंपनी के बाकी फ्री मॉडल - दूसरी कंपनी कभी नहीं */
    fun order(chosen: String, free: List<String>): List<String> =
        (listOf(chosen.trim()) + free.map { it.trim() }).filter { it.isNotBlank() }.distinct().take(MAX_MODELS)

    /** चुना मॉडल पहले, उसके बाद बाकी (बैकअप) - चुना मॉडल इसमें दोबारा नहीं */
    fun backups(chosen: String, free: List<String>): List<String> = order(chosen, free).drop(1)

    data class Plan(val company: String, val models: List<String>) {
        val chosen: String get() = models.first()
    }

    /**
     * काम किस कंपनी/मॉडल से चलेगा. null = चयन नहीं (पहले जैसा).
     * [free] = उस कंपनी के फ्री मॉडल (पहला = डिफ़ॉल्ट). चुना मॉडल सूची में न हो (नया/पुराना नाम) तो भी सबसे पहले वही.
     */
    fun plan(company: String, model: String, free: List<String>): Plan? {
        if (company.isBlank() || company !in COMPANIES) return null
        val m = order(model.ifBlank { free.firstOrNull().orEmpty() }, free)
        if (m.isEmpty()) return null
        return Plan(company, m)
    }

    /** मॉडल बदलने की छोटी खबर (चैट/History में) - कंपनी वही रहती है */
    fun switchText(company: String, from: String, to: String, why: String): String {
        val c = short(company)
        val a = shortModel(from)
        val b = shortModel(to)
        val w = why.trim().trimEnd('।', '.')
        val tail = if (w.isBlank()) "" else " ($w)"
        return "🔁 $c का मॉडल $a नहीं चला$tail — मॉडल $b से जारी है।"
    }

    /** काम शुरू होने पर एक लाइन: किस कंपनी के किस मॉडल से (History में भी) */
    fun startText(company: String, model: String): String = "🧠 AI: ${label(company)} · ${shortModel(model)}"

    /** एक कंपनी के सारे मॉडल फेल होने पर साफ़ हिंदी (8 दिसंबर 2026: इसके बाद [CoderHop] अगली कंपनी पर अपने-आप) */
    fun allFailedText(companyName: String, tried: List<String>): String =
        "$companyName के सारे फ्री मॉडल नहीं चले (आज़माए: ${tried.joinToString { shortModel(it) }}). " +
            "जिन दूसरी कंपनियों की key भरी है, उन पर अपने-आप कोशिश होती है — कोई न चले तो दूसरी key डालें " +
            "या थोड़ी देर बाद \"वहीं से आगे\" दबाएँ।"

    // ------------------------------------------------------------------ keys (2 दिसंबर 2026, pure)
    /** 5 slot की keys (खाली भी) → जिन नंबरों (1-5) पर key डली है; दोहराई key एक ही बार */
    fun keyNumbers(raw: List<String>): List<Int> {
        val seen = HashSet<String>()
        return raw.mapIndexedNotNull { i, k -> k.trim().takeIf { it.isNotBlank() && seen.add(it) }?.let { i + 1 } }
    }

    /** चुनी key पहले, फिर बाकी उसी क्रम में (एक key की पूरी limit खत्म = अगली key) */
    fun keyOrder(chosen: Int, have: List<Int>): List<Int> = if (chosen in have) listOf(chosen) + have.filter { it != chosen } else have

    /** key नंबर → वह key (raw = 5 slot) */
    fun keyAt(raw: List<String>, n: Int): String = raw.getOrNull(n - 1)?.trim().orEmpty()

    /** यह key कौन-से नंबर की है (0 = नहीं मिली) */
    fun numberOf(raw: List<String>, key: String): Int = keyNumbers(raw).firstOrNull { keyAt(raw, it) == key.trim() } ?: 0

    /** सूची में: "Google Gemini · Key 3 (…a1b2)" */
    fun keyLabel(company: String, n: Int, key: String): String =
        "${label(company)} · Key $n" + if (key.length >= 4) " (…${key.takeLast(4)})" else ""

    /** बटन पर: "Gemini K3" (एक ही key हो तो सिर्फ़ "Gemini") */
    fun shortWithKey(company: String, n: Int, keys: Int): String = if (keys > 1 && n > 0) "${short(company)} K$n" else short(company)

    /** key बदलने की खबर (चैट/History) */
    fun keySwitchText(company: String, from: Int, to: Int, model: String): String =
        "🔁 ${short(company)} Key $from की limit खत्म / जवाब नहीं — Key $to से जारी (${shortModel(model)})।"

    // ------------------------------------------------------------------ चयन (सेव)
    fun company(c: Context): String = Prefs.str(c, P_COMPANY, "").trim().let { if (valid(c, it)) it else NONE }

    /** 7 दिसंबर 2026 (मालिक): "... · DK Backend" सिर्फ़ Boss के लिए - Boss नहीं रहा = चयन अपने-आप "कोई नहीं" */
    private fun valid(c: Context, id: String): Boolean = id in ALL_COMPANIES || (CoderBackend.isId(id) && CoderBackend.allowed(c))

    fun model(c: Context): String = Prefs.str(c, P_MODEL, "").trim()

    /** कंपनी और मॉडल दोनों चुने हैं = नया तरीका; वरना पहले जैसा */
    fun on(c: Context): Boolean = company(c).isNotBlank() && model(c).isNotBlank()

    /** कंपनी बदली = पुराना मॉडल हटा, नई कंपनी का पहला फ्री मॉडल डिफ़ॉल्ट */
    fun setCompany(c: Context, id: String) {
        val v = if (valid(c, id)) id else NONE
        val first = if (v.isBlank()) "" else models(c, v).firstOrNull().orEmpty()
        Prefs.edit(c) { putString(P_COMPANY, v); putString(P_MODEL, first) }
    }

    fun setModel(c: Context, m: String) { Prefs.edit(c) { putString(P_MODEL, m.trim()) } }

    /** कस्टम की चुनी कंपनी (अब सेव न हो = "" = सारी) */
    fun customCompany(c: Context): String = Prefs.str(c, P_CUSTOM_CO, "").trim().let { k ->
        if (k.isNotEmpty() && CustomApi.companies(CustomApi.setups(c, ApiScopes.CODER)).any { it.key == k }) k else ""
    }

    /** कस्टम → यह कंपनी: कंपनी = कस्टम, मॉडल = उसी कंपनी का पहला */
    fun setCustomCompany(c: Context, key: String) {
        val first = CustomApi.ofCompany(CustomApi.setups(c, ApiScopes.CODER), key).firstOrNull()?.model.orEmpty()
        Prefs.edit(c) { putString(P_CUSTOM_CO, key); putString(P_COMPANY, CUSTOM); putString(P_MODEL, first) }
    }

    /** Gemini की 5 slot वाली keys (खाली भी) - कोडिंग एजेंट की अपनी */
    fun geminiRaw(c: Context): List<String> = demoKeys ?: GEMINI_SLOTS.map { Prefs.scopeKey(c, ApiScopes.CODER, it) }

    /** सिर्फ़ debug डेमो (CI screenshot) - emulator में secret prefs नहीं खुलतीं, इसलिए नकली keys यहीं. release में हमेशा null */
    @Volatile internal var demoKeys: List<String>? = null

    /** चुनी key का नंबर (कोई न चुनी / हटी = पहली मौजूद) */
    fun keyNo(c: Context): Int {
        val have = keyNumbers(geminiRaw(c))
        val n = Prefs.str(c, P_KEY, "0").trim().toIntOrNull() ?: 0
        return if (n in have) n else have.firstOrNull() ?: 0
    }

    fun setKey(c: Context, n: Int) { Prefs.edit(c) { putString(P_KEY, n.toString()) } }

    /** बटन का नाम (Gemini में key नंबर भी) */
    fun buttonText(c: Context, id: String): String =
        if (id == "gemini") shortWithKey(id, keyNo(c), keyNumbers(geminiRaw(c)).size)
        else if (id == CUSTOM) customCompany(c).let { k ->
            CustomApi.companies(CustomApi.setups(c, ApiScopes.CODER)).firstOrNull { it.key == k }?.title?.take(14) ?: short(id)
        } else short(id)

    /**
     * काम के बीच असल में कौन-सी key / मॉडल चली ([CoderAi.onUse]). अलग हो = सेव + बटन ताज़ा + चैट में खबर.
     * कंपनी बदलना अलग से ([hopped]).
     */
    internal fun used(c: Context, id: String, key: String, model: String) {
        if (company(c) != id) return
        var moved = false
        if (id == "gemini") {
            val raw = geminiRaw(c)
            val n = numberOf(raw, key)
            val old = keyNo(c)
            if (n > 0 && n != old) {
                setKey(c, n); moved = true
                CoderSession.add("s", keySwitchText(id, old, n, model))
            }
        }
        if (model.isNotBlank() && model.trim() != model(c)) { setModel(c, model); moved = true }
        if (moved) android.os.Handler(android.os.Looper.getMainLooper()).post { changed?.invoke() }
    }

    // ------------------------------------------------------------------ मॉडल सूची
    /**
     * उस कंपनी के सिर्फ़ फ्री मॉडल - पहला = तेज़/कोडिंग वाला. सूची ऐप की सेव (ताज़ा) सूची से;
     * कभी न मिली हो तो जाने-माने फ्री मॉडल. नई सूची [refresh] से आती है (तब नए फ्री मॉडल अपने-आप दिखते हैं).
     */
    fun models(c: Context, id: String): List<String> = when (id) {
        // 21 दिसंबर 2026 (मालिक): कंपनी चुनी हो तो सिर्फ़ उसी के मॉडल
        CUSTOM -> CustomApi.ofCompany(CustomApi.setups(c, ApiScopes.CODER), customCompany(c)).map { it.model }.distinctBy { it.lowercase() }
        else -> if (CoderBackend.isId(id)) CoderBackend.models(c, id) else modelsOld(c, id)
    }

    private fun modelsOld(c: Context, id: String): List<String> = when (id) {
        "gemini" -> geminiFree(Prefs.models(c, "gemini"))
        else -> {
            val pool = Prefs.models(c, id).filter { it.isNotBlank() }.ifEmpty { CoderModels.KNOWN[id].orEmpty() }
            CoderModels.rank(id, pool).take(MAX_MODELS)
        }
    }

    /** Gemini के फ्री मॉडल (Pro/paid नहीं) - जाने-माने पहले, फिर सूची, नया पहले */
    fun geminiFree(cached: List<String>): List<String> {
        val out = java.util.LinkedHashSet<String>()
        for (m in DkaiModelList.KNOWN_FREE_GEMINI) if (freeGemini(m)) out.add(m.trim())
        for (m in cached) if (freeGemini(m)) out.add(m.trim())
        for (m in Providers.fallbackModels("gemini")) if (freeGemini(m)) out.add(m.trim())
        return out.take(MAX_MODELS)
    }

    private fun freeGemini(m: String): Boolean {
        val l = m.lowercase(Locale.ROOT).trim()
        if (l.isBlank() || l in DkaiModelList.GONE_GEMINI) return false
        if (l.contains("live") || l.contains("audio") || l.contains("tts") || l.contains("image") || l.contains("embed")) return false
        return DkaiKit.isFreeModel("gemini", l) && ApiScopes.chatCapable(l)
    }

    /**
     * कंपनी से ताज़ा सूची (पीछे से - काम नहीं रुकता). आने पर [done] main thread पर.
     * न मिले = पुरानी सूची ही चलती रहती है (कुछ नहीं टूटता).
     */
    fun refresh(c: Context, id: String, done: (List<String>) -> Unit = {}) {
        if (CoderBackend.isId(id)) {
            val ctx = c.applicationContext
            Thread {
                try { CoderBackend.refresh(ctx) } catch (e: Exception) { DKLog.d("चयन: DK Backend सूची नहीं मिली: ${e.message?.take(60)}") }
                val list = models(ctx, id)
                android.os.Handler(android.os.Looper.getMainLooper()).post { done(list) }
            }.apply { isDaemon = true; name = "dk-coder-pick" }.start()
            return
        }
        if (id !in COMPANIES) { done(models(c, id)); return }
        val ctx = c.applicationContext
        Thread {
            try { fetch(ctx, id) } catch (e: Exception) { DKLog.d("चयन: मॉडल सूची ($id) नहीं मिली: ${e.message?.take(60)}") }
            val list = models(ctx, id)
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(list) }
        }.apply { isDaemon = true; name = "dk-coder-pick" }.start()
    }

    private fun fetch(c: Context, id: String) {
        if (android.os.Build.FINGERPRINT == "robolectric") return   // JUnit में नेटवर्क नहीं
        val p = Providers.byId(id) ?: return
        val key = keyFor(c, id)
        if (key.isBlank()) return
        val list = kotlinx.coroutines.runBlocking { ModelLister.fetch(p, key, baseFor(c, id)) }
        if (list.isEmpty()) return
        Prefs.edit(c) { putString("models_$id", list.joinToString("\n")) }
    }

    /** उस कंपनी की सेव key (कोडिंग एजेंट की अपनी, न हो तो बाकी हिस्सों की - पहले जैसा नियम) */
    fun keyFor(c: Context, id: String): String = Prefs.scopeKey(c, ApiScopes.CODER, id)

    private fun baseFor(c: Context, id: String): String {
        val p = Providers.byId(id) ?: return ""
        if (p.isGemini) return ""
        return Prefs.scopeBase(c, ApiScopes.CODER, id).ifBlank { p.baseUrl }
    }

    // ------------------------------------------------------------------ काम की कड़ी
    /**
     * इस चयन की AI - पहले चुनी कंपनी (उसी की key, उसी के फ्री मॉडल बैकअप). 8 दिसंबर 2026 (मालिक): उसके सब फेल =
     * अगली कंपनी (जिसकी key भरी है) ([CoderHop]) - काम रुकता नहीं. null = चयन नहीं / उस कंपनी की key नहीं (तब पहले जैसा).
     */
    fun chain(c: Context, sink: (String, String) -> Unit): CoderAi? {
        val id = company(c)
        if (id.isBlank()) return null
        if (CoderBackend.isId(id)) return backendChain(c, id, sink)
        val trySink: (String, String) -> Unit = { pr, fx -> sink(pr, fx); com.dk.assistant.CoderReport.add(pr, fx) }
        val root = companyChain(c, id, model(c), trySink, quiet = false) ?: return null
        val app = c.applicationContext
        // मॉडल बदलने की खबर चैट में - कंपनी वही जो अभी चल रही है ([hopped] के बाद नई)
        CoderAi.onSwitch = { from, to, why -> CoderSession.add("s", switchText(company(app), from, to, why)) }
        CoderSession.add("s", startText(id, root.model))
        // 2 दिसंबर 2026: असल में चली key/मॉडल = बटन पर वही दिखे
        CoderAi.onUse = { k, m -> used(app, company(app), k, m) }
        // 8 दिसंबर 2026 (मालिक): बाकी कंपनियाँ (जिनकी key भरी है) - चुनी के बाद, तय क्रम में
        val ids = mutableListOf(id); val chains = mutableListOf(root)
        for (o in CoderHop.order(id, ALL_COMPANIES) { ready(app, it) }.drop(1)) {
            companyChain(app, o, "", trySink, quiet = true)?.let { ids.add(o); chains.add(it.applyThink(ThinkLevel.get(c, ApiScopes.CODER))) }
        }
        if (ids.size > 1) root.hop = CoderHop.Hop(ids, chains) { from, to, m, why -> hopped(app, from, to, m, why) }
        root.applyThink(ThinkLevel.get(c, ApiScopes.CODER))
        return root
    }

    /** इस कंपनी की key / कस्टम API भरी है? (दूसरी कंपनी पर जाने के लिए) */
    fun ready(c: Context, id: String): Boolean = when (id) {
        CUSTOM -> customReady(c)
        "gemini" -> keyNumbers(geminiRaw(c)).isNotEmpty()
        else -> id in COMPANIES && keyFor(c, id).isNotBlank()
    }

    /**
     * 8 दिसंबर 2026 (मालिक): काम दूसरी कंपनी पर चला गया = वही चयन सेव (बटन पर नई कंपनी + मॉडल), बटन ताज़ा, चैट/History में खबर.
     */
    internal fun hopped(c: Context, from: String, to: String, model: String, why: String) {
        Prefs.edit(c) { putString(P_COMPANY, to); putString(P_MODEL, model.trim()) }
        CoderSession.add("s", CoderHop.text(from, to, model, why))
        DKLog.d("कोडिंग AI: कंपनी $from → $to ($why)")
        android.os.Handler(android.os.Looper.getMainLooper()).post { changed?.invoke() }
    }

    /** एक कंपनी की कड़ी (उसी की keys + फ्री मॉडल). [quiet] = चैट में कोई खबर नहीं (दूसरी कंपनियाँ, पहले से तैयार) */
    private fun companyChain(c: Context, id: String, chosen: String, trySink: (String, String) -> Unit, quiet: Boolean): CoderAi? {
        if (id == CUSTOM) return customChain(c, chosen, trySink, quiet)
        // 2 दिसंबर 2026 (मालिक): Gemini = चुनी key पहले, उसकी limit पूरी खत्म = उसी कंपनी की अगली key
        val raw = if (id == "gemini") geminiRaw(c) else emptyList()
        val keyNos = if (id == "gemini") keyOrder(keyNo(c), keyNumbers(raw)) else emptyList()
        val key = if (keyNos.isNotEmpty()) keyAt(raw, keyNos.first()) else keyFor(c, id)
        if (key.isBlank()) {
            if (!quiet) CoderSession.add("s", "${label(id)} की key नहीं मिली — Settings → AI दिमाग में डालें (अभी पहले जैसा चलेगा)")
            return null
        }
        val p = Providers.byId(id) ?: return null
        val base = baseFor(c, id)
        if (!p.isGemini && base.isBlank()) return null
        val pl = plan(id, chosen, models(c, id)) ?: return null
        // Gemini अपने अंदर ही उसी key के सारे फ्री मॉडल आज़माता है (fbs दोहराव होता)
        val fbs = if (p.isGemini) keyNos.drop(1).map { n ->
            CoderAi(p, keyAt(raw, n), pl.chosen, base, emptyList(), note = ", Gemini Key $n", sink = trySink).pinCompany(pl.models).keyFirst()
        } else pl.models.drop(1).map { m ->
            CoderAi(p, key, m, base, emptyList(), note = ", उसी कंपनी का फ्री मॉडल", sink = trySink)
        }
        val root = CoderAi(p, key, pl.chosen, base, fbs, note = ", चुनी कंपनी", sink = trySink)
        root.pinCompany(pl.models)
        if (p.isGemini) root.keyFirst()
        // एक कंपनी के सब फेल = तुरंत अगली कंपनी पर ([CoderHop]), 12 मिनट इंतज़ार नहीं
        root.waitOnLimit = false
        return root
    }

    /**
     * 7 दिसंबर 2026 (मालिक): "... · DK Backend" चुनी = पूरा काम सर्वर पर उसी API से (सिर्फ़ वही कंपनी), न चले = उसी कंपनी के बाकी
     * free मॉडल. Boss नहीं / सूची नहीं = null (पहले जैसा) + छोटी खबर.
     */
    private fun backendChain(c: Context, id: String, sink: (String, String) -> Unit): CoderAi? {
        if (!CoderBackend.allowed(c)) {
            CoderSession.add("s", "DK Backend की API सिर्फ़ Boss वाले लॉगिन पर चलती है (अभी पहले जैसा चलेगा)")
            return null
        }
        val list = order(model(c), CoderBackend.models(c, id))
        if (list.isEmpty()) {
            CoderSession.add("s", "${label(id)} का कोई free मॉडल अभी नहीं मिला — ↻ ताज़ा करें (अभी पहले जैसा चलेगा)")
            return null
        }
        val p = CoderBackend.provider(id)
        val trySink: (String, String) -> Unit = { pr, fx -> sink(pr, fx); com.dk.assistant.CoderReport.add(pr, fx) }
        CoderAi.onSwitch = { from, to, why -> CoderSession.add("s", switchText(id, from, to, why)) }
        CoderSession.add("s", startText(id, list.first()))
        val fbs = list.drop(1).map { m -> CoderAi(p, "", m, "", emptyList(), note = ", उसी API का free मॉडल", sink = trySink) }
        val root = CoderAi(p, "", list.first(), "", fbs, note = ", DK Backend", sink = trySink)
        root.pinCompany(list)
        CoderAi.onUse = { _, m -> used(c.applicationContext, id, "", m) }
        root.waitOnLimit = false
        root.applyThink(ThinkLevel.get(c, ApiScopes.CODER))
        return root
    }

    /** कस्टम API की सूची में दिखे? (कहीं भरी हो तभी) */
    fun customReady(c: Context): Boolean = CustomApi.setups(c, ApiScopes.CODER).isNotEmpty()

    /**
     * 7 दिसंबर 2026 (मालिक): कोडिंग एजेंट में "कस्टम API" चुनी = चुना मॉडल उसी API के पते + key से; न चले = बाकी भरी
     * कस्टम API (हर एक अपने पते/key से). कोई दूसरी कंपनी/सर्वर नहीं. कोई भरी ही नहीं = null (पहले जैसा) + छोटी खबर.
     */
    private fun customChain(c: Context, chosen: String, trySink: (String, String) -> Unit, quiet: Boolean): CoderAi? {
        val list = CustomApi.setups(c, ApiScopes.CODER)
        if (list.isEmpty()) {
            if (!quiet) CoderSession.add("s", "कस्टम API नहीं भरी — Settings → AI दिमाग → कस्टम प्रोवाइडर में जोड़ें (अभी पहले जैसा चलेगा)")
            return null
        }
        // सेटिंग का क्रम (ऊपर वाली पहले), लगातार फेल वाली कुछ देर पीछे ([CustomApi.runOrder])
        val pick = customOrder(CustomApi.runOrder(list, null, CustomApi::cooling), chosen, customCompany(c))
        val fbs = pick.drop(1).map { s ->
            CoderAi(CustomApi.provider(s), s.key, s.model, s.base, emptyList(), note = ", दूसरी कस्टम API", sink = trySink).pinCompany(listOf(s.model))
        }
        val first = pick.first()
        val root = CoderAi(CustomApi.provider(first), first.key, first.model, first.base, fbs, note = ", चुनी कस्टम API", sink = trySink)
        root.pinCompany(listOf(first.model))
        root.waitOnLimit = false
        return root
    }

    /**
     * चुना मॉडल वाली कस्टम API पहले, फिर बाकी (pure - JUnit). चुना अब कहीं नहीं = पहली भरी.
     * 21 दिसंबर 2026: [company] चुनी हो = वही मॉडल नाम उसी कंपनी का (दो कंपनियों में एक नाम हो तब भी सही वाली). बाकी fallback वैसे ही.
     */
    fun customOrder(list: List<CustomApi.Setup>, model: String, company: String = ""): List<CustomApi.Setup> {
        val own = if (company.isBlank()) null else CustomApi.byModel(list.filter { CustomApi.companyKey(it) == company }, model)
        val chosen = own ?: CustomApi.byModel(list, model) ?: return list
        return listOf(chosen) + list.filter { it !== chosen }
    }

    /** चयन हटा/बदला = पुराना व्यवहार (कोई छिपी खबर नहीं) */
    fun disarm() { CoderAi.onSwitch = null; CoderAi.onUse = null }
}
