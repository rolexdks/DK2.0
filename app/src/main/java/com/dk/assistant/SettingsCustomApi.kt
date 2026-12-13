package com.dk.assistant

import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

// ------------------------------------------------------------ 8 दिसंबर 2026 (मालिक): कस्टम API का एक ही बॉक्स - [CustomApi]

/**
 * एक बॉक्स (नाम / कंपनी, base URL, मॉडल का नाम, API key) → Test (असली छोटी request) → सफल हो तभी Save.
 * Save = नीचे सूची में कार्ड (नाम, कंपनी, मॉडल) + बॉक्स फिर खाली. हर कार्ड पर सिर्फ़ एक Remove (पूछकर, key पूरी मिटती है).
 * 10 पूरे = बॉक्स बंद + साफ़ संदेश. अलग "fallback का क्रम" हिस्से में ↑ / ↓ से क्रम (ऊपर वाली पहले चलती है).
 * ये खाने Settings के आम "सेव" बटन वाली key-सूची में नहीं - सिर्फ़ यहीं के Save से, key सीधे ताले में.
 */
internal fun SettingsActivity.customApiSection() {
    card("कस्टम API (अपनी API)", "कोई भी OpenAI-compatible API: नाम / कंपनी, base URL, मॉडल का नाम और API key — ज़्यादा से ज़्यादा ${CustomApi.MAX}") { box ->
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(form, LinearLayout.LayoutParams(-1, -2))
        val name = field(form, "नाम / कंपनी", "", "जैसे: Mistral, Together, मेरा सर्वर", card = false)
        val base = field(form, "Base URL (सर्वर का पता)", "", "https://api.example.com/v1", card = false)
        val model = field(form, "Model name (मॉडल का नाम)", "", "जैसे: mistral-small-latest", card = false)
        val key = field(form, "API key", "", "उसी कंपनी की API key (स्क्रीन पर •••• दिखेगी)", secret = true, card = false)
        val status = TextView(this).apply { textSize = 13f; setPadding((4 * dp).toInt(), (8 * dp).toInt(), 0, 0) }
        lateinit var save: Button
        var tested = false
        fun setSave(on: Boolean) { tested = on; save.isEnabled = on; save.alpha = if (on) 1f else 0.4f }
        val test = button("Test (जाँच)") { }
        save = button("Save (सेव)") { }
        row(form, test, save)
        form.addView(status)
        setSave(false)
        // कुछ भी बदला = फिर से Test ज़रूरी
        val reset = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) { if (tested) { setSave(false); status.text = UiLang.s("बदलाव हुआ — फिर से Test करें") } }
        }
        listOf(name, base, model, key).forEach { it.addTextChangedListener(reset) }
        val full = TextView(this).apply {
            textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text); text = UiLang.s(CustomApi.FULL_TEXT)
            setPadding((4 * dp).toInt(), (8 * dp).toInt(), 0, 0)
        }
        box.addView(full)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(list, LinearLayout.LayoutParams(-1, -2))
        val order = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(order, LinearLayout.LayoutParams(-1, -2))

        fun refresh() {
            val saved = CustomApi.load(this)
            val open = CustomApi.canAdd(saved)
            listOf<View>(name, base, model, key, test).forEach { it.isEnabled = open }
            form.alpha = if (open) 1f else 0.45f
            if (!open) setSave(false)
            full.visibility = if (open) View.GONE else View.VISIBLE
            list.removeAllViews()
            if (saved.isNotEmpty()) label(list, "सेव की हुई कस्टम API (${saved.size}/${CustomApi.MAX})")
            for (m in saved) customApiCardView(list, m) { refresh() }
            order.removeAllViews()
            if (saved.size > 1) customApiOrder(order, saved) { refresh() }
        }

        test.setOnClickListener {
            val b = base.text.toString(); val m = model.text.toString(); val k = key.text.toString()
            CustomApi.problem(b, m).takeIf { it.isNotEmpty() }?.let { status.text = UiLang.s("✗ $it"); setSave(false); return@setOnClickListener }
            status.text = UiLang.s("जाँच हो रही है…"); test.isEnabled = false; setSave(false)
            lifecycleScope.launch {
                val why = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { CustomApi.test(b, m, k) }
                test.isEnabled = CustomApi.canAdd(CustomApi.load(this@customApiSection))
                if (why.isEmpty()) { status.text = UiLang.s("✓ API चली (${m.trim()}) — अब Save दबाएँ"); setSave(true) }
                else { status.text = UiLang.s("✗ $why"); setSave(false) }
            }
        }
        save.setOnClickListener {
            if (!tested) return@setOnClickListener
            if (!CustomApi.save(this, name.text.toString(), base.text.toString(), model.text.toString(), key.text.toString())) {
                toast(CustomApi.FULL_TEXT); refresh(); return@setOnClickListener
            }
            listOf(name, base, model, key).forEach { it.setText("") }
            setSave(false)
            status.text = UiLang.s("✓ सेव हुई — चैट, कोडिंग एजेंट, DK कंप्यूटर और fallback में चुन सकते हैं")
            refresh()
        }
        refresh()
        hint(box, "key सिर्फ़ इसी फ़ोन में, ताले (encrypted) में रहती है — DK सर्वर को नहीं जाती, log में नहीं छपती। " +
            "कोई API न चले (429, 401, 5xx, timeout) तो अपने-आप अगली पर — कौन चली, यह छोटे संदेश में दिखता है।")
    }
}

/** सूची का एक कार्ड: नाम, कंपनी, मॉडल + सिर्फ़ एक Remove (पूछकर) */
private fun SettingsActivity.customApiCardView(list: LinearLayout, m: CustomApi.Meta, changed: () -> Unit) {
    val cardBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = com.dk.assistant.ui.Clay.inset(this@customApiCardView, 16f, 3f)
        val p = (12 * dp).toInt(); setPadding(p, p, p, p)
    }
    cardBox.addView(TextView(this).apply { text = CustomApi.label(m); textSize = 15f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text) })
    cardBox.addView(TextView(this).apply { text = UiLang.s(CustomApi.cardSub(m)); textSize = 12f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub) })
    cardBox.addView(TextView(this).apply {
        text = UiLang.s("API key: " + CustomApi.masked(Prefs.raw(this@customApiCardView, CustomApi.keyPref(m.id))))
        textSize = 12f; setTextColor(com.dk.assistant.ui.ClayTheme.t.gray)
    })
    row(cardBox, button("Remove (हटाओ)") {
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle(UiLang.s("${CustomApi.label(m)} हटाएँ?"))
            .setMessage(UiLang.s("यह कस्टम API और उसकी key फ़ोन से पूरी तरह मिट जाएगी।"))
            .setPositiveButton(UiLang.s("हटाओ")) { _, _ -> CustomApi.delete(this, m.id); toast("✓ हटा दी"); changed() }
            .setNegativeButton(UiLang.s("रहने दो"), null).show()
    })
    val lp = LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() }
    list.addView(cardBox, lp)
}

/** fallback का क्रम: ऊपर वाली पहले, फेल हो तो अगली (↑ / ↓ से खिसकाओ) */
private fun SettingsActivity.customApiOrder(box: LinearLayout, saved: List<CustomApi.Meta>, changed: () -> Unit) {
    label(box, "Fallback का क्रम (ऊपर वाली पहले चलती है, फेल हो तो अगली)")
    saved.forEachIndexed { i, m ->
        val t = TextView(this).apply {
            text = "${i + 1}. ${CustomApi.label(m)} • ${m.model}"; textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text)
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val up = button("↑") { CustomApi.reorder(this, m.id, -1); changed() }.apply { isEnabled = i > 0; alpha = if (i > 0) 1f else 0.35f }
        val down = button("↓") { CustomApi.reorder(this, m.id, 1); changed() }.apply { isEnabled = i < saved.lastIndex; alpha = if (i < saved.lastIndex) 1f else 0.35f }
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (6 * dp).toInt(), 0, 0) }
        r.addView(t, LinearLayout.LayoutParams(0, (40 * dp).toInt(), 1f))
        r.addView(up, LinearLayout.LayoutParams((48 * dp).toInt(), (40 * dp).toInt()).apply { marginEnd = (6 * dp).toInt() })
        r.addView(down, LinearLayout.LayoutParams((48 * dp).toInt(), (40 * dp).toInt()))
        box.addView(r)
    }
}

// ------------------------------------------------------------ 12 दिसंबर 2026 (मालिक): "कस्टम प्रोवाइडर" - [CustomProviderActivity]

/** कार्ड: नई स्क्रीन खोलो + सेव प्रोवाइडर (बदलो / हटाओ). अधूरा ड्राफ़्ट हो तो बटन पर "जारी रखें" */
internal fun SettingsActivity.customProviderSection() {
    card("कस्टम प्रोवाइडर", "अपना कस्टम API जोड़ें — एक प्रोवाइडर में कई मॉडल (मॉडल लाओ), रीज़निंग / इमेज, हेडर") { box ->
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
        hint(box, "सेव के बाद हर मॉडल चैट, कोडिंग एजेंट, DK Computer और लाइव के मॉडल-चयन में। भरी जानकारी हर बदलाव पर फ़ोन में ड्राफ़्ट बनकर रहती है — सिर्फ़ सेव से मिटती है।")
    }
}
