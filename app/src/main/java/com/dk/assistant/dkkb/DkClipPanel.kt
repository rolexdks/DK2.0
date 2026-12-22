package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.dk.assistant.R
import com.dk.assistant.typewriter.TwClip
import com.dk.assistant.typewriter.TwClipStore

/**
 * 22 दिसंबर 2026 (मालिक: "👻 / सब-मिटाओ / ⚙ के पास एक बटन - टैप करो तो टाइप वाले बटन हटें और जितनी कॉपी हैं सब दिखें;
 * पिन का बटन हो (7 दिन), बाकी 24 घंटे में हटें; एक हो तो पूरा, ज़्यादा हों तो नया पहले बड़ा, फिर छोटे-छोटे"):
 * DK कीबोर्ड 2 का 📋 क्लिपबोर्ड पन्ना ([DkClipHistory]). पंक्ति छुई = चिपके, 📌 = पिन / हटाओ पिन, ✕ = हटाओ.
 * नाप [DkKbFit.clipSp] / [DkKbFit.clipLines] से. ऊपर: शीर्षक | सब हटाएँ | ABC (वापस बटन).
 */
@SuppressLint("ViewConstructor")
class DkClipPanel(context: Context, private val serif: Typeface?, private val history: DkClipHistory, private val cb: Cb) : LinearLayout(context) {
    interface Cb {
        fun paste(item: TwClip.Item)
        fun abc()
    }

    private val dp = resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).toInt()

    /** अभी दिख रहे आइटम (test) */
    var shown: List<TwClip.Item> = emptyList()
        private set
    /** हर आइटम की पंक्ति का लिखा (test) */
    val rows = ArrayList<TextView>()
    val pins = ArrayList<TextView>()

    private val list = LinearLayout(context).apply { orientation = VERTICAL }
    val empty = TextView(context).apply {
        text = context.getString(R.string.dkkb_cliplist_empty)
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = serif
        gravity = Gravity.CENTER
        setPadding(px(16f), px(24f), px(16f), px(24f))
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(DKTypewriterKeyboardView.TOOLBAR_BG)
        isClickable = true
        addView(header(), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(HEADER_DP)))
        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun header() = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(12f), 0, px(8f), 0)
        addView(label(context.getString(R.string.dkkb_cliplist_title), 15f, bold = true), LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(label(context.getString(R.string.dkkb_cliplist_clear), 13f).apply {
            setPadding(px(10f), px(6f), px(10f), px(6f))
            setOnClickListener { history.clear(); refresh() }
        })
        addView(label(context.getString(R.string.dkkb_emoji_abc), 14f, bold = true).apply {
            setBackgroundResource(R.drawable.key_round_normal)
            gravity = Gravity.CENTER
            minWidth = px(52f)
            setPadding(px(10f), px(6f), px(10f), px(6f))
            setOnClickListener { cb.abc() }
        })
    }

    private fun label(t: String, sp: Float, bold: Boolean = false) = TextView(context).apply {
        text = t
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = if (bold) Typeface.create(serif, Typeface.BOLD) else serif
        isClickable = true
    }

    /** पन्ना खुला / बदला: सूची दोबारा (नया पहले, पिन वाले भी अपनी जगह) */
    fun refresh(now: Long = System.currentTimeMillis()) {
        shown = history.items()
        list.removeAllViews(); rows.clear(); pins.clear()
        if (shown.isEmpty()) { list.addView(empty); return }
        shown.forEachIndexed { i, it -> list.addView(row(it, i, shown.size, now)) }
    }

    private fun row(item: TwClip.Item, rank: Int, total: Int, now: Long) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(10f), px(6f), px(4f), px(6f))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(if (item.pinned) PIN_BG else ROW_BG); cornerRadius = 10f * dp; setStroke(px(1f), DKTypewriterKeyboardView.DIVIDER)
        }
        layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = px(8f); rightMargin = px(8f); topMargin = px(4f)
        }
        if (item.isImage) {
            val b = item.image?.let { TwClipStore.thumb(it, px(48f)) }
            if (b != null) addView(ImageView(context).apply { setImageBitmap(b); scaleType = ImageView.ScaleType.CENTER_CROP },
                LayoutParams(px(48f), px(48f)).apply { rightMargin = px(8f) })
        }
        val t = TextView(context).apply {
            text = if (item.isImage) context.getString(if (item.shot) R.string.dkkb_clip_shot else R.string.dkkb_clip_image) else item.text
            setTextColor(TypewriterKeyView.INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, DkKbFit.clipSp(rank, total))
            typeface = if (rank == 0) Typeface.create(serif, Typeface.BOLD) else serif
            maxLines = DkKbFit.clipLines(rank, total)
            ellipsize = android.text.TextUtils.TruncateAt.END
            contentDescription = context.getString(R.string.dkkb_clip_paste, text)
        }
        rows += t
        val col = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(t)
            val h = DkKbFit.hoursLeft(item.at, item.pinned, now)
            addView(TextView(context).apply {
                text = context.getString(if (item.pinned) R.string.dkkb_cliplist_pinned_left else R.string.dkkb_cliplist_left, h)
                setTextColor(TypewriterKeyView.INK); alpha = 0.55f
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = serif
            })
        }
        addView(col, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        isClickable = true
        setOnClickListener { cb.paste(item) }
        val pin = TextView(context).apply {
            text = PIN
            alpha = if (item.pinned) 1f else 0.35f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            contentDescription = context.getString(if (item.pinned) R.string.dkkb_cliplist_unpin else R.string.dkkb_cliplist_pin)
            isSelected = item.pinned
            setOnClickListener { history.pin(item.id, !item.pinned); refresh() }
        }
        pins += pin
        addView(pin, LayoutParams(px(40f), px(40f)))
        addView(TextView(context).apply {
            text = "✕"
            setTextColor(TypewriterKeyView.INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            contentDescription = context.getString(R.string.dkkb_cliplist_delete)
            setOnClickListener { history.remove(item.id); refresh() }
        }, LayoutParams(px(36f), px(40f)))
    }

    companion object {
        const val PIN = "📌"
        private const val HEADER_DP = 44f
        private const val ROW_BG = 0xFFFFFFFF.toInt()
        private const val PIN_BG = 0xFFFFF4D6.toInt()
    }
}
