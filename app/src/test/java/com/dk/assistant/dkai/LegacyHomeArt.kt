package com.dk.assistant.dkai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import java.io.File

/**
 * 27 दिसंबर 2026 (मालिक: "होम के सभी पुराने कैरेक्टर और उनकी तस्वीरें पूरी तरह हटाओ"): पुराने 8 कैरेक्टर + 3 ऑर्ब और
 * उनकी 2048px HQ WebP अब ऐप / repo में नहीं. पर HQ डाउनलोड, फुल-स्क्रीन फोटो, पलक (rig) और stage वाला कोड अब भी है
 * (इंटरनेट वाले अवतार का रास्ता) - उसके पुराने टेस्ट कमज़ोर न हों, इसलिए यहाँ सिर्फ़ टेस्ट के लिए:
 *  - [ALL] = पुराने 11 की वही परिभाषाएँ (सिर्फ़ डेटा, कोई तस्वीर नहीं)
 *  - [hq] = उसी नाप (2048x2048) की नकली HQ: गहरा नीला पीछा + मालिक के नए कैरेक्टर की असली PNG बीच में (HQ_CHAR हिस्से में)
 */
object LegacyHomeArt {
    val ALL = listOf(
        HomeAvatars.Avatar("dk_art_hearts", "दिल वाली", "girl", "dk_art_hearts.png", "dk_art_hearts", subject = listOf(0.22f, 0f, 0.82f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.47f, 0.40f), hqFace = listOf(0.33f, 0.22f, 0.62f, 0.58f),
            rig = CharacterRig.square(0.373f, 0.353f, 0.066f, 0.044f, 0.514f, 0.371f, 0.066f, 0.044f)),
        HomeAvatars.Avatar("dk_art_headphone_orb", "हेडफ़ोन", "girl", "dk_art_headphone_orb.png", "dk_art_headphone_orb", subject = listOf(0.14f, 0f, 0.86f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.50f, 0.46f), hqFace = listOf(0.32f, 0.33f, 0.70f, 0.62f)),
        HomeAvatars.Avatar("dk_art_glasses_bun", "चश्मा", "girl", "dk_art_glasses_bun.png", "dk_art_glasses_bun", subject = listOf(0.2f, 0.05f, 0.85f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.49f, 0.50f), hqFace = listOf(0.32f, 0.33f, 0.66f, 0.66f),
            rig = CharacterRig.square(0.409f, 0.481f, 0.085f, 0.053f, 0.563f, 0.503f, 0.085f, 0.053f)),
        HomeAvatars.Avatar("dk_art_cat_ears", "बिल्ली-कान", "girl", "dk_art_cat_ears.png", "dk_art_cat_ears", subject = listOf(0.15f, 0f, 0.85f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.48f, 0.40f), hqFace = listOf(0.32f, 0.27f, 0.64f, 0.55f),
            rig = CharacterRig.square(0.533f, 0.355f, 0.075f, 0.040f)),
        HomeAvatars.Avatar("dk_art_glasses_dark", "चश्मा (काली)", "girl", "dk_art_glasses_dark.png", "dk_art_glasses_dark", subject = listOf(0.12f, 0f, 0.92f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.42f, 0.43f), hqFace = listOf(0.23f, 0.27f, 0.60f, 0.62f),
            rig = CharacterRig.square(0.323f, 0.382f, 0.066f, 0.040f, 0.442f, 0.422f, 0.066f, 0.040f)),
        HomeAvatars.Avatar("dk_art_butterfly_headphones", "तितली + हेडफ़ोन", "girl", "dk_art_butterfly_headphones.png", "dk_art_butterfly_headphones", subject = listOf(0.2f, 0f, 0.86f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.56f, 0.36f), hqFace = listOf(0.36f, 0.24f, 0.70f, 0.48f)),
        HomeAvatars.Avatar("dk_art_sleepy", "नींद वाली", "girl", "dk_art_sleepy.png", "dk_art_sleepy", subject = listOf(0.2f, 0f, 0.92f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.53f, 0.47f), hqFace = listOf(0.38f, 0.32f, 0.72f, 0.64f)),
        HomeAvatars.Avatar("dk_art_butterfly_girl", "तितली वाली", "girl", "dk_art_butterfly_girl.png", "dk_art_butterfly_girl", subject = listOf(0.15f, 0f, 0.85f, 1f), hqSubject = HomeAvatars.HQ_CHAR, hqFocus = listOf(0.49f, 0.32f), hqFace = listOf(0.36f, 0.18f, 0.62f, 0.47f),
            rig = CharacterRig.square(0.427f, 0.317f, 0.067f, 0.040f, 0.564f, 0.301f, 0.067f, 0.040f)),
        HomeAvatars.Avatar("orb_art_butterfly", "तितली ऑर्ब (DK)", "orb", "orb_art_butterfly.png", "orb_art_butterfly", orb = true, badge = "DK",
            subject = listOf(0.02f, 0f, 0.7f, 1f), hqSubject = listOf(0.15f, 0.1f, 0.85f, 0.9f), hqBadgeY = 0.56f),
        HomeAvatars.Avatar("orb_art_wave_rings", "वेव ऑर्ब (छल्ले)", "orb", "orb_art_wave_rings.png", "orb_art_wave_rings", orb = true,
            subject = listOf(0.08f, 0.05f, 0.94f, 1f), hqSubject = listOf(0.12f, 0.12f, 0.88f, 0.9f)),
        HomeAvatars.Avatar("orb_art_dk_wave", "DK वेव ऑर्ब", "orb", "orb_art_dk_wave.png", "orb_art_dk_wave", orb = true,
            subject = listOf(0.12f, 0.18f, 0.88f, 0.86f), hqSubject = listOf(0.18f, 0.18f, 0.82f, 0.82f)),
    )


    fun byId(id: String): HomeAvatars.Avatar = ALL.first { it.id == id }
    private fun byIdOrNull(id: String): HomeAvatars.Avatar? = ALL.firstOrNull { it.id == id }

    private fun res(): File = listOf(File("src/main/res/drawable-nodpi"), File("app/src/main/res/drawable-nodpi")).first { it.exists() }

    /** नया कैरेक्टर (1..10) की असली PNG */
    fun char(n: Int): Bitmap = BitmapFactory.decodeFile(File(res(), "dk_char_" + n.toString().padStart(2, '0') + ".png").path)

    /** पुराने [id] की जगह नकली 2048px (या [sample] से छोटी) HQ तस्वीर - हर id का अपना कैरेक्टर */
    fun hq(id: String, sample: Int = 1): Bitmap {
        val n = (ALL.indexOfFirst { it.id == id }.coerceAtLeast(0) % 10) + 1
        val s = 2048 / sample
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        cv.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, s.toFloat(), 0xFF0B1230.toInt(), 0xFF1E2A5A.toInt(), Shader.TileMode.CLAMP) })
        val ch = char(n)
        val h = s * 0.97f; val w = h * ch.width / ch.height
        cv.drawBitmap(ch, null, RectF(s / 2f - w / 2f, s - h, s / 2f + w / 2f, s.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        // पलक (rig) वाले पुराने कैरेक्टर: उसी जगह त्वचा के बीच खुली गहरी आँख (पुरानी तस्वीर जैसी), ताकि पलक की जाँच वही रहे
        byIdOrNull(id)?.rig?.eyes?.forEach { e ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val ex = e.x * s; val ey = e.y * s; val ew = e.w * s; val eh = e.h * s
            p.color = 0xFFF2C9B0.toInt(); cv.drawOval(ex - ew * 1.6f, ey - eh * 2.2f, ex + ew * 1.6f, ey + eh * 2.2f, p)
            p.color = 0xFF2A1A14.toInt(); cv.drawOval(ex - ew / 2f, ey - eh / 2f, ex + ew / 2f, ey + eh / 2f, p)
        }
        return b
    }

    /** नकली HQ को फ़ाइल में (फ़ोन के फ़ोल्डर जैसा) - WebP या PNG */
    fun writeHq(id: String, f: File, webp: Boolean = true) {
        f.parentFile?.mkdirs()
        f.outputStream().use { hq(id).compress(if (webp) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.PNG, 92, it) }
    }
}
