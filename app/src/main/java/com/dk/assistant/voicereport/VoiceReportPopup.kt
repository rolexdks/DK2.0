package com.dk.assistant.voicereport

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.dk.assistant.Quiet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 21 दिसंबर 2026 (मालिक: "ऐप में बात कर रहा हूँ और Live काटूँ तो छोटा पॉप-अप - 'फ़ीडबैक भेजें' और हटाने का ✕;
 * भेजें दबाते ही अपने-आप GitHub में"): ऐप के अंदर Live ख़त्म = यह पॉप-अप + चैट में वही कार्ड ([VoiceReportCard]).
 */
object VoiceReportPopup {
    /** पॉप-अप दिखा? (नहीं = notification) */
    fun show(a: Activity, s: VoiceReportCore.Session, found: List<VoiceReportCore.Problem>): Boolean = try {
        val problem = found.any { it.serious }
        AlertDialog.Builder(a)
            .setTitle(if (problem) "आवाज़ बातचीत में दिक्कत मिली" else "आवाज़ बातचीत ख़त्म")
            .setMessage(VoiceReportCore.headline(s, found) + "\n\n\"फ़ीडबैक भेजें\" = एक टैप में सीधे भेज दूँगा (GitHub खोलना नहीं)।")
            .setPositiveButton("फ़ीडबैक भेजें") { _, _ -> send(a) }
            .setNegativeButton("✕ हटाओ") { _, _ -> VoiceReport.dismiss() }
            .setNeutralButton("बदलकर भेजें") { _, _ -> open(a) }
            .show()
        true
    } catch (e: Exception) { Quiet.note(e); false }

    fun open(a: Activity) = try { a.startActivity(Intent(a, VoiceReportActivity::class.java)) } catch (e: Exception) { Quiet.note(e) }

    /** एक टैप भेजो, नतीजा छोटा संदेश; [after] = चैट कार्ड ताज़ा */
    fun send(a: Activity, after: () -> Unit = {}) {
        val app = a.applicationContext
        CoroutineScope(Dispatchers.Main).launch {
            after()
            val r = withContext(Dispatchers.IO) { VoiceReport.quickSend(app) }
            val line = r.fold({ VoiceReportCore.sentLine(it) }, { VoiceReportCore.failLine(it.message) })
            try { Toast.makeText(app, line, Toast.LENGTH_LONG).show() } catch (e: Exception) { Quiet.note(e) }
            after()
        }
    }
}

/** चैट में "आवाज़ बातचीत ख़त्म • फ़ीडबैक भेजें  ✕" कार्ड (DK होम की चैट और Chat स्क्रीन दोनों) */
object VoiceReportCard {
    /**
     * [list] के आख़िर में कार्ड रखो / हटाओ. [old] = पिछली बार का कार्ड. लौटाता है अभी वाला (null = नहीं दिख रहा).
     * हालत न बदली और कार्ड पहले से आख़िर में = कुछ नहीं बदलता (blink नहीं).
     */
    fun sync(a: Activity, list: LinearLayout, old: LinearLayout?, refresh: () -> Unit): LinearLayout? {
        val sig = VoiceReport.cardSig()
        if (sig.isEmpty()) { old?.let { list.removeView(it) }; return null }
        if (old != null && old.tag == sig && old.parent === list && list.indexOfChild(old) == list.childCount - 1) return old
        old?.let { list.removeView(it) }
        return build(a, sig, refresh).also { list.addView(it) }
    }

    private fun build(a: Activity, sig: String, refresh: () -> Unit): LinearLayout {
        val dp = a.resources.displayMetrics.density
        fun d(v: Float) = (v * dp).toInt()
        val s = VoiceReport.last
        val state = VoiceReport.offer
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; tag = sig
            setBackgroundResource(com.dk.assistant.R.drawable.glass_bubble_dk); setPadding(d(14f), d(10f), d(14f), d(10f))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.START; topMargin = d(8f); bottomMargin = d(8f)
            }
        }
        val line = when (state) {
            VoiceReportCore.Offer.SENDING, VoiceReportCore.Offer.SENT, VoiceReportCore.Offer.FAILED -> VoiceReport.offerLine
            else -> "🎙 आवाज़ बातचीत ख़त्म • " + (s?.let { VoiceReportCore.headline(it) } ?: "")
        }
        box.addView(TextView(a).apply {
            text = line; textSize = 14f; setTextColor(0xFFFFFFFF.toInt()); maxWidth = (a.resources.displayMetrics.widthPixels * 0.78).toInt()
        })
        if (state == VoiceReportCore.Offer.OPEN || state == VoiceReportCore.Offer.FAILED) {
            val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(Button(a).apply {
                text = if (state == VoiceReportCore.Offer.FAILED) "फिर भेजें" else "फ़ीडबैक भेजें"; isAllCaps = false
                setOnClickListener { isEnabled = false; VoiceReportPopup.send(a, refresh) }
            })
            row.addView(Button(a).apply { text = "बदलकर भेजें"; isAllCaps = false; setOnClickListener { VoiceReportPopup.open(a) } })
            row.addView(Button(a).apply {
                text = "✕"; isAllCaps = false; contentDescription = "फ़ीडबैक कार्ड हटाओ"
                setOnClickListener { VoiceReport.dismiss(); refresh() }
            })
            box.addView(row)
        }
        return box
    }
}
