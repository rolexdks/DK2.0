package com.dk.assistant.dk2kb

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.dk.assistant.dkkb.DkPhotoHost
import java.lang.ref.WeakReference

/**
 * 11 दिसंबर 2026: थीम बदलना - DK कीबोर्ड 1 की सेवा के code को छुए बिना.
 *
 * सिस्टम में कीबोर्ड एक ही है (DK कीबोर्ड 1 की सेवा). [Dk2ComponentFactory] उस सेवा का object बनते ही यहाँ दे देता है.
 * थीम 2 चुनी हो तो उसी सेवा पर `setInputView(DK कीबोर्ड 2)` - इसलिए कीबोर्ड दोबारा चालू / चुनना नहीं पड़ता.
 * सेवा खुद (घुमाने / config बदलने पर) अपना view फिर लगा दे तो [DkPhotoHost] हटते ही / window के layout पर KB2 वापस लगता है.
 * 12 दिसंबर 2026 (मालिक: "थीम में DK कीबोर्ड 2 चुनें तो नया फ़ोटो वाला आए, अलग कीबोर्ड नहीं"): KB2 = DK Photo टाइपराइटर कीबोर्ड.
 * थीम 1 = सेवा का अपना `onCreateInputView()` - KB1 जैसा था वैसा ही.
 */
object Dk2Switch {
    private val main = Handler(Looper.getMainLooper())
    private var ref: WeakReference<InputMethodService>? = null
    private var host: DkPhotoHost? = null
    private var watched: WeakReference<ViewTreeObserver>? = null

    /** KB1 की सेवा के निजी field जिन्हें null करना है ताकि वह (insets / बटन) पुराने हटे view को न छुए */
    internal val KB1_FIELDS = listOf("root", "view", "panel")

    /** API 26-27 पर appComponentFactory नहीं -> KB2 नहीं चल सकता (थीम कार्ड पर नोट) */
    fun supported(): Boolean = Build.VERSION.SDK_INT >= 28

    fun service(): InputMethodService? = ref?.get()

    fun current(): DkPhotoHost? = host

    /** factory से: KB1 की सेवा बनी */
    fun attach(ims: InputMethodService) {
        ref = WeakReference(ims)
        host = null
        main.post { runCatching { if (Dk2Prefs.theme(ims) == Dk2Prefs.KB2 && supported()) showKb2(ims) }.onFailure { com.dk.assistant.Quiet.note(it) } }
    }

    /** सेटिंग / पॉपअप से थीम चुनी - तुरंत लागू, सहेजी */
    fun select(c: Context, @Suppress("UNUSED_PARAMETER") n: Int) {
        // 12 दिसंबर 2026: DK कीबोर्ड 1 हटा - कोई भी n आए, KB2 (जहाँ चल सके)
        val t = Dk2Prefs.theme(c)
        Dk2Prefs.setTheme(c, t)
        val ims = service() ?: return
        main.post { if (t == Dk2Prefs.KB2) showKb2(ims) else showKb1(ims) }
    }

    fun showKb2(ims: InputMethodService) {
        if (Dk2Prefs.theme(ims) != Dk2Prefs.KB2) return
        val h = host ?: DkPhotoHost(ims, adapter(ims)).also { host = it }
        h.applyPrefs()
        if (inFrame(ims, h)) return
        forgetKb1(ims)
        (h.parent as? ViewGroup)?.removeView(h)
        runCatching { ims.setInputView(h) }.onFailure { com.dk.assistant.Quiet.note(it) }
        // सेवा setInputView से अपना view लगाए = पहले हमारा host हटता है -> यहीं पता चले (window छिपी हो तब भी)
        (h.parent as? ViewGroup)?.setOnHierarchyChangeListener(frameWatch)
        watch(ims)
        h.check()
    }

    fun showKb1(ims: InputMethodService) {
        val h = host
        host = null
        (h?.parent as? ViewGroup)?.setOnHierarchyChangeListener(null)
        h?.release()
        (h?.parent as? ViewGroup)?.removeView(h)
        runCatching {
            ims.setInputView(ims.onCreateInputView())
            if (ims.isInputViewShown) ims.onStartInputView(ims.currentInputEditorInfo, false)
        }.onFailure { com.dk.assistant.Quiet.note(it) }
    }

    /** host window से हटा (सेवा ने अपना view लगाया / config बदला) - थीम 2 है तो वापस */
    internal fun detached(h: DkPhotoHost) {
        if (h !== host) return
        main.post { recheck() }
    }

    internal fun recheck() {
        val ims = service() ?: return
        if (Dk2Prefs.theme(ims) != Dk2Prefs.KB2 || !supported()) return
        val h = host
        if (h == null || !inFrame(ims, h)) showKb2(ims)
    }

    private fun inFrame(ims: InputMethodService, h: DkPhotoHost): Boolean {
        val decor = ims.window?.window?.decorView ?: return h.parent != null
        var p = h.parent
        while (p != null) {
            if (p === decor) return true
            p = p.parent
        }
        return false
    }

    private val frameWatch = object : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: android.view.View?, child: android.view.View?) {
            if (child !== host) main.post { recheck() }
        }
        override fun onChildViewRemoved(parent: android.view.View?, child: android.view.View?) {
            if (child === host) main.post { recheck() }
        }
    }

    /** window का हर layout: कहीं KB1 का view तो नहीं लग गया? (थीम 2 पर) */
    private val layoutCheck = ViewTreeObserver.OnGlobalLayoutListener {
        val ims = service()
        val h = host
        if (ims != null && h != null && !inFrame(ims, h) && Dk2Prefs.theme(ims) == Dk2Prefs.KB2) main.post { recheck() }
    }

    private fun watch(ims: InputMethodService) {
        val vto = ims.window?.window?.decorView?.viewTreeObserver ?: return
        if (watched?.get() === vto && vto.isAlive) return
        watched?.get()?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(layoutCheck)
        vto.addOnGlobalLayoutListener(layoutCheck)
        watched = WeakReference(vto)
    }

    private fun forgetKb1(ims: InputMethodService) {
        for (f in KB1_FIELDS) runCatching {
            val fld = ims.javaClass.getDeclaredField(f)
            fld.isAccessible = true
            fld.set(ims, null)
        }
    }

    private fun adapter(ims: InputMethodService) = object : DkPhotoHost.Ime {
        override fun ic(): InputConnection? = ims.currentInputConnection
        override fun info(): EditorInfo? = ims.currentInputEditorInfo
        override fun hide() { runCatching { ims.requestHideSelf(0) } }
        override fun pickIme() {
            runCatching { ims.getSystemService(InputMethodManager::class.java)?.showInputMethodPicker() }
        }
        /** फ़ोन का आवाज़ वाला कीबोर्ड (Google Voice Typing आदि) - मिला तो true */
        override fun voice(): Boolean = runCatching {
            val imm = ims.getSystemService(InputMethodManager::class.java) ?: return@runCatching false
            for (im in imm.enabledInputMethodList) {
                val sub = imm.getEnabledInputMethodSubtypeList(im, true).firstOrNull { it.mode == "voice" } ?: continue
                if (Build.VERSION.SDK_INT >= 28) { ims.switchInputMethod(im.id, sub); return@runCatching true }
            }
            false
        }.getOrDefault(false)
        override fun selectTheme(n: Int) = select(ims, n)
        override fun detached(h: DkPhotoHost) = this@Dk2Switch.detached(h)
    }

    /** test: सब भूलो */
    internal fun reset() {
        host = null
        ref = null
        watched = null
    }
}
