package com.dk.assistant.connect

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 9 दिसंबर 2026 (मालिक: "चलाए गए टूल का नाम और नतीजा स्क्रीन पर कार्ड में दिखे"): [ToolCard] वाला संदेश = यह कार्ड.
 * ऊपर टूल का नाम + पास / फ़ेल / "आपकी हाँ चाहिए", नीचे Google से आया असली नतीजा (फ़ेल = असली गलती). टैप = पूरा / छोटा.
 */
object ToolCardView {
    private const val SHORT = 420

    fun build(c: Context, card: ToolCard.Card, width: Int): View {
        val d = c.resources.displayMetrics.density
        fun px(v: Float) = (v * d).toInt()
        val accent = when {
            card.ask -> 0xFFF5B342.toInt()
            card.ok -> 0xFF3DDC84.toInt()
            else -> 0xFFFF5A5F.toInt()
        }
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(12f), px(10f), px(12f), px(10f))
            background = GradientDrawable().apply {
                cornerRadius = px(14f).toFloat(); setColor(0xFF1B1F27.toInt()); setStroke(px(1.5f), accent)
            }
            layoutParams = LinearLayout.LayoutParams(width, -2)
            addView(TextView(c).apply {
                text = ToolCard.title(card); setTextColor(accent); textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            })
            val full = card.result.ifBlank { "(खाली नतीजा)" }
            val body = TextView(c).apply {
                text = if (full.length > SHORT) full.take(SHORT) + " …" else full
                setTextColor(0xFFE8EAF0.toInt()); textSize = 12.5f; typeface = Typeface.MONOSPACE
                setPadding(0, px(6f), 0, 0); setTextIsSelectable(true)
            }
            addView(body)
            if (full.length > SHORT) {
                var open = false
                setOnClickListener { open = !open; body.text = if (open) full else full.take(SHORT) + " …" }
            }
        }
    }
}
