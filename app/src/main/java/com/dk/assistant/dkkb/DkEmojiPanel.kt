package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.R
import com.dk.assistant.typewriter.TwPrefs

/**
 * 12 दिसंबर 2026 (मालिक: "इमोजी पर टैप करें तो ऊपर अलग-अलग कैटेगरी हों, जिस पर टैप करो उसके सारे इमोजी दिखें"):
 * DK कीबोर्ड 2 का पूरा इमोजी पन्ना - ऊपर कैटेगरी (🕘 हाल के + [DkEmoji.CATS] की 9), बीच में खिसकने वाली जाली (सब इमोजी),
 * नीचे ABC | स्पेस | ⌫. बटन असली raster PNG (key_pill / key_space / key_red / key_round) - कोई Canvas आकृति नहीं.
 * हाल के इमोजी KB1 वाली ही जगह ([TwPrefs.EMOJI_RECENT]) में.
 */
@SuppressLint("ViewConstructor")
class DkEmojiPanel(context: Context, private val serif: Typeface?, private val cb: Cb) : LinearLayout(context) {
    interface Cb {
        fun emoji(e: String)
        fun delete()
        fun space()
        fun abc()
    }

    private val dp = resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).toInt()

    /** 0 = हाल के, 1.. = [DkEmoji.CATS] */
    var cat = 1
        private set
    var shown: List<String> = emptyList()
        private set

    val tabs = ArrayList<TextView>()
    private val tabRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val title = TextView(context).apply {
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = serif
        setPadding(px(14f), px(2f), px(14f), 0)
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val t = (convertView as? TextView) ?: TextView(context).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, EMOJI_SP)
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(CELL_DP))
            }
            t.text = shown[position]
            t.contentDescription = shown[position]
            return t
        }
    }

    val grid = GridView(context).apply {
        numColumns = GridView.AUTO_FIT
        columnWidth = px(CELL_DP)
        stretchMode = GridView.STRETCH_COLUMN_WIDTH
        isVerticalScrollBarEnabled = true
        adapter = this@DkEmojiPanel.adapter
        setOnItemClickListener { _, _, pos, _ -> pick(shown[pos]) }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(DKTypewriterKeyboardView.TOOLBAR_BG)
        isClickable = true
        tabs += tab("🕘", 0)
        DkEmoji.CATS.forEachIndexed { i, c -> tabs += tab(c.icon, i + 1) }
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(TAB_DP + 6f)))
        addView(title, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(grid, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bottomRow(), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(BOTTOM_DP)))
    }

    /** पन्ना खुलते समय: हाल के हों तो वही, नहीं तो चेहरे */
    fun open() = select(if (recent().isEmpty()) 1 else 0)

    fun select(i: Int) {
        cat = i.coerceIn(0, DkEmoji.CATS.size)
        shown = if (cat == 0) recent() else visible(cat - 1)
        title.text = if (cat == 0) context.getString(R.string.dkkb_emoji_recent) else context.getString(DkEmoji.CATS[cat - 1].name)
        tabs.forEachIndexed { n, t ->
            if (n == cat) t.setBackgroundResource(R.drawable.key_round_normal) else t.background = null
            t.alpha = if (n == cat) 1f else TAB_OFF_ALPHA
        }
        adapter.notifyDataSetChanged()
        grid.setSelection(0)
    }

    private val glyph = android.graphics.Paint()
    private val cache = HashMap<Int, List<String>>()

    /** सिर्फ़ वही इमोजी जो इस फ़ोन का फ़ॉन्ट दिखा सकता है (पुराने Android पर खाली डिब्बे नहीं) */
    fun visible(i: Int): List<String> = cache.getOrPut(i) {
        val l = DkEmoji.CATS[i].list
        val ok = l.filter { runCatching { glyph.hasGlyph(it) }.getOrDefault(true) }
        if (ok.size < l.size / 4) l else ok
    }

    fun recent(): List<String> = DkEmoji.parseRecent(TwPrefs.str(context, TwPrefs.EMOJI_RECENT))

    fun pick(e: String) {
        TwPrefs.set(context, TwPrefs.EMOJI_RECENT, DkEmoji.pushRecent(recent(), e).joinToString(" "))
        cb.emoji(e)
    }

    private fun tab(icon: String, i: Int) = TextView(context).apply {
        text = icon
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TAB_SP)
        isClickable = true
        contentDescription = if (i == 0) context.getString(R.string.dkkb_emoji_recent) else context.getString(DkEmoji.CATS[i - 1].name)
        setOnClickListener { select(i) }
        tabRow.addView(this, LayoutParams(px(TAB_DP), px(TAB_DP)).apply { leftMargin = px(3f); rightMargin = px(3f) })
    }

    private fun bottomRow() = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(10f), 0, px(10f), px(4f))
        addView(TextView(context).apply {
            text = context.getString(R.string.dkkb_emoji_abc)
            gravity = Gravity.CENTER
            setTextColor(TypewriterKeyView.INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = serif
            setBackgroundResource(R.drawable.key_pill_normal)
            isClickable = true
            contentDescription = context.getString(R.string.dkkb_emoji_abc)
            setOnClickListener { cb.abc() }
        }, LayoutParams(0, px(KEY_H_DP), 1.4f).apply { rightMargin = px(6f) })
        addView(View(context).apply {
            setBackgroundResource(R.drawable.key_space_normal)
            isClickable = true
            contentDescription = context.getString(R.string.dkkb_space)
            setOnClickListener { cb.space() }
        }, LayoutParams(0, px(KEY_H_DP * 0.86f), 4.4f).apply { rightMargin = px(6f) })
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_backspace)
            setColorFilter(android.graphics.Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(px(10f), px(10f), px(10f), px(10f))
            setBackgroundResource(R.drawable.key_red_normal)
            isClickable = true
            contentDescription = context.getString(R.string.dkkb_delete)
            setOnClickListener { cb.delete() }
        }, LayoutParams(0, px(KEY_H_DP), 1.4f))
    }

    companion object {
        private const val TAB_DP = 40f
        private const val TAB_SP = 20f
        private const val TAB_OFF_ALPHA = 0.7f
        private const val CELL_DP = 42f
        private const val EMOJI_SP = 25f
        private const val BOTTOM_DP = 54f
        private const val KEY_H_DP = 44f
    }
}
