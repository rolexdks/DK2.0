package com.dk.assistant.biz

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dk.assistant.CallRoute
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.TaskStatus
import com.dk.assistant.setSpeaker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * 17 दिसंबर 2026 (Module 5): Excel / CSV से कॉल-कतार - एक के बाद एक कॉल (फ़ोन की अपनी SIM, मुफ़्त; कोई paid telephony नहीं).
 * हर कॉल: ACTION_CALL (CALL_PHONE) -> कॉल शुरू होने का इंतज़ार -> खत्म होने का इंतज़ार -> 8 s रुककर अगला. Speaker अपने-आप (CallRoute).
 * InCallService (डिफ़ॉल्ट डायलर बनना) जानबूझकर नहीं - फ़ोन का डायलर बदलना पड़ता, जो मालिक के रोज़ के फ़ोन के लिए जोखिम है.
 */
object CallQueue {
    const val KEY = "callq"
    const val GAP_MS = 8_000L
    private const val START_WAIT_MS = 20_000L
    private const val MAX_CALL_MS = 15 * 60_000L
    private const val WORK = "dk_call_queue"

    @Volatile private var job: Job? = null
    val running get() = job?.isActive == true

    fun pending(c: Context): List<BizDb.Row> = BizDb.get(c).list("queue", 1000, "status=?", arrayOf("pending")).reversed()

    fun import(c: Context, rows: List<List<String>>): Int {
        val items = BizRules.queueFrom(rows)
        val db = BizDb.get(c)
        items.forEach { db.add("queue", it.name, it.phone, "pending") }
        return items.size
    }

    fun stop() { job?.cancel(); job = null; TaskStatus.end(KEY, TaskStatus.State.CANCELLED, "कॉल-कतार रोकी") }

    /** अभी शुरू. null = शुरू हो गई; नहीं तो वजह */
    fun start(c: Context): String? {
        if (running) return "कतार पहले से चल रही है"
        val svc = DKAccessibilityService.instance ?: return "DK की Accessibility सेवा चालू नहीं - पहले चालू करें"
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return "सीधी कॉल (CALL_PHONE) की इजाज़त नहीं - Setting से दें"
        val list = pending(c)
        if (list.isEmpty()) return "कतार खाली है - पहले Excel / CSV डालें"
        TaskStatus.start(KEY, "कॉल-कतार", "Call queue", "${list.size} नंबर पर एक-एक करके कॉल")
        job = svc.scope.launch {
            var done = 0
            try {
                for (r in list) {
                    TaskStatus.step(KEY, "कॉल: ${r.a} (${r.b})  ${done + 1}/${list.size}")
                    val ok = dialAndWait(svc, r.b)
                    BizDb.get(c).setStatus("queue", r.id, if (ok) "done" else "failed")
                    BizDb.get(c).add("calls", "out", r.b, r.a, 0, "queue")
                    done++
                    delay(GAP_MS)
                }
                TaskStatus.end(KEY, TaskStatus.State.DONE, "$done कॉल पूरी")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { DKLog.caught("CallQueue", e); TaskStatus.end(KEY, TaskStatus.State.FAILED, e.message ?: "गलती") }
        }
        return null
    }

    private suspend fun dialAndWait(svc: DKAccessibilityService, number: String): Boolean {
        val n = BizRules.cleanPhone(number) ?: return false
        try { svc.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(n))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { DKLog.caught("CallQueue.dial", e); return false }
        if (!svc.calls.known) { delay(60_000); return true }          // फ़ोन की हालत नहीं पता = 1 मिनट मानो
        val t0 = System.currentTimeMillis()
        while (!svc.calls.inCall && System.currentTimeMillis() - t0 < START_WAIT_MS) delay(400)
        if (!svc.calls.inCall) return false
        try { if (CallRoute.wantSpeaker(CallRoute.btConnected(svc))) { delay(800); svc.setSpeaker(true) } } catch (e: Exception) { Quiet.note(e) }
        val t1 = System.currentTimeMillis()
        while (svc.calls.inCall && System.currentTimeMillis() - t1 < MAX_CALL_MS) delay(1000)
        return true
    }

    /** तय समय पर शुरू (WorkManager - ऐप बंद हो तब भी जागे) */
    fun schedule(c: Context, at: Long) {
        val d = (at - System.currentTimeMillis()).coerceAtLeast(0)
        WorkManager.getInstance(c).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<Worker>().setInitialDelay(d, TimeUnit.MILLISECONDS).build())
    }

    fun cancelSchedule(c: Context) { WorkManager.getInstance(c).cancelUniqueWork(WORK) }

    class Worker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
        override suspend fun doWork(): Result {
            val why = start(applicationContext)
            if (why != null) com.dk.assistant.ComputerSession.notifyUser(applicationContext, "DK कॉल-कतार शुरू नहीं हुई", why)
            return Result.success()
        }
    }
}
