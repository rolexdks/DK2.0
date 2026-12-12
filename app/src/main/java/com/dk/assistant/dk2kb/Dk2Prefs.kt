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
    const val KB1 = 1
    const val KB2 = 2

    fun p(c: Context): SharedPreferences = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun theme(c: Context): Int = p(c).getInt(THEME, KB1).let { if (it == KB2) KB2 else KB1 }
    /** commit = तुरंत डिस्क पर (कीबोर्ड उसी process में अगली बार भी वही खुले) */
    fun setTheme(c: Context, t: Int) { p(c).edit().putInt(THEME, t).commit() }
}
