package com.dk.assistant.dkai.core

/**
 * 29 नवंबर 2026 (मालिक: "3D Core बहुत लैग कर रहा है... ये सारे ऑप्शन (रन स्लो, ऑटोमैटिक, कणों की संख्या, आकार, रफ़्तार,
 * रंग, चमक, हलचल का ज़ोर) सेटिंग से पूरे हटा दो"): अब Core की कोई सेटिंग नहीं - हमेशा एक ही हल्का, तय रूप.
 * क्वालिटी फ़ोन का GPU देखकर अपने-आप ([CoreQuality.detect]) और धीमा हो तो अपने-आप नीचे ([CoreQuality.Governor]).
 * पुराने slider वाले pref अब पढ़े ही नहीं जाते. [Values] pure है - JVM test.
 */
object CoreSettings {
    /** सारे मान (100 = सामान्य) - तय, बदलते नहीं */
    data class Values(
        val quality: String = CoreQuality.AUTO, val count: Int = 100, val size: Int = 100, val rot: Int = 100, val ring: Int = 100,
        val glow: Int = 100, val bright: Int = 100, val intensity: Int = 100, val adaptive: Boolean = true,
    ) {
        fun k(v: Int): Float = v / 100f
        /** pure: क्वालिटी से असली कण (कम से कम [MIN_PARTICLES], ज़्यादा से ज़्यादा [MAX_PARTICLES]) */
        fun particles(q: CoreQuality): Int = (q.particles * count / 100).coerceIn(MIN_PARTICLES, MAX_PARTICLES)
        fun ringPoints(q: CoreQuality): Int = (q.ringPoints * count / 100).coerceIn(60, 400)
        /** pure: AUTO = GPU वाली, नहीं = वही जो दी */
        fun pick(detected: CoreQuality): CoreQuality = CoreQuality.byKey(quality) ?: detected
    }

    /** हमेशा यही (कोई Settings नहीं) */
    val FIXED = Values()

    const val MIN_PARTICLES = 600
    const val MAX_PARTICLES = 5_000
}
