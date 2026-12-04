package com.dk.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.content.ContentValues
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Story Writer Agent ki apni screen (text; 14 नवंबर 2026 से हर भाग के नीचे "इस भाग की आवाज़ बनाएँ" बटन - अपने-आप नहीं).
 * Vishay + lambai (10-30 min) -> "कहानी लिखो" -> kahani bhaag-dar-bhaag (Part 3 of 9) neeche aati hai.
 * Copy (poori / yeh bhaag), Save (phone: Download/DK Stories), galti par "यह भाग फिर से लिखो".
 * Kaam StorySession me chalta hai - screen band karke wapas aao to bhi kahani wahin milegi.
 */
class StoryWriterActivity : AppCompatActivity() {
    /** 23 नवंबर 2026 (मालिक): टैबलेट पर पूरा UI स्क्रीन के अनुपात में बड़ा; फ़ोन पर कुछ नहीं बदलता ([UiFit.tablet]) */
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    private lateinit var scroll: ScrollView
    private lateinit var sub: TextView
    private lateinit var edtTopic: EditText
    private lateinit var btnWrite: Button
    private lateinit var lengthRow: LinearLayout
    private lateinit var status: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var txtStatus: TextView
    /** v3.5+: "🎤 DK लाइव से मिला काम" पट्टी */
    private lateinit var liveCard: LinearLayout
    private lateinit var liveNote: TextView
    private lateinit var btnRetry: Button
    private lateinit var titleView: TextView
    private lateinit var partsBox: LinearLayout
    private lateinit var actions: LinearLayout
    private var minutes = 10
    // 2 दिसंबर 2026 (मालिक: "कस्टम मिनट / किरदार, रेफरेंस कहानी, आवाज़ Gemini या ऑफ़लाइन"): कस्टम लंबाई, किरदार, रेफरेंस
    private var customMin = false
    private var chars: Int? = null
    private var customChars = false
    private lateinit var edtMinutes: EditText
    private lateinit var charRow: LinearLayout
    private lateinit var edtChars: EditText
    private lateinit var edtRef: EditText
    private var shown = 0
    /** 3 दिसंबर 2026 दोपहर: स्क्रीन पर दिखे भागों का text - जाँच/सुधार से भाग बदले तो दोबारा बने (पहले पुराना ही दिखता रहता) */
    private val shownTexts = mutableListOf<String>()
    private var rebuilding = false
    /** हर भाग का "दोबारा जाँचो" बटन (हरा/लाल, लाल = "दोबारा लिखो"), लाल का छोटा सार, पूरा नतीजा */
    private val partAudit = HashMap<Int, Triple<Button, TextView, TextView>>()
    private lateinit var auditCard: LinearLayout
    private lateinit var btnAudit: Button
    private lateinit var auditText: TextView
    private lateinit var auditBrief: TextView
    // 2 दिसंबर 2026 (मालिक की पटकथा-नियमावली): कहानी का प्रकार + सबसे ऊपर पात्र-परिचय
    private var genre = ""
    private lateinit var genreRow: LinearLayout
    /** 2 दिसंबर 2026 रात: कहानी की शैली - एक या कई (3 तक) मिलाकर */
    private val styles = mutableListOf<StoryStyle>()
    private lateinit var styleRow: LinearLayout
    private lateinit var castView: TextView
    // 3 दिसंबर 2026 (मालिक: "फ़ॉर्म में भाषा/लंबाई/प्रकार/टोन/अंत/अनुपात/जगह/ट्विस्ट/हुक/भाव-संकेत + हर समूह में कस्टम, डिज़ाइन वही"):
    // सारी settings एक object में ([StoryOptions]) - सेव रहती हैं, "फ़ॉर्म रीसेट" = default
    private var opts = StoryOptions()
    private val repaint = mutableListOf<() -> Unit>()
    private lateinit var edtGenre: EditText
    private var boxLang: EditText? = null
    private var boxTone: EditText? = null
    private var boxEnding: EditText? = null
    private var boxRatio: EditText? = null
    private var boxSetting: EditText? = null
    private var boxTwist: EditText? = null
    // 2 दिसंबर 2026 (मालिक: "कहानी ख़त्म होने पर DK डायरेक्टर बटन"): सीन/किरदार/म्यूज़िक/साउंड/बैकग्राउंड/ट्रांज़िशन + डाउनलोड लिंक
    private lateinit var directorCard: LinearLayout
    private lateinit var btnDirector: Button
    private lateinit var directorStatus: TextView
    private lateinit var directorText: TextView
    private lateinit var directorActions: LinearLayout
    // 2 दिसंबर 2026 रात (मालिक: "डायरेक्टर के नीचे DK थंबनेल डिज़ाइनर - रेफरेंस फ़ोटो दूँ तो वैसा, नहीं तो कहानी से प्रॉम्प्ट")
    private lateinit var thumbCard: LinearLayout
    private lateinit var edtThumbStory: EditText
    private lateinit var btnThumbOpen: Button
    private lateinit var thumbPanel: LinearLayout
    private lateinit var thumbPreview: android.widget.ImageView
    private lateinit var btnThumbPick: Button
    private lateinit var btnThumbClear: Button
    private lateinit var btnThumbMake: Button
    private lateinit var thumbStatus: TextView
    private lateinit var thumbText: TextView
    private lateinit var thumbActions: LinearLayout
    private val pickThumb = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val b = withContext(Dispatchers.IO) { loadRef(uri) }
            if (b == null) { toast("फ़ोटो नहीं खुली — कोई और फ़ोटो चुनें"); return@launch }
            StoryThumbSession.ref = b; toast("रेफरेंस थंबनेल लग गया"); render()
        }
    }
    private val dp get() = resources.displayMetrics.density

    // Android 9 ya purana: user khud jagah chune (bina permission)
    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { it.write(StorySession.fullText().toByteArray()) }
            toast("कहानी सेव हो गई")
        } catch (e: Exception) { DKLog.d("Story: सेव गलती ${e.javaClass.simpleName}: ${e.message?.take(160)}"); toast("कहानी सेव नहीं हुई, फिर से कोशिश करें") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        opts = StoryOptions.fromJson(getSharedPreferences(StoryOpt.PREFS, MODE_PRIVATE).getString(StoryOpt.PREF_KEY, null))
        // कोई कहानी चल रही/लिखी हो = उसी की लंबाई/किरदार (पहले जैसा); नहीं = पिछली बार का सेव किया फ़ॉर्म
        val fresh = StorySession.total == 0
        minutes = if (fresh) opts.minutes else StorySession.minutes
        if (minutes != opts.minutes) opts = opts.copy(length = "", minutes = minutes)
        customMin = opts.length == StoryOpt.CUSTOM || (opts.length.isEmpty() && minutes !in StoryPlan.LENGTHS)
        chars = if (fresh) opts.chars else StorySession.chars; customChars = chars != null && chars !in CHAR_PILLS
        val root = FrameLayout(this).apply { setBackgroundColor(getColor(R.color.bg)) }
        root.addView(AuroraView(this), FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (14 * dp).toInt(); setPadding(p, p, p, p) }
        root.addView(col, FrameLayout.LayoutParams(-1, -1))

        // upar: wapas + naam
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_back); setBackgroundResource(R.drawable.glass_circle)
            val p = (12 * dp).toInt(); setPadding(p, p, p, p); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            contentDescription = "वापस"
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams((46 * dp).toInt(), (46 * dp).toInt()))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((12 * dp).toInt(), 0, 0, 0) }
        titles.addView(TextView(this).apply { text = "स्टोरी राइटर एजेंट"; textSize = 20f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt()) })
        sub = TextView(this).apply { textSize = 12f; setTextColor(0x99FFFFFF.toInt()); maxLines = 2 }
        // 2 दिसंबर 2026 (मालिक: "ऊपर मॉडल चुनने का ऑप्शन"): मॉडल वाली लाइन दबाओ = ताज़ा सूची से चुनो
        sub.setOnClickListener { pickModel() }
        titles.addView(sub)
        top.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(top)

        scroll = ScrollView(this).apply { isFillViewport = true }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (8 * dp).toInt(), 0, (16 * dp).toInt()) }
        scroll.addView(body)
        col.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = (10 * dp).toInt() })

        // v3.5+: DK लाइव ने काम दिया हो तो सबसे ऊपर साफ़ दिखे (क्या कहा गया, कब)
        liveCard = card(body).apply { visibility = View.GONE }
        liveNote = TextView(this).apply { textSize = 14f; setTextColor(0xFF9FD3FF.toInt()); setLineSpacing(0f, 1.2f) }
        liveCard.addView(liveNote)

        // vishay + lambai + button
        val form = card(body)
        form.addView(label("किस बारे में कहानी लिखूँ?"))
        edtTopic = EditText(this).apply {
            setText(StorySession.topic)
            hint = "जैसे: बूढ़े पिता और शहर गए बेटे की कहानी (खाली छोड़ें तो एजेंट खुद विषय चुनेगा)"
            setBackgroundResource(R.drawable.glass_input)
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x66FFFFFF); textSize = 15f
            val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3; maxLines = 8; gravity = Gravity.TOP or Gravity.START
        }
        form.addView(edtTopic, LinearLayout.LayoutParams(-1, -2))
        boxLang = optRow(form, "भाषा", StoryOpt.LANGS.map { it.id to it.label }, { opts.language }, { opts = opts.copy(language = it) },
            "अपनी भाषा लिखें (जैसे: अवधी मिक्स, या Hinglish)", opts.languageCustom)
        genre = if (fresh) opts.genre else StorySession.genre
        if (!fresh && opts.genre == StoryOpt.CUSTOM && opts.genreCustom.trim() == genre.trim() && genre.isNotBlank()) genre = StoryOpt.CUSTOM
        form.addView(label("कहानी का प्रकार (अपने-आप = शीर्षक/विषय से खुद समझेगा)"))
        genreRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        (listOf("") + StoryCraft.GENRES + StoryOpt.GENRES_EXTRA).forEach { g ->
            genreRow.addView(pill(g.ifBlank { "अपने-आप" }) { genre = g; paintGenres() }.apply { tag = g },
                LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        }
        genreRow.addView(pill("कस्टम") { genre = StoryOpt.CUSTOM; paintGenres(); edtGenre.requestFocus() }.apply { tag = StoryOpt.CUSTOM },
            LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        form.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(genreRow) })
        edtGenre = textBox("अपना प्रकार लिखें (जैसे: पौराणिक, खेल, सैनिक की कहानी)", opts.genreCustom)
        form.addView(edtGenre, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
        paintGenres()
        boxTone = optRow(form, "टोन", listOf("" to "अपने-आप") + StoryOpt.TONES.map { it.id to it.label }, { opts.tone }, { opts = opts.copy(tone = it) },
            "अपना टोन लिखें (जैसे: हल्का-फुल्का पर गहरा)", opts.toneCustom)
        styles.clear(); styles.addAll(if (fresh) opts.styles else StorySession.styles)
        form.addView(label("कहानी की शैली (अपने-आप = विषय/शीर्षक से खुद चुनेगा; या 3 तक मिलाकर)"))
        styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        // 3 दिसंबर 2026 दोपहर (मालिक: "स्टोरी स्टाइल में 'अपने-आप' - पहले से चुना रहे"): कोई शैली नहीं = अपने-आप
        styleRow.addView(pill("अपने-आप") { styles.clear(); paintStyles() }.apply { tag = AUTO_STYLE },
            LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        StoryStyle.values().forEach { st ->
            styleRow.addView(pill(st.hi) {
                if (st in styles) styles.remove(st)
                else if (styles.size < StoryStyle.MAX) styles.add(st)
                else toast("ज़्यादा से ज़्यादा ${StoryStyle.MAX} शैलियाँ मिला सकते हैं")
                paintStyles()
            }.apply { tag = st }, LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        }
        form.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(styleRow) })
        paintStyles()
        form.addView(label("कहानी कितनी लंबी हो?"))
        lengthRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        // 3 दिसंबर 2026: हर पिल के नीचे लगभग समय/शब्द; बहुत छोटी…लंबी पहले, फिर 10-30 मिनट, फिर एपिक, फिर कस्टम
        val lenPill = { t: String, under: String, tg: Any, click: () -> Unit ->
            lengthRow.addView(pill2(t, under) { click() }.apply { tag = tg }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = (8 * dp).toInt() })
        }
        StoryOpt.LENS.forEach { l -> lenPill(l.label, l.sub, l.id) { minutes = l.minutes; opts = opts.copy(length = l.id); customMin = false; paintLengths() } }
        StoryPlan.LENGTHS.forEach { m ->
            lenPill("$m मिनट", "~${StoryPlan.words(m)} शब्द", m) { minutes = m; opts = opts.copy(length = ""); customMin = false; paintLengths() }
        }
        StoryOpt.EPIC_LEN.let { l -> lenPill(l.label, l.sub, l.id) { minutes = l.minutes; opts = opts.copy(length = l.id); customMin = false; paintLengths() } }
        lenPill("कस्टम", "मिनट या शब्द", CUSTOM) { customMin = true; opts = opts.copy(length = StoryOpt.CUSTOM); paintLengths(); edtMinutes.requestFocus() }
        form.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(lengthRow) })
        edtMinutes = numberBox("कितने मिनट या शब्द? (जैसे 5, या 500 शब्द)", if (customMin) opts.lengthCustom.ifBlank { minutes.toString() } else "").apply {
            inputType = InputType.TYPE_CLASS_TEXT
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) { writeLabel() }
            })
        }
        form.addView(edtMinutes, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
        form.addView(label("कितने किरदार?"))
        charRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        charRow.addView(pill("अपने-आप") { chars = null; customChars = false; paintChars() }.apply { tag = 0 },
            LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        CHAR_PILLS.forEach { n ->
            charRow.addView(pill("$n") { chars = n; customChars = false; paintChars() }.apply { tag = n },
                LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        }
        charRow.addView(pill("कस्टम") { customChars = true; paintChars(); edtChars.requestFocus() }.apply { tag = CUSTOM },
            LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        form.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(charRow) })
        edtChars = numberBox("कितने किरदार? (1 से 15)", if (customChars) chars.toString() else "")
        form.addView(edtChars, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
        boxEnding = optRow(form, "कहानी का अंत कैसा हो? (शुरू से उसी की तैयारी)", listOf("" to "अपने-आप") + StoryOpt.ENDINGS.map { it.id to it.label }, { opts.ending },
            { opts = opts.copy(ending = it) }, "अपना अंत लिखें (जैसे: माँ-बेटे का मिलन स्टेशन पर)", opts.endingCustom)
        boxRatio = optRow(form, "डायलॉग / नरेशन अनुपात", StoryOpt.RATIOS, { opts.ratio }, { opts = opts.copy(ratio = it) },
            "अपना अनुपात लिखें (जैसे 75/25)", opts.ratioCustom)
        boxSetting = optRow(form, "जगह", listOf("" to "अपने-आप") + StoryOpt.SETTINGS.map { it.id to it.label }, { opts.setting }, { opts = opts.copy(setting = it) },
            "अपनी जगह लिखें (जैसे: बनारस के घाट)", opts.settingCustom)
        boxTwist = optRow(form, "ट्विस्ट कितना?", listOf("" to "अपने-आप") + StoryOpt.TWISTS.map { it.id to it.label }, { opts.twist }, { opts = opts.copy(twist = it) },
            "अपना ट्विस्ट लिखें (जैसे: आख़िर में पता चले कि चिट्ठी माँ ने लिखी थी)", opts.twistCustom)
        optRow(form, "शुरुआत में हुक", listOf("on" to "ON", "off" to "OFF"), { if (opts.hook) "on" else "off" }, { opts = opts.copy(hook = it == "on") }, null, "")
        // 3 दिसंबर 2026 दोपहर (मालिक: "emotion cue ONLY where the voice artist needs it, NOT before every line"): default = ज़रूरत पर
        optRow(form, "डायलॉग में (भाव) संकेत", listOf("need" to "ज़रूरत पर", "every" to "हर डायलॉग में", "off" to "OFF"),
            { if (!opts.emotionCue) "off" else if (opts.cueEvery) "every" else "need" }, { opts = opts.copy(emotionCue = it != "off", cueEvery = it == "every") }, null, "")
        // 3 दिसंबर 2026, 1 बजे (मालिक: "सीख अलग से लिखकर न बताई जाए, दृश्य या संवाद से अपने आप निकले"): default OFF
        optRow(form, "आख़िर में अलग सीख (Moral:)", listOf("off" to "OFF (सीख कहानी से)", "on" to "ON"), { if (opts.moralLine) "on" else "off" }, { opts = opts.copy(moralLine = it == "on") }, null, "")
        form.addView(label("रेफरेंस कहानी (चाहें तो) — इसी तरह की, पर बिल्कुल नई कहानी बनेगी, मैच नहीं करेगी"))
        edtRef = EditText(this).apply {
            setText(StorySession.reference)
            hint = "यहाँ कोई कहानी चिपकाएँ — उसका अंदाज़ लिया जाएगा; नाम, डायलॉग, ट्विस्ट, क्लाइमेक्स सब नया"
            setBackgroundResource(R.drawable.glass_input)
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x66FFFFFF); textSize = 14f
            val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2; maxLines = 6; gravity = Gravity.TOP or Gravity.START
        }
        form.addView(edtRef, LinearLayout.LayoutParams(-1, -2))
        paintChars()
        btnWrite = Button(this).apply {
            isAllCaps = false; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.btn_accent)
            setOnClickListener { onWrite() }
        }
        form.addView(btnWrite, LinearLayout.LayoutParams(-1, (50 * dp).toInt()).apply { topMargin = (16 * dp).toInt() })
        form.addView(pill("फ़ॉर्म रीसेट") { askReset() }, LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { topMargin = (10 * dp).toInt(); gravity = Gravity.END })
        repaint.forEach { it() }

        // haal: loading + "भाग 3 / 9" + galti + retry
        status = card(body).apply { visibility = View.GONE }
        val sRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        progress = ProgressBar(this).apply { isIndeterminate = true }
        sRow.addView(progress, LinearLayout.LayoutParams((26 * dp).toInt(), (26 * dp).toInt()).apply { marginEnd = (12 * dp).toInt() })
        txtStatus = TextView(this).apply { textSize = 14f; setTextColor(0xFFFFFFFF.toInt()) }
        sRow.addView(txtStatus, LinearLayout.LayoutParams(0, -2, 1f))
        status.addView(sRow)
        btnRetry = pill("यह भाग फिर से लिखो") { StorySession.resume(this) }.apply { visibility = View.GONE }
        status.addView(btnRetry, LinearLayout.LayoutParams(-2, (42 * dp).toInt()).apply { topMargin = (10 * dp).toInt() })

        titleView = TextView(this).apply {
            textSize = 20f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER
            setPadding((8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt(), 0); setTextIsSelectable(true); visibility = View.GONE
        }
        body.addView(titleView, LinearLayout.LayoutParams(-1, -2))
        castView = TextView(this).apply {
            textSize = 14.5f; setTextColor(0xF2FFFFFF.toInt()); setLineSpacing(0f, 1.3f); setTextIsSelectable(true)
            setBackgroundResource(R.drawable.glass_card); val p = (16 * dp).toInt(); setPadding(p, p, p, p); visibility = View.GONE
        }
        body.addView(castView, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * dp).toInt() })
        partsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(partsBox, LinearLayout.LayoutParams(-1, -2))

        // poori kahani: copy + save + delete with undo / snackbar
        actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE; setPadding(0, (12 * dp).toInt(), 0, 0) }
        actions.addView(pill("पूरी कहानी कॉपी") { copy(StorySession.fullText(), "पूरी कहानी कॉपी हो गई") }, LinearLayout.LayoutParams(0, (44 * dp).toInt(), 1f).apply { marginEnd = (6 * dp).toInt() })
        actions.addView(pill("सेव करें") { save() }, LinearLayout.LayoutParams(0, (44 * dp).toInt(), 1f).apply { marginEnd = (6 * dp).toInt() })
        actions.addView(pill("डिलीट") {
            UiDialog(this)
                .setTitle("कहानी डिलीट करें?")
                .setMessage("क्या आप वाकई इस कहानी को डिलीट करना चाहते हैं?")
                .setPositiveButton("हाँ, डिलीट करें") { _, _ ->
                    val savedParts = ArrayList(StorySession.parts)
                    val savedTitle = StorySession.title
                    val savedTotal = StorySession.total
                    val savedTopic = StorySession.topic
                    val savedMinutes = StorySession.minutes

                    StorySession.parts.clear()
                    StorySession.title = ""
                    StorySession.total = 0
                    StorySession.error = null
                    shown = 0
                    partsBox.removeAllViews()
                    titleView.visibility = View.GONE
                    status.visibility = View.GONE
                    actions.visibility = View.GONE

                    com.google.android.material.snackbar.Snackbar.make(scroll, "कहानी डिलीट कर दी गई", com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                        .setAction("वापस लाएँ (Undo)") {
                            StorySession.parts.addAll(savedParts)
                            StorySession.title = savedTitle
                            StorySession.total = savedTotal
                            StorySession.topic = savedTopic
                            StorySession.minutes = savedMinutes
                            render()
                            toast("कहानी वापस आ गई")
                        }.show()
                }
                .setNegativeButton("रुको", null)
                .show()
        }, LinearLayout.LayoutParams(0, (44 * dp).toInt(), 1f))
        body.addView(actions, LinearLayout.LayoutParams(-1, -2))
        buildAudit(body)
        buildDirector(body)
        buildThumb(body)

        setContentView(root)
        com.dk.assistant.PlainLook.install(this)   // 14 नवंबर 2026 (मालिक): होम (DKAI) जैसा सपाट रूप, काँच/ग्लासी नहीं
        paintLengths()
        render()
    }

    override fun onResume() {
        super.onResume()
        // v3.102: DK लाइव से शुरू हुई कहानी - विषय और लंबाई भी पन्ने पर दिखे
        if (StorySession.busy) {
            if (edtTopic.text.isEmpty()) edtTopic.setText(StorySession.topic)
            if (minutes != StorySession.minutes) { minutes = StorySession.minutes; opts = opts.copy(length = ""); customMin = minutes !in StoryPlan.LENGTHS }
            paintLengths()
        }
        StorySession.listener = { runOnUiThread { render() } }
        StoryDirectorSession.listener = { runOnUiThread { render() } }
        StoryThumbSession.listener = { runOnUiThread { render() } }
        StoryAuditSession.listener = { runOnUiThread { render() } }; render()
    }
    override fun onPause() { super.onPause(); saveForm(); StorySession.listener = null; StoryDirectorSession.listener = null; StoryThumbSession.listener = null; StoryAuditSession.listener = null }

    private fun onWrite() {
        val s = StorySession
        if (s.busy) { s.stop(); return }
        OneKeyGate.planCheck(this, OneKeyGate.Work.STORY)?.let { toast(it); return }
        OneKeyGate.check(this, OneKeyGate.Work.STORY)?.let { toast(it); OneKeyGate.openSettings(this); return }
        if (StoryAi.fromPrefs(this) == null) {
            toast("पहले सेटिंग्स → AI दिमाग → DK चैट में AI key डालें")
            startActivity(Intent(this, SettingsActivity::class.java).putExtra("section", "brain")); return
        }
        if (customMin) minutes = StoryOpt.parseLength(edtMinutes.text.toString())?.first ?: run { toast("मिनट 1 से 60 के बीच, या शब्द 50 से 8400 के बीच लिखें (जैसे 500 शब्द)"); edtMinutes.requestFocus(); return }
        if (customChars) chars = StoryCraft.chars(edtChars.text.toString()) ?: run { toast("किरदार 1 से 15 के बीच लिखें"); edtChars.requestFocus(); return }
        // 3 दिसंबर 2026: कस्टम चुना पर कुछ लिखा नहीं = पहले लिखवाओ (खाली बात AI को नहीं)
        listOf(genre to edtGenre, opts.language to boxLang, opts.tone to boxTone, opts.ending to boxEnding, opts.ratio to boxRatio, opts.setting to boxSetting, opts.twist to boxTwist)
            .firstOrNull { (sel, box) -> sel == StoryOpt.CUSTOM && box != null && box.text.isBlank() }?.let { (_, box) -> toast("कस्टम चुना है — अपनी बात लिखें"); box?.requestFocus(); return }
        opts = collect(); saveForm(); s.opts = opts
        val genre = opts.genreText()
        val go = { shown = 0; partsBox.removeAllViews(); AgentHandoff.clear(LiveAgentRoute.Agent.STORY)
            s.start(this, edtTopic.text.toString(), minutes, chars, edtRef.text.toString(), genre, styles.toList()) }
        if (s.parts.isNotEmpty()) {
            UiDialog(this).setTitle("नई कहानी लिखें?")
                .setMessage("अभी वाली कहानी स्क्रीन से हट जाएगी। चाहिए तो पहले 'सेव करें' दबाएँ।")
                .setPositiveButton("हाँ, नई लिखो") { _, _ -> go() }.setNegativeButton("रुको", null).show()
        } else go()
    }

    private fun render() {
        val s = StorySession
        sub.text = StoryAi.fromPrefs(this)?.let { "सिर्फ़ text • ${it.label}" + (if (StoryAi.picked(this) == null) " (अपने-आप)" else "") + "  ▾ मॉडल बदलें" }
            ?: "AI key नहीं — सेटिंग्स → AI दिमाग"
        writeLabel()
        // v3.5+: DK लाइव से शुरू हुई कहानी - स्क्रीन पहले से खुली हो तब भी विषय और लंबाई वही दिखे
        if (s.busy) {
            if (edtTopic.text.toString() != s.topic) edtTopic.setText(s.topic)
            if (minutes != s.minutes) {
                minutes = s.minutes; opts = opts.copy(length = ""); customMin = minutes !in StoryPlan.LENGTHS
                if (customMin) edtMinutes.setText(minutes.toString())
                paintLengths()
            }
        }
        val banner = AgentHandoff.banner(LiveAgentRoute.Agent.STORY)
        liveCard.visibility = if (banner != null) View.VISIBLE else View.GONE
        if (banner != null) liveNote.text = banner + if (s.busy) "\nस्टोरी राइटर लिख रहा है ↓" else if (s.done) "\n✓ लिख दी" else ""
        edtTopic.isEnabled = !s.busy; edtRef.isEnabled = !s.busy
        for (i in 0 until lengthRow.childCount) lengthRow.getChildAt(i).isEnabled = !s.busy

        // naye bhaag jodo (pehle wale waise hi rahein)
        if (shown > s.parts.size || (0 until shown).any { shownTexts.getOrNull(it) != s.parts[it] }) { shown = 0; partsBox.removeAllViews(); partAudit.clear(); rebuilding = true }
        while (shown < s.parts.size) { addPart(shown); shown++ }
        rebuilding = false
        titleView.text = s.title
        titleView.visibility = if (s.title.isNotBlank()) View.VISIBLE else View.GONE
        castView.text = "पात्र-परिचय\n" + s.cast
        castView.visibility = if (s.cast.isNotBlank() && s.parts.isNotEmpty()) View.VISIBLE else View.GONE
        for (i in 0 until genreRow.childCount) genreRow.getChildAt(i).isEnabled = !s.busy
        for (i in 0 until styleRow.childCount) styleRow.getChildAt(i).isEnabled = !s.busy

        val next = s.parts.size + 1
        when {
            s.busy -> {
                status.visibility = View.VISIBLE; progress.visibility = View.VISIBLE; btnRetry.visibility = View.GONE
                txtStatus.text = s.phase.ifBlank { "भाग ${minOf(next, s.total)} / ${s.total} लिख रहा हूँ…" } + " (${s.minutes} मिनट की कहानी)"
            }
            s.error != null -> {
                status.visibility = View.VISIBLE; progress.visibility = View.GONE; btnRetry.visibility = View.VISIBLE
                btnRetry.text = if (s.stopped) "भाग $next से आगे लिखो" else "यह भाग फिर से लिखो"
                txtStatus.text = s.error + if (s.parts.isNotEmpty()) "\nपहले के ${s.parts.size} भाग सुरक्षित हैं।" else ""
            }
            s.done -> {
                status.visibility = View.VISIBLE; progress.visibility = View.GONE; btnRetry.visibility = View.GONE
                val w = s.parts.sumOf { StoryPlan.wordCount(it) }
                txtStatus.text = "✓ कहानी पूरी — ${s.total} भाग, लगभग $w शब्द (~${(w + StoryPlan.SPEAK_WPM / 2) / StoryPlan.SPEAK_WPM} मिनट)" +
                    (if (s.qualityNote.isNotBlank()) "\n✓ ${s.qualityNote}" else "")
            }
            else -> status.visibility = View.GONE
        }
        actions.visibility = if (s.parts.isNotEmpty() && !s.busy) View.VISIBLE else View.GONE
        renderAudit()
        renderDirector()
        renderThumb()
    }

    // ================================================================== 3 दिसंबर 2026 दोपहर: "इस पार्ट को जाँचो" / "पूरी कहानी दोबारा जाँचो" (हर बार नई जाँच)
    private fun buildAudit(body: LinearLayout) {
        auditCard = card(body).apply { visibility = View.GONE }
        auditCard.addView(TextView(this).apply {
            text = "कहानी की जाँच"; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
        })
        auditCard.addView(TextView(this).apply {
            text = "शब्द (code से गिने), हर चुना विकल्प, किरदार, शीर्षक का केंद्र, कारण-सुराग, असलियत, सीख और अंत, हुक-ट्विस्ट-क्लाइमेक्स, विलेन, समय-क्रम, वर्तनी, पूर्वी बोली, घिसे वाक्य/लंबे संवाद/नरेशन के ढेर · हरा = कोई गलती नहीं, लाल = \"दोबारा लिखो\" (सिर्फ़ गलत भाग, 3 बार तक)"
            textSize = 12.5f; setTextColor(0xB3FFFFFF.toInt()); setLineSpacing(0f, 1.2f); setPadding(0, (4 * dp).toInt(), 0, 0)
        })
        btnAudit = Button(this).apply {
            isAllCaps = false; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.btn_accent)
            setOnClickListener { StoryAuditSession.tap(this@StoryWriterActivity, -1) }
        }
        auditCard.addView(btnAudit, LinearLayout.LayoutParams(-1, (48 * dp).toInt()).apply { topMargin = (12 * dp).toInt() })
        auditText = TextView(this).apply {
            textSize = 14f; setTextColor(0xF2FFFFFF.toInt()); setLineSpacing(0f, 1.25f); setTextIsSelectable(true)
            setPadding(0, (12 * dp).toInt(), 0, 0); visibility = View.GONE
        }
        auditBrief = briefView()
        auditCard.addView(auditBrief)
        auditCard.addView(auditText)
    }

    /** लाल बटन के नीचे: कौन-सी गलती किस जगह (छोटे में) */
    private fun briefView() = TextView(this).apply {
        textSize = 13f; setTextColor(0xFFFFCDD2.toInt()); setLineSpacing(0f, 1.2f); setPadding(0, (8 * dp).toInt(), 0, 0); visibility = View.GONE
    }

    /** 3 दिसंबर 2026, 1 बजे (मालिक): जाँच के बाद हरा = कोई गलती नहीं, लाल = गलती (नाम "दोबारा लिखो") */
    private fun paintAudit(btn: Button, brief: TextView, which: Int, idle: String) {
        val a = StoryAuditSession
        val l = a.light(which)
        btn.text = when {
            a.running == which -> a.phase.ifBlank { "जाँच रहा हूँ…" } + " (रोकें)"
            l == StoryRecheck.Light.RED -> StoryRecheck.REWRITE
            l == StoryRecheck.Light.GREEN -> "✓ $idle"
            else -> idle
        }
        btn.backgroundTintList = when (l) {
            StoryRecheck.Light.GREEN -> ColorStateList.valueOf(StoryRecheck.GREEN)
            StoryRecheck.Light.RED -> ColorStateList.valueOf(StoryRecheck.RED)
            else -> null
        }
        val b = a.note(which)
        brief.text = b; brief.visibility = if (b.isBlank()) View.GONE else View.VISIBLE
        brief.setTextColor(if (l == StoryRecheck.Light.GREEN) 0xFFC8E6C9.toInt() else 0xFFFFCDD2.toInt())
    }

    private fun renderAudit() {
        val s = StorySession
        val a = StoryAuditSession
        if (!a.busy) a.sync(StoryDirector.key(s.title, s.parts))
        val free = !s.busy && !a.busy
        auditCard.visibility = if (s.done && !s.busy) View.VISIBLE else View.GONE
        paintAudit(btnAudit, auditBrief, -1, StoryRecheck.WHOLE)
        btnAudit.isEnabled = free || a.running == -1
        val whole = a.shown[-1]
        auditText.text = whole.orEmpty(); auditText.visibility = if (whole.isNullOrBlank()) View.GONE else View.VISIBLE
        partAudit.forEach { (i, v) ->
            val (btn, rep, brief) = v
            paintAudit(btn, brief, i, StoryRecheck.CHECK)
            btn.isEnabled = free || a.running == i
            val t = a.shown[i]
            rep.text = t.orEmpty(); rep.visibility = if (t.isNullOrBlank()) View.GONE else View.VISIBLE
        }
    }

    // ================================================================== 2 दिसंबर 2026: DK डायरेक्टर (कहानी पूरी होने के बाद ही)
    private fun buildDirector(body: LinearLayout) {
        directorCard = card(body).apply { visibility = View.GONE }
        directorCard.addView(TextView(this).apply {
            text = "🎬 DK डायरेक्टर"; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
        })
        directorCard.addView(TextView(this).apply {
            text = "डायरेक्टर की तरह पूरा वीडियो प्लान: हर सीन, किरदार कैसे दिखें, एनिमेशन, कैमरा, म्यूज़िक और साउंड इफेक्ट कहाँ-कहाँ, बैकग्राउंड, इफेक्ट, ट्रांज़िशन — और नो-कॉपीराइट डाउनलोड लिंक (YouTube ऑडियो लाइब्रेरी, Pixabay, Freesound…)"
            textSize = 12.5f; setTextColor(0xB3FFFFFF.toInt()); setLineSpacing(0f, 1.2f); setPadding(0, (4 * dp).toInt(), 0, 0)
        })
        btnDirector = Button(this).apply {
            isAllCaps = false; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.btn_accent)
            setOnClickListener { onDirector() }
        }
        directorCard.addView(btnDirector, LinearLayout.LayoutParams(-1, (48 * dp).toInt()).apply { topMargin = (12 * dp).toInt() })
        directorStatus = TextView(this).apply { textSize = 13f; setTextColor(0xFF9FD3FF.toInt()); visibility = View.GONE; setPadding(0, (10 * dp).toInt(), 0, 0) }
        directorCard.addView(directorStatus)
        directorText = TextView(this).apply {
            textSize = 15f; setTextColor(0xF2FFFFFF.toInt()); setLineSpacing(0f, 1.3f)
            setPadding(0, (12 * dp).toInt(), 0, 0); visibility = View.GONE
            // लिंक दबाते ही पन्ना खुले (पूरा टेक्स्ट चाहिए तो "डायरेक्शन कॉपी")
            autoLinkMask = android.text.util.Linkify.WEB_URLS; linksClickable = true
            movementMethod = android.text.method.LinkMovementMethod.getInstance()
            setLinkTextColor(0xFF7CC4FF.toInt())
        }
        directorCard.addView(directorText)
        directorActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE; setPadding(0, (12 * dp).toInt(), 0, 0) }
        directorActions.addView(pill("डायरेक्शन कॉपी") { copy(StoryDirectorSession.text, "डायरेक्शन कॉपी हो गया") },
            LinearLayout.LayoutParams(0, (42 * dp).toInt(), 1f).apply { marginEnd = (6 * dp).toInt() })
        directorActions.addView(pill("शेयर / सेव") { shareDirector() }, LinearLayout.LayoutParams(0, (42 * dp).toInt(), 1f))
        directorCard.addView(directorActions)
    }

    private fun onDirector() {
        val d = StoryDirectorSession
        if (d.busy) { d.stop(); return }
        val s = StorySession
        if (!s.done || s.parts.isEmpty()) { toast("पहले कहानी पूरी होने दें"); return }
        if (StoryAi.fromPrefs(this) == null) { toast("पहले सेटिंग्स → AI दिमाग में AI key डालें"); return }
        d.start(this, s.title, s.parts, s.chars)
    }

    // ================================================================== 2 दिसंबर 2026 रात: DK थंबनेल डिज़ाइनर (डायरेक्टर के ठीक नीचे)
    private fun buildThumb(body: LinearLayout) {
        // 4 दिसंबर 2026 (मालिक): कहानी न लिखी हो तब भी डिज़ाइनर दिखे (अपनी कहानी चिपकाकर)
        thumbCard = card(body)
        thumbCard.addView(TextView(this).apply {
            text = "🖼 DK थंबनेल डिज़ाइनर"; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
        })
        thumbCard.addView(TextView(this).apply {
            text = "अपनी कहानी चिपकाएँ (कितनी भी लंबी) या DK की लिखी कहानी से — सबसे क्लिक वाला सीन चुनकर 4 लाइन का हिंदी सारांश + 2D Indian storybook स्टाइल का एक तैयार English प्रॉम्प्ट (बिना टेक्स्ट, टाइटल की जगह खाली)।"
            textSize = 12.5f; setTextColor(0xB3FFFFFF.toInt()); setLineSpacing(0f, 1.2f); setPadding(0, (4 * dp).toInt(), 0, 0)
        })
        btnThumbOpen = Button(this).apply {
            isAllCaps = false; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.btn_accent)
            setOnClickListener { StoryThumbSession.open = !StoryThumbSession.open; render() }
        }
        thumbCard.addView(btnThumbOpen, LinearLayout.LayoutParams(-1, (48 * dp).toInt()).apply { topMargin = (12 * dp).toInt() })
        thumbPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        thumbPanel.addView(label("कहानी पेस्ट करें (चाहें तो) — खाली छोड़ें तो DK की लिखी कहानी से"))
        edtThumbStory = EditText(this).apply {
            setText(StoryThumbSession.story)
            hint = "यहाँ अपनी कहानी पेस्ट करें — कितनी भी लंबी हो"
            setBackgroundResource(R.drawable.glass_input)
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x66FFFFFF); textSize = 14f
            val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3; maxLines = 8; gravity = Gravity.TOP or Gravity.START
            isVerticalScrollBarEnabled = true
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(e: android.text.Editable?) { StoryThumbSession.story = e?.toString().orEmpty(); renderThumb() }
            })
        }
        thumbPanel.addView(edtThumbStory, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (10 * dp).toInt() })
        thumbPanel.addView(label("रेफरेंस थंबनेल (चाहें तो) — न दें तो कहानी से खुद डिज़ाइन होगा"))
        val pickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        btnThumbPick = pill("📷 फ़ोटो अपलोड करें") { if (!StoryThumbSession.busy) pickThumb.launch("image/*") }
        btnThumbClear = pill("हटाएँ") { StoryThumbSession.ref = null; render() }
        pickRow.addView(btnThumbPick, LinearLayout.LayoutParams(0, (40 * dp).toInt(), 1f).apply { marginEnd = (6 * dp).toInt() })
        pickRow.addView(btnThumbClear, LinearLayout.LayoutParams(-2, (40 * dp).toInt()))
        thumbPanel.addView(pickRow)
        thumbPreview = android.widget.ImageView(this).apply {
            adjustViewBounds = true; scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; visibility = View.GONE
            contentDescription = "रेफरेंस थंबनेल"
        }
        thumbPanel.addView(thumbPreview, LinearLayout.LayoutParams(-1, (180 * dp).toInt()).apply { topMargin = (10 * dp).toInt() })
        btnThumbMake = Button(this).apply {
            isAllCaps = false; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.btn_accent)
            setOnClickListener { onThumb() }
        }
        thumbPanel.addView(btnThumbMake, LinearLayout.LayoutParams(-1, (48 * dp).toInt()).apply { topMargin = (12 * dp).toInt() })
        thumbStatus = TextView(this).apply { textSize = 13f; setTextColor(0xFF9FD3FF.toInt()); visibility = View.GONE; setPadding(0, (10 * dp).toInt(), 0, 0) }
        thumbPanel.addView(thumbStatus)
        thumbText = TextView(this).apply {
            textSize = 15f; setTextColor(0xF2FFFFFF.toInt()); setLineSpacing(0f, 1.3f); setTextIsSelectable(true)
            setPadding(0, (12 * dp).toInt(), 0, 0); visibility = View.GONE
        }
        thumbPanel.addView(thumbText)
        thumbActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE; setPadding(0, (12 * dp).toInt(), 0, 0) }
        thumbActions.addView(pill("प्रॉम्प्ट कॉपी") {
            val p = StoryThumbSession.prompt()
            if (p.isBlank()) copy(StoryThumbSession.text, "पूरा जवाब कॉपी हो गया") else copy(p, "थंबनेल प्रॉम्प्ट कॉपी हो गया")
        }, LinearLayout.LayoutParams(0, (42 * dp).toInt(), 1f).apply { marginEnd = (6 * dp).toInt() })
        thumbActions.addView(pill("पूरा कॉपी") { copy(StoryThumbSession.text, "पूरा जवाब कॉपी हो गया") },
            LinearLayout.LayoutParams(0, (42 * dp).toInt(), 1f).apply { marginEnd = (6 * dp).toInt() })
        thumbActions.addView(pill("शेयर") { shareText(StoryThumbSession.text, " - DK थंबनेल") }, LinearLayout.LayoutParams(0, (42 * dp).toInt(), 1f))
        thumbPanel.addView(thumbActions)
        thumbCard.addView(thumbPanel)
    }

    private fun onThumb() {
        val t = StoryThumbSession
        if (t.busy) { t.stop(); return }
        val s = StorySession
        // 4 दिसंबर 2026: चिपकाई कहानी पहले; खाली हो तो DK की लिखी (पूरी) कहानी
        val pasted = t.story.trim()
        val dk = s.done && !s.busy && s.parts.isNotEmpty()
        if (pasted.isBlank() && !dk) { toast("कहानी पेस्ट करें या पहले DK से कहानी लिखवाएँ"); return }
        if (StoryAi.fromPrefs(this) == null) { toast("पहले सेटिंग्स → AI दिमाग में AI key डालें"); return }
        if (pasted.isNotBlank()) t.start(this, "", "", emptyList(), "", pasted)
        else t.start(this, s.title, s.cast, s.parts, s.genre)
    }

    private fun renderThumb() {
        if (!::thumbCard.isInitialized) return
        val s = StorySession; val t = StoryThumbSession
        thumbCard.visibility = View.VISIBLE   // 4 दिसंबर 2026: हमेशा दिखे, कहानी लिखी हो या नहीं
        btnThumbOpen.text = if (t.open) "🖼 थंबनेल डिज़ाइनर ▲ बंद करें" else "🖼 DK थंबनेल डिज़ाइनर — खोलें"
        thumbPanel.visibility = if (t.open) View.VISIBLE else View.GONE
        val ref = t.ref
        if (ref != null) {
            if (thumbPreview.tag !== ref) { thumbPreview.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(ref, 0, ref.size)); thumbPreview.tag = ref }
            thumbPreview.visibility = View.VISIBLE; btnThumbClear.visibility = View.VISIBLE; btnThumbPick.text = "📷 दूसरी फ़ोटो चुनें"
        } else {
            thumbPreview.setImageDrawable(null); thumbPreview.tag = null
            thumbPreview.visibility = View.GONE; btnThumbClear.visibility = View.GONE; btnThumbPick.text = "📷 फ़ोटो अपलोड करें"
        }
        val mine = t.forStory(t.keyFor(s.title, s.parts, t.story))
        val ready = mine && t.text.isNotBlank() && !t.busy
        btnThumbPick.isEnabled = !t.busy; btnThumbClear.isEnabled = !t.busy; edtThumbStory.isEnabled = !t.busy
        btnThumbMake.text = when {
            mine && t.busy -> "रोकें"
            ready -> "प्रॉम्प्ट फिर से बनाएँ"
            ref != null -> "रेफरेंस जैसा, मेरी कहानी पर — प्रॉम्प्ट बनाओ"
            else -> "कहानी से थंबनेल प्रॉम्प्ट बनाओ"
        }
        thumbStatus.visibility = View.VISIBLE
        thumbStatus.text = when {
            mine && t.busy -> if (ref != null) "रेफरेंस थंबनेल देखकर आपकी कहानी पर प्रॉम्प्ट बना रहा हूँ…" else "कहानी पढ़कर थंबनेल डिज़ाइन कर रहा हूँ…"
            mine && t.error != null -> t.error
            ready -> "✓ तैयार" + (t.note?.let { "\n$it" } ?: "") + "\n\"प्रॉम्प्ट कॉपी\" दबाकर Gemini / ChatGPT / Ideogram / Leonardo / Midjourney जैसे किसी भी टूल में चिपकाएँ"
            else -> { thumbStatus.visibility = View.GONE; "" }
        }
        if (ready) {
            if (thumbText.text.toString() != t.text) thumbText.text = t.text
            thumbText.visibility = View.VISIBLE; thumbActions.visibility = View.VISIBLE
        } else { thumbText.visibility = View.GONE; thumbActions.visibility = View.GONE }
    }

    /** रेफरेंस फ़ोटो -> छोटी JPEG (लंबी तरफ़ 1280 तक), ताकि AI को भेजना हल्का रहे */
    private fun loadRef(uri: android.net.Uri): ByteArray? = try {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= 1280) sample *= 2
        val bmp = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) }
        if (bmp == null) null else {
            val k = 1280f / maxOf(bmp.width, bmp.height)
            val sc = if (k < 1f) android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true) else bmp
            java.io.ByteArrayOutputStream().also { sc.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        }
    } catch (e: Exception) { DKLog.d("Thumb: फ़ोटो गलती ${e.message?.take(80)}"); null }

    private fun shareText(t: String, suffix: String) {
        if (t.isBlank()) return
        val name = StorySession.title.ifBlank { "कहानी" } + suffix
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, name + "\n\n" + t), "शेयर / सेव करें"))
        } catch (e: Exception) { toast("शेयर नहीं हुआ: ${e.message?.take(80)}") }
    }

    private fun renderDirector() {
        if (!::directorCard.isInitialized) return
        val s = StorySession; val d = StoryDirectorSession
        val show = s.done && !s.busy && s.parts.isNotEmpty()
        directorCard.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        val mine = d.forStory(StoryDirector.key(s.title, s.parts))
        val ready = mine && d.text.isNotBlank() && !d.busy
        btnDirector.text = when { mine && d.busy -> "रोकें"; ready -> "🎬 डायरेक्शन फिर से बनाएँ"; else -> "🎬 DK डायरेक्टर — समझाओ" }
        directorStatus.visibility = View.VISIBLE
        directorStatus.text = when {
            mine && d.busy -> "डायरेक्टर पूरी कहानी पढ़कर सीन-दर-सीन प्लान बना रहा है… (लंबी कहानी में 1-2 मिनट)"
            mine && d.error != null -> d.error
            ready -> "✓ डायरेक्शन तैयार — लिंक दबाकर सीधे डाउनलोड पन्ना खोलें"
            else -> { directorStatus.visibility = View.GONE; "" }
        }
        if (ready) {
            if (directorText.text.toString() != d.text) directorText.text = d.text
            directorText.visibility = View.VISIBLE; directorActions.visibility = View.VISIBLE
        } else { directorText.visibility = View.GONE; directorActions.visibility = View.GONE }
    }

    private fun shareDirector() {
        val t = StoryDirectorSession.text
        if (t.isBlank()) return
        val name = StorySession.title.ifBlank { "कहानी" } + " - DK डायरेक्टर"
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, name + "\n\n" + t), "डायरेक्शन शेयर / सेव करें"))
        } catch (e: Exception) { toast("शेयर नहीं हुआ: ${e.message?.take(80)}") }
    }

    private fun addPart(i: Int) {
        val s = StorySession
        val text = s.parts[i]
        if (shownTexts.size > i) shownTexts.subList(i, shownTexts.size).clear()
        shownTexts.add(text)
        val box = card(partsBox)
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            // 3 दिसंबर 2026 दोपहर (मालिक: "Show each part's word count and the running total"): code से गिने शब्द
            val run = s.parts.take(i + 1).sumOf { StoryPlan.wordCount(it) }
            this.text = "भाग ${i + 1} / ${s.total}\n${StoryPlan.wordCount(text)} शब्द · कुल $run / लक्ष्य ${StoryVeteran.minWords(s.opts, s.minutes)}"; textSize = 14f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFF9FD3FF.toInt())
        }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(pill("यह भाग कॉपी करें") { copy(text, "भाग ${i + 1} कॉपी हो गया") }, LinearLayout.LayoutParams(-2, (36 * dp).toInt()))
        box.addView(head)
        box.addView(TextView(this).apply {
            this.text = text; textSize = 16f; setTextColor(0xF2FFFFFF.toInt()); setLineSpacing(0f, 1.3f)
            setTextIsSelectable(true); setPadding(0, (10 * dp).toInt(), 0, 0)
        })
        // 3 दिसंबर 2026, 1 बजे (मालिक: "हर भाग के बाद 'दोबारा जाँचो' बटन; हरा/लाल; लाल = 'दोबारा लिखो'")
        val chk = pill(StoryRecheck.CHECK) { StoryAuditSession.tap(this, i) }
        val rep = TextView(this).apply {
            textSize = 13.5f; setTextColor(0xFFE6F0FF.toInt()); setLineSpacing(0f, 1.25f); setTextIsSelectable(true)
            setPadding(0, (8 * dp).toInt(), 0, 0); visibility = View.GONE
        }
        val brief = briefView()
        box.addView(chk, LinearLayout.LayoutParams(-1, (40 * dp).toInt()).apply { topMargin = (10 * dp).toInt() })
        box.addView(brief)
        box.addView(rep)
        partAudit[i] = Triple(chk, rep, brief)
        box.addView(voiceRow(i, text))
        if (!rebuilding && i == s.parts.size - 1 && i > 0) scroll.post { scroll.smoothScrollTo(0, box.top) }
    }

    // ================================================================== 14 नवंबर 2026: हर भाग की आवाज़ (बटन से, अपने-आप नहीं)
    private var player: android.media.MediaPlayer? = null
    private var playingPart = -1
    private var playBtnNow: Button? = null
    private val voiceBusy = HashSet<Int>()

    /** भाग के आख़िर में: "इस भाग की आवाज़ बनाएँ" -> किरदार · आवाज़ · अंदाज़ -> ▶ चलाएँ / शेयर */
    private fun voiceRow(i: Int, text: String): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (12 * dp).toInt(), 0, 0) }
        val info = TextView(this).apply { textSize = 12.5f; setTextColor(0xB3FFFFFF.toInt()); visibility = View.GONE; setLineSpacing(0f, 1.2f) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        lateinit var make: Button
        val play = pill("▶ चलाएँ") { b -> togglePlay(i, b as Button) }
        val share = pill("शेयर") { shareVoice(i) }
        // 3 दिसंबर 2026, 3:42 (मालिक: "आवाज़ सेव करने का भी ऑप्शन") - फ़ोन के Download/DK में
        val save = pill("सेव") { saveVoice(i) }
        fun showReady(ready: Boolean) { play.visibility = if (ready) View.VISIBLE else View.GONE; share.visibility = play.visibility; save.visibility = play.visibility; make.text = if (ready) "आवाज़ फिर से बनाएँ" else "इस भाग की आवाज़ बनाएँ" }
        // 2 दिसंबर 2026 (मालिक: "आवाज़ बनाते समय टॉगल - Gemini से या ऑफ़लाइन TTS से"): चुनाव सब भागों के लिए याद रहता है
        val engineRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        engineRow.addView(TextView(this).apply { setText("आवाज़ किससे:"); textSize = 12.5f; setTextColor(0xB3FFFFFF.toInt()) },
            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = (8 * dp).toInt() })
        val enginePills = StoryCraft.Tts.values().map { e -> e to pill(e.hi) { setTts(e); refreshEngines() } }
        enginePills.forEach { (_, b) -> engineRow.addView(b, LinearLayout.LayoutParams(-2, (34 * dp).toInt()).apply { marginEnd = (6 * dp).toInt() }) }
        engineViews.add(enginePills)
        paintEngine(enginePills)
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(engineRow) },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (8 * dp).toInt() })
        make = pill("इस भाग की आवाज़ बनाएँ") {
            if (i in voiceBusy) return@pill
            voiceBusy.add(i); make.isEnabled = false; make.text = "किरदार बना रहा हूँ…"
            if (playingPart == i) stopPlay()
            lifecycleScope.launch {
                try {
                    val lines = StoryVoice.script(this@StoryWriterActivity, text)
                    val (_, cast) = StoryVoice.render(this@StoryWriterActivity, i, lines, tts()) { a, n -> runOnUiThread { make.text = "आवाज़ $a / $n बन रही है…" } }
                    val tones = lines.groupBy { it.speaker }.mapValues { (_, ls) -> ls.map { it.tone }.firstOrNull { it.isNotBlank() }.orEmpty() }
                    val who = StoryCast.who(lines, StorySession.bible)
                    info.text = "किरदार (${cast.size}):\n" + cast.entries.joinToString("\n") { (n, v) -> "• " + com.dk.assistant.dkai.DkaiKit.castLine(n, v, tones[n].orEmpty()) + (who[n]?.takeIf { n != StoryCast.NARRATOR_NAME }?.let { " · " + StoryCast.label(it.age) } ?: "") }
                    info.visibility = View.VISIBLE
                    showReady(true)
                    toast("भाग ${i + 1} की आवाज़ तैयार")
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: Throwable) {
                    toast("आवाज़ नहीं बनी: ${e.message?.take(120)}")
                    showReady(StoryVoice.file(this@StoryWriterActivity, i) != null)
                } finally { voiceBusy.remove(i); make.isEnabled = true }
            }
        }
        row.addView(make, LinearLayout.LayoutParams(-2, (38 * dp).toInt()))
        row.addView(play, LinearLayout.LayoutParams(-2, (38 * dp).toInt()).apply { leftMargin = (8 * dp).toInt() })
        row.addView(share, LinearLayout.LayoutParams(-2, (38 * dp).toInt()).apply { leftMargin = (8 * dp).toInt() })
        row.addView(save, LinearLayout.LayoutParams(-2, (38 * dp).toInt()).apply { leftMargin = (8 * dp).toInt() })
        showReady(StoryVoice.file(this, i) != null)
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }); col.addView(info)
        return col
    }

    private fun stopPlay() {
        try { player?.release() } catch (e: Exception) { Quiet.note(e) }
        player = null; playingPart = -1; playBtnNow?.text = "▶ चलाएँ"; playBtnNow = null
    }

    private fun togglePlay(i: Int, b: Button) {
        val p = player
        if (p != null && playingPart == i) {
            if (p.isPlaying) { p.pause(); b.text = "▶ चलाएँ" } else { p.start(); b.text = "❚❚ रोकें" }
            return
        }
        stopPlay()
        val f = StoryVoice.file(this, i) ?: run { toast("पहले आवाज़ बनाएँ"); return }
        try {
            player = android.media.MediaPlayer().apply {
                setDataSource(f.absolutePath); prepare()
                setOnCompletionListener { b.text = "▶ चलाएँ" }
                start()
            }
            playingPart = i; playBtnNow = b; b.text = "❚❚ रोकें"
        } catch (e: Exception) { toast("चल नहीं पाया: ${e.message?.take(80)}") }
    }

    /** भाग की आवाज़ फ़ोन में सेव (Download/DK, m4a) */
    private fun saveVoice(i: Int) {
        val f = StoryVoice.file(this, i) ?: run { toast("पहले आवाज़ बनाएँ"); return }
        toast("आवाज़ सेव हो रही है…")
        lifecycleScope.launch {
            try {
                val where = withContext(Dispatchers.IO) {
                    val out = com.dk.assistant.dkai.DkaiCastTts.shareable(f, java.io.File(StoryVoice.dir(this@StoryWriterActivity), "share"))
                    val name = StoryCast.fileName(StorySession.title, i, out.extension)
                    LiveSave.toDownloads(this@StoryWriterActivity, name, if (out.extension == "m4a") "audio/mp4" else "audio/wav", out.readBytes())
                }
                toast("सेव हो गई: $where")
            } catch (e: Exception) { toast("सेव नहीं हुई: ${e.message?.take(80)}") }
        }
    }

    private fun shareVoice(i: Int) {
        val f = StoryVoice.file(this, i) ?: run { toast("पहले आवाज़ बनाएँ"); return }
        toast("ऑडियो तैयार हो रहा है…")
        lifecycleScope.launch {
            try {
                val out = withContext(Dispatchers.IO) { com.dk.assistant.dkai.DkaiCastTts.shareable(f, java.io.File(StoryVoice.dir(this@StoryWriterActivity), "share")) }
                com.dk.assistant.dkai.DkaiCastTts.share(this@StoryWriterActivity, out, StorySession.title.ifBlank { "कहानी" } + " - भाग ${i + 1}")
            } catch (e: Exception) { toast("शेयर नहीं हुआ: ${e.message?.take(80)}") }
        }
    }

    /** ताज़ा मॉडल सूची (हर कंपनी जिसकी key है; बंद हुए हटे, नए आए, सिर्फ़ फ्री) -> कहानी का मॉडल */
    private fun pickModel() {
        if (StorySession.busy) { toast("कहानी लिखते समय मॉडल नहीं बदलता — पहले रोकें"); return }
        toast("मॉडल की ताज़ा सूची ला रहा हूँ…")
        lifecycleScope.launch {
            try { com.dk.assistant.dkai.DkaiModelList.refreshCatalog(this@StoryWriterActivity) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { DKLog.d("कहानी: मॉडल सूची ${e.message?.take(60)}") }
            val groups = com.dk.assistant.dkai.DkaiModelList.groups(this@StoryWriterActivity)
            val rows = groups.flatMap { g -> g.entries.filter { !it.supportsVoice }.map { e -> StoryModels.label(e, g.title) to StoryModels.Pick(e.provider, e.model) } }
            if (rows.isEmpty()) { toast("कोई मॉडल नहीं मिला — सेटिंग्स → AI दिमाग में key डालें"); return@launch }
            val now = StoryAi.picked(this@StoryWriterActivity)
            val names = listOf("अपने-आप — सबसे नया फ्री मॉडल" + if (now == null) "  ✓" else "") +
                rows.map { (l, p) -> l + if (p == now) "  ✓" else "" }
            UiDialog(this@StoryWriterActivity).setTitle("कहानी किस मॉडल से लिखूँ?")
                .setItems(names.toTypedArray()) { _, i ->
                    val p = if (i == 0) null else rows[i - 1].second
                    StoryAi.pick(this@StoryWriterActivity, p)
                    toast(if (p == null) "✓ अपने-आप: सबसे नया फ्री मॉडल" else "✓ कहानी: ${p.model} (न चले तो अपने-आप अगला)")
                    render()
                }.setNegativeButton("रद्द", null).show()
        }
    }

    private val engineViews = mutableListOf<List<Pair<StoryCraft.Tts, Button>>>()
    private fun tts() = StoryCraft.tts(getSharedPreferences("dk_story", MODE_PRIVATE).getString("tts", null))
    private fun setTts(e: StoryCraft.Tts) {
        getSharedPreferences("dk_story", MODE_PRIVATE).edit().putString("tts", e.name).apply()
        toast("कहानी की आवाज़: " + e.hi + if (e == StoryCraft.Tts.OFFLINE && !com.dk.assistant.voice.st3.St3Store.coreReady(this)) " — फ़ोन वाली आवाज़ का मॉडल पहले डाउनलोड करें (सेटिंग्स → आवाज़)" else "")
    }
    private fun paintEngine(ps: List<Pair<StoryCraft.Tts, Button>>) {
        val now = tts()
        ps.forEach { (e, b) -> val on = e == now; b.setBackgroundResource(if (on) R.drawable.btn_accent else R.drawable.glass_pill); b.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL) }
    }
    private fun refreshEngines() = engineViews.forEach { paintEngine(it) }

    override fun onDestroy() { stopPlay(); super.onDestroy() }

    private fun paintLengths() {
        for (i in 0 until lengthRow.childCount) {
            val b = lengthRow.getChildAt(i) as Button
            val on = if (customMin) b.tag == CUSTOM else if (opts.length.isNotEmpty()) b.tag == opts.length else b.tag == minutes
            b.setBackgroundResource(if (on) R.drawable.btn_accent else R.drawable.glass_pill)
            b.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
        if (::edtMinutes.isInitialized) edtMinutes.visibility = if (customMin) View.VISIBLE else View.GONE
        writeLabel()
    }

    /** लिखो बटन पर लगभग शब्द - लंबाई बदलते ही बदले */
    private fun writeLabel() {
        if (!::btnWrite.isInitialized) return
        if (StorySession.busy) { btnWrite.text = "रोकें"; return }
        val w = if (customMin && ::edtMinutes.isInitialized) StoryOpt.parseLength(edtMinutes.text.toString())?.let { (m, w) -> w ?: StoryPlan.words(m) }
            else opts.copy(minutes = minutes).approxWords()
        btnWrite.text = if (w != null) "कहानी लिखो · ~$w शब्द" else "कहानी लिखो"
    }

    /** 3 दिसंबर 2026: उसी pill अंदाज़ की एक चुनाव-पंक्ति; hint हो तो आख़िर में "कस्टम" + छोटा text box (चुनने पर ही दिखे) */
    private fun optRow(form: LinearLayout, title: String, items: List<Pair<String, String>>, cur: () -> String, set: (String) -> Unit, hint: String?, typed: String): EditText? {
        form.addView(label(title))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val box = hint?.let { textBox(it, typed) }
        (items + if (hint != null) listOf(StoryOpt.CUSTOM to "कस्टम") else emptyList()).forEach { (id, t) ->
            row.addView(pill(t) { set(id); repaint.forEach { it() }; if (id == StoryOpt.CUSTOM) box?.requestFocus() }.apply { tag = id },
                LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() })
        }
        form.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        if (box != null) form.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
        repaint.add {
            val sel = cur()
            for (i in 0 until row.childCount) {
                val b = row.getChildAt(i) as Button
                val on = b.tag == sel
                b.setBackgroundResource(if (on) R.drawable.btn_accent else R.drawable.glass_pill)
                b.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
            }
            box?.visibility = if (sel == StoryOpt.CUSTOM) View.VISIBLE else View.GONE
        }
        return box
    }

    private fun textBox(h: String, v: String) = EditText(this).apply {
        setText(v); hint = h
        setBackgroundResource(R.drawable.glass_input)
        setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x66FFFFFF); textSize = 15f
        val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; maxLines = 3
    }

    /** फ़ॉर्म की हर चीज़ एक settings object में (कस्टम लिखा हूबहू) */
    private fun collect(): StoryOptions = opts.copy(
        languageCustom = boxLang?.text?.toString().orEmpty(), lengthCustom = if (customMin) edtMinutes.text.toString() else opts.lengthCustom, minutes = minutes,
        genre = genre, genreCustom = edtGenre.text.toString(), toneCustom = boxTone?.text?.toString().orEmpty(), endingCustom = boxEnding?.text?.toString().orEmpty(),
        ratioCustom = boxRatio?.text?.toString().orEmpty(), settingCustom = boxSetting?.text?.toString().orEmpty(), twistCustom = boxTwist?.text?.toString().orEmpty(),
        chars = chars, styles = styles.toList(),
    )

    private fun saveForm() {
        if (!::edtGenre.isInitialized) return
        getSharedPreferences(StoryOpt.PREFS, MODE_PRIVATE).edit().putString(StoryOpt.PREF_KEY, collect().toJson()).apply()
    }

    private fun askReset() {
        UiDialog(this).setTitle("फ़ॉर्म रीसेट करें?")
            .setMessage("सारे चुनाव पहले जैसे (default) हो जाएँगे और विषय/रेफरेंस/कस्टम लिखा साफ़ हो जाएगा। लिखी हुई कहानी नहीं हटेगी।")
            .setPositiveButton("हाँ, रीसेट") { _, _ -> resetForm() }.setNegativeButton("रुको", null).show()
    }

    private fun resetForm() {
        opts = StoryOptions(); minutes = opts.minutes; customMin = false; chars = null; customChars = false; genre = ""; styles.clear()
        listOf(edtTopic, edtRef, edtMinutes, edtChars, edtGenre).forEach { it.setText("") }
        listOfNotNull(boxLang, boxTone, boxEnding, boxRatio, boxSetting, boxTwist).forEach { it.setText("") }
        paintGenres(); paintStyles(); paintLengths(); paintChars(); repaint.forEach { it() }
        saveForm(); toast("फ़ॉर्म default पर आ गया")
    }

    /** दो लाइन वाली pill: ऊपर नाम, नीचे छोटे में लगभग समय/शब्द */
    private fun pill2(t: String, under: String, onClick: (View) -> Unit) = pill("") { onClick(it) }.apply {
        text = android.text.SpannableString("$t\n$under").apply {
            setSpan(android.text.style.RelativeSizeSpan(0.78f), t.length + 1, length, 0)
            setSpan(android.text.style.ForegroundColorSpan(0xB3FFFFFF.toInt()), t.length + 1, length, 0)
        }
        gravity = Gravity.CENTER
    }

    private fun paintStyles() {
        for (i in 0 until styleRow.childCount) {
            val b = styleRow.getChildAt(i) as Button
            val on = if (b.tag == AUTO_STYLE) styles.isEmpty() else b.tag in styles
            b.setBackgroundResource(if (on) R.drawable.btn_accent else R.drawable.glass_pill)
            b.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun paintGenres() {
        for (i in 0 until genreRow.childCount) {
            val b = genreRow.getChildAt(i) as Button
            val on = b.tag == genre
            b.setBackgroundResource(if (on) R.drawable.btn_accent else R.drawable.glass_pill)
            b.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
        if (::edtGenre.isInitialized) edtGenre.visibility = if (genre == StoryOpt.CUSTOM) View.VISIBLE else View.GONE
    }

    private fun paintChars() {
        for (i in 0 until charRow.childCount) {
            val b = charRow.getChildAt(i) as Button
            val on = if (customChars) b.tag == CUSTOM else b.tag == (chars ?: 0)
            b.setBackgroundResource(if (on) R.drawable.btn_accent else R.drawable.glass_pill)
            b.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
        edtChars.visibility = if (customChars) View.VISIBLE else View.GONE
    }

    private fun numberBox(h: String, v: String) = EditText(this).apply {
        setText(v); hint = h
        setBackgroundResource(R.drawable.glass_input)
        setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x66FFFFFF); textSize = 15f
        val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
        inputType = InputType.TYPE_CLASS_NUMBER; maxLines = 1
    }

    private fun copy(t: String, msg: String) {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("कहानी", t))
        toast(msg)
    }

    /** Phone me: Android 10+ -> Download/DK Stories/<naam>.txt (bina permission); purane me user jagah chune */
    private fun save() {
        val s = StorySession
        if (s.parts.isEmpty()) return
        val name = (s.title.ifBlank { "कहानी" }.replace(Regex("[\\\\/:*?\"<>|\\n]"), " ").trim().take(60)) +
            " " + java.text.SimpleDateFormat("yyyy-MM-dd HH-mm", java.util.Locale.US).format(java.util.Date()) + ".txt"
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { createDoc.launch(name); return }
        try {
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DK Stories")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw IllegalStateException("फ़ाइल नहीं बनी")
            contentResolver.openOutputStream(uri)?.use { it.write(s.fullText().toByteArray()) } ?: throw IllegalStateException("फ़ाइल नहीं खुली")
            UiLang.toast(this, "सेव हो गई: Download/DK Stories/$name", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            DKLog.d("Story सेव गलती: ${e.message}")
            createDoc.launch(name)          // MediaStore na chale to user khud jagah chune
        }
    }

    private fun card(parent: LinearLayout): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.glass_card)
            val p = (16 * dp).toInt(); setPadding(p, p, p, p)
        }
        parent.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * dp).toInt() })
        return box
    }

    private fun label(t: String) = TextView(this).apply {
        text = t; textSize = 14f; setTextColor(0xB3FFFFFF.toInt()); setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (6 * dp).toInt())
    }

    private fun pill(t: String, onClick: (View) -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
        setBackgroundResource(R.drawable.glass_pill); minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        val ph = (14 * dp).toInt(); setPadding(ph, (6 * dp).toInt(), ph, (6 * dp).toInt())
        setOnClickListener(onClick)
    }

    private fun toast(t: String) = UiLang.toast(this, t, Toast.LENGTH_SHORT).show()

    private companion object {
        const val CUSTOM = -1
        const val AUTO_STYLE = "auto"
        val CHAR_PILLS = listOf(2, 3, 4, 5)
    }
}
