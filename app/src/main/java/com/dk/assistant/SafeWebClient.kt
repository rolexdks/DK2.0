package com.dk.assistant

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * 2 दिसंबर 2026 (जड़ सुधार): WebView का पेज अलग "renderer" प्रोसेस में चलता है.
 * वह renderer मर जाए (भारी पेज / कम memory / उसका crash) तो Android का नियम है:
 * अगर ऐप [onRenderProcessGone] खुद सँभालकर true न लौटाए, तो Android *पूरे ऐप का प्रोसेस* मार देता है.
 * यही "ऐप अपने आप बंद होकर तुरंत फिर खुलता है" का पक्का कारण था - ब्राउज़र / वेबसाइट Forge /
 * स्टूडियो preview / Google सुझाव वाले WebView पर.
 *
 * अब हर जगह यही client लगता है: renderer मरने पर सिर्फ़ वह WebView हटता है, ऐप चलता रहता है,
 * गलती Inspector की फ़ाइल में लिखी जाती है और स्क्रीन पर साफ़ संदेश दिखता है.
 */
open class SafeWebClient : WebViewClient() {

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        val why = if (detail.didCrash()) "renderer crash" else "memory कम"
        DKLog.d("WebView $why - पूरा ऐप बचाया (पहले यहीं ऐप बंद हो जाता था)")
        try {
            DKBug.report("app", null, "WebView $why - ऐप चालू रखा")
        } catch (e: Throwable) { Quiet.note(e) }
        try {
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            view.destroy()
        } catch (e: Throwable) { Quiet.note(e) }
        try { gone(why) } catch (e: Throwable) { Quiet.note(e) }
        return true
    }

    /** स्क्रीन वाला हिस्सा: संदेश दिखाओ / टूटा हिस्सा हटाओ (UI thread पर ही आता है) */
    open fun gone(why: String) {}
}
