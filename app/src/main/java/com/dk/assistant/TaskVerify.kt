package com.dk.assistant

import android.app.AlarmManager
import android.content.Context
import android.media.AudioManager
import kotlinx.coroutines.delay
import java.util.Calendar

/**
 * 15 दिसंबर 2026 (मालिक: "हर काम के बाद स्क्रीन या सिस्टम की हालत पढ़कर पक्का करो - अलार्म सूची में दिखे, मैसेज 'भेजा गया' दिखे,
 * Maps में रास्ता खुला हो, गाना बज रहा हो. बिना जाँच के सफल मत मानो"). फ़ोन से असली हालत ([TaskChain.Facts]) पढ़ता है;
 * फ़ैसला pure [TaskChain.judge] में. कुछ भी पढ़ न सके = UNKNOWN (तब पुराना सबूत - कभी झूठा "हुआ" नहीं).
 */
object TaskVerify {
    /** काम से पहले की हालत (अभी सिर्फ़ अगला अलार्म - नया अलार्म पहचानने को) */
    data class Snap(val alarm: Long)

    private fun nextAlarm(c: Context): Long = try {
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextAlarmClock?.triggerTime ?: 0L
    } catch (e: Exception) { Quiet.note(e); 0L }

    private fun hm(ms: Long): Pair<Int, Int>? = if (ms <= 0) null else Calendar.getInstance().apply { timeInMillis = ms }
        .let { it.get(Calendar.HOUR_OF_DAY) to it.get(Calendar.MINUTE) }

    private fun audio(c: Context) = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun inCall(c: Context): Boolean = try {
        audio(c).mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION || it == AudioManager.MODE_RINGTONE }
    } catch (e: Exception) { Quiet.note(e); false }

    fun before(c: Context): Snap = Snap(nextAlarm(c))

    /** जिन कामों की जाँच फ़ोन ख़ुद कर सकता है */
    fun checks(item: TaskQueue.Item): Boolean = item.domain in setOf("alarm", "youtube", "music", "maps", "call") ||
        (item.domain == "whatsapp" && item.kind == TaskQueue.Kind.WHATSAPP_SEND) || item.domain.startsWith("app:")

    /** काम के बाद: हालत पढ़ो (बदलाव आने में देर हो सकती है - कुछ बार देखो), फिर [TaskChain.judge] */
    suspend fun check(svc: DKAccessibilityService, item: TaskQueue.Item, snap: Snap): TaskChain.Check {
        if (!checks(item)) return TaskChain.Check(TaskChain.Verdict.UNKNOWN)
        var last = TaskChain.Check(TaskChain.Verdict.UNKNOWN)
        val tries = when (item.domain) { "alarm" -> 6; "youtube", "music" -> 10; "maps" -> 8; "call" -> 6; else -> 4 }
        repeat(tries) { i ->
            if (i > 0) delay(500)
            val needScreen = item.domain == "maps" || item.domain == "whatsapp" || item.domain.startsWith("app:")
            val scr = if (needScreen) try { svc.readScreen() } catch (e: Exception) { Quiet.note(e); null } else null
            val a = nextAlarm(svc)
            val f = TaskChain.Facts(
                alarmBefore = snap.alarm, alarmAfter = a, alarmHM = hm(a),
                music = try { audio(svc).isMusicActive } catch (e: Exception) { Quiet.note(e); false },
                pkg = scr?.packageName ?: svc.currentPackage(), screen = scr?.text.orEmpty().take(4000), inCall = inCall(svc)
            )
            last = TaskChain.judge(item, f)
            if (last.verdict == TaskChain.Verdict.OK) return last
        }
        return last
    }
}
