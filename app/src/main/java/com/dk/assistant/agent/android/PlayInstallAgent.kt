package com.dk.assistant.agent.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import com.dk.assistant.AppLauncher
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.agent.core.DriverResult
import com.dk.assistant.agent.core.PlayInstall
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicReference

/**
 * 30 नवंबर 2026 (मालिक): Play Store इंस्टॉल एजेंट - सीधे स्क्रीन पर (AI स्क्रीन-एजेंट नहीं), पूरा होने तक.
 * 1) ऐप पहले से है = सच बताओ. 2) उसी ऐप का Play Store पेज (आम ऐप) या खोज खोलो. 3) सही ऐप पर Install (विज्ञापन नहीं),
 * बीच के "जारी रखें / छोड़ें" खुद. 4) डाउनलोड चलते हुए % बताओ; आप दूसरे ऐप में चले जाएँ तब भी नज़र रहे (फ़ोन की ऐप-सूची).
 * 5) फ़ोन बताए कि ऐप आ गया = उसी पल "X इंस्टॉल हो गया". पैसे वाला ऐप = बिना पूछे कभी नहीं.
 */
object PlayInstallAgent {
    data class Out(val ok: Boolean, val text: String, val ask: Boolean = false)

    private val lock = Mutex()

    private fun has(pm: PackageManager, pkg: String): Boolean = try { pm.getPackageInfo(pkg, 0); true } catch (e: Exception) { Quiet.note(e); false }

    private fun launchers(pm: PackageManager): Set<String> = try {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.toSet()
    } catch (e: Exception) { Quiet.note(e); emptySet() }

    private fun label(pm: PackageManager, pkg: String): String? = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { Quiet.note(e); null }

    private fun launch(c: Context, pkg: String): Boolean = try {
        val i = c.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (i == null) false else { c.startActivity(i); true }
    } catch (e: Exception) { Quiet.note(e); false }

    suspend fun run(svc: DKAccessibilityService, raw: String, name: String, progress: (String) -> Unit = {}): Out = lock.withLock {
        val pm = svc.packageManager
        val open = PlayInstall.wantsOpen(raw)
        val shown = PlayInstall.nice(null, name)
        if (!has(pm, PlayInstall.VENDING)) return Out(false, "इस फ़ोन में Google Play Store नहीं है, इसलिए $shown इंस्टॉल नहीं कर पाई।")
        val known = PlayInstall.pkgFor(name)
        if (known != null && has(pm, known)) {
            val l = PlayInstall.nice(label(pm, known), name)
            val opened = open && launch(svc, known)
            return Out(true, "$l पहले से इंस्टॉल है" + (if (opened) ", खोल दिया।" else "।"))
        }
        val before = launchers(pm)
        val added = AtomicReference<String?>(null)
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.getBooleanExtra(Intent.EXTRA_REPLACING, false) == true) return
                i?.data?.schemeSpecificPart?.takeIf { it.isNotBlank() && it != svc.packageName }?.let { added.compareAndSet(null, it) }
            }
        }
        val f = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        val regd = try {
            if (android.os.Build.VERSION.SDK_INT >= 33) svc.registerReceiver(rx, f, Context.RECEIVER_EXPORTED) else svc.registerReceiver(rx, f); true
        } catch (e: Exception) { Quiet.note(e); false }
        try {
            var url = if (known != null) PlayInstall.detailsUrl(known) else PlayInstall.searchUrl(name)
            var searched = known == null
            DKLog.d("इंस्टॉल एजेंट: \"$name\" ($url)")
            progress("Play Store में $shown खोल रही हूँ…")
            AppLauncher.openUrl(svc, url)
            val d = AccessibilityScreenDriver(svc)
            val t0 = System.currentTimeMillis()
            var openedAt = t0; var reopen = 0
            var tapped = false; var tapAt = 0L; var installTaps = 0; var titleTaps = 0; var lastPct = -2; var lastCheck = 0L
            while (System.currentTimeMillis() - t0 < PlayInstall.TOTAL_MS) {
                val now = System.currentTimeMillis()
                // फ़ोन खुद बताए कि ऐप आ गया (आप दूसरे ऐप में हों तब भी)
                if (tapped && now - lastCheck > 1500) {
                    lastCheck = now
                    val pkg = added.get() ?: known?.takeIf { has(pm, it) } ?: (launchers(pm) - before).firstOrNull()
                    if (pkg != null) return done(svc, pkg, name, open, t0)
                }
                val obs = d.capture()
                if (obs == null || obs.pkg != PlayInstall.VENDING) {
                    // Play Store अभी सामने नहीं (खुल रहा / आप दूसरे ऐप में गए): Install से पहले 2 बार फिर खोलो; बाद में बस नज़र
                    if (!tapped && now - openedAt > 7000 && reopen < 2) { reopen++; openedAt = now; AppLauncher.openUrl(svc, url) }
                    delay(if (tapped) 1200 else 500); continue
                }
                when (val s = PlayInstall.step(obs, name, tapped)) {
                    is PlayInstall.Step.Tap -> when (s.kind) {
                        PlayInstall.Kind.DIALOG -> { DKLog.d("इंस्टॉल एजेंट: बीच का सवाल -> \"${s.e.text.ifBlank { s.e.desc }}\""); click(d, obs, s.e) }
                        PlayInstall.Kind.TITLE -> if (titleTaps < 3) { titleTaps++; click(d, obs, s.e); delay(900) }
                        PlayInstall.Kind.INSTALL -> if (!tapped || now - tapAt > 9000) {
                            if (installTaps >= 4) return Out(false, "Play Store में $shown का Install दबाया, पर डाउनलोड शुरू नहीं हुआ। Play Store में एक बार खुद Install दबाकर देखिए।")
                            installTaps++; click(d, obs, s.e); tapped = true; tapAt = now
                            DKLog.d("इंस्टॉल एजेंट: Install दबाया (${(now - t0) / 1000}s)")
                            progress("$shown का Install दबा दिया, डाउनलोड शुरू हो रहा है…")
                        }
                    }
                    is PlayInstall.Step.Busy -> {
                        tapped = true
                        val p = s.percent ?: -1
                        if (p != lastPct) { lastPct = p; progress(PlayInstall.progressLine(shown, s.percent)) }
                    }
                    is PlayInstall.Step.Installed -> {
                        val pkg = added.get() ?: known?.takeIf { has(pm, it) } ?: (launchers(pm) - before).firstOrNull()
                        if (!s.already || pkg != null) return done(svc, pkg, name, open, t0)
                        return Out(true, "$shown पहले से इंस्टॉल है" + (if (s.update) " (Play Store में इसका अपडेट आया हुआ है)।" else "।"))
                    }
                    is PlayInstall.Step.Paid -> return Out(false, "$shown पैसे वाला ऐप है (${s.price.take(20)})। बिना आपकी हाँ के खरीद नहीं करूँगी - खरीदना हो तो Play Store में खुद पक्का कीजिए।", ask = true)
                    PlayInstall.Step.SignIn -> return Out(false, "Play Store में Google खाते से साइन इन नहीं है। पहले Play Store में साइन इन कर लीजिए, फिर मैं $shown इंस्टॉल कर दूँगी।")
                    PlayInstall.Step.NotFound -> {
                        if (!searched) { searched = true; url = PlayInstall.searchUrl(name); openedAt = now; AppLauncher.openUrl(svc, url) }
                        else return Out(false, "Play Store में \"$shown\" नहीं मिला या यह आपके फ़ोन / देश के लिए उपलब्ध नहीं है। ऐप का नाम एक बार फिर बताइए।")
                    }
                    PlayInstall.Step.Wait -> {
                        // पेज पर सही ऐप / बटन नहीं: 12s बाद आम ऐप वाला पेज गलत हो सकता है -> खोज
                        if (!tapped && !searched && now - openedAt > 12_000) { searched = true; url = PlayInstall.searchUrl(name); openedAt = now; AppLauncher.openUrl(svc, url) }
                    }
                }
                delay(if (tapped) 900 else 450)
            }
            return Out(false, if (tapped) "$shown अभी भी डाउनलोड हो रहा है - इंटरनेट धीमा लग रहा है। पूरा होते ही Play Store खुद बता देगा।"
                else "Play Store में $shown का Install बटन नहीं मिला। नाम एक बार फिर बताइए या Play Store की स्क्रीन देख लीजिए।")
        } finally {
            if (regd) try { svc.unregisterReceiver(rx) } catch (e: Exception) { Quiet.note(e) }
        }
    }

    private suspend fun click(d: AccessibilityScreenDriver, obs: com.dk.assistant.agent.core.ScreenObservation, e: com.dk.assistant.agent.core.UiElement) {
        if (d.click(obs, e) != DriverResult.OK) d.tapAt(e.bounds.centerX, e.bounds.centerY)
    }

    private fun done(svc: DKAccessibilityService, pkg: String?, name: String, open: Boolean, t0: Long): Out {
        val l = PlayInstall.nice(pkg?.let { label(svc.packageManager, it) }, name)
        DKLog.d("इंस्टॉल एजेंट: $l इंस्टॉल हो गया (${(System.currentTimeMillis() - t0) / 1000}s)")
        AppLauncher.forgetApps()
        val opened = open && pkg != null && launch(svc, pkg)
        return Out(true, "$l इंस्टॉल हो गया" + (if (opened) ", खोल भी दिया।" else "।"))
    }
}
