package com.dk.assistant.dkai

import com.dk.assistant.PersonaType

/**
 * 14 दिसंबर 2026 (मालिक, "Dynamic Multi-Agent Home Orb"): हर किरदार का अपना orb - रंग + बनावट + धड़कन.
 * [DynamicAgentOrb] इसी से बनाता है. रंग मालिक के लिखे (hex) बिल्कुल वही.
 */
enum class OrbStyle {
    /** DK: बहता प्लाज़्मा गोला, शांत साँस, बोलते समय धीमी लहरें */
    PLASMA,
    /** Friday: तेज़ घूमते होलोग्राफ़िक छल्ले, बीच में तीखा चमकता core */
    RINGS,
    /** Venom: काला core, बैंगनी नसें, बेचैन किनारा + symbiote तंतु, भारी धीमी धड़कन */
    TENDRILS,
    /** Jarvis: Arc-Reactor जैसे HUD छल्ले (उल्टी दिशा में), बारीक निशान, तकनीकी waveform */
    HUD,
    /** Ultron: लाल core से बिजली के नुकीले चाप, हल्की glitch / टिमटिमाहट */
    ARCS,
}

data class OrbThemeConfig(
    val agent: PersonaType,
    val style: OrbStyle,
    /** मुख्य रंग (ARGB) */
    val primary: Int,
    /** दूसरा रंग (Venom / Ultron में यही core का गहरा रंग) */
    val secondary: Int,
    /** घूमने की रफ़्तार (चक्कर / सेकंड) */
    val spin: Float,
    /** धड़कन (Hz) - शांत हालत में */
    val pulseHz: Float,
    /** आवाज़ पर कितना फूले (0..1) */
    val react: Float,
) {
    companion object {
        /** किरदार बदलने पर पुराना orb घुले + नया उभरे - इतने ms में (मालिक: "~500ms") */
        const val MORPH_MS = 500L

        val DK = OrbThemeConfig(PersonaType.DK, OrbStyle.PLASMA, 0xFF00D2FF.toInt(), 0xFF0055FF.toInt(), 0.06f, 0.22f, 0.16f)
        val FRIDAY = OrbThemeConfig(PersonaType.FRIDAY, OrbStyle.RINGS, 0xFF00FF9D.toInt(), 0xFF00B8D4.toInt(), 0.55f, 0.9f, 0.12f)
        val VENOM = OrbThemeConfig(PersonaType.VENOM, OrbStyle.TENDRILS, 0xFF7B00FF.toInt(), 0xFF0A0014.toInt(), 0.04f, 0.14f, 0.16f)
        val JARVIS = OrbThemeConfig(PersonaType.JARVIS, OrbStyle.HUD, 0xFFFF9900.toInt(), 0xFFFFD700.toInt(), 0.12f, 0.5f, 0.1f)
        val ULTRON = OrbThemeConfig(PersonaType.ULTRON, OrbStyle.ARCS, 0xFFFF002B.toInt(), 0xFF1A0005.toInt(), 0.2f, 1.4f, 0.2f)

        val ALL = listOf(DK, FRIDAY, VENOM, JARVIS, ULTRON)

        fun of(p: PersonaType): OrbThemeConfig = when (p) {
            PersonaType.DK -> DK
            PersonaType.FRIDAY -> FRIDAY
            PersonaType.VENOM -> VENOM
            PersonaType.JARVIS -> JARVIS
            PersonaType.ULTRON -> ULTRON
        }
    }
}
