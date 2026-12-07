package com.dk.assistant.dkai.core

import android.content.Context

/**
 * 7 दिसंबर 2026: Energy Core के रंग का चुनाव (dk_prefs). रंग खुद "मेरे रंग" ([com.dk.assistant.dkai.OrbLook]) से -
 * वही picker, कोई नया नहीं. बदलाव shader uniform से तुरंत (कोई तस्वीर दोबारा नहीं बनती).
 */
object EnergyPrefs {
    private fun sp(c: Context) = c.getSharedPreferences("dk_prefs", Context.MODE_PRIVATE)

    fun mode(c: Context): String = EnergyCore.validMode(try { sp(c).getString(EnergyCore.P_MODE, null) } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null })

    fun setMode(c: Context, m: String) { sp(c).edit().putString(EnergyCore.P_MODE, EnergyCore.validMode(m)).apply() }

    fun colors(c: Context): IntArray = EnergyCore.colors(mode(c), com.dk.assistant.dkai.OrbLook.colors(c))

    /** होम: बदला = फिर से रंग भेजो */
    fun sig(c: Context): String = mode(c) + ":" + colors(c).joinToString(",")
}
