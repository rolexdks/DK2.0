package com.dk.assistant

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.TaskPadCore.Row
import com.dk.assistant.TaskPadCore.State
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 15 दिसंबर 2026: काम-नोटबुक पॉपअप की असली View तस्वीरें (build/taskpad-shots) */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class TaskPadShotsDec15Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    private fun shot(rows: List<Row>, name: String): View {
        val v = TaskPad.preview(c, rows)
        val w = (260 * c.resources.displayMetrics.density).toInt()
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        val pad = (16 * c.resources.displayMetrics.density).toInt()
        val b = Bitmap.createBitmap(v.width + pad * 2, v.height + pad * 2, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b); cv.drawColor(0xFF3B5B7A.toInt()); cv.translate(pad.toFloat(), pad.toFloat()); v.draw(cv)
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "taskpad-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return v
    }

    @Test fun shots() {
        val running = listOf(
            Row("1", "अलार्म सुबह 6 बजे लगाओ", "", State.DONE, 1, 2),
            Row("2", "राहुल को व्हाट्सऐप पर 'आ रहा हूँ' भेजो", "WhatsApp में राहुल की चैट खोल रहा हूँ", State.RUNNING, 2),
            Row("3", "यूट्यूब पर भजन चलाओ", "", State.PENDING, 3),
        )
        val v = shot(running, "01_running")
        assertTrue(v.height > 0)
        shot(running + listOf(Row("4", "मैप में घर का रास्ता", "", State.PENDING, 4), Row("5", "बैटरी कितनी है", "", State.PENDING, 5)), "02_scroll")
        shot(running.map { if (it.state.active) it.copy(state = State.CANCELLED, endedAt = 9) else it }, "03_stopped")
    }
}
