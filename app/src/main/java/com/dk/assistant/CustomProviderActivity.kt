package com.dk.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 12 दिसंबर 2026 (मालिक: "Kilo Code की स्क्रीन जैसी"): "कस्टम प्रोवाइडर" - अपना कस्टम API जोड़ें.
 * क्रम: प्रोवाइडर ID → डिस्प्ले नेम → प्रोवाइडर API (ड्रॉपडाउन) → बेस URL → API की (छुपी + दिखाने का बटन) →
 * मॉडल (मॉडल लाओ / मॉडल जोड़ें, हर एक के रीज़निंग / इमेज) → हेडर → सेव.
 * हर बदलाव [CustomProviderVm] से तुरंत स्थायी ड्राफ़्ट में; सिर्फ़ सेव सफल होने पर मिटता है. "पीछे" = ड्राफ़्ट वैसा ही.
 */
class CustomProviderActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.tablet(newBase)) }
    private val dp get() = resources.displayMetrics.density
    private lateinit var vm: CustomProviderVm
    private lateinit var col: LinearLayout
    private lateinit var modelBox: LinearLayout
    private lateinit var headerBox: LinearLayout
    private lateinit var modelCount: TextView
    private lateinit var baseEd: EditText
    private lateinit var status: TextView
    private val t get() = com.dk.assistant.ui.ClayTheme.t

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = CustomProviderVm(this, savedInstanceState)
        vm.start(intent.getStringExtra(EXTRA_PID))
        val root = FrameLayout(this).apply { setBackgroundColor(t.bg) }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (16 * dp).toInt(); setPadding(p, p, p, (40 * dp).toInt()) }
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        PlainLook.install(this)
        build()
    }

    // ड्राफ़्ट पहले ही हर बदलाव पर सेव है; बैकग्राउंड जाते समय एक बार और पक्का
    override fun onPause() { vm.flush(); super.onPause() }

    // saved state: सिस्टम ऐप बंद करे / स्क्रीन घूमे = यही Bundle वापस ([CustomProviderVm])
    override fun onSaveInstanceState(outState: Bundle) { vm.saveTo(outState); super.onSaveInstanceState(outState) }

    private fun d() = vm.draft
    private fun set(f: (CustomProvider.Draft) -> CustomProvider.Draft) = vm.update(f(vm.draft))

    private fun build() {
        header()
        status = TextView(this).apply { textSize = 12.5f; setTextColor(t.sub); setPadding(0, (6 * dp).toInt(), 0, 0) }
        col.addView(status)
        if (vm.restored) status.text = UiLang.s("पिछली बार भरी जानकारी वापस भर दी (ड्राफ़्ट) — सेव दबाने तक यहीं रहेगी")

        // 1) प्रोवाइडर ID
        label("प्रोवाइडर ID (पहचान)")
        val idHint = hint(CustomProvider.ID_HINT)
        edit(d().pid, "my-provider", after = idHint) { v ->
            set { it.copy(pid = v) }
            idHint.setTextColor(if (v.isEmpty() || CustomProvider.validId(v)) t.sub else 0xFFE5484D.toInt())
        }.apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }

        // 2) डिस्प्ले नेम
        label("डिस्प्ले नेम (दिखने वाला नाम)")
        edit(d().name, "My Provider") { v -> set { it.copy(name = v) } }

        // 3) प्रोवाइडर API
        label("प्रोवाइडर API (प्रकार)")
        apiSpinner()

        // 4) बेस URL
        label("बेस URL (मूल पता)")
        baseEd = edit(d().base, CustomProvider.ApiType.of(d().api).example) { v -> set { it.copy(base = v) } }
            .apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }

        // 5) API की
        label("API की (कुंजी) — वैकल्पिक")
        keyRow()

        // मॉडल
        section("मॉडल")
        modelCount = hint("")
        val top = hrow()
        top.addView(pill("मॉडल लाओ", accent = true) { fetchModels() }, weightLp())
        top.addView(pill("मॉडल जोड़ें") { addModel() }, weightLp())
        col.addView(top)
        val bulk = hrow()
        bulk.addView(pill("सबके लिए रीज़निंग बदलो") { set { it.copy(models = CustomProvider.toggleAllReasoning(it.models)) }; renderModels() }, weightLp())
        bulk.addView(pill("सबके लिए इमेज बदलो") { set { it.copy(models = CustomProvider.toggleAllImage(it.models)) }; renderModels() }, weightLp())
        col.addView(bulk)
        modelBox = vbox(); col.addView(modelBox)
        renderModels()

        // हेडर (वैकल्पिक)
        section("हेडर (Headers) — वैकल्पिक")
        hint("हर API request के साथ जाने वाले नाम और मान, जैसे X-Org-Id")
        headerBox = vbox(); col.addView(headerBox)
        renderHeaders()
        col.addView(pill("हेडर जोड़ें") { set { it.copy(headers = it.headers + CustomProvider.Header("", "")) }; renderHeaders() }, fullLp())

        col.addView(pill("सेव", accent = true) { save() }, fullLp().apply { topMargin = (22 * dp).toInt() })
        hint("सेव के बाद यह प्रोवाइडर चैट, कोडिंग एजेंट, DK Computer और लाइव — सबके मॉडल-चयन में दिखेगा। " +
            "सेव दबाए बिना कुछ नहीं मिटेगा — पीछे जाने, ऐप बदलने या फ़ोन के ऐप बंद करने पर भी नहीं।")
    }

    // ------------------------------------------------------------------ हिस्से

    private fun header() {
        val top = hrow().apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_back); setBackgroundResource(R.drawable.glass_circle)
            val p = (12 * dp).toInt(); setPadding(p, p, p, p); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            contentDescription = UiLang.s("वापस"); setOnClickListener { finish() }   // ड्राफ़्ट नहीं मिटता
        }, LinearLayout.LayoutParams((46 * dp).toInt(), (46 * dp).toInt()))
        val txt = vbox().apply { setPadding((12 * dp).toInt(), 0, 0, 0) }
        txt.addView(TextView(this).apply { text = UiLang.s("कस्टम प्रोवाइडर"); textSize = 22f; setTypeface(typeface, Typeface.BOLD); setTextColor(t.text) })
        txt.addView(TextView(this).apply { text = UiLang.s("अपना कस्टम API जोड़ें"); textSize = 13.5f; setTextColor(t.sub) })
        top.addView(txt, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(top)
    }

    private fun apiSpinner() {
        val types = CustomProvider.ApiType.values()
        val sp = Spinner(this)
        sp.adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, types.map { UiLang.s(it.title) }) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                super.getView(position, convertView, parent).also { (it as? TextView)?.apply { setTextColor(t.text); textSize = 15f } }
        }.apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        sp.background = com.dk.assistant.ui.Clay.inset(this, 18f, 3f)
        val p = (8 * dp).toInt(); sp.setPadding(p, p, p, p)
        sp.setSelection(types.indexOf(CustomProvider.ApiType.of(d().api)).coerceAtLeast(0), false)
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val ty = types[pos]
                if (ty.id != d().api) set { it.copy(api = ty.id) }
                if (::baseEd.isInitialized) baseEd.hint = ty.example
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        col.addView(sp, fullLp())
    }

    private fun keyRow() {
        val row = hrow().apply { gravity = Gravity.CENTER_VERTICAL }
        val ed = field(vm.key, "sk-...").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            watch(this) { vm.updateKey(it) }
        }
        row.addView(ed, LinearLayout.LayoutParams(0, -2, 1f))
        var shown = false
        row.addView(pill("दिखाओ") { v ->
            shown = !shown
            val sel = ed.selectionEnd
            ed.inputType = InputType.TYPE_CLASS_TEXT or if (shown) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD
            ed.setSelection(sel.coerceIn(0, ed.text.length))
            (v as TextView).text = UiLang.s(if (shown) "छुपाओ" else "दिखाओ")
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = (8 * dp).toInt() })
        col.addView(row)
        hint("खाली भी चलेगी (जैसे लोकल Ollama)। की फ़ोन में ताले वाली (एन्क्रिप्टेड) जगह में रहती है।")
    }

    /** मॉडल की पंक्तियाँ (जोड़ / हटा / सब बदलो पर दोबारा; लिखते समय नहीं - कर्सर न भागे) */
    private fun renderModels() {
        modelBox.removeAllViews()
        val list = d().models
        modelCount.text = UiLang.s(if (list.isEmpty()) "अभी कोई मॉडल नहीं — \"मॉडल लाओ\" दबाएँ या \"मॉडल जोड़ें\" से खुद लिखें" else "${list.size} मॉडल जुड़े")
        list.forEachIndexed { i, m ->
            val card = vbox().apply {
                background = com.dk.assistant.ui.Clay.inset(this@CustomProviderActivity, 16f, 2f)
                val p = (10 * dp).toInt(); setPadding(p, p, p, p)
            }
            val r1 = hrow().apply { gravity = Gravity.CENTER_VERTICAL }
            r1.addView(field(m.id, "मॉडल ID, जैसे gpt-4o-mini").also { e -> watch(e) { v -> setModel(i) { it.copy(id = v) } } }, LinearLayout.LayoutParams(0, -2, 1f))
            r1.addView(ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_delete); setBackgroundResource(R.drawable.glass_circle)
                contentDescription = UiLang.s("मॉडल हटाओ")
                setOnClickListener { set { it.copy(models = it.models.filterIndexed { j, _ -> j != i }) }; renderModels() }
            }, LinearLayout.LayoutParams((42 * dp).toInt(), (42 * dp).toInt()).apply { marginStart = (6 * dp).toInt() })
            card.addView(r1)
            card.addView(field(m.name, "नाम (वैकल्पिक)").also { e -> watch(e) { v -> setModel(i) { it.copy(name = v) } } },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * dp).toInt() })
            val r2 = hrow()
            r2.addView(check("रीज़निंग (सोचने वाला)", m.reasoning) { on -> setModel(i) { it.copy(reasoning = on) } }, weightLp())
            r2.addView(check("इमेज (तस्वीर समझने वाला)", m.image) { on -> setModel(i) { it.copy(image = on) } }, weightLp())
            card.addView(r2)
            modelBox.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
        }
    }

    private fun setModel(i: Int, f: (CustomProvider.ModelRow) -> CustomProvider.ModelRow) =
        set { d -> d.copy(models = d.models.mapIndexed { j, m -> if (j == i) f(m) else m }) }

    private fun addModel() {
        set { it.copy(models = it.models + CustomProvider.ModelRow("")) }
        renderModels()
    }

    private fun renderHeaders() {
        headerBox.removeAllViews()
        d().headers.forEachIndexed { i, h ->
            val r = hrow().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, (6 * dp).toInt(), 0, 0) }
            r.addView(field(h.name, "नाम").also { e -> watch(e) { v -> setHeader(i) { it.copy(name = v) } } }, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(field(h.value, "मान").also { e -> watch(e) { v -> setHeader(i) { it.copy(value = v) } } },
                LinearLayout.LayoutParams(0, -2, 1.3f).apply { marginStart = (6 * dp).toInt() })
            r.addView(ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_delete); setBackgroundResource(R.drawable.glass_circle)
                contentDescription = UiLang.s("हेडर हटाओ")
                setOnClickListener { set { it.copy(headers = it.headers.filterIndexed { j, _ -> j != i }) }; renderHeaders() }
            }, LinearLayout.LayoutParams((42 * dp).toInt(), (42 * dp).toInt()).apply { marginStart = (6 * dp).toInt() })
            headerBox.addView(r)
        }
    }

    private fun setHeader(i: Int, f: (CustomProvider.Header) -> CustomProvider.Header) =
        set { d -> d.copy(headers = d.headers.mapIndexed { j, h -> if (j == i) f(h) else h }) }

    // ------------------------------------------------------------------ मॉडल लाओ

    private fun fetchModels() {
        val dr = d()
        status.text = UiLang.s("मॉडल ला रहे हैं…")
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { CustomProvider.fetch(dr.base, CustomProvider.ApiType.of(dr.api), vm.key, dr.headers) }
            if (isFinishing || isDestroyed) return@launch
            when {
                res.error.isNotEmpty() -> status.text = UiLang.s(res.error)
                // एक ही मॉडल मिला = अपने आप जुड़ जाए
                res.models.size == 1 -> {
                    set { it.copy(models = CustomProvider.merge(it.models, res.models)) }
                    renderModels()
                    status.text = UiLang.s("1 मॉडल मिला — अपने आप जोड़ दिया: ${res.models[0].id}")
                }
                else -> { status.text = UiLang.s("${res.models.size} मॉडल मिले"); pickDialog(res.models) }
            }
        }
    }

    private fun pickDialog(found: List<CustomProvider.ModelRow>) {
        val chosen = BooleanArray(found.size)
        val have = d().models.map { it.id }.toSet()
        val body = vbox().apply { val p = (18 * dp).toInt(); setPadding(p, (8 * dp).toInt(), p, 0) }
        body.addView(TextView(this).apply { text = UiLang.s("${found.size} मॉडल मिले"); textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(t.text) })
        val boxes = ArrayList<CheckBox>()
        lateinit var dlg: AlertDialog
        fun refresh() { dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.text = UiLang.s("${chosen.count { it }} मॉडल जोड़ें") }
        val bar = hrow()
        bar.addView(pill("सब चुनें") { boxes.forEach { it.isChecked = true } }, weightLp())
        bar.addView(pill("सब हटाएँ") { boxes.forEach { it.isChecked = false } }, weightLp())
        body.addView(bar)
        val list = vbox()
        found.forEachIndexed { i, m ->
            val cb = CheckBox(this).apply {
                text = buildString {
                    append(m.id)
                    if (m.name.isNotBlank() && m.name != m.id) append("  (").append(m.name).append(")")
                    CustomProvider.caps(m).takeIf { it.isNotEmpty() }?.let { append("\n").append(it) }
                    if (m.id in have) append(UiLang.s("  • पहले से जुड़ा"))
                }
                textSize = 14f; setTextColor(t.text)
                setOnCheckedChangeListener { _, on -> chosen[i] = on; refresh() }
            }
            boxes.add(cb); list.addView(cb)
        }
        val sc = ScrollView(this).apply { addView(list) }
        body.addView(sc, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.5f).toInt()))
        dlg = AlertDialog.Builder(this)
            .setView(body)
            .setPositiveButton(UiLang.s("0 मॉडल जोड़ें")) { _, _ ->
                val pick = found.filterIndexed { i, _ -> chosen[i] }
                if (pick.isNotEmpty()) {
                    set { it.copy(models = CustomProvider.merge(it.models, pick)) }
                    renderModels()
                    status.text = UiLang.s("${pick.size} मॉडल जोड़े")
                }
            }
            .setNegativeButton(UiLang.s("रद्द करें"), null)
            .create()
        dlg.show()
        refresh()
    }

    // ------------------------------------------------------------------ सेव

    private fun save() {
        val why = vm.save()
        if (why.isNotEmpty()) { status.text = UiLang.s(why); toast(why); return }
        toast("सेव हो गया — ${d().name.trim()} अब सब मॉडल-चयन में है")
        setResult(RESULT_OK)
        finish()
    }

    // ------------------------------------------------------------------ छोटे औज़ार

    private fun label(s: String) {
        col.addView(TextView(this).apply {
            text = UiLang.s(s); textSize = 14.5f; setTypeface(typeface, Typeface.BOLD); setTextColor(t.text)
            setPadding(0, (14 * dp).toInt(), 0, (6 * dp).toInt())
        })
    }

    private fun section(s: String) {
        col.addView(TextView(this).apply {
            text = UiLang.s(s); textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(t.text)
            setPadding(0, (24 * dp).toInt(), 0, (4 * dp).toInt())
        })
    }

    private fun hint(s: String): TextView = TextView(this).apply {
        text = UiLang.s(s); textSize = 12.5f; setTextColor(t.sub); setPadding(0, (4 * dp).toInt(), 0, (2 * dp).toInt())
    }.also { col.addView(it) }

    private fun field(value: String, hintText: String) = EditText(this).apply {
        setText(value); hint = UiLang.s(hintText); textSize = 15f; isSingleLine = true
        background = com.dk.assistant.ui.Clay.inset(this@CustomProviderActivity, 18f, 3f)
        setTextColor(t.text); setHintTextColor(t.hint)
        val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }

    /** फ़ील्ड + हर अक्षर पर ड्राफ़्ट में. [after] = फ़ील्ड के नीचे वाला हिंट (पहले से जुड़ा) */
    private fun edit(value: String, hintText: String, after: View? = null, on: (String) -> Unit): EditText {
        val e = field(value, hintText)
        val at = after?.let { col.indexOfChild(it) } ?: -1
        if (at >= 0) col.addView(e, at, fullLp()) else col.addView(e, fullLp())
        watch(e, on)
        return e
    }

    private fun watch(e: EditText, on: (String) -> Unit) {
        e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) { on(s?.toString().orEmpty()) }
        })
    }

    private fun check(s: String, on: Boolean, change: (Boolean) -> Unit) = CheckBox(this).apply {
        text = UiLang.s(s); isChecked = on; textSize = 13f; setTextColor(t.text)
        setOnCheckedChangeListener { _, v -> change(v) }
    }

    private fun pill(s: String, accent: Boolean = false, on: (View) -> Unit) = TextView(this).apply {
        text = UiLang.s(s); textSize = 14f; gravity = Gravity.CENTER
        setTextColor(if (accent) 0xFFFFFFFF.toInt() else t.text)
        setBackgroundResource(if (accent) R.drawable.btn_accent else R.drawable.glass_pill)
        val p = (11 * dp).toInt(); setPadding(p + p / 2, p, p + p / 2, p)
        setOnClickListener { on(it) }
    }

    private fun hrow() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    private fun vbox() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun fullLp() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * dp).toInt() }
    private fun weightLp() = LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = (8 * dp).toInt(); marginEnd = (6 * dp).toInt() }
    private fun toast(s: String) = UiLang.toast(this, s, android.widget.Toast.LENGTH_SHORT).show()

    companion object {
        const val EXTRA_PID = "pid"
        /** [pid] null = नया प्रोवाइडर, नहीं तो उसे बदलना */
        fun open(c: Context, pid: String? = null) {
            c.startActivity(Intent(c, CustomProviderActivity::class.java).apply { pid?.let { putExtra(EXTRA_PID, it) } })
        }
    }
}
