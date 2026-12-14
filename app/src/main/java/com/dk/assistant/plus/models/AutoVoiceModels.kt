package com.dk.assistant.plus.models

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import com.dk.assistant.DKLog
import com.dk.assistant.R
import java.util.concurrent.atomic.AtomicInteger

/**
 * 14 दिसंबर 2026 (मालिक: "पहली बार ऐप इंस्टॉल करे तो सब सेटअप के बाद DK का अपना TTS और सुनने वाला मॉडल
 * अपने-आप डाउनलोड हो जाए; अपडेट से भी, जिसमें नहीं है उसमें. डाउनलोड हो रहा हो तो ऊपर नोटिफ़िकेशन में दिखे"):
 *  - सेटअप पूरा ([com.dk.assistant.Prefs.onboarded]) होते ही, और हर बार ऐप शुरू होने पर (अपडेट वाले फ़ोन भी) -
 *    जो फ़ाइल फ़ोन में नहीं वही [ModelManager.enqueue] (आधी हो तो वहीं से आगे, SHA-256 जाँच वही).
 *  - क्या: ऑफ़लाइन आवाज़ Supertonic 3 ([com.dk.assistant.voice.st3.St3Store.neededSet] + चुनी हुई आवाज़)
 *    और सुनने वाला IndicConformer ([ModelCatalog.STT_SHERPA]). कुल ~300 MB.
 *  - 14 दिसंबर 2026 (मालिक: "मोबाइल डेटा पर भी, मोबाइल डेटा / Wi-Fi - डाउनलोडिंग शुरू हो जानी चाहिए"):
 *    default = कोई भी इंटरनेट (मोबाइल डेटा या Wi-Fi). Settings → आवाज़ में "सिर्फ़ Wi-Fi पर" का विकल्प ([wifiOnly]).
 *    विकल्प बदला (या पुराने build ने Wi-Fi वाली कतार लगाई थी) = कतार नए नियम से दोबारा ([MODE]).
 *  - एक बार सब पूरा = [DONE] याद; उसके बाद मालिक Settings से मॉडल हटाए तो फिर अपने-आप नहीं उतरता.
 *  - डाउनलोड चलते समय नोटिफ़िकेशन: "DK की आवाज़ और सुनने वाला मॉडल डाउनलोड हो रहा है - 45%". पूरा = "तैयार".
 */
object AutoVoiceModels {
    private const val PREF = "dk_auto_voice_models"
    const val DONE = "done_v1"
    const val WIFI_ONLY = "wifi_only"
    /** कतार किस नियम से लगी थी ("wifi" / "any") - पिछले build में सिर्फ़ Wi-Fi था, इसलिए न हो = "wifi" */
    const val MODE = "net_mode"
    const val CH = "dk_models"
    const val NOTE_ID = 7301
    const val TITLE = "DK की आवाज़ और सुनने वाला मॉडल डाउनलोड हो रहा है"
    const val READY = "DK की ऑफ़लाइन आवाज़ और सुनना तैयार"

    private val running = AtomicInteger(0)
    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun done(c: Context): Boolean = p(c).getBoolean(DONE, false)

    /** सिर्फ़ Wi-Fi पर डाउनलोड? default नहीं = मोबाइल डेटा पर भी */
    fun wifiOnly(c: Context): Boolean = p(c).getBoolean(WIFI_ONLY, false)

    /** Settings का विकल्प - बदलते ही बाकी फ़ाइलों की कतार नए नियम से (Wi-Fi का इंतज़ार कर रही फ़ाइल भी तुरंत चल पड़े) */
    fun setWifiOnly(c: Context, on: Boolean) {
        p(c).edit().putBoolean(WIFI_ONLY, on).apply()
        start(c)
    }

    fun mode(wifiOnly: Boolean): String = if (wifiOnly) "wifi" else "any"
    /** कतार दोबारा लगानी है? (नियम बदला) */
    fun needsRequeue(savedMode: String?, wifiOnly: Boolean): Boolean = (savedMode ?: "wifi") != mode(wifiOnly)

    /** फ़ोन के लिए ज़रूरी फ़ाइलें: ऑफ़लाइन आवाज़ (इंजन + चुनी आवाज़) + सुनने वाला मॉडल */
    fun assets(c: Context): List<ModelCatalog.Asset> {
        val st3 = com.dk.assistant.voice.st3.St3Store
        val cfg = com.dk.assistant.voice.st3.St3Config
        return (st3.neededSet(c) + cfg.voice(st3.voice(c)).asset + ModelCatalog.STT_SHERPA).distinctBy { it.id }
    }

    // ---------------------------------------------------------------- pure (JVM test)
    sealed class Plan {
        object Wait : Plan()            // सेटअप अभी पूरा नहीं
        object Skip : Plan()            // पहले ही एक बार सब पूरा हो चुका
        object AllReady : Plan()        // सब फ़ोन में - बस याद रखो
        data class Fetch(val ids: List<String>) : Plan()
    }

    fun plan(onboarded: Boolean, done: Boolean, all: List<ModelCatalog.Asset>, ready: (ModelCatalog.Asset) -> Boolean): Plan = when {
        !onboarded -> Plan.Wait
        done -> Plan.Skip
        else -> all.filterNot(ready).map { it.id }.let { if (it.isEmpty()) Plan.AllReady else Plan.Fetch(it) }
    }

    fun percent(have: Long, total: Long): Int = if (total <= 0) 0 else ((have * 100) / total).toInt().coerceIn(0, 100)

    fun mb(b: Long): String = String.format(java.util.Locale.US, "%.0f", b / 1_048_576.0)

    // ---------------------------------------------------------------- Android
    /** DKApp.onCreate और सेटअप के आखिर में. कुछ न करना हो तो तुरंत लौटता है. */
    fun start(c: Context) {
        val app = c.applicationContext
        try {
            when (val pl = plan(com.dk.assistant.Prefs.onboarded(app), done(app), assets(app)) { ModelManager.ready(app, it) }) {
                Plan.Wait, Plan.Skip -> Unit
                Plan.AllReady -> p(app).edit().putBoolean(DONE, true).apply()
                is Plan.Fetch -> {
                    val wifi = wifiOnly(app)
                    val again = needsRequeue(p(app).getString(MODE, null), wifi)
                    DKLog.d("AutoVoiceModels: अपने-आप डाउनलोड (${if (wifi) "सिर्फ़ Wi-Fi" else "मोबाइल डेटा / Wi-Fi"}, दोबारा=$again): ${pl.ids}")
                    pl.ids.mapNotNull { ModelCatalog.byId(it) }.forEach { ModelManager.enqueue(app, it, wifi = wifi, auto = true, replace = again) }
                    p(app).edit().putString(MODE, mode(wifi)).apply()
                }
            }
        } catch (e: Exception) { DKLog.caught("AutoVoiceModels.start", e) }
    }

    /** Worker का एक auto-डाउनलोड शुरू */
    fun begin(c: Context) { running.incrementAndGet(); show(c) }

    /** Worker का एक auto-डाउनलोड ख़त्म (सफल / फेल / रुका) */
    fun end(c: Context) {
        val left = running.decrementAndGet().coerceAtLeast(0)
        val app = c.applicationContext
        val all = assets(app)
        if (all.all { ModelManager.ready(app, it) }) {
            p(app).edit().putBoolean(DONE, true).apply()
            post(app, READY, "अब बिना इंटरनेट भी DK बोलेगा और सुनेगा", -1)
        } else if (left == 0) cancel(app)
    }

    /** सारी फ़ाइलों का जोड़ (फ़ोन की असली फ़ाइलों से - कई Worker साथ चलें तब भी एक ही गिनती) */
    fun show(c: Context) {
        val app = c.applicationContext
        val all = assets(app)
        val total = all.sumOf { it.bytes }
        val have = all.sumOf { a -> if (ModelManager.ready(app, a)) a.bytes else java.io.File(ModelManager.dir(app), a.fileName + ".part").length() }
        val pc = percent(have, total)
        post(app, TITLE, "$pc% • ${mb(have)} / ${mb(total)} MB", pc)
    }

    private fun post(c: Context, title: String, text: String, pc: Int) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(NotificationChannel(CH, "DK मॉडल डाउनलोड", NotificationManager.IMPORTANCE_LOW))
            val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
                PendingIntent.getActivity(c, NOTE_ID, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            val b = androidx.core.app.NotificationCompat.Builder(c, CH)
                .setSmallIcon(R.drawable.ic_dk).setContentTitle(title).setContentText(text)
                .setOnlyAlertOnce(true).setContentIntent(open)
            if (pc >= 0) b.setOngoing(true).setProgress(100, pc, pc == 0) else b.setAutoCancel(true)
            nm.notify(NOTE_ID, b.build())
        } catch (e: Exception) { DKLog.caught("AutoVoiceModels.post", e) }   // नोटिफ़िकेशन की अनुमति नहीं = डाउनलोड फिर भी चलता है
    }

    private fun cancel(c: Context) {
        try { c.getSystemService(NotificationManager::class.java)?.cancel(NOTE_ID) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }
}
