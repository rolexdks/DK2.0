package com.dk.assistant.dkkb

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.dk.assistant.typewriter.TwClip
import com.dk.assistant.typewriter.TwClipStore
import com.dk.assistant.typewriter.TwPrefs
import java.util.concurrent.Executors

/**
 * 12 दिसंबर 2026 (मालिक: "कुछ भी कॉपी करें तो कीबोर्ड पर आए; स्क्रीनशॉट लें तो वह भी - जहाँ चिपक सके वहाँ चिपकाने को"):
 * DK कीबोर्ड 2 की क्लिपबोर्ड चिप. सिर्फ़ सबसे नया आइटम - ऊपर की पट्टी के पहले खाने में ([DKTypewriterKeyboardView.showTyped]).
 *  - टेक्स्ट / लिंक / कोड कॉपी = [TEXT_MS] तक चिप. इमेज कॉपी = फ़ोन के अंदर अपनी कॉपी ([TwClipStore.copyImage]) + चिप.
 *  - नया स्क्रीनशॉट (पिछले [SHOT_MS] का) = कीबोर्ड खुलते ही एक बार पूछा जाता है ([TwClipStore.latestShot]) - गैलरी की इजाज़त हो तभी,
 *    पीछे से गैलरी पर कोई नज़र नहीं.
 *  - ऐप ने "sensitive" बताया = कोई चिप नहीं. पासवर्ड जैसा टेक्स्ट = बिंदु दिखते हैं (चिपकता असली).
 *  - चिपकाया / लंबा दबाया = वह आइटम दोबारा नहीं दिखता. सब कुछ सिर्फ़ फ़ोन में.
 */
class DkClipboard(private val context: Context, private val changed: () -> Unit) {
    data class Chip(val key: String, val text: String?, val image: String?, val shot: Boolean, val at: Long) {
        val isImage get() = image != null
    }

    private val main = Handler(Looper.getMainLooper())
    private val io by lazy { Executors.newSingleThreadExecutor { r -> Thread(r, "dk-kb2-clip").apply { isDaemon = true } } }
    private val cm: ClipboardManager? get() = runCatching { context.getSystemService(ClipboardManager::class.java) }.getOrNull()

    var chip: Chip? = null
        private set
    /** चिप का छोटा चित्र (इमेज / स्क्रीनशॉट) */
    var thumb: Bitmap? = null
        private set
    private val used = HashSet<String>()
    private var lastShotId = -1L
    private var selfCopyAt = -2 * SELF_COPY_MS
    private var listening = false

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { read(fresh = true) }

    fun start() {
        if (listening) return
        listening = runCatching { cm?.addPrimaryClipChangedListener(listener) }.isSuccess
    }

    fun stop() {
        if (!listening) return
        runCatching { cm?.removePrimaryClipChangedListener(listener) }
        listening = false
    }

    /** अभी दिखने लायक चिप (समय बीता / इस्तेमाल हुआ = null) */
    fun current(now: Long = System.currentTimeMillis()): Chip? {
        val c = chip ?: return null
        if (c.key in used || !alive(c, now)) { chip = null; thumb = null; return null }
        return c
    }

    /** चिपकाया / हटाया - दोबारा नहीं */
    fun used(c: Chip) {
        used += c.key
        if (chip?.key == c.key) { chip = null; thumb = null }
        changed()
    }

    /** अपनी ही "इमेज कॉपी करें" वाली कॉपी (ऐप इमेज नहीं लेता) - उसकी चिप दोबारा नहीं */
    fun markSelfCopy() { selfCopyAt = android.os.SystemClock.uptimeMillis() }

    /** कीबोर्ड दिखा: क्लिपबोर्ड (Android के समय-ठप्पे से ताज़ा है?) + नया स्क्रीनशॉट */
    fun onShown() {
        read(fresh = false)
        checkShot()
    }

    /** [fresh] = अभी-अभी बदला (listener); नहीं तो ClipDescription.timestamp से उम्र */
    internal fun read(fresh: Boolean) {
        if (!TwPrefs.on(context, TwPrefs.CLIP_HISTORY)) return
        if (android.os.SystemClock.uptimeMillis() - selfCopyAt < SELF_COPY_MS) return
        runCatching {
            val clip = cm?.primaryClip ?: return
            if (clip.itemCount <= 0) return
            val desc = clip.description
            if (desc?.extras?.getBoolean(EXTRA_IS_SENSITIVE, false) == true) return
            val stamp = runCatching { desc?.timestamp ?: 0L }.getOrDefault(0L)
            val now = System.currentTimeMillis()
            val at = if (fresh) now else stamp
            if (at <= 0L) return
            val first = clip.getItemAt(0) ?: return
            val uri = first.uri
            if (uri != null && desc?.hasMimeType("image/*") == true) {
                val key = "img:$uri:$stamp"
                if (key in used || chip?.key == key || now - at > IMAGE_MS) return
                io.execute {
                    val f = TwClipStore.copyImage(context, uri, "copy") ?: return@execute
                    val t = TwClipStore.thumb(f.absolutePath, THUMB_PX)
                    main.post { set(Chip(key, null, f.absolutePath, false, at), t) }
                }
                return
            }
            val text = first.text?.toString() ?: first.coerceToText(context)?.toString() ?: return
            if (text.isBlank() || text.length > TwClip.MAX_LEN) return
            val key = "txt:${text.hashCode()}:$stamp"
            if (key in used || now - at > TEXT_MS) return
            if (chip?.text == text && chip?.isImage == false) return
            set(Chip(key, text, null, false, at), null)
        }.onFailure { com.dk.assistant.Quiet.note(it) }
    }

    /** नया स्क्रीनशॉट (सेटिंग चालू + गैलरी की इजाज़त) */
    private fun checkShot() {
        if (!shotsOn(context) || !TwClipStore.hasShotPermission(context)) return
        io.execute {
            val hit = TwClipStore.latestShot(context, SHOT_MS / 1000) ?: return@execute
            if (hit.first == lastShotId) return@execute
            val f = TwClipStore.copyImage(context, hit.second, "shot") ?: return@execute
            val t = TwClipStore.thumb(f.absolutePath, THUMB_PX)
            main.post {
                lastShotId = hit.first
                set(Chip("shot:${hit.first}", null, f.absolutePath, true, System.currentTimeMillis()), t)
            }
        }
    }

    /** 22 दिसंबर 2026: हर नई कॉपी 📋 पैनल के इतिहास ([DkClipHistory]) में भी */
    var onNew: ((Chip) -> Unit)? = null

    private fun set(c: Chip, t: Bitmap?) {
        if (c.key in used) return
        runCatching { onNew?.invoke(c) }.onFailure { com.dk.assistant.Quiet.note(it) }
        chip = c
        thumb = t
        changed()
    }

    /** test */
    internal fun setForTest(c: Chip?) { chip = c; thumb = null }

    companion object {
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        /** टेक्स्ट कॉपी कितनी देर चिप में (5 मिनट) */
        const val TEXT_MS = 5 * 60_000L
        const val IMAGE_MS = 5 * 60_000L
        /** स्क्रीनशॉट (KB1 जैसा 2 मिनट) */
        const val SHOT_MS = 120_000L
        const val SELF_COPY_MS = 1500L
        const val THUMB_PX = 96
        const val PREVIEW_MAX = 22

        fun alive(c: Chip, now: Long): Boolean = now - c.at <= when {
            c.shot -> SHOT_MS
            c.isImage -> IMAGE_MS
            else -> TEXT_MS
        }

        /** स्क्रीनशॉट चिप - सेटिंग में बंद न किया हो (KB2 में पहले से चालू; गैलरी की इजाज़त फिर भी चाहिए) */
        fun shotsOn(c: Context) = TwPrefs.p(c).getBoolean(TwPrefs.SHOTS, true)

        /**
         * चिप पर लिखा: एक पंक्ति, छोटा. OTP (4-8 अंक) वैसा ही दिखे. पासवर्ड जैसा = बिंदु.
         * Android के बिना - JVM test.
         */
        fun preview(text: String): String {
            val t = text.trim().replace(Regex("\\s+"), " ")
            if (Regex("^\\d{4,8}$").matches(t)) return t
            if (TwClip.looksSecret(t)) return "••••••"
            return if (t.length > PREVIEW_MAX) t.take(PREVIEW_MAX - 1) + "…" else t
        }

        /** OTP / कोड: कॉपी किए में से 4-8 अंक (नंबर वाले खाने में सीधे वही चिपके) */
        fun code(text: String): String? = Regex("(?<!\\d)\\d{4,8}(?!\\d)").find(text)?.value
    }
}
