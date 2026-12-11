package com.dk.assistant.dk2kb

import android.content.Context
import android.content.SharedPreferences

/**
 * 11 दिसंबर 2026: DK कीबोर्ड 2 और "थीम" की अपनी सेटिंग - अलग फ़ाइल (dk_kb2), DK कीबोर्ड 1 की dk_tw को नहीं छूती.
 * [theme] = 1 (DK कीबोर्ड 1, डिफ़ॉल्ट - पहले जैसा) या 2 (DK कीबोर्ड 2).
 */
object Dk2Prefs {
    const val FILE = "dk_kb2"
    const val THEME = "theme"
    const val SOUND = "sound"
    const val HAPTIC = "haptic"
    const val SCALE = "scale"
    const val WIDTH = "width"
    const val LANG = "lang"

    const val KB1 = 1
    const val KB2 = 2

    const val SCALE_MIN = 0.75f
    const val SCALE_MAX = 1.30f
    const val WIDTH_MIN = 0.70f

    fun p(c: Context): SharedPreferences = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun theme(c: Context): Int = p(c).getInt(THEME, KB1).let { if (it == KB2) KB2 else KB1 }
    /** commit = तुरंत डिस्क पर (कीबोर्ड उसी process में अगली बार भी वही खुले) */
    fun setTheme(c: Context, t: Int) { p(c).edit().putInt(THEME, t).commit() }

    fun sound(c: Context) = p(c).getBoolean(SOUND, true)
    fun setSound(c: Context, v: Boolean) = p(c).edit().putBoolean(SOUND, v).apply()
    fun haptic(c: Context) = p(c).getBoolean(HAPTIC, true)
    fun setHaptic(c: Context, v: Boolean) = p(c).edit().putBoolean(HAPTIC, v).apply()

    fun scale(c: Context) = p(c).getFloat(SCALE, 0.92f).coerceIn(SCALE_MIN, SCALE_MAX)
    fun width(c: Context) = p(c).getFloat(WIDTH, 1f).coerceIn(WIDTH_MIN, 1f)
    fun setSize(c: Context, scale: Float, width: Float) =
        p(c).edit().putFloat(SCALE, scale.coerceIn(SCALE_MIN, SCALE_MAX)).putFloat(WIDTH, width.coerceIn(WIDTH_MIN, 1f)).apply()

    fun lang(c: Context) = K2Lang.of(p(c).getString(LANG, null))
    fun setLang(c: Context, l: K2Lang) = p(c).edit().putString(LANG, l.id).apply()
}
