package com.dk.assistant.rakshak

import android.app.Activity
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.PhoneLockStore
import com.dk.assistant.PhoneUnlocker
import com.dk.assistant.Quiet
import com.dk.assistant.UnlockWakeActivity
import com.dk.assistant.swipe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger

/**
 * 18 दिसंबर 2026 (मालिक: "HELP आया पर न WhatsApp पर लोकेशन गई, न फ़ोन बजा; रिचार्ज न हो तो WhatsApp पर जाए; लॉक हो तो
 * फटाक से अनलॉक करके उसी नंबर पर WhatsApp पर लोकेशन भेजो और तुरंत फिर लॉक; उस समय काम रोकने वाला पॉपअप न आए").
 *
 * जड़ (पहले): [Rakshak.sendTo] में WhatsApp सिर्फ़ `!locked` पर था (चोरी वाला फ़ोन लगभग हमेशा लॉक) और SMS का "गया" बस
 * भेजने की कोशिश पर मान लिया जाता था (रिचार्ज न हो तो भी) - इसलिए WhatsApp कभी नहीं जाता था. ऊपर से भेजते समय
 * रक्षक की लाल स्क्रीन (showWhenLocked) हर 6 s ऊपर आती थी और पावर-मेनू वाली जाँच लॉक स्क्रीन पर BACK दबा देती थी -
 * PIN वाला हिस्सा / WhatsApp बीच में ढक या बंद हो जाता था.
 *
 * अब:
 *  1. [smsSent] - SMS का असली नतीजा (sentIntent), [RakshakRules.SMS_WAIT_MS] तक.
 *  2. [send] - मैसेज पहले से तैयार; लॉक हो तो [RakshakRules.unlockPlan]: खुद खोलो (swipe / सेव PIN) → WhatsApp → Send →
 *     तुरंत फिर लॉक. इस बीच [Rakshak.sending] = रक्षक की स्क्रीन, स्क्रीन-बंद वाला receiver और पावर-मेनू जाँच चुप
 *     (काम बीच में न रुके). खुला रहने की ऊपरी सीमा [RakshakRules.OPEN_MAX_MS]; कोई दूसरा ऐप सामने आए = तुरंत लॉक.
 *  3. PIN सेव नहीं (और ताला PIN वाला) = [pending]: जैसे ही फ़ोन खुले (USER_PRESENT), तुरंत भेजो.
 */
internal object RakshakWa {
    private val gate = Mutex()
    private val seq = AtomicInteger(0)

    /** SMS भेजो और असली नतीजा लो. true = सब हिस्से गए, false = नहीं गया (रिचार्ज/नेटवर्क/सिम), null = समय पर पता नहीं चला */
    suspend fun smsSent(c: Context, to: String, msg: String): Boolean? {
        @Suppress("DEPRECATION")
        val sm = try {
            if (Build.VERSION.SDK_INT >= 31) c.getSystemService(android.telephony.SmsManager::class.java) else android.telephony.SmsManager.getDefault()
        } catch (e: Exception) { DKLog.d("रक्षक SMS: ${e.message}"); null } ?: return false
        val parts = try { sm.divideMessage(msg) } catch (_: Exception) { arrayListOf(msg) }
        val id = seq.incrementAndGet()
        val action = "com.dk.assistant.RAKSHAK_SMS_SENT_$id"
        val done = CompletableDeferred<Boolean>()
        val left = AtomicInteger(parts.size)
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, i: Intent?) {
                if (resultCode != Activity.RESULT_OK) { done.complete(false); return }
                if (left.decrementAndGet() <= 0) done.complete(true)
            }
        }
        try { ContextCompat.registerReceiver(c, r, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED) }
        catch (e: Exception) { Quiet.note(e) }
        return try {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            val sent = ArrayList<PendingIntent>()
            parts.indices.forEach { k -> sent.add(PendingIntent.getBroadcast(c, 7_000 + (id % 500) * 16 + k, Intent(action).setPackage(c.packageName), flags)) }
            sm.sendMultipartTextMessage(to, null, parts, sent, null)
            withTimeoutOrNull(RakshakRules.SMS_WAIT_MS) { done.await() }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { DKLog.d("रक्षक SMS: ${e.message}"); false }
        finally { try { c.unregisterReceiver(r) } catch (e: Exception) { Quiet.note(e) } }
    }

    private fun km(c: Context) = c.getSystemService(KeyguardManager::class.java)
    private fun pm(c: Context) = c.getSystemService(PowerManager::class.java)
    private fun locked(c: Context) = try { km(c)?.isKeyguardLocked == true || pm(c)?.isInteractive == false } catch (_: Exception) { true }

    private fun intent(number: String, msg: String, pkg: String) =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${RakshakRules.waNumber(number)}&text=" + Uri.encode(msg)))
            .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** लॉक न हो तो भेजे बिना रुके नहीं. @return लॉग के लिए छोटा नतीजा */
    suspend fun send(c: Context, number: String, msg: String, pkg: String = "com.whatsapp"): String = gate.withLock {
        val svc = DKAccessibilityService.instance ?: return@withLock "Accessibility बंद"
        val k = km(c)
        val wasLocked = locked(c)
        val plan = RakshakRules.unlockPlan(wasLocked, k?.isKeyguardSecure == true, PhoneLockStore.unlockOn(c) && PhoneLockStore.hasSecret(c))
        if (plan == RakshakRules.Unlock.WAIT) { pending(c, number, msg, pkg); return@withLock "फ़ोन लॉक, PIN सेव नहीं - खुलते ही भेजेगा" }
        val wa = intent(number, msg, pkg)                     // सब पहले से तैयार - फिर फटाक से
        Rakshak.sending = true
        try {
            withContext(NonCancellable) {
                RakshakActivity.closeAll()                    // लाल स्क्रीन लॉक के ऊपर हो तो PIN वाला हिस्सा / WhatsApp ढक जाता
                if (plan == RakshakRules.Unlock.SELF && !open(svc)) {
                    pending(c, number, msg, pkg)
                    return@withContext "फ़ोन नहीं खुला - खुलते ही भेजेगा"
                }
                val t0 = System.currentTimeMillis()
                withContext(Dispatchers.Main) { c.startActivity(wa) }
                var res = "Send बटन नहीं मिला"
                while (System.currentTimeMillis() - t0 < RakshakRules.OPEN_MAX_MS) {
                    delay(400)
                    val fg = svc.currentPackage()
                    if (wasLocked && !RakshakRules.allowedWhileOpen(fg, c.packageName)) { res = "दूसरा ऐप खुला ($fg) - रोका"; break }
                    if (!RakshakRules.isWa(fg)) continue
                    val btn = svc.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("$pkg:id/send")?.firstOrNull()
                    if (btn != null) {
                        val r = com.dk.assistant.plus.A11yRetry.click(svc, "Send", viewId = "$pkg:id/send")
                        res = if (r.ok) "भेजा" else r.report()
                        delay(900)                            // भेजा जाए, फिर लॉक
                        break
                    }
                }
                if (wasLocked) relock(svc)
                res
            }
        } finally {
            Rakshak.sending = false
            if (Rakshak.active) RakshakActivity.show(c)
        }
    }

    /** स्क्रीन जगाओ + खोलो (swipe ताला = Android खुद; PIN = मालिक का सेव किया, [PhoneUnlocker]). true = खुल गया */
    @Suppress("DEPRECATION")
    internal suspend fun open(svc: DKAccessibilityService): Boolean {   // 24 दिसंबर 2026: DK रिमोट लॉक भी यही
        val km = km(svc) ?: return false
        val pm = pm(svc)
        try { pm?.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "dk:rakshak-wa")?.acquire(RakshakRules.OPEN_MAX_MS) }
        catch (e: Exception) { Quiet.note(e) }
        if (!km.isKeyguardLocked) return true
        val asked = UnlockWakeActivity.open(svc)
        if (pm != null) { val until = System.currentTimeMillis() + 1200; while (!pm.isInteractive && System.currentTimeMillis() < until) delay(50) }
        if (!km.isKeyguardSecure) {
            var n = 0
            while (km.isKeyguardLocked && n++ < 8) delay(PhoneUnlocker.POLL_MS)
            if (km.isKeyguardLocked) {
                val dm = svc.resources.displayMetrics
                svc.swipe(dm.widthPixels / 2f, dm.heightPixels * 0.88f, dm.widthPixels / 2f, dm.heightPixels * 0.3f, 300)
                delay(600)
            }
            return !km.isKeyguardLocked
        }
        // मालिक का सेव PIN - आवाज़ वाली जाँच नहीं (यहाँ कोई बोल नहीं रहा; HELP + रक्षक मालिक ने खुद चालू किया है)
        val r = PhoneUnlocker.gate.withLock { PhoneUnlocker.enter(svc, km, asked) }
        DKLog.d("रक्षक: अनलॉक - ${r.take(50)}")
        var n = 0
        while (km.isKeyguardLocked && n++ < 10) delay(100)
        return !km.isKeyguardLocked
    }

    private fun relock(svc: DKAccessibilityService) {
        if (Build.VERSION.SDK_INT < 28) return
        try { svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN); DKLog.d("रक्षक: WhatsApp भेजकर फ़ोन फिर लॉक") }
        catch (e: Exception) { DKLog.d("रक्षक: लॉक नहीं हुआ ${e.message}") }
    }

    // ------------------------------------------------------------------ PIN सेव नहीं: फ़ोन खुलते ही

    private val waiting = LinkedHashMap<String, Triple<String, String, String>>()
    @Volatile private var present: BroadcastReceiver? = null

    private fun pending(c: Context, number: String, msg: String, pkg: String) {
        val app = c.applicationContext
        synchronized(waiting) { waiting[RakshakRules.norm(number)] = Triple(number, msg, pkg) }
        if (present != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, i: Intent?) {
                val list = synchronized(waiting) { waiting.values.toList().also { waiting.clear() } }
                if (list.isEmpty() || !Rakshak.active) return
                Rakshak.later(app) { list.forEach { (n, m, p) -> Rakshak.note(app, "फ़ोन खुला - WhatsApp लोकेशन: $n • " + send(app, n, m, p)) } }
            }
        }
        try { ContextCompat.registerReceiver(app, r, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED); present = r }
        catch (e: Exception) { Quiet.note(e) }
    }

    fun clear(c: Context) {
        synchronized(waiting) { waiting.clear() }
        present?.let { try { c.applicationContext.unregisterReceiver(it) } catch (e: Exception) { Quiet.note(e) } }
        present = null
    }
}
