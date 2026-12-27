package com.dk.assistant.onboard

import android.Manifest
import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.dk.assistant.DKLog
import com.dk.assistant.PersonaType
import com.dk.assistant.PhoneVoice
import com.dk.assistant.Prefs
import com.dk.assistant.Setup
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.sin
import kotlin.random.Random

/**
 * 13 दिसंबर 2026 (मालिक): Android फ़ोन का परिचय + खुद का कैलिब्रेशन ([CalibrationRules] में कदम और लाइनें).
 * AMOLED काली स्क्रीन, DK के नीले कण + किनारे की चमक, ऊपर गिनते HUD नंबर, नीचे DK की बोली हुई लाइन.
 * हर इजाज़त अपने कदम पर, "अभी नहीं" के साथ. कुछ भी fail हो = अगला कदम (कभी crash / अटकना नहीं).
 * वॉल्यूम और रोशनी हमेशा पहले जैसी लौटती है (बीच में बंद करो तब भी - [restore]).
 */
class CalibrationActivity : AppCompatActivity() {
    private val dp by lazy { resources.displayMetrics.density }
    /** 16 दिसंबर 2026 (मालिक: "Calibration की नीली चमक हटाओ, Liquid Orange लगाओ"): Liquid थीम में नीले की जगह नारंगी #FF6B35 */
    private val liquid get() = com.dk.assistant.ui.ClayTheme.current.raised
    private val blue = if (com.dk.assistant.ui.ClayTheme.current.raised) 0xFFFF6B35.toInt() else PersonaType.DK.color
    private val ink get() = if (liquid) com.dk.assistant.ui.ClayTheme.t.text else Color.WHITE
    private lateinit var particles: DkParticleView
    private lateinit var caption: TextView
    private lateinit var stepLabel: TextView
    private lateinit var hud: LinearLayout
    private lateinit var choices: LinearLayout

    // पहले की हालत (लौटाने के लिए)
    private var volOrig = -1
    private var brightOrig = -1
    private var brightModeOrig = -1
    private var waitingSettings: CompletableDeferred<Unit>? = null
    private var permWait: CompletableDeferred<Boolean>? = null
    private var done = false

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        if (liquid) frame.setBackgroundColor(com.dk.assistant.ui.ClayTheme.t.bg)
        particles = DkParticleView(this, blue)
        frame.addView(particles, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * dp).toInt(); setPadding(p, (36 * dp).toInt(), p, p)
        }
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        stepLabel = TextView(this).apply {
            textSize = 13f; setTextColor(blue); typeface = Typeface.MONOSPACE; letterSpacing = 0.15f
            text = "DK CALIBRATION"
        }
        top.addView(stepLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(TextView(this).apply {
            text = "छोड़ें"; textSize = 14f; setTextColor(0xFF9CA3AF.toInt())
            val p = (12 * dp).toInt(); setPadding(p, p, p, p); minHeight = (44 * dp).toInt()
            setOnClickListener { finishCalibration() }
        })
        root.addView(top)
        hud = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        root.addView(hud, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = (24 * dp).toInt() })
        caption = TextView(this).apply {
            textSize = 18f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f)
            setShadowLayer(14f, 0f, 0f, blue)
            if (liquid) { setTextColor(ink); setShadowLayer(6f, 0f, 0f, 0x40FF6B35) }
        }
        root.addView(caption, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        choices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        root.addView(choices, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (14 * dp).toInt() })
        setContentView(frame)
        lifecycleScope.launch { run() }
    }

    override fun onResume() {
        super.onResume()
        waitingSettings?.complete(Unit)   // सेटिंग का पन्ना खोला था - लौटते ही आगे
    }

    override fun onDestroy() {
        restore()
        if (!done) PhoneVoice.stop()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ कहानी

    private suspend fun run() {
        try {
            step(1); particles.wake()
            say(CalibrationRules.WAKE)
            step(2); scanSpecs()
            step(3); hands()
            step(4); eyes()
            step(5); voiceCheck(); earsCheck()
            step(6); lightCheck()
            step(7); wakeProfile()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            DKLog.caught("Calibration.run", e)
        } finally {
            restore()
        }
        if (!isFinishing) finishCalibration()
    }

    private fun step(n: Int) { stepLabel.text = "DK CALIBRATION  ·  $n / ${CalibrationRules.STEPS}" }

    private suspend fun say(text: String) {
        caption.text = text
        particles.speaking = true
        val t0 = System.currentTimeMillis()
        val ok = try { withTimeoutOrNull(15_000) { PhoneVoice.say(applicationContext, text) } ?: false } catch (e: Exception) { DKLog.caught("Calibration.say", e); false }
        // आवाज़ न चली = पढ़ने का समय दो
        val left = CalibrationRules.readMs(text) - (System.currentTimeMillis() - t0)
        if (!ok && left > 0) delay(left)
        particles.speaking = false
        delay(250)
    }

    // ---- कदम 2: फ़ोन की जाँच (कोई इजाज़त नहीं)
    private suspend fun scanSpecs() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo().also { m -> try { am?.getMemoryInfo(m) } catch (e: Exception) { DKLog.caught("Calibration.mem", e) } }
        val free = try { StatFs(Environment.getDataDirectory().path).availableBytes } catch (_: Exception) { 0L }
        val total = try { StatFs(Environment.getDataDirectory().path).totalBytes } catch (_: Exception) { 0L }
        val bat = try { (getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 } catch (_: Exception) { -1 }
        val battery = bat.coerceIn(0, 100)
        hud.removeAllViews()
        hudRow("DEVICE", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}", null)
        hudRow("RAM", null, CalibrationRules.ramGb(mi.totalMem).toIntOrNull() ?: 0, " GB  (खाली ${CalibrationRules.size(mi.availMem)})")
        hudRow("STORAGE FREE", null, (free / (1024L * 1024 * 1024)).toInt(), " GB / ${CalibrationRules.size(total)}")
        hudRow("BATTERY", null, battery, " %")
        hudRow("ANDROID", "${Build.VERSION.RELEASE}  (API ${Build.VERSION.SDK_INT})", null)
        // 17 दिसंबर 2026 (Module 2): CPU, स्क्रीन, माइक / स्पीकर, नेटवर्क
        val dm = resources.displayMetrics
        hudRow("CPU / SCREEN", "${Runtime.getRuntime().availableProcessors()} cores  ·  ${maxOf(dm.widthPixels, dm.heightPixels)}x${minOf(dm.widthPixels, dm.heightPixels)}", null)
        val pm = packageManager
        hudRow("MIC / SPEAKER / NET", "${CalibrationPlus.yesNo(pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE))} / " +
            "${CalibrationPlus.yesNo(pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT))} / ${netName()}", null)
        delay(900)
        say(CalibrationRules.specsLine(CalibrationRules.ramGb(mi.totalMem), CalibrationRules.freeGb(free), battery))
    }

    // ---- कदम 3: हाथ = ऐप्स + Accessibility
    private suspend fun hands() {
        val apps = withContext(Dispatchers.IO) {
            try {
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.distinct().size
            } catch (e: Exception) { DKLog.caught("Calibration.apps", e); 0 }
        }
        hudRow("APPS", null, apps, " launchable")
        say(CalibrationRules.appsLine(apps))
        if (Setup.accessibilityOn(this)) { say(CalibrationRules.APPS_READY); return }
        val open = choose("एक्सेसिबिलिटी चालू करें", "अभी नहीं")
        if (open) openSettingsAndWait(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        hudRow("ACCESSIBILITY", if (Setup.accessibilityOn(this)) "ON" else "OFF (बाद में)", null)
    }

    // ---- कदम 4: आँखें = Downloads (इजाज़त सिर्फ़ यहाँ)
    private suspend fun eyes() {
        var count = downloads()
        if (count == null) {
            caption.text = "डाउनलोड्स देखने के लिए फ़ाइलों की इजाज़त चाहिए।"
            if (choose("फ़ाइलें देखने दो", "अभी नहीं")) {
                requestStorage()
                count = downloads()
            }
        }
        val (n, bytes) = count ?: (-1 to 0L)
        hudRow("DOWNLOADS", if (n < 0) "इजाज़त नहीं" else "$n फ़ाइलें · ${CalibrationRules.size(bytes)}", null)
        say(CalibrationRules.downloadsLine(n))
    }

    /** (गिनती, साइज़) - देख ही न पाए = null */
    private suspend fun downloads(): Pair<Int, Long>? = withContext(Dispatchers.IO) {
        try {
            val canAll = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()
            val canMedia = if (Build.VERSION.SDK_INT >= 33) has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO)
                else has(Manifest.permission.READ_EXTERNAL_STORAGE)
            if (!canAll && !canMedia) return@withContext null
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            var n = 0; var size = 0L
            dir?.walkTopDown()?.maxDepth(3)?.forEach { f -> if (f.isFile) { n++; size += f.length() } ; if (n > 20_000) return@forEach }
            n to size
        } catch (e: Exception) { DKLog.caught("Calibration.downloads", e); null }
    }

    private fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private suspend fun requestStorage() {
        val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        val w = CompletableDeferred<Boolean>(); permWait = w
        try { requestPermissions(perms, RC_STORAGE) } catch (e: Exception) { DKLog.caught("Calibration.perm", e); w.complete(false) }
        withTimeoutOrNull(60_000) { w.await() }
        permWait = null
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == RC_STORAGE || requestCode == RC_MIC) permWait?.complete(grantResults.any { it == PackageManager.PERMISSION_GRANTED })
    }

    // ---- कदम 5: आवाज़ (STREAM_MUSIC 25% -> 80% -> पहले जैसा)
    private suspend fun voiceCheck() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val max = try { am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0 } catch (_: Exception) { 0 }
        if (am != null && max > 0 && volOrig < 0) volOrig = try { am.getStreamVolume(AudioManager.STREAM_MUSIC) } catch (_: Exception) { -1 }
        val parts = CalibrationRules.VOICE_PARTS
        say(parts[0])
        if (am != null && max > 0) volumeTo(am, CalibrationRules.volIndex(max, CalibrationRules.VOL_LOW))
        hudRow("VOLUME", "${(CalibrationRules.VOL_LOW * 100).toInt()}%", null)
        say(parts[1])
        if (am != null && max > 0) volumeTo(am, CalibrationRules.volIndex(max, CalibrationRules.VOL_HIGH))
        hudRow("VOLUME", "${(CalibrationRules.VOL_HIGH * 100).toInt()}%", null)
        say(parts[2])
        if (am != null && volOrig >= 0) { volumeTo(am, volOrig); volOrig = -1 }
        say(parts[3])
    }

    private fun netName(): String = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val nc = cm?.getNetworkCapabilities(cm.activeNetwork)
        CalibrationPlus.netLabel(nc?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true,
            nc?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true,
            nc?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) == true)
    } catch (_: Exception) { "?" }

    // ---- कदम 5 (आगे): कमरे का शोर + Echo Guard (17 दिसंबर 2026, Module 2)
    private suspend fun micReady(): Boolean {
        if (has(Manifest.permission.RECORD_AUDIO)) return true
        val w = CompletableDeferred<Boolean>(); permWait = w
        try { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), RC_MIC) } catch (e: Exception) { DKLog.caught("Calibration.mic", e); w.complete(false) }
        withTimeoutOrNull(60_000) { w.await() }
        permWait = null
        return has(Manifest.permission.RECORD_AUDIO)
    }

    private suspend fun earsCheck() {
        if (!micReady()) return
        clearHud()
        say(CalibrationPlus.EARS_INTRO)
        val amb = CalibAudio.listen(2000, aec = false)
        val db = CalibrationPlus.roomDb(amb)
        hudRow("ROOM NOISE", null, db, " dB  (${CalibrationPlus.noiseLabel(db)})")
        say(CalibrationPlus.noiseLine(db))
        val ambAec = CalibAudio.listen(800, aec = true)
        val tone = CalibAudio.toneEcho()
        val leak = CalibrationPlus.leakDb(tone, ambAec)
        com.dk.assistant.EchoGuard.save(applicationContext, leak, db)
        Prefs.edit(this) { putString(com.dk.assistant.wake.WakeWord.P_SENSE, CalibrationPlus.wakeSense(db)) }
        hudRow("ECHO GUARD", null, leak, " dB  x${"%.2f".format(CalibrationPlus.echoFactor(leak))}")
        say(CalibrationPlus.echoLine(leak))
    }

    // ---- कदम 7: "हे डीके" 3 बार + नाम + भाषा (17 दिसंबर 2026, Module 2)
    private suspend fun wakeProfile() {
        clearHud()
        if (micReady()) {
            say(CalibrationPlus.WAKE_INTRO)
            val amb = CalibAudio.listen(700, aec = false)
            val oks = ArrayList<Boolean>()
            for (i in 1..3) {
                caption.text = CalibrationPlus.wakeTry(i)
                try { android.media.ToneGenerator(AudioManager.STREAM_MUSIC, 70).apply { startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 150) }.also { delay(250); it.release() } } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
                val v = CalibAudio.listen(2200, aec = false, peak = true)
                val ok = CalibrationPlus.wakeSampleOk(v, amb); oks.add(ok)
                hudRow("HEY DK $i/3", if (ok) "✓" else "धीमा", null)
            }
            val trained = CalibrationPlus.wakeTrained(oks)
            Prefs.edit(this) { putBoolean(CalibrationPlus.P_WAKE_TRAINED, trained) }
            say(CalibrationPlus.wakeDone(trained))
            if (choose("हाँ, \"हे डीके\" चालू करो", "अभी नहीं")) Prefs.edit(this) { putBoolean(com.dk.assistant.wake.WakeWord.P_ON, true); putBoolean("mic_user_off", false) }
        }
        say(CalibrationPlus.NAME_ASK)
        val name = CalibrationPlus.cleanName(askName(Prefs.str(this, "user_name", "").ifBlank { CalibrationPlus.DEFAULT_NAME }))
        Prefs.edit(this) { putString("user_name", name) }
        hudRow("NAME", name, null)
        say(CalibrationPlus.nameSaved(name))
        say(CalibrationPlus.LANG_ASK)
        val hinglish = choose("Hinglish", "English")
        try { com.dk.assistant.UiLang.set(applicationContext, if (hinglish) com.dk.assistant.UiLang.HINGLISH else com.dk.assistant.UiLang.EN) } catch (e: Exception) { DKLog.caught("Calibration.lang", e) }
        hudRow("LANGUAGE", if (hinglish) "Hinglish" else "English", null)
    }

    private fun clearHud() { hud.removeAllViews(); rows.clear() }

    /** नाम का डिब्बा + "सेव" बटन. 90 s कुछ नहीं = पहले वाला नाम */
    private suspend fun askName(cur: String): String {
        val w = CompletableDeferred<String>()
        choices.removeAllViews()
        val ed = android.widget.EditText(this).apply {
            setText(cur); setSelection(text.length); setSingleLine(); textSize = 17f; setTextColor(ink)
            setHintTextColor(Color.GRAY); hint = CalibrationPlus.DEFAULT_NAME
        }
        choices.addView(ed, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        choices.addView(btn("सेव करो", true) { w.complete(ed.text.toString()) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (52 * dp).toInt()).apply { topMargin = (6 * dp).toInt() })
        val r = withTimeoutOrNull(90_000) { w.await() } ?: cur
        try { (getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(ed.windowToken, 0) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
        choices.removeAllViews()
        return r
    }

    private suspend fun volumeTo(am: AudioManager, target: Int) {
        val now = try { am.getStreamVolume(AudioManager.STREAM_MUSIC) } catch (_: Exception) { return }
        for (v in CalibrationRules.ramp(now, target, 6)) {
            try { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) } catch (e: Exception) { DKLog.caught("Calibration.vol", e); return }
            delay(90)
        }
    }

    // ---- कदम 6: रोशनी (इजाज़त हो = सिस्टम की; न हो = खिड़की की झलक, फिर भी असर दिखे)
    private suspend fun lightCheck() {
        var system = canWrite()
        if (!system) {
            caption.text = "स्क्रीन की रोशनी बदलने के लिए 'सिस्टम सेटिंग बदलें' की इजाज़त चाहिए (बिना इजाज़त सिर्फ़ झलक दिखेगी)।"
            if (choose("इजाज़त दें", "बिना इजाज़त चलाओ")) {
                openSettingsAndWait(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName")))
                system = canWrite()
            }
        }
        if (system) try {
            brightModeOrig = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            brightOrig = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        } catch (e: Exception) { DKLog.caught("Calibration.bright", e); system = false }
        val parts = CalibrationRules.LIGHT_PARTS
        say(parts[0])
        brightTo(system, CalibrationRules.BRIGHT_LOW, CalibrationRules.WIN_LOW)
        hudRow("BRIGHTNESS", if (system) "LOW" else "LOW (झलक)", null)
        say(parts[1])
        brightTo(system, CalibrationRules.BRIGHT_HIGH, CalibrationRules.WIN_HIGH)
        hudRow("BRIGHTNESS", if (system) "HIGH" else "HIGH (झलक)", null)
        say(parts[2])
        restoreBrightness()
        say(parts[3])
    }

    private fun canWrite(): Boolean = try { Settings.System.canWrite(this) } catch (_: Exception) { false }

    private suspend fun brightTo(system: Boolean, sysTarget: Int, winTarget: Float) {
        val lp0 = window.attributes.screenBrightness
        val from = if (lp0 in 0f..1f) lp0 else 0.5f
        val sysFrom = if (system) try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) } catch (_: Exception) { 128 } else 0
        val sys = CalibrationRules.ramp(sysFrom, sysTarget, 8)
        val win = CalibrationRules.rampF(from, winTarget, 8)
        for (i in win.indices) {
            try {
                val lp = window.attributes; lp.screenBrightness = win[i]; window.attributes = lp
                if (system) Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, sys.getOrElse(i) { sysTarget })
            } catch (e: Exception) { DKLog.caught("Calibration.brightTo", e) }
            delay(70)
        }
    }

    private fun restoreBrightness() {
        try { val lp = window.attributes; lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; window.attributes = lp } catch (e: Exception) { DKLog.caught("Calibration.win", e) }
        if (brightOrig >= 0 && canWrite()) try {
            Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, brightOrig)
            if (brightModeOrig >= 0) Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, brightModeOrig)
        } catch (e: Exception) { DKLog.caught("Calibration.restoreBright", e) }
        brightOrig = -1; brightModeOrig = -1
    }

    /** बीच में बंद / गलती - वॉल्यूम और रोशनी पहले जैसी */
    private fun restore() {
        if (volOrig >= 0) try { (getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.setStreamVolume(AudioManager.STREAM_MUSIC, volOrig, 0) } catch (e: Exception) { DKLog.caught("Calibration.restoreVol", e) }
        volOrig = -1
        restoreBrightness()
    }

    // ------------------------------------------------------------------ बटन / सेटिंग

    /** दो बटन - पहला = true, दूसरा = false. 90 सेकंड कुछ न दबाया = false (कभी अटके नहीं) */
    private suspend fun choose(yes: String, no: String): Boolean {
        val w = CompletableDeferred<Boolean>()
        choices.removeAllViews()
        choices.addView(btn(yes, true) { w.complete(true) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (52 * dp).toInt()))
        choices.addView(btn(no, false) { w.complete(false) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (48 * dp).toInt()).apply { topMargin = (6 * dp).toInt() })
        val r = withTimeoutOrNull(90_000) { w.await() } ?: false
        choices.removeAllViews()
        return r
    }

    private fun btn(label: String, main: Boolean, onTap: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = 15f; stateListAnimator = null
        setTextColor(if (main) Color.BLACK else blue)
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 26 * dp
            if (main) setColor(blue) else { setColor(Color.TRANSPARENT); setStroke((1.5f * dp).toInt(), blue) }
        }
        if (liquid) {
            // Liquid Orange: मुख्य = नारंगी ढलान वाली गोली (सफ़ेद अक्षर), दूसरा = उभरी off-white गोली (नारंगी अक्षर)
            val k = com.dk.assistant.ui.ClayTheme.t
            setTextColor(if (main) k.onAccent else 0xFFD9431F.toInt())
            typeface = Typeface.DEFAULT_BOLD
            // 27 दिसंबर 2026 (मालिक): बटन = साझा मुलायम रूप (पीछे चौकोर घेरा / दबाने पर धुँधली चमक नहीं)
            background = if (main) com.dk.assistant.ui.ClayCard.accentButton(com.dk.assistant.ui.ClayDrawable.FULL, 4 * dp)
                else com.dk.assistant.ui.ClayCard.pressedCard(com.dk.assistant.ui.ClayDrawable.FULL, 4 * dp)
        }
        setOnClickListener { onTap() }
    }

    private suspend fun openSettingsAndWait(i: Intent) {
        val w = CompletableDeferred<Unit>()
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            delay(600)               // onResume तुरंत न पकड़े
            waitingSettings = w
            withTimeoutOrNull(180_000) { w.await() }
        } catch (e: Exception) { DKLog.caught("Calibration.settings", e) }
        waitingSettings = null
        delay(400)
    }

    // ------------------------------------------------------------------ HUD (गिनते नंबर)

    private val rows = mutableMapOf<String, TextView>()

    /** [text] सीधा, या [num] 0 से गिनता हुआ + [suffix] */
    private fun hudRow(label: String, text: String?, num: Int?, suffix: String = "") {
        val tv = rows[label] ?: TextView(this).apply {
            typeface = Typeface.MONOSPACE; textSize = 15f; setTextColor(ink)
            val p = (6 * dp).toInt(); setPadding(p, p, p, p)
            hud.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            alpha = 0f; animate().alpha(1f).setDuration(400).start()
            rows[label] = this
        }
        val head = "▸ ${label.padEnd(14)} "
        if (num == null) { tv.text = head + text.orEmpty(); return }
        ValueAnimator.ofInt(0, num).apply {
            duration = 1100
            addUpdateListener { tv.text = head + it.animatedValue + suffix }
        }.start()
    }

    private fun finishCalibration() {
        if (done) return
        done = true
        restore()
        markDone(this)
        PhoneVoice.stop()
        try {
            startActivity(Intent(this, com.dk.assistant.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (e: Exception) { DKLog.caught("Calibration.main", e) }
        finish()
    }

    companion object {
        private const val RC_STORAGE = 913
        private const val RC_MIC = 914

        fun calibrated(c: Context) = Prefs.bool(c, CalibrationRules.KEY, false)
        fun markDone(c: Context) = Prefs.edit(c) { putBoolean(CalibrationRules.KEY, true) }

        fun start(c: Context) = try {
            c.startActivity(Intent(c, CalibrationActivity::class.java).apply { if (c !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        } catch (e: Exception) { DKLog.caught("Calibration.start", e) }

        /** MainActivity / परिचय के बाद: अभी तक नहीं हुआ = एक बार */
        fun maybeShow(a: android.app.Activity) {
            try { if (CalibrationRules.shouldShow(calibrated(a), Prefs.onboarded(a))) start(a) } catch (e: Exception) { DKLog.caught("Calibration.maybeShow", e) }
        }
    }
}

/** AMOLED: बीच में DK का नीला कोर + उड़ते कण + किनारे की चमक. [speaking] = तेज़ धड़कन */
class DkParticleView(c: Context, private val color: Int) : View(c) {
    private class P(var x: Float, var y: Float, var vx: Float, var vy: Float, var r: Float, var a: Int)
    private val ps = ArrayList<P>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var born = 0L
    @Volatile var speaking = false

    fun wake() { born = System.currentTimeMillis(); invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        ps.clear()
        val rnd = Random(7)
        repeat(90) { ps.add(P(rnd.nextFloat() * w, rnd.nextFloat() * h, (rnd.nextFloat() - 0.5f) * 1.2f, (rnd.nextFloat() - 0.5f) * 1.2f, 1f + rnd.nextFloat() * 3f, 60 + rnd.nextInt(160))) }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val now = System.currentTimeMillis()
        val t = now / 1000.0
        val woke = if (born == 0L) 0f else ((now - born) / 1500f).coerceIn(0f, 1f)
        val pulse = (0.5 + 0.5 * sin(t * if (speaking) 9.0 else 2.4)).toFloat()
        if (com.dk.assistant.ui.ClayTheme.current.raised) { drawLiquid(c, w, h, now, woke); return }
        // कोर
        val cr = minOf(w, h) * (0.16f + 0.03f * pulse) * (0.3f + 0.7f * woke)
        paint.shader = RadialGradient(w / 2, h * 0.42f, cr * 2.2f, intArrayOf(withA(color, 200), withA(color, 60), Color.TRANSPARENT), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(w / 2, h * 0.42f, cr * 2.2f, paint)
        paint.shader = null
        // कण
        for (p in ps) {
            p.x += p.vx * (if (speaking) 2.2f else 1f); p.y += p.vy * (if (speaking) 2.2f else 1f)
            p.x = wrap(p.x, w)
            p.y = wrap(p.y, h)
            paint.color = withA(color, (p.a * woke).toInt())
            c.drawCircle(p.x, p.y, p.r, paint)
        }
        // किनारे की चमक (AMOLED edge)
        val ew = 6f * resources.displayMetrics.density
        edge.strokeWidth = ew
        edge.shader = LinearGradient(0f, 0f, w, h, intArrayOf(withA(color, (40 + 150 * pulse * woke).toInt()), Color.TRANSPARENT, withA(color, (40 + 150 * (1 - pulse) * woke).toInt())), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(ew / 2, ew / 2, w - ew / 2, h - ew / 2, 40f, 40f, edge)
        postInvalidateOnAnimation()
    }

    /** Liquid Orange: off-white पर हल्के नारंगी कण + बीच में कटोरी वाली तरल नारंगी बूँद (नीली चमक / किनारे की चमक नहीं) */
    private val liquidOrb by lazy { com.dk.assistant.ui.LiquidOrb() }

    private fun drawLiquid(c: Canvas, w: Float, h: Float, now: Long, woke: Float) {
        for (p in ps) {
            p.x += p.vx * (if (speaking) 1.6f else 0.7f); p.y += p.vy * (if (speaking) 1.6f else 0.7f)
            p.x = wrap(p.x, w)
            p.y = wrap(p.y, h)
            paint.color = withA(color, (p.a * 0.45f * woke).toInt())
            c.drawCircle(p.x, p.y, p.r, paint)
        }
        val box = minOf(w, h) * (0.55f + 0.45f * woke)
        c.save()
        c.translate(w / 2 - box / 2, h * 0.42f - box / 2)
        liquidOrb.draw(c, box, box, now / 1000f,
            if (speaking) com.dk.assistant.ui.LiquidOrb.State.SPEAK else com.dk.assistant.ui.LiquidOrb.State.IDLE,
            0f, null, false, resources.displayMetrics.density)
        c.restore()
        postInvalidateOnAnimation()
    }

    private fun wrap(v: Float, max: Float) = when {
        v < 0 -> v + max
        v > max -> v - max
        else -> v
    }

    private fun withA(c: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))
}
