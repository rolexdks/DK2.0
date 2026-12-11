package com.dk.assistant.dk2kb

import android.app.AppComponentFactory
import android.app.Service
import android.content.Intent
import android.inputmethodservice.InputMethodService
import androidx.annotation.RequiresApi

/**
 * 11 दिसंबर 2026: ऐप का component factory - Android का अपना [AppComponentFactory] (super ही सब बनाता है, बर्ताव वही).
 * androidx CoreComponentFactory RestrictedApi है (lint error), और ऐप में उसका CompatWrapped कहीं इस्तेमाल नहीं होता.
 * बस DK कीबोर्ड 1 की सेवा बनते ही उसका object [Dk2Switch] को देता है, ताकि थीम 2 पर उसी सेवा में DK कीबोर्ड 2 लगे.
 * Android 9 (API 28) से; उससे पुराने पर यह class कभी load नहीं होती (थीम कार्ड पर नोट).
 */
@RequiresApi(28)
class Dk2ComponentFactory : AppComponentFactory() {
    override fun instantiateService(cl: ClassLoader, className: String, intent: Intent?): Service {
        val s = super.instantiateService(cl, className, intent)
        if (className == KB1_SERVICE && s is InputMethodService) runCatching { Dk2Switch.attach(s) }
        return s
    }

    companion object {
        const val KB1_SERVICE = "com.dk.assistant.typewriter.TwKeyboardService"
    }
}
