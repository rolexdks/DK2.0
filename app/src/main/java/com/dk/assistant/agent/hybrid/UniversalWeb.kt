package com.dk.assistant.agent.hybrid

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.dk.assistant.DKLog

/**
 * 19 दिसंबर 2026 (मालिक: MASTER PROMPT, मॉड्यूल 2): सार्वभौमिक वेब रास्ता.
 * बोली बात से आदेश-शब्द हटाकर पता / खोज-शब्द; पता = https://<पता>, बाकी = Google खोज.
 * कोई browser package तय नहीं (setPackage नहीं) - Android खुद यूज़र का default browser खोलता है (या चुनने वाला डिब्बा).
 */
object UniversalWeb {
    private val TRIGGERS = listOf(
        "browser pe", "browser par", "browser me", "browser mein", "browser में", "ब्राउज़र पे", "ब्राउज़र पर", "ब्राउज़र में", "ब्राउजर पर", "ब्राउजर में",
        "google pe", "google par", "google pr", "google me", "google mein", "on google", "गूगल पे", "गूगल पर", "गूगल में",
        "web pe", "web par", "वेब पर", "वेब पे", "internet pe", "internet par", "इंटरनेट पर", "इंटरनेट पे",
        "website", "web site", "वेबसाइट", "वेब साइट", "chrome pe", "chrome par", "chrome me", "chrome mein", "क्रोम पे", "क्रोम पर", "क्रोम में",
        "search karo", "search kar do", "search karke", "search for", "search", "सर्च करो", "सर्च कर दो", "सर्च करके", "सर्च",
        "kholo", "khol do", "open karo", "open kar do", "open", "खोलो", "खोल दो", "खोलकर", "खोजो", "ढूँढो", "ढूंढो", "dhundo",
        "browser", "ब्राउज़र", "ब्राउजर", "chrome", "क्रोम", "google", "गूगल", "पर", "पे", "में", "par", "pe", "me", "mein", "please", "plz",
        "dk", "डीके", "जरा", "ज़रा", "zara", "yaar", "यार", "bhai", "भाई", "और", "aur",
    )

    /** बोली बात -> सिर्फ़ खोज-शब्द / पता. pure */
    fun cleanQuery(spoken: String): String {
        // पूरा पता (https://...) हो तो वही
        Regex("https?://[^\\s\"'<>]+").find(spoken)?.let { return it.value.trimEnd('.', ',', '।', ')', '!', '?') }
        var t = " " + spoken.replace(Regex("\\s*(?:डॉट|dot)\\s+(?=[a-zA-Z])"), ".").replace(Regex("[\"'“”,!?।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        for (w in TRIGGERS.sortedByDescending { it.length }) t = t.replace(Regex("(?i)(?<=\\s)" + Regex.escape(w) + "(?=\\s)"), " ")
        return t.replace(Regex("\\s+"), " ").trim().trimEnd('.')
    }

    /** "elevenlabs.io" जैसा सीधा पता? (बीच में खाली जगह नहीं) pure */
    fun isDomain(q: String): Boolean {
        val t = q.trim().lowercase()
        if (t.startsWith("http://") || t.startsWith("https://")) return true
        return !t.contains(' ') && IntentRouter.DOMAIN.matches(t)
    }

    /** खोज-शब्द -> खोलने वाला URL. [encode] = Android में Uri.encode (test में URLEncoder). pure */
    fun buildUrl(query: String, encode: (String) -> String): String? {
        val q = query.trim()
        if (q.isEmpty()) return null
        if (isDomain(q)) {
            val low = q.lowercase()
            return if (low.startsWith("http://") || low.startsWith("https://")) q else "https://$low"
        }
        return "https://www.google.com/search?q=" + encode(q)
    }

    /** बोलने लायक नतीजा ("SEARCHED: ..." = DK का पुराना पक्का-नतीजा ढाँचा; "ERROR_NO_BROWSER: ..." = साफ़ गलती) */
    const val NO_BROWSER = "ERROR_NOT_INSTALLED: फ़ोन में कोई ब्राउज़र नहीं मिला, इसलिए वेबसाइट नहीं खुल पाई। Play Store से कोई ब्राउज़र डाल लीजिए।"

    /** मॉड्यूल 2 का मुख्य function: बोली बात से default browser में पता / Google खोज खोलो */
    fun launchUniversalWebSearch(context: Context, spokenText: String): String {
        val query = cleanQuery(spokenText).ifBlank { spokenText.trim() }
        val url = buildUrl(query) { Uri.encode(it) } ?: return "ERROR: क्या खोलना है, साफ़ नहीं सुना।"
        return try {
            // setPackage नहीं - default browser / chooser
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
            DKLog.d("वेब रास्ता: $url (default browser)")
            if (isDomain(query)) "SEARCHED: ब्राउज़र में $query खोल दिया।" else "SEARCHED: ब्राउज़र में Google पर \"$query\" खोज दिया।"
        } catch (e: ActivityNotFoundException) {
            DKLog.d("वेब रास्ता: कोई ब्राउज़र नहीं")
            NO_BROWSER
        } catch (e: Exception) {
            "ERROR: ब्राउज़र नहीं खुला: ${e.message}"
        }
    }

    /** default browser का package (chooser / कोई नहीं = "") - सामने आया या नहीं, जाँचने के लिए */
    fun defaultBrowserPkg(context: Context): String = try {
        val ri = context.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")), PackageManager.MATCH_DEFAULT_ONLY)
        ri?.activityInfo?.packageName?.takeIf { it.isNotBlank() && it != "android" && !it.contains("resolver") }.orEmpty()
    } catch (_: Exception) { "" }

    /**
     * "AutoDraft AI kholo" - ऐसा ऐप फ़ोन में नहीं = वेब पर खोलो? सिर्फ़ नाम वाले ऐप पर ("कोई कैमरा ऐप" जैसी श्रेणी पर नहीं). pure
     */
    fun fallbackForMissingApp(result: String, name: String): Boolean =
        result.startsWith("ERROR_NOT_INSTALLED:") && !result.contains("कोई ") && name.trim().length >= 2 &&
            !Regex("(?i)^(camera|कैमरा|gallery|गैलरी|calculator|कैलकुलेटर|settings|सेटिंग्स?|phone|फ़ोन|फोन|clock|घड़ी|music|म्यूज़िक|torch|टॉर्च)$").matches(name.trim())
}
