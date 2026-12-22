package com.dk.assistant.connect

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.R

/**
 * 22 दिसंबर 2026 (मालिक: "कनेक्ट करो बोलूँ तो चैट में कनेक्टर का फ़ोटो + नाम + '+' निशान भेजे"):
 * चैट संदेश `[DK_CONNECT]gmail` = यह कार्ड (कनेक्टर सूची वाली पंक्ति जैसा). "+" = [ConnectorsActivity] उसी कनेक्टर का
 * जोड़ना सीधे शुरू करता है (Google = खाता चुनो + इजाज़त). जुड़ गया = कार्ड पर "✓ जुड़ा".
 */
object ConnectCard {
    const val MARK = "[DK_CONNECT]"

    fun text(id: String): String = MARK + id.trim()

    /** Pure: संदेश में कार्ड है तो कनेक्टर id */
    fun parse(t: String): String? = if (t.startsWith(MARK)) t.removePrefix(MARK).trim().takeIf { Catalog.byId(it) != null } else null

    fun post(id: String) = com.dk.assistant.DKState.addQuiet(text(id))

    fun open(c: Context, id: String) {
        c.startActivity(Intent(c, ConnectorsActivity::class.java).putExtra(ConnectorsActivity.EXTRA_CONNECT, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun build(c: Context, id: String, width: Int): View {
        val def = Catalog.byId(id)
        val px = { v: Float -> (v * c.resources.displayMetrics.density).toInt() }
        val on = def != null && def in ConnectorStore.connected(c)
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(px(12f), px(10f), px(8f), px(10f))
            background = GradientDrawable().apply { cornerRadius = px(14f).toFloat(); setColor(0xFF1B1F27.toInt()); setStroke(px(1f), 0x33FFFFFF) }
            layoutParams = LinearLayout.LayoutParams(width, -2)
            isClickable = true
            setOnClickListener { if (!on) open(c, id) }
        }
        val tile = FrameLayout(c).apply { setBackgroundResource(R.drawable.cn_tile) }
        tile.addView(ImageView(c).apply { setImageResource(ConnectorList.icon(id)); contentDescription = def?.title },
            FrameLayout.LayoutParams(px(26f), px(26f), Gravity.CENTER))
        box.addView(tile, LinearLayout.LayoutParams(px(48f), px(48f)))
        val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(px(12f), 0, px(6f), 0) }
        texts.addView(TextView(c).apply {
            text = (def?.title ?: id) + if (on) "  " + com.dk.assistant.UiLang.s("✓ जुड़ा") else ""
            textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
        })
        texts.addView(TextView(c).apply {
            text = com.dk.assistant.UiLang.s(if (on) def?.sub.orEmpty() else "जोड़ने के लिए + दबाएँ")
            textSize = 12.5f; setTextColor(0x99FFFFFF.toInt()); maxLines = 2
        })
        box.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        if (!on) box.addView(ImageButton(c).apply {
            setImageResource(ConnectorList.actionIcon(false)); setBackgroundColor(0); scaleType = ImageView.ScaleType.CENTER
            contentDescription = com.dk.assistant.UiLang.s("जोड़ो")
            setOnClickListener { open(c, id) }
        }, LinearLayout.LayoutParams(px(44f), px(44f)))
        return box
    }
}
