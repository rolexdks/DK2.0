package com.dk.assistant.dkai.core

import android.content.Context

/**
 * Settings › ओर्ब और चेहरा › "DK Core (3D कण)" (और दिखावट › DKAI का orb के नीचे भी वही कार्ड) - सब "dk_prefs" में.
 * हर मान % में (100 = शुरुआती). [Values] pure है - JVM test.
 */
object CoreSettings {
    const val P_QUALITY = "core_quality"
    const val P_COUNT = "core_count"
    const val P_SIZE = "core_size"
    const val P_ROT = "core_rot"
    const val P_RING = "core_ring"
    const val P_GLOW = "core_glow"
    const val P_BRIGHT = "core_bright"
    const val P_INTENSITY = "core_intensity"
    const val P_ADAPT = "core_adapt"

    /** (pref, नाम, कम से कम, ज़्यादा से ज़्यादा) - Settings के slider इसी सूची से */
    val SLIDERS: List<Slider> = listOf(
        Slider(P_COUNT, "कणों की संख्या", 40, 160),
        Slider(P_SIZE, "कणों का आकार", 50, 200),
        Slider(P_ROT, "घूमने की रफ़्तार", 0, 200),
        Slider(P_RING, "छल्लों की रफ़्तार", 0, 200),
        Slider(P_GLOW, "चमक (glow)", 0, 200),
        Slider(P_BRIGHT, "रोशनी (brightness)", 30, 150),
        Slider(P_INTENSITY, "हलचल का ज़ोर", 0, 200),
    )

    data class Slider(val pref: String, val title: String, val min: Int, val max: Int) {
        fun clamp(v: Int): Int = v.coerceIn(min, max)
    }

    /** सारे मान (0..2 जैसे गुणा) - renderer हर ~0.5 सेकंड पढ़ता है, हर frame नहीं */
    data class Values(
        val quality: String = CoreQuality.AUTO, val count: Int = 100, val size: Int = 100, val rot: Int = 100, val ring: Int = 100,
        val glow: Int = 100, val bright: Int = 100, val intensity: Int = 100, val adaptive: Boolean = true,
    ) {
        fun k(v: Int): Float = v / 100f
        /** pure: चुनी / GPU वाली क्वालिटी और "कणों की संख्या" % से असली कण (कम से कम 600, ज़्यादा से ज़्यादा 20,000) */
        fun particles(q: CoreQuality): Int = (q.particles * count / 100).coerceIn(MIN_PARTICLES, MAX_PARTICLES)
        fun ringPoints(q: CoreQuality): Int = (q.ringPoints * count / 100).coerceIn(80, 800)
        /** pure: AUTO = GPU वाली, नहीं = वही जो चुनी */
        fun pick(detected: CoreQuality): CoreQuality = CoreQuality.byKey(quality) ?: detected
    }

    const val MIN_PARTICLES = 600
    const val MAX_PARTICLES = 20_000

    private fun prefs(c: Context) = c.getSharedPreferences("dk_prefs", Context.MODE_PRIVATE)

    fun load(c: Context): Values = try {
        val p = prefs(c)
        fun i(k: String) = SLIDERS.first { it.pref == k }.clamp(p.getInt(k, 100))
        Values(p.getString(P_QUALITY, CoreQuality.AUTO) ?: CoreQuality.AUTO, i(P_COUNT), i(P_SIZE), i(P_ROT), i(P_RING), i(P_GLOW),
            i(P_BRIGHT), i(P_INTENSITY), p.getBoolean(P_ADAPT, true))
    } catch (e: Exception) { com.dk.assistant.DKLog.caught("CoreSettings.load", e); Values() }

    fun setInt(c: Context, k: String, v: Int) {
        val s = SLIDERS.firstOrNull { it.pref == k } ?: return
        prefs(c).edit().putInt(k, s.clamp(v)).apply(); version++
    }
    fun setQuality(c: Context, k: String) {
        val v = if (k == CoreQuality.AUTO || CoreQuality.byKey(k) != null) k else CoreQuality.AUTO
        prefs(c).edit().putString(P_QUALITY, v).apply(); version++
    }
    fun setAdaptive(c: Context, on: Boolean) { prefs(c).edit().putBoolean(P_ADAPT, on).apply(); version++ }
    fun reset(c: Context) {
        prefs(c).edit().apply { (SLIDERS.map { it.pref } + P_QUALITY + P_ADAPT).forEach { remove(it) } }.apply(); version++
    }

    /** बदलाव गिनती - चलता Core बदलते ही नया पढ़े */
    @Volatile var version = 0; private set
}
