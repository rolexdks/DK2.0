package com.dk.assistant.dk2kb

import android.app.Application
import android.os.Vibrator
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 11 दिसंबर 2026: हर दबाने पर कंपन - Android 13+ पर USAGE_HARDWARE_FEEDBACK (USAGE_TOUCH दब जाता है) */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class Dk2HapticTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Test @Config(sdk = [34]) fun api34UsesHardwareFeedbackMotor() {
        val vib = c.getSystemService(Vibrator::class.java)
        shadowOf(vib).setHasVibrator(true)
        val h = Dk2Haptic(c)
        h.tap(View(c))
        assertEquals("motor:hardware_feedback", h.lastPath)
        assertTrue(shadowOf(vib).isVibrating)
    }

    @Test @Config(sdk = [34]) fun offMeansNothing() {
        val h = Dk2Haptic(c)
        h.enabled = false
        h.tap(View(c))
        assertEquals("", h.lastPath)
    }

    @Test @Config(sdk = [30]) fun olderUsesViewOrMotor() {
        shadowOf(c.getSystemService(Vibrator::class.java)).setHasVibrator(true)
        val h = Dk2Haptic(c)
        h.tap(View(c))
        assertTrue(h.lastPath, h.lastPath == "view" || h.lastPath == "motor")
    }
}
