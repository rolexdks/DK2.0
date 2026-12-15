package com.dk.assistant.typewriter

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/**
 * 9 दिसंबर 2026 (मालिक: "Settings में बहुत सारे विकल्प"): DK Typewriter Keyboard की हर सेटिंग - SharedPreferences "dk_tw".
 * अपना शब्दकोश noBackupFilesDir में (cloud backup में नहीं). लिखा हुआ टेक्स्ट कहीं सेव / लॉग नहीं होता.
 * आकार (Resize) हर प्रोफ़ाइल (फ़ोन/टैबलेट x खड़ा/लेटा) के लिए अलग, और चाहें तो हर ऐप के लिए अलग.
 */
object TwPrefs {
    const val FILE = "dk_tw"
    fun p(c: Context): SharedPreferences = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // ---- चालू / बंद
    const val SOUND = "sound"
    const val SUGGEST = "suggest"
    const val AUTOCAP = "autocap"
    const val AUTOCORRECT = "autocorrect"
    const val AUTOPUNCT = "autopunct"
    const val SWIPE = "swipe"
    const val NUMROW = "numrow"
    const val ONE_HAND = "onehand"
    const val SPLIT = "split"
    const val CLIP_HISTORY = "cliphist"
    const val EMOJI = "emoji"
    const val GHOST_SOUND = "ghostsound"
    const val LEARN = "learn"
    const val PER_APP = "perapp"
    const val CAPS_LABELS = "capslabels"
    const val SHOTS = "shots"              // 9 दिसंबर 2026: नया स्क्रीनशॉट = पट्टी में चिप (READ_MEDIA_IMAGES चाहिए)

    // ---- अंक / शब्द
    const val VOLUME = "volume"            // 0..100
    const val SOUND_STYLE = "soundstyle"   // typewriter / soft / none
    const val VIBRATION = "vibration"      // 0..100 (0 = बंद) - पुराना; अब [HAPTIC]
    const val HAPTIC = "haptic"            // off / light / medium / strong (9 दिसंबर 2026)
    const val KEY_SCALE = "keyscale"       // 60..95 (%)
    const val LONG_PRESS = "longpress"     // ms
    const val GHOST_SPEED = "ghostspeed"   // अक्षर / सेकंड
    const val CLIP_CLEAR_MIN = "clipclearmin" // क्लिपबोर्ड अपने-आप साफ़ (मिनट): 15 / 60 / 360 / 1440
    const val THEME = "theme"
    /** 10 दिसंबर 2026 (मालिक: "render जैसा हूबहू"): मोती-सफ़ेद रंग पर असली फ़ोटो-skin */
    const val CUSTOM_BODY = "custombody"
    const val CUSTOM_CAP = "customcap"
    const val CUSTOM_RING = "customring"
    const val FONT = "font"                // serif / serif_bold / mono / sans
    const val MODE = "mode"                // system / light / dark
    const val ONE_HAND_SIDE = "onehandside" // left / right
    const val LANGS = "langs"
    const val LANG = "lang"
    const val EMOJI_RECENT = "emojirecent"
    const val RESIZE_PENDING = "resizepending"
    const val EMAILS = "emails"            // ईमेल-खानों में लिखे ईमेल (सुझाव के लिए, फ़ोन में ही)

    const val STYLE_TYPEWRITER = "typewriter"
    const val STYLE_SOFT = "soft"
    const val STYLE_NONE = "none"

    private val FLAGS = mapOf(
        SOUND to true, SUGGEST to true, AUTOCAP to true, AUTOCORRECT to true, AUTOPUNCT to true, SWIPE to true,
        NUMROW to false, ONE_HAND to false, SPLIT to false, CLIP_HISTORY to true, EMOJI to true, GHOST_SOUND to true,
    )
    private val INTS = mapOf(VOLUME to 70, VIBRATION to 35, KEY_SCALE to 80, LONG_PRESS to 380, GHOST_SPEED to 14, CLIP_CLEAR_MIN to 60)
    /** अपने-आप साफ़ होने के विकल्प (मिनट) */
    val CLIP_CLEAR_CHOICES = listOf(15, 60, 360, 1440)
    private val STRS = mapOf(
        SOUND_STYLE to STYLE_TYPEWRITER, THEME to TwTheme.PEARL, FONT to "serif_bold", MODE to "light", ONE_HAND_SIDE to "right",
        CUSTOM_BODY to "#E9E5DC", CUSTOM_CAP to "#F7F5EF", CUSTOM_RING to "#C9C9C6",
    )

    fun on(c: Context, k: String): Boolean = p(c).getBoolean(k, FLAGS[k] ?: false)
    fun set(c: Context, k: String, v: Boolean) = p(c).edit().putBoolean(k, v).apply()
    fun int(c: Context, k: String): Int = p(c).getInt(k, INTS[k] ?: 0)
    fun set(c: Context, k: String, v: Int) = p(c).edit().putInt(k, v).apply()
    fun str(c: Context, k: String): String = p(c).getString(k, STRS[k] ?: "") ?: (STRS[k] ?: "")
    fun set(c: Context, k: String, v: String) = p(c).edit().putString(k, v).apply()

    /** कंपन की ताक़त. पुरानी सेटिंग में 0 (बंद) चुना था तो बंद ही रहे */
    fun haptic(c: Context): TwHaptic.Level {
        val sp = p(c)
        if (!sp.contains(HAPTIC) && sp.contains(VIBRATION)) return if (sp.getInt(VIBRATION, 35) <= 0) TwHaptic.Level.OFF else TwHaptic.Level.MEDIUM
        return TwHaptic.Level.of(sp.getString(HAPTIC, null))
    }

    fun emails(c: Context): List<String> = p(c).getString(EMAILS, null).orEmpty().split('\n').filter { it.isNotBlank() }
    fun rememberEmail(c: Context, e: String) = set(c, EMAILS, TwEmails.remember(emails(c), e).joinToString("\n"))

    fun langs(c: Context): List<TwLang> = TwLang.parse(p(c).getString(LANGS, null))
    fun setLangs(c: Context, l: List<TwLang>) = set(c, LANGS, TwLang.join(l.ifEmpty { listOf(TwLang.EN) }))
    fun lang(c: Context): TwLang = TwLang.of(p(c).getString(LANG, null))?.takeIf { it in langs(c) } ?: langs(c).first()
    fun setLang(c: Context, l: TwLang) = set(c, LANG, l.id)

    fun theme(c: Context, nightUi: Boolean): TwTheme {
        val id = str(c, THEME)
        val base = if (id == TwTheme.CUSTOM) {
            TwTheme.custom(TwTheme.color(str(c, CUSTOM_BODY)) ?: 0xFFE9E5DC.toInt(), TwTheme.color(str(c, CUSTOM_CAP)) ?: 0xFFF7F5EF.toInt(),
                TwTheme.color(str(c, CUSTOM_RING)) ?: 0xFFC9C9C6.toInt())
        } else TwTheme.preset(id)
        val dark = when (str(c, MODE)) { "dark" -> true; "system" -> nightUi; else -> false }
        return if (dark && id != TwTheme.BLACK) base.dark() else base
    }

    // ---- आकार
    private fun sizeKey(profile: String, app: String?) = "size_" + profile + (if (app.isNullOrEmpty()) "" else "@$app")

    fun size(c: Context, profile: String, app: String?): TwSize? {
        if (on(c, PER_APP) && !app.isNullOrEmpty()) TwSize.parse(p(c).getString(sizeKey(profile, app), null))?.let { return it }
        return TwSize.parse(p(c).getString(sizeKey(profile, null), null))
    }

    fun setSize(c: Context, profile: String, app: String?, s: TwSize) {
        p(c).edit().putString(sizeKey(profile, if (on(c, PER_APP)) app else null), s.save()).apply()
    }

    /** Reset: इस प्रोफ़ाइल (और इस ऐप) का आकार हटाओ = डिफ़ॉल्ट */
    fun clearSize(c: Context, profile: String, app: String?) {
        val e = p(c).edit().remove(sizeKey(profile, null))
        if (!app.isNullOrEmpty()) e.remove(sizeKey(profile, app))
        e.apply()
    }

    fun dictFile(c: Context): File = File(c.noBackupFilesDir, "tw_user_dict.tsv")

    fun loadDict(c: Context, k: TwPredict) {
        val f = dictFile(c)
        if (f.exists()) runCatching { k.import(f.readText()) }
    }

    fun saveDict(c: Context, k: TwPredict) {
        runCatching {
            val f = dictFile(c)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(k.export())
            tmp.renameTo(f)
        }
    }

    /** सब डिफ़ॉल्ट (सीखे शब्द भी) */
    fun reset(c: Context) {
        p(c).edit().clear().apply()
        dictFile(c).delete()
    }

    private fun asset(c: Context, name: String): List<String> =
        runCatching { c.assets.open("kb/$name").bufferedReader().use { TwPredict.parseList(it.readText()) } }.getOrDefault(emptyList())

    /** रोमन Hinglish के आम शब्द (assets/kb/hinglish_words.txt) */
    fun hinglishWords(c: Context): List<String> = asset(c, "hinglish_words.txt")

    /** 15 दिसंबर 2026: पहले से भरे अगले-शब्द (assets/kb/next_words.txt) का कच्चा लिखा - न मिले तो खाली */
    fun nextWordsText(c: Context): String =
        runCatching { c.assets.open("kb/next_words.txt").bufferedReader().use { it.readText() } }.getOrDefault("")

    /**
     * 9 दिसंबर 2026 (मालिक: "हिंदी, इंग्लिश और हिंग्लिश सब के सही सुझाव"): सबसे आम अंग्रेज़ी शब्द -> रोमन Hinglish (kya, hai ...
     * अब ऑटो-करेक्ट इन्हें नहीं बिगाड़ता) -> बाकी अंग्रेज़ी (SCOWL) -> आम हिंदी शब्द -> Hinglish सूची के देवनागरी शब्द.
     */
    fun baseWords(c: Context): List<String> = TwPredict.mergeBase(asset(c, "en_words.txt"), hinglishWords(c), asset(c, "hi_words.txt") + TwTranslit.WORDS.values.distinct())
}
