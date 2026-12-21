package com.dk.assistant

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.io.File
import kotlinx.coroutines.launch

/**
 * Poore app ki shuruaat:
 *  - koi crash ho to uski report file me save (Settings → गड़बड़ी रिपोर्ट me dikhti hai)
 *  - DK ki apni screen khuli hai ya nahi (tab chhota orb bubble chhupa rehta hai)
 */
class DKApp : Application() {

    override fun onCreate() {
        super.onCreate()
        DKLog.toLogcat = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        DKBug.init(this)      // नवंबर 2026: DK Inspector पूरे ऐप से जुड़ा - लॉग + हर हिस्से की गलती फ़ाइल में (सबसे पहले)
        LifeLog.init(this)
        LifeLog.add("Application.onCreate शुरू (नया process खुला)")
        registerActivityLifecycleCallbacks(LifeLog.Trace)   // 2 दिसंबर 2026: हर स्क्रीन का क्रम lifecycle_log.txt में
        DKState.init(this)
        DkSelf.models = { com.dk.assistant.dkai.DkAiModels.info(this) }   // 29 नवंबर 2026: DK को अपने सारे DK AI मॉडल पता हों
        // 29 नवंबर 2026 (मालिक: "A to Z सारे मॉडल पता हों"): ऐप खुलते ही पीछे से ताज़ा सूची (picker खोले बिना भी DK को पता रहे)
        Thread({ try { com.dk.assistant.dkai.DkAiModels.refresh(this) } catch (e: Exception) { DKLog.caught("DKApp.models", e) } }, "dk-models").start()
        NameRule.personaCall = { DkPersona.callWord(this) }   // 15 नवंबर 2026: हर स्वभाव का अपना संबोधन (बाबू / बॉस / सर)
        ModeTrack.sink = { DKLog.d(it) }   // नवंबर 2026: [LIVE] / [TEXT] / [PROBE] की कॉल और गलतियाँ अलग-अलग लॉग में
        NetFix.install(this)  // नवंबर 2026: एक नेटवर्क पर न चलना - IPv4 पहले + DoH, नेटवर्क बदले तो याद साफ़
        Prefs.loadLang(this)
        try { Prefs.oneKeyOn(this) } catch (e: Exception) { Quiet.note(e) }   // 15 नवंबर 2026: एक-key की मॉडल-लेन ([OneKeyLanes]) शुरू से
        UiLang.load(this)     // स्क्रीनों की भाषा (शुरुआती English)
        com.dk.assistant.ui.NeonTheme.load(this)          // v4: दिखावट (रंग/काँच/चमक/एनिमेशन) - सिर्फ़ UI
        registerActivityLifecycleCallbacks(com.dk.assistant.ui.NeonRefresh)
        com.dk.assistant.ui.ClayTheme.load(this)          // 23 नवंबर 2026: Soft Clay थीम (8 में से चुनी) - सिर्फ़ UI
        com.dk.assistant.ui.ClayPopup.install()           // 23 नवंबर 2026: हर पॉपअप ठोस + साफ़ लिखावट + पीछे पर्दा
        PrivacyCard.install { top?.get() }                // 23 नवंबर 2026: निजता - गैलरी / स्क्रीन / कैमरा से पहले हाँ / नहीं कार्ड
        registerActivityLifecycleCallbacks(com.dk.assistant.ui.Clay.Refresh)
        registerActivityLifecycleCallbacks(com.dk.assistant.voicereport.VoiceReport.tracker)   // 21 दिसंबर 2026: Live कटे = सामने वाली स्क्रीन पर फ़ीडबैक पॉप-अप
        registerActivityLifecycleCallbacks(ScreenAwake)   // v4.1: DK सामने = स्क्रीन जगी (wake lock नहीं)
        StatusNotify.install(this)
        // v3.88: लोकल याददाश्त - ऐप खुलते ही सार, और रोज़ एक बार (नवंबर 2026: कुछ भी अपने-आप नहीं मिटता)
        // 2 दिसंबर 2026: फ़ाइल पढ़ने/लिखने वाला यह काम मुख्य धागे से हटाया (ANR न हो)
        Thread({
            try { LocalMemory.maintain(this, "ऐप खुला"); LocalMemory.scheduleDaily(this) } catch (e: Exception) { Quiet.note(e) }
        }, "dk-memory-daily").start()
        // v5.1: DK Inspector - हर 20 मिनट जाँच (inexact, फ़ोन नहीं जगाता; Accessibility चालू हो तो पक्का timer भी)
        try { com.dk.assistant.inspector.Inspector.schedule(this) } catch (ex: Throwable) { DKLog.caught("DKApp.onCreate", ex) }
        // नवंबर 2026: Active apps से Stop के बाद रुका फ़ोन कंट्रोल - हर ~15 मिनट जाँच + ऐप शुरू होते ही (A11yWatch)
        A11yWatchJob.schedule(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            kotlinx.coroutines.delay(6_000)
            try { A11yWatch.check(this@DKApp, "ऐप शुरू") } catch (e: Exception) { Quiet.note(e) }
            // 20 नवंबर 2026 (मालिक: पहली आवाज़ 8.5 s): ऑफ़लाइन आवाज़ चुनी है = ऐप खुलते ही मॉडल खोलकर गरम (पीछे के धागे पर)
            try { com.dk.assistant.voice.engine.St3VoiceEngine.warmIfChosen(this@DKApp) } catch (e: Exception) { Quiet.note(e) }
            com.dk.assistant.voice.OwnerLevel.cleanupOldEngine(this@DKApp)   // 16 नवंबर 2026: पुराना CAM++ इंजन हटा - उसका ~28 MB मॉडल भी
            // 18 नवंबर 2026: लाइसेंस का स्तर (मुफ़्त / बेसिक / प्रीमियम / मालिक) सर्वर से ताज़ा - कौन सी सुविधा खुले ([Plan])
            if (com.dk.assistant.backend.BackendConfig.ready() && NetProbe.online(this@DKApp))
                try { com.dk.assistant.backend.BackendApi.status(this@DKApp) } catch (e: Exception) { Quiet.note(e) }
        }
        // 15 नवंबर 2026: DK AI Plus - ऑटो इवेंट ट्रिगर (default बंद = कोई receiver नहीं)
        try { com.dk.assistant.plus.PlusBoot.init(this) } catch (ex: Throwable) { DKLog.caught("DKApp.onCreate/2", ex) }
        // 14 दिसंबर 2026 (मालिक): DK चार्जिंग एनिमेशन पूरी तरह हटी - पुराने फ़ोन से उसकी सेटिंग और नोटिफ़िकेशन चैनल भी साफ़
        try {
            deleteSharedPreferences("dk_charge")
            getSystemService(android.app.NotificationManager::class.java)?.deleteNotificationChannel("dk_charge")
        } catch (ex: Throwable) { DKLog.caught("DKApp.onCreate/charge-gone", ex) }
        // 14 दिसंबर 2026 (मालिक): सेटअप हो चुका हो (अपडेट वाले फ़ोन भी) = DK की ऑफ़लाइन आवाज़ + सुनने वाला मॉडल अपने-आप (Wi-Fi पर)
        com.dk.assistant.plus.models.AutoVoiceModels.start(this)
        UpdateJob.schedule(this)        // v3.6: हर 6 घंटे अपडेट जाँच + नोटिफ़िकेशन (ऐप बंद हो तब भी)
        OfflineQueue.install(this)
        AiRouter.install(this)          // 17 नवंबर 2026: DK सर्वर (keys के बाद) - ऐप का context
        RemovedProviders.run(this)      // 8 दिसंबर 2026: हटाई कंपनी का पुराना चुनाव / keys - एक बार, दूसरे चालू provider पर
        TaskSync.install(this)          // 17 नवंबर 2026: कोडिंग/कंप्यूटर के काम सर्वर पर (premium/मालिक) - History में, बाद में वहीं से
        CoderTasks.install(this)        // 7 दिसंबर 2026: कोडिंग के कामों का रिकॉर्ड (सिर्फ़ फ़ोन का SQLite) + ऐप खुलते ही सफ़ाई
        Reminders.install(this)         // 7 दिसंबर 2026: फ़ोन के अपने रिमाइंडर / जन्मदिन फिर से लगाओ (ऐप update / नया process)
        AgentSpeak.install(this)        // 17 दिसंबर 2026: Setting → "हर कदम बोलो"
        try { com.dk.assistant.remote.TelegramBot.ensure(this); com.dk.assistant.awareness.CheckIn.ensure(this) } catch (e: Exception) { DKLog.d("tg/checkin: ${e.message}") }
        TaskHistory.install(this)       // v3.88: हर काम और उसकी हालत का इतिहास (फ़ोन में)      // v3.88: नेटवर्क टूटे तो काम कतार में, आते ही आगे
        removeLegacyAntiTheftState()
        // कोडिंग एजेंट: फ़ोन/Android ने ऐप बीच काम में बंद कर दी थी = थोड़ी देर बाद वहीं से अपने-आप आगे (बार-बार crash हो तो 3 बार बाद रुकता है)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            try { if (Prefs.coderOn(this)) SevenRunner.reopen(this) } catch (e: Exception) { DKLog.d("coder resume: ${e.message}") }
        }, 6000)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            saveCrash("[${t.name}]", e)
            LifeLog.add("गलती (${t.name}): ${e.javaClass.simpleName} - ${e.message}")
            // Background thread की गलती: पूरा ऐप (और Accessibility) बंद न हो - पूरी रिपोर्ट crash_log.txt में जाती है.
            if (t !== android.os.Looper.getMainLooper().thread) {
                DKLog.d("Background गलती सँभाली (crash_log.txt में सेव): ${e.message}")
                return@setDefaultUncaughtExceptionHandler
            }
            // 2 दिसंबर 2026 (जड़ सुधार): पहले मुख्य धागे की गलती चुपचाप निगलकर Looper.loop() दोबारा चलाया जाता था.
            // Android में यह समर्थित नहीं है - स्क्रीन आधी बनी रह जाती थी और ऐप "बंद होकर फिर खुलता" दिखता था.
            // अब गलती Android के सामान्य रास्ते से जाती है, पर पूरी रिपोर्ट पहले फ़ोन में सेव हो जाती है.
            // 2 दिसंबर 2026 (मालिक: "क्रैश होकर तुरंत दोबारा खुलता है"): कोडिंग का काम चल रहा था तो चौकी "रुका हुआ" -
            // खुलते ही वही काम अपने-आप फिर न चले (वही crash बार-बार). "वहीं से आगे" बटन से पूरे हुए कदमों के बाद से.
            try { CoderHistory.onCrash(this, e) } catch (x: Throwable) { Quiet.note(x) }
            try { CoderWorkService.stop(this) } catch (x: Throwable) { Quiet.note(x) }
            prev?.uncaughtException(t, e)
        }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                top = java.lang.ref.WeakReference(a); AppVisible.set(true); try { UiLang.onResumed(a) } catch (e: Exception) { Quiet.note(e) }
                try { UiFit.center(a) } catch (e: Exception) { Quiet.note(e) }   // 23 नवंबर 2026: टैबलेट पर सब बीच में (फ़ोन पर कुछ नहीं)
            }
            override fun onActivityPaused(a: Activity) { AppVisible.set(false) }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    /** सामने वाली स्क्रीन (निजता कार्ड को) */
    @Volatile private var top: java.lang.ref.WeakReference<Activity>? = null

    /**
     * नवंबर 2026: गलती की रिपोर्ट - last_crash.txt (Settings → गड़बड़ी रिपोर्ट, पहले जैसा) + crash_history.txt में
     * आख़िरी [CrashLog.KEEP] गलतियाँ (पहले हर नई गलती पुरानी को मिटा देती थी, तो असली जड़ छूट जाती थी)
     */
    private fun saveCrash(where: String, e: Throwable) {
        try {
            val head = java.text.SimpleDateFormat("dd MMM HH:mm:ss", java.util.Locale.US).format(java.util.Date()) +
                " $where version ${Updater.currentName(this)}"
            val entry = head + "\n" + LifeLog.device(this) + "\n" + e.stackTraceToString().take(6000)
            File(filesDir, "last_crash.txt").writeText(entry)
            // 2 दिसंबर 2026: साफ़ नाम वाली फ़ाइल (मालिक/एजेंट को भेजने के लिए)
            File(filesDir, "crash_log.txt").writeText(entry)
            val h = File(filesDir, "crash_history.txt")
            val old = try { if (h.exists()) h.readText() else "" } catch (_: Exception) { "" }
            h.writeText(CrashLog.push(old, entry))
        } catch (ex: Throwable) { DKLog.caught("DKApp.saveCrash", ex) }
    }

    /** Existing installs may still have the old guard's device-admin flag and notification channel. */
    private fun removeLegacyAntiTheftState() {
        getSharedPreferences("dk_prefs", MODE_PRIVATE).edit().remove("anti_theft_guard_on").apply()
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                getSystemService(android.app.NotificationManager::class.java)
                    ?.deleteNotificationChannel("anti_theft_guard_channel")
            }
        } catch (e: Exception) { Quiet.note(e) }
        try {
            val oldAdmin = android.content.ComponentName(
                packageName, "$packageName.antitheft.GuardDeviceAdminReceiver"
            )
            val dpm = getSystemService(android.app.admin.DevicePolicyManager::class.java)
            if (dpm?.isAdminActive(oldAdmin) == true) dpm.removeActiveAdmin(oldAdmin)
        } catch (e: Exception) { Quiet.note(e) }
    }

    companion object {
        fun lastCrash(c: android.content.Context): String =
            try { File(c.filesDir, "last_crash.txt").takeIf { it.exists() }?.readText() ?: "" } catch (e: Exception) { "" }
        fun clearCrash(c: android.content.Context) { try { File(c.filesDir, "last_crash.txt").delete(); File(c.filesDir, "crash_history.txt").delete() } catch (e: Exception) { Quiet.note(e) } }
        /** पिछली कई गलतियाँ (नई सबसे ऊपर) */
        fun crashHistory(c: android.content.Context): String =
            try { File(c.filesDir, "crash_history.txt").takeIf { it.exists() }?.readText() ?: "" } catch (e: Exception) { "" }
    }
}

/** DK ki koi screen saamne hai? (ek screen se dusri par jaate waqt jhapak na ho, isliye thoda ruk kar) */
object AppVisible {
    @Volatile var visible = false
        private set
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    var onChange: ((Boolean) -> Unit)? = null
    private var pending: Runnable? = null

    fun set(v: Boolean) {
        pending?.let { h.removeCallbacks(it) }
        val r = Runnable { if (visible != v) { visible = v; onChange?.invoke(v) } }
        pending = r
        if (v) h.post(r) else h.postDelayed(r, 350)
    }
}
