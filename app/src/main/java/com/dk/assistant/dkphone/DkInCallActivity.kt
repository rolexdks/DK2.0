package com.dk.assistant.dkphone

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.telecom.Call
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.dk.assistant.R

/**
 * कॉल स्क्रीन - आने वाली (स्वाइप से उठाएँ/काटें), बाहर जाती / चालू (म्यूट, की-पैड, स्पीकर, होल्ड, रिकॉर्ड)।
 * लॉक स्क्रीन के ऊपर भी खुलती है। सब कुछ CallHub (Telecom API) से - कोई स्क्रीन-क्लिक नहीं।
 */
class DkInCallActivity : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    companion object {
        fun intent(c: Context) = Intent(c, DkInCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
        fun open(c: Context) { runCatching { c.startActivity(intent(c)) } }
        private const val PICK_PHOTO = 41
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var avatar: AvatarView
    private lateinit var nameTv: TextView
    private lateinit var numTv: TextView
    private lateinit var cityTv: TextView
    private lateinit var stateTv: TextView
    private lateinit var recPill: LinearLayout
    private lateinit var recTv: TextView
    private lateinit var noteTv: TextView
    private lateinit var incomingBox: LinearLayout
    private lateinit var ongoingBox: LinearLayout
    private lateinit var keypadBox: LinearLayout
    private lateinit var swipe: SwipeAnswerView
    private val toggles = HashMap<String, ImageView>()
    private var shownNumber: String? = null
    private var endedAt = 0L
    private var sr: SpeechRecognizer? = null

    private val listener: () -> Unit = { render() }
    private val tick = object : Runnable { override fun run() { render(); h.postDelayed(this, 1000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Ice.styleWindow(this)
        build()
    }

    private fun dp(v: Int) = Ice.dpi(this, v)

    private fun build() {
        val root = FrameLayout(this)
        root.addView(IceBackdrop(this), FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(20), Ice.statusInset(this@DkInCallActivity) + dp(16), dp(20), dp(28)) }
        root.addView(col, FrameLayout.LayoutParams(-1, -1))

        col.addView(Ice.text(this, "DK फ़ोन", 13f, Ice.INK2, true))
        stateTv = Ice.text(this, "", 16f, Ice.INK2).apply { setPadding(0, dp(4), 0, 0) }
        col.addView(stateTv)
        recPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(5), dp(14), dp(5))
            background = Ice.glass(this@DkInCallActivity, 999f, Ice.GLASS_STRONG); visibility = View.GONE
            addView(View(this@DkInCallActivity).apply { background = Ice.circleBg(Ice.RED) }, LinearLayout.LayoutParams(dp(10), dp(10)))
            recTv = Ice.text(this@DkInCallActivity, "  REC 0:00", 13f, Ice.RED, true); addView(recTv)
        }
        col.addView(recPill, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })

        avatar = AvatarView(this).apply {
            setOnLongClickListener { pickPhoto(); true }
            contentDescription = "फ़ोटो (लंबा दबाएँ = बदलें)"
        }
        col.addView(avatar, LinearLayout.LayoutParams(dp(230), dp(230)).apply { topMargin = dp(14) })
        nameTv = Ice.text(this, "", 30f, Ice.INK, true).apply { gravity = Gravity.CENTER; maxLines = 2 }
        col.addView(nameTv, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        numTv = Ice.text(this, "", 16f, Ice.INK2).apply { gravity = Gravity.CENTER }
        col.addView(numTv, LinearLayout.LayoutParams(-1, -2))
        cityTv = Ice.text(this, "", 14f, Ice.INK2).apply { gravity = Gravity.CENTER }
        col.addView(cityTv, LinearLayout.LayoutParams(-1, -2))
        noteTv = Ice.text(this, "", 12f, Ice.AMBER).apply { gravity = Gravity.CENTER; visibility = View.GONE; setPadding(dp(8), dp(6), dp(8), 0) }
        col.addView(noteTv, LinearLayout.LayoutParams(-1, -2))

        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        // ---- आने वाली ----
        incomingBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val two = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        two.addView(chip(R.drawable.dkp_alarm, "Remind Me") { remindMe() }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) })
        two.addView(chip(R.drawable.dkp_message, "Message") { quickMessage() }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(8) })
        incomingBox.addView(two)
        swipe = SwipeAnswerView(this, onAnswer = { if (!DkPhoneApi.answer()) toast("कॉल नहीं उठी") }, onDecline = { DkPhoneApi.decline() })
        incomingBox.addView(swipe, LinearLayout.LayoutParams(-1, dp(80)).apply { topMargin = dp(18) })
        col.addView(incomingBox, LinearLayout.LayoutParams(-1, -2))

        // ---- चालू / बाहर जाती ----
        ongoingBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        keypadBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; background = Ice.glass(this@DkInCallActivity, 24f); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        buildDtmf(keypadBox)
        ongoingBox.addView(keypadBox, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        val grid = GridLayout(this).apply { columnCount = 3; background = Ice.glass(this@DkInCallActivity, 28f); setPadding(dp(8), dp(16), dp(8), dp(8)) }
        fun cell(key: String, icon: Int, label: String, f: () -> Unit) {
            val v = Ice.roundButton(this, icon, label) { f() }
            toggles[key] = v.getChildAt(0) as ImageView
            grid.addView(v, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0; bottomMargin = dp(10) })
        }
        cell("mute", R.drawable.dkp_mic_off, "Mute") { DkPhoneApi.mute(); render() }
        cell("keypad", R.drawable.dkp_dialpad, "Keypad") { keypadBox.visibility = if (keypadBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE; render() }
        cell("speaker", R.drawable.dkp_speaker, "Speaker") { DkPhoneApi.speaker(); render() }
        cell("add", R.drawable.dkp_add_call, "Add Call") { startActivity(Intent(this, DkPhoneActivity::class.java).putExtra("tab", 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        cell("video", R.drawable.dkp_video, "Video Call") { toast("वीडियो कॉल अभी DK फ़ोन में नहीं है (सिर्फ़ आवाज़ वाली कॉल)") }
        cell("hold", R.drawable.dkp_pause, "Hold") { DkPhoneApi.hold(); render() }
        ongoingBox.addView(grid, LinearLayout.LayoutParams(-1, -2))

        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(18), 0, 0) }
        val rec = Ice.roundButton(this, R.drawable.dkp_record, "Record", size = 56) { DkPhoneApi.record(this); h.postDelayed({ render() }, 400) }
        toggles["record"] = rec.getChildAt(0) as ImageView
        bottom.addView(rec, LinearLayout.LayoutParams(0, -2, 1f))
        bottom.addView(Ice.roundButton(this, R.drawable.dkp_call_end, null, bg = Ice.RED, tint = Color.WHITE, size = 76) { DkPhoneApi.end() }, LinearLayout.LayoutParams(0, -2, 1f))
        val mic = Ice.roundButton(this, R.drawable.dkp_mic, "आवाज़ से", size = 56) { listenVoice() }
        bottom.addView(mic, LinearLayout.LayoutParams(0, -2, 1f))
        ongoingBox.addView(bottom, LinearLayout.LayoutParams(-1, -2))
        col.addView(ongoingBox, LinearLayout.LayoutParams(-1, -2))

        setContentView(root)
    }

    private fun chip(icon: Int, label: String, f: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        background = Ice.ripple(Ice.glass(this@DkInCallActivity, 999f, Ice.GLASS_STRONG))
        addView(Ice.icon(this@DkInCallActivity, icon, Ice.INK, 20))
        addView(Ice.text(this@DkInCallActivity, "  $label", 15f, Ice.INK, true))
        setOnClickListener { f() }
    }

    private fun buildDtmf(box: LinearLayout) {
        val keys = listOf("123", "456", "789", "*0#")
        for (r in keys) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (ch in r) row.addView(TextView(this).apply {
                text = ch.toString(); textSize = 24f; setTextColor(Ice.INK); gravity = Gravity.CENTER
                background = Ice.ripple(Ice.circleBg(0x00FFFFFF)); setOnClickListener { DkPhoneApi.dtmf(ch) }
            }, LinearLayout.LayoutParams(0, dp(54), 1f))
            box.addView(row)
        }
    }

    override fun onStart() { super.onStart(); CallHub.addListener(listener); h.post(tick) }
    override fun onStop() { CallHub.removeListener(listener); h.removeCallbacks(tick); super.onStop() }
    override fun onDestroy() { sr?.destroy(); super.onDestroy() }

    private fun render() {
        val call = CallHub.primary()
        if (call == null) {
            if (endedAt == 0L) { endedAt = System.currentTimeMillis(); stateTv.text = "कॉल ख़त्म"; avatar.pulse = false; h.postDelayed({ finishAndRemoveTask() }, 1200) }
            incomingBox.visibility = View.GONE; ongoingBox.visibility = View.GONE; recPill.visibility = View.GONE
            return
        }
        endedAt = 0L
        val st = CallHub.stateOf(call)
        val num = CallHub.number(call)
        if (num != shownNumber) {
            shownNumber = num
            val ct = ContactsRepo.byNumber(this, num)
            nameTv.text = ct?.name ?: num.ifEmpty { "छुपा नंबर" }
            numTv.text = if (ct != null) num else ""
            cityTv.text = ct?.let { ContactsRepo.city(this, it.id) } ?: if (ct == null && num.isNotEmpty()) "सेव नहीं है" else ""
            avatar.set(DkPhotos.resolve(this, num, ct?.photoUri), ct?.name, num)
            swipe.reset()
        }
        val ringing = st == Call.STATE_RINGING
        incomingBox.visibility = if (ringing) View.VISIBLE else View.GONE
        ongoingBox.visibility = if (ringing) View.GONE else View.VISIBLE
        avatar.ringColor = if (ringing) Ice.GREEN else Ice.BLUE
        avatar.pulse = st == Call.STATE_RINGING || st == Call.STATE_DIALING || st == Call.STATE_CONNECTING
        stateTv.text = when (st) {
            Call.STATE_RINGING -> "आने वाली कॉल"
            Call.STATE_DIALING, Call.STATE_CONNECTING -> "Calling..."
            Call.STATE_ACTIVE -> PhoneRules.duration(CallHub.activeSeconds(call))
            Call.STATE_HOLDING -> "होल्ड पर · " + PhoneRules.duration(CallHub.activeSeconds(call))
            Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> "कॉल ख़त्म"
            else -> "..."
        }
        setOn("mute", CallHub.isMuted()); setOn("speaker", CallHub.isSpeaker()); setOn("hold", st == Call.STATE_HOLDING)
        setOn("keypad", keypadBox.visibility == View.VISIBLE)
        val recOn = DkRecordService.isRecording
        setOn("record", recOn, Ice.RED)
        recPill.visibility = if (recOn) View.VISIBLE else View.GONE
        if (recOn) recTv.text = "  REC " + PhoneRules.duration((System.currentTimeMillis() - DkRecordService.startedAt) / 1000)
        val note = DkRecordService.note
        noteTv.visibility = if (note.isNotEmpty() && (recOn || note.startsWith("माइक") || note.startsWith("इस फ़ोन") || note.startsWith("रिकॉर्डिंग"))) View.VISIBLE else View.GONE
        noteTv.text = note
    }

    private fun setOn(key: String, on: Boolean, color: Int = Ice.BLUE) {
        val v = toggles[key] ?: return
        v.background = Ice.ripple(Ice.circleBg(if (on) color else Ice.GLASS_STRONG, Ice.EDGE, dp(1)))
        v.imageTintList = ColorStateList.valueOf(if (on) Color.WHITE else Ice.INK)
    }

    private fun remindMe() {
        val num = shownNumber ?: return
        val opts = arrayOf("10 मिनट बाद", "30 मिनट बाद", "1 घंटे बाद")
        val mins = intArrayOf(10, 30, 60)
        AlertDialog.Builder(this).setTitle("याद दिलाएँ").setItems(opts) { _, i ->
            DkPhoneActionReceiver.scheduleRemind(this, num, mins[i]); DkPhoneApi.decline(); toast("${opts[i]} याद दिलाऊँगा")
        }.show()
    }

    private fun quickMessage() {
        val opts = arrayOf("अभी बात नहीं कर सकता, बाद में कॉल करता हूँ।", "मीटिंग में हूँ।", "रास्ते में हूँ, थोड़ी देर में कॉल करता हूँ।", "अपना लिखें...")
        AlertDialog.Builder(this).setTitle("मैसेज भेजकर काटें").setItems(opts) { _, i ->
            if (i < 3) DkPhoneApi.decline(opts[i])
            else {
                val et = android.widget.EditText(this)
                AlertDialog.Builder(this).setTitle("मैसेज").setView(et).setPositiveButton("भेजें") { _, _ -> DkPhoneApi.decline(et.text.toString()) }.setNegativeButton("रहने दें", null).show()
            }
        }.show()
    }

    private fun pickPhoto() {
        val n = shownNumber ?: return
        AlertDialog.Builder(this).setTitle("कॉल स्क्रीन फ़ोटो").setItems(arrayOf("इस संपर्क की फ़ोटो बदलें", "इस संपर्क की फ़ोटो हटाएँ")) { _, i ->
            if (i == 0) {
                val km = getSystemService(KeyguardManager::class.java)
                if (km?.isKeyguardLocked == true) { toast("पहले फ़ोन अनलॉक करें"); return@setItems }
                startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), PICK_PHOTO)
            } else { DkPhotos.clear(this, n); shownNumber = null; render() }
        }.show()
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_PHOTO && resultCode == RESULT_OK) {
            val u = data?.data ?: return
            if (DkPhotos.save(this, u, shownNumber)) { shownNumber = null; render(); toast("फ़ोटो लग गई") } else toast("फ़ोटो नहीं लगी")
        }
    }

    /** आवाज़ से आदेश (सीधे Android का SpeechRecognizer) */
    private fun listenVoice() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { toast("इस फ़ोन पर आवाज़-पहचान नहीं है"); return }
        if (!PhoneRoles.has(this, android.Manifest.permission.RECORD_AUDIO)) { toast("माइक की अनुमति दें"); return }
        sr?.destroy()
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: Bundle?) {
                    val list = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
                    val said = list.firstOrNull { PhoneVoiceCmd.parse(it) != null } ?: list.firstOrNull()
                    val reply = DkPhoneApi.voice(this@DkInCallActivity, said)
                    toast(reply ?: "समझ नहीं आया: $said"); render()
                }
                override fun onError(error: Int) { toast("आवाज़ नहीं सुनी गई (कॉल के दौरान कुछ फ़ोन माइक नहीं देते)") }
                override fun onReadyForSpeech(p: Bundle?) { toast("बोलिए: स्पीकर चालू करो / काटो / रिकॉर्ड शुरू करो") }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(v: Float) = Unit
                override fun onBufferReceived(b: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(p: Bundle?) = Unit
                override fun onEvent(t: Int, p: Bundle?) = Unit
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    @Deprecated("back")
    override fun onBackPressed() { if (CallHub.primary() == null) super.onBackPressed() else moveTaskToBack(true) }
}
