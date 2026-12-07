package com.dk.assistant

/**
 * 7 दिसंबर 2026 (मालिक: "Spotify, YT Music, JioSaavn, Gaana के लिए सीधे search Intent - AI पर न जाए").
 * पहले इन ऐप का नाम आते ही [LocalRouter] का YouTube वाला तेज़ रास्ता बंद (OTHER_MEDIA) और काम AI एजेंट पर जाता था.
 * अब: "Spotify पर अरिजीत के गाने चलाओ" = सीधे उसी ऐप में खोज / चलाना ([AppLauncher.musicPlay]).
 * Pure logic (Android import नहीं) -> JVM test.
 */
object MusicApps {
    class App(val key: String, val pkg: String, val label: String, val words: List<String>, private val url: (String) -> String) {
        fun searchUrl(q: String) = url(enc(q))
    }

    private fun enc(q: String) = java.net.URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")

    /** क्रम ज़रूरी: "YouTube Music" पहले (वरना "youtube" वाला वीडियो रास्ता) */
    val APPS = listOf(
        App("ytmusic", "com.google.android.apps.youtube.music", "YouTube Music",
            listOf("youtube music", "yt music", "ytmusic", "यूट्यूब म्यूजिक", "यूट्यूब म्यूज़िक", "यूट्यूब music", "youtube म्यूजिक")) { "https://music.youtube.com/search?q=$it" },
        App("spotify", "com.spotify.music", "Spotify", listOf("spotify", "स्पॉटिफाई", "स्पोटिफाई", "स्पॉटीफाई")) { "spotify:search:$it" },
        App("jiosaavn", "com.jio.media.jiobeats", "JioSaavn",
            listOf("jiosaavn", "jio saavn", "saavn", "जियो सावन", "जियोसावन", "जिओ सावन", "सावन")) { "https://www.jiosaavn.com/search/$it" },
        // "गाना" = song भी होता है - इसलिए सिर्फ़ ऐप वाला नाम ("gaana app", "गाना ऐप", "gaana.com")
        App("gaana", "com.gaana", "Gaana", listOf("gaana app", "gaana ऐप", "गाना ऐप", "गाना एप", "gaana.com", "गाना डॉट कॉम")) { "https://gaana.com/search/$it" },
    )

    fun byKey(key: String): App? = APPS.firstOrNull { it.key == key }

    /** बात में कौन सा म्यूज़िक ऐप (नहीं = null) */
    fun pick(text: String): App? {
        val t = text.lowercase()
        return APPS.firstOrNull { a -> a.words.any { t.contains(it) } }
    }
}
