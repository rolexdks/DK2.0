package com.dk.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 30 नवंबर 2026 (मालिक: "लंबा टेक्स्ट डॉक में"): ऐप के अंदर डॉक स्क्रीन - सबसे ऊपर शीर्षक, "पूरा कॉपी करो", "फ़ाइल में सेव करो",
 * नीचे पूरा टेक्स्ट (चुनकर कॉपी हो). लंबा टेक्स्ट [LongText.chunks] हिस्सों में, स्क्रॉल के साथ जुड़ता जाता है (ऐप न अटके).
 * टेक्स्ट cache फ़ाइल में ([store]) - ऐप बंद-खुले तब भी गायब नहीं.
 */
class LongTextActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_ID = "lt_id"
        const val EXTRA_TITLE = "lt_title"
        /** "doc" (सिर्फ़ खोलो) / "file" (खुलते ही सेव का सवाल) / "both" */
        const val EXTRA_ACT = "lt_act"
        const val EXTRA_FMT = "lt_fmt"
        private const val KEEP = 30

        private fun dir(c: Context) = File(c.cacheDir, "longtext").apply { mkdirs() }

        /** टेक्स्ट cache में (Intent में बड़ा टेक्स्ट नहीं जाता) - id लौटाओ; पुराने [KEEP] से ज़्यादा = हटाओ */
        fun store(c: Context, text: String): String {
            val id = "t" + Integer.toHexString(text.hashCode()) + "_" + text.length
            val f = File(dir(c), "$id.txt")
            if (!f.exists()) f.writeText(text, Charsets.UTF_8)
            try {
                dir(c).listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
            } catch (e: Exception) { Quiet.note(e) }
            return id
        }

        fun load(c: Context, id: String): String? = try { File(dir(c), "$id.txt").takeIf { it.exists() }?.readText(Charsets.UTF_8) } catch (e: Exception) { Quiet.note(e); null }

        fun open(c: Context, text: String, title: String = LongText.title(text), act: LongText.Choice = LongText.Choice.DOC, fmt: LongText.Format? = null) {
            val i = Intent(c, LongTextActivity::class.java).putExtra(EXTRA_ID, store(c, text)).putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_ACT, act.name).apply { if (fmt != null) putExtra(EXTRA_FMT, fmt.name) }
            if (c !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(i)
        }
    }

    private val dp by lazy { resources.displayMetrics.density }
    private var text = ""
    private var docTitle = ""
    private lateinit var pages: LinearLayout
    private lateinit var scroll: ScrollView
    private var parts: List<String> = emptyList()
    private var shown = 0
    private var pendingFmt = LongText.Format.TXT
    private var pendingData: ByteArray? = null

    /** MediaStore न चले / पुराना Android = जगह खुद चुनें (SAF, कोई इजाज़त नहीं) */
    private val pick = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri -> uri?.let { writePicked(it) } }

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_ID).orEmpty()
        text = load(this, id).orEmpty()
        if (text.isBlank()) { UiLang.toast(this, "टेक्स्ट नहीं मिला - DK से फिर से माँगिए", Toast.LENGTH_LONG).show(); finish(); return }
        docTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { LongText.title(text) }
        parts = LongText.chunks(text)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        // टैबलेट पर बीच में, पढ़ने लायक चौड़ाई (फ़ोन = पूरी)
        val maxW = (760 * dp).toInt()
        val wide = resources.displayMetrics.widthPixels > maxW + (48 * dp).toInt()
        fun narrow() = LinearLayout.LayoutParams(if (wide) maxW else -1, -2).apply { gravity = Gravity.CENTER_HORIZONTAL }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.glass_card)
            val p = (14 * dp).toInt(); setPadding(p, p, p, p)
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(pill("←") { finish() }.apply { contentDescription = "वापस" }, LinearLayout.LayoutParams(-2, (40 * dp).toInt()).apply { marginEnd = (10 * dp).toInt() })
        head.addView(TextView(this).apply {
            text = docTitle; textSize = 18f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFFFFFFFF.toInt()); maxLines = 3
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(head)
        top.addView(TextView(this).apply {
            text = UiLang.s("लगभग ${LongText.words(this@LongTextActivity.text)} शब्द • ${parts.size} हिस्से"); textSize = 12.5f; setTextColor(0xB3FFFFFF.toInt())
            setPadding(0, (6 * dp).toInt(), 0, (8 * dp).toInt())
        })
        val acts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        acts.addView(pill("पूरा कॉपी करो", accent = true) { copyAll() }, btnLp())
        acts.addView(pill("फ़ाइल में सेव करो") { askFormat() }, btnLp())
        acts.addView(pill("शेयर करो") { shareText() }, btnLp())
        top.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(acts) })
        root.addView(top, narrow().apply { val m = (10 * dp).toInt(); setMargins(m, m, m, 0) })

        pages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (6 * dp).toInt(); setPadding(p, p, p, (40 * dp).toInt()) }
        scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(LinearLayout(this@LongTextActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(pages, narrow())
            })
            setOnScrollChangeListener { v, _, y, _, _ -> if (y + v.height * 2 >= pages.height) more(3) }
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        PlainLook.install(this)
        more(4)

        when (intent.getStringExtra(EXTRA_ACT)) {
            LongText.Choice.FILE.name, LongText.Choice.BOTH.name -> {
                val f = intent.getStringExtra(EXTRA_FMT)?.let { n -> LongText.Format.values().firstOrNull { it.name == n } }
                root.post { if (f != null) save(f) else askFormat() }
            }
        }
    }

    private fun btnLp() = LinearLayout.LayoutParams(-2, (44 * dp).toInt()).apply { marginEnd = (8 * dp).toInt() }

    /** अगले [n] हिस्से जोड़ो (हर हिस्सा अलग TextView = लंबा टेक्स्ट भी तेज़) */
    private fun more(n: Int) {
        var k = 0
        while (shown < parts.size && k < n) {
            pages.addView(TextView(this).apply {
                text = parts[shown]; textSize = 16f; setTextColor(0xFFFFFFFF.toInt()); setLineSpacing(0f, 1.3f); setTextIsSelectable(true)
                setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
            }, LinearLayout.LayoutParams(-1, -2))
            shown++; k++
        }
    }

    private fun pill(t: String, accent: Boolean = false, onClick: (View) -> Unit) = Button(this).apply {
        text = UiLang.s(t); isAllCaps = false; textSize = 14f; setTextColor(0xFFFFFFFF.toInt())
        setBackgroundResource(if (accent) R.drawable.btn_accent else R.drawable.glass_pill)
        minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
        val ph = (16 * dp).toInt(); setPadding(ph, (6 * dp).toInt(), ph, (6 * dp).toInt())
        setOnClickListener(onClick)
    }

    private fun toast(t: String, long: Boolean = false) = UiLang.toast(this, t, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    private fun copyAll() {
        try {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(docTitle, text))
            toast("पूरा टेक्स्ट कॉपी हो गया")
        } catch (e: Exception) {
            Quiet.note(e)
            toast("टेक्स्ट बहुत बड़ा है, एक साथ कॉपी नहीं हुआ - \"फ़ाइल में सेव करो\" से .txt बना लीजिए", true)
        }
    }

    private fun shareText() {
        try {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, docTitle).putExtra(Intent.EXTRA_TEXT, text.take(90_000))
            startActivity(Intent.createChooser(i, docTitle))
        } catch (e: Exception) { Quiet.note(e); toast("शेयर नहीं हो पाया") }
    }

    /** फ़ॉर्मेट चुनो: .txt (डिफ़ॉल्ट) / .docx / .pdf */
    private fun askFormat() {
        val all = LongText.Format.values()
        var sel = 0
        UiDialog(this).setTitle("किस फ़ॉर्मेट में सेव करूँ?")
            .setSingleChoiceItems(all.map { it.label }.toTypedArray(), 0) { _, w -> sel = w }
            .setPositiveButton("सेव करो") { _, _ -> save(all[sel]) }
            .setNegativeButton("रद्द", null).show()
    }

    private fun date() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    private fun save(f: LongText.Format) {
        val name = LongText.fileName(docTitle, date(), f)
        toast("फ़ाइल बना रही हूँ…")
        lifecycleScope.launch {
            val data = try { withContext(Dispatchers.Default) { LongTextFile.bytes(this@LongTextActivity, docTitle, text, f) } }
                catch (e: Exception) { DKLog.d("लंबा टेक्स्ट: ${f.ext} नहीं बनी: ${e.message}"); showError(e); return@launch }
            val saved = try { withContext(Dispatchers.IO) { LongTextFile.saveDownloads(this@LongTextActivity, name, f, data) } }
                catch (e: Exception) { DKLog.d("लंबा टेक्स्ट: Download में सेव नहीं: ${e.message}"); pendingFmt = f; pendingData = data; showError(e, name); return@launch }
            if (saved == null) { pendingFmt = f; pendingData = data; pick.launch(name); return@launch }
            DKLog.d("लंबा टेक्स्ट सेव: ${saved.where} (${data.size / 1024} KB)")
            done(saved.uri, saved.where, f)
        }
    }

    private fun writePicked(uri: Uri) {
        val data = pendingData ?: return
        val f = pendingFmt
        lifecycleScope.launch {
            try { withContext(Dispatchers.IO) { LongTextFile.write(this@LongTextActivity, uri, data) } }
            catch (e: Exception) { showError(e); return@launch }
            pendingData = null
            done(uri, "आपकी चुनी जगह", f)
        }
    }

    /** सेव हो गई: "खोलो" / "शेयर करो" */
    private fun done(uri: Uri, where: String, f: LongText.Format) {
        UiDialog(this).setTitle("फ़ाइल सेव हो गई").setMessage("$where\n\n${f.label}")
            .setPositiveButton("खोलो") { _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, f.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                catch (e: Exception) { Quiet.note(e); toast("इसे खोलने वाला ऐप फ़ोन में नहीं है - Files ऐप में Download/${LongTextFile.FOLDER} देखिए", true) }
            }
            .setNeutralButton("शेयर करो") { _, _ ->
                try {
                    val i = Intent(Intent.ACTION_SEND).setType(f.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(i, docTitle))
                } catch (e: Exception) { Quiet.note(e); toast("शेयर नहीं हो पाया") }
            }
            .setNegativeButton("ठीक है", null).show()
    }

    /** गलती = हिंदी में साफ़ संदेश; टेक्स्ट स्क्रीन पर ही रहता है; "जगह चुनकर सेव करो" का रास्ता */
    private fun showError(e: Throwable, name: String? = null) {
        val b = UiDialog(this).setTitle("सेव नहीं हुई").setMessage(LongTextFile.errorText(e))
            .setPositiveButton("पूरा कॉपी करो") { _, _ -> copyAll() }
        if (name != null && pendingData != null) b.setNeutralButton("जगह चुनकर सेव करो") { _, _ -> pick.launch(name) }
        b.setNegativeButton("ठीक है", null).show()
    }
}
