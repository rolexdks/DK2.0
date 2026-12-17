package com.dk.assistant.typewriter

import android.content.Context
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.dk.assistant.dkkb.DkPhotoHost

/**
 * DK कीबोर्ड की Android सेवा.
 * 17 दिसंबर 2026 (मालिक: "KB1 को पूरी तरह से हटा दो. KB2 ही रखो, सिर्फ़"): DK कीबोर्ड 1 (TwKeyboardView + फ़ोटो परतें) हटा.
 * यह सेवा अब सीधे DK कीबोर्ड 2 ([DkPhotoHost]) दिखाती है - हर Android (8 भी) पर, बिना component factory / view बदलने के.
 * class का नाम वही रखा है ताकि फ़ोन में पहले से चालू कीबोर्ड चालू ही रहे (दोबारा चुनना न पड़े).
 * लिखा हुआ टेक्स्ट कभी लॉग / सेव नहीं होता.
 */
class TwKeyboardService : InputMethodService() {
    private var host: DkPhotoHost? = null

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val h = host ?: DkPhotoHost(this, ime).also { host = it }
        (h.parent as? ViewGroup)?.removeView(h)
        h.applyPrefs()
        return h
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        host?.let { it.applyPrefs(); it.check() }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        host?.post { host?.requestLayout() }
    }

    override fun onDestroy() {
        host?.release()
        host = null
        super.onDestroy()
    }

    /** test: अभी लगा KB2 */
    internal fun current(): DkPhotoHost? = host

    private val ime = object : DkPhotoHost.Ime {
        override fun ic(): InputConnection? = currentInputConnection
        override fun info(): EditorInfo? = currentInputEditorInfo
        override fun hide() { runCatching { requestHideSelf(0) } }
        override fun pickIme() {
            runCatching { getSystemService(InputMethodManager::class.java)?.showInputMethodPicker() }
        }
        /** फ़ोन का आवाज़ वाला कीबोर्ड (Google Voice Typing आदि) - मिला तो true */
        override fun voice(): Boolean = runCatching {
            val imm = getSystemService(InputMethodManager::class.java) ?: return@runCatching false
            for (im in imm.enabledInputMethodList) {
                val sub = imm.getEnabledInputMethodSubtypeList(im, true).firstOrNull { it.mode == "voice" } ?: continue
                if (Build.VERSION.SDK_INT >= 28) { switchInputMethod(im.id, sub); return@runCatching true }
            }
            false
        }.getOrDefault(false)
    }

    companion object {
        fun enabled(c: Context): Boolean {
            val imm = c.getSystemService(InputMethodManager::class.java) ?: return false
            return imm.enabledInputMethodList.any { it.packageName == c.packageName && it.serviceName == TwKeyboardService::class.java.name }
        }

        fun isDefault(c: Context): Boolean {
            val id = android.provider.Settings.Secure.getString(c.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
            val cn = android.content.ComponentName.unflattenFromString(id) ?: return false
            return cn.packageName == c.packageName && cn.className == TwKeyboardService::class.java.name
        }
    }
}
