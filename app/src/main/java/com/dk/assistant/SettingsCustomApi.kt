package com.dk.assistant

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

// 15 दिसंबर 2026 (मालिक: "अलग कस्टम API हटाओ, एक ही कस्टम प्रोवाइडर रहे"): पुराना एक-मॉडल वाला "कस्टम API" बॉक्स हटा.
// उसमें सेव API अपने-आप कस्टम प्रोवाइडर में चली जाती हैं ([CustomApi.load] → toProvider).

// ------------------------------------------------------------ 12 दिसंबर 2026 (मालिक): "कस्टम प्रोवाइडर" - [CustomProviderActivity]

/** कार्ड: नई स्क्रीन खोलो + सेव प्रोवाइडर (बदलो / हटाओ). अधूरा ड्राफ़्ट हो तो बटन पर "जारी रखें" */
internal fun SettingsActivity.customProviderSection() {
    card("कस्टम प्रोवाइडर", "अपना कस्टम API जोड़ें — URL + key डालते ही सारे मॉडल अपने-आप, हर एक पर Free / Paid, टिक से चुनें, Test, key पर ताला") { box ->
        val open = button("+ नया कस्टम प्रोवाइडर") { CustomProviderActivity.open(this) }
        box.addView(open)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(list, LinearLayout.LayoutParams(-1, -2))
        fun refresh() {
            open.text = UiLang.s(if (CustomProvider.hasDraft(this, CustomProvider.NEW)) "अधूरा कस्टम प्रोवाइडर — जारी रखें" else "+ नया कस्टम प्रोवाइडर")
            list.removeAllViews()
            val saved = CustomProvider.load(this)
            if (saved.isNotEmpty()) label(list, "सेव किए हुए कस्टम प्रोवाइडर (${saved.size})")
            for (p in saved) {
                val cardBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = com.dk.assistant.ui.Clay.inset(this@customProviderSection, 16f, 3f)
                    val pd = (12 * dp).toInt(); setPadding(pd, pd, pd, pd)
                }
                cardBox.addView(TextView(this).apply { text = p.name.ifBlank { p.pid }; textSize = 15f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text) })
                cardBox.addView(TextView(this).apply {
                    text = UiLang.s("${p.pid} • ${CustomApi.host(p.base)} • ${p.models.size} मॉडल" + if (CustomProvider.hasDraft(this@customProviderSection, p.pid)) " • अधूरा बदलाव" else "")
                    textSize = 12f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub)
                })
                row(cardBox, button("बदलो") { CustomProviderActivity.open(this, p.pid) }, button("हटाओ") {
                    androidx.appcompat.app.AlertDialog.Builder(this).setTitle(UiLang.s("${p.name.ifBlank { p.pid }} हटाएँ?"))
                        .setMessage(UiLang.s("यह प्रोवाइडर, उसके सारे मॉडल और key फ़ोन से मिट जाएँगे।"))
                        .setPositiveButton(UiLang.s("हटाओ")) { _, _ -> CustomProvider.delete(this, p.pid); toast("✓ हटा दिया"); refresh() }
                        .setNegativeButton(UiLang.s("रहने दो"), null).show()
                })
                list.addView(cardBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
            }
        }
        refresh()
        // स्क्रीन से लौटते ही सूची ताज़ा
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycle.addObserver(obs)
        // Settings दोबारा बने (पुराना कार्ड हटा) = पुराना observer भी हटे
        list.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) { lifecycle.removeObserver(obs) }
        })
        hint(box, "पहले वाली \"कस्टम API\" यहीं आ गई है। सेव के बाद हर मॉडल चैट, कोडिंग एजेंट, DK Computer और लाइव के मॉडल-चयन में — कोई मॉडल न चुना हो तो यही पहले (fallback)। भरी जानकारी हर बदलाव पर फ़ोन में ड्राफ़्ट बनकर रहती है — सिर्फ़ सेव से मिटती है।")
    }
}
