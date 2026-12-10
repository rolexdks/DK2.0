package com.dk.assistant.typewriter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * 10 दिसंबर 2026 (मालिक: "keyboard वैसा ही दिखे जैसा chrome render की image में - बटन और mechanism वैसे ही"):
 * render से काटी गई असली तस्वीरें (assets/kb/skin, हर एक 1MB से बहुत छोटी):
 * [plate] = क्रीम ढाँचा + ब्रश्ड स्टील + टाइपबार का पंखा + छड़ + हुक + नीचे स्प्रिंग/रोलर (बिना बटन),
 * [round] = गोल क्रोम-अँगूठी वाला क्रीम बटन, [pill] = क्रीम गोली, [red] = लाल काँच वाला ⌫.
 * अक्षर / आइकन ऊपर से कोड में बनते हैं. कोई तस्वीर न खुले तो null -> पुराना vector रूप.
 */
class TwSkin(val plate: Bitmap, val round: Bitmap, val pill: Bitmap, val red: Bitmap) {
    companion object {
        /** प्लेट की तस्वीर के तीन आड़े हिस्से (ऊँचाई का अंश): ऊपर पंखा+छड़ | बीच खाली स्टील | नीचे स्प्रिंग+किनारा */
        const val PLATE_TOP = 0.40f
        const val PLATE_BOTTOM = 0.80f
        /** प्लेट में छड़ का केंद्र (ऊँचाई का अंश) */
        const val PLATE_RAIL = 0.31f
        private const val DIR = "kb/skin/"

        @Volatile private var cached: TwSkin? = null
        @Volatile private var failed = false

        fun load(c: Context): TwSkin? {
            cached?.let { return it }
            if (failed) return null
            val s = runCatching {
                fun bmp(n: String): Bitmap = c.assets.open(DIR + n).use { BitmapFactory.decodeStream(it) }
                    ?: error("decode $n")
                TwSkin(bmp("plate.webp"), bmp("key_round.webp"), bmp("key_pill.webp"), bmp("key_red.webp"))
            }.getOrNull()
            if (s == null) failed = true else cached = s
            return s
        }
    }
}
