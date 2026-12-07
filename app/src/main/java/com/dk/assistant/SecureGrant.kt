package com.dk.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/**
 * 7 दिसंबर 2026 (शाम, मालिक): "WRITE_SECURE_SETTINGS इजाज़त बिना कंप्यूटर के, फ़ोन पर ही एक बार में; ताकि
 * 'DK को चालू रखने की इजाज़त अधूरी' पॉपअप हमेशा के लिए बंद हो".
 *
 * तरीका: Shizuku (छोटी library ~60KB, mavenCentral). Shizuku चल रहा हो + DK को उसकी इजाज़त = DK खुद
 * `pm grant <पैकेज> android.permission.WRITE_SECURE_SETTINGS` चलाता है. Shizuku अपने आप वायरलेस डीबगिंग से
 * (उसी की notification में 6 अंकों का पेयरिंग कोड डालकर) बिना PC चालू होता है.
 * libadb-android सीधे नहीं जोड़ी: साथ में 3.7MB Conscrypt + JitPack - रेपो का APK-साइज़ नियम (AGENTS.md §8) टूटता.
 */
object SecureGrantRules {
    const val PERM = "android.permission.WRITE_SECURE_SETTINGS"
    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

    /** "बाद में" = इतने दिन पॉपअप नहीं */
    const val SNOOZE_MS = 7L * 24 * 3_600_000L

    enum class Shz { NOT_INSTALLED, NOT_RUNNING, OLD, NO_PERMISSION, READY }

    fun shizukuState(installed: Boolean, running: Boolean, preV11: Boolean, permitted: Boolean): Shz = when {
        running && preV11 -> Shz.OLD
        running && permitted -> Shz.READY
        running -> Shz.NO_PERMISSION
        installed -> Shz.NOT_RUNNING
        else -> Shz.NOT_INSTALLED
    }

    fun grantCmd(pkg: String): String = "pm grant $pkg $PERM"

    /** हर हालत में मालिक को सीधी हिंदी में अगला कदम */
    fun hint(s: Shz): String = when (s) {
        Shz.NOT_INSTALLED -> "Shizuku ऐप नहीं है। नीचे \"Shizuku लो\" दबाकर Play Store से डालिए, फिर ऊपर के (क)(ख)(ग) करिए।"
        Shz.NOT_RUNNING -> "Shizuku है पर चालू नहीं। Shizuku खोलिए → \"Start via Wireless debugging\" → \"Pairing\" → जो 6 अंकों का कोड दिखे वह Shizuku की सूचना (notification) में डालिए → Start।"
        Shz.OLD -> "Shizuku बहुत पुराना है। Play Store से अपडेट कर लीजिए।"
        Shz.NO_PERMISSION -> "Shizuku चालू है। अब \"इजाज़त दो\" दबाइए और Shizuku के डिब्बे में \"Allow\" चुनिए।"
        Shz.READY -> "Shizuku तैयार है। \"इजाज़त दो\" दबाइए।"
    }

    /**
     * पॉपअप कब: दोनों ठीक = कभी नहीं; "बाद में" के 7 दिन = नहीं; पहली बार = एक बार; कोई इजाज़त सच में हटी
     * (पिछली बार थी, अब नहीं) = हाँ; "बाद में" के 7 दिन पूरे और अब भी कमी = एक बार फिर. बाक़ी हर बार ऐप खुलने पर = नहीं.
     */
    fun shouldPopup(battery: Boolean, secure: Boolean, prevBattery: Boolean, prevSecure: Boolean,
                    shownOnce: Boolean, snoozeUntil: Long, now: Long): Boolean = when {
        battery && secure -> false
        now < snoozeUntil -> false
        !shownOnce -> true
        (prevBattery && !battery) || (prevSecure && !secure) -> true
        else -> snoozeUntil > 0L
    }
}

/** फ़ोन वाला हिस्सा: Shizuku से जाँच / इजाज़त / `pm grant`, और पॉपअप की याद (SharedPreferences) */
object SecureGrant {
    private const val P = "dk_secure_setup"
    const val K_DONE = "setup_done"
    private const val K_SHOWN = "popup_shown"
    private const val K_SNOOZE = "snooze_until"
    private const val K_BAT = "last_battery"
    private const val K_SEC = "last_secure"
    const val REQ_CODE = 4711
    private const val WAIT_S = 20L

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(P, Context.MODE_PRIVATE)

    fun setupDone(c: Context): Boolean = sp(c).getBoolean(K_DONE, false) || Setup.canWriteSecure(c)

    fun installed(c: Context): Boolean = try {
        c.packageManager.getPackageInfo(SecureGrantRules.SHIZUKU_PKG, 0); true
    } catch (e: PackageManager.NameNotFoundException) { false } catch (e: Exception) { Quiet.note(e); false }

    fun state(c: Context): SecureGrantRules.Shz {
        val running = try { Shizuku.pingBinder() } catch (e: Throwable) { false }
        val old = running && try { Shizuku.isPreV11() } catch (e: Throwable) { true }
        val ok = running && !old && try { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (e: Throwable) { false }
        return SecureGrantRules.shizukuState(installed(c), running, old, ok)
    }

    /** Shizuku का "Allow" डिब्बा; जवाब [onDone] में (true = मिल गई) */
    fun askShizuku(onDone: (Boolean) -> Unit) {
        try {
            val l = object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    if (requestCode != REQ_CODE) return
                    Shizuku.removeRequestPermissionResultListener(this)
                    onDone(grantResult == PackageManager.PERMISSION_GRANTED)
                }
            }
            Shizuku.addRequestPermissionResultListener(l)
            Shizuku.requestPermission(REQ_CODE)
        } catch (e: Throwable) { DKLog.d("Shizuku इजाज़त: ${e.message}"); onDone(false) }
    }

    /**
     * Shizuku (adb/shell की ताक़त) से `pm grant` चलाओ. Shizuku 13 में newProcess private है - reflection से
     * (proguard-rules.pro में Shizuku रखा है). background thread पर बुलाएँ. true = इजाज़त सच में मिल गई.
     */
    fun grantNow(c: Context): Boolean {
        if (Setup.canWriteSecure(c)) return markDone(c)
        if (state(c) != SecureGrantRules.Shz.READY) return false
        return try {
            val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            val p = m.invoke(null, arrayOf("sh", "-c", SecureGrantRules.grantCmd(c.packageName)), null, null) as Process
            if (!p.waitFor(WAIT_S, TimeUnit.SECONDS)) p.destroy()
            val ok = Setup.canWriteSecure(c)
            DKLog.d("Shizuku pm grant: " + if (ok) "मिल गई" else "नहीं मिली")
            if (ok) markDone(c) else false
        } catch (e: Throwable) { DKLog.d("Shizuku pm grant: ${e.message}"); false }
    }

    private fun markDone(c: Context): Boolean {
        sp(c).edit().putBoolean(K_DONE, true).putBoolean(K_SEC, true).apply()
        try { Setup.healAccessibility(c) } catch (e: Exception) { Quiet.note(e) }
        return true
    }

    /** ऐप खुला: Shizuku पहले से तैयार है और इजाज़त नहीं = चुपचाप खुद दे दो (मालिक कुछ न दबाए) */
    fun autoGrant(c: Context) {
        if (Setup.canWriteSecure(c)) {
            if (!sp(c).getBoolean(K_DONE, false)) markDone(c)
            return
        }
        val ctx = c.applicationContext
        Thread { try { if (state(ctx) == SecureGrantRules.Shz.READY) grantNow(ctx) } catch (e: Throwable) { Quiet.note(e) } }
            .apply { isDaemon = true }.start()
    }

    /** पॉपअप दिखाना है? (साथ में अभी की हालत याद रखो - अगली बार "सच में हटी?" इसी से) */
    fun popupNow(c: Context, now: Long = System.currentTimeMillis()): Boolean {
        val s = sp(c)
        val bat = Setup.batteryExempt(c); val sec = Setup.canWriteSecure(c)
        val show = SecureGrantRules.shouldPopup(bat, sec, s.getBoolean(K_BAT, false), s.getBoolean(K_SEC, false),
            s.getBoolean(K_SHOWN, false), s.getLong(K_SNOOZE, 0L), now)
        s.edit().putBoolean(K_BAT, bat).putBoolean(K_SEC, sec).apply {
            if (sec) putBoolean(K_DONE, true)
            if (show) putBoolean(K_SHOWN, true).putLong(K_SNOOZE, 0L)
        }.apply()
        return show
    }

    fun snooze(c: Context, now: Long = System.currentTimeMillis()) =
        sp(c).edit().putLong(K_SNOOZE, now + SecureGrantRules.SNOOZE_MS).apply()

    fun open(c: Context) {
        try { c.startActivity(Intent(c, SecureSetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Quiet.note(e) }
    }
}

/** "एक बार का सेटअप" स्क्रीन - चरण-दर-चरण हिंदी में, बिना PC */
class SecureSetupActivity : Activity() {
    private lateinit var status: TextView

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.wrap(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        col.addView(TextView(this).apply { text = "एक बार का सेटअप (बिना कंप्यूटर)"; textSize = 22f; gravity = Gravity.START })
        col.addView(TextView(this).apply { textSize = 16f; setLineSpacing(0f, 1.2f); text = STEPS })
        col.addView(btn("(क) फ़ोन के बारे में खोलो") { go(Settings.ACTION_DEVICE_INFO_SETTINGS) })
        col.addView(btn("(ख) डेवलपर विकल्प खोलो") { go(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) })
        col.addView(btn("Shizuku लो / खोलो") { openShizuku() })
        col.addView(btn("इजाज़त दो") { grant() })
        col.addView(btn("बैटरी रोक हटाओ") { Setup.requestBatteryExempt(this) })
        status = TextView(this).apply { textSize = 17f; setPadding(0, pad, 0, 0); setTextIsSelectable(true) }
        col.addView(status)
        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() { super.onResume(); render() }

    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }

    private fun go(action: String) {
        try { startActivity(Intent(action)) } catch (e: Exception) { try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { Quiet.note(e2) } }
    }

    private fun openShizuku() {
        val i = packageManager.getLaunchIntentForPackage(SecureGrantRules.SHIZUKU_PKG)
        if (i != null) try { startActivity(i); return } catch (e: Exception) { Quiet.note(e) }
        Setup.openUrl(this, A11yNoPc.SHIZUKU_URL)
    }

    private fun render() {
        val sec = Setup.canWriteSecure(this); val bat = Setup.batteryExempt(this)
        status.text = if (sec) "इजाज़त मिल गई ✅" + (if (bat) "" else "\nबस \"बैटरी रोक हटाओ\" भी दबा दीजिए।")
        else SecureGrantRules.hint(SecureGrant.state(this))
    }

    private fun grant() {
        if (Setup.canWriteSecure(this)) { render(); return }
        when (SecureGrant.state(this)) {
            SecureGrantRules.Shz.NO_PERMISSION -> SecureGrant.askShizuku { ok -> runOnUiThread { if (ok) grant() else status.text = "Shizuku में \"Allow\" नहीं चुना। फिर से \"इजाज़त दो\" दबाइए।" } }
            SecureGrantRules.Shz.READY -> {
                status.text = "इजाज़त दे रहा हूँ…"
                Thread {
                    val ok = SecureGrant.grantNow(this)
                    runOnUiThread { if (ok) render() else status.text = "इजाज़त नहीं मिली। Shizuku बंद तो नहीं हुआ? उसे फिर Start करके दोबारा दबाइए।" }
                }.start()
            }
            else -> render()
        }
    }

    companion object {
        const val STEPS = "DK को \"Stop\" या फ़ोन रीस्टार्ट के बाद अपने-आप चालू होने के लिए एक बार की इजाज़त चाहिए। ऐसे दीजिए:\n\n" +
            "(क) सेटिंग्स → फ़ोन के बारे में → \"बिल्ड नंबर\" 7 बार दबाइए (डेवलपर विकल्प चालू)।\n" +
            "(ख) सेटिंग्स → डेवलपर विकल्प → \"वायरलेस डीबगिंग\" चालू कीजिए (Wi-Fi जुड़ा हो)। Xiaomi/Redmi में \"USB debugging (Security settings)\" भी चालू करें।\n" +
            "(ग) Shizuku ऐप खोलिए → \"Start via Wireless debugging\" → \"Pairing\"। फिर वायरलेस डीबगिंग में \"पेयरिंग कोड से डिवाइस जोड़ें\" दबाइए; " +
            "जो 6 अंकों का कोड दिखे, वह Shizuku की सूचना (notification) के बॉक्स में डालिए - स्प्लिट-स्क्रीन की ज़रूरत नहीं। फिर Shizuku में \"Start\"।\n" +
            "(घ) यहाँ लौटकर \"इजाज़त दो\" → Shizuku में \"Allow\"। \"इजाज़त मिल गई ✅\" दिखे तो काम पूरा।\n" +
            "(ङ) \"बैटरी रोक हटाओ\" → \"Allow\"।\n\n" +
            "इजाज़त एक बार मिलने के बाद हमेशा रहती है - Shizuku बाद में बंद हो जाए तब भी।"
    }
}
