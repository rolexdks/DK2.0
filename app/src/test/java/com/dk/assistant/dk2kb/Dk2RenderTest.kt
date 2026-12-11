package com.dk.assistant.dk2kb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 11 दिसंबर 2026: DK कीबोर्ड 2 की असली तस्वीरें (आँख से जाँचने के लिए) -> build/dk2-shots (PNG)
 * सामान्य, दबा बटन, घोस्ट चालू, नंबर, थीम पॉपअप, हिंदी, टेक्स्ट लिखा हुआ, क्लिपबोर्ड, इमोजी, आकार, थीम कार्ड.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class Dk2RenderTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    private fun view(): Dk2KeyboardView = Dk2KeyboardView(c, object : Dk2KeyboardView.Listener {}).apply {
        navInset = (24 * resources.displayMetrics.density).toInt()
    }

    private fun layout(v: View) {
        val dm = v.resources.displayMetrics
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
    }

    private fun save(b: Bitmap, name: String) {
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dk2-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shot(v: Dk2KeyboardView, name: String): Bitmap {
        layout(v)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        save(b, name)
        return b
    }

    private fun lum(p: Int) = (0.299 * Color.red(p) + 0.587 * Color.green(p) + 0.114 * Color.blue(p)) / 255.0

    @Test fun normal() {
        val v = view()
        layout(v)
        val b = shot(v, "01_normal")
        val q = v.geo.cells.first { it.key.label == "q" }
        assertTrue("क्रीम बटन", lum(b.getPixel((q.cx - q.w * 0.2f).toInt(), (q.cy - q.h * 0.1f).toInt())) > 0.75)
        val del = v.geo.cells.first { it.key.kind == K2Kind.DELETE }
        val dp = b.getPixel(del.cx.toInt(), (del.cy - del.h * 0.25f).toInt())
        assertTrue("⌫ लाल ${Integer.toHexString(dp)}", Color.red(dp) > 2 * Color.green(dp))
        assertTrue("नेविगेशन पट्टी के ऊपर", v.geo.height + v.navInset <= v.height + 1)
    }

    @Test fun pressed() {
        val v = view(); layout(v)
        v.setPressedForShot("g"); v.setPressedForShot(" ", 1f); v.setPressedForShot("o", 0.6f)
        shot(v, "02_pressed")
    }

    @Test fun ghostOn() {
        val v = view(); layout(v)
        v.typing = true
        v.ghostForShot(0.8f)
        shot(v, "03_ghost_on")
    }

    @Test fun numbers() {
        val v = view()
        v.rows = Dk2Layout.rows(K2Lang.EN, K2Page.NUMBERS, false)
        v.chip = "OTP  482913"
        shot(v, "04_numbers")
    }

    @Test fun themePopup() {
        val v = view(); layout(v)
        v.panel = Dk2KeyboardView.Panel.MENU
        shot(v, "05_theme_popup")
    }

    @Test fun hindi() {
        val v = view()
        v.rows = Dk2Layout.rows(K2Lang.HI, K2Page.LETTERS, false)
        v.langTitle = K2Lang.HI.title
        v.suggestions = listOf("नमस्ते", "नहीं", "नया")
        shot(v, "06_hindi")
    }

    @Test fun typing() {
        val v = view()
        v.typing = true
        v.suggestions = listOf("Hello", "Help", "Here")
        shot(v, "07_typing")
    }

    @Test fun clipAndEmojiAndResize() {
        val v = view(); layout(v)
        v.clips = listOf("482913", "rolex@example.com", "कल सुबह 10 बजे मिलते हैं")
        v.panel = Dk2KeyboardView.Panel.CLIP
        shot(v, "08_clipboard")
        v.emoji = listOf("😀", "😂", "😍", "🙏", "👍", "❤️", "🔥", "🎉", "😢", "😎", "🤔", "👏")
        v.panel = Dk2KeyboardView.Panel.EMOJI
        shot(v, "09_emoji")
        v.panel = Dk2KeyboardView.Panel.NONE
        v.startResize()
        shot(v, "10_resize")
    }

    @Test fun themeCards() {
        val w = 900; val h = 330
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        cv.drawColor(Color.WHITE)
        Dk2Thumb.draw(cv, RectF(20f, 20f, 440f, 310f), 1, Dk2Thumb.kb1Bitmap(c))
        Dk2Thumb.draw(cv, RectF(460f, 20f, 880f, 310f), 2, Dk2Thumb.kb2Bitmap(c, 1080))
        save(b, "11_theme_cards")
        val card = Dk2ThemeCard(c, 2, true) {}
        card.picked = true
        card.measure(View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        val cb = Bitmap.createBitmap(card.width, card.height, Bitmap.Config.ARGB_8888)
        Canvas(cb).apply { drawColor(0xFFF2F2F5.toInt()); card.draw(this) }
        save(cb, "12_settings_card")
    }
}
