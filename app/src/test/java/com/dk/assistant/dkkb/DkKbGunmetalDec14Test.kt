package com.dk.assistant.dkkb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 14 दिसंबर 2026 (मालिक: "पीछे का पुराना राड हटाओ, फ़ोटो वाला गहरा gunmetal ढाँचा लगाओ, बाकी सब वैसा ही"):
 * chassis की चारों परतें नई (1240x719 ही), 17 typebar, Space के नीचे एक लंबी छड़ + स्प्रिंग + रोलर.
 */
class DkKbGunmetalDec14Test {
    private val res = listOf("app/src/main/res/drawable-xxhdpi", "src/main/res/drawable-xxhdpi").map(::File).first { it.isDirectory }

    @Test fun seventeenTypebarsLeftToRightInsideChassis() {
        val x = DKTypewriterKeyboardView.BAR_X
        assertEquals(17, x.size)
        for (i in 1 until x.size) assertTrue(x[i] - x[i - 1] in 35..55)
        assertTrue(x.first() - DKTypewriterKeyboardView.BAR_HALF > 0 && x.last() + DKTypewriterKeyboardView.BAR_HALF < 1240)
        assertTrue(DKTypewriterKeyboardView.BAR_TOP in 0 until DKTypewriterKeyboardView.BAR_BOTTOM)
    }

    @Test fun shaftAssemblyStretchesSpringsThenMovesBar() {
        val t = DKTypewriterKeyboardView.SPRING_TOP
        val m = DKTypewriterKeyboardView.SPRING_MID
        val b = DKTypewriterKeyboardView.SPRING_BOTTOM
        assertTrue(t < m && m < b && b <= 719)
        assertTrue("छड़ एक ही हिस्सा", DKTypewriterKeyboardView.SPRING_X.size == 1)
        val r = DKTypewriterKeyboardView.SPRING_X[0]
        assertTrue(r[0] < r[1] && r[1] - r[0] > 400)
        // बटनों की पंक्तियाँ वही (ढाँचा उन्हीं टोपियों पर बैठता है)
        assertEquals(0.8000f, DkKbLayout.ROW_Y[3], 0.0001f)
    }

    @Test fun allFourLayersPresentAndLight() {
        for (n in listOf("tw_chassis_base", "tw_chassis_rods", "tw_chassis_top", "tw_chassis_base_dark", "tw_chassis_rods_dark", "tw_chassis_top_dark")) {
            val f = File(res, "$n.webp")
            assertTrue(n, f.isFile && f.length() in 1_000L..300_000L)
        }
    }
}
