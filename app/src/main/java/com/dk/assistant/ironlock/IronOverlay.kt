package com.dk.assistant.ironlock

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.TextView
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.NeonPinPad
import com.dk.assistant.Quiet

/**
 * 6 दिसंबर 2026: आयरन लॉक की पूरी स्क्रीन वाली परत (TYPE_ACCESSIBILITY_OVERLAY, DK Accessibility से) - हर ऐप, होम और रीसेंट के ऊपर.
 * "दूसरे ऐप के ऊपर दिखाना" (SYSTEM_ALERT_WINDOW) की ज़रूरत नहीं - Accessibility चालू होना काफ़ी.
 * बैक [IronPanel] खा लेता है; होम / रीसेंट दबाने पर भी परत सबसे ऊपर रहती है. Focusable - टाइपिंग पहेली का कीबोर्ड खुले.
 * परत बार-बार न जुड़ पाए (इजाज़त हटी) तो छोड़ देती है - फ़ोन नहीं फँसता.
 */
object IronOverlay {
    private val main = Handler(Looper.getMainLooper())
    @Volatile var showing = false
        private set
    private var panel: IronPanel? = null
    private var fails = 0
    private var noPerm = false
    private const val MAX_FAILS = 5

    /** लॉक की परत दिख सकती है? (DK Accessibility चल रही हो) */
    fun ready(): Boolean = DKAccessibilityService.instance != null

    fun show(c: Context, s: IronLock.State) = main.post {
        if (panel != null) return@post
        val svc = DKAccessibilityService.instance
        if (svc == null) {
            if (!noPerm) DKLog.d("आयरन लॉक: DK Accessibility बंद - परत नहीं")
            noPerm = true
            return@post
        }
        noPerm = false
        if (fails >= MAX_FAILS) return@post
        val app = c.applicationContext
        val p = IronPanel(svc)
        wire(app, p)
        p.update(s)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE
        ).apply { softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }
        try {
            (svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(p, lp)
            panel = p; showing = true; fails = 0
            p.requestFocus()
        } catch (e: Exception) {
            fails++; DKLog.d("आयरन लॉक: ओवरले नहीं जुड़ा: ${e.message?.take(120)}")
        }
    }

    fun hide() = main.post {
        val p = panel ?: return@post
        panel = null; showing = false
        try { (p.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(p) } catch (e: Exception) { Quiet.note(e) }
    }

    fun update(s: IronLock.State) = main.post { panel?.update(s) }

    /** पैनल के बटन -> [IronLock] (ओवरले और [IronLockActivity] दोनों) */
    fun wire(c: Context, p: IronPanel) {
        p.onEmergency = { if (!IronLock.emergency(c)) IronService.poke() }
        p.onCall = { IronLock.openDialer(c) }
        p.onPuzzleDone = { if (!IronLock.puzzleDone(c)) p.showMain() }
        p.onPin = { pin, pad, msg -> pinTry(c, pin, pad, msg) }
    }

    private fun pinTry(c: Context, pin: String, pad: NeonPinPad, msg: TextView) {
        when (val r = IronLock.pin(c, pin)) {
            is IronStore.PinResult.Ok -> { pad.grant(); msg.text = "लॉक खुल गया" }
            is IronStore.PinResult.Wrong -> { pad.reject(); msg.text = "गलत पिन - ${r.left} कोशिश बची" }
            is IronStore.PinResult.Blocked -> { pad.reject(); msg.text = "5 बार गलत - पिन ${IronRules.durLabel(((r.ms + 59_999) / 60_000).toInt())} के लिए बंद" }
        }
    }
}
