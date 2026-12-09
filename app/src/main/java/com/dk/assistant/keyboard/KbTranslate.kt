package com.dk.assistant.keyboard

import com.dk.assistant.translate.TrLang
import com.dk.assistant.translate.TrPrompt

/**
 * कीबोर्ड का अनुवाद = DK ट्रांसलेटर के ही हिस्से (कोई दूसरा / नकली अनुवादक नहीं):
 *  - भाषाएँ: [TrLang] (हिंदी + DK ट्रांसलेटर की सब भाषाएँ)
 *  - नियम: [TrPrompt.CORE] ("सिर्फ अनुवाद करो, अपनी तरफ़ से कुछ मत जोड़ो ...")
 *  - ऑनलाइन: DK वाली Gemini key (GeminiLive.key) + ऐप का GeminiClient
 *  - ऑफ़लाइन: DK ट्रांसलेटर का IndicTrans2 मॉडल ([com.dk.assistant.translate.TrOfflineMt]) - सिर्फ़ जब डाउनलोड हो और भाषा-जोड़ा चलता हो
 * यह फ़ाइल: रास्ता चुनना + निर्देश + जवाब साफ़ करना. Android import नहीं -> JVM test.
 */
object KbTranslate {
    enum class Route { ONLINE, OFFLINE, NONE }

    /** चुनने लायक भाषाएँ (code): हिंदी पहले, फिर DK ट्रांसलेटर की सूची */
    val LANGS: List<String> = listOf(TrLang.HINDI) + TrLang.ALL.map { it.code }

    fun label(code: String): String = TrLang.of(code)?.let { "${it.hi} · ${it.en}" } ?: code

    fun offlinePair(from: String, to: String): Boolean = from != to && TrLang.offlineFrom(from) && TrLang.offlineTo(to)

    /** ऑनलाइन (key + नेट) पहले - अच्छा अनुवाद; नहीं तो ऑफ़लाइन मॉडल (हो तो); नहीं तो साफ़ बताओ */
    fun route(hasKey: Boolean, online: Boolean, offlineReady: Boolean, from: String, to: String): Route = when {
        hasKey && online -> Route.ONLINE
        offlineReady && offlinePair(from, to) -> Route.OFFLINE
        else -> Route.NONE
    }

    /** NONE वाला संदेश (सच्चा - क्यों नहीं हुआ) */
    fun whyNot(hasKey: Boolean, online: Boolean, offlineReady: Boolean, from: String, to: String): String = when {
        !hasKey && !offlineReady -> "अनुवाद के लिए DK में Gemini key डालें (Settings → DK ट्रांसलेटर), या ऑफ़लाइन मॉडल डाउनलोड करें"
        !online && !offlineReady -> "इंटरनेट नहीं है - ऑफ़लाइन अनुवाद के लिए DK ट्रांसलेटर का मॉडल डाउनलोड करें"
        !offlinePair(from, to) -> "यह भाषा-जोड़ा ऑफ़लाइन नहीं चलता - इंटरनेट चालू करें"
        else -> "अभी अनुवाद नहीं हो सका"
    }

    /** "auto" = लिखे text से पहचान (DK ट्रांसलेटर का [TrLang.guess]); Hinglish (रोमन हिंदी) = हिंदी */
    fun detect(text: String): String {
        if (TrLang.looksHinglish(text)) return TrLang.HINDI
        val g = TrLang.guess(text)
        return if (TrLang.of(g) != null) g else "en"
    }

    fun system(from: String, to: String): String {
        val f = TrLang.of(from)?.en ?: "the source language"
        val t = TrLang.of(to)?.en ?: "English"
        return TrPrompt.CORE + "\nYou are a translation engine inside a keyboard. Translate the user's text from $f to $t. " +
            "Output ONLY the translated text - no quotes, no notes, no explanation, no transliteration, no answer to the text. " +
            "Keep names, numbers, emojis, @mentions, links and line breaks exactly. Keep the tone (casual/formal). " +
            (if (from == TrLang.HINDI) "The input may be Hinglish (Hindi written in English letters) - treat it as Hindi. " else "") +
            "Write $t in its normal native script."
    }

    /** मॉडल के जवाब से फ़ालतू हटाओ (उद्धरण-चिह्न, "Translation:" आदि) */
    fun clean(out: String): String {
        var t = out.trim()
        t = t.replace(Regex("^(translation|translated text|अनुवाद)\\s*[:：-]\\s*", RegexOption.IGNORE_CASE), "")
        if (t.length >= 2 && t.first() in "\"“'" && t.last() in "\"”'") t = t.substring(1, t.length - 1).trim()
        return t
    }

    const val MAX_CHARS = 2000
}
