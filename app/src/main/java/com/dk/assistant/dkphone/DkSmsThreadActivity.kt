package com.dk.assistant.dkphone

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import com.dk.assistant.R

/** एक बातचीत - पढ़ें, जवाब दें। SEND / SENDTO (sms:, smsto:, mms:, mmsto:) भी यहीं आते हैं। */
class DkSmsThreadActivity : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    companion object {
        fun intent(c: Context, address: String, threadId: Long) = Intent(c, DkSmsThreadActivity::class.java).putExtra("addr", address).putExtra("tid", threadId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private val h = Handler(Looper.getMainLooper())
    private var addr = ""
    private var tid = 0L
    private lateinit var list: IceList<SmsRepo.Msg>
    private lateinit var input: EditText
    private fun dp(v: Int) = Ice.dpi(this, v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ice.styleWindow(this)
        val i = intent
        addr = i.getStringExtra("addr") ?: i.data?.schemeSpecificPart?.substringBefore('?')?.split(',', ';')?.firstOrNull()?.trim() ?: ""
        tid = i.getLongExtra("tid", 0L)
        val preset = i.getStringExtra(Intent.EXTRA_TEXT) ?: i.getStringExtra("sms_body") ?: i.data?.getQueryParameterSafe("body")
        build(preset)
        if (addr.isEmpty()) askNumber()
    }

    private fun android.net.Uri.getQueryParameterSafe(k: String) = runCatching { if (isHierarchical) getQueryParameter(k) else schemeSpecificPart.substringAfter("?$k=", "").ifEmpty { null } }.getOrNull()

    private fun build(preset: String?) {
        val root = FrameLayout(this)
        root.addView(IceBackdrop(this), FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), Ice.statusInset(this@DkSmsThreadActivity) + dp(6), dp(12), dp(10)) }
        root.addView(col, FrameLayout.LayoutParams(-1, -1))
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Ice.glass(this@DkSmsThreadActivity, 22f, Ice.GLASS_STRONG); setPadding(dp(4), dp(6), dp(8), dp(6)) }
        top.addView(btn(R.drawable.dkp_back) { finish() })
        val ct = ContactsRepo.byNumber(this, addr)
        val av = AvatarView(this); av.set(DkPhotos.thumb(this, addr, ct?.photoUri), ct?.name, addr)
        top.addView(av, LinearLayout.LayoutParams(dp(40), dp(40)))
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        names.addView(Ice.text(this, ct?.name ?: addr.ifEmpty { "नया मैसेज" }, 16f, Ice.INK, true))
        val res = SmsRepo.categorize(this, addr, "")
        val catLabel = if (SmsClassifier.isBankSender(addr)) "✓ सत्यापित बैंक/वित्त" else if (ct != null) addr else res.cat.label
        names.addView(Ice.text(this, catLabel, 12f, if (SmsClassifier.isBankSender(addr)) Ice.GREEN else Ice.INK2))
        top.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        if (addr.none { it.isLetter() }) top.addView(btn(R.drawable.dkp_call, Ice.GREEN) { DkPhoneApi.placeCall(this, addr) })
        top.addView(btn(R.drawable.dkp_more) { menu() })
        col.addView(top, LinearLayout.LayoutParams(-1, -2))

        list = IceList(this) { m -> bubble(m) }
        list.transcriptMode = android.widget.AbsListView.TRANSCRIPT_MODE_ALWAYS_SCROLL; list.isStackFromBottom = true
        col.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Ice.glass(this@DkSmsThreadActivity, 26f, Ice.GLASS_STRONG); setPadding(dp(14), dp(4), dp(4), dp(4)) }
        input = EditText(this).apply { hint = "मैसेज लिखें"; background = null; setTextColor(Ice.INK); setHintTextColor(Ice.INK2); maxLines = 5; textSize = 15f; preset?.let { setText(it) } }
        bar.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(ImageView(this).apply {
            setImageResource(R.drawable.dkp_send); imageTintList = ColorStateList.valueOf(Color.WHITE); val p = dp(11); setPadding(p, p, p, p)
            background = Ice.ripple(Ice.circleBg(Ice.BLUE)); setOnClickListener { send() }; contentDescription = "भेजें"
        }, LinearLayout.LayoutParams(dp(46), dp(46)))
        col.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        if (addr.any { it.isLetter() }) { input.isEnabled = false; input.hint = "इस भेजने वाले को जवाब नहीं जा सकता" }
        setContentView(root)
    }

    private fun btn(res: Int, tint: Int = Ice.INK, f: () -> Unit) = ImageView(this).apply {
        setImageResource(res); imageTintList = ColorStateList.valueOf(tint); val p = dp(10); setPadding(p, p, p, p)
        background = Ice.ripple(Ice.circleBg(0x00FFFFFF)); setOnClickListener { f() }; layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    }

    private fun bubble(m: SmsRepo.Msg): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = if (m.outgoing) Gravity.END else Gravity.START; setPadding(dp(4), dp(4), dp(4), dp(4)); layoutParams = android.widget.AbsListView.LayoutParams(-1, -2) }
        val failed = m.type == android.provider.Telephony.Sms.MESSAGE_TYPE_FAILED
        val tv = Ice.text(this, m.body, 15f, if (m.outgoing) Color.WHITE else Ice.INK).apply {
            background = if (m.outgoing) Ice.pill(this@DkSmsThreadActivity, if (failed) Ice.RED else Ice.BLUE, 18f) else Ice.glass(this@DkSmsThreadActivity, 18f, Ice.GLASS_STRONG)
            setPadding(dp(14), dp(9), dp(14), dp(9)); maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt(); setTextIsSelectable(true)
        }
        wrap.addView(tv, LinearLayout.LayoutParams(-2, -2))
        val otp = if (!m.outgoing) SmsClassifier.extractOtp(m.body) else null
        val meta = DateUtils.formatDateTime(this, m.time, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH) + if (failed) " · नहीं गया" else ""
        wrap.addView(Ice.text(this, meta + if (otp != null) "   ⧉ OTP कॉपी" else "", 11f, if (otp != null) Ice.BLUE else Ice.INK2).apply {
            setPadding(dp(6), dp(2), dp(6), 0)
            if (otp != null) setOnClickListener { copy(otp) }
        })
        tv.setOnLongClickListener {
            AlertDialog.Builder(this).setItems(arrayOf("कॉपी करें", "हटाएँ")) { _, i ->
                if (i == 0) copy(m.body) else if (SmsRepo.deleteMessage(this, m.id)) load() else toast("हटाने के लिए DK डिफ़ॉल्ट मैसेज ऐप हो")
            }.show(); true
        }
        return wrap
    }

    private fun copy(s: String) {
        getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("sms", s)); toast("कॉपी हुआ")
    }

    override fun onResume() { super.onResume(); load() }

    private fun load() {
        if (addr.isEmpty()) return
        DkPhoneActivity.io.execute {
            if (tid <= 0) tid = SmsRepo.threadIdFor(this, addr)
            val msgs = SmsRepo.messages(this, tid, addr)
            SmsRepo.markRead(this, tid)
            h.post { list.items = msgs }
        }
        NotificationManagerCompat.from(this).cancel(78000 + (PhoneRules.key(addr).ifEmpty { addr }.hashCode() and 0x3ff))
    }

    private fun send() {
        val t = input.text.toString().trim()
        if (t.isEmpty() || addr.isEmpty()) return
        if (!SmsRepo.send(this, addr, t)) { toast("SMS नहीं गया - SMS भेजने की अनुमति देखें"); return }
        input.setText("")
        if (!SmsRepo.isDefault(this)) toast("भेजा। (DK डिफ़ॉल्ट मैसेज ऐप नहीं है, इसलिए यह भेजा मैसेज यहाँ नहीं दिखेगा)")
        h.postDelayed({ load() }, 700)
    }

    private fun menu() {
        val opts = arrayOf("नंबर ब्लॉक करें", "श्रेणी बदलें", "संपर्क में सेव करें")
        AlertDialog.Builder(this).setItems(opts) { _, i ->
            when (i) {
                0 -> toast(when (val r = DkBlock.block(this, addr)) { DkBlock.Res.Ok -> "ब्लॉक किया"; DkBlock.Res.Emergency -> "इमरजेंसी नंबर ब्लॉक नहीं होता"; DkBlock.Res.Empty -> "नंबर नहीं"; is DkBlock.Res.LocalOnly -> r.why })
                1 -> {
                    val cats = SmsClassifier.Cat.values().filter { it != SmsClassifier.Cat.ALL }
                    AlertDialog.Builder(this).setItems((cats.map { it.label } + "अपने-आप").toTypedArray()) { _, k -> DkPhonePrefs.setCatOverride(this, addr, cats.getOrNull(k)); toast("याद रखा") }.show()
                }
                2 -> runCatching { startActivity(Intent(Intent.ACTION_INSERT).setType(android.provider.ContactsContract.Contacts.CONTENT_TYPE).putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, addr)) }
            }
        }.show()
    }

    private fun askNumber() {
        val et = EditText(this).apply { hint = "नंबर"; inputType = android.text.InputType.TYPE_CLASS_PHONE }
        AlertDialog.Builder(this).setTitle("किसे भेजें?").setView(et).setCancelable(false)
            .setPositiveButton("आगे") { _, _ -> val n = et.text.toString().trim(); if (n.isEmpty()) finish() else startActivity(intent(this, n, 0).putExtra(Intent.EXTRA_TEXT, input.text.toString())).also { finish() } }
            .setNegativeButton("रहने दें") { _, _ -> finish() }.show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
