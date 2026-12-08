package com.dk.assistant.dkphone

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** DK फ़ोन की सारी सेटिंग्स / छोटा डेटा ("dk_phone" SharedPreferences) */
object DkPhonePrefs {
    private const val NAME = "dk_phone"
    fun p(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    const val AUTO_RECORD = "auto_record"
    const val SPEAKER_FOR_MIC = "speaker_for_mic"
    const val BLOCK_UNKNOWN = "block_unknown_calls"
    const val BLOCK_SPAM = "block_spam_calls"
    const val BLOCK_ALL_BUT_SAVED = "block_all_but_saved"
    const val SMS_AUTO_BLOCK = "sms_auto_block_spam"
    const val SMS_HIDE_PROMO = "sms_hide_promo"
    const val SMS_UNKNOWN_FOLDER = "sms_unknown_folder"

    fun on(c: Context, k: String, def: Boolean = false) = p(c).getBoolean(k, def)
    fun set(c: Context, k: String, v: Boolean) = p(c).edit().putBoolean(k, v).apply()

    // --- स्पैम चिह्नित नंबर ---
    fun spamNumbers(c: Context): Set<String> = p(c).getStringSet("spam_numbers", emptySet()) ?: emptySet()
    fun markSpam(c: Context, n: String, spam: Boolean) {
        val k = PhoneRules.key(n); if (k.isEmpty()) return
        val s = spamNumbers(c).toMutableSet(); if (spam) s.add(k) else s.remove(k)
        p(c).edit().putStringSet("spam_numbers", s).apply()
    }
    fun isSpam(c: Context, n: String?) = PhoneRules.key(n).let { it.isNotEmpty() && it in spamNumbers(c) }

    // --- ब्लॉक की गई कॉल का लॉग (मिस्ड कॉल में नहीं दिखतीं) ---
    data class BlockedCall(val number: String, val time: Long, val reason: String)

    fun logBlockedCall(c: Context, number: String, reason: String) {
        val arr = JSONArray(p(c).getString("blocked_calls", "[]"))
        val o = JSONObject().put("n", number).put("t", System.currentTimeMillis()).put("r", reason)
        val out = JSONArray().put(o)
        for (i in 0 until minOf(arr.length(), 299)) out.put(arr.get(i))
        p(c).edit().putString("blocked_calls", out.toString()).apply()
    }
    fun blockedCalls(c: Context): List<BlockedCall> {
        val arr = runCatching { JSONArray(p(c).getString("blocked_calls", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).map { val o = arr.getJSONObject(it); BlockedCall(o.optString("n"), o.optLong("t"), o.optString("r")) }
    }
    fun clearBlockedCalls(c: Context) = p(c).edit().remove("blocked_calls").apply()

    // --- उपयोगकर्ता ने बदली SMS श्रेणी (भेजने वाले के हिसाब से याद) ---
    fun catOverride(c: Context, sender: String?): SmsClassifier.Cat? {
        val k = senderKey(sender) ?: return null
        return p(c).getString("cat_$k", null)?.let { runCatching { SmsClassifier.Cat.valueOf(it) }.getOrNull() }
    }
    fun setCatOverride(c: Context, sender: String?, cat: SmsClassifier.Cat?) {
        val k = senderKey(sender) ?: return
        p(c).edit().apply { if (cat == null) remove("cat_$k") else putString("cat_$k", cat.name) }.apply()
    }
    fun senderKey(sender: String?): String? {
        SmsClassifier.senderId(sender)?.let { return "H_$it" }
        val k = PhoneRules.key(sender); return k.ifEmpty { null }
    }

    // --- ब्लॉक/स्पैम फ़ोल्डर (SMS तिजोरी) - ये SMS सिस्टम इनबॉक्स में नहीं डाले जाते ---
    data class VaultSms(val id: Long, val sender: String, val body: String, val time: Long, val box: String, val cat: String)

    fun vaultAdd(c: Context, sender: String, body: String, time: Long, box: SmsRules.Box, cat: SmsClassifier.Cat) {
        val arr = vaultArr(c)
        val o = JSONObject().put("id", System.nanoTime()).put("s", sender).put("b", body).put("t", time).put("x", box.name).put("c", cat.name)
        val out = JSONArray().put(o)
        for (i in 0 until minOf(arr.length(), 499)) out.put(arr.get(i))
        p(c).edit().putString("sms_vault", out.toString()).apply()
    }
    private fun vaultArr(c: Context) = runCatching { JSONArray(p(c).getString("sms_vault", "[]")) }.getOrElse { JSONArray() }
    fun vault(c: Context, box: SmsRules.Box? = null): List<VaultSms> {
        val a = vaultArr(c)
        return (0 until a.length()).map { val o = a.getJSONObject(it); VaultSms(o.optLong("id"), o.optString("s"), o.optString("b"), o.optLong("t"), o.optString("x"), o.optString("c")) }
            .filter { box == null || it.box == box.name }
    }
    fun vaultRemove(c: Context, id: Long): VaultSms? {
        val a = vaultArr(c); val out = JSONArray(); var hit: VaultSms? = null
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.optLong("id") == id) hit = VaultSms(id, o.optString("s"), o.optString("b"), o.optLong("t"), o.optString("x"), o.optString("c")) else out.put(o)
        }
        p(c).edit().putString("sms_vault", out.toString()).apply()
        return hit
    }

    // --- पसंदीदा (स्टार) - संपर्क की चाबी से; सिस्टम STARRED भी पढ़ा जाता है ---
    fun favKeys(c: Context): Set<String> = p(c).getStringSet("favs", emptySet()) ?: emptySet()
    fun setFav(c: Context, number: String, fav: Boolean) {
        val k = PhoneRules.key(number); if (k.isEmpty()) return
        val s = favKeys(c).toMutableSet(); if (fav) s.add(k) else s.remove(k)
        p(c).edit().putStringSet("favs", s).apply()
    }
}
