package com.dk.assistant.kavach

import android.accessibilityservice.AccessibilityService
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.AppLockRules
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import com.dk.assistant.ironlock.IronAdmin

/**
 * 19 दिसंबर 2026 (मालिक): **DK कवच** = [KavachRules.URJA] (गंदी सर्च / साइट रोक) + [KavachRules.KILA] (DK की Accessibility बंद करना + DK का अनइंस्टॉल रोक).
 * 24 दिसंबर 2026 (मालिक): नया ऐप इंस्टॉल / अपडेट (DK का अपना भी) अब नहीं रुकता.
 * DK की Accessibility सेवा हर ऐप की खिड़की / लिखावट / बटन-दबाने का event पहले से पाती है - DK का ऐप खुला हो या बंद, सेवा चलती
 * रहती है, इसलिए पहरा भी. रोकना = वह खिड़की बंद (BACK) + होम + ऊपर छोटा चेतावनी कार्ड.
 * DK Device Owner हो (आयरन लॉक का ADB सेटअप) तो किला और पक्का: Android ख़ुद DK का अनइंस्टॉल / Safe Mode रोकता है (इंस्टॉल-अपडेट नहीं).
 * 21 दिसंबर 2026: "कोई ऐप अनइंस्टॉल नहीं" वाले Android नियम (no_uninstall_apps / no_control_apps) हटाए - वे हर ऐप का अनइंस्टॉल रोकते थे.
 * बंद करना सिर्फ़ कवच कोड से ([off]); कोड ताले में ([SecretNames] - "kavach_code_v1") + उसका hash.
 */
object Kavach {
    private const val K_ON = "kavach_on"          // एक ही टॉगल = ऊर्जा कवच + ऐप किला दोनों
    private const val K_HASH = "kavach_code_hash"
    const val K_CODE = "kavach_code_v1"          // SecretPrefs में ताले वाला नाम - बदला हुआ कोड (सिर्फ़ फ़ोन के लॉक के बाद दिखे)
    private const val K_FAILS = "kavach_fails"
    private const val K_FAIL_AT = "kavach_fail_at"

    /** मालिक: कोड न बदला हो तो यही (Settings में खुला दिखता है) */
    const val DEFAULT_CODE = "1234"

    /** एक ही टॉगल - बाय डिफ़ॉल्ट चालू; बंद सिर्फ़ कवच कोड से */
    fun enabled(c: Context) = Prefs.bool(c, K_ON, true)
    fun urja(c: Context) = enabled(c)
    fun kila(c: Context) = enabled(c)
    fun isDefaultCode(c: Context) = Prefs.str(c, K_HASH, "").isBlank()

    /** कोड बदलना: पुराना (डिफ़ॉल्ट 1234 या बदला हुआ) सही चाहिए */
    fun setCode(c: Context, code: String, old: String? = null): String? {
        if (!KavachRules.codeOk(code)) return "कोड ${KavachRules.CODE_MIN}-${KavachRules.CODE_MAX} अंक का हो"
        if (AppLockRules.weakPin(code)) return "बहुत आसान कोड (1111 / 1234) - दूसरा रखें"
        if (old == null || !check(c, old)) return "पुराना कोड ग़लत"
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        Prefs.edit(c) { putString(K_HASH, AppLockRules.seal(code, salt)); putString(K_CODE, code); putLong(K_FAILS, 0L) }
        return null
    }

    /** कोड देखने के लिए (बदला हुआ कोड: फ़ोन का फ़िंगरप्रिंट / फ़ेस / लॉक पास होने के बाद ही बुलाएँ) */
    fun codeAfterPhoneLock(c: Context): String = if (isDefaultCode(c)) DEFAULT_CODE else Prefs.str(c, K_CODE, "")

    /** ग़लत कोशिशों के बाद रुकना बाकी (ms) */
    fun waitLeft(c: Context, now: Long = System.currentTimeMillis()): Long {
        val w = AppLockRules.waitMs(Prefs.long(c, K_FAILS, 0L).toInt())
        return (Prefs.long(c, K_FAIL_AT, 0L) + w - now).coerceAtLeast(0L)
    }

    fun check(c: Context, code: String): Boolean {
        if (waitLeft(c) > 0) return false
        val ok = if (isDefaultCode(c)) code == DEFAULT_CODE else AppLockRules.check(code, Prefs.str(c, K_HASH, ""))
        Prefs.edit(c) { if (ok) putLong(K_FAILS, 0L) else { putLong(K_FAILS, Prefs.long(c, K_FAILS, 0L) + 1); putLong(K_FAIL_AT, System.currentTimeMillis()) } }
        return ok
    }

    /** चालू करना (दोनों एक साथ). @return null = हुआ */
    fun on(c: Context): String? {
        Prefs.edit(c) { putBoolean(K_ON, true) }
        owner(c, true)
        refreshEvents(DKAccessibilityService.instance)
        DKLog.d("कवच: चालू (ऊर्जा कवच + ऐप किला)")
        return null
    }

    /** बंद करना (दोनों एक साथ) - सिर्फ़ सही कवच कोड से */
    fun off(c: Context, code: String): Boolean {
        if (!check(c, code)) return false
        Prefs.edit(c) { putBoolean(K_ON, false) }
        owner(c, false)
        refreshEvents(DKAccessibilityService.instance)
        DKLog.d("कवच: बंद (सही कोड)")
        return true
    }

    // ------------------------------------------------------------------ Device Owner (हो तो) - Android ख़ुद रोके
    private fun owner(c: Context, on: Boolean) {
        if (!IronAdmin.isOwner(c)) return
        val d = c.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager ?: return
        val cn = IronAdmin.cn(c)
        for (r in KavachRules.OWNER_RULES) {
            try { if (on) d.addUserRestriction(cn, r) else d.clearUserRestriction(cn, r) } catch (e: Exception) { Quiet.note(e) }
        }
        // पुराने वर्शन ने ये लगाए थे (हर ऐप का अनइंस्टॉल / ऐप-सेटिंग रोक) - अब हमेशा हटाओ, ताकि बाकी ऐप अनइंस्टॉल हो सकें
        for (r in KavachRules.OWNER_OLD_RULES) try { d.clearUserRestriction(cn, r) } catch (e: Exception) { Quiet.note(e) }
        try { d.setUninstallBlocked(cn, c.packageName, on) } catch (e: Exception) { Quiet.note(e) }   // सिर्फ़ DK
    }

    /** DK Device Owner है = किला Android के अपने नियम से (सबसे पक्का; DK का अपडेट तब भी चलता है) */
    fun ownerStrong(c: Context) = IronAdmin.isOwner(c)

    /** यह CONTENT_CHANGED सिर्फ़ कवच के लिए माँगा था (बाकी DK के हिस्सों तक न जाए - रफ़्तार) */
    fun contentOnly(): Boolean = addedTypes and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED != 0 && !com.dk.assistant.Guard.contentOn && !com.dk.assistant.UiPulse.added

    // ------------------------------------------------------------------ Accessibility events
    @Volatile private var addedTypes = 0
    @Volatile private var ownerSynced = false
    private var lastScan = 0L
    private var lastPage = 0L
    private var lastAct = 0L

    /** ऊर्जा कवच को "लिखावट बदली" (सर्च खाना) + "स्क्रीन बदली" (ब्राउज़र का पता) events चाहिए - सिर्फ़ चालू हो तब (बैटरी) */
    fun refreshEvents(svc: AccessibilityService?) {
        svc ?: return
        val c = svc.applicationContext
        val need = if (urja(c)) AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            else if (kila(c)) AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED else 0
        try {
            val info = svc.serviceInfo ?: return
            var t = info.eventTypes
            if (need and t != need) t = t or need
            // जो पहले कवच ने जोड़ा और अब नहीं चाहिए वह हटे; CONTENT_CHANGED तभी जब पहरे (Guard) को न चाहिए
            var drop = addedTypes and need.inv()
            if (com.dk.assistant.Guard.contentOn || com.dk.assistant.UiPulse.added) drop = drop and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED.inv()
            if (drop != 0) t = t and drop.inv()
            if (t != info.eventTypes) { info.eventTypes = t; svc.serviceInfo = info }
            addedTypes = need
        } catch (e: Exception) { Quiet.note(e) }
    }

    /** DKAccessibilityService.onAccessibilityEvent से - सबसे पहले (UiPulse से पहले, ताकि CONTENT_CHANGED यहाँ ज़रूर आए) */
    fun onEvent(svc: DKAccessibilityService, e: AccessibilityEvent) {
        val c = svc.applicationContext
        if (!ownerSynced) { ownerSynced = true; try { owner(c, enabled(c)) } catch (ex: Exception) { Quiet.note(ex) } }   // अपडेट के बाद पुराने नियम एक बार साफ़
        val u = urja(c); val k = kila(c)
        if (!u && !k) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == c.packageName) return
        val type = e.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) refreshEvents(svc)    // किसी और ने event बंद किए हों तो फिर
        if (k) kila(svc, e, pkg, type)
        if (u) urja(svc, e, pkg, type)
    }

    private fun urja(svc: DKAccessibilityService, e: AccessibilityEvent, pkg: String, type: Int) {
        when (type) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val t = e.text?.joinToString(" ") { it ?: "" }.orEmpty().ifBlank { e.source?.text?.toString().orEmpty() }
                if (KavachRules.dirty(t, typing = true)) block(svc, pkg, KavachRules.URJA, KavachRules.URJA_WARN, clear = e.source)
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val br = KavachRules.browser(pkg)
                if (!br && pkg !in KavachRules.VIDEO_APPS) return
                val now = SystemClock.elapsedRealtime()
                if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && now - lastScan < KavachRules.SCAN_GAP_MS) return
                lastScan = now
                val root = try { svc.rootInActiveWindow } catch (_: Exception) { null } ?: return
                val seen = ArrayList<String>()
                for (id in KavachRules.URL_BAR_IDS) {
                    if (!id.startsWith("$pkg:")) continue
                    try { root.findAccessibilityNodeInfosByViewId(id)?.forEach { n -> n.text?.toString()?.let(seen::add) } } catch (ex: Exception) { Quiet.note(ex) }
                }
                e.text?.forEach { it?.toString()?.let(seen::add) }
                if (seen.isEmpty()) try { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.text?.toString()?.let(seen::add) } catch (ex: Exception) { Quiet.note(ex) }
                if (br && seen.any { KavachRules.dirty(it) }) { block(svc, pkg, KavachRules.URJA, KavachRules.URJA_WARN); return }
                // मालिक: किसी भी साइट / ऐप पर डाला "वायरल MMS" वीडियो भी न चले -> खुले पन्ने का नाम / वीडियो-शीर्षक / कैप्शन भी देखो
                if (now - lastPage < KavachRules.PAGE_GAP_MS && type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) return
                lastPage = now
                val page = ArrayList<String>()
                try { collect(root, page, 0) } catch (ex: Exception) { Quiet.note(ex) }
                if (seen.any { KavachRules.dirtyPage(it) } || page.any { KavachRules.dirtyPage(it) }) block(svc, pkg, KavachRules.URJA, KavachRules.URJA_WARN)
            }
        }
    }

    @Volatile private var dkLabel: String? = null

    private fun kila(svc: DKAccessibilityService, e: AccessibilityEvent, pkg: String, type: Int) {
        val label = dkLabel ?: (try { svc.applicationInfo.loadLabel(svc.packageManager).toString() } catch (_: Exception) { "DK AI" }).also { dkLabel = it }
        when (type) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val l = e.text?.joinToString(" ") { it ?: "" }?.ifBlank { null } ?: e.contentDescription?.toString()
                    ?: try { e.source?.text?.toString() } catch (_: Exception) { null }
                // 22 दिसंबर 2026: सेटिंग में DK की Accessibility का स्विच ("Use DK AI" / "DK AI का इस्तेमाल करें") दबा = रोको
                if (KavachRules.settingsPkg(pkg) && l != null && KavachRules.dkDanger(listOf(l), label)) { block(svc, pkg, KavachRules.KILA, KavachRules.SELF_WARN); return }
                if (!KavachRules.installButton(l)) return
                if (KavachRules.uninstallButton(l)) {
                    // अनइंस्टॉल: सिर्फ़ DK का रोकें - स्क्रीन पर किसका नाम है देखो
                    // 24 दिसंबर 2026 (मालिक: "कवच किसी भी ऐप को अनइंस्टॉल नहीं करने दे रहा"): जड़ - पूरी स्क्रीन पढ़ी जाती थी,
                    // और होम स्क्रीन / ऐप-सूची पर DK AI का आइकन हमेशा दिखता है = हर ऐप का अनइंस्टॉल रुकता था.
                    // अब सिर्फ़ दबाए बटन के आस-पास का छोटा डिब्बा (पॉप-अप / खाना) - उसमें DK का नाम हो तभी रोक.
                    // (DK का नाम न दिखे तो Android का "अनइंस्टॉल करें?" खाना आता है - वहाँ [KavachRules.blockInstaller] रोकता है)
                    val screen = try { near(e.source) } catch (ex: Exception) { Quiet.note(ex); emptyList() }
                    if (KavachRules.blockClick(pkg, l, screen, label)) block(svc, pkg, KavachRules.KILA, KavachRules.SELF_WARN)
                }   // 24 दिसंबर 2026: "Install" / "Update" दबाना अब नहीं रुकता (DK का अपडेट भी)
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val inst = pkg in KavachRules.INSTALLERS
                val set = KavachRules.settingsPkg(pkg)
                if (!inst && !set) return
                val now = SystemClock.elapsedRealtime()
                if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && now - lastScan < KavachRules.SCAN_GAP_MS) return
                lastScan = now
                val texts = ArrayList<String>()
                e.text?.forEach { it?.toString()?.let(texts::add) }
                try { (svc.rootInActiveWindow ?: e.source)?.let { collect(it, texts, 0) } } catch (ex: Exception) { Quiet.note(ex) }
                if (inst && KavachRules.blockInstaller(pkg, texts, label))
                    block(svc, pkg, KavachRules.KILA, KavachRules.SELF_WARN)
                else if (set && KavachRules.dkDanger(texts, label)) block(svc, pkg, KavachRules.KILA, KavachRules.SELF_WARN)
            }
        }
    }

    /**
     * दबाए बटन से ऊपर चढ़ो, जब तक डिब्बा छोटा रहे (पॉप-अप / खाना) - [KavachRules.NEAR_MAX] से ज़्यादा लिखावट = पूरी स्क्रीन
     * (होम स्क्रीन / ऐप-सूची), वहाँ रुको. लौटाता है सबसे बड़े छोटे डिब्बे की लिखावट.
     */
    private fun near(src: AccessibilityNodeInfo?): List<String> {
        var n = src ?: return emptyList()
        var best: List<String> = ArrayList<String>().also { collect(n, it, 0) }
        repeat(KavachRules.NEAR_UP) {
            val p = n.parent ?: return best
            val t = ArrayList<String>(); collect(p, t, 0)
            if (!KavachRules.small(t)) return best
            best = t; n = p
        }
        return best
    }

    private fun collect(n: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (out.size > 200 || depth > 14) return
        n.text?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
        n.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
        for (i in 0 until n.childCount) n.getChild(i)?.let { collect(it, out, depth + 1) }
    }

    /** रोक: लिखा मिटाओ (हो सके तो) -> खिड़की बंद (BACK) -> होम -> चेतावनी */
    private fun block(svc: DKAccessibilityService, pkg: String, who: String, msg: String, clear: AccessibilityNodeInfo? = null) {
        val now = SystemClock.elapsedRealtime()
        try {
            clear?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
            })
        } catch (ex: Exception) { Quiet.note(ex) }
        if (now - lastAct < KavachRules.ACT_GAP_MS) { svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); return }
        lastAct = now
        try {
            svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            main.postDelayed({ try { svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) } catch (ex: Exception) { Quiet.note(ex) } }, 150)
        } catch (ex: Exception) { Quiet.note(ex) }
        DKLog.d("कवच: $who - $pkg रोका")
        warn(svc, who, msg)
    }

    // ------------------------------------------------------------------ चेतावनी कार्ड (ऊपर, 5 सेकंड, छूते ही हटे)
    private val main = Handler(Looper.getMainLooper())
    private var card: View? = null
    private val hide = Runnable { removeCard() }

    private fun removeCard() {
        val v = card ?: return
        card = null
        try { (v.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v) } catch (e: Exception) { Quiet.note(e) }
    }

    @android.annotation.SuppressLint("SetTextI18n")
    private fun warn(svc: DKAccessibilityService, title: String, msg: String) = main.postDelayed({
        removeCard()
        val d = svc.resources.displayMetrics.density
        val gold = 0xFFD4B06A.toInt()
        val box = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            val p = (20 * d).toInt(); setPadding(p, (18 * d).toInt(), p, (18 * d).toInt())
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xF21C1C22.toInt(), 0xF20D0D10.toInt()))
                .apply { cornerRadius = 24 * d; setStroke((1.5f * d).toInt().coerceAtLeast(1), gold) }
            elevation = 12 * d
            addView(TextView(svc).apply {
                text = title; textSize = 15f; setTextColor(gold); setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER; letterSpacing = 0.04f
            })
            addView(TextView(svc).apply {
                text = msg; textSize = 16f; setTextColor(0xFFF2F2F5.toInt()); gravity = Gravity.CENTER
                setLineSpacing(4 * d, 1f); setPadding(0, (10 * d).toInt(), 0, 0)
            })
            setOnClickListener { main.removeCallbacks(hide); removeCard() }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER; horizontalMargin = 0.06f
        }
        try {
            (svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(box, lp)
            card = box
            main.removeCallbacks(hide); main.postDelayed(hide, 5_000)
        } catch (e: Exception) { DKLog.d("कवच: चेतावनी नहीं दिखी (${e.message?.take(80)})") }
        if (Build.VERSION.SDK_INT >= 26) try {
            svc.getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createOneShot(180, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) { Quiet.note(e) }
    }, 350)
}
