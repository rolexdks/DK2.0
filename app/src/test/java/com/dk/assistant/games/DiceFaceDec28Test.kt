package com.dk.assistant.games

import android.graphics.Bitmap
import android.graphics.Canvas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 28 दिसंबर 2026 (मालिक: "रुकने पर आया हुआ अंक ऊपरी सतह पर, सीधी स्क्रीन की तरफ़, पासे का लगभग 85%; किनारे बस पतली गहराई,
 * उन पर कोई बिंदी न दिखे; 1 = 1 बड़ी बिंदी, 4 = 4, 6 = 6; पहले अंक तय हो, फिर पासा उसी अंक पर रुके").
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class DiceFaceDec28Test {
    private fun src(p: String): String =
        listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun restPose_frontIs85Percent_edgesThinWithoutPips() {
        val share = GameArt.frontShare(GameArt.REST_X, GameArt.REST_Y)
        assertTrue("front $share", share in 0.82f..0.88f)
        assertTrue(GameArt.edgeLight(GameArt.REST_X, GameArt.REST_Y) < GameArt.PIP_MIN_LIGHT)
        // पुरानी मुद्रा (-22 / 28) में सामने वाला आधा ही था और किनारों पर भी बिंदियाँ
        assertTrue(GameArt.frontShare(-22f, 28f) < 0.6f)
        assertTrue(GameArt.edgeLight(-22f, 28f) >= GameArt.PIP_MIN_LIGHT)
    }

    @Test fun pipCounts_1to6() {
        for (n in 1..6) assertEquals(n, GameArt.spots(n, 1f).size)
        assertEquals(listOf(0f to 0f), GameArt.spots(1, 1f))
        assertTrue(GameArt.ONE_PIP_K >= 1.6f)                       // 1 = एक बड़ी बिंदी
        for (n in 1..6) assertEquals(n, GameArt.spots(n, 1f).toSet().size)
    }

    /** असली बनावट: रुका पासा बनाओ, गहरी (काली / लाल) बिंदियों के अलग-अलग धब्बे गिनो = अंक; किनारों पर कोई नहीं */
    @Test fun renderedRestDie_showsExactlyThatManyPips() {
        val out = File("build/dice-shots").apply { mkdirs() }
        for (n in 1..6) {
            val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp); cv.drawColor(0xFF2E7D32.toInt())
            GameArt.dice(cv, 150f, 140f, 160f, n, GameArt.REST_X, GameArt.REST_Y, 0f)
            spin(n)
            File(out, "dice_$n.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertEquals("अंक $n", n, blobs(bmp))
            // सामने वाला चेहरा ठोस (हरा पट आर-पार न दिखे)
            val c = bmp.getPixel(150 + 25, 140 + 60)
            assertTrue("ठोस ${Integer.toHexString(c)}", ((c shr 16) and 255) > 150 && ((c shr 8) and 255) > 150)
        }
    }

    /** घूमते समय के कुछ frame भी (देखने के लिए) */
    private fun spin(n: Int) {
        val out = File("build/dice-shots")
        val bmp = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); cv.drawColor(0xFF2E7D32.toInt())
        listOf(Triple(300f, 250f, 120f), Triple(120f, 90f, 40f), Triple(30f, 25f, 10f)).forEachIndexed { i, (x, y, z) ->
            GameArt.dice(cv, 150f + i * 300f, 140f, 160f, n, GameArt.REST_X + x, GameArt.REST_Y + y, z)
        }
        File(out, "spin_$n.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun ink(c: Int): Boolean {
        val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
        val dark = r < 90 && g < 90 && b < 110 && !(g > r + 30 && g > b + 20)     // हरा पट नहीं
        val red = r > 140 && g < 90 && b < 90
        return dark || red
    }

    private fun blobs(b: Bitmap): Int {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        val seen = BooleanArray(w * h); var count = 0
        val q = IntArray(w * h)
        for (i in px.indices) {
            if (seen[i] || !ink(px[i])) continue
            var head = 0; var tail = 0; q[tail++] = i; seen[i] = true; var size = 0
            while (head < tail) {
                val k = q[head++]; size++
                val x = k % w; val y = k / w
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                    val nx = x + dx; val ny = y + dy
                    if (nx !in 0 until w || ny !in 0 until h) continue
                    val j = ny * w + nx
                    if (!seen[j] && ink(px[j])) { seen[j] = true; q[tail++] = j }
                }
            }
            if (size >= 30) count++
        }
        return count
    }

    @Test fun rollIsAboutOneSecond_fullSpin_landsOnDecidedValue() {
        assertEquals(1000L, DiceBox.ROLL_MS)
        assertEquals(1.0, GameSfx.ROLL_SEC, 0.05)
        val d = src("games/DiceBox.kt")
        val roll = d.substringAfter("fun roll(to: Int").substringBefore("private fun rest()")
        assertTrue(roll.contains("value = to.coerceIn(1, 6)"))                       // पहले अंक तय
        assertTrue(roll.contains("duration = ROLL_MS"))
        assertTrue(roll.contains("az = sz * (1 - f)") && roll.contains("360f +"))    // तीसरी धुरी पर भी पूरा चक्कर
        assertTrue(roll.contains("rest(); done()"))                                   // रुकने के बाद ही चाल
        // वही अंक: संदेश और चाल उसी d से (DK और खिलाड़ी दोनों एक ही रास्ता)
        val g = src("games/GamePlayActivity.kt")
        assertTrue(g.contains("box.roll(d)"))
    }
}
