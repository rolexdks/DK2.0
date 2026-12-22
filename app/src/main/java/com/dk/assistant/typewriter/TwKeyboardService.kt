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

    /**
     * 22 दिसंबर 2026 (मालिक: "पासवर्ड डालने की जगह पर सेव पासवर्ड भी दिखें, ईमेल जैसे"): Android 11+ का inline Autofill -
     * फ़ोन का पासवर्ड मैनेजर (Google / Samsung) अपने सेव पासवर्ड / ईमेल की चिप देता है, DK उसे पट्टी में दिखाता है
     * ([DkPhotoHost.showInline]). पासवर्ड DK के पास कभी नहीं आता - चिप छूने पर Autofill खुद भरता है.
     */
    @androidx.annotation.RequiresApi(30)
    override fun onCreateInlineSuggestionsRequest(uiExtras: android.os.Bundle): android.view.inputmethod.InlineSuggestionsRequest? = runCatching {
        val d = resources.displayMetrics.density
        val style = androidx.autofill.inline.UiVersions.newStylesBuilder()
            .addStyle(androidx.autofill.inline.v1.InlineSuggestionUi.newStyleBuilder().build()).build()
        val spec = android.widget.inline.InlinePresentationSpec.Builder(
            android.util.Size((80 * d).toInt(), (32 * d).toInt()), android.util.Size((260 * d).toInt(), (40 * d).toInt()),
        ).setStyle(style).build()
        android.view.inputmethod.InlineSuggestionsRequest.Builder(listOf(spec)).setMaxSuggestionCount(INLINE_MAX).build()
    }.getOrNull()

    @androidx.annotation.RequiresApi(30)
    override fun onInlineSuggestionsResponse(response: android.view.inputmethod.InlineSuggestionsResponse): Boolean {
        val h = host ?: return false
        val list = response.inlineSuggestions
        if (list.isEmpty()) { h.showInline(emptyList()); return true }
        val out = arrayOfNulls<View>(list.size)
        var left = list.size
        val size = android.util.Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        list.forEachIndexed { i, s ->
            runCatching {
                s.inflate(this, size, mainExecutor) { v ->
                    out[i] = v
                    if (--left == 0) h.showInline(out.filterNotNull())
                }
            }.onFailure { if (--left == 0) h.showInline(out.filterNotNull()) }
        }
        return true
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
        const val INLINE_MAX = 6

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
