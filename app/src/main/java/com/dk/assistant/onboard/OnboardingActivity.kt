package com.dk.assistant.onboard

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import com.dk.assistant.ApiScopes
import com.dk.assistant.AssistantBrand
import com.dk.assistant.DKLog
import com.dk.assistant.Glass
import com.dk.assistant.OwnerProfile
import com.dk.assistant.Prefs
import com.dk.assistant.ui.Clay
import com.dk.assistant.ui.ClayTheme

/**
 * v3.58 (Part 11): पहली बार ऐप खोलने पर परिचय - सिर्फ़ नए install पर।
 * 29 नवंबर 2026 (मालिक): "पहली बार में पूरा सेटअप - Google लॉगिन, फिर आपकी जानकारी, फिर इजाज़तें (हर एक अलग से + 'सब चालू करें'
 * जो एक के बाद एक अपने-आप), फिर API key, फिर DK कैसे चलाएँ - और तब ऐप के अंदर. हर कदम पर स्पीकर (बैकएंड की नेचुरल आवाज़).
 * UI बाकी DK जैसा ही (Clay कार्ड / बटन, वही पृष्ठभूमि)".
 * कदम: [OnboardingRules.STEPS]. बीच में छोड़ा = अगली बार वहीं से ([STEP_KEY]).
 */
class OnboardingActivity : AppCompatActivity() {
    /** 23 नवंबर 2026 (मालिक): टैबलेट पर पूरा UI स्क्रीन के अनुपात में बड़ा; फ़ोन पर कुछ नहीं बदलता ([UiFit.tablet]) */
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    private val dp by lazy { resources.displayMetrics.density }
    private val k get() = ClayTheme.t
    private var page = 0
    private lateinit var body: LinearLayout
    private lateinit var btnNext: Button
    private lateinit var btnLater: TextView
    private lateinit var dots: TextView
    private lateinit var stepLabel: TextView
    private lateinit var speaker: ImageButton
    private var nameField: EditText? = null
    private var phoneField: EditText? = null
    private var aboutField: EditText? = null
    private var keyField: EditText? = null
    private var keyStatus: TextView? = null
    private var loginFailed = false
    private var busy = false

    // ---- इजाज़तें: हर एक की अपनी पंक्ति (स्विच) + "सब चालू करें" (एक के बाद एक)
    private val perms by lazy { OnboardPerms.list() }
    private val permSwitches = mutableMapOf<String, SwitchCompat>()
    private var permSummary: TextView? = null
    private var allMode = false
    private val tried = mutableSetOf<Int>()
    /** अभी सेटिंग वाला पन्ना खुला है (लौटते ही अगली) */
    private var waitingSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, backCb)
        page = (savedInstanceState?.getInt("page") ?: Prefs.str(this, STEP_KEY, "").toIntOrNull() ?: 0).coerceIn(0, OnboardingRules.PAGES - 1)
        val frame = FrameLayout(this).apply { setBackgroundColor(k.bg) }
        // बाकी DK (Settings / Control Center) वाली ही पृष्ठभूमि
        frame.addView(com.dk.assistant.AuroraView(this), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (18 * dp).toInt(); setPadding(p, (30 * dp).toInt(), p, p)
        }
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(topBar(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val scroll = ScrollView(this).apply { isFillViewport = true }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        dots = TextView(this).apply { textSize = 16f; gravity = Gravity.CENTER; setTextColor(k.gray) }
        root.addView(dots, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        btnNext = Button(this).apply {
            isAllCaps = false; textSize = 16f; setTextColor(k.onAccent); setTypeface(typeface, Typeface.BOLD)
            background = Clay.accent(this@OnboardingActivity); stateListAnimator = null
            setOnClickListener { next() }
        }
        root.addView(btnNext, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (54 * dp).toInt()).apply { topMargin = (10 * dp).toInt() })
        btnLater = TextView(this).apply {
            textSize = 14f; setTextColor(k.sub); gravity = Gravity.CENTER
            val p = (10 * dp).toInt(); setPadding(p, p, p, p); minHeight = (44 * dp).toInt()
            setOnClickListener { later() }
        }
        root.addView(btnLater, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(frame)
        Glass.install(this)
        show()
    }

    /** ऊपर: "कदम 2 / 6" + स्पीकर (टैप = बोलकर बताए, फिर टैप = चुप) */
    private fun topBar(): View {
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        stepLabel = TextView(this).apply { textSize = 14f; setTextColor(k.sub); setTypeface(typeface, Typeface.BOLD) }
        bar.addView(stepLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        speaker = ImageButton(this).apply {
            background = Clay.circle(this@OnboardingActivity)
            setImageResource(android.R.drawable.ic_lock_silent_mode_off); setColorFilter(k.text)
            contentDescription = "बोलकर बताओ"
            setOnClickListener { toggleVoice() }
        }
        val s = (48 * dp).toInt()
        bar.addView(speaker, LinearLayout.LayoutParams(s, s))
        return bar
    }

    private fun toggleVoice() {
        if (speaker.tag == true) { GuideVoice.stop(); voiceState(false); return }
        GuideVoice.play(this, OnboardingRules.STEPS[page]) { on -> voiceState(on) }
    }

    private fun voiceState(on: Boolean) {
        if (isFinishing || isDestroyed) return
        speaker.tag = on
        speaker.setImageResource(if (on) android.R.drawable.ic_media_pause else android.R.drawable.ic_lock_silent_mode_off)
        speaker.contentDescription = if (on) "बोलना रोको" else "बोलकर बताओ"
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("page", page) }

    override fun onResume() {
        super.onResume()
        refreshPerms()
        // सेटिंग वाले पन्ने से लौटे और "सब चालू करें" चल रहा है = अगली अपने-आप
        if (waitingSettings) { waitingSettings = false; if (allMode) body.postDelayed({ askNext() }, NEXT_GAP_MS) }
    }

    override fun onPause() { super.onPause(); if (!waitingSettings) { GuideVoice.stop(); voiceState(false) } }

    // पीछे: एक कदम पीछे; पहले पन्ने पर ऐप पीछे चला जाए (सेटअप पूरा किए बिना ऐप के अंदर नहीं)
    private val backCb = object : androidx.activity.OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (page > 0) { saveStep(); page--; show() } else moveTaskToBack(true)
        }
    }

    // ------------------------------------------------------------------ आगे / बाद में
    private fun next() {
        if (busy) return
        when (page) {
            OnboardingRules.LOGIN -> if (!OnboardingRules.loginDone(loggedIn(), backendReady())) { googleLogin(); return }
            OnboardingRules.DETAILS -> if (!saveDetails()) return
            OnboardingRules.KEY -> if (needKey()) {
                if (keyField?.text?.toString().isNullOrBlank()) { toast("key पेस्ट करें - या नीचे \"बाद में डालें\" दबाएँ"); return }
                checkAndSaveKey(); return
            }
        }
        go()
    }

    /** "बाद में" - सिर्फ़ लॉगिन (फ़ेल होने पर), इजाज़तें और key पर */
    private fun later() {
        if (busy) return
        if (page == OnboardingRules.KEY) toast("ठीक है - अभी DK सर्वर से चलेगा। key बाद में: सेटिंग्स → AI दिमाग")
        go()
    }

    private fun go() {
        val n = OnboardingRules.next(page)
        if (n == null) finishOnboarding() else { page = n; saveStep(); show() }
    }

    private fun saveStep() = Prefs.edit(this) { putString(STEP_KEY, page.toString()) }

    private fun loggedIn() = com.dk.assistant.backend.BackendSession.google(this)
    private fun backendReady() = com.dk.assistant.backend.BackendConfig.ready()
    private fun owner() = com.dk.assistant.backend.Plan.level(this) == com.dk.assistant.backend.Plan.Level.OWNER
    private fun hasKey() = Prefs.oneKey(this).isNotBlank() || Prefs.liveGeminiKeys(this).isNotEmpty()
    private fun needKey() = OnboardingRules.askKey(hasKey(), owner())

    // ------------------------------------------------------------------ पेज
    private fun show() {
        GuideVoice.stop(); voiceState(false)
        body.removeAllViews(); nameField = null; phoneField = null; aboutField = null; keyField = null; keyStatus = null
        permSwitches.clear(); permSummary = null
        var nextText = "आगे →"
        var laterText: String? = null
        when (page) {
            0 -> pageWelcome()
            OnboardingRules.LOGIN -> {
                pageLogin()
                if (!OnboardingRules.loginDone(loggedIn(), backendReady())) nextText = "Google से लॉगिन करें"
                if (loginFailed && !loggedIn()) laterText = "बिना लॉगिन आगे (बाद में सेटिंग्स → लाइसेंस की)"
            }
            OnboardingRules.DETAILS -> pageDetails()
            OnboardingRules.PERMS -> { pagePerms(); laterText = "बाकी बाद में (सेटिंग्स → परमिशन)" }
            OnboardingRules.KEY -> {
                pageKey()
                if (needKey()) { nextText = "key सेव करके आगे"; laterText = "बाद में डालें (अभी DK सर्वर से चलेगा)" }
            }
            else -> { pageGuide(); nextText = "DK में चलें" }
        }
        btnNext.text = nextText
        btnLater.text = laterText.orEmpty()
        btnLater.visibility = if (laterText == null) View.GONE else View.VISIBLE
        stepLabel.text = "कदम ${page + 1} / ${OnboardingRules.PAGES}"
        dots.text = (0 until OnboardingRules.PAGES).joinToString("  ") { if (it == page) "●" else "○" }
        dots.contentDescription = "पेज नंबर ${page + 1} / ${OnboardingRules.PAGES}"
    }

    private fun pageWelcome() {
        val name = Prefs.assistantName(this)
        title("नमस्ते, मैं $name")
        text(AssistantBrand.TAGLINE)
        card("मुझसे बोलकर या लिखकर बात करें — सवाल पूछें, फ़ोन के काम कराएँ, कहानी लिखवाएँ या वेबसाइट बनवाएँ।")
        card("अगले कुछ कदम: Google लॉगिन → आपकी जानकारी → इजाज़तें → API key → DK कैसे चलाएँ।")
        speakerTip()
    }

    private fun pageLogin() {
        title("Google से लॉगिन")
        text("इससे आपकी पहचान और प्लान चालू होता है, और आपकी key न चले तो DK सर्वर तुरंत जवाब देता है। पासवर्ड DK कभी नहीं देखता।")
        when {
            loggedIn() -> card("✓ Google से जुड़े: " + com.dk.assistant.backend.BackendSession.email(this))
            !backendReady() -> card("इस build में लॉगिन बंद है — सीधे आगे बढ़ें।")
            // 18 नवंबर 2026: पहले फ़ोन के सारे Google खाते (popup) - जिससे चाहें. नाम अपने-आप अगले कदम में आ जाता है
            else -> {
                card("नीचे वाला बटन दबाएँ और अपना Google खाता चुनें। नाम अपने-आप अगले कदम में आ जाएगा (BackendSession.displayName), बदल भी सकते हैं।")
                if (loginFailed) action("फिर से कोशिश करें") { googleLogin() }
            }
        }
    }

    private fun pageDetails() {
        title("आपकी जानकारी")
        text("सब सिर्फ़ इसी फ़ोन में रहता है। बाद में सेटिंग्स → प्रोफ़ाइल में बदल सकते हैं।")
        nameField = input("आपका नाम (ज़रूरी)", Prefs.userName(this).ifBlank { com.dk.assistant.backend.BackendSession.displayName(this) },
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        // 15 नवंबर 2026 (मालिक): "बॉस / सर" एक टैप में - power बटन / Hey DK पर DK यही नाम लेकर बोलेगा ("जी बॉस")
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("बॉस", "सर", "मैडम").forEach { n ->
            chips.addView(chip(n) { nameField?.setText(n); nameField?.setSelection(n.length) },
                LinearLayout.LayoutParams(0, (42 * dp).toInt(), 1f).apply { marginEnd = (8 * dp).toInt() })
        }
        body.addView(chips, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (8 * dp).toInt() })
        text("Power बटन / \"हेलो DK\" पर DK इसी नाम से जवाब देगा - जैसे नाम \"बॉस\" = \"जी बॉस\", अभिवादन में \"हेलो बॉस\"।")
        phoneField = input("मोबाइल नंबर (चाहें तो)", Prefs.str(this, OwnerProfile.PHONE, ""), InputType.TYPE_CLASS_PHONE)
        aboutField = input("अपने बारे में - शहर, काम, जन्मदिन (चाहें तो)", Prefs.str(this, OwnerProfile.EXTRA, ""),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
    }

    private fun saveDetails(): Boolean {
        val n = nameField?.text?.toString()?.trim().orEmpty()
        if (n.isEmpty()) { toast("पहले अपना नाम लिखें (या बॉस / सर / मैडम चुनें)"); nameField?.requestFocus(); return false }
        val ph = phoneField?.text?.toString()?.trim().orEmpty()
        val about = aboutField?.text?.toString()?.trim().orEmpty()
        Prefs.edit(this) {
            putString("user_name", n)
            putString(OwnerProfile.PHONE, ph)
            putString(OwnerProfile.EXTRA, about)
        }
        return true
    }

    private fun pagePerms() {
        title("ज़रूरी इजाज़तें")
        text("हर इजाज़त अलग से चालू करें, या \"सब चालू करें\" दबाएँ - एक के बाद एक सब खुलती जाएँगी, आप बस \"Allow\" दबाते जाएँ। सेटिंग वाला पन्ना खुले तो वहाँ DK चालू करके वापस आएँ, अगली अपने-आप खुलेगी।")
        permSummary = text("")
        action("सब चालू करें") { startAll() }
        perms.forEachIndexed { i, p -> permRow(i, p) }
        refreshPerms()
    }

    private fun permRow(i: Int, p: OnboardPerm) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Clay.card(this@OnboardingActivity)
            val pd = (14 * dp).toInt(); setPadding(pd, (12 * dp).toInt(), pd, (12 * dp).toInt())
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = p.title; textSize = 15f; setTextColor(k.text); setTypeface(typeface, Typeface.BOLD) })
        col.addView(TextView(this).apply { text = p.why; textSize = 12.5f; setTextColor(k.gray); setPadding(0, (3 * dp).toInt(), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = SwitchCompat(this).apply { contentDescription = p.title }
        Clay.switchCompat(sw)
        row.addView(sw)
        row.setOnClickListener { if (!p.granted(this)) { allMode = false; ask(i) } }
        permSwitches[p.id] = sw
        body.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * dp).toInt() })
    }

    /** स्विच = असली हालत (मिली / नहीं). बंद को चालू करना = माँगो; मिली हुई को बंद करना फ़ोन की सेटिंग से ही */
    private fun refreshPerms() {
        if (permSwitches.isEmpty()) return
        var on = 0
        perms.forEachIndexed { i, p ->
            val sw = permSwitches[p.id] ?: return@forEachIndexed
            val g = try { p.granted(this) } catch (e: Exception) { DKLog.caught("Onboarding.granted", e); false }
            if (g) on++
            sw.setOnCheckedChangeListener(null)
            sw.isChecked = g
            sw.setOnCheckedChangeListener { b, checked ->
                if (checked && !p.granted(this)) { b.isChecked = false; allMode = false; ask(i) }
                else if (!checked && p.granted(this)) { b.isChecked = true; toast("बंद करना हो तो फ़ोन की सेटिंग → ऐप्स → DK से") }
            }
        }
        permSummary?.text = "$on / ${perms.size} चालू" + if (on == perms.size) " — सब हो गया ✓" else ""
    }

    private fun startAll() {
        allMode = true; tried.clear()
        askNext()
    }

    private fun askNext() {
        if (!allMode || isFinishing || isDestroyed || page != OnboardingRules.PERMS) return
        val granted = perms.map { p -> try { p.granted(this) } catch (e: Exception) { DKLog.caught("Onboarding.granted", e); false } }
        val i = OnboardingRules.nextAsk(granted, tried)
        if (i == null) {
            allMode = false; refreshPerms()
            toast(if (granted.all { it }) "✓ सारी इजाज़तें चालू" else "हो गया - जो रह गईं, उन्हें अलग से चालू कर सकते हैं")
            return
        }
        tried.add(i)
        ask(i)
    }

    private fun ask(i: Int) {
        val p = perms.getOrNull(i) ?: return
        try {
            if (p.runtime.isNotEmpty()) ActivityCompat.requestPermissions(this, p.runtime, RC_PERM_BASE + i)
            else p.open?.let { waitingSettings = true; it(this) }
        } catch (e: Exception) {
            DKLog.caught("Onboarding.ask", e); waitingSettings = false
            if (allMode) body.postDelayed({ askNext() }, NEXT_GAP_MS)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPerms()
        if (allMode && requestCode >= RC_PERM_BASE) body.postDelayed({ askNext() }, NEXT_GAP_MS)
    }

    private fun pageKey() {
        title("API key")
        when {
            owner() -> { card("✓ मालिक: DK सर्वर की keys से चलता है - यहाँ कुछ नहीं डालना।"); return }
            hasKey() -> { card("✓ Gemini key पहले से डली है। बदलनी हो तो सेटिंग्स → AI दिमाग।"); return }
        }
        text("एक मुफ़्त Gemini key - इसी से चैट, आवाज़, खोज और फ़ोन के सारे काम। चैट पहले आपकी key से होगी; उसकी limit खत्म हो तो DK सर्वर तुरंत जवाब देगा।")
        action("मुफ़्त key बनाएँ (Google AI Studio)") { com.dk.assistant.Setup.openUrl(this, KEY_URL) }
        keyField = input("Gemini API key (AIza…)", "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        keyStatus = text("")
        // 18 नवंबर 2026 (मालिक): अलग-अलग keys वाले हिस्से सिर्फ़ प्रीमियम / मालिक - वे सेटिंग्स में ही
        if (com.dk.assistant.backend.Plan.separateKeys(this)) action("अलग-अलग keys डालें (सेटिंग्स → AI दिमाग)") {
            startActivity(Intent(this, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "brain")
                .putExtra(com.dk.assistant.SettingsActivity.EXTRA_FOCUS_KEY, true))
        }
    }

    /** key की असली जाँच (Gemini से मॉडल सूची). गलत key = रुको; नेट न हो = फिर भी सेव (बाद में अपने-आप चलेगी) */
    private fun checkAndSaveKey() {
        val key = keyField?.text?.toString()?.trim().orEmpty()
        if (!OnboardingRules.geminiKeyLooksOk(key)) {
            keyStatus?.text = if (ApiScopes.detect(key).let { it != null && it != "gemini" }) "✗ यह Gemini की key नहीं लगती — यहाँ सिर्फ़ Gemini key (AIza…) चलेगी"
                else "✗ key पूरी नहीं लगती — AIza से शुरू होने वाली पूरी key पेस्ट करें"
            return
        }
        busy = true; keyStatus?.text = "जाँच रहा हूँ…"; btnNext.isEnabled = false
        Thread {
            val bad = try {
                val gem = com.dk.assistant.Providers.byId("gemini")
                if (gem != null) kotlinx.coroutines.runBlocking { com.dk.assistant.ModelLister.fetch(gem, key, gem.baseUrl) }
                null
            } catch (e: com.dk.assistant.AiException) { if (e.code == 400 || e.code == 401 || e.code == 403) e.code else null }
            catch (e: Exception) { DKLog.caught("Onboarding.keyCheck", e); null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                busy = false; btnNext.isEnabled = true
                if (bad != null) { keyStatus?.text = "✗ Google ने यह key नहीं मानी ($bad) — दोबारा कॉपी करके पेस्ट करें"; return@runOnUiThread }
                Prefs.edit(this) { putString(ApiScopes.ONE_KEY, key); putBoolean(ApiScopes.ONE_KEY_ON, true) }
                toast("✓ key सेव - अब DK इसी key से चलेगा")
                go()
            }
        }.apply { isDaemon = true }.start()
    }

    private fun pageGuide() {
        title("DK कैसे चलाएँ")
        listOf(
            "1. बोलें: बीच वाले गोले (ओर्ब) को दबाएँ या \"हेलो DK\" कहें — फिर जो चाहें बोलें।",
            "2. ऐसे बोलकर देखें: \"माँ को कॉल करो\" • \"WhatsApp पर राहुल को मैसेज भेजो\" • \"कल सुबह 7 बजे का अलार्म लगाओ\" • \"मेरी दुकान की वेबसाइट बनाओ\"",
            "3. लिखकर: चैट खोलें और सवाल लिखें — जवाब पहले आपकी key से, न चले तो DK सर्वर से तुरंत।",
            "4. Instagram / Facebook / WhatsApp पर पोस्ट या मैसेज भेजने, भुगतान या डिलीट से पहले DK आपसे \"हाँ\" पूछेगा।",
            "5. सेटिंग्स: आवाज़, थीम, ओर्ब का आकार, इजाज़तें और keys — सब ऊपर कोने वाले बटन से।",
            "6. निजता: सेटिंग्स → ऐप के बारे में → निजता — आपका डेटा कहाँ जाता है, पूरा ऐप के अंदर ही।",
        ).forEach { card(it) }
        speakerTip()
    }

    private fun speakerTip() = text("ऊपर स्पीकर दबाएँ — DK हर कदम बोलकर बताएगा।")

    private fun finishOnboarding() {
        saveStep()
        markDone(this)
        Prefs.edit(this) { remove(STEP_KEY) }
        // 14 दिसंबर 2026 (मालिक: "सब सेटअप करने के बाद अपने-आप डाउनलोड"): ऑफ़लाइन आवाज़ + सुनने वाला मॉडल, नोटिफ़िकेशन में प्रतिशत
        com.dk.assistant.plus.models.AutoVoiceModels.start(this)
        GuideVoice.stop()
        CalibrationActivity.maybeShow(this)   // 13 दिसंबर 2026: परिचय के बाद एक बार फ़ोन कैलिब्रेशन
        finish()
    }

    // ---- Google लॉगिन - Settings → लाइसेंस की वाला ही तरीका
    private fun bg(work: () -> Unit) = Thread { try { work() } catch (e: Exception) { loginFail(com.dk.assistant.connect.GoogleAuth.explain(e)) } }.start()
    private fun ui(msg: String, then: () -> Unit = {}) = runOnUiThread {
        if (isFinishing || isDestroyed) return@runOnUiThread
        toast(msg); then()
    }
    private fun loginFail(msg: String) = ui(msg) { loginFailed = true; if (page == OnboardingRules.LOGIN) show() }

    /** 18 नवंबर 2026: पहले फ़ोन के सारे Google खाते (popup) - जिससे चाहें */
    private fun googleLogin() {
        @Suppress("DEPRECATION")
        try { startActivityForResult(com.dk.assistant.connect.GoogleAuth.chooseAccountIntent(), RC_PICK) } catch (e: Exception) { googleLoginAs(null) }
    }

    private fun googleLoginAs(account: String?) = bg {
        when (val r = com.dk.assistant.connect.GoogleAuth.tokenBlocking(this, com.dk.assistant.backend.BackendSession.GOOGLE_SCOPES, account)) {
            is com.dk.assistant.connect.GoogleAuth.Res.Token -> finishGoogle(r.value)
            is com.dk.assistant.connect.GoogleAuth.Res.NeedsUi -> runOnUiThread {
                val pi = r.intent ?: return@runOnUiThread loginFail("Google की स्क्रीन नहीं खुली")
                @Suppress("DEPRECATION")
                try { startIntentSenderForResult(pi.intentSender, RC_GOOGLE, null, 0, 0, 0) } catch (e: Exception) { loginFail(com.dk.assistant.connect.GoogleAuth.explain(e)) }
            }
            is com.dk.assistant.connect.GoogleAuth.Res.Fail -> loginFail(r.message)
        }
    }

    private fun finishGoogle(token: String) = bg {
        com.dk.assistant.backend.BackendSession.signInGoogle(this, token)
        try { com.dk.assistant.backend.BackendApi.status(this) } catch (e: Exception) { DKLog.caught("Onboarding.status", e) }
        val boss = com.dk.assistant.backend.BackendSession.owner(this)
        ui("✓ Google से लॉगिन हुआ") {
            if (boss) com.dk.assistant.backend.WelcomeBoss.show(this)
            loginFailed = false
            if (page == OnboardingRules.LOGIN) go() else show()   // लॉगिन होते ही अगला कदम (आपकी जानकारी, नाम पहले से भरा)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RC_PICK) {
            com.dk.assistant.connect.GoogleAuth.pickedAccount(data)?.let { googleLoginAs(it) } ?: loginFail("कोई खाता नहीं चुना")
            return
        }
        if (requestCode != RC_GOOGLE) return
        try {
            val t = com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data).accessToken
            if (!t.isNullOrBlank()) finishGoogle(t) else loginFail("Google ने इजाज़त नहीं दी")
        } catch (e: Exception) { loginFail(com.dk.assistant.connect.GoogleAuth.explain(e)) }
    }

    // ------------------------------------------------------------------ DK वाले (Clay) टुकड़े - Settings जैसे ही
    private fun title(t: String) = body.addView(TextView(this).apply {
        text = t; textSize = 26f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text); gravity = Gravity.CENTER
        setPadding(0, (24 * dp).toInt(), 0, (8 * dp).toInt())
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

    private fun text(t: String): TextView {
        val v = TextView(this).apply {
            text = t; textSize = 15f; setTextColor(k.sub); gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, 0); setLineSpacing(0f, 1.15f)
        }
        body.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return v
    }

    private fun card(t: String) = body.addView(TextView(this).apply {
        text = t; textSize = 15f; setTextColor(k.text); setLineSpacing(0f, 1.12f)
        background = Clay.card(this@OnboardingActivity)
        val p = (16 * dp).toInt(); setPadding(p, p, p, p)
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * dp).toInt() })

    private fun chip(t: String, onClick: (View) -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 14f; setTextColor(k.text)
        background = Clay.chip(this@OnboardingActivity, 20f, 4f); stateListAnimator = null
        minHeight = 0; minimumHeight = 0; setOnClickListener(onClick)
    }

    private fun action(t: String, onClick: (View) -> Unit) = body.addView(chip(t, onClick).apply { textSize = 15f },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (50 * dp).toInt()).apply { topMargin = (12 * dp).toInt() })

    private fun input(label: String, value: String, type: Int): EditText {
        body.addView(TextView(this).apply {
            text = label; textSize = 13f; setTextColor(k.sub)
            setPadding((4 * dp).toInt(), (14 * dp).toInt(), 0, (4 * dp).toInt())
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val e = EditText(this).apply {
            setText(value); hint = label
            background = Clay.inset(this@OnboardingActivity, 18f, 3f)
            setTextColor(k.text); setHintTextColor(k.hint); textSize = 16f
            inputType = type
            if (type and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) { minLines = 2; gravity = Gravity.TOP or Gravity.START } else isSingleLine = true
            val p = (14 * dp).toInt(); setPadding(p, p, p, p)
        }
        body.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return e
    }

    private fun toast(t: String) = com.dk.assistant.UiLang.toast(this, t, android.widget.Toast.LENGTH_LONG).show()

    override fun onDestroy() { GuideVoice.stop(); super.onDestroy() }

    companion object {
        private const val KEY = "onboarded"
        /** 29 नवंबर 2026: सेटअप किस कदम पर था (बीच में बंद = अगली बार वहीं से) */
        const val STEP_KEY = "onboard_step"
        private const val RC_GOOGLE = 42
        private const val RC_PICK = 44
        private const val RC_PERM_BASE = 300
        private const val NEXT_GAP_MS = 450L
        const val KEY_URL = "https://aistudio.google.com/app/apikey"
        const val KEY_ASK = "अब अपनी Gemini API key डालें — DK के सारे काम इसी एक key से चलेंगे"

        fun markDone(c: Context) = Prefs.edit(c) { putBoolean(KEY, true) }

        /** MainActivity से: नया install हो (या सेटअप बीच में छूटा) तो सेटअप खोलो; पुराने उपयोगकर्ता पर हमेशा के लिए "हो गया" */
        fun maybeShow(a: android.app.Activity) {
            try {
                val onboarded = Prefs.onboarded(a)
                if (onboarded) return
                val info = a.packageManager.getPackageInfo(a.packageName, 0)
                val fresh = info.firstInstallTime == info.lastUpdateTime
                val hasName = Prefs.userName(a).isNotBlank()
                val inProgress = Prefs.str(a, STEP_KEY, "").isNotBlank()
                if (OnboardingRules.shouldShow(onboarded, fresh, hasName, inProgress)) a.startActivity(Intent(a, OnboardingActivity::class.java))
                else { markDone(a); com.dk.assistant.plus.models.AutoVoiceModels.start(a) }   // पुराना उपयोगकर्ता (अपडेट) - मॉडल भी
            } catch (e: Exception) { DKLog.caught("Onboarding.maybeShow", e) }
        }
    }
}
