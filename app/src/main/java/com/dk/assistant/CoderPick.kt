package com.dk.assistant

import android.content.Context
import com.dk.assistant.dkai.DkaiKit
import com.dk.assistant.dkai.DkaiModelList
import java.util.Locale

/**
 * 1 दिसंबर 2026 (मालिक): कोडिंग एजेंट की स्क्रीन पर "कंपनी + मॉडल" चुनने वाले दो छोटे बटन.
 *
 * नियम (मालिक के शब्द):
 *  - बायाँ बटन = कंपनी (One AI / Google Gemini / Groq / OpenRouter / Z.ai / NVIDIA), और "कोई नहीं (पहले जैसा)".
 *  - दायाँ बटन = उसी कंपनी के सिर्फ़ फ्री मॉडल (ऐप की ताज़ा सूची या कंपनी की API से), कंपनी बदलने पर पहला फ्री मॉडल डिफ़ॉल्ट.
 *  - चुने होने पर पूरा काम (मैनेजर, प्लानर, कोडर, टेस्टर, डिबगर - सब) उसी कंपनी के उसी मॉडल से, उसी की सेव key से.
 *  - limit / कोटा / गलती = उसी कंपनी के बाकी फ्री मॉडल (कंपनी कभी नहीं बदलती). सब फेल = रुककर पूछो.
 *  - कुछ न चुना ("कोई नहीं") = बिल्कुल पहले जैसा (पुरानी API और ऑटो-स्विच).
 *  - चुनाव ऐप बंद होकर खुलने पर भी सेव; History में कंपनी/मॉडल और बदलाव दर्ज.
 *
 * Pure हिस्सा ([label], [order], [plan], [switchText]) JUnit से जाँचा जाता है (Android की ज़रूरत नहीं).
 */
object CoderPick {

    /** "कोई नहीं (पहले जैसा)" - खाली = चयन बंद */
    const val NONE = ""

    /** One AI की अपनी कड़ी ([Providers.all] में नहीं है, इसलिए अलग id) */
    const val ONE = OneAi.ID

    /** बटन/सूची का क्रम - मालिक का बताया क्रम */
    val COMPANIES = listOf(ONE, "gemini", "groq", "openrouter", "zai", "nvidia")

    /** सूची में "कोई नहीं" के बाद वाला विकल्प */
    const val NONE_LABEL = "कोई नहीं (पहले जैसा)"

    private const val P_COMPANY = "coder_pick_company"
    private const val P_MODEL = "coder_pick_model"

    /** एक बार में इतने मॉडल तक (कंपनी के सारे फ्री, बहुत लंबी सूची नहीं) */
    const val MAX_MODELS = 12

    // ------------------------------------------------------------------ pure (JUnit)

    /** पूरा नाम (सूची में) */
    fun label(id: String): String = when (id) {
        ONE -> OneAi.NAME
        else -> Providers.byId(id)?.name ?: id
    }

    /** बटन पर छोटा नाम (जगह कम है, "DK CODING AGENT" कटे नहीं) */
    fun short(id: String): String = when (id) {
        ONE -> "One AI"
        "gemini" -> "Gemini"
        "groq" -> "Groq"
        "openrouter" -> "OpenRouter"
        "zai" -> "Z.ai"
        "nvidia" -> "NVIDIA"
        else -> label(id)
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

    /** सारे मॉडल फेल होने पर साफ़ हिंदी (दूसरी कंपनी पर अपने आप नहीं) */
    fun allFailedText(companyName: String, tried: List<String>): String =
        "$companyName के सारे फ्री मॉडल नहीं चले (आज़माए: ${tried.joinToString { shortModel(it) }}). " +
            "दूसरी कंपनी पर अपने आप नहीं जाऊँगा। क्या करना है — दूसरी कंपनी चुनें, उसी कंपनी की दूसरी key डालें, " +
            "या थोड़ी देर बाद \"वहीं से आगे\" दबाएँ?"

    // ------------------------------------------------------------------ चयन (सेव)
    fun company(c: Context): String = Prefs.str(c, P_COMPANY, "").trim().let { if (it in COMPANIES) it else NONE }

    fun model(c: Context): String = Prefs.str(c, P_MODEL, "").trim()

    /** कंपनी और मॉडल दोनों चुने हैं = नया तरीका; वरना पहले जैसा */
    fun on(c: Context): Boolean = company(c).isNotBlank() && model(c).isNotBlank()

    /** कंपनी बदली = पुराना मॉडल हटा, नई कंपनी का पहला फ्री मॉडल डिफ़ॉल्ट */
    fun setCompany(c: Context, id: String) {
        val v = if (id in COMPANIES) id else NONE
        val first = if (v.isBlank()) "" else models(c, v).firstOrNull().orEmpty()
        Prefs.edit(c) { putString(P_COMPANY, v); putString(P_MODEL, first) }
    }

    fun setModel(c: Context, m: String) { Prefs.edit(c) { putString(P_MODEL, m.trim()) } }

    // ------------------------------------------------------------------ मॉडल सूची
    /**
     * उस कंपनी के सिर्फ़ फ्री मॉडल - पहला = तेज़/कोडिंग वाला. सूची ऐप की सेव (ताज़ा) सूची से;
     * कभी न मिली हो तो जाने-माने फ्री मॉडल. नई सूची [refresh] से आती है (तब नए फ्री मॉडल अपने-आप दिखते हैं).
     */
    fun models(c: Context, id: String): List<String> = when (id) {
        ONE -> oneAiFree(OneAi.cached(c))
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

    /** One AI के फ्री मॉडल (कोडिंग वाले बड़े पहले) */
    fun oneAiFree(cached: List<String>): List<String> {
        val out = java.util.LinkedHashSet<String>()
        for (m in OneAi.BIG + OneAi.FAST) if (oneAiOk(m)) out.add(m)
        for (m in cached) if (oneAiOk(m)) out.add(m.trim())
        return out.take(MAX_MODELS)
    }

    private fun oneAiOk(m: String) = OneAi.isFree(m) && !OneAi.banned(m)

    /**
     * कंपनी से ताज़ा सूची (पीछे से - काम नहीं रुकता). आने पर [done] main thread पर.
     * न मिले = पुरानी सूची ही चलती रहती है (कुछ नहीं टूटता).
     */
    fun refresh(c: Context, id: String, done: (List<String>) -> Unit = {}) {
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
        if (id == ONE) {
            val k = OneAi.keys(c, AiRouter.Task.CODER).firstOrNull() ?: return
            OneAi.models(c, k, force = true)
            return
        }
        val p = Providers.byId(id) ?: return
        val key = keyFor(c, id)
        if (key.isBlank()) return
        val list = kotlinx.coroutines.runBlocking { ModelLister.fetch(p, key, baseFor(c, id)) }
        if (list.isEmpty()) return
        Prefs.edit(c) { putString("models_$id", list.joinToString("\n")) }
    }

    /** उस कंपनी की सेव key (कोडिंग एजेंट की अपनी, न हो तो बाकी हिस्सों की - पहले जैसा नियम) */
    fun keyFor(c: Context, id: String): String =
        if (id == ONE) OneAi.keys(c, AiRouter.Task.CODER).firstOrNull().orEmpty() else Prefs.scopeKey(c, ApiScopes.CODER, id)

    private fun baseFor(c: Context, id: String): String {
        if (id == ONE) return OneAi.BASE          // One AI की अपनी OpenAI-जैसी API
        val p = Providers.byId(id) ?: return ""
        if (p.isGemini) return ""
        return Prefs.scopeBase(c, ApiScopes.CODER, id).ifBlank { p.baseUrl }
    }

    // ------------------------------------------------------------------ काम की कड़ी
    /**
     * इस चयन की AI - सिर्फ़ चुनी कंपनी (उसी की key, उसी के फ्री मॉडल बैकअप), कोई दूसरी कंपनी/सर्वर नहीं.
     * null = चयन नहीं / उस कंपनी की key नहीं (तब पहले जैसा व्यवहार चलता है).
     */
    fun chain(c: Context, sink: (String, String) -> Unit): CoderAi? {
        val id = company(c)
        if (id.isBlank()) return null
        val key = keyFor(c, id)
        if (key.isBlank()) {
            CoderSession.add("s", "${label(id)} की key नहीं मिली — Settings → AI दिमाग में डालें (अभी पहले जैसा चलेगा)")
            return null
        }
        val p = if (id == ONE) OneAi.provider else Providers.byId(id) ?: return null
        val base = baseFor(c, id)
        if (!p.isGemini && base.isBlank()) return null
        val pl = plan(id, model(c), models(c, id)) ?: return null
        val trySink: (String, String) -> Unit = { pr, fx ->
            sink(pr, fx)
            com.dk.assistant.CoderReport.add(pr, fx)
        }
        // मॉडल बदलने की खबर चैट में (कंपनी वही रहती है) - History में भी यही लाइन जाती है
        CoderAi.onSwitch = { from, to, why -> CoderSession.add("s", switchText(id, from, to, why)) }
        CoderSession.add("s", startText(id, pl.chosen))
        // Gemini अपने अंदर ही उसी key के सारे फ्री मॉडल आज़माता है (fbs दोहराव होता)
        val fbs = if (p.isGemini) emptyList() else pl.models.drop(1).map { m ->
            CoderAi(p, key, m, base, emptyList(), note = ", उसी कंपनी का फ्री मॉडल", sink = trySink)
        }
        val root = CoderAi(p, key, pl.chosen, base, fbs, note = ", चुनी कंपनी", sink = trySink)
        root.pinCompany(pl.models)
        // सब फेल = तुरंत रुककर बताओ (12 मिनट इंतज़ार नहीं, दूसरी कंपनी पर अपने आप नहीं)
        root.waitOnLimit = false
        root.applyThink(ThinkLevel.get(c, ApiScopes.CODER))
        return root
    }

    /** चयन हटा/बदला = पुराना व्यवहार (कोई छिपी खबर नहीं) */
    fun disarm() { CoderAi.onSwitch = null }
}
