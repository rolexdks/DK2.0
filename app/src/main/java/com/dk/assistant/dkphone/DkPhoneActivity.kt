package com.dk.assistant.dkphone

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.dk.assistant.R
import java.util.concurrent.Executors

/**
 * "DK फ़ोन" - डायलर (की-पैड / हाल की कॉल / संपर्क / मैसेज)। Frosted Ice Glass डिज़ाइन।
 * DIAL / VIEW tel: इसी पर आते हैं (डिफ़ॉल्ट फ़ोन ऐप की ज़रूरत)।
 */
class DkPhoneActivity : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    companion object {
        private const val REQ_PERMS = 51
        private const val REQ_VOICE = 52
        private const val REQ_PHOTO = 53
        val io = Executors.newSingleThreadExecutor()
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var search: EditText
    private lateinit var favRow: LinearLayout
    private lateinit var favScroll: HorizontalScrollView
    private lateinit var body: FrameLayout
    private lateinit var banner: TextView
    private val tabViews = ArrayList<LinearLayout>()
    private var tab = 0
    private var dialed = StringBuilder()
    private lateinit var dialTv: TextView
    private lateinit var suggest: LinearLayout
    private var msgFilter: String = "ALL"
    private var photoFor: String? = null

    private var recents: List<CallLogRepo.Entry> = emptyList()
    private var contacts: List<ContactsRepo.Contact> = emptyList()
    private var threads: List<Pair<SmsRepo.Thread, SmsClassifier.Result>> = emptyList()

    private fun dp(v: Int) = Ice.dpi(this, v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ice.styleWindow(this)
        build()
        handleIntent(intent)
        if (PhoneRoles.missing(this).isNotEmpty() && b == null) requestPermissions(PhoneRoles.PERMISSIONS, REQ_PERMS)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handleIntent(i) }

    private fun handleIntent(i: Intent?) {
        val num = i?.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        if (!num.isNullOrBlank()) { dialed = StringBuilder(num); show(0) }
        else show(i?.getIntExtra("tab", tab) ?: tab)
    }

    override fun onResume() { super.onResume(); reload() }

    private fun build() {
        val root = FrameLayout(this)
        root.addView(IceBackdrop(this), FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), Ice.statusInset(this@DkPhoneActivity) + dp(8), dp(14), dp(10)) }
        root.addView(col, FrameLayout.LayoutParams(-1, -1))

        // खोज पट्टी
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Ice.glass(this@DkPhoneActivity, 999f, Ice.GLASS_STRONG); setPadding(dp(16), 0, dp(6), 0) }
        bar.addView(Ice.icon(this, R.drawable.dkp_search, Ice.INK2, 20))
        search = EditText(this).apply {
            hint = "नाम या नंबर खोजें"; background = null; textSize = 15f; setTextColor(Ice.INK); setHintTextColor(Ice.INK2); setSingleLine(); imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(10), dp(12), dp(6), dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) { renderTab() }
            })
        }
        bar.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(iconBtn(R.drawable.dkp_mic) { voiceSearch() })
        bar.addView(iconBtn(R.drawable.dkp_settings) { startActivity(Intent(this, DkPhoneSettingsActivity::class.java)) })
        col.addView(bar, LinearLayout.LayoutParams(-1, dp(52)))

        banner = Ice.text(this, "", 13f, Ice.INK, true).apply {
            background = Ice.glass(this@DkPhoneActivity, 16f, 0xCCFFF7E6.toInt()); setPadding(dp(14), dp(10), dp(14), dp(10)); visibility = View.GONE
            setOnClickListener { startActivity(Intent(this@DkPhoneActivity, DkPhoneSettingsActivity::class.java)) }
        }
        col.addView(banner, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        favRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(2), dp(10), dp(2), dp(4)) }
        favScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(favRow) }
        col.addView(favScroll, LinearLayout.LayoutParams(-1, -2))

        body = FrameLayout(this)
        col.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))

        // नीचे टैब
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = Ice.glass(this@DkPhoneActivity, 26f, Ice.GLASS_STRONG); setPadding(dp(4), dp(6), dp(4), dp(6)) }
        listOf(R.drawable.dkp_dialpad to "Keypad", R.drawable.dkp_recents to "Recents", R.drawable.dkp_person to "Contacts", R.drawable.dkp_message to "Messages").forEachIndexed { i, (ic, t) ->
            val v = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(4))
                addView(Ice.icon(this@DkPhoneActivity, ic, Ice.INK2, 22)); addView(Ice.text(this@DkPhoneActivity, t, 11f, Ice.INK2).apply { gravity = Gravity.CENTER })
                setOnClickListener { show(i) }
            }
            tabViews += v; tabs.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
        }
        col.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        setContentView(root)
    }

    private fun iconBtn(res: Int, f: () -> Unit) = ImageView(this).apply {
        setImageResource(res); imageTintList = ColorStateList.valueOf(Ice.INK2); val p = dp(10); setPadding(p, p, p, p)
        background = Ice.ripple(Ice.circleBg(0x00FFFFFF)); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    }

    private fun show(i: Int) {
        tab = i.coerceIn(0, 3)
        tabViews.forEachIndexed { k, v ->
            val on = k == tab
            v.background = if (on) Ice.pill(this, 0x333B82F6, 18f) else null
            ((v.getChildAt(0) as ImageView)).imageTintList = ColorStateList.valueOf(if (on) Ice.BLUE else Ice.INK2)
            (v.getChildAt(1) as TextView).setTextColor(if (on) Ice.BLUE else Ice.INK2)
        }
        renderTab()
    }

    private fun reload() {
        val held = PhoneRoles.isHeld(this, PhoneRoles.Role.DIALER)
        val missing = PhoneRoles.missing(this)
        banner.visibility = if (!held || missing.isNotEmpty()) View.VISIBLE else View.GONE
        banner.text = when {
            !held -> "DK अभी डिफ़ॉल्ट फ़ोन ऐप नहीं है - कॉल स्क्रीन/रिकॉर्डिंग के लिए यहाँ दबाकर सेट करें"
            else -> "कुछ अनुमतियाँ बाकी हैं (${missing.size}) - यहाँ दबाएँ"
        }
        io.execute {
            val r = CallLogRepo.recent(this)
            val ct = ContactsRepo.all(this, fresh = true)
            val th = SmsRepo.threads(this).map { it to SmsRepo.categorize(this, it.address, it.last.body) }
            h.post { recents = r; contacts = ct; threads = th; renderFavs(); renderTab() }
        }
    }

    private fun renderFavs() {
        favRow.removeAllViews()
        val favs = ContactsRepo.favourites(this)
        favScroll.visibility = if (favs.isEmpty()) View.GONE else View.VISIBLE
        for (f in favs.take(20)) {
            val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(6), 0, dp(6), 0) }
            val a = AvatarView(this); a.set(DkPhotos.thumb(this, f.number, f.photoUri), f.name, f.number)
            v.addView(a, LinearLayout.LayoutParams(dp(58), dp(58)))
            v.addView(Ice.text(this, f.name.split(" ").first(), 11f, Ice.INK).apply { maxLines = 1; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }, LinearLayout.LayoutParams(dp(64), -2))
            v.setOnClickListener { call(f.number) }
            v.setOnLongClickListener { contactMenu(f.name, f.number); true }
            favRow.addView(v)
        }
    }

    private fun q() = search.text?.toString() ?: ""

    private fun renderTab() {
        body.removeAllViews()
        favScroll.visibility = if (tab == 0 || tab == 2) (if (favRow.childCount > 0) View.VISIBLE else View.GONE) else View.GONE
        when (tab) {
            0 -> keypad()
            1 -> recentsTab()
            2 -> contactsTab()
            3 -> messagesTab()
        }
    }

    // ---------------- की-पैड ----------------
    private fun keypad() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        suggest = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(suggest, LinearLayout.LayoutParams(-1, 0, 1f))
        dialTv = Ice.text(this, dialed, 32f, Ice.INK, true).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dp(4), 0, dp(4)) }
        col.addView(dialTv, LinearLayout.LayoutParams(-1, -2))
        val pad = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Ice.glass(this@DkPhoneActivity, 28f); setPadding(dp(6), dp(6), dp(6), dp(6)) }
        val sub = mapOf('2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO", '7' to "PQRS", '8' to "TUV", '9' to "WXYZ", '0' to "+", '1' to " ")
        for (r in listOf("123", "456", "789", "*0#")) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (ch in r) {
                val k = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = Ice.ripple(Ice.pill(this@DkPhoneActivity, 0x00FFFFFF, 20f))
                    addView(Ice.text(this@DkPhoneActivity, ch.toString(), 26f, Ice.INK).apply { gravity = Gravity.CENTER })
                    addView(Ice.text(this@DkPhoneActivity, sub[ch] ?: " ", 9f, Ice.INK2).apply { gravity = Gravity.CENTER; letterSpacing = 0.2f })
                    setOnClickListener { dialed.append(ch); updateDial() }
                    if (ch == '0') setOnLongClickListener { dialed.append('+'); updateDial(); true }
                }
                row.addView(k, LinearLayout.LayoutParams(0, dp(58), 1f))
            }
            pad.addView(row)
        }
        col.addView(pad, LinearLayout.LayoutParams(-1, -2))
        val act = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, 0) }
        act.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        act.addView(Ice.roundButton(this, R.drawable.dkp_call, null, bg = Ice.GREEN, tint = Color.WHITE, size = 70) {
            val n = dialed.toString(); if (n.isBlank()) { recents.firstOrNull { it.kind == CallLogRepo.Kind.OUT }?.let { dialed = StringBuilder(it.number); updateDial() } } else call(n)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val bs = Ice.roundButton(this, R.drawable.dkp_backspace, null, bg = 0x00FFFFFF, tint = Ice.INK2, size = 54) { if (dialed.isNotEmpty()) { dialed.setLength(dialed.length - 1); updateDial() } }
        bs.getChildAt(0).setOnLongClickListener { dialed.setLength(0); updateDial(); true }
        act.addView(bs, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(act, LinearLayout.LayoutParams(-1, -2))
        body.addView(col, FrameLayout.LayoutParams(-1, -1))
        updateDial()
    }

    private fun updateDial() {
        if (!::dialTv.isInitialized) return
        dialTv.text = dialed
        suggest.removeAllViews()
        val d = dialed.toString().ifEmpty { q() }
        if (d.isEmpty()) return
        contacts.filter { PhoneRules.matches(d, it.name, it.number) }.take(3).forEach { c -> suggest.addView(personRow(c.name, c.number, c.photoUri, null) { call(c.number) }) }
    }

    // ---------------- हाल की कॉल ----------------
    private fun recentsTab() {
        val blocked = DkPhonePrefs.blockedCalls(this).size + recents.count { it.kind == CallLogRepo.Kind.BLOCKED }
        val list = recents.filter { it.kind != CallLogRepo.Kind.BLOCKED && PhoneRules.matches(q(), it.name, it.number) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (blocked > 0) col.addView(pillButton("ब्लॉक की गई कॉल ($blocked)", Ice.RED) { blockedCallsDialog() }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6); topMargin = dp(6) })
        val lv = IceList<CallLogRepo.Entry>(this) { e -> recentRow(e) }
        lv.items = list
        col.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        if (list.isEmpty()) col.addView(empty(if (PhoneRoles.has(this, android.Manifest.permission.READ_CALL_LOG)) "कोई कॉल नहीं" else "कॉल-लॉग की अनुमति दें (सेटिंग)"))
        body.addView(col)
    }

    private fun recentRow(e: CallLogRepo.Entry): View {
        val (ic, col, label) = when (e.kind) {
            CallLogRepo.Kind.IN -> Triple(R.drawable.dkp_call_in, Ice.GREEN, "आई")
            CallLogRepo.Kind.OUT -> Triple(R.drawable.dkp_call_out, Ice.BLUE, "गई")
            CallLogRepo.Kind.MISSED -> Triple(R.drawable.dkp_call_missed, Ice.RED, "मिस्ड")
            CallLogRepo.Kind.REJECTED -> Triple(R.drawable.dkp_call_end, Ice.AMBER, "काटी")
            else -> Triple(R.drawable.dkp_call, Ice.INK2, "")
        }
        val ct = ContactsRepo.byNumber(this, e.number)
        val name = ct?.name ?: e.name ?: e.number.ifEmpty { "छुपा नंबर" }
        val sub = "$label · " + DateUtils.getRelativeTimeSpanString(e.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) +
            (PhoneRules.shortDuration(e.durationSec).let { if (it.isEmpty()) "" else " · $it" })
        return personRow(name, e.number, ct?.photoUri, sub, nameColor = if (e.kind == CallLogRepo.Kind.MISSED) Ice.RED else Ice.INK, kindIcon = ic, kindColor = col,
            onLong = { recentMenu(e, name) }) { call(e.number) }
    }

    private fun recentMenu(e: CallLogRepo.Entry, name: String) {
        val opts = arrayOf("मैसेज भेजें", "संपर्क में सेव करें", "कॉल-लॉग से हटाएँ", "ब्लॉक करें", "स्पैम बताएँ", "नंबर कॉपी करें")
        AlertDialog.Builder(this).setTitle(name).setItems(opts) { _, i ->
            when (i) {
                0 -> openThread(e.number)
                1 -> saveContact(e.number)
                2 -> { if (CallLogRepo.delete(this, e.id)) reload() else toast("हटाने के लिए कॉल-लॉग लिखने की अनुमति चाहिए") }
                3 -> block(e.number)
                4 -> { DkPhonePrefs.markSpam(this, e.number, true); toast("स्पैम में जोड़ा - 'स्पैम कॉल ब्लॉक' चालू हो तो आगे कटेगी") }
                5 -> copy(e.number)
            }
        }.show()
    }

    private fun blockedCallsDialog() {
        val local = DkPhonePrefs.blockedCalls(this).map { "${it.number} · ${it.reason} · " + DateUtils.getRelativeTimeSpanString(it.time) }
        val sys = recents.filter { it.kind == CallLogRepo.Kind.BLOCKED }.map { "${it.number} · सिस्टम ब्लॉक · " + DateUtils.getRelativeTimeSpanString(it.time) }
        val all = (local + sys).toTypedArray()
        AlertDialog.Builder(this).setTitle("ब्लॉक की गई कॉल").setItems(all, null)
            .setPositiveButton("ठीक") { _, _ -> }.setNeutralButton("सूची साफ़ करें") { _, _ -> DkPhonePrefs.clearBlockedCalls(this); renderTab() }.show()
    }

    // ---------------- संपर्क ----------------
    private fun contactsTab() {
        val list = contacts.filter { PhoneRules.matches(q(), it.name, it.number) }
        val rows = ArrayList<Any>()
        var last = ""
        for (c in list) {
            val L = c.name.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
            if (L != last) { rows += L; last = L }
            rows += c
        }
        val lv = IceList<Any>(this) { r ->
            if (r is String) Ice.text(this, r, 13f, Ice.BLUE, true).apply { setPadding(dp(10), dp(10), 0, dp(2)) }
            else {
                val c = r as ContactsRepo.Contact
                val fav = c.starred || PhoneRules.key(c.number) in DkPhonePrefs.favKeys(this)
                personRow(c.name, c.number, c.photoUri, c.number, star = fav, onStar = { DkPhonePrefs.setFav(this, c.number, !fav); ContactsRepo.invalidate(); renderFavs(); renderTab() },
                    onLong = { contactMenu(c.name, c.number) }) { call(c.number) }
            }
        }
        lv.items = rows
        body.addView(lv)
        if (list.isEmpty()) body.addView(empty(if (PhoneRoles.has(this, android.Manifest.permission.READ_CONTACTS)) "कोई संपर्क नहीं" else "संपर्क की अनुमति दें (सेटिंग)"))
    }

    private fun contactMenu(name: String, number: String) {
        val opts = arrayOf("कॉल करें", "मैसेज भेजें", "कॉल-स्क्रीन फ़ोटो लगाएँ", "कॉल-स्क्रीन फ़ोटो हटाएँ", if (ContactsRepo.isFav(this, number)) "पसंदीदा से हटाएँ" else "पसंदीदा बनाएँ", "ब्लॉक करें")
        AlertDialog.Builder(this).setTitle(name).setItems(opts) { _, i ->
            when (i) {
                0 -> call(number)
                1 -> openThread(number)
                2 -> { photoFor = number; startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), REQ_PHOTO) }
                3 -> { DkPhotos.clear(this, number); toast("फ़ोटो हटाई") }
                4 -> { DkPhonePrefs.setFav(this, number, !ContactsRepo.isFav(this, number)); ContactsRepo.invalidate(); renderFavs(); renderTab() }
                5 -> block(number)
            }
        }.show()
    }

    // ---------------- मैसेज ----------------
    private fun messagesTab() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6)) }
        val hide = DkPhonePrefs.on(this, DkPhonePrefs.SMS_HIDE_PROMO)
        val unknownOn = DkPhonePrefs.on(this, DkPhonePrefs.SMS_UNKNOWN_FOLDER)
        val filters = buildList {
            SmsClassifier.Cat.values().forEach { add(it.name to it.label) }
            if (unknownOn) add("UNKNOWN" to "अनजान")
            add("VAULT" to "ब्लॉक/स्पैम फ़ोल्डर")
        }
        for ((k, t) in filters) {
            val on = msgFilter == k
            val color = when (k) { "BANK" -> Ice.GREEN; "SPAM", "VAULT" -> Ice.RED; else -> Ice.BLUE }
            chips.addView(Ice.text(this, t, 13f, if (on) Color.WHITE else Ice.INK, true).apply {
                background = if (on) Ice.pill(this@DkPhoneActivity, color) else Ice.glass(this@DkPhoneActivity, 999f, Ice.GLASS_STRONG)
                setPadding(dp(14), dp(7), dp(14), dp(7)); setOnClickListener { msgFilter = k; renderTab() }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        if (msgFilter == "VAULT") { vaultView(col); body.addView(col); return }

        val list = threads.filter { (t, r) ->
            val saved = ContactsRepo.isSaved(this, t.address)
            val unknownBox = unknownOn && !saved && r.cat == SmsClassifier.Cat.PERSONAL
            val okFilter = when (msgFilter) {
                "ALL" -> !(hide && r.cat == SmsClassifier.Cat.PROMO) && !unknownBox
                "UNKNOWN" -> unknownBox
                else -> r.cat.name == msgFilter
            }
            okFilter && PhoneRules.matches(q(), ContactsRepo.byNumber(this, t.address)?.name ?: t.address, t.address) || (okFilter && q().isNotEmpty() && t.last.body.contains(q(), true))
        }
        val lv = IceList<Pair<SmsRepo.Thread, SmsClassifier.Result>>(this) { (t, r) -> threadRow(t, r) }
        lv.items = list
        col.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        if (list.isEmpty()) col.addView(empty(if (PhoneRoles.has(this, android.Manifest.permission.READ_SMS)) "कोई मैसेज नहीं" else "SMS पढ़ने की अनुमति दें (सेटिंग)"))
        col.addView(pillButton("+ नया मैसेज", Ice.BLUE) { newMessage() }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END; topMargin = dp(6) })
        body.addView(col)
    }

    private fun threadRow(t: SmsRepo.Thread, r: SmsClassifier.Result): View {
        val ct = ContactsRepo.byNumber(this, t.address)
        val name = ct?.name ?: t.address
        val badge = when {
            r.cat == SmsClassifier.Cat.BANK && r.verified -> "✓ Verified" to Ice.GREEN
            r.cat == SmsClassifier.Cat.BANK -> "बैंक" to Ice.GREEN
            r.cat == SmsClassifier.Cat.SPAM -> "⚠ स्पैम" to Ice.RED
            r.cat == SmsClassifier.Cat.OTP -> "OTP ${r.otp ?: ""}" to Ice.BLUE
            r.cat == SmsClassifier.Cat.PROMO -> "प्रमोशन" to Ice.AMBER
            else -> null
        }
        val sub = (if (t.last.outgoing) "आप: " else "") + t.last.body.replace('\n', ' ')
        return personRow(name, t.address, ct?.photoUri, sub, badge = badge, unread = t.unread,
            time = DateUtils.getRelativeTimeSpanString(t.last.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
            onLong = { threadMenu(t, name) }) { startActivity(DkSmsThreadActivity.intent(this, t.address, t.threadId)) }
    }

    private fun threadMenu(t: SmsRepo.Thread, name: String) {
        val opts = arrayOf("श्रेणी बदलें", "नंबर ब्लॉक करें", "बातचीत हटाएँ", "कॉल करें")
        AlertDialog.Builder(this).setTitle(name).setItems(opts) { _, i ->
            when (i) {
                0 -> {
                    val cats = SmsClassifier.Cat.values().filter { it != SmsClassifier.Cat.ALL }
                    AlertDialog.Builder(this).setTitle("श्रेणी ($name)").setItems((cats.map { it.label } + "अपने-आप (DK तय करे)").toTypedArray()) { _, k ->
                        DkPhonePrefs.setCatOverride(this, t.address, cats.getOrNull(k)); toast("याद रखा"); reload()
                    }.show()
                }
                1 -> block(t.address)
                2 -> { if (SmsRepo.deleteThread(this, t.threadId)) reload() else toast("हटाने के लिए DK को डिफ़ॉल्ट मैसेज ऐप बनाइए") }
                3 -> call(t.address)
            }
        }.show()
    }

    private fun vaultView(col: LinearLayout) {
        val list = DkPhonePrefs.vault(this)
        val lv = IceList<DkPhonePrefs.VaultSms>(this) { v ->
            personRow(v.sender, v.sender, null, v.body.replace('\n', ' '), badge = "ब्लॉक" to Ice.RED,
                time = DateUtils.getRelativeTimeSpanString(v.time).toString(), onLong = null) {
                AlertDialog.Builder(this).setTitle(v.sender).setMessage(v.body)
                    .setPositiveButton("स्पैम नहीं है") { _, _ ->
                        DkPhonePrefs.vaultRemove(this, v.id); DkPhonePrefs.setCatOverride(this, v.sender, SmsClassifier.Cat.PERSONAL)
                        DkPhonePrefs.markSpam(this, v.sender, false)
                        if (SmsRepo.insertInbox(this, v.sender, v.body, v.time) == null) toast("इनबॉक्स में डालने के लिए DK डिफ़ॉल्ट मैसेज ऐप हो")
                        reload()
                    }
                    .setNegativeButton("हमेशा के लिए हटाएँ") { _, _ -> DkPhonePrefs.vaultRemove(this, v.id); renderTab() }
                    .setNeutralButton("बंद", null).show()
            }
        }
        lv.items = list
        col.addView(lv, LinearLayout.LayoutParams(-1, 0, 1f))
        if (list.isEmpty()) col.addView(empty("कोई ब्लॉक/स्पैम मैसेज नहीं"))
    }

    private fun newMessage() {
        val et = EditText(this).apply { hint = "नंबर"; inputType = android.text.InputType.TYPE_CLASS_PHONE }
        AlertDialog.Builder(this).setTitle("नया मैसेज").setView(et).setPositiveButton("आगे") { _, _ ->
            val n = et.text.toString().trim(); if (n.isNotEmpty()) openThread(n)
        }.setNegativeButton("रहने दें", null).show()
    }

    // ---------------- साझा पंक्ति ----------------
    private fun personRow(
        name: String, number: String, photo: String?, sub: String?, nameColor: Int = Ice.INK, kindIcon: Int? = null, kindColor: Int = Ice.INK2,
        star: Boolean? = null, onStar: (() -> Unit)? = null, badge: Pair<String, Int>? = null, unread: Int = 0, time: String? = null,
        onLong: (() -> Unit)? = null, onTap: () -> Unit,
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(9), dp(10), dp(9))
            background = Ice.ripple(Ice.glass(this@DkPhoneActivity, 18f))
            setOnClickListener { onTap() }; if (onLong != null) setOnLongClickListener { onLong(); true }
            layoutParams = android.widget.AbsListView.LayoutParams(-1, -2)
        }
        val a = AvatarView(this); a.set(DkPhotos.thumb(this, number, photo), name.takeIf { it.any { ch -> ch.isLetter() } }, number)
        row.addView(a, LinearLayout.LayoutParams(dp(46), dp(46)))
        val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(6), 0) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ice.text(this, name, 16f, nameColor, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
        if (badge != null) top.addView(Ice.text(this, badge.first, 10f, Color.WHITE, true).apply { background = Ice.pill(this@DkPhoneActivity, badge.second); setPadding(dp(7), dp(2), dp(7), dp(2)) })
        mid.addView(top)
        if (!sub.isNullOrEmpty()) {
            val s = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            if (kindIcon != null) s.addView(Ice.icon(this, kindIcon, kindColor, 14))
            s.addView(Ice.text(this, (if (kindIcon != null) " " else "") + sub, 13f, if (unread > 0) Ice.INK else Ice.INK2, unread > 0).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            mid.addView(s)
        }
        row.addView(mid, LinearLayout.LayoutParams(0, -2, 1f))
        if (time != null || unread > 0) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
            if (time != null) r.addView(Ice.text(this, time, 11f, Ice.INK2))
            if (unread > 0) r.addView(Ice.text(this, "$unread", 11f, Color.WHITE, true).apply { background = Ice.pill(this@DkPhoneActivity, Ice.BLUE); setPadding(dp(7), dp(1), dp(7), dp(1)) })
            row.addView(r)
        }
        if (star != null) row.addView(ImageView(this).apply {
            setImageResource(R.drawable.dkp_star); imageTintList = ColorStateList.valueOf(if (star) Ice.AMBER else 0x5514233A)
            val p = dp(8); setPadding(p, p, p, p); setOnClickListener { onStar?.invoke() }; contentDescription = "पसंदीदा"
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        else if (kindIcon != null) row.addView(ImageView(this).apply {
            setImageResource(R.drawable.dkp_call); imageTintList = ColorStateList.valueOf(Ice.GREEN); val p = dp(9); setPadding(p, p, p, p)
            setOnClickListener { onTap() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val wrap = FrameLayout(this).apply { setPadding(0, dp(3), 0, dp(3)); layoutParams = android.widget.AbsListView.LayoutParams(-1, -2) }
        row.layoutParams = FrameLayout.LayoutParams(-1, -2)
        wrap.addView(row)
        return wrap
    }

    private fun pillButton(t: String, color: Int, f: () -> Unit) = Ice.text(this, t, 13f, Color.WHITE, true).apply {
        background = Ice.ripple(Ice.pill(this@DkPhoneActivity, color)); setPadding(dp(16), dp(9), dp(16), dp(9)); setOnClickListener { f() }
    }

    private fun empty(t: String) = Ice.text(this, t, 14f, Ice.INK2).apply { gravity = Gravity.CENTER; setPadding(0, dp(30), 0, dp(30)) }

    // ---------------- काम ----------------
    private fun call(number: String) {
        if (number.isBlank()) return
        if (DkPhoneApi.placeCall(this, number)) return
        // CALL_PHONE अनुमति नहीं - सिस्टम डायलर में नंबर भर दो
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))) }
        toast("कॉल के लिए अनुमति दें (DK फ़ोन सेटिंग)")
    }

    private fun openThread(number: String) = startActivity(DkSmsThreadActivity.intent(this, number, 0))

    private fun saveContact(number: String) = runCatching {
        startActivity(Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE).putExtra(ContactsContract.Intents.Insert.PHONE, number))
    }

    private fun block(number: String) {
        when (val r = DkBlock.block(this, number)) {
            DkBlock.Res.Ok -> toast("ब्लॉक किया (कॉल और SMS दोनों)")
            DkBlock.Res.Emergency -> toast("इमरजेंसी नंबर ब्लॉक नहीं किया जा सकता")
            DkBlock.Res.Empty -> toast("नंबर नहीं है")
            is DkBlock.Res.LocalOnly -> toast(r.why)
        }
    }

    private fun copy(s: String) {
        getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("number", s)); toast("कॉपी हुआ")
    }

    private fun voiceSearch() = runCatching {
        startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "नाम या नंबर बोलिए"), REQ_VOICE)
    }.onFailure { toast("आवाज़ से खोज इस फ़ोन पर नहीं है") }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_VOICE -> data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { search.setText(it); if (tab == 0) show(2) }
            REQ_PHOTO -> { val u = data?.data ?: return; if (DkPhotos.save(this, u, photoFor)) toast("फ़ोटो लग गई - कॉल पर दिखेगी") else toast("फ़ोटो नहीं लगी"); reload() }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults); reload()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
