package com.dk.assistant.studio

/**
 * दिसंबर 2026 (मालिक: "लिखकर या बोलकर app माँगने पर पहले छोटा plan दिखाओ"):
 * ऐप स्टूडियो में नया ऐप सीधे नहीं बनता - पहले छोटी योजना ([text]), फिर user की "हाँ" ([isYes]) के बाद ही [StudioSession.startFrom].
 * योजना app के नियमों से बनती है (AI कॉल नहीं) - तुरंत दिखती है, बिना इंटरनेट भी. pure हिस्सा JVM test.
 */
object StudioPlan {
    data class Pending(val request: String, val who: String, val at: Long)

    /** अभी "हाँ" का इंतज़ार कर रही योजना (एक समय पर एक) - 30 मिनट बाद पुरानी */
    @Volatile var pending: Pending? = null
    private const val TTL_MS = 30 * 60_000L

    private val YES = setOf("हाँ", "हां", "हा", "हाँजी", "जी", "ठीक", "ok", "okay", "yes", "haan", "han", "ha", "theek", "शुरू", "चलो", "बिल्कुल")
    private val NO = setOf("नहीं", "नही", "रद्द", "मत", "no", "cancel", "nahi", "nahin", "रहने")

    private fun words(t: String) = t.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotBlank() }
    /** छोटी हाँ ("हाँ", "हाँ बनाओ", "ok") - लंबी नई बात / नया ऐप ("todo ऐप बनाओ") हाँ नहीं */
    fun isYes(t: String?): Boolean { val w = words(t.orEmpty()); return w.size in 1..4 && w.none { it in NO } && w.first() in YES }
    fun isNo(t: String?): Boolean { val w = words(t.orEmpty()); return w.size in 1..4 && w.any { it in NO } }

    /** प्रकार के हिसाब से कौन-सी फ़ाइलें बनेंगी */
    fun files(k: StudioCore.Kind): List<String> = when (k) {
        StudioCore.Kind.WEB -> listOf("index.html", "style.css", "app.js")
        StudioCore.Kind.PWA -> listOf("index.html", "style.css", "app.js", "manifest.json", "sw.js")
        StudioCore.Kind.GAME -> listOf("index.html (पूरा HTML5 खेल)")
        StudioCore.Kind.ANDROID -> listOf("preview/index.html", "android/settings.gradle.kts", "android/app/build.gradle.kts", "android/app/src/main/AndroidManifest.xml", "android/app/src/main/java/…/MainActivity.kt")
        StudioCore.Kind.FLUTTER -> listOf("preview/index.html", "flutter/pubspec.yaml", "flutter/lib/main.dart")
        StudioCore.Kind.REACT_NATIVE -> listOf("preview/index.html", "react-native/package.json", "react-native/App.js")
        StudioCore.Kind.IOS -> listOf("preview/index.html", "ios/…/ContentView.swift")
    }

    /** chat / स्क्रीन पर दिखने वाली छोटी योजना */
    fun text(request: String): String {
        val k = StudioCore.kindOf(request)
        val apk = when {
            k == StudioCore.Kind.ANDROID -> "GitHub Actions से असली Android APK (गलती आए तो log पढ़कर 3 बार तक अपने-आप सुधार), फिर आपकी अनुमति से install"
            k.native -> "फ़ोन पर preview; APK के लिए preview वाला वेब ऐप Android में लपेटकर GitHub Actions से"
            else -> "स्टूडियो में \"📲 APK\" दबाएँ = GitHub Actions से APK, फिर आपकी अनुमति से install"
        }
        return buildString {
            append("📝 योजना (अभी बनना शुरू नहीं हुआ)\n")
            append("• क्या: ").append(request.take(160)).append('\n')
            append("• प्रकार: ").append(k.hi).append('\n')
            append("• फ़ाइलें: ").append(files(k).joinToString(", ")).append('\n')
            append("• कहाँ: ऐप स्टूडियो में सहेजा जाएगा, हर फ़ाइल बनते ही preview; code फ़ाइल के नाम और कॉपी बटन के साथ दिखेगा\n")
            append("• APK: ").append(apk).append('\n')
            append("\nठीक है तो \"हाँ\" लिखें / बोलें. कुछ बदलना हो तो नई बात लिखें, \"रद्द\" = नहीं बनेगा.")
        }
    }

    /** छोटी (आवाज़ के लिए) */
    fun short(request: String): String = "${StudioCore.kindOf(request).hi}: ${request.take(80)}"

    /** योजना दिखाओ और हाँ का इंतज़ार */
    fun offer(request: String, who: String, now: Long = System.currentTimeMillis()): String {
        pending = Pending(request, who, now)
        return text(request)
    }

    /** इंतज़ार वाली योजना (पुरानी हो गई तो null) */
    fun waiting(now: Long = System.currentTimeMillis()): Pending? = pending?.takeIf { now - it.at < TTL_MS }

    /**
     * user का जवाब: हाँ = बनाना शुरू ([start] को अनुरोध), रद्द = छोड़ो. योजना न हो / जवाब हाँ-ना न हो = null (बाकी रास्ता पहले जैसा).
     * @return (संदेश, ठीक?)
     */
    fun answer(t: String, start: (Pending) -> String?): Pair<String, Boolean>? {
        val p = waiting() ?: return null
        return when {
            isYes(t) -> {
                pending = null
                val err = start(p)
                if (err != null) err to false
                else (if (p.who == StudioSession.WHO_CODER) StudioRoute.STARTED_CODER else StudioRoute.STARTED_COMPUTER) to true
            }
            isNo(t) -> { pending = null; "ठीक है, योजना रद्द - कुछ नहीं बना." to true }
            else -> null
        }
    }
}
