package com.dk.assistant.ironlock

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import com.dk.assistant.AppLockRules
import com.dk.assistant.Quiet
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Calendar

/**
 * 6 दिसंबर 2026: DK आयरन लॉक की स्थायी मेमोरी. Device-protected storage - फ़ोन restart के बाद (स्क्रीन लॉक खुलने से
 * पहले भी) पढ़ा जा सके. सीक्रेट पिन सिर्फ़ hash में ([AppLockRules.seal]) - कहीं दिखता नहीं.
 */
object IronStore {
    private const val FILE = "dk_iron_lock"
    private const val K_ARMED = "armed"
    private const val K_PHASE = "phase"
    private const val K_TIMER_MIN = "timer_min"
    private const val K_LOCK_MIN = "lock_min"
    private const val K_PUZZLE = "puzzle_on"
    private const val K_EMG_MAX = "emg_max"
    private const val K_EMG_MIN = "emg_min"
    private const val K_PIN = "pin_hash"
    private const val K_PIN_LEN = "pin_len"
    private const val K_PIN_FAILS = "pin_fails"
    private const val K_PIN_BLOCK = "pin_block"
    private const val K_TIMER_DL = "timer_dl"
    private const val K_LOCK_DL = "lock_dl"
    private const val K_EMG_DL = "emg_dl"
    private const val K_LOCK_TOTAL_MIN = "lock_total_min"
    private const val K_LOCK_START = "lock_start"
    private const val K_LOCK_EMG = "lock_emg"
    private const val K_LOCK_TAMPER = "lock_tamper"
    private const val K_EMG_DAY = "emg_day"
    private const val K_EMG_USED = "emg_used"
    private const val K_EMG_DAY_EL = "emg_day_el"
    private const val K_EMG_DAY_BOOT = "emg_day_boot"
    private const val K_HISTORY = "history"
    private const val HISTORY_MAX = 60

    @Volatile private var sp: SharedPreferences? = null

    fun p(c: Context): SharedPreferences = sp ?: synchronized(this) {
        sp ?: run {
            val app = c.applicationContext ?: c
            val dp = try { app.createDeviceProtectedStorageContext() } catch (e: Exception) { Quiet.note(e); app }
            dp.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { sp = it }
        }
    }

    private inline fun edit(c: Context, f: SharedPreferences.Editor.() -> Unit) { p(c).edit().apply(f).apply() }

    // ---------------------------------------------------------------- घड़ियाँ
    fun boot(c: Context): Int = try { Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, -1) } catch (e: Exception) { Quiet.note(e); -1 }
    fun autoTime(c: Context): Boolean = try { Settings.Global.getInt(c.contentResolver, Settings.Global.AUTO_TIME, 1) == 1 } catch (e: Exception) { Quiet.note(e); true }
    fun wall() = System.currentTimeMillis()
    fun elapsed() = SystemClock.elapsedRealtime()

    fun newDeadline(c: Context, ms: Long) = IronRules.Deadline.start(ms, wall(), elapsed(), boot(c))
    fun left(c: Context, d: IronRules.Deadline?) = if (d == null) 0L else IronRules.left(d, wall(), elapsed(), boot(c), autoTime(c))

    // ---------------------------------------------------------------- सेटिंग
    fun armed(c: Context) = p(c).getBoolean(K_ARMED, false)
    fun setArmed(c: Context, v: Boolean) = edit(c) { putBoolean(K_ARMED, v) }
    fun phase(c: Context) = try { IronRules.Phase.valueOf(p(c).getString(K_PHASE, null) ?: "OFF") } catch (e: Exception) { Quiet.note(e); IronRules.Phase.OFF }
    fun setPhase(c: Context, v: IronRules.Phase) { p(c).edit().putString(K_PHASE, v.name).commit() }

    fun timerMin(c: Context) = p(c).getInt(K_TIMER_MIN, IronRules.TIMER_DEFAULT)
    fun setTimerMin(c: Context, m: Int) = edit(c) { putInt(K_TIMER_MIN, IronRules.clampTimer(m)) }
    fun lockMin(c: Context) = p(c).getInt(K_LOCK_MIN, IronRules.LOCK_DEFAULT)
    fun setLockMin(c: Context, m: Int) = edit(c) { putInt(K_LOCK_MIN, IronRules.clampLock(m)) }
    fun puzzleOn(c: Context) = p(c).getBoolean(K_PUZZLE, true)
    fun setPuzzleOn(c: Context, v: Boolean) = edit(c) { putBoolean(K_PUZZLE, v) }
    fun emgMax(c: Context) = p(c).getInt(K_EMG_MAX, IronRules.EMG_COUNT_DEFAULT)
    fun setEmgMax(c: Context, n: Int) = edit(c) { putInt(K_EMG_MAX, IronRules.clampEmgCount(n)) }
    fun emgMin(c: Context) = p(c).getInt(K_EMG_MIN, IronRules.EMG_MIN_DEFAULT)
    fun setEmgMin(c: Context, m: Int) = edit(c) { putInt(K_EMG_MIN, IronRules.clampEmgMin(m)) }

    // ---------------------------------------------------------------- सीक्रेट पिन
    fun hasPin(c: Context) = !p(c).getString(K_PIN, null).isNullOrBlank()
    fun pinLen(c: Context) = p(c).getInt(K_PIN_LEN, 0)
    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p(c).edit().putString(K_PIN, AppLockRules.seal(pin, salt)).putInt(K_PIN_LEN, pin.length).putInt(K_PIN_FAILS, 0).commit()
    }

    /** पिन अभी बंद है तो कितनी देर (5 गलत = 30 मिनट) */
    fun pinWait(c: Context): Long {
        if (!IronRules.pinBlocked(p(c).getInt(K_PIN_FAILS, 0))) return 0L
        val d = IronRules.Deadline.parse(p(c).getString(K_PIN_BLOCK, null)) ?: return 0L
        val l = left(c, d)
        if (l <= 0L) edit(c) { putInt(K_PIN_FAILS, 0); remove(K_PIN_BLOCK) }
        return l
    }

    sealed class PinResult { object Ok : PinResult(); data class Wrong(val left: Int) : PinResult(); data class Blocked(val ms: Long) : PinResult() }

    fun checkPin(c: Context, pin: String): PinResult {
        val w = pinWait(c)
        if (w > 0L) return PinResult.Blocked(w)
        if (AppLockRules.check(pin, p(c).getString(K_PIN, null))) { edit(c) { putInt(K_PIN_FAILS, 0) }; return PinResult.Ok }
        val f = p(c).getInt(K_PIN_FAILS, 0) + 1
        val e = p(c).edit().putInt(K_PIN_FAILS, f)
        if (IronRules.pinBlocked(f)) e.putString(K_PIN_BLOCK, newDeadline(c, IronRules.PIN_BLOCK_MS).str())
        e.commit()
        return if (IronRules.pinBlocked(f)) PinResult.Blocked(IronRules.PIN_BLOCK_MS) else PinResult.Wrong(IronRules.PIN_TRIES - f)
    }

    // ---------------------------------------------------------------- अंत-समय
    private fun dl(c: Context, k: String) = IronRules.Deadline.parse(p(c).getString(k, null))
    private fun setDl(c: Context, k: String, d: IronRules.Deadline?) { p(c).edit().apply { if (d == null) remove(k) else putString(k, d.str()) }.commit() }
    fun timerDl(c: Context) = dl(c, K_TIMER_DL)
    fun setTimerDl(c: Context, d: IronRules.Deadline?) = setDl(c, K_TIMER_DL, d)
    fun lockDl(c: Context) = dl(c, K_LOCK_DL)
    fun setLockDl(c: Context, d: IronRules.Deadline?) = setDl(c, K_LOCK_DL, d)
    fun emgDl(c: Context) = dl(c, K_EMG_DL)
    fun setEmgDl(c: Context, d: IronRules.Deadline?) = setDl(c, K_EMG_DL, d)

    /** इस लॉक की अवधि (मिनट) - पहेली वाला रास्ता इसी से तय */
    fun lockTotalMin(c: Context) = p(c).getInt(K_LOCK_TOTAL_MIN, lockMin(c))
    fun beginLock(c: Context, min: Int) {
        p(c).edit().putInt(K_LOCK_TOTAL_MIN, min).putLong(K_LOCK_START, wall()).putInt(K_LOCK_EMG, 0).putBoolean(K_LOCK_TAMPER, false).commit()
    }
    fun lockStart(c: Context) = p(c).getLong(K_LOCK_START, 0L)
    fun lockEmg(c: Context) = p(c).getInt(K_LOCK_EMG, 0)
    fun markTamper(c: Context) = edit(c) { putBoolean(K_LOCK_TAMPER, true) }
    fun tamper(c: Context) = p(c).getBoolean(K_LOCK_TAMPER, false)

    // ---------------------------------------------------------------- इमरजेंसी गिनती (रोज़ रात 12 बजे शून्य)
    fun today(): Int { val k = Calendar.getInstance(); return k.get(Calendar.YEAR) * 10_000 + (k.get(Calendar.MONTH) + 1) * 100 + k.get(Calendar.DAY_OF_MONTH) }

    fun emgUsed(c: Context): Int {
        val s = p(c)
        val day = s.getInt(K_EMG_DAY, 0)
        val since = if (s.getInt(K_EMG_DAY_BOOT, -2) == boot(c)) elapsed() - s.getLong(K_EMG_DAY_EL, 0L) else -1L
        if (day == 0 || IronRules.newDay(day, today(), autoTime(c), since)) {
            s.edit().putInt(K_EMG_DAY, today()).putInt(K_EMG_USED, 0).putLong(K_EMG_DAY_EL, elapsed()).putInt(K_EMG_DAY_BOOT, boot(c)).commit()
            return 0
        }
        return s.getInt(K_EMG_USED, 0)
    }
    fun emgLeft(c: Context) = (emgMax(c) - emgUsed(c)).coerceAtLeast(0)
    fun useEmg(c: Context) {
        val u = emgUsed(c) + 1
        p(c).edit().putInt(K_EMG_USED, u).putInt(K_LOCK_EMG, lockEmg(c) + 1).commit()
    }

    // ---------------------------------------------------------------- हिस्ट्री
    data class Entry(val start: Long, val plannedMin: Int, val ranMs: Long, val emg: Int, val how: IronRules.How, val tamper: Boolean)

    fun addHistory(c: Context, e: Entry) {
        val arr = try { JSONArray(p(c).getString(K_HISTORY, "[]")) } catch (ex: Exception) { Quiet.note(ex); JSONArray() }
        val out = JSONArray()
        out.put(JSONObject().put("s", e.start).put("p", e.plannedMin).put("r", e.ranMs).put("e", e.emg).put("h", e.how.id).put("t", e.tamper))
        for (i in 0 until minOf(arr.length(), HISTORY_MAX - 1)) out.put(arr.opt(i))
        edit(c) { putString(K_HISTORY, out.toString()) }
    }

    fun history(c: Context): List<Entry> = try {
        val arr = JSONArray(p(c).getString(K_HISTORY, "[]"))
        (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { o -> Entry(o.optLong("s"), o.optInt("p"), o.optLong("r"), o.optInt("e"), IronRules.How.of(o.optString("h")), o.optBoolean("t")) }
        }
    } catch (e: Exception) { Quiet.note(e); emptyList() }
}
