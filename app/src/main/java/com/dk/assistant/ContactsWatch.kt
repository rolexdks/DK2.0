package com.dk.assistant

import android.content.Context
import android.provider.ContactsContract

/**
 * 7 दिसंबर 2026 (मालिक: स्पीड, चरण 1d): कॉन्टैक्ट बदले = [PhoneActions] का cache मिटाओ (अगली बार ताज़ा पढ़ाई).
 * सिर्फ़ कॉन्टैक्ट पर नज़र - गैलरी / फ़ोटो पर नहीं.
 */
object ContactsWatch {
    @Volatile var on = false; private set

    fun start(ctx: Context) {
        if (on) return
        synchronized(this) {
            if (on) return
            try {
                ctx.applicationContext.contentResolver.registerContentObserver(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, true,
                    object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
                        override fun onChange(selfChange: Boolean) { PhoneActions.cached = null }
                    })
                on = true
            } catch (e: Exception) { Quiet.note(e) }
        }
    }
}
