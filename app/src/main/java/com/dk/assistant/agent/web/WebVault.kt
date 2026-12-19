package com.dk.assistant.agent.web

import android.content.Context
import com.dk.assistant.KeystoreCodec
import com.dk.assistant.SecretCodec
import org.json.JSONObject

/**
 * 19 दिसंबर 2026 (मालिक: ऑथेंटिकेशन लेयर): वेबसाइट के लॉग-इन (username + password) फ़ोन के ताले में.
 *
 * - हर खाता AES-256-GCM से बंद ([KeystoreCodec] - चाबी AndroidKeyStore में, फ़ोन से बाहर नहीं निकलती).
 * - password कभी AI / लॉग / इतिहास / आवाज़ में नहीं जाता - सिर्फ़ WebView के खाने में सीधे भरा जाता है.
 * - पहली बार इस्तेमाल से पहले मालिक से इजाज़त ([allowed] / [allow]); मालिक चाहे तो सेव करते समय ही "बिना पूछे" दे सकता है.
 * - Keystore न चले = सेव नहीं होता (सादा password कभी नहीं रखते).
 */
class WebVault(c: Context, private val codec: SecretCodec = KeystoreCodec) {

    data class Login(val host: String, val url: String, val user: String, val pass: String)

    private val prefs = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    companion object {
        const val FILE = "dk_web_vault"
        private const val P_LOGIN = "v_"
        private const val P_OK = "ok_"
    }

    /** true = ताले में सेव हुआ */
    fun save(site: String, user: String, pass: String, allowAlways: Boolean): Boolean {
        val host = WebCore.host(site) ?: return false
        if (pass.isEmpty()) return false
        val plain = JSONObject().put("u", user.trim()).put("p", pass).put("url", WebCore.siteUrl(site)).toString()
        val sealed = codec.seal(plain) ?: return false
        prefs.edit().putString(P_LOGIN + host, sealed).putBoolean(P_OK + host, allowAlways).apply()
        return true
    }

    /** सेव की हुई साइटें (सिर्फ़ नाम - password नहीं) */
    fun hosts(): List<String> = prefs.all.keys.filter { it.startsWith(P_LOGIN) }.map { it.removePrefix(P_LOGIN) }.sorted()

    fun remove(host: String) { prefs.edit().remove(P_LOGIN + host).remove(P_OK + host).apply() }

    /** इस पेज / साइट के लिए खाता (sub-domain भी: accounts.x.com -> x.com) */
    fun find(urlOrHost: String): Login? {
        val host = WebCore.matchHost(WebCore.host(urlOrHost) ?: return null, hosts()) ?: return null
        val raw = prefs.getString(P_LOGIN + host, null) ?: return null
        val plain = codec.open(raw) ?: return null
        return try {
            val o = JSONObject(plain)
            Login(host, o.optString("url").ifBlank { "https://$host" }, o.optString("u"), o.optString("p"))
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e); null }
    }

    fun allowed(host: String): Boolean = prefs.getBoolean(P_OK + host, false)
    fun allow(host: String) { prefs.edit().putBoolean(P_OK + host, true).apply() }
}
