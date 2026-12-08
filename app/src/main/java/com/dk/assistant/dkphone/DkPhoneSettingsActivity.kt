package com.dk.assistant.dkphone

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/**
 * "DK फ़ोन" सेटिंग - भूमिकाएँ, अनुमतियाँ, फ़ोटो, रिकॉर्डिंग, ब्लॉक, मैसेज।
 * यह स्क्रीन और DK फ़ोन का कोई भी हिस्सा किसी दूसरी सेवा पर निर्भर नहीं है।
 */
class DkPhoneSettingsActivity : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    companion object { private const val REQ_ROLE = 61; private const val REQ_PERMS = 62; private const val REQ_DEFAULT_PHOTO = 63 }

    private lateinit var col: LinearLayout
    private var player: MediaPlayer? = null
    private fun dp(v: Int) = Ice.dpi(this, v)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ice.styleWindow(this)
        val root = FrameLayout(this)
        root.addView(IceBackdrop(this), FrameLayout.LayoutParams(-1, -1))
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), Ice.statusInset(this@DkPhoneSettingsActivity) + dp(10), dp(16), dp(40)) }
        root.addView(ScrollView(this).apply { addView(col) }, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    override fun onResume() { super.onResume(); render() }
    override fun onDestroy() { player?.release(); super.onDestroy() }

    private fun render() {
        col.removeAllViews()
        col.addView(Ice.text(this, "DK फ़ोन", 28f, Ice.INK, true))
        col.addView(Ice.text(this, "डायलर, कॉल स्क्रीन, रिकॉर्डिंग, मैसेज और ब्लॉक - सिर्फ़ Android के आधिकारिक API से।", 13f, Ice.INK2).apply { setPadding(0, dp(4), 0, dp(8)) })
        col.addView(button("DK फ़ोन खोलें", Ice.BLUE) { startActivity(Intent(this, DkPhoneActivity::class.java)) })

        card("भूमिकाएँ") { box ->
            for (r in PhoneRoles.Role.values()) {
                val held = PhoneRoles.isHeld(this, r)
                val avail = PhoneRoles.available(this, r)
                box.addView(statusRow(r.title, when { held -> "✓ सेट है"; !avail -> "इस फ़ोन पर उपलब्ध नहीं"; else -> "सेट नहीं" }, held))
                if (!held && avail) box.addView(button(r.title, Ice.BLUE) { if (!PhoneRoles.request(this, r, REQ_ROLE)) toast("यह भूमिका यहाँ से नहीं माँगी जा सकी - फ़ोन की सेटिंग > डिफ़ॉल्ट ऐप्स में चुनें") })
            }
            if (Build.VERSION.SDK_INT < 29) hint(box, "Android 9 या पुराने पर 'कॉलर आईडी ऐप' भूमिका नहीं होती - अनजान/स्पैम कॉल अपने-आप काटना Android 10+ पर ही।")
        }

        card("अनुमतियाँ") { box ->
            val miss = PhoneRoles.missing(this)
            box.addView(statusRow("ज़रूरी अनुमतियाँ (${PhoneRoles.PERMISSIONS.size})", if (miss.isEmpty()) "✓ सब मिल गईं" else "${miss.size} बाकी", miss.isEmpty()))
            if (miss.isNotEmpty()) {
                hint(box, "बाकी: " + miss.joinToString { it.substringAfterLast('.') })
                box.addView(button("सारी अनुमतियाँ एक साथ दें", Ice.BLUE) { requestPermissions(PhoneRoles.PERMISSIONS, REQ_PERMS) })
            }
            val fs = PhoneRoles.canFullScreen(this)
            box.addView(statusRow("लॉक स्क्रीन पर पूरी कॉल स्क्रीन", if (fs) "✓ चालू" else "बंद (Android 14)", fs))
            if (!fs) box.addView(button("फ़ुल-स्क्रीन कॉल की अनुमति दें", Ice.BLUE) { runCatching { startActivity(PhoneRoles.fullScreenIntent(this)) } })
            val bat = PhoneRoles.batteryExempt(this)
            box.addView(statusRow("बैटरी छूट (बैकग्राउंड में न रुके)", if (bat) "✓ मिली" else "नहीं", bat))
            if (!bat) box.addView(button("बैटरी ऑप्टिमाइज़ेशन से छूट दें", Ice.BLUE) { runCatching { startActivity(PhoneRoles.batteryIntent(this)) }.onFailure { toast("यह फ़ोन यह स्क्रीन नहीं खोलने देता") } })
            hint(box, "कॉल और SMS सिस्टम खुद DK फ़ोन को देता है - DK की बाकी सेवाएँ बंद हों तब भी।")
        }

        card("कॉल स्क्रीन फ़ोटो") { box ->
            val has = DkPhotos.defaultFile(this).exists()
            hint(box, "क्रम: आपकी लगाई संपर्क-फ़ोटो → फ़ोन के संपर्क की फ़ोटो → यह डिफ़ॉल्ट फ़ोटो → नाम के अक्षर। किसी संपर्क की फ़ोटो: संपर्क पर लंबा दबाएँ, या कॉल के दौरान फ़ोटो पर लंबा दबाएँ।")
            box.addView(statusRow("डिफ़ॉल्ट फ़ोटो", if (has) "✓ लगी है" else "नहीं", has))
            box.addView(button(if (has) "डिफ़ॉल्ट फ़ोटो बदलें" else "डिफ़ॉल्ट फ़ोटो चुनें", Ice.BLUE) { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), REQ_DEFAULT_PHOTO) })
            if (has) box.addView(button("डिफ़ॉल्ट फ़ोटो हटाएँ", Ice.INK2) { DkPhotos.clear(this, null); render() })
        }

        card("कॉल रिकॉर्डिंग") { box ->
            switch(box, "हर कॉल अपने आप रिकॉर्ड करो", DkPhonePrefs.AUTO_RECORD, false)
            switch(box, "माइक से रिकॉर्डिंग पर स्पीकर अपने-आप चालू करो", DkPhonePrefs.SPEAKER_FOR_MIC, true)
            hint(box, "रिकॉर्डिंग चुपचाप होती है - कोई बीप नहीं, सामने वाले को कुछ सुनाई नहीं देता। स्रोत: VOICE_CALL → VOICE_COMMUNICATION → MIC। Android 9+ पर ज़्यादातर फ़ोन VOICE_CALL नहीं देते; तब सामने वाले की आवाज़ सिर्फ़ स्पीकर चालू होने पर (हल्की) आती है - कॉल स्क्रीन पर साफ़ लिखा दिखेगा। Android का हरा माइक-निशान दिखेगा, यह छुपाया नहीं जा सकता।")
            val files = DkRecordService.list(this)
            box.addView(Ice.text(this, "रिकॉर्डिंग (${files.size})", 15f, Ice.INK, true).apply { setPadding(0, dp(10), 0, dp(4)) })
            if (files.isEmpty()) hint(box, "अभी कोई रिकॉर्डिंग नहीं")
            files.take(100).forEach { f -> box.addView(recRow(f)) }
            if (files.isNotEmpty()) hint(box, "जगह: Android/data/${packageName}/files/CallRecordings")
        }

        card("कॉल ब्लॉक") { box ->
            val scr = PhoneRoles.isHeld(this, PhoneRoles.Role.SCREENING)
            if (!scr) hint(box, "⚠ नीचे के स्विच तभी काम करेंगे जब DK 'डिफ़ॉल्ट कॉलर आईडी ऐप' हो (ऊपर भूमिकाएँ)।")
            switch(box, "अनजान नंबर (सेव नहीं) की कॉल ब्लॉक करो", DkPhonePrefs.BLOCK_UNKNOWN, false)
            switch(box, "संदिग्ध/स्पैम कॉल ब्लॉक करो (140-सीरीज़ + आपके बताए स्पैम)", DkPhonePrefs.BLOCK_SPAM, false)
            switch(box, "सिर्फ़ सेव नंबर की कॉल आने दो (बाकी सब ब्लॉक)", DkPhonePrefs.BLOCK_ALL_BUT_SAVED, false)
            hint(box, "इमरजेंसी नंबर (112, 100, 108 ...) कभी ब्लॉक नहीं होते। ब्लॉक कॉल मिस्ड कॉल में नहीं, 'ब्लॉक की गई' सूची में दिखती हैं (Recents टैब में ऊपर)।")
            val n = DkPhonePrefs.blockedCalls(this).size
            box.addView(statusRow("ब्लॉक की गई कॉल", "$n", n == 0))
        }

        card("ब्लॉक लिस्ट (कॉल + SMS)") { box ->
            if (!DkBlock.canUseSystem(this)) hint(box, "सिस्टम ब्लॉक-लिस्ट (BlockedNumberContract) के लिए DK डिफ़ॉल्ट फ़ोन या मैसेज ऐप हो - तब तक DK अपनी सूची रखता है।")
            val et = EditText(this).apply { hint = "नंबर लिखें"; inputType = android.text.InputType.TYPE_CLASS_PHONE; setTextColor(Ice.INK); setHintTextColor(Ice.INK2) }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(et, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("जोड़ें", Ice.RED) {
                when (val r = DkBlock.block(this, et.text.toString())) {
                    DkBlock.Res.Ok -> toast("ब्लॉक किया"); DkBlock.Res.Emergency -> toast("इमरजेंसी नंबर ब्लॉक नहीं होता")
                    DkBlock.Res.Empty -> toast("नंबर लिखें"); is DkBlock.Res.LocalOnly -> toast(r.why)
                }
                render()
            }, LinearLayout.LayoutParams(-2, -2))
            box.addView(row)
            val list = DkBlock.list(this)
            if (list.isEmpty()) hint(box, "सूची खाली है")
            list.forEach { num ->
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
                r.addView(Ice.text(this, ContactsRepo.byNumber(this, num)?.name?.let { "$it ($num)" } ?: num, 15f, Ice.INK), LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(button("अनब्लॉक", Ice.INK2) { DkBlock.unblock(this, num); render() })
                box.addView(r)
            }
        }

        card("मैसेज") { box ->
            val sms = PhoneRoles.isHeld(this, PhoneRoles.Role.SMS)
            if (!sms) hint(box, "⚠ नए SMS की छँटाई, ब्लॉक और सूचना तभी जब DK 'डिफ़ॉल्ट मैसेज ऐप' हो।")
            switch(box, "स्कैम/स्पैम मैसेज अपने-आप ब्लॉक करो", DkPhonePrefs.SMS_AUTO_BLOCK, true)
            switch(box, "प्रमोशन वाले मैसेज छुपाओ", DkPhonePrefs.SMS_HIDE_PROMO, false)
            switch(box, "अनजान नंबर के मैसेज अलग फ़ोल्डर में", DkPhonePrefs.SMS_UNKNOWN_FOLDER, false)
            hint(box, "ब्लॉक मैसेज 'ब्लॉक/स्पैम फ़ोल्डर' में जाते हैं - कोई सूचना या आवाज़ नहीं। OTP और बैंक मैसेज कभी अपने-आप ब्लॉक नहीं होते (जब तक आप वह नंबर खुद ब्लॉक न करें)। MMS (फ़ोटो संदेश) अभी डाउनलोड नहीं होते।")
            box.addView(statusRow("ब्लॉक/स्पैम फ़ोल्डर", "${DkPhonePrefs.vault(this).size}", true))
        }
    }

    private fun recRow(f: File): View {
        val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(8)); background = Ice.glass(this@DkPhoneSettingsActivity, 14f, Ice.GLASS_STRONG) }
        r.addView(Ice.text(this, f.name, 14f, Ice.INK, true).apply { maxLines = 2 })
        r.addView(Ice.text(this, DateUtils.getRelativeTimeSpanString(f.lastModified()).toString() + " · " + Formatter.formatShortFileSize(this, f.length()), 12f, Ice.INK2))
        val acts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        acts.addView(small("▶ चलाएँ") { play(f) }); acts.addView(small("नाम बदलें") { rename(f) })
        acts.addView(small("शेयर") { share(f) }); acts.addView(small("हटाएँ", Ice.RED) {
            AlertDialog.Builder(this).setMessage("${f.name} हटाएँ?").setPositiveButton("हटाएँ") { _, _ -> f.delete(); render() }.setNegativeButton("रहने दें", null).show()
        })
        r.addView(acts)
        return FrameLayout(this).apply { setPadding(0, dp(3), 0, dp(3)); addView(r) }
    }

    private fun play(f: File) {
        player?.release()
        player = runCatching { MediaPlayer().apply { setDataSource(f.path); prepare(); start() } }.getOrNull()
        if (player == null) { toast("नहीं चला"); return }
        AlertDialog.Builder(this).setTitle(f.name).setMessage("चल रहा है...").setPositiveButton("रोकें") { _, _ -> player?.release(); player = null }
            .setOnDismissListener { player?.release(); player = null }.show()
    }

    private fun rename(f: File) {
        val et = EditText(this).apply { setText(f.nameWithoutExtension) }
        AlertDialog.Builder(this).setTitle("नया नाम").setView(et).setPositiveButton("ठीक") { _, _ ->
            val n = RecordRules.safeRename(et.text.toString()) ?: return@setPositiveButton toast("नाम ठीक नहीं")
            val to = File(f.parentFile, n)
            if (to.exists()) toast("इस नाम की फ़ाइल पहले से है") else if (!f.renameTo(to)) toast("नाम नहीं बदला")
            render()
        }.setNegativeButton("रहने दें", null).show()
    }

    private fun share(f: File) = runCatching {
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "रिकॉर्डिंग शेयर करें"))
    }.onFailure { toast("शेयर नहीं हुआ: ${it.message}") }

    // ---------------- छोटे हिस्से ----------------
    private fun card(title: String, body: (LinearLayout) -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Ice.glass(this@DkPhoneSettingsActivity, 22f); setPadding(dp(16), dp(14), dp(16), dp(14)) }
        box.addView(Ice.text(this, title, 18f, Ice.INK, true).apply { setPadding(0, 0, 0, dp(6)) })
        body(box)
        col.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
    }

    private fun statusRow(t: String, s: String, ok: Boolean) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6))
        addView(Ice.text(this@DkPhoneSettingsActivity, t, 15f, Ice.INK), LinearLayout.LayoutParams(0, -2, 1f))
        addView(Ice.text(this@DkPhoneSettingsActivity, s, 13f, if (ok) 0xFF15803D.toInt() else Ice.RED, true))
    }

    private fun hint(box: LinearLayout, t: String) = box.addView(Ice.text(this, t, 12.5f, Ice.INK2).apply { setPadding(0, dp(4), 0, dp(6)) })

    private fun switch(box: LinearLayout, t: String, key: String, def: Boolean) {
        box.addView(Switch(this).apply {
            text = t; textSize = 15f; setTextColor(Ice.INK); isChecked = DkPhonePrefs.on(this@DkPhoneSettingsActivity, key, def); setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, v -> DkPhonePrefs.set(this@DkPhoneSettingsActivity, key, v) }
        })
    }

    private fun button(t: String, color: Int, f: () -> Unit) = TextView(this).apply {
        text = t; textSize = 14f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        background = Ice.ripple(Ice.pill(this@DkPhoneSettingsActivity, color, 16f)); setPadding(dp(16), dp(11), dp(16), dp(11)); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
    }

    private fun small(t: String, color: Int = Ice.BLUE, f: () -> Unit) = TextView(this).apply {
        text = t; textSize = 12.5f; setTextColor(color); typeface = android.graphics.Typeface.DEFAULT_BOLD
        background = Ice.ripple(Ice.glass(this@DkPhoneSettingsActivity, 999f)); setPadding(dp(10), dp(6), dp(10), dp(6)); setOnClickListener { f() }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_DEFAULT_PHOTO && resultCode == RESULT_OK) {
            val u = data?.data ?: return
            toast(if (DkPhotos.save(this, u, null)) "डिफ़ॉल्ट फ़ोटो लग गई" else "फ़ोटो नहीं लगी")
        }
        if (requestCode == REQ_ROLE) toast(if (resultCode == RESULT_OK) "भूमिका सेट हो गई" else "भूमिका सेट नहीं हुई")
        render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults); render()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
