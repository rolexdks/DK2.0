package com.dk.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.dk.assistant.DKAccessibilityService.Element
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

// DKAccessibilityService का हिस्सा: स्क्रीन और ऐप-कंट्रोल: पढ़ना, खोज, टाइप, टैप/स्वाइप, अनलॉक, ऐप बंद करना.
// यह code पहले DKAccessibilityService.kt में था; सिर्फ़ जगह बदली है, व्यवहार वही (extension functions, वही state DKAccessibilityService में)।

internal fun DKAccessibilityService.exactClickable(n: AccessibilityNodeInfo?, words: Set<String>, d: Int): AccessibilityNodeInfo? {
    if (n == null || d > 25) return null
    val t = (n.text ?: n.contentDescription)?.toString()?.trim()?.lowercase()
    if (t != null && t in words) {
        var c: AccessibilityNodeInfo? = n; var up = 0
        while (c != null && !c.isClickable && up < 3) { c = c.parent; up++ }
        if (c != null && c.isClickable && c.isEnabled) return c
    }
    for (i in 0 until n.childCount) exactClickable(n.getChild(i), words, d + 1)?.let { return it }
    return null
}

/** DK खुद बोल रहा है? (तब "गाना बज रहा" की जाँच भरोसे लायक नहीं) */
internal fun DKAccessibilityService.selfAudio(): Boolean = try { speaker.busy || gemLive.isPlaying() } catch (_: Exception) { false }

/**
 * v3.33: YouTube वीडियो सच में चला? - YouTube सामने हो और फ़ोन पर media आवाज़ चल रही हो (DK की अपनी आवाज़ नहीं).
 * "खोल दिया" को "चल रहा है" नहीं कहते.
 */
internal suspend fun DKAccessibilityService.verifyYoutube(r: String): String {
    if (!r.startsWith("PLAYING")) return r
    val t0 = System.currentTimeMillis()
    val am = getSystemService(android.media.AudioManager::class.java)
    var front = false
    // 7 दिसंबर 2026 (स्पीड, चरण 2b): YouTube सामने आते ही (window event) अगली जाँच - तय 200ms की गिनती नहीं
    if (!waitForeground(1500) { it == LocalRouter.YT_PKG }) DKLog.d("जाँच: YouTube 1.5s में सामने नहीं - पुराने तरीके से देखते रहेंगे")
    while (System.currentTimeMillis() - t0 < 5000) {
        if (currentPackage() == LocalRouter.YT_PKG) front = true
        if (front && am?.isMusicActive == true && !selfAudio()) {
            SpeedReport.verify(System.currentTimeMillis() - t0)
            DKLog.d("जाँच: YouTube वीडियो चल रहा है (${System.currentTimeMillis() - t0} ms)")
            return "$r (verified: playing)"
        }
        delay(200)
    }
    SpeedReport.verify(System.currentTimeMillis() - t0)
    DKLog.d("जाँच: YouTube ${if (front) "सामने खुला, पर आवाज़ नहीं मिली" else "सामने नहीं दिखा"} (${System.currentTimeMillis() - t0} ms)")
    return if (front) "VIDEO_OPENED: YouTube पर वीडियो खोल दिया, पर चलना शुरू हुआ या नहीं - पक्का नहीं दिखा।"
    else "VIDEO_OPENED: वीडियो खोलने को कह दिया, पर YouTube सामने खुला नहीं दिखा।"
}

/**
 * 7 दिसंबर 2026: म्यूज़िक ऐप ([AppLauncher.musicPlay]) सच में सामने आया? "चलाओ" पर गाना भी बजा? (YouTube वाली जाँच जैसा)
 * ऐप सामने नहीं = ERROR (तेज़ रास्ता नाकाम -> पहले जैसा AI एजेंट). बजना पक्का नहीं = साफ़ "खोल दिया, बजना पक्का नहीं".
 */
internal suspend fun DKAccessibilityService.verifyMusic(r: String): String {
    val play = r.startsWith("MUSIC_PLAY:")
    if (!play && !r.startsWith("MUSIC_SEARCH:")) return r
    val pkg = AppLauncher.lastPkg
    if (pkg.isBlank()) return r
    if (!waitForeground(3000) { it == pkg }) {
        DKLog.d("जाँच: म्यूज़िक ऐप सामने नहीं दिखा ($pkg)")
        return "ERROR_NOT_OPENED: " + r.substringAfter(':').trim() + " - पर ऐप सामने नहीं दिखा"
    }
    if (!play) return r
    val am = getSystemService(android.media.AudioManager::class.java)
    val t0 = System.currentTimeMillis()
    while (System.currentTimeMillis() - t0 < 4000) {
        if (am?.isMusicActive == true && !selfAudio()) { SpeedReport.verify(System.currentTimeMillis() - t0); return "PLAYING: " + r.removePrefix("MUSIC_PLAY:").trim() + " (verified: playing)" }
        delay(200)
    }
    SpeedReport.verify(System.currentTimeMillis() - t0)
    return "MUSIC_OPENED: " + r.removePrefix("MUSIC_PLAY:").trim() + " - ऐप खुल गया, पर गाना बजना पक्का नहीं दिखा"
}

/**
 * 7 दिसंबर 2026 (मालिक: स्पीड): "पहला वीडियो / नतीजा खोलो" = स्क्रीन पर सबसे ऊपर वाला नतीजा ([FirstPick]) दबाओ, बिना AI.
 * न मिले / दबाने पर स्क्रीन न बदले = ERROR (तेज़ रास्ता नाकाम -> पहले जैसा AI एजेंट). झूठा "खोल दिया" नहीं.
 */
internal suspend fun DKAccessibilityService.openFirst(video: Boolean): String {
    val sc = readScreen()
    val items = elements.map { e ->
        FirstPick.Item(e.id, e.node.className?.toString().orEmpty(),
            (e.node.text?.toString() ?: e.node.contentDescription?.toString()).orEmpty(),
            e.node.isClickable || e.node.parent?.isClickable == true, e.node.isEditable,
            e.bounds.left, e.bounds.top, e.bounds.right, e.bounds.bottom)
    }
    val p = FirstPick.pick(items, sc.width, sc.height, video) ?: return "ERROR_NO_RESULT: स्क्रीन पर पहला नतीजा नहीं दिखा।"
    val before = sc.text.hashCode()
    val prevPkg = currentPackage()
    val r = click(p.id)
    if (r.startsWith("ERROR")) return "ERROR_NO_RESULT: पहला नतीजा दबा नहीं पाया।"
    waitSettle(prevPkg, false, 2500)
    val after = try { readScreen().text.hashCode() } catch (_: Exception) { before }
    if (after == before) return "ERROR_NO_RESULT: पहला नतीजा दबाया, पर स्क्रीन नहीं बदली।"
    return "OPENED_FIRST: पहला नतीजा खोल दिया" + (p.text.take(40).takeIf { it.isNotBlank() }?.let { " (\"$it\")" } ?: "") + "।"
}

/** v3.75: ब्राउज़र खोज - ब्राउज़र सच में सामने आया? */
internal suspend fun DKAccessibilityService.verifySearch(r: String): String {
    if (!r.startsWith("SEARCHED:")) return r
    val pkg = AppLauncher.lastPkg
    if (pkg.isBlank()) return r
    val ok = waitForeground(3000) { it == pkg }
    DKLog.d("जाँच: ब्राउज़र ${if (ok) "सामने आ गया" else "सामने नहीं दिखा"}")
    return if (ok) r else "SEARCH_UNVERIFIED: " + r.removePrefix("SEARCHED:").trim() + " (पर ब्राउज़र सामने नहीं दिखा)"
}

/**
 * v3.75: "<ऐप> में X सर्च करो" - ऐप खोलो, फिर (1) ऐप का अपना search intent, नहीं तो
 * (2) स्क्रीन पर search बटन/बॉक्स ढूँढो -> लिखो -> Enter. सच्चा नतीजा (न मिले तो साफ़ बताओ).
 */
internal suspend fun DKAccessibilityService.appSearch(app: String, query: String): String {
    val q0 = query.trim()
    if (app.isBlank() || q0.isEmpty()) return "ERROR: app ya query khali"
    // 1 जनवरी 2027 (मालिक): ऐप पहले से सामने = बंद-चालू नहीं, इसी ऐप में खोज ([searchHere])
    searchHere(app, q0)?.let { return it }
    val opened = AppLauncher.open(this, app)
    if (!opened.startsWith("opened")) return opened
    val pkg = AppLauncher.lastPkg
    val label = AppLauncher.labelOf(this, pkg).ifBlank { app }
    // 4 दिसंबर 2026 (मालिक): खरीदारी / खाने के ऐप (Instamart, Swiggy...) में हिंदी चीज़ = अंग्रेज़ी नाम + मात्रा; बाकी ऐप में वैसे ही
    val q = if (com.dk.assistant.agent.core.ShopQuery.shopApp(pkg) || com.dk.assistant.agent.core.ShopQuery.shopApp(app))
        com.dk.assistant.agent.core.ShopQuery.forSearch(q0) else q0
    if (AppLauncher.searchIntent(this, pkg, q)) {
        // 4 दिसंबर 2026 (मालिक: "सर्च नहीं कर पा रहा"): intent चला = खोज हुई, यह मान लेना झूठ था. स्क्रीन पर शब्द दिखे तभी
        if (waitForeground(3000) { it == pkg } && waitShown(q, 2500)) return "SEARCHED: $label में \"$q\" खोज दिया (स्क्रीन पर दिखा)।"
        DKLog.d("ऐप-खोज: $label का search intent चला पर \"${q.take(30)}\" स्क्रीन पर नहीं दिखा - खुद लिखता हूँ")
    }
    if (!waitForeground(3500) { it == pkg }) return "ERROR_LAUNCH: $label सामने नहीं आया, खोज नहीं हो पाई।"
    return typeSearch(label, q)
}

/** 4 दिसंबर 2026: link से खोज (दुकान वाले ऐप) - स्क्रीन पर शब्द न दिखे तो ऐप में खुद खोज-बॉक्स ढूँढकर लिखो */
internal suspend fun DKAccessibilityService.shopSearchChecked(app: String, query: String): String {
    // 1 जनवरी 2027 (मालिक): ऐप पहले से खुला = link से ऐप दोबारा नहीं खोलना, वहीं खोज-बॉक्स में लिखो
    searchHere(app, query)?.let { return it }
    val r = AppLauncher.shopSearch(this, app, query)
    if (r.startsWith("ERROR")) return r
    val q = com.dk.assistant.agent.core.ShopQuery.forSearch(query)
    if (r.contains("app search") && waitForeground(3500) { it != packageName } && waitShown(q, 3000))
        return "SEARCHED: $app में \"$q\" खोज दिया (स्क्रीन पर दिखा)।"
    DKLog.d("दुकान-खोज: link से \"${q.take(30)}\" स्क्रीन पर नहीं दिखा - ऐप में खुद लिखता हूँ")
    return appSearch(app, query)
}

/**
 * 1 जनवरी 2027 (मालिक: "रेड बुल ऐड करने के बाद बोलूँ डाइट कोक भी ऐड करो तो नहीं कर पाता / ऐप बंद-चालू करता है"):
 * [app] पहले से सामने = उसी पेज पर खोज-बॉक्स; न दिखे तो ऐप के अंदर ही BACK ([com.dk.assistant.agentic.SameApp.BACK_MAX] बार तक),
 * ऐप से बाहर निकल जाए तो उसे वापस सामने लाओ (reset नहीं). ऐप कभी बंद नहीं. null = ऐप सामने नहीं / यहाँ बॉक्स नहीं मिला
 * (तब पुराना रास्ता: ऐप खोलकर खोज).
 */
internal suspend fun DKAccessibilityService.searchHere(app: String, q0: String): String? {
    val pkg = currentPackage()
    if (pkg.isBlank() || pkg == packageName || !AppLauncher.isOpen(this, app, pkg)) return null
    val label = AppLauncher.labelOf(this, pkg).ifBlank { app }
    val q = if (com.dk.assistant.agent.core.ShopQuery.shopApp(pkg) || com.dk.assistant.agent.core.ShopQuery.shopApp(app))
        com.dk.assistant.agent.core.ShopQuery.forSearch(q0.trim()) else q0.trim()
    for (i in 0..com.dk.assistant.agentic.SameApp.BACK_MAX) {
        var box: AccessibilityNodeInfo? = null
        val t0 = System.currentTimeMillis()
        while (box == null && System.currentTimeMillis() - t0 < 900) { box = findSearchNode() ?: topEditable(); if (box == null) delay(250) }
        if (box != null) {
            DKLog.d("ऐप-खोज: $label पहले से खुला - इसी ऐप में खोज (${i} बार पीछे गया)")
            val r = typeSearch(label, q)
            if (!r.startsWith("STEP_FAILED")) return r
        }
        if (i == com.dk.assistant.agentic.SameApp.BACK_MAX) break
        performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        delay(900)
        if (currentPackage() != pkg) {
            DKLog.d("ऐप-खोज: पीछे जाने पर $label से बाहर - वापस सामने ला रहा हूँ")
            if (!AppLauncher.bringBack(this, pkg) || !waitForeground(3000) { it == pkg }) return null
            delay(500)
        }
    }
    DKLog.d("ऐप-खोज: $label में खोज-बॉक्स नहीं मिला - ऐप फिर से खोलकर खोज")
    return null
}

/** [ms] तक स्क्रीन पर [q] दिखा? */
internal suspend fun DKAccessibilityService.waitShown(q: String, ms: Long): Boolean {
    val t0 = System.currentTimeMillis()
    while (System.currentTimeMillis() - t0 < ms) {
        if (SearchFlow.shown(screenStrings(), q)) return true
        delay(300)
    }
    return false
}

/** स्क्रीन (DK को छोड़कर) के सब text / hint */
internal fun DKAccessibilityService.screenStrings(): List<String> {
    val out = ArrayList<String>()
    for (root in allRoots()) {
        if (root.packageName?.toString() == packageName) continue
        val st = ArrayDeque<AccessibilityNodeInfo>(); st.add(root)
        while (st.isNotEmpty() && out.size < 600) {
            val n = st.removeLast()
            if (n.isVisibleToUser) {
                n.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
                n.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { st.add(it) }
        }
    }
    return out
}

/** ऊपरी हिस्से में लिखने वाला खाना (search शब्द न हो तब भी - कई ऐप में बॉक्स पर सिर्फ़ घूमता नाम होता है) */
internal fun DKAccessibilityService.topEditable(): AccessibilityNodeInfo? {
    val h = resources.displayMetrics.heightPixels
    for (root in allRoots()) {
        if (root.packageName?.toString() == packageName) continue
        val st = ArrayDeque<AccessibilityNodeInfo>(); st.add(root)
        while (st.isNotEmpty()) {
            val n = st.removeLast()
            val cls = n.className?.toString().orEmpty()
            if (n.isVisibleToUser && (n.isEditable || cls.endsWith("EditText"))) {
                val r = Rect(); n.getBoundsInScreen(r)
                if (!r.isEmpty && r.top < h * 0.4) return n
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { st.add(it) }
        }
    }
    return null
}

/** खुले ऐप में: खोज-बॉक्स ढूँढो -> खोलो -> लिखो (न चले तो paste) -> Enter (न चले तो सुझाव/बटन) -> स्क्रीन पर जाँचो */
internal suspend fun DKAccessibilityService.typeSearch(label: String, q: String): String {
    var box: AccessibilityNodeInfo? = null
    val t0 = System.currentTimeMillis()
    while (box == null && System.currentTimeMillis() - t0 < 3000) {
        box = findSearchNode() ?: topEditable()
        if (box == null) delay(300)
    }
    if (box == null) { DKLog.d("ऐप-खोज: $label • खोज का बटन / बॉक्स नहीं मिला"); return "STEP_FAILED: $label खुल गया, पर उसमें खोज का बटन नहीं मिला।" }
    if (!box.isEditable) {
        val clicked = box.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!clicked) { val r = Rect(); box.getBoundsInScreen(r); if (!r.isEmpty) tap(r.exactCenterX(), r.exactCenterY()) }
    }
    var input: AccessibilityNodeInfo? = if (box.isEditable) box else null
    val t1 = System.currentTimeMillis()
    while (input == null && System.currentTimeMillis() - t1 < 3000) {
        delay(300)
        input = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable } ?: topEditable() ?: findEditable()
    }
    if (input == null) { DKLog.d("ऐप-खोज: $label • बटन दबाया पर लिखने का खाना नहीं खुला"); return "STEP_FAILED: $label में खोज का बॉक्स नहीं खुला।" }
    input.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    input.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, q) }
    var how = "set"
    var typed = input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) && waitShown(q, 1200)
    if (!typed) {
        how = "paste"
        try {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("dk", q))
            typed = input.performAction(AccessibilityNodeInfo.ACTION_PASTE) && waitShown(q, 1200)
        } catch (e: Exception) { Quiet.note(e) }
    }
    if (!typed) { DKLog.d("ऐप-खोज: $label • लिख नहीं पाया (set + paste दोनों)"); return "STEP_FAILED: $label में \"$q\" लिख नहीं पाया।" }
    val before = screenStrings()
    var go = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        input.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) else false
    if (go) { delay(1200); go = SearchFlow.changed(before, screenStrings()) }
    if (!go) go = clickSuggestion(q, input)
    DKLog.d("ऐप-खोज: $label • \"${q.take(30)}\" • लिखा=$how • खोज चली=$go")
    return if (go) "SEARCHED: $label में \"$q\" खोज दिया।"
    else "SEARCH_UNVERIFIED: $label में \"$q\" लिख दिया, पर नतीजे खुलते नहीं दिखे।"
}

/** लिखे शब्द वाला पहला सुझाव (बॉक्स खुद नहीं) या search बटन दबाओ */
internal suspend fun DKAccessibilityService.clickSuggestion(q: String, input: AccessibilityNodeInfo): Boolean {
    val ir = Rect(); input.getBoundsInScreen(ir)
    for (root in allRoots()) {
        if (root.packageName?.toString() == packageName) continue
        val st = ArrayDeque<AccessibilityNodeInfo>(); st.add(root)
        while (st.isNotEmpty()) {
            val n = st.removeLast()
            val r = Rect(); n.getBoundsInScreen(r)
            val t = (n.text ?: n.contentDescription ?: "").toString()
            if (n.isVisibleToUser && !n.isEditable && r != ir && r.top >= ir.top &&
                (SearchFlow.shown(listOf(t), q) || (r.top <= ir.bottom && isSearchy(n)))) {
                var c: AccessibilityNodeInfo? = n; var k = 0
                while (c != null && !c.isClickable && k < 4) { c = c.parent; k++ }
                if (c != null && c.isClickable && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { delay(1200); return true }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { st.add(it) }
        }
    }
    return false
}

internal fun DKAccessibilityService.isSearchy(n: AccessibilityNodeInfo): Boolean {
    val id = (n.viewIdResourceName ?: "").lowercase()
    val d = ((n.contentDescription ?: "").toString() + " " + (n.text ?: "").toString() + " " +
        (if (Build.VERSION.SDK_INT >= 26) (n.hintText ?: "").toString() else "")).lowercase()
    return id.contains("search") || listOf("search", "सर्च", "खोज", "ढूंढ", "ढूँढ").any { d.contains(it) }
}

/** स्क्रीन पर search बॉक्स (पहले) या search बटन */
internal fun DKAccessibilityService.findSearchNode(): AccessibilityNodeInfo? {
    var button: AccessibilityNodeInfo? = null
    for (root in allRoots()) {
        if (root.packageName?.toString() == packageName) continue
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>(); stack.add(root to 0)
        while (stack.isNotEmpty()) {
            val (n, d) = stack.removeLast()
            if (n.isVisibleToUser && isSearchy(n)) {
                if (n.isEditable) return n
                if (button == null) { var c: AccessibilityNodeInfo? = n; var k = 0
                    while (c != null && !c.isClickable && k < 3) { c = c.parent; k++ }
                    if (c != null && c.isClickable) button = c }
            }
            if (d < 30) for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it to d + 1) }
        }
    }
    return button
}

internal fun DKAccessibilityService.findEditable(): AccessibilityNodeInfo? {
    for (root in allRoots()) {
        val stack = ArrayDeque<AccessibilityNodeInfo>(); stack.add(root)
        while (stack.isNotEmpty()) {
            val n = stack.removeLast()
            if (n.isEditable && n.isVisibleToUser) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it) }
        }
    }
    return null
}

/** v3.33: ऐप सच में सामने आया? (नतीजे पर निशान; न दिखे तो भी झूठा "खुल गया" नहीं) */
internal suspend fun DKAccessibilityService.verifyOpen(r: String): String {
    if (!r.startsWith("opened")) return r
    val pkg = AppLauncher.lastPkg
    if (pkg.isBlank()) return r
    val t0 = System.currentTimeMillis()
    // 15 नवंबर 2026 (मालिक: "फिर से चेक करके देखे"): पहली बार न दिखे तो एक बार और देखो (धीमे फ़ोन पर ऐप देर से आता है)
    val (ok, again) = TruthCheck.twice(2500, 2000) { ms -> waitForeground(ms) { it == pkg } }
    DKLog.d("जाँच: ऐप ${if (ok) "सामने आ गया" else "दो बार देखा, सामने नहीं दिखा"}${if (again) " (दोबारा जाँचा)" else ""} (${System.currentTimeMillis() - t0} ms)")
    return if (ok) "$r (verified)" else "$r (not confirmed on screen)"
}

/**
 * v3.33: कई कदम एक-एक करके; हर कदम के बाद जाँच, कोई कदम न हो / पूछना पड़े तो वहीं रुको (आगे झूठा "हो गया" नहीं).
 * सिर्फ़ तय action types (nested "steps" नहीं), ज़्यादा से ज़्यादा 6.
 */
internal suspend fun DKAccessibilityService.performSteps(arr: org.json.JSONArray?): String {
    if (arr == null || arr.length() == 0) return "ERROR: steps khali"
    if (arr.length() > 6) return "ERROR: bahut saare steps"
    val done = mutableListOf<String>()
    var last = ""
    for (i in 0 until arr.length()) {
        val st = arr.optJSONObject(i) ?: return "ERROR: step ${i + 1} galat"
        val type = st.optString("type")
        if (type == "steps") return "ERROR: nested steps nahi"
        val prev = currentPackage()
        val r = perform(st)
        DKLog.d("कदम ${i + 1}/${arr.length()} $type -> ${r.take(80)}")
        if (r.startsWith("ASK:") || r.startsWith("ERROR")) {
            val why = LocalRouter.userText(r) ?: r.take(100)
            return if (r.startsWith("ASK:")) r
            else "STEP_FAILED: ${if (done.isEmpty()) "" else done.joinToString(", ") + " हो गया, पर "}कदम ${i + 1} ($type) नहीं हुआ: $why"
        }
        done.add(LiveFast.describe(st)); last = r
        if (i < arr.length() - 1 && type in listOf("open_app", "shop_search", "youtube_search", "open_url", "web_search", "browser_search", "app_search")) waitSettle(prev, true, 3500)
    }
    return "STEPS_DONE: " + done.joinToString(", ") + "। " + (LocalRouter.userText(last) ?: "")
}

/**
 * v3.156: पूरी स्क्रीन की काम की चीज़ें इकट्ठा करो (पहले 140 चीज़ / गहराई 40 पर रुक जाता था - लंबी chat या
 * लंबी product list में नीचे वाला "भेजें" / search / tab बटन DK को दिखता ही नहीं था, तो वह "टैप नहीं कर सकता" बोलता था).
 * यहाँ सिर्फ़ इकट्ठा; कौन-सी रखनी हैं और लिखना = readScreen (NodePick).
 */
internal fun DKAccessibilityService.walk(node: AccessibilityNodeInfo, out: MutableList<Element>, sb: StringBuilder, depth: Int) {
    if (out.size >= com.dk.assistant.agent.core.NodePick.RAW_MAX || depth > com.dk.assistant.agent.core.NodePick.DEPTH_MAX) return
    if (node.isVisibleToUser) {
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val useful = text.isNotEmpty() || desc.isNotEmpty() || node.isClickable ||
            node.isEditable || node.isScrollable || node.isLongClickable
        if (useful) {
            val r = Rect().also { node.getBoundsInScreen(it) }
            if (r.width() > 0 && r.height() > 0) out.add(Element(out.size, node, r))
        }
    }
    for (i in 0 until node.childCount) {
        val child = node.getChild(i) ?: continue
        walk(child, out, sb, depth + 1)
    }
}

/** AI को दिखने वाली एक पंक्ति: [id] Class "text" (desc) {flags} @x,y */
internal fun screenLine(e: Element, sb: StringBuilder) {
    val node = e.node; val r = e.bounds
    val text = node.text?.toString()?.trim().orEmpty()
    val desc = node.contentDescription?.toString()?.trim().orEmpty()
    val cls = node.className?.toString()?.substringAfterLast('.') ?: "View"
    val flags = buildList {
        if (node.isClickable) add("click")
        if (node.isLongClickable) add("long")
        if (node.isEditable) add("edit")
        if (node.isScrollable) add("scroll")
        if (node.isChecked) add("checked")
        if (node.isSelected) add("selected")
        if (node.isFocused) add("focused")
    }.joinToString(",")
    sb.append("[").append(e.id).append("] ").append(cls)
    if (text.isNotEmpty()) sb.append(" \"").append(text.take(50)).append("\"")
    if (desc.isNotEmpty() && desc != text) sb.append(" (").append(desc.take(50)).append(")")
    if (flags.isNotEmpty()) sb.append(" {").append(flags).append("}")
    sb.append(" @").append(r.centerX()).append(",").append(r.centerY()).append("\n")
}

internal fun DKAccessibilityService.element(id: Int): Element? = elements.getOrNull(id)

internal suspend fun DKAccessibilityService.longClick(id: Int): String {
    val e = element(id) ?: return "ERROR: id $id screen par nahi hai"
    var n: AccessibilityNodeInfo? = e.node
    while (n != null && !n.isLongClickable) n = n.parent
    if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return "long clicked $id"
    val x = e.bounds.exactCenterX(); val y = e.bounds.exactCenterY()
    return if (swipe(x, y, x, y, 900)) "long pressed $id" else "ERROR long click $id"
}

internal suspend fun DKAccessibilityService.typeText(id: Int, text: String): String {
    val e = element(id)
    var target: AccessibilityNodeInfo? = e?.node
    // 31 दिसंबर 2026 (मालिक: वेबसाइट पर लॉगिन नहीं हो पाता): वेबसाइट का खाना = पहले उस पर असली टैप (पेज को सच में focus मिले),
    // फिर लिखो, फिर देखो कि खाने में सच में आया; न आया = clipboard से चिपकाओ. "लिख दिया" तभी जब खाने में दिखे.
    val web = e != null && inWeb(e.node)
    if (web) {
        webTap(e!!, id); delay(350)
        target = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable } ?: target
    } else if (target != null && !target.isEditable) {
        click(id); delay(500)
        target = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: target
    }
    if (target == null) target = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
    if (target == null) return "ERROR: koi text box nahi mila"
    target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    val args = Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
    }
    val set = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    if (!web) return if (set) "typed" else "ERROR type"
    delay(200)
    if (set && typedOk(target, text)) return "typed"
    // वेबसाइट ने SET_TEXT नहीं माना = चिपकाओ
    return try {
        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val old = cm.primaryClip
        cm.setPrimaryClip(android.content.ClipData.newPlainText("DK", text))
        val sel = Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0); putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, (target.text?.length ?: 0)) }
        target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
        val pasted = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        delay(200)
        // पासवर्ड clipboard में न रहे
        if (target.isPassword) try { if (old != null) cm.setPrimaryClip(old) else cm.setPrimaryClip(android.content.ClipData.newPlainText("", "")) } catch (x: Exception) { Quiet.note(x) }
        if (pasted && typedOk(target, text) || target.isPassword && (set || pasted)) "typed" else "ERROR type: वेबसाइट के खाने में लिखा नहीं गया - खाने पर टैप करके दोबारा लिखो"
    } catch (x: Exception) { Quiet.note(x); "ERROR type" }
}

/** खाने में सच में लिखा आया? (पासवर्ड = सिर्फ़ लंबाई, क्योंकि अक्षर •••• दिखते हैं) */
private fun typedOk(n: AccessibilityNodeInfo, text: String): Boolean {
    try { n.refresh() } catch (_: Exception) { return true }
    val now = n.text?.toString().orEmpty()
    return if (n.isPassword) now.isNotEmpty() else now.contains(text.trim().take(40))
}

internal fun DKAccessibilityService.pressEnter(): String {
    val f = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return "ERROR: focused box nahi"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val ok = f.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        if (ok) return "enter pressed"
    }
    return "ERROR: enter support nahi, search button click karo"
}

/** Screen jagao; swipe-lock ho to khol do. PIN/pattern: सिर्फ़ तब जब मालिक ने आवाज़ से अनलॉक चालू करके सेव किया हो, वरना user खुद (suraksha). */
internal suspend fun DKAccessibilityService.unlock(): String =
    // नवंबर 2026: गार्ड मोड चालू = DK फ़ोन नहीं खोलेगा (कोई और "DK फ़ोन खोलो" बोलकर न खोल ले)
    Guard.blocksUnlock() ?:
    // नवंबर 2026: एक समय में एक ही अनलॉक, और शुरू हुआ तो पूरा (Live में बीच में रद्द होकर आधा PIN नहीं)
    PhoneUnlocker.gate.withLock { withContext(NonCancellable) { unlockNow() } }

@Suppress("DEPRECATION")
private suspend fun DKAccessibilityService.unlockNow(): String {
    val t0 = System.currentTimeMillis()
    val pm = getSystemService(android.os.PowerManager::class.java)
    val km = getSystemService(android.app.KeyguardManager::class.java)
    val wasOff = pm != null && !pm.isInteractive
    if (wasOff) {
        try {
            val wl = pm!!.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "dk:wake")
            wl.acquire(4000)
        } catch (e: Exception) { DKLog.d("wake: ${e.message}") }
    }
    if (km == null || !km.isKeyguardLocked) {
        if (wasOff) waitScreenOn(pm, 800)
        return "screen on hai, phone pehle se unlocked hai"
    }
    // नवंबर 2026: पहले स्क्रीन जगाकर अंदाज़े से swipe (700ms + 700ms रुककर) - Android 14 पर कई फ़ोन में स्क्रीन जगती ही नहीं थी,
    // अंधेरी स्क्रीन पर swipe बेकार और PIN वाला हिस्सा कभी नहीं खुलता। अब छोटी पारदर्शी स्क्रीन: स्क्रीन तुरंत जगे और
    // Android खुद PIN वाला हिस्सा खोले (requestDismissKeyguard); swipe सिर्फ़ अगर यह न चले
    // 22 नवंबर 2026 (मालिक: "फोन अनलॉक करो बोलते ही तुरंत स्क्रीन ऑन और PIN वाला हिस्सा"): जड़ - पहले स्क्रीन जगने का
    // इंतज़ार (1.2s तक) + 350 ms रुकना + swipe, और उसके *बाद* आवाज़ की जाँच (3s तक) - सब एक के बाद एक.
    // अब: जगाने वाली स्क्रीन (पहले से खुली हो - [preWakeUnlock] - तो दोबारा नहीं), और आवाज़ की जाँच उसी पल साथ-साथ.
    val asked = if (UnlockPreWake.fresh(System.currentTimeMillis())) true else UnlockWakeActivity.open(this)
    val canPin = km.isKeyguardSecure && PhoneLockStore.unlockOn(this) && PhoneLockStore.hasSecret(this)
    // आवाज़ की जाँच अभी से, साथ-साथ (नीचे UnlockGuard.allow उसी का नतीजा लेता है). switch बंद = कोई भी बोले
    if (canPin) com.dk.assistant.voice.UnlockGuard.prefetch(this, PhoneLockStore.ownerOnly(this), scope)
    waitScreenOn(pm, 1200)
    // v4.8 मालिक: "पहले स्क्रीन ऑन करेगा, फिर स्वाइप अप करेगा, जैसे ही PIN / पैटर्न डालने का ऑप्शन आएगा, डालना शुरू".
    // स्क्रीन जगी -> PIN वाला हिस्सा पहले से न दिखे तो ऊपर swipe (हर हाल में). रुकना अब छोटा: PIN दिखते ही आगे
    if (km.isKeyguardLocked) {
        waitBouncer(this, if (asked) UnlockPreWake.BOUNCER_WAIT_MS else UnlockPreWake.BOUNCER_WAIT_SHORT_MS)
        if (km.isKeyguardLocked && !PhoneUnlocker.bouncerUp(this)) {
            val dm = resources.displayMetrics
            swipe(dm.widthPixels / 2f, dm.heightPixels * 0.88f, dm.widthPixels / 2f, dm.heightPixels * 0.3f, 300)
            delay(UnlockPreWake.AFTER_SWIPE_MS)
        }
    }
    if (!km.isKeyguardSecure && km.isKeyguardLocked) {
        // सिर्फ़ swipe वाला ताला: Android खुद खोल देता है - न खुले तो एक और swipe
        var n = 0
        while (km.isKeyguardLocked && n++ < 8) delay(PhoneUnlocker.POLL_MS)
        if (km.isKeyguardLocked) {
            val dm = resources.displayMetrics
            swipe(dm.widthPixels / 2f, dm.heightPixels * 0.88f, dm.widthPixels / 2f, dm.heightPixels * 0.3f, 300)
            delay(600)
        }
    }
    val r = when {
        !km.isKeyguardLocked -> "phone unlock ho gaya".also { com.dk.assistant.voice.UnlockGuard.dropPending() }
        // नवंबर 2026: मालिक ने Settings → फ़ोन लॉक / अनलॉक में PIN / पैटर्न सेव किया हो तभी DK खुद डालता है
        // (गलत की गिनती पूरी हो तो enter खुद बताता है कि क्यों रुका - PIN नहीं डालता)
        // 16 नवंबर 2026 (ऑडिट G1): PIN सिर्फ़ तब जब मालिक ने खुद अनलॉक कहा और (switch चालू हो तो) उसी बात की आवाज़ पक्की मालिक की
        // (वॉइस गार्डियन, कड़ी सीमा, पुरानी रिकॉर्डिंग नहीं). AI / बाहर की लिखावट / किसी और की आवाज़ = PIN नहीं, बस स्क्रीन जगी.
        canPin -> com.dk.assistant.voice.UnlockGuard.allow(this) ?: PhoneUnlocker.enter(this, km, asked)
        // v3.151: पहले यह "हो गया" गिना जाता था (LiveFast.ok) - DK चुप या "खुल गया" बोलता, फ़ोन बंद ही रहता।
        // अब सच्चा कारण + क्या करना है (Settings में PIN सेव)
        km.isKeyguardSecure -> PhoneLockVoice.noPinReason(PhoneLockStore.unlockOn(this), PhoneLockStore.hasSecret(this))
        // v4.8: swipe के बाद भी बंद = साफ़ बताओ (पहले "khuli" मान लिया जाता था)
        else -> "${PhoneLockVoice.UNLOCK_FAIL} ऊपर स्वाइप करने पर भी लॉक स्क्रीन नहीं हटी। फ़ोन खुद खोलिए।"
    }
    logUnlock(r, t0, wasOff, asked)
    UnlockPreWake.clear()
    return r
}

private fun logUnlock(r: String, t0: Long, wasOff: Boolean, asked: Boolean) {
    DKLog.d("फ़ोन अनलॉक: ${r.take(50)} (${System.currentTimeMillis() - t0} ms, स्क्रीन ${if (wasOff) "बंद थी" else "चालू थी"}, PIN हिस्सा माँगा=$asked)")
}

/** PIN वाला हिस्सा दिखते ही लौटो (पहले हर बार पूरे 350 ms रुकना) */
private suspend fun waitBouncer(svc: DKAccessibilityService, maxMs: Long) {
    val km = svc.getSystemService(android.app.KeyguardManager::class.java) ?: return
    val until = System.currentTimeMillis() + maxMs
    while (km.isKeyguardLocked && !PhoneUnlocker.bouncerUp(svc) && System.currentTimeMillis() < until) delay(UnlockPreWake.POLL_MS)
}

/**
 * 22 नवंबर 2026 (मालिक: "जैसे ही बोला जाए फोन अनलॉक करो, तुरंत स्क्रीन ऑन हो और पिन वाला हिस्सा तुरंत आए"):
 * बात अभी पूरी भी न हुई हो (caption में "...फोन अनलॉक" आया) - स्क्रीन जगाओ और Android से PIN वाला हिस्सा माँग लो.
 * PIN यहाँ कभी नहीं डलता (वह [unlock] में, पूरी बात + आवाज़ की जाँच के बाद). इंटरनेट / AI नहीं.
 */
internal fun DKAccessibilityService.preWakeUnlock(why: String) {
    try {
        if (Guard.blocksUnlock() != null) return
        val km = getSystemService(android.app.KeyguardManager::class.java) ?: return
        if (!km.isKeyguardLocked || !UnlockPreWake.begin(System.currentTimeMillis())) return
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (pm != null && !pm.isInteractive) {
            @Suppress("DEPRECATION")
            val wl = pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "dk:prewake")
            wl.acquire(4000)
        }
        if (!UnlockWakeActivity.open(this)) UnlockPreWake.clear()
        DKLog.d("फ़ोन अनलॉक: बात पूरी होने से पहले ही स्क्रीन जगाई, PIN वाला हिस्सा माँगा ($why)")
    } catch (e: Exception) { DKLog.d("pre-wake: ${e.message}") }
}

private suspend fun waitScreenOn(pm: android.os.PowerManager?, maxMs: Long) {
    if (pm == null) return
    val until = System.currentTimeMillis() + maxMs
    while (!pm.isInteractive && System.currentTimeMillis() < until) delay(50)
}

/** Saari windows (notification popup, call screen) me button dhoondo aur dabao. */
internal fun DKAccessibilityService.allRoots(): List<AccessibilityNodeInfo> {
    val out = mutableListOf<AccessibilityNodeInfo>()
    try { windows.forEach { w -> w.root?.let { out.add(it) } } } catch (e: Exception) { Quiet.note(e) }
    rootInActiveWindow?.let { if (out.none { r -> r == it }) out.add(0, it) }
    return out
}

internal fun DKAccessibilityService.clickByText(vararg words: String): Boolean {
    for (root in allRoots()) for (w in words) {
        for (n in root.findAccessibilityNodeInfosByText(w)) {
            var c: AccessibilityNodeInfo? = n; var depth = 0
            while (c != null && !c.isClickable && depth < 4) { c = c.parent; depth++ }
            if (c != null && c.isClickable && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
    }
    return false
}

/** View-id se (jaise "answer_button") button dabao. */
internal fun DKAccessibilityService.clickById(vararg parts: String): Boolean {
    fun walk(n: AccessibilityNodeInfo?, d: Int): Boolean {
        if (n == null || d > 30) return false
        val id = n.viewIdResourceName?.lowercase() ?: ""
        val desc = n.contentDescription?.toString()?.lowercase() ?: ""
        if (parts.any { id.contains(it) || desc.contains(it) }) {
            var c: AccessibilityNodeInfo? = n; var k = 0
            while (c != null && !c.isClickable && k < 3) { c = c.parent; k++ }
            if (c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        }
        for (i in 0 until n.childCount) if (walk(n.getChild(i), d + 1)) return true
        return false
    }
    return allRoots().any { walk(it, 0) }
}

/**
 * ऐप बंद करो: recents में उसका card ऊपर फेंको.
 * 6 दिसंबर 2026 (मालिक: "YouTube क्लोज कर दो" - हुआ नहीं): नाम दिया हो तो वही ऐप (पहले सिर्फ़ सामने वाला - होम पर आने के बाद
 * DK खुद / launcher बंद होता था). recents खुलने का इंतज़ार असली (तय 900 ms नहीं); card न दिखे तो ऐप सामने लाकर बंद.
 */
internal suspend fun DKAccessibilityService.closeApp(name: String = ""): String {
    var pkg = currentPackage()
    var label = AppLauncher.labelOf(this, pkg)
    if (name.isNotBlank()) {
        val hit = AppLauncher.findPkg(this, name) ?: return "ERROR_NOT_INSTALLED: \"$name\" नाम का ऐप फ़ोन में नहीं मिला।"
        label = hit.first; pkg = hit.second
    }
    if (pkg.isBlank() || pkg == packageName || pkg == launcherPkg()) return "SAID: अभी सामने कोई ऐप खुला नहीं है - कौन सा बंद करूँ?"
    val dm = resources.displayMetrics
    val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
    if (currentPackage() != pkg) {
        // पीछे खुला है? recents में उसी नाम का card ढूँढो
        if (!openRecents()) return "ERROR recents"
        val card = recentsNode(label)
        if (card != null) {
            val b = Rect().also { card.getBoundsInScreen(it) }
            val x = b.exactCenterX().coerceIn(w * 0.1f, w * 0.9f)
            swipe(x, h * 0.55f, x, h * 0.04f, 200)
            delay(450)
            val gone = recentsNode(label) == null
            performGlobalAction(GLOBAL_ACTION_HOME)
            return if (gone) "CLOSED: $label बंद कर दिया" else "ERROR_CLOSE: $label का card हटाया पर पक्का नहीं हुआ"
        }
        // card नहीं दिखा = पहले सामने लाओ, फिर बंद
        val it0 = packageManager.getLaunchIntentForPackage(pkg) ?: run { performGlobalAction(GLOBAL_ACTION_HOME); return "SAID: $label पहले से बंद है।" }
        startActivity(it0.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        if (!waitForeground(2500) { it == pkg }) { performGlobalAction(GLOBAL_ACTION_HOME); return "ERROR_CLOSE: $label सामने नहीं आया" }
        delay(250)
    }
    if (!openRecents()) return "ERROR recents"
    swipe(w / 2f, h * 0.55f, w / 2f, h * 0.04f, 200)
    delay(400)
    performGlobalAction(GLOBAL_ACTION_HOME)
    return "CLOSED: $label बंद कर दिया"
}

private val CLEAR_ALL = listOf("clear all", "close all", "सभी साफ़ करें", "सभी साफ करें", "सब साफ़ करें", "सब साफ करें", "सभी बंद करें", "सब बंद करें",
    "सभी को बंद करें", "सभी हटाएँ", "सभी हटाएं", "सब हटाएँ", "सब हटाएं", "सभी साफ़", "सभी बंद")
private val NO_RECENTS = listOf("no recent items", "no recent apps", "कोई हाल का आइटम नहीं", "हाल ही का कोई आइटम नहीं", "कोई हाल ही में उपयोग किया गया ऐप नहीं")

/**
 * सारे ऐप बंद: recents में "Clear all / सभी बंद करें" दबाओ.
 * 6 दिसंबर 2026 (मालिक: "बैकग्राउंड हटा दो" - नहीं हटाया): Pixel पर बटन सूची के आख़िर में होता है (पहले स्क्रीन पर न दिखे तो
 * "नहीं मिला" कहकर छोड़ देते थे, और वह भी "हो गया" गिना जाता था). अब सूची खिसकाकर ढूँढो, न मिले तो एक-एक card हटाओ, फिर होम.
 */
internal suspend fun DKAccessibilityService.closeAllApps(): String {
    // 7 दिसंबर 2026 (मालिक: "बैकग्राउंड से ऐप हटाने में बहुत टाइम लग रहा"): recents खुलते ही (animation का तय 280 ms
    // इंतज़ार नहीं) बटन ढूँढो - पहले view-id से (लिखावट/भाषा से अलग, सबसे तेज़), फिर नाम से; सूची तेज़ खिसकाओ
    val before = currentPackage()
    if (!performGlobalAction(GLOBAL_ACTION_RECENTS)) return "ERROR recents"
    val dm = resources.displayMetrics
    val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
    fun clickClear(): Boolean {
        clearAllById()?.let { c -> if (c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true }
        for (word in CLEAR_ALL) {
            val n = recentsNode(word) ?: continue
            var c: AccessibilityNodeInfo? = n; var k = 0
            while (c != null && !c.isClickable && k < 3) { c = c.parent; k++ }
            if (c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        }
        return false
    }
    fun done(): String { performGlobalAction(GLOBAL_ACTION_HOME); return "CLEARED: बैकग्राउंड के सारे ऐप हटा दिए" }
    // recents खुलने तक (1.5 s तक) हर 50 ms पर बटन देखो - Samsung / Xiaomi / Vivo पर बटन तुरंत नीचे होता है
    val t0 = System.currentTimeMillis()
    while (System.currentTimeMillis() - t0 < 1500) {
        if (currentPackage() != before) {
            if (clickClear()) { delay(250); return done() }
            if (NO_RECENTS.any { recentsNode(it) != null }) { performGlobalAction(GLOBAL_ACTION_HOME); return "SAID: बैकग्राउंड में कोई ऐप खुला नहीं था।" }
        }
        delay(50)
    }
    // Pixel: बटन सूची के आख़िर (पुराने ऐप की तरफ़) - तेज़ झटके से खिसकाओ, हर बार देखो
    repeat(8) {
        swipe(w * 0.1f, h * 0.5f, w * 0.95f, h * 0.5f, 90); delay(180)
        if (clickClear()) { delay(250); return done() }
    }
    // बटन नहीं मिला: एक-एक card ऊपर फेंको (recents बंद होकर होम आ जाए = सब हट गए)
    val recents = currentPackage()
    var n = 0
    while (n < 15 && currentPackage() == recents) {
        swipe(w / 2f, h * 0.55f, w / 2f, h * 0.04f, 120); delay(220); n++
        if (clickClear()) break
    }
    performGlobalAction(GLOBAL_ACTION_HOME)
    return if (n > 0) "CLEARED: बैकग्राउंड के ऐप हटा दिए ($n card)" else "ERROR_CLEAR: recents में 'सभी बंद करें' बटन नहीं मिला"
}

/** 7 दिसंबर 2026: आम launcher के "सब हटाएँ" बटन की view-id (Pixel / Samsung / Xiaomi / Vivo / Oppo / OnePlus) */
private val CLEAR_IDS = listOf("clear_all", "clear_all_button", "recents_clear_all", "clearAnimView", "clearbox",
    "clear_recents", "recents_clear_button", "button_clear_all", "kill_all_button")

private fun DKAccessibilityService.clearAllById(): AccessibilityNodeInfo? {
    for (r in allRoots()) {
        val pkg = r.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg == packageName) continue
        for (id in CLEAR_IDS) {
            val hit = try { r.findAccessibilityNodeInfosByViewId("$pkg:id/$id") } catch (e: Exception) { Quiet.note(e); null }
            hit?.firstOrNull { it.isVisibleToUser && it.isEnabled }?.let { n ->
                var c: AccessibilityNodeInfo? = n; var k = 0
                while (c != null && !c.isClickable && k < 3) { c = c.parent; k++ }
                if (c != null) return c
            }
        }
    }
    return null
}

/** recents खोलो और सच में खुलने तक रुको (तय देर नहीं) */
private suspend fun DKAccessibilityService.openRecents(): Boolean {
    val before = currentPackage()
    if (!performGlobalAction(GLOBAL_ACTION_RECENTS)) return false
    val t0 = System.currentTimeMillis()
    while (System.currentTimeMillis() - t0 < 1500 && currentPackage() == before) delay(60)
    delay(280)   // card की animation
    return true
}

private fun DKAccessibilityService.recentsNode(text: String): AccessibilityNodeInfo? {
    if (text.isBlank()) return null
    for (r in allRoots()) {
        if (r.packageName?.toString() == packageName) continue   // DK की अपनी परत (caption में "YouTube" लिखा हो सकता है)
        val hit = try { r.findAccessibilityNodeInfosByText(text) } catch (e: Exception) { Quiet.note(e); null }
        hit?.firstOrNull { it.isVisibleToUser }?.let { return it }
    }
    return null
}

private fun DKAccessibilityService.launcherPkg(): String = try {
    packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName.orEmpty()
} catch (e: Exception) { Quiet.note(e); "" }

internal fun DKAccessibilityService.global(action: Int): String = if (performGlobalAction(action)) "ok" else "ERROR"

internal suspend fun DKAccessibilityService.tap(x: Float, y: Float): Boolean = swipe(x, y, x, y, 60)

internal suspend fun DKAccessibilityService.swipe(x1: Float, y1: Float, x2: Float, y2: Float, duration: Long): Boolean =
    // 31 दिसंबर 2026 (मालिक: "कर्सर गया पर टैप नहीं हुआ"): gesture के पल चंदू / DK की पट्टी आर-पार - टैप नीचे वाले ऐप को ही मिले
    com.dk.assistant.caption.GesturePass.around { swipeNow(x1, y1, x2, y2, duration) }

private suspend fun DKAccessibilityService.swipeNow(x1: Float, y1: Float, x2: Float, y2: Float, duration: Long): Boolean {
    val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
    val gesture = GestureDescription.Builder()
        .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
        .build()
    return suspendCancellableCoroutine { cont ->
        val ok = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(g: GestureDescription?) { if (cont.isActive) cont.resume(false) }
        }, null)
        if (!ok && cont.isActive) cont.resume(false)
    }
}
