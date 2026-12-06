package com.dk.assistant.ironlock

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.dk.assistant.Quiet
import java.lang.ref.WeakReference

/**
 * 6 दिसंबर 2026: मज़बूत लॉक (DK Device Owner) - वही [IronPanel], पर Lock Task Mode में:
 * होम / रीसेंट / स्टेटस बार से कोई और ऐप नहीं खुलता (सिस्टम ख़ुद रोकता है), सिर्फ़ [IronAdmin.allowedPkgs].
 * इमरजेंसी / पिन / समय पूरा = Lock Task से बाहर और यह स्क्रीन बंद. क्रैश = task ख़त्म, Lock Task भी - फ़ोन नहीं फँसता,
 * [IronService] फिर खोलता है.
 */
class IronLockActivity : AppCompatActivity() {
    private var panel: IronPanel? = null

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!IronLock.locked(this)) { finish(); return }
        val p = IronPanel(this)
        IronOverlay.wire(applicationContext, p)
        p.onCall = { IronLock.openDialer(this) }
        setContentView(p)
        panel = p
        cur = WeakReference(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { p.showMain() }
        })
    }

    override fun onResume() {
        super.onResume()
        if (!IronLock.locked(this)) { done(); return }
        if (IronAdmin.isOwner(this)) try { startLockTask() } catch (e: Exception) { Quiet.note(e) }
        IronService.poke()
    }

    private fun done() {
        try { stopLockTask() } catch (e: Exception) { Quiet.note(e) }
        finish()
    }

    override fun onDestroy() {
        if (cur?.get() === this) cur = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var cur: WeakReference<IronLockActivity>? = null

        fun open(c: Context) {
            val a = cur?.get()
            if (a != null && !a.isFinishing) return
            try {
                c.startActivity(Intent(c, IronLockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            } catch (e: Exception) { Quiet.note(e) }
        }

        fun update(s: IronLock.State) { cur?.get()?.let { a -> a.runOnUiThread { a.panel?.update(s); if (!s.show && s.emgActive) a.done() } } }

        fun closeAll() { cur?.get()?.let { a -> a.runOnUiThread { a.done() } } }
    }
}
