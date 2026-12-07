package com.dk.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * 7 दिसंबर 2026 (मालिक: "जो बोलूँ, उस टाइम पर याद दिला देना - DK ऑन रहे या न रहे"; "बर्थडे पर विश करना").
 * फ़ोन का अपना रिमाइंडर: [ReminderDb] में सेव + AlarmManager (ऐप का process बंद हो तब भी Android जगाता है) ->
 * [ReminderAlarm]: notification + DK की आवाज़ (Gemini की, न चले तो DK की ऑफ़लाइन आवाज़) - AI / इंटरनेट ज़रूरी नहीं.
 * फ़ोन restart / ऐप update = [ComputerBoot] से फिर लगते हैं; फ़ोन बंद में निकल गया = चालू होते ही देर से बताता है.
 * जन्मदिन के दिन DK खोलते ही भी एक बार बधाई ([greetOnOpen]).
 */
object Reminders {
    private const val REQ_BASE = 31_000
    private const val CH = "dk_reminder"
    const val EXTRA_ID = "rem_id"
    const val EXTRA_LATE = "rem_late"

    /** DKApp.onCreate: सेव रिमाइंडर फिर से लगाओ (ऐप update / process नया) */
    fun install(c: Context) {
        val ctx = c.applicationContext
        Thread { try { rearm(ctx) } catch (e: Exception) { Quiet.note(e) } }.apply { isDaemon = true }.start()
    }

    fun add(c: Context, text: String, date: String?, time: String?, minutes: Int?, repeat: String?, kind: String?, now: Long = System.currentTimeMillis()): String {
        val k = ReminderRules.Kind.of(kind)
        val rep = if (k == ReminderRules.Kind.BIRTHDAY && repeat.isNullOrBlank()) ReminderRules.Rep.YEARLY else ReminderRules.Rep.of(repeat)
        val w = ReminderRules.whenOf(now, date, time, minutes, rep)
        val at = w.at ?: return w.err ?: ReminderRules.NEED_TIME
        val r = ReminderDb.add(c, ReminderRules.Rem(0, text.trim().take(400), at, rep, k, now))
        if (r.id <= 0) return "रिमाइंडर सेव नहीं हो पाया - एक बार फिर बोलिए।"
        arm(c, r.id, at, false)
        DKLog.d("रिमाइंडर सेव: #${r.id} ${ReminderRules.whenText(at)} ${rep.code} ${k.code}")
        return ReminderRules.setText(r)
    }

    fun list(c: Context): String = ReminderRules.listText(ReminderDb.all(c))

    fun cancel(c: Context, q: String): String {
        val hits = ReminderRules.match(ReminderDb.all(c), q)
        if (hits.isEmpty()) return "ऐसा कोई रिमाइंडर नहीं मिला। ${list(c)}"
        hits.forEach { disarm(c, it.id); ReminderDb.delete(c, it.id) }
        return if (hits.size == 1) "रिमाइंडर हटा दिया: ${ReminderRules.whenText(hits[0].at)} - ${hits[0].text.take(60)}" else "${hits.size} रिमाइंडर हटा दिए।"
    }

    /** Live tool `reminder` (action: set / list / cancel) */
    fun liveTool(c: Context, a: JSONObject): String = when (a.optString("action").trim().lowercase()) {
        "list", "show" -> list(c)
        "cancel", "delete", "remove" -> cancel(c, a.optString("which").ifBlank { a.optString("text") })
        else -> {
            val text = a.optString("text").trim()
            val kind = a.optString("kind")
            if (text.isBlank() && ReminderRules.Kind.of(kind) != ReminderRules.Kind.BIRTHDAY) "किस बात का रिमाइंडर? एक लाइन में बताइए।"
            else add(c, text, a.optString("date"), a.optString("time"), a.optInt("in_minutes", 0).takeIf { it > 0 }, a.optString("repeat"), kind)
        }
    }

    private fun pi(c: Context, id: Long, late: Boolean, create: Boolean): PendingIntent? {
        val i = Intent(c, ReminderAlarm::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_LATE, late)
        val flags = PendingIntent.FLAG_IMMUTABLE or if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(c, REQ_BASE + (id % 9_000).toInt(), i, flags)
    }

    fun arm(c: Context, id: Long, at: Long, late: Boolean) {
        try {
            val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val p = pi(c, id, late, true) ?: return
            // Android 12+: exact की इजाज़त न हो = थोड़ा आगे-पीछे पर पक्का (Doze में भी)
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
        } catch (e: Exception) { Quiet.note(e) }
    }

    fun disarm(c: Context, id: Long) = try {
        pi(c, id, false, false)?.let { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(it) }
        Unit
    } catch (e: Exception) { Quiet.note(e) }

    /** सब फिर से लगाओ; लौटाता है कितने लगे */
    fun rearm(c: Context, now: Long = System.currentTimeMillis()): Int {
        var n = 0
        for (r in ReminderDb.all(c)) {
            val a = ReminderRules.armFor(r, now) ?: continue
            if (!a.late && a.at != r.at) ReminderDb.put(c, r.copy(at = a.at))   // बहुत पुराना दोहराने वाला = अगली बार पर
            arm(c, r.id, a.at, a.late); n++
        }
        ReminderDb.sweepDone(c, now - 30L * 24 * 3_600_000L)
        return n
    }

    /** समय हो गया (ReminderAlarm): अगली बार लगाओ / पूरा, फिर notification + आवाज़. लौटाता है बोली गई लाइन */
    fun fire(c: Context, id: Long, late: Boolean, now: Long = System.currentTimeMillis(), speak: Boolean = true): String? {
        val r = ReminderDb.get(c, id) ?: return null
        if (r.done) return null
        val line = ReminderRules.sayText(r, Prefs.userName(c), late)
        val greetedToday = r.kind == ReminderRules.Kind.BIRTHDAY && r.greeted == ReminderRules.dayKey(now)
        val nextAt = ReminderRules.afterFire(r, now)
        ReminderDb.put(c, if (nextAt != null) r.copy(at = nextAt, fired = now) else r.copy(done = true, fired = now))
        nextAt?.let { arm(c, id, it, false) }
        notify(c, id, if (r.kind == ReminderRules.Kind.BIRTHDAY) "DK: जन्मदिन मुबारक" else "DK रिमाइंडर", line)
        DKLog.d("रिमाइंडर बजा: #$id" + if (late) " (देर से)" else "")
        if (speak && !greetedToday) say(c, line)
        return line
    }

    /** DK खुला: आज मालिक का जन्मदिन और आज अभी बधाई नहीं दी = अभी (एक बार) */
    fun greetOnOpen(c: Context, now: Long = System.currentTimeMillis(), speak: Boolean = true): String? {
        val r = ReminderDb.all(c).firstOrNull { ReminderRules.greetToday(it, now) } ?: return null
        ReminderDb.put(c, r.copy(greeted = ReminderRules.dayKey(now)))
        val line = ReminderRules.sayText(r.copy(text = ""), Prefs.userName(c), false)
        if (speak) say(c, line)
        return line
    }

    /** DK लाइव चल रहा = Live खुद बोले; DK सेवा चालू = उसकी आवाज़; कुछ नहीं = थोड़ी देर के लिए नई आवाज़ */
    private fun say(c: Context, line: String) {
        try {
            val svc = DKAccessibilityService.instance
            val live = svc?.gemLive
            when {
                DKState.live && live != null -> live.pushNote("SYSTEM NOTE: a REMINDER the owner set is due NOW. Tell him at once, warmly, in his language: \"$line\"")
                svc != null -> svc.scope.launch { try { svc.speaker.speak(line) } catch (e: Exception) { Quiet.note(e) } }
                else -> runBlocking { withTimeoutOrNull(9_000) { Speaker(c.applicationContext).speak(line) } }
            }
        } catch (e: Exception) { Quiet.note(e) }
    }

    private fun notify(c: Context, id: Long, title: String, text: String) = try {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, "DK रिमाइंडर", NotificationManager.IMPORTANCE_HIGH))
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val b = android.app.Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title).setContentText(text).setStyle(android.app.Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
        open?.let { b.setContentIntent(PendingIntent.getActivity(c, REQ_BASE + 9_500, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) }
        nm.notify(REQ_BASE + (id % 9_000).toInt(), b.build())
    } catch (e: Exception) { Quiet.note(e) }
}

/** रिमाइंडर का समय (AlarmManager) - DK का process बंद हो तब भी Android यह चलाता है */
class ReminderAlarm : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra(Reminders.EXTRA_ID, -1L)
        if (id <= 0) return
        val ctx = c.applicationContext
        val late = i.getBooleanExtra(Reminders.EXTRA_LATE, false)
        val pending = goAsync()
        Thread {
            try { Reminders.fire(ctx, id, late) } catch (e: Exception) { Quiet.note(e) } finally { pending.finish() }
        }.start()
    }
}
