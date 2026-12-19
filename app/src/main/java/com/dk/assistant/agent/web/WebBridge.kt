package com.dk.assistant.agent.web

import android.webkit.JavascriptInterface

/**
 * 19 दिसंबर 2026 (मालिक: DOM और JS इंटरफेस): वेबसाइट के अंदर का JavaScript DK को सीधे बताता है -
 * URL बदला (pushState / replaceState / hashchange / नया पेज) और DOM बदला (MutationObserver).
 *
 * सुरक्षा: पेज सिर्फ़ ये दो छोटी बातें भेज सकता है; यहाँ से पेज को कुछ नहीं मिलता (कोई password / key / फ़ाइल नहीं).
 * नाम [NAME] से पेज में `window.DKBridge` बनता है ([WebCore.HOOK_JS] इसे लगाता है).
 */
class WebBridge {
    companion object { const val NAME = "DKBridge" }

    @Volatile var url: String = ""
        private set
    @Volatile var urlAt: Long = 0L
        private set
    @Volatile var domAt: Long = 0L
        private set

    @JavascriptInterface
    fun onUrl(u: String?) {
        val s = u.orEmpty().take(2000)
        if (s.isNotBlank() && s != url) { url = s; urlAt = System.currentTimeMillis() }
    }

    @JavascriptInterface
    fun onDom() { domAt = System.currentTimeMillis() }
}
