package com.dk.assistant.typewriter

import org.json.JSONArray
import org.json.JSONObject

/**
 * कीबोर्ड का क्लिपबोर्ड इतिहास - सिर्फ़ इसी फ़ोन में (कभी सर्वर पर नहीं), [max] आइटम, [ttl] बाद अपने-आप हटे.
 * पासवर्ड जैसा / ऐप ने "sensitive" बताया = रखा ही नहीं जाता. Android import नहीं -> JVM test.
 *
 * 9 दिसंबर 2026 (मालिक: "Smart Clipboard + Screenshot"): टेक्स्ट के साथ इमेज भी ([Item.image] = फ़ोन के अंदर की फ़ाइल),
 * 📌 पिन (पिन वाला अपने-आप नहीं हटता, गिनती में भी नहीं), एक-एक हटाना, और [export] / [import] (फ़ोन की निजी फ़ाइल में).
 * पुराना बर्ताव (टेक्स्ट [list], [MAX] = 6, [TTL_MS] = 30 मिनट) डिफ़ॉल्ट में वैसा ही.
 */
class TwClip(
    var max: Int = MAX,
    var ttl: Long = TTL_MS,
    /** 22 दिसंबर 2026: पिन वाला कितनी देर (डिफ़ॉल्ट = कभी नहीं हटता, पहले जैसा). KB2 का पैनल = [PIN_TTL_MS] (7 दिन) */
    var pinTtl: Long = Long.MAX_VALUE,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Item(val id: Long, val text: String, val at: Long, val pinned: Boolean = false, val image: String? = null, val shot: Boolean = false) {
        val isImage: Boolean get() = image != null
    }

    private val items = ArrayList<Item>()
    private var nextId = 1L

    /** हटे हुए इमेज आइटम (सेवा उनकी फ़ाइल मिटाती है) */
    var onDropped: (Item) -> Unit = {}

    fun add(text: String?, sensitive: Boolean): Item? {
        val t = text?.toString().orEmpty()
        if (t.isBlank() || sensitive || looksSecret(t) || t.length > MAX_LEN) return null
        val old = items.firstOrNull { !it.isImage && it.text == t }
        items.remove(old)
        val it = Item(nextId++, t, now(), pinned = old?.pinned == true)
        items.add(0, it)
        trim()
        return it
    }

    /** इमेज (कॉपी की हुई या स्क्रीनशॉट) - [path] = फ़ोन के अंदर की फ़ाइल */
    fun addImage(path: String, shot: Boolean, label: String = ""): Item {
        items.firstOrNull { it.image == path }?.let { items.remove(it) }
        val it = Item(nextId++, label, now(), image = path, shot = shot)
        items.add(0, it)
        trim()
        return it
    }

    private fun trim() {
        while (items.count { !it.pinned } > max) {
            val last = items.last { !it.pinned }
            items.remove(last)
            onDropped(last)
        }
    }

    /** सारे आइटम, नया पहले (पुराने बिना-पिन वाले हटाकर) */
    fun items(): List<Item> {
        val n = now()
        val gone = items.filter { if (it.pinned) n - it.at > pinTtl else n - it.at > ttl }
        if (gone.isNotEmpty()) { items.removeAll(gone.toSet()); gone.forEach(onDropped) }
        return items.toList()
    }

    fun list(): List<String> = items().filter { !it.isImage }.map { it.text }

    fun latest(): Item? = items().firstOrNull()

    fun find(id: Long): Item? = items.firstOrNull { it.id == id }

    fun pin(id: Long, on: Boolean) {
        val i = items.indexOfFirst { it.id == id }
        if (i >= 0) items[i] = items[i].copy(pinned = on, at = now())
    }

    fun remove(text: String) { items.filter { !it.isImage && it.text == text }.forEach { removeItem(it.id) } }

    fun removeItem(id: Long) {
        val it = items.firstOrNull { x -> x.id == id } ?: return
        items.remove(it)
        onDropped(it)
    }

    /** सब हटाओ - पिन वाले रहते हैं */
    fun clear() {
        val gone = items.filter { !it.pinned }
        items.removeAll(gone.toSet())
        gone.forEach(onDropped)
    }

    fun export(): String = JSONArray().apply {
        items.forEach { put(JSONObject().put("t", it.text).put("a", it.at).put("p", it.pinned).put("i", it.image ?: "").put("s", it.shot)) }
    }.toString()

    fun import(s: String?) {
        if (s.isNullOrBlank()) return
        runCatching {
            val a = JSONArray(s)
            // फ़ाइल पढ़ने से पहले आए नए आइटम आगे रहें (दोहराव नहीं)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val img = o.optString("i").ifEmpty { null }
                val t = o.optString("t")
                if (items.any { if (img != null) it.image == img else !it.isImage && it.text == t }) continue
                items.add(Item(nextId++, t, o.optLong("a"), o.optBoolean("p"), img, o.optBoolean("s")))
            }
            trim()
        }
    }

    companion object {
        const val MAX = 6
        const val TTL_MS = 30 * 60 * 1000L
        const val MAX_LEN = 4000
        /** 9 दिसंबर 2026 (मालिक): पैनल में आख़िरी 20 */
        const val PANEL_MAX = 20
        /** 22 दिसंबर 2026 (मालिक: "कॉपी 24 घंटे में हटे, पिन किया 7 दिन तक"): DK कीबोर्ड 2 का 📋 पैनल */
        const val HISTORY_TTL_MS = 24 * 60 * 60 * 1000L
        const val PIN_TTL_MS = 7 * 24 * 60 * 60 * 1000L
        const val HISTORY_MAX = 50

        /** OTP / पासवर्ड जैसा दिखे (बिना जगह, अक्षर+अंक+चिह्न मिले-जुले; या सिर्फ़ 4-8 अंक) = मत रखो */
        fun looksSecret(t: String): Boolean {
            val s = t.trim()
            if (Regex("^\\d{4,8}$").matches(s)) return true
            if (s.length in 8..64 && !s.contains(' ')) {
                val kinds = listOf(s.any { it.isLowerCase() }, s.any { it.isUpperCase() }, s.any { it.isDigit() }, s.any { !it.isLetterOrDigit() }).count { it }
                if (kinds >= 3 && !s.contains("://") && !s.contains('@')) return true
            }
            return false
        }
    }
}
