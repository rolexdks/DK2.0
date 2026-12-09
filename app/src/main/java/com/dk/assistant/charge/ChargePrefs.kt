package com.dk.assistant.charge

import android.content.Context

/** 9 दिसंबर 2026: DK चार्जिंग एनिमेशन की सेटिंग - सिर्फ़ फ़ोन में (SharedPreferences), कोई लॉगिन / इंटरनेट नहीं */
object ChargePrefs {
    private const val FILE = "dk_charge"
    const val K_ON = "on"
    const val K_THEME = "theme"
    const val K_LEVEL = "level"
    const val K_SHOW_SEC = "show_sec"
    const val K_IN_USE = "in_use"

    /** तीव्रता: 0 = कम, 1 = मध्यम, 2 = ज़्यादा */
    const val DEF_LEVEL = 1
    /** 0 = चार्जर लगे रहने तक स्क्रीन जगी (मालिक, 9 दिसंबर 2026: "जब तक चार्जिंग लगी, तब तक दिखती रहे") */
    const val DEF_SHOW_SEC = 0
    val SHOW_SECS = listOf(0, 15, 30, 60, 120)

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** default बंद: अपडेट के बाद बिना पूछे पूरी-स्क्रीन न खुले - Settings में एक बार चालू करें */
    fun on(c: Context) = p(c).getBoolean(K_ON, false)
    fun theme(c: Context) = ChargeThemes.byId(p(c).getString(K_THEME, ChargeThemes.DEFAULT_ID) ?: ChargeThemes.DEFAULT_ID).id
    fun level(c: Context) = p(c).getInt(K_LEVEL, DEF_LEVEL).coerceIn(0, 2)
    fun showSec(c: Context) = p(c).getInt(K_SHOW_SEC, DEF_SHOW_SEC).let { if (it in SHOW_SECS) it else DEF_SHOW_SEC }
    /** फ़ोन खुला (इस्तेमाल में) हो तब भी दिखाओ? default नहीं - सिर्फ़ स्क्रीन बंद / लॉक पर */
    fun inUse(c: Context) = p(c).getBoolean(K_IN_USE, false)

    fun setOn(c: Context, v: Boolean) = p(c).edit().putBoolean(K_ON, v).apply()
    fun setTheme(c: Context, id: String) = p(c).edit().putString(K_THEME, ChargeThemes.byId(id).id).apply()
    fun setLevel(c: Context, v: Int) = p(c).edit().putInt(K_LEVEL, v.coerceIn(0, 2)).apply()
    fun setShowSec(c: Context, v: Int) = p(c).edit().putInt(K_SHOW_SEC, v).apply()
    fun setInUse(c: Context, v: Boolean) = p(c).edit().putBoolean(K_IN_USE, v).apply()

    /** "डिफ़ॉल्ट पर लौटाओ" - थीम / तीव्रता / समय / इस्तेमाल-में; चालू-बंद वैसा ही रहे */
    fun restoreDefaults(c: Context) = p(c).edit().remove(K_THEME).remove(K_LEVEL).remove(K_SHOW_SEC).remove(K_IN_USE).apply()
}
