package com.dk.assistant.power

import android.content.Context
import android.os.BatteryManager
import com.dk.assistant.DKIsland
import com.dk.assistant.DKLog
import com.dk.assistant.JarvisFx
import com.dk.assistant.NotifSpeak
import com.dk.assistant.NotifSpeakRules
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import com.dk.assistant.ReelStore
import com.dk.assistant.autoreply.AutoReply
import com.dk.assistant.plus.FeatureFlags
import com.dk.assistant.wake.WakeWord
import java.util.Calendar

/**
 * 21 दिसंबर 2026 (मालिक): DK पावर सेवर - Android वाला हिस्सा ([PowerSaverCore] = हिसाब).
 * सुरक्षा वाली सेवाएँ (कवच, ऐप लॉक, रक्षक, आयरन लॉक, पेमेंट गार्ड) जान-बूझकर सूची में नहीं - पावर सेवर इन्हें कभी नहीं रोकता.
 */
object PowerSaver {
    /** एक सेवा: [running] = अभी सच में चल रही (हिसाब), [isOn] / [set] = उसका अपना स्विच */
    class Svc(val item: PowerSaverCore.Item, val isOn: (Context) -> Boolean, val set: (Context, Boolean) -> Unit,
              val running: (Context) -> Boolean = isOn)

    private fun item(k: String, t: String, mA: Double, w: String) = PowerSaverCore.Item(k, t, mA, w)

    val ALL: List<Svc> = listOf(
        Svc(item("wake", "\"Hey DK\" सुनना (माइक हमेशा चालू)", 30.0, "माइक + आवाज़ पहचान लगातार"),
            { WakeWord.enabled(it) }, { c, v -> Prefs.edit(c) { putBoolean(WakeWord.P_ON, v) } }, { WakeWord.active(it) }),
        Svc(item("jarvis_fx", "JARVIS एनिमेशन / इफ़ेक्ट", 6.0, "स्क्रीन पर लगातार चलती चमक"),
            { JarvisFx.enabled(it) }, { c, v -> Prefs.edit(c) { putBoolean(JarvisFx.PREF, v) } }),
        Svc(item("voice_guardian", "वॉइस गार्डियन (आवाज़ से पहचान)", 4.0, "हर बात पर आवाज़ की जाँच"),
            { FeatureFlags.on(it, FeatureFlags.VOICE_GUARDIAN) }, { c, v -> FeatureFlags.set(c, FeatureFlags.VOICE_GUARDIAN, v) }),
        Svc(item("island", "DK आइलैंड (ऊपर की पट्टी)", 3.0, "हर ऐप के ऊपर दिखने वाली पट्टी"),
            { DKIsland.on(it) }, { c, v -> DKIsland.setOn(c, v) }),
        Svc(item("orb", "तैरता ORB", 3.0, "हर ऐप के ऊपर तैरता गोला"),
            { Prefs.floatOrbOn(it) }, { c, v -> Prefs.setFloatOrbOn(c, v) }),
        Svc(item("autoreply", "ऑटो रिप्लाई", 1.5, "हर मैसेज पढ़कर जवाब"),
            { AutoReply.on(it) }, { c, v -> AutoReply.setOn(c, v) }),
        Svc(item("notif_speak", "नोटिफ़िकेशन बोलकर बताना", 1.0, "हर नोटिफ़िकेशन पर आवाज़"),
            { NotifSpeak.on(it) }, { c, v -> Prefs.edit(c) { putBoolean(NotifSpeakRules.PREF_ON, v) } }),
        Svc(item("reel_pill", "रील गिनती की छोटी पट्टी", 1.0, "रील देखते समय ऊपर गिनती"),
            { ReelStore.popupOn(it) }, { c, v -> ReelStore.setPopup(c, v) }),
    )

    private const val SP = "dk_power"
    private const val K_DAY = "day"
    private const val K_LAST = "last_at"
    private const val K_ON = "saver_on"
    private const val K_STOPPED = "stopped"
    private fun sp(c: Context) = c.getSharedPreferences(SP, Context.MODE_PRIVATE)
    private fun today(): Int = Calendar.getInstance().let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }

    fun on(c: Context) = sp(c).getBoolean(K_ON, false)

    /** पिछली गिनती से अब तक जो सेवाएँ चल रही थीं उनका समय जोड़ो (हर ~15 मिनट + स्क्रीन खुलने पर) */
    @Synchronized fun tick(c: Context) = try {
        val p = sp(c); val now = System.currentTimeMillis()
        val e = p.edit()
        if (p.getInt(K_DAY, 0) != today()) { ALL.forEach { e.remove("ms_" + it.item.key) }; e.putInt(K_DAY, today()) }
        else {
            val gap = PowerSaverCore.gap(p.getLong(K_LAST, 0L), now)
            val running = ALL.filter { s -> try { s.running(c) } catch (_: Exception) { false } }.map { it.item.key }.toSet()
            val old = ALL.associate { it.item.key to p.getLong("ms_" + it.item.key, 0L) }
            PowerSaverCore.add(old, running, gap).forEach { (k, v) -> e.putLong("ms_$k", v) }
        }
        e.putLong(K_LAST, now).apply()
    } catch (e: Exception) { Quiet.note(e) }

    fun rows(c: Context): List<PowerSaverCore.Row> {
        tick(c)
        val p = sp(c)
        return PowerSaverCore.rank(ALL.map { s ->
            PowerSaverCore.Row(s.item, p.getLong("ms_" + s.item.key, 0L), try { s.isOn(c) } catch (_: Exception) { false })
        })
    }

    fun capacity(c: Context): Int = try {
        val bm = c.getSystemService(BatteryManager::class.java)
        PowerSaverCore.capacity(bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: 0L,
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0)
    } catch (_: Exception) { PowerSaverCore.DEFAULT_CAPACITY_MAH }

    /** फ़ोन का % और अभी की कुल खपत (mA, फ़ोन बताए तो) */
    fun phoneNow(c: Context): String = try {
        val bm = c.getSystemService(BatteryManager::class.java)
        val lvl = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val ua = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val ma = kotlin.math.abs(ua).let { if (it > 20_000) it / 1000 else it }   // कुछ फ़ोन µA, कुछ mA बताते हैं
        "फ़ोन की बैटरी: ${if (lvl >= 0) "$lvl%" else "-"}" + (if (ma > 0) " • पूरा फ़ोन अभी ~$ma mA खा रहा है" else "") +
            if (bm?.isCharging == true) " • चार्ज हो रहा है" else ""
    } catch (_: Exception) { "" }

    fun setOne(c: Context, key: String, v: Boolean) {
        val s = ALL.firstOrNull { it.item.key == key } ?: return
        tick(c)
        try { s.set(c, v) } catch (e: Exception) { Quiet.note(e) }
        if (v) sp(c).edit().putStringSet(K_STOPPED, stopped(c) - key).apply()   // आपने खुद चालू की = वापसी की सूची से हटी
    }

    private fun stopped(c: Context): Set<String> = sp(c).getStringSet(K_STOPPED, emptySet())?.toSet().orEmpty()

    /** मुख्य स्विच चालू: भारी सेवाएँ बंद (हल्की चालू) - कौन-कौन बंद हुई वह लौटाता है */
    fun turnOn(c: Context): List<PowerSaverCore.Row> {
        val heavy = PowerSaverCore.heavy(rows(c))
        heavy.forEach { r -> ALL.firstOrNull { it.item.key == r.item.key }?.let { s -> try { s.set(c, false) } catch (e: Exception) { Quiet.note(e) } } }
        sp(c).edit().putBoolean(K_ON, true).putStringSet(K_STOPPED, stopped(c) + heavy.map { it.item.key }).apply()
        DKLog.d("पावर सेवर चालू: बंद की = " + heavy.joinToString { it.item.key })
        return heavy
    }

    /** मुख्य स्विच बंद: जो पावर सेवर ने बंद की थीं वही वापस चालू */
    fun turnOff(c: Context): List<String> {
        val nowOn = ALL.filter { try { it.isOn(c) } catch (_: Exception) { false } }.map { it.item.key }.toSet()
        val back = PowerSaverCore.restore(stopped(c), nowOn)
        ALL.filter { it.item.key in back }.forEach { s -> try { s.set(c, true) } catch (e: Exception) { Quiet.note(e) } }
        sp(c).edit().putBoolean(K_ON, false).remove(K_STOPPED).apply()
        DKLog.d("पावर सेवर बंद: वापस चालू = " + back.joinToString())
        return ALL.filter { it.item.key in back }.map { it.item.title }
    }
}
