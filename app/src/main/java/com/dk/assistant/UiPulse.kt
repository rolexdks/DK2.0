package com.dk.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 7 दिसंबर 2026 (मालिक: स्पीड, चरण 2): तय समय रुकने की जगह "स्क्रीन बदली" वाला event (TYPE_WINDOW_CONTENT_CHANGED).
 * सिर्फ़ इंतज़ार के समय चालू (बाकी समय बैटरी / रफ़्तार के लिए बंद) - कई जगह एक साथ इंतज़ार = गिनती (refcount).
 * event न आए = पहले जैसी अधिकतम सीमा (timeout). ये events बाकी (PayGuard / Guard...) तक नहीं जाते - पहले भी नहीं जाते थे.
 */
object UiPulse {
    private val seq = MutableStateFlow(0L)
    @Volatile private var users = 0
    @Volatile var added = false; private set
    private var baseTimeout = -1L
    /** इस बार के इंतज़ार में कोई "बदली" event आया? (नहीं = फ़ोन events नहीं दे रहा -> पुराना तरीका) */
    @Volatile var seen = false; private set

    fun now(): Long = seq.value

    /** onAccessibilityEvent से. true = यह event सिर्फ़ हमारे लिए था, आगे मत भेजो */
    fun onEvent(type: Int): Boolean {
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            seen = true; seq.value = seq.value + 1
            return added && !Guard.contentOn
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) { seen = true; seq.value = seq.value + 1 }
        return false
    }

    /** [after] के बाद कोई बदलाव आया (true) या [ms] बीत गए (false) */
    suspend fun await(after: Long, ms: Long): Boolean {
        if (ms <= 0) return seq.value > after
        return withTimeoutOrNull(ms) { seq.first { it > after } } != null
    }

    @Synchronized private fun on(svc: AccessibilityService) {
        if (users++ > 0) return
        seen = false
        try {
            val info = svc.serviceInfo ?: return
            val had = info.eventTypes and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED != 0
            baseTimeout = info.notificationTimeout
            info.eventTypes = info.eventTypes or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            info.notificationTimeout = 60L
            svc.serviceInfo = info
            added = !had
        } catch (e: Exception) { Quiet.note(e) }
    }

    @Synchronized private fun off(svc: AccessibilityService) {
        if (--users > 0) return
        users = 0
        try {
            val info = svc.serviceInfo ?: return
            if (added && !Guard.contentOn) info.eventTypes = info.eventTypes and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED.inv()
            if (baseTimeout >= 0) info.notificationTimeout = baseTimeout
            svc.serviceInfo = info
        } catch (e: Exception) { Quiet.note(e) }
        added = false
    }

    suspend fun <T> during(svc: AccessibilityService, block: suspend () -> T): T {
        on(svc)
        try { return block() } finally { off(svc) }
    }
}
