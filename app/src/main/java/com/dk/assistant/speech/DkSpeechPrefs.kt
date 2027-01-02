package com.dk.assistant.speech

import android.content.Context
import com.dk.assistant.Prefs

/** DK आवाज़ की सेटिंग: चालू (डिफ़ॉल्ट हाँ) + भाषा (डिफ़ॉल्ट हिंदी + English), याद रहती है */
object DkSpeechPrefs {
    const val PREF_ON = "dk_speech_on"
    const val PREF_LANG = "dk_speech_lang"
    const val DEFAULT_ON = true

    fun on(c: Context): Boolean = Prefs.bool(c, PREF_ON, DEFAULT_ON)
    fun setOn(c: Context, v: Boolean) = Prefs.edit(c) { putBoolean(PREF_ON, v) }
    fun lang(c: Context): DkSpeechLang = DkSpeechLang.of(Prefs.str(c, PREF_LANG, DkSpeechLang.DEFAULT.id))
    fun setLang(c: Context, l: DkSpeechLang) = Prefs.edit(c) { putString(PREF_LANG, l.id) }
    /** एक टैप = अगली भाषा (याद भी) */
    fun cycle(c: Context): DkSpeechLang = lang(c).next().also { setLang(c, it) }
}
