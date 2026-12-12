package com.dk.assistant.typewriter

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.dk.assistant.R

/**
 * 12 दिसंबर 2026 (मालिक: "कीबोर्ड वन को भी ऐसे ही कर दो"): DK Photo कीबोर्ड जैसा असली serif
 * (Libre Baskerville, OFL) - "serif_bold" = 700, "serif" = 400. फ़ाइल न मिले तो सिस्टम serif.
 */
object TwFonts {
    fun typeface(ctx: Context, id: String): Typeface = when (id) {
        "serif" -> res(ctx, R.font.typewriter_serif) ?: Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        "mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        "sans" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        else -> res(ctx, R.font.typewriter_serif_bold) ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

    private fun res(ctx: Context, id: Int): Typeface? = runCatching { ResourcesCompat.getFont(ctx, id) }.getOrNull()
}
