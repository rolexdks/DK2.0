package com.dk.assistant.awareness

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKState
import com.dk.assistant.Quiet
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 6): "इतने घंटे (1 / 2 / 8) से फ़ोन पर कोई हलचल नहीं - DK ख़ुद पूछे 'सब ठीक है?'".
 * - हलचल = स्क्रीन चालू / अनलॉक (receiver + हर 15 मिनट की जाँच में screen on) या DK से बात ([touch]).
 * - समय पूरा = notification + (Live न चल रहा हो तो) DK बोलकर पूछे. फिर भी [ALERT_AFTER_MS] तक कोई हलचल नहीं और
 *   Telegram जुड़ा हो = मालिक के Telegram पर अलर्ट. कैमरा स्विच ([P_CAMERA]) ऑन = notification से वॉचमैन कैमरा खोलने का बटन.
 * - 0 = बंद (default). बैटरी: सिर्फ़ 15 मिनट वाला WorkManager, कोई हमेशा चलने वाली सेवा नहीं.
 */
object CheckIn {
    const val P_HOURS = "checkin_hours"
    const val P_CAMERA = "checkin_camera"
    private const val P_LAST = "checkin_last_active"
    private const val P_ASKED = "checkin_asked_at"
    private const val P_ALERTED = "checkin_alerted_at"
    private const val WORK = "dk_checkin"
    const val ALERT_AFTER_MS = 30 * 60_000L
    val CHOICES = listOf(0, 1, 2, 8)

    private fun p(c: Context) = c.getSharedPreferences("dk_prefs", Context.MODE_PRIVATE)
    fun hours(c: Context) = p(c).getInt(P_HOURS, 0).let { if (it in CHOICES) it else 0 }
    fun camera(c: Context) = p(c).getBoolean(P_CAMERA, false)
    fun setCamera(c: Context, on: Boolean) = p(c).edit().putBoolean(P_CAMERA, on).apply()

    fun set(c: Context, h: Int) { p(c).edit().putInt(P_HOURS, if (h in CHOICES) h else 0).apply(); touch(c); ensure(c) }

    /** हलचल दर्ज करो (स्क्रीन / DK से बात) */
    fun touch(c: Context) { p(c).edit().putLong(P_LAST, System.currentTimeMillis()).remove(P_ASKED).remove(P_ALERTED).apply() }

    /** Pure: अभी क्या करना है */
    enum class Act { NONE, ASK, ALERT }
    fun decide(now: Long, last: Long, hours: Int, askedAt: Long, alertedAt: Long): Act {
        if (hours <= 0 || last <= 0) return Act.NONE
        if (now - last < hours * 3_600_000L) return Act.NONE
        if (askedAt <= 0) return Act.ASK
        if (alertedAt <= 0 && now - askedAt >= ALERT_AFTER_MS) return Act.ALERT
        return Act.NONE
    }

    fun idleText(hours: Int, name: String): String = "${name.ifBlank { "Boss" }}, $hours घंटे से फ़ोन पर कोई हलचल नहीं दिखी. सब ठीक है? कुछ चाहिए तो बोलिए."

    private var receiver: BroadcastReceiver? = null

    fun ensure(c: Context) {
        val app = c.applicationContext
        val wm = WorkManager.getInstance(app)
        if (hours(app) == 0) { wm.cancelUniqueWork(WORK); return }
        if (p(app).getLong(P_LAST, 0L) == 0L) touch(app)
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<Worker>(15, TimeUnit.MINUTES).build())
        if (receiver == null) try {
            val r = object : BroadcastReceiver() { override fun onReceive(x: Context, i: Intent) { touch(x) } }
            val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
            if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(r, f)
            receiver = r
        } catch (e: Exception) { Quiet.note(e) }
    }

    fun check(c: Context) {
        val pm = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isInteractive || DKState.live) { touch(c); return }
        val pr = p(c); val now = System.currentTimeMillis(); val h = hours(c)
        when (decide(now, pr.getLong(P_LAST, 0L), h, pr.getLong(P_ASKED, 0L), pr.getLong(P_ALERTED, 0L))) {
            Act.NONE -> {}
            Act.ASK -> {
                pr.edit().putLong(P_ASKED, now).apply()
                val name = com.dk.assistant.Prefs.str(c, "user_name", "")
                val t = idleText(h, name)
                com.dk.assistant.ComputerSession.notifyUser(c, "DK चेक-इन", t + if (camera(c)) " (कैमरा जाँच: DK ऐप → वॉचमैन)" else "")
                val svc = DKAccessibilityService.instance
                svc?.scope?.launch { try { svc.speaker.speak(t) } catch (e: Exception) { Quiet.note(e) } }
            }
            Act.ALERT -> {
                pr.edit().putLong(P_ALERTED, now).apply()
                com.dk.assistant.remote.TelegramBot.notifyOwner(c, "DK अलर्ट: फ़ोन पर $h घंटे से कोई हलचल नहीं, और चेक-इन का भी जवाब नहीं आया.")
            }
        }
    }

    class Worker(ctx: Context, prm: WorkerParameters) : CoroutineWorker(ctx, prm) {
        override suspend fun doWork(): Result { try { check(applicationContext) } catch (e: Exception) { Quiet.note(e) }; return Result.success() }
    }
}
