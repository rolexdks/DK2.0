package com.dk.assistant.voicereport

import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.dk.assistant.Quiet
import com.dk.assistant.UiFit
import com.dk.assistant.backend.BackendApi
import com.dk.assistant.backend.BackendConfig
import com.dk.assistant.backend.BackendSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 21 दिसंबर 2026 (मालिक): "सेंड फ़ीडबैक" - पिछली आवाज़ बातचीत का हिसाब दिखाओ, user दिक्कत चुने (चाहे तो लिखे),
 * "रिपोर्ट भेजें" = सर्वर सीधे GitHub issue बनाता है. GitHub खोलना / login नहीं.
 */
class VoiceReportActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.tablet(newBase)) }
    private val dp get() = resources.displayMetrics.density
    private var sending = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        title = "आवाज़ बातचीत की रिपोर्ट"
        VoiceReport.cancel(this)
        val pad = (16 * dp).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        setContentView(ScrollView(this).apply { addView(col) })
        fun label(t: String, bold: Boolean = false, size: Float = 15f) = TextView(this).apply {
            text = t; textSize = size; setTypeface(typeface, if (bold) Typeface.BOLD else Typeface.NORMAL); setPadding(0, (6 * dp).toInt(), 0, (6 * dp).toInt())
        }.also { col.addView(it) }

        val s = VoiceReport.last
        if (s == null) {
            label("अभी कोई ताज़ा आवाज़ बातचीत नहीं मिली. DK से आवाज़ में बात करें, फिर यहाँ से रिपोर्ट भेजें.")
            return
        }
        val found = VoiceReportCore.problems(s)
        label(if (found.any { it.serious }) "बातचीत में दिक्कत मिली" else "बातचीत कैसी रही?", bold = true, size = 19f)
        label(VoiceReportCore.summary(s, found))
        if (s.turns.isNotEmpty()) {
            label("हर बारी (DK ने क्या सुना → देरी)", bold = true)
            s.turns.takeLast(8).forEachIndexed { i, t ->
                label("${i + 1}. \"${t.heard.ifBlank { "(कुछ नहीं सुना)" }.take(80)}\" → ${VoiceReportCore.sec(t.latencyMs)}" +
                    if (t.reply.isBlank()) " • जवाब नहीं आया" else "", size = 13f)
            }
        }
        label("आपको क्या दिक्कत लगी? (चुनें)", bold = true)
        val boxes = VoiceReportCore.CHOICES.map { ch -> CheckBox(this).apply { text = ch }.also { col.addView(it) } }
        // ऐप ने जो पकड़ा, वह पहले से चुना (user हटा सकता है)
        val pre = mapOf("slow" to 1, "drop" to 2, "fail" to 2, "unheard" to 0, "noreply" to 3)
        found.filter { it.serious }.forEach { p -> pre[p.key]?.let { boxes[it].isChecked = true } }
        val note = EditText(this).apply { hint = "कुछ और बताना है? (चाहें तो)"; minLines = 2 }.also { col.addView(it) }
        val owner = BackendSession.owner(this)
        val withText = CheckBox(this).apply {
            text = "मेरी बोली हुई बातें और DK के जवाब भी भेजें (सही सुना या नहीं, जाँचने में मदद). ध्यान दें: GitHub repo public हो तो सबको दिखेंगी"
            isChecked = owner
        }.also { col.addView(it) }
        label("फ़ोन नंबर और ईमेल अपने-आप छुप जाते हैं. आपकी key / password कभी नहीं जाते.", size = 12f)
        val status = label("", size = 14f)
        val send = Button(this).apply { text = "रिपोर्ट भेजें" }
        col.addView(send, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        send.setOnClickListener {
            if (sending) return@setOnClickListener
            if (!BackendConfig.ready()) { status.text = "DK सर्वर इस ऐप में नहीं जुड़ा - रिपोर्ट नहीं जा सकती"; return@setOnClickListener }
            sending = true; send.isEnabled = false; status.text = "भेज रहा हूँ..."
            val picked = boxes.filter { it.isChecked }.map { it.text.toString() }
            val body = VoiceReportCore.toJson(s, picked, note.text.toString(), withText.isChecked, appVersion(),
                "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE ?: "", found)
            lifecycleScope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { BackendApi.voiceReport(this@VoiceReportActivity, body) } }
                sending = false
                r.onSuccess { o ->
                    val n = o.optInt("number", 0)
                    status.text = "भेज दिया" + (if (n > 0) " (GitHub issue #$n)" else "") + ". शुक्रिया - इससे DK की आवाज़ तेज़ और बेहतर होगी."
                    send.text = "भेज दिया"
                    VoiceReport.markSent(n)   // पॉप-अप / चैट कार्ड भी "भेज दिया"
                }.onFailure { e ->
                    Quiet.note(e)
                    status.text = "नहीं भेज पाया: ${e.message ?: "गलती"}. फिर से दबाएँ."
                    send.isEnabled = true
                }
            }
        }
    }

    private fun appVersion(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (e: Exception) { "?" }
}
