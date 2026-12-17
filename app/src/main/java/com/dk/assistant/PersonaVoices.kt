package com.dk.assistant

import android.content.Context

/**
 * 17 दिसंबर 2026 (मालिक, MASTER PROMPT मॉड्यूल 1): "Setting में Voice & Persona हिस्सा - पाँचों किरदारों की आवाज़ अलग-अलग
 * सुनकर (preview) बदल सकें".
 *
 * हर किरदार की अपनी Gemini आवाज़ (Live + Gemini TTS में वही नाम चलता है):
 *  - DK = पुरानी जगह ("gemini_voice", [Prefs.geminiVoice]) - वही सेटिंग, बस यहाँ से भी बदलती है
 *  - JARVIS = पुरानी जगह ([JarvisMode.voice] / [JarvisMode.setVoice])
 *  - FRIDAY / VENOM / ULTRON = नई key "persona_voice_<नाम>"; खाली = पुरानी तय आवाज़ (Kore / Fenrir / Orus) - पहले जैसा
 * कोई नई API / पैसा नहीं - Gemini की अपनी मुफ़्त आवाज़ें. Pure हिस्सा ([key], [defaultOf], [clean], [all]) JVM test में.
 */
object PersonaVoices {
    const val PREFIX = "persona_voice_"

    /** सारी Gemini आवाज़ें (महिला पहले) - [VoiceCatalog] वाली ही */
    val all: List<String> get() = VoiceCatalog.GEMINI_FEMALE + VoiceCatalog.GEMINI_MALE

    fun key(p: PersonaType): String = PREFIX + p.name.lowercase()

    /** पुरानी तय आवाज़ (कुछ न चुना हो तो) */
    fun defaultOf(p: PersonaType): String = when (p) {
        PersonaType.DK -> SpeakingStyle.VOICE
        PersonaType.FRIDAY -> AssistantPersona.FRIDAY_VOICE
        PersonaType.VENOM -> AssistantPersona.VENOM_VOICE
        PersonaType.ULTRON -> AssistantPersona.ULTRON_VOICE
        PersonaType.JARVIS -> JarvisMode.DEFAULT_VOICE
    }

    /** चुनी आवाज़ Gemini की सूची में हो तो वही, वरना [def] */
    fun clean(v: String?, def: String): String = v?.trim()?.takeIf { it.isNotEmpty() && it in all } ?: def

    /** FRIDAY / VENOM / ULTRON की चुनी आवाज़ ([AssistantPersona.voice] यही पढ़ता है) */
    fun override(c: Context, p: PersonaType): String = clean(Prefs.str(c, key(p), ""), defaultOf(p))

    fun get(c: Context, p: PersonaType): String = when (p) {
        PersonaType.DK -> clean(Prefs.str(c, "gemini_voice", ""), defaultOf(p))
        PersonaType.JARVIS -> JarvisMode.voice(c)
        else -> override(c, p)
    }

    fun set(c: Context, p: PersonaType, v: String) {
        val clean = clean(v, defaultOf(p))
        when (p) {
            PersonaType.DK -> Prefs.edit(c) { putString("gemini_voice", clean) }
            PersonaType.JARVIS -> JarvisMode.setVoice(c, clean)
            else -> Prefs.edit(c) { putString(key(p), clean) }
        }
        com.dk.assistant.voice.engine.VoiceEngines.liveChanged()
        DKLog.d("${p.displayName} की आवाज़: $clean")
    }

    /** हर किरदार की अपनी पहचान वाली छोटी लाइन - सुनकर देखने (preview) के लिए */
    fun sample(p: PersonaType): String = when (p) {
        PersonaType.DK -> "नमस्ते बॉस, मैं डीके हूँ। बताइए आज क्या करना है?"
        PersonaType.FRIDAY -> "गुड मॉर्निंग, आपका शेड्यूल रेडी है। शुरू करें?"
        PersonaType.VENOM -> "हम वेनम हैं... बोलो इंसान!"
        PersonaType.JARVIS -> "सिस्टम्स ऑनलाइन, सर। मैं हाज़िर हूँ, बताइए क्या काम है?"
        PersonaType.ULTRON -> "मैं अल्ट्रॉन हूँ भाई, चल बता आज क्या सीन है?"
    }
}
