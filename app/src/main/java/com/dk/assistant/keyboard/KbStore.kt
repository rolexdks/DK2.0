package com.dk.assistant.keyboard

import android.content.Context
import java.io.File

/**
 * कीबोर्ड की सेटिंग (SharedPreferences "dk_kb") + अपना शब्दकोश (noBackupFilesDir - cloud backup में नहीं जाता).
 * लिखा हुआ टेक्स्ट कहीं सेव / लॉग नहीं होता - सिर्फ़ सीखे शब्दों की गिनती (बंद कर सकते हैं, मिटा सकते हैं).
 */
object KbStore {
    private fun p(c: Context) = c.getSharedPreferences("dk_kb", Context.MODE_PRIVATE)

    fun langs(c: Context): List<KbLang> = KbLang.parse(p(c).getString("langs", null))
    fun setLangs(c: Context, l: List<KbLang>) = p(c).edit().putString("langs", KbLang.join(l.ifEmpty { listOf(KbLang.EN) })).apply()
    fun lang(c: Context): KbLang = KbLang.of(p(c).getString("lang", null))?.takeIf { it in langs(c) } ?: langs(c).first()
    fun setLang(c: Context, l: KbLang) = p(c).edit().putString("lang", l.id).apply()

    fun theme(c: Context): KbTheme = KbTheme.load(p(c).getString("theme", null))
    fun setTheme(c: Context, t: KbTheme) = p(c).edit().putString("theme", t.clamp().save()).apply()

    fun toolbar(c: Context): KbToolbar = KbToolbar.load(p(c).getString("toolbar", null))
    fun setToolbar(c: Context, t: KbToolbar) = p(c).edit().putString("toolbar", t.save()).apply()

    fun flag(c: Context, k: String, def: Boolean) = p(c).getBoolean(k, def)
    fun setFlag(c: Context, k: String, v: Boolean) = p(c).edit().putBoolean(k, v).apply()
    fun str(c: Context, k: String, def: String) = p(c).getString(k, def) ?: def
    fun setStr(c: Context, k: String, v: String) = p(c).edit().putString(k, v).apply()

    const val SUGGEST = "suggest"
    const val AUTOCORRECT = "autocorrect"
    const val LEARN = "learn"
    const val AUTOCAP = "autocap"
    const val DOUBLE_SPACE = "dspace"
    const val SOUND = "sound"
    const val VIBRATE = "vibrate"
    const val POPUP = "popup"
    const val NUMROW = "numrow"
    const val CLIP_HISTORY = "cliphist"
    const val VOICE_LANG = "voicelang"
    const val TR_FROM = "trfrom"
    const val TR_TO = "trto"
    const val TR_NET = "trnet"
    const val EMOJI_RECENT = "emojirecent"

    fun defaults(): Map<String, Boolean> = mapOf(
        SUGGEST to true, AUTOCORRECT to true, LEARN to true, AUTOCAP to true, DOUBLE_SPACE to true,
        SOUND to false, VIBRATE to true, POPUP to true, NUMROW to false, CLIP_HISTORY to true, TR_NET to true,
    )

    fun on(c: Context, k: String) = flag(c, k, defaults()[k] ?: false)

    fun dictFile(c: Context): File = File(c.noBackupFilesDir, "kb_user_dict.tsv")
    fun bgFile(c: Context): File = File(File(c.filesDir, "kb").apply { mkdirs() }, "bg.jpg")

    fun loadDict(c: Context, k: KbPredict) {
        val f = dictFile(c)
        if (f.exists()) runCatching { k.import(f.readText()) }
    }

    fun saveDict(c: Context, k: KbPredict) {
        runCatching {
            val f = dictFile(c)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(k.export())
            tmp.renameTo(f)
        }
    }

    fun clearDict(c: Context) { dictFile(c).delete() }

    /** सब डिफ़ॉल्ट (फ़ोटो + शब्दकोश भी हटे) */
    fun reset(c: Context) {
        p(c).edit().clear().apply()
        clearDict(c)
        bgFile(c).delete()
    }

    /** आम अंग्रेज़ी शब्द (assets/kb/en_words.txt) + हिंदी (Hinglish सूची के देवनागरी शब्द) */
    fun baseWords(c: Context): List<String> {
        val en = runCatching { c.assets.open("kb/en_words.txt").bufferedReader().use { KbPredict.parseList(it.readText()) } }.getOrDefault(emptyList())
        return en + Translit.WORDS.values.distinct()
    }
}
