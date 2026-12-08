package com.dk.assistant.dkphone

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers

/**
 * ब्लॉक लिस्ट - कॉल और SMS दोनों पर लागू।
 * सिस्टम की BlockedNumberContract सूची (DK डिफ़ॉल्ट फ़ोन/मैसेज ऐप हो तब लिख सकता है) + DK की अपनी प्रति
 * (ताकि भूमिका न होने पर भी सूची दिखे और CallScreeningService उसी से काटे)। इमरजेंसी नंबर कभी ब्लॉक नहीं।
 */
object DkBlock {
    private const val LOCAL = "blocked_local"

    fun canUseSystem(c: Context) = runCatching { BlockedNumberContract.canCurrentUserBlockNumbers(c) }.getOrDefault(false)

    private fun local(c: Context): Set<String> = DkPhonePrefs.p(c).getStringSet(LOCAL, emptySet()) ?: emptySet()

    sealed class Res { object Ok : Res(); object Emergency : Res(); object Empty : Res(); data class LocalOnly(val why: String) : Res() }

    fun block(c: Context, number: String): Res {
        val k = PhoneRules.key(number)
        if (k.isEmpty()) return Res.Empty
        if (PhoneRules.isEmergency(number)) return Res.Emergency
        val s = local(c).toMutableSet(); s.add(k); s.add(number.trim())
        DkPhonePrefs.p(c).edit().putStringSet(LOCAL, s).apply()
        if (!canUseSystem(c)) return Res.LocalOnly("सिस्टम ब्लॉक-लिस्ट के लिए DK को डिफ़ॉल्ट फ़ोन या मैसेज ऐप बनाइए - अभी DK की अपनी सूची में जोड़ा")
        return runCatching {
            if (!BlockedNumberContract.isBlocked(c, number)) {
                c.contentResolver.insert(BlockedNumbers.CONTENT_URI, ContentValues().apply { put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number.trim()) })
            }
            Res.Ok
        }.getOrElse { Res.LocalOnly(it.message ?: "सिस्टम सूची में नहीं लिखा जा सका") }
    }

    fun unblock(c: Context, number: String) {
        val k = PhoneRules.key(number)
        val s = local(c).filterNot { PhoneRules.key(it) == k }.toSet()
        DkPhonePrefs.p(c).edit().putStringSet(LOCAL, s).apply()
        if (canUseSystem(c)) runCatching { BlockedNumberContract.unblock(c, number) }
        runCatching {
            if (canUseSystem(c)) {
                list(c).filter { PhoneRules.key(it) == k }.forEach { n ->
                    c.contentResolver.delete(BlockedNumbers.CONTENT_URI, "${BlockedNumbers.COLUMN_ORIGINAL_NUMBER}=?", arrayOf(n))
                }
            }
        }
    }

    fun isBlocked(c: Context, number: String?): Boolean {
        if (number.isNullOrBlank() || PhoneRules.isEmergency(number)) return false
        val k = PhoneRules.key(number)
        if (local(c).any { PhoneRules.key(it) == k }) return true
        return canUseSystem(c) && runCatching { BlockedNumberContract.isBlocked(c, number) }.getOrDefault(false)
    }

    /** पूरी सूची (सिस्टम + DK) - एक नंबर एक बार */
    fun list(c: Context): List<String> {
        val out = LinkedHashMap<String, String>()
        if (canUseSystem(c)) runCatching {
            c.contentResolver.query(BlockedNumbers.CONTENT_URI, arrayOf(BlockedNumbers.COLUMN_ORIGINAL_NUMBER), null, null, null)?.use { cur ->
                while (cur.moveToNext()) { val n = cur.getString(0) ?: continue; out.putIfAbsent(PhoneRules.key(n), n) }
            }
        }
        local(c).sortedByDescending { it.length }.forEach { out.putIfAbsent(PhoneRules.key(it), it) }
        return out.values.toList()
    }
}
