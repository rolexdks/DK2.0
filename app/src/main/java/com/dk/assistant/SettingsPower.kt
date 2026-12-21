package com.dk.assistant

import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.dk.assistant.power.PowerSaver
import com.dk.assistant.power.PowerSaverCore

/**
 * 21 दिसंबर 2026 (मालिक): Settings → "DK पावर सेवर". सबसे ऊपर मुख्य स्विच (दबाते ही पहले भारी सेवाओं की सूची, फिर हाँ =
 * सिर्फ़ वही बंद), नीचे हर सेवा की आज की खपत - सबसे ज़्यादा ऊपर - और हर एक का रोको / चालू करो बटन. [PowerSaver]
 */
internal fun SettingsActivity.secPower() {
    card("DK पावर सेवर", "चालू = सबसे ज़्यादा बैटरी खाने वाली सेवाएँ बंद, हल्की चालू", startOpen = true) { box ->
        val phone = TextView(this).apply { textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); setPadding((4 * dp).toInt(), (4 * dp).toInt(), 0, (4 * dp).toInt()) }
        box.addView(phone)
        val sw = switch(box, "DK पावर सेवर", PowerSaver.on(this))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var refresh: () -> Unit
        sw.setOnCheckedChangeListener { _, want ->
            if (want == PowerSaver.on(this)) return@setOnCheckedChangeListener
            if (!want) {
                val back = PowerSaver.turnOff(this)
                toast(if (back.isEmpty()) "पावर सेवर बंद" else "पावर सेवर बंद - फिर चालू: " + back.joinToString())
                refresh(); return@setOnCheckedChangeListener
            }
            sw.isChecked = false   // पहले सूची दिखाओ, हाँ पर ही चालू
            val heavy = PowerSaverCore.heavy(PowerSaver.rows(this))
            AlertDialog.Builder(this).setTitle(UiLang.s("DK पावर सेवर चालू करें?"))
                .setMessage(UiLang.s(PowerSaverCore.confirmText(heavy, PowerSaver.capacity(this))))
                .setPositiveButton(UiLang.s("चालू करो")) { _, _ ->
                    val off = PowerSaver.turnOn(this)
                    sw.isChecked = true
                    toast(if (off.isEmpty()) "पावर सेवर चालू - कोई भारी सेवा नहीं चल रही थी" else "पावर सेवर चालू - ${off.size} भारी सेवा बंद")
                    refresh()
                }
                .setNegativeButton(UiLang.s("रहने दो"), null).show()
        }
        box.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        refresh = {
            phone.text = PowerSaver.phoneNow(this)
            list.removeAllViews()
            val rows = PowerSaver.rows(this); val cap = PowerSaver.capacity(this)
            val heavy = PowerSaverCore.heavy(rows).map { it.item.key }.toSet()
            label(list, "आज DK की सेवाओं ने लगभग ${PowerSaverCore.mAhText(PowerSaverCore.total(rows))} खाई " +
                "(बैटरी का ${"%.1f".format(PowerSaverCore.pct(PowerSaverCore.total(rows), cap))}%) - सबसे ज़्यादा ऊपर:")
            rows.forEachIndexed { i, r ->
                list.addView(TextView(this).apply {
                    text = PowerSaverCore.line(i + 1, r, cap) + (if (r.item.key in heavy) "  • भारी" else "") + "\n   " + r.item.what
                    textSize = 14f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text); setLineSpacing(0f, 1.15f)
                    setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (2 * dp).toInt())
                })
                row(list, button(if (r.on) "रोको" else "चालू करो") { PowerSaver.setOne(this, r.item.key, !r.on); refresh() })
            }
        }
        refresh()
        row(box, button("हिसाब ताज़ा करें") { refresh() })
        hint(box, "खपत का हिसाब: आज हर सेवा कितनी देर सच में चली × उस काम की औसत खपत (Android ऐप को हर सेवा की असली बैटरी नहीं बताता, " +
            "इसलिए यह अंदाज़ा है)। हिसाब हर दिन नया। सुरक्षा वाली सेवाएँ (कवच, ऐप लॉक, रक्षक, आयरन लॉक) पावर सेवर कभी नहीं रोकता।")
    }
}
