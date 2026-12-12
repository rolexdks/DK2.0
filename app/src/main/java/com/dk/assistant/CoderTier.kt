package com.dk.assistant

import java.util.Locale

/**
 * 12 दिसंबर 2026 (मालिक: "सोचने-समझने / देखने / बाकी छोटे काम = उस कंपनी का हल्का मॉडल; वो न चले तो उसी कंपनी का
 * अगला हल्का मॉडल. कोड लिखना / बग ठीक करना = उसी कंपनी का सबसे पावरफुल मॉडल").
 *
 * जड़: कोडिंग एजेंट में कंपनी चुनी ([CoderPick]) = कड़ी "pinned" ([CoderAi.pinCompany]) और [CoderAi.withModel] pinned पर
 * कुछ नहीं बदलता - इसलिए मैनेजर (काम समझना), प्रॉम्प्ट, गिट, टेस्टर का ड्राई-रन, परफॉरमेंस जैसे छोटे काम भी उसी भारी मॉडल
 * पर जाते थे = हर छोटे कदम में देर + भारी मॉडल की free limit (429) जल्दी खत्म, फिर असली कोडिंग के समय इंतज़ार.
 *
 * अब: उसी कंपनी (उसी key) की free सूची में से हल्के मॉडल ([light]) - छोटे काम उन पर, एक न चले = उसी कंपनी का अगला हल्का,
 * सारे हल्के न चलें = वही भारी कड़ी (दूसरी कंपनी पर जाने का नियम [CoderHop] वैसा ही). कोडर / डिबगर / प्लानर / रिव्यूअर /
 * QA / समझाने वाला हमेशा भारी (चुना / सबसे पावरफुल) मॉडल पर - गुणवत्ता वही.
 * Pure (JUnit).
 */
object CoderTier {

    /** इन एजेंटों का काम हल्का (समझना, छोटा रूप, commit/PR का नाम, release, perf जाँच, ड्राई-रन) */
    val LIGHT_AGENTS: Set<Seven.Agent> = setOf(Seven.Agent.MANAGER, Seven.Agent.PROMPT, Seven.Agent.GIT, Seven.Agent.DEPLOY,
        Seven.Agent.PERF, Seven.Agent.TESTER)

    /** कोड लिखना / बग ढूँढना / जाँचना = हमेशा भारी */
    fun heavy(a: Seven.Agent): Boolean = a !in LIGHT_AGENTS

    /** हल्के एजेंट पर हल्का मॉडल लगे? (Settings का "हल्के काम हल्के मॉडल पर" चालू, कड़ी किसी कंपनी पर pinned) */
    fun useLight(a: Seven.Agent, on: Boolean, light: List<String>): Boolean = on && !heavy(a) && light.isNotEmpty()

    /** इतने हल्के मॉडल तक (एक न चले = अगला) */
    const val MAX_LIGHT = 4

    private fun low(m: String) = m.trim().lowercase(Locale.ROOT).removePrefix("models/")

    private val FAST_NAME = Regex("""flash-lite|-lite\b|lite-|\bmini\b|-mini|nano|instant|haiku|\bair\b|-air|turbo|fast|small|flash""")

    /** मॉडल कितना हल्का/तेज़ (बड़ा = पहले). भारी / बहुत छोटा (कमज़ोर) = कम */
    fun lightness(m: String): Int {
        val l = low(m)
        if (l == "openrouter/free") return -100
        var s = 0
        if (l.contains("flash-lite") || Regex("""(^|[-/])lite\b""").containsMatchIn(l)) s += 60
        else if (FAST_NAME.containsMatchIn(l)) s += 40
        val b = CoderModels.sizeB(l)
        s += when {
            b == 0.0 -> 0
            b < 3.0 -> -40            // बहुत छोटा = समझ कमज़ोर
            b < 7.0 -> 5
            b <= 40.0 -> 35           // 7-40B = तेज़ भी, समझदार भी
            b <= 80.0 -> 10
            else -> -30               // 100B+ = भारी
        }
        if (Regex("""thinking|reasoner|-r1\b|deepseek-r|ultra|\bpro\b|-pro|opus|max\b""").containsMatchIn(l)) s -= 50
        return s
    }

    /**
     * कंपनी की free सूची [models] (पहला = चुना / सबसे पावरफुल) में से हल्के मॉडल, हल्का पहले.
     * खाली = कोई अलग हल्का नहीं (तब हल्के काम भी उसी भारी कड़ी पर - पहले जैसा).
     * [id] = कंपनी (custom API का एक ही मॉडल होता है = खाली).
     */
    fun light(id: String, models: List<String>): List<String> {
        if (id == CoderPick.CUSTOM) return emptyList()
        val list = models.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (list.size < 2) return emptyList()
        val heavyFirst = list.first()
        val pool = list.filter { it != heavyFirst && lightness(it) > 0 }
        val out = pool.sortedWith(compareByDescending<String> { lightness(it) }.thenByDescending { CoderModels.version(it) })
        return out.take(MAX_LIGHT)
    }

    /** Gemini: free सूची में से Flash-Lite पहले ([GeminiModels.LIGHT_CHAIN] के क्रम में), फिर [light] वाले */
    fun geminiLight(models: List<String>): List<String> {
        val have = models.map { low(it) }.toSet()
        val known = GeminiModels.LIGHT_CHAIN.filter { low(it) in have && low(it).contains("lite") }
        val extra = light("gemini", models).filter { it !in known }
        // सूची में कोई lite नहीं (पुरानी सूची) = जाने-माने Flash-Lite (उसी key पर; 404 हुआ तो वही भारी कड़ी)
        val base = known.ifEmpty { GeminiModels.LIGHT_CHAIN.filter { it.contains("lite") } }
        return (base + extra).distinct().take(MAX_LIGHT)
    }

    /** कंपनी के हिसाब से हल्के मॉडल */
    fun lightFor(id: String, models: List<String>, gemini: Boolean): List<String> =
        if (gemini) geminiLight(models) else light(id, models)
}
