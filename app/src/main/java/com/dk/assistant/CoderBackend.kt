package com.dk.assistant

import android.content.Context
import com.dk.assistant.dkai.DkAiModels

/**
 * 7 दिसंबर 2026 (मालिक): कोडिंग एजेंट की "कंपनी चुनें" सूची में DK backend (सर्वर) की API भी - नाम के आगे " · DK Backend",
 * ताकि पता रहे कि यह backend की API है (जैसे "Coarena · DK Backend", "Google Gemini · DK Backend").
 *
 * नियम (मालिक के शब्द):
 *  - सिर्फ़ Boss (Boss वाले ईमेल से लॉगिन) को दिखे और चले - Premium / Basic / बिना लाइसेंस वाले को कोडिंग एजेंट में नहीं.
 *  - मॉडल = उस API के सिर्फ़ free tier वाले (सर्वर की /ai/models सूची). सर्वर पर free सूची बदली (मॉडल हटा / नया आया) =
 *    यहाँ भी अपने-आप (सूची हर 30 मिनट / ↻ ताज़ा पर). Paid मॉडल यहाँ कभी नहीं.
 *  - चुना = पूरा काम उसी backend API से (सर्वर पर chain = सिर्फ़ वही कंपनी), न चले = उसी कंपनी के बाकी free मॉडल. key ऐप में कभी नहीं.
 *
 * id = "dkb:<सर्वर की कड़ी id>" (जैसे dkb:coarena). Pure हिस्सा ([isId], [label], [short], [companiesOf], [modelsOf]) JUnit से.
 */
object CoderBackend {
    const val PREFIX = "dkb:"
    const val TAG = " · DK Backend"

    /** सर्वर की कड़ी id → API का नाम */
    private val NAMES = mapOf(
        "gemini" to "Google Gemini", "gemini-lite" to "Gemini Lite", "mistral" to "Mistral", "groq" to "Groq",
        "cohere" to "Cohere", "cloudflare" to "Cloudflare", "openrouter" to "OpenRouter", "zai" to "Z.ai", "nvidia" to "NVIDIA",
        "oneai" to "One AI", "coarena" to "Coarena", "deepseek" to "DeepSeek", "openai" to "OpenAI", "anthropic" to "Anthropic",
    )

    /** पुराना सर्वर (chain_ids नहीं भेजता) = ये कड़ियाँ (body.first से हर काम में चलने वाली) */
    val KNOWN_CHAIN = listOf("gemini", "gemini-lite", "mistral", "groq", "cohere", "cloudflare", "openrouter", "zai", "nvidia", "oneai", "coarena")

    /** एक कंपनी के इतने मॉडल तक */
    private const val MAX_MODELS = CoderPick.MAX_MODELS

    // ------------------------------------------------------------------ pure (JUnit)
    fun isId(id: String): Boolean = id.startsWith(PREFIX) && id.length > PREFIX.length

    fun idOf(provider: String): String = PREFIX + provider.trim()

    fun providerOf(id: String): String = if (isId(id)) id.removePrefix(PREFIX) else ""

    fun apiName(provider: String): String = NAMES[provider] ?: provider.replaceFirstChar { it.uppercase() }

    /** सूची में: "Coarena · DK Backend" */
    fun label(id: String): String = apiName(providerOf(id)) + TAG

    /** बटन पर छोटा: "Coarena·DK" */
    fun short(id: String): String = apiName(providerOf(id)).substringAfterLast(' ') + "·DK"

    /**
     * सूची में दिखने वाली backend कंपनियाँ (क्रम = सर्वर का). [list] = (कड़ी, मॉडल), [paid] = paid वाले (कभी नहीं),
     * [chain] = सर्वर की chain_ids (खाली = [KNOWN_CHAIN]). जिस कंपनी का कोई free मॉडल नहीं = नहीं दिखती.
     */
    fun companiesOf(list: List<Pair<String, String>>, paid: Set<Pair<String, String>>, chain: List<String>): List<String> {
        val ok = chain.ifEmpty { KNOWN_CHAIN }.toSet()
        return list.filter { it.first in ok && it !in paid && it.second.isNotBlank() && it.second != "auto" }
            .map { it.first }.distinct().map { idOf(it) }
    }

    /** उस backend कंपनी के free मॉडल (सर्वर का क्रम) */
    fun modelsOf(id: String, list: List<Pair<String, String>>, paid: Set<Pair<String, String>>): List<String> {
        val p = providerOf(id)
        return list.filter { it.first == p && it !in paid && it.second.isNotBlank() && it.second != "auto" }
            .map { it.second }.distinct().take(MAX_MODELS)
    }

    // ------------------------------------------------------------------ ऐप
    /** सिर्फ़ Boss (Boss वाले ईमेल से लॉगिन) और DK सर्वर चालू */
    fun allowed(c: Context): Boolean = AiRouter.backendReady() && DkAiModels.paidAllowed(c)

    fun companies(c: Context): List<String> =
        if (!allowed(c)) emptyList() else companiesOf(DkAiModels.cached(c), DkAiModels.paidSet(c), DkAiModels.chainIds(c))

    fun models(c: Context, id: String): List<String> =
        if (!allowed(c)) emptyList() else modelsOf(id, DkAiModels.cached(c), DkAiModels.paidSet(c))

    /** सर्वर से ताज़ा सूची (IO thread पर बुलाएँ) */
    fun refresh(c: Context) {
        if (android.os.Build.FINGERPRINT == "robolectric") return   // JUnit में नेटवर्क नहीं
        if (allowed(c)) DkAiModels.refresh(c, force = true)
    }

    /** CoderAi के लिए: सर्वर पर चलने वाली "कंपनी" (key ऐप में नहीं - सर्वर का अपना secret) */
    fun provider(id: String): Provider =
        Provider(id, label(id), true, "DK backend की API (सर्वर से)", "", "auto", false, "")

    /**
     * एक मॉडल से जवाब: सर्वर पर chain = सिर्फ़ यही कंपनी (दूसरी कंपनी पर चुपचाप नहीं), first + model = यही मॉडल.
     * गलती = [AiException] (CoderAi उसी कंपनी के अगले free मॉडल पर जाता है).
     */
    fun chat(c: Context, id: String, model: String, system: String, msgs: List<Pair<String, String>>): String {
        if (!allowed(c)) throw AiException(403, "DK Backend की API सिर्फ़ Boss के लिए है")
        val idx = msgs.indexOfLast { it.first == "user" }
        val hist = msgs.filterIndexed { i, _ -> i != idx }.map { (r, t) -> Turn(if (r == "user") "user" else "model", t) }
        val ai = BackendAiClient(c.applicationContext, AiRouter.Task.CODER, providerOf(id), model, pinned = true)
        return ai.complete(system, hist, msgs.getOrNull(idx)?.second.orEmpty(), null).ifBlank { throw AiException(0, "khali jawab") }
    }
}
