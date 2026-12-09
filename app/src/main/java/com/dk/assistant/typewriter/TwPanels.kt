package com.dk.assistant.typewriter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 9 दिसंबर 2026: बटनों की जगह खुलने वाले पैनल - 😊 इमोजी (+ 📋 क्लिपबोर्ड), भाषाएँ (भाषा पर लंबा दबाना).
 * कीबोर्ड की ट्रे जितने बड़े, उसी थीम के रंग में; ऊपर की पट्टी दिखती रहती है.
 */
object TwPanels {
    private fun bg(c: Context, color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r * c.resources.displayMetrics.density }

    private fun chip(c: Context, t: String, theme: TwTheme, sel: Boolean, onClick: () -> Unit): TextView = TextView(c).apply {
        val d = c.resources.displayMetrics.density
        text = t
        textSize = 18f
        gravity = Gravity.CENTER
        setTextColor(if (sel) 0xFFFFFFFF.toInt() else theme.stripInk)
        background = bg(c, if (sel) theme.accent else 0x00000000, 18f)
        setPadding((10 * d).toInt(), (4 * d).toInt(), (10 * d).toInt(), (4 * d).toInt())
        setOnClickListener { onClick() }
    }

    private fun frame(c: Context, theme: TwTheme): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(c, TwTheme.mix(theme.strip, 0xFFFFFFFF.toInt(), 0.2f), 14f)
        elevation = 6f * c.resources.displayMetrics.density
        isClickable = true
    }

    /** इमोजी + क्लिपबोर्ड. tab = "clip" से सीधे क्लिपबोर्ड */
    fun emoji(
        c: Context, theme: TwTheme, recent: List<String>, clips: List<TwClip.Item>?, startClip: Boolean,
        onEmoji: (String) -> Unit, onClip: (TwClip.Item) -> Unit, onClearClips: () -> Unit, onDelete: () -> Unit, onClose: () -> Unit,
        onPin: (TwClip.Item) -> Unit = {}, onRemove: (TwClip.Item) -> Unit = {}, thumb: (String) -> Bitmap? = { null }, clearLabel: String = "1 घंटे",
        refresh: () -> List<TwClip.Item> = { clips.orEmpty() },
    ): View {
        val d = c.resources.displayMetrics.density
        val root = frame(c, theme)
        val tabs = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val tabScroll = HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(tabs) }
        val body = FrameLayout(c)
        val bar = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(chip(c, "ABC", theme, false) { onClose() })
        bar.addView(tabScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(chip(c, "⌫", theme, false) { onDelete() })
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (40 * d).toInt()))
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val cats = ArrayList<Pair<String, List<String>>>()
        if (recent.isNotEmpty()) cats.add("🕘" to recent)
        cats.addAll(TwEmoji.CATS)
        var cur = if (startClip && clips != null) -1 else 0
        fun show() {
            body.removeAllViews()
            tabs.removeAllViews()
            cats.forEachIndexed { i, (icon, _) -> tabs.addView(chip(c, icon, theme, i == cur) { cur = i; show() }) }
            if (clips != null) tabs.addView(chip(c, "📋", theme, cur == -1) { cur = -1; show() })
            val sc = ScrollView(c)
            if (cur == -1) {
                val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding((8 * d).toInt(), 0, (8 * d).toInt(), (8 * d).toInt()) }
                // 9 दिसंबर 2026 (मालिक: "पिछले 20 कॉपी - टेक्स्ट और इमेज, नया पहले, पिन और हटाने के साथ")
                val list = refresh().take(TwClip.PANEL_MAX)
                if (list.isEmpty()) col.addView(TextView(c).apply {
                    text = "क्लिपबोर्ड खाली है - कुछ कॉपी करें ($clearLabel तक यहाँ रहेगा, 📌 पिन वाला हमेशा; सिर्फ़ फ़ोन में)"
                    setTextColor(theme.stripInk); textSize = 14f; setPadding(0, (12 * d).toInt(), 0, 0)
                })
                list.forEach { item ->
                    val row = LinearLayout(c).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        background = bg(c, TwTheme.mix(theme.strip, 0xFF000000.toInt(), 0.06f), 10f)
                        setPadding((10 * d).toInt(), (6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt())
                        setOnClickListener { onClip(item) }
                    }
                    val img = item.image?.let { thumb(it) }
                    if (img != null) row.addView(ImageView(c).apply {
                        setImageBitmap(img); scaleType = ImageView.ScaleType.CENTER_CROP
                        clipToOutline = true; background = bg(c, 0xFFDDD5C4.toInt(), 6f)
                    }, LinearLayout.LayoutParams((56 * d).toInt(), (40 * d).toInt()).apply { rightMargin = (10 * d).toInt() })
                    row.addView(TextView(c).apply {
                        text = when {
                            item.isImage && item.shot -> "स्क्रीनशॉट"
                            item.isImage -> item.text.ifBlank { "इमेज" }
                            else -> item.text.take(160)
                        }
                        maxLines = 2
                        textSize = 15f
                        typeface = Typeface.SERIF
                        setTextColor(theme.stripInk)
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(chip(c, "📌", theme, item.pinned) { onPin(item); show() })
                    row.addView(chip(c, "✕", theme, false) { onRemove(item); show() })
                    col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (6 * d).toInt() })
                }
                if (list.isNotEmpty()) col.addView(chip(c, "सब हटाएँ", theme, false) { onClearClips(); show() })
                sc.addView(col)
            } else {
                val items = cats[cur.coerceIn(0, cats.lastIndex)].second
                val grid = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
                val perRow = 8
                items.chunked(perRow).forEach { rowItems ->
                    val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
                    rowItems.forEach { e ->
                        row.addView(TextView(c).apply {
                            text = e; textSize = 24f; gravity = Gravity.CENTER
                            setOnClickListener { onEmoji(e) }
                        }, LinearLayout.LayoutParams(0, (44 * d).toInt(), 1f))
                    }
                    repeat(perRow - rowItems.size) { row.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f)) }
                    grid.addView(row)
                }
                sc.addView(grid)
            }
            body.addView(sc)
        }
        show()
        return root
    }

    /** भाषा पर लंबा दबाना: पूरी सूची (चालू भाषाएँ ऊपर, ✓ = अभी वाली) + Settings */
    fun languages(c: Context, theme: TwTheme, on: List<TwLang>, cur: TwLang, onPick: (TwLang) -> Unit, onManage: () -> Unit, onClose: () -> Unit): View {
        val d = c.resources.displayMetrics.density
        val root = frame(c, theme)
        val head = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding((14 * d).toInt(), 0, (6 * d).toInt(), 0) }
        head.addView(TextView(c).apply { text = "भाषा चुनें"; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(theme.stripInk) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(chip(c, "✕", theme, false) { onClose() })
        root.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (42 * d).toInt()))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding((8 * d).toInt(), 0, (8 * d).toInt(), (8 * d).toInt()) }
        val all = on + TwLang.values().filter { it !in on }
        all.forEach { l ->
            col.addView(TextView(c).apply {
                text = (if (l == cur) "✓  " else "     ") + l.title + if (l in on) "" else "   (+ जोड़ें)"
                textSize = 16f
                setTextColor(theme.stripInk)
                setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
                if (l == cur) background = bg(c, (theme.accent and 0xFFFFFF) or 0x2A000000, 10f)
                setOnClickListener { onPick(l) }
            })
        }
        col.addView(chip(c, "भाषाएँ संभालें (Settings)", theme, false) { onManage() })
        root.addView(ScrollView(c).apply { addView(col) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }
}
