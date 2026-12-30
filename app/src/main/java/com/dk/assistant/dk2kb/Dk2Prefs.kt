package com.dk.assistant.dk2kb

import android.content.Context
import android.content.SharedPreferences

/**
 * 11 दिसंबर 2026: DK कीबोर्ड 2 और "थीम" की अपनी सेटिंग - अलग फ़ाइल (dk_kb2), DK कीबोर्ड 1 की dk_tw को नहीं छूती.
 * 12 दिसंबर 2026 (मालिक: "DK कीबोर्ड 1 हटाओ, सिर्फ़ DK कीबोर्ड 2 रहे, थीम बदलने का विकल्प हटे"):
 * [theme] हमेशा 2 (DK कीबोर्ड 2). सिर्फ़ Android 8 (API 26-27) पर, जहाँ KB2 चल ही नहीं सकता, सेवा का अपना view बचता है.
 * साथ में KB2 की अपनी सेटिंग (⚙ लंबा दबाने वाला पैनल): अक्षर का साइज़, ऊँचाई, आवाज़, कंपन, भूत की रफ़्तार.
 */
object Dk2Prefs {
    const val FILE = "dk_kb2"
    const val THEME = "theme"
    const val KB1 = 1
    const val KB2 = 2

    fun p(c: Context): SharedPreferences = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Suppress("UNUSED_PARAMETER")
    fun theme(c: Context): Int = KB2  // 17 दिसंबर 2026: KB1 पूरा हटा - हर Android पर KB2
    /** पुरानी सहेजी थीम मिटाना - अब चुनने को कुछ नहीं (हमेशा KB2) */
    fun setTheme(c: Context, @Suppress("UNUSED_PARAMETER") t: Int) { p(c).edit().remove(THEME).commit() }

    // ---- ⚙ लंबा दबाने वाला पैनल
    const val LETTER = "letter_pct"
    const val HEIGHT = "height_pct"
    const val SOUND = "sound"
    const val VIBRATE = "vibrate"
    const val GHOST_SPEED = "ghost_cps"
    const val LETTER_MIN = 80; const val LETTER_MAX = 200; const val LETTER_STEP = 10
    const val HEIGHT_MIN = 80; const val HEIGHT_MAX = 120; const val HEIGHT_STEP = 5
    /** 13 दिसंबर 2026 (मालिक: "Keyboard Size Slider 85%-115%"): सिर्फ़ बटन का साइज़ - chassis वही */
    const val KEYS = "key_pct"
    const val KEYS_MIN = com.dk.assistant.dkkb.DkKbLayout.KEYS_MIN
    const val KEYS_MAX = com.dk.assistant.dkkb.DkKbLayout.KEYS_MAX
    const val KEYS_STEP = 5
    /** भूत: धीमा / सामान्य / तेज़ (अक्षर प्रति सेकंड) */
    val GHOST_SPEEDS = intArrayOf(10, 18, 30)

    fun letter(c: Context) = p(c).getInt(LETTER, 100).coerceIn(LETTER_MIN, LETTER_MAX)
    fun height(c: Context) = p(c).getInt(HEIGHT, 100).coerceIn(HEIGHT_MIN, HEIGHT_MAX)
    fun keys(c: Context) = p(c).getInt(KEYS, 100).coerceIn(KEYS_MIN, KEYS_MAX)
    /** 30 दिसंबर 2026: Keyboard Size 100-197% (पूरा कीबोर्ड एक scale से). फ़ोन पर शुरू से 197 (पूरी चौड़ाई), टैबलेट पर 150 */
    const val SIZE = "kb_size_pct"
    fun size(c: Context): Int = p(c).getInt(SIZE, if (c.resources.configuration.smallestScreenWidthDp >= com.dk.assistant.dkkb.DkKbLayout.TABLET_DP) SIZE_TABLET else com.dk.assistant.dkkb.DkKbLayout.SIZE_MAX)
        .coerceIn(com.dk.assistant.dkkb.DkKbLayout.SIZE_MIN, com.dk.assistant.dkkb.DkKbLayout.SIZE_MAX)
    const val SIZE_TABLET = 150
    fun sound(c: Context) = p(c).getBoolean(SOUND, true)
    fun vibrate(c: Context) = p(c).getBoolean(VIBRATE, true)
    fun ghostSpeed(c: Context) = p(c).getInt(GHOST_SPEED, GHOST_SPEEDS[1]).let { v -> GHOST_SPEEDS.firstOrNull { it == v } ?: GHOST_SPEEDS[1] }
    // ---- 14 दिसंबर 2026 (मालिक: "दो परत वाली थीम - Cream / Darkmatter Edition + Match Dark Mode")
    /** बटन की टोपी: [CAP_CREAM] (असली cream) / [CAP_DARKMATTER] (सिर्फ़ गोल बटन काले, अक्षर हल्के; ⌫ लाल) */
    const val KEYCAP = "keycap"
    const val CAP_CREAM = "cream"
    const val CAP_DARKMATTER = "darkmatter"
    /** Match Dark Mode: बंद = chassis + पट्टी cream; चालू = पूरा chassis और सुझाव-पट्टी गहरे (डंडियाँ साफ़ दिखें) */
    const val MATCH_DARK = "match_dark"

    fun keycap(c: Context) = if (p(c).getString(KEYCAP, CAP_CREAM) == CAP_DARKMATTER) CAP_DARKMATTER else CAP_CREAM
    fun darkmatter(c: Context) = keycap(c) == CAP_DARKMATTER
    fun matchDark(c: Context) = p(c).getBoolean(MATCH_DARK, false)
    fun setKeycap(c: Context, v: String) { p(c).edit().putString(KEYCAP, if (v == CAP_DARKMATTER) CAP_DARKMATTER else CAP_CREAM).apply() }

    // ---- 17 दिसंबर 2026 (मालिक: "वाइब्रेशन बढ़ाने का भी ऑप्शन होना चाहिए, जितना बढ़ाना है उतना बढ़ा सके"; "जितना भी कीबोर्ड के फीचर होते हैं, इसमें डालो")
    /** कंपन की ताक़त 10-100% (10-10 करके) */
    const val VIBE = "vibe_pct"
    const val VIBE_MIN = 10; const val VIBE_MAX = 100; const val VIBE_STEP = 10; const val VIBE_DEFAULT = 50
    /** आवाज़ की ताक़त 10-100% */
    const val VOLUME = "volume_pct"
    const val VOLUME_MIN = 10; const val VOLUME_MAX = 100; const val VOLUME_STEP = 10; const val VOLUME_DEFAULT = 70
    /** बटन लंबा दबाओ = ऊपर की पंक्ति में अंक (q=1 ... p=0), बाकी पर चिह्न; बटन के कोने में छोटा संकेत */
    const val LONG_PRESS = "long_press"
    /** Space दो बार = ". " (पूर्ण विराम + space) */
    const val DOUBLE_SPACE = "double_space"

    fun vibe(c: Context) = p(c).getInt(VIBE, VIBE_DEFAULT).coerceIn(VIBE_MIN, VIBE_MAX)
    fun volume(c: Context) = p(c).getInt(VOLUME, VOLUME_DEFAULT).coerceIn(VOLUME_MIN, VOLUME_MAX)
    fun longPress(c: Context) = p(c).getBoolean(LONG_PRESS, true)
    fun doubleSpace(c: Context) = p(c).getBoolean(DOUBLE_SPACE, true)

    fun setInt(c: Context, k: String, v: Int) { p(c).edit().putInt(k, v).apply() }
    fun setBool(c: Context, k: String, v: Boolean) { p(c).edit().putBoolean(k, v).apply() }

    // ---- 29 दिसंबर 2026 (मालिक: "आवाज़ slider, silent mode में आवाज़, Letters / Return / 123 / Delete की अलग आवाज़:
    // Softest, Softer, Soft, Default")
    const val SOFT_LETTERS = "soft_letters"
    const val SOFT_RETURN = "soft_return"
    const val SOFT_NUM = "soft_num"
    const val SOFT_DELETE = "soft_delete"
    /** 0 = Softest ... 3 = Default ([com.dk.assistant.dkkb.DkKbSound.Soft]) */
    const val SOFT_DEFAULT = 3
    val SOFT_KEYS = listOf(SOFT_LETTERS, SOFT_RETURN, SOFT_NUM, SOFT_DELETE)
    /** फ़ोन silent / vibrate पर भी कीबोर्ड की आवाज़ */
    const val SOUND_SILENT = "sound_in_silent"

    fun soft(c: Context, k: String) = p(c).getInt(k, SOFT_DEFAULT).coerceIn(0, SOFT_DEFAULT)
    fun soundInSilent(c: Context) = p(c).getBoolean(SOUND_SILENT, false)
}
