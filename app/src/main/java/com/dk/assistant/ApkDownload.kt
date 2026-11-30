package com.dk.assistant

/**
 * 30 नवंबर 2026 (मालिक: "APK डाउनलोड करे, डाउनलोड में देखे हो गया या नहीं - जब तक न हो रुके, हो जाए तो बताए, फिर टैप करके इंस्टॉल"):
 * ब्राउज़र (Chrome / Samsung Internet / Firefox / Edge…) का डाउनलोड वाली सूचना पढ़कर पक्का पता - स्क्रीन के अंदाज़े से नहीं.
 * pure हिस्सा ([state], [pick], [result]) JVM test; सूचना पढ़ना / खोलना [DKNotifListener] से (Android).
 */
object ApkDownload {
    enum class S { RUNNING, DONE, FAILED }
    data class Item(val pkg: String, val title: String, val text: String, val progress: Int, val max: Int, val indeterminate: Boolean, val key: String = "")
    data class Seen(val item: Item, val state: S, val pct: Int)

    val BROWSERS = setOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.sec.android.app.sbrowser", "org.mozilla.firefox",
        "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.opera.mini.native", "com.android.providers.downloads",
        "com.google.android.apps.nbu.files", "com.mi.globalbrowser", "com.UCMobile.intl", "com.kiwibrowser.browser", "com.duckduckgo.mobile.android")

    private val DONE_W = listOf("download complete", "downloaded", "डाउनलोड पूरा", "डाउनलोड हो गया", "डाउनलोड हो गई", "डाउनलोड पूर्ण", "complete", "पूरा हुआ", "tap to open", "खोलने के लिए")
    private val FAIL_W = listOf("download failed", "failed", "unsuccessful", "couldn't download", "can't download", "विफल", "नहीं हो सका", "नहीं हो पाया", "रद्द", "cancelled", "canceled")
    private val RUN_W = listOf("downloading", "डाउनलोड हो रहा", "डाउनलोड हो रही", "in progress", "queued", "पेंडिंग", "pending", "paused", "रुका")

    /** pure: एक सूचना -> डाउनलोड की हालत (null = डाउनलोड वाली सूचना नहीं) */
    fun state(i: Item): S? {
        val all = (i.title + " " + i.text).lowercase()
        if (FAIL_W.any { all.contains(it) }) return S.FAILED
        if (i.max > 0 && i.progress < i.max) return S.RUNNING
        if (i.indeterminate) return S.RUNNING
        if (RUN_W.any { all.contains(it) }) return S.RUNNING
        if (DONE_W.any { all.contains(it) }) return S.DONE
        if (i.max > 0 && i.progress >= i.max) return S.DONE
        return null
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

    /** pure: कई सूचनाओं में से वही APK (नाम मिले तो वह; .apk वाली पहले) */
    fun pick(items: List<Item>, name: String): Seen? {
        val n = norm(name)
        val seen = items.filter { it.pkg in BROWSERS || it.pkg.contains("download") || (it.title + it.text).contains(".apk", true) }
            .mapNotNull { i -> state(i)?.let { Seen(i, it, if (i.max > 0) (i.progress * 100 / i.max).coerceIn(0, 100) else -1) } }
        if (seen.isEmpty()) return null
        fun score(s: Seen): Int {
            val tt = norm(s.item.title + " " + s.item.text)
            var sc = 0
            if ((s.item.title + s.item.text).contains(".apk", true)) sc += 4
            if (n.length >= 3 && tt.contains(n)) sc += 6
            else if (n.length >= 3 && n.chunked(4).any { it.length >= 3 && tt.contains(it) }) sc += 2
            if (s.state == S.RUNNING) sc += 1
            return sc
        }
        return seen.maxByOrNull { score(it) }
    }

    /** pure: agent को साफ़ जवाब */
    fun result(s: Seen?, listenerOn: Boolean, waitedMs: Long): String {
        if (!listenerOn) return "CANNOT_SEE_DOWNLOADS: DK's notification access is off, so it cannot read the download. Open the browser menu (⋮) -> Downloads and read the screen there (or ask him to turn on DK notification access in settings)."
        if (s == null) return "NO_DOWNLOAD_SEEN: no download notification after ${waitedMs / 1000}s. The download probably did not start - check the page again (look), tap the real download button / accept 'Download anyway', then call download_status again."
        val file = s.item.text.lines().firstOrNull { it.contains(".apk", true) }?.trim() ?: s.item.title.trim()
        return when (s.state) {
            S.DONE -> "DOWNLOAD_DONE: \"${file.take(80)}\" downloaded completely. Tell the user now: \"डाउनलोड हो गया\". To install use open_download (only if he asked to install)."
            S.FAILED -> "DOWNLOAD_FAILED: \"${file.take(80)}\" - ${s.item.text.take(80)}. Tell him honestly and try the download button again once."
            S.RUNNING -> "DOWNLOADING${if (s.pct >= 0) " ${s.pct}%" else ""}: \"${file.take(80)}\" is still downloading after ${waitedMs / 1000}s - call download_status again (do not tap download again)."
        }
    }

    const val WAIT_MS = 120_000L
    const val GONE = "DOWNLOAD_PROBABLY_DONE: the 'downloading' notification just went away. Open the browser menu (⋮) -> Downloads, read the screen: if the .apk is listed there without a progress bar it is done (then tell him \"डाउनलोड हो गया\")."

    // ---------------- Android: सूचना पढ़ना / खोलना
    private fun items(): List<Item>? {
        val l = DKNotifListener.instance ?: return null
        val arr = try { l.activeNotifications } catch (_: Exception) { null } ?: return emptyList()
        return arr.mapNotNull { sbn ->
            val n = sbn.notification ?: return@mapNotNull null
            val x = n.extras ?: return@mapNotNull null
            Item(sbn.packageName.orEmpty(), x.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty(),
                listOfNotNull(x.getCharSequence(android.app.Notification.EXTRA_TEXT), x.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT),
                    x.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)).joinToString("\n"),
                x.getInt(android.app.Notification.EXTRA_PROGRESS, 0), x.getInt(android.app.Notification.EXTRA_PROGRESS_MAX, 0),
                x.getBoolean(android.app.Notification.EXTRA_PROGRESS_INDETERMINATE, false), sbn.key.orEmpty())
        }
    }

    /** डाउनलोड पूरा / फ़ेल होने तक (या [maxMs]) हर 2 सेकंड देखो */
    suspend fun status(name: String, maxMs: Long = WAIT_MS): String {
        val t0 = System.currentTimeMillis()
        var last: Seen? = null
        while (true) {
            val it = items() ?: return result(null, false, 0)
            val now = pick(it, name)
            val waited = System.currentTimeMillis() - t0
            // चलती सूचना गायब (कुछ फ़ोन पूरा होते ही हटा देते हैं) = शायद पूरा - पक्का करने को Downloads देखो
            if (now == null && last?.state == S.RUNNING) return GONE
            last = now ?: last
            if (last != null && last.state != S.RUNNING) return result(last, true, waited)
            if (waited >= maxMs || (last == null && waited >= 20_000)) return result(last, true, waited)
            kotlinx.coroutines.delay(2_000)
        }
    }

    /** पूरी हुई डाउनलोड की सूचना दबाओ = इंस्टॉल वाली स्क्रीन (ब्राउज़र ख़ुद खोलता है) */
    fun open(name: String): String {
        val it = items() ?: return "CANNOT_SEE_DOWNLOADS: notification access is off - open the browser's Downloads (⋮ -> Downloads) and tap the .apk file."
        val s = pick(it, name)?.takeIf { s -> s.state == S.DONE }
            ?: return "NO_FINISHED_DOWNLOAD: no finished download notification - open the browser's Downloads (⋮ -> Downloads) and tap the .apk file, or tap 'Open' on the download message."
        val sbn = DKNotifListener.instance?.activeNotifications?.firstOrNull { x -> x.key == s.item.key }
        val pi = sbn?.notification?.contentIntent ?: return "NO_OPEN_ACTION: open the browser's Downloads and tap the .apk file."
        return try { pi.send(); "OPENED: tapped the finished download \"${s.item.title.take(60)}\" - the installer should open now (look at the screen: 'Install' / 'Settings' for unknown apps)." }
        catch (e: Exception) { "OPEN_FAILED: ${e.message} - open the browser's Downloads and tap the .apk file." }
    }
}
