package com.dk.assistant

import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * 2 जनवरी 2027 (मालिक: "Maps में रास्ता आ जाए तो रुके, Start / Directions पर टैप करे, फिर जाँचे कि सच में शुरू हुआ - तभी अगला काम").
 * [MapsStart] के नियमों से फ़ोन पर: Maps लोड होने तक रुको -> (जगह का पेज हो तो) Directions -> Start -> नेविगेशन वाला पर्दा दिखे तभी true.
 * [MapsStart.ROUNDS] दौर; हर दौर में नई स्क्रीन पढ़कर. कतार ([chainOne]) में नेविगेशन वाले Maps काम के बाद और जाँच से पहले.
 */
object MapsGo {
    private fun label(e: DKAccessibilityService.Element): String =
        (e.node.text ?: e.node.contentDescription ?: "").toString()

    /** true = नेविगेशन सच में चालू दिखा. [log] = DK लॉग / वर्क लॉग */
    suspend fun ensure(svc: DKAccessibilityService, log: (String) -> Unit): Boolean {
        for (round in 1..MapsStart.ROUNDS) {
            var startTapped = false
            var dirTapped = false
            for (poll in 0 until MapsStart.POLLS) {
                val scr = try { svc.readScreen() } catch (e: Exception) { Quiet.note(e); null }
                val pkg = scr?.packageName ?: svc.currentPackage()
                val els = try { svc.elements } catch (e: Exception) { Quiet.note(e); emptyList() }
                val labels = els.map { label(it) }
                when (MapsStart.next(pkg, scr?.text.orEmpty(), labels, startTapped, dirTapped, poll)) {
                    MapsStart.Step.DONE -> { log("Maps: नेविगेशन चालू दिखा (दौर $round)"); return true }
                    MapsStart.Step.TAP_START -> {
                        val e = els.firstOrNull { MapsStart.isStart(label(it)) } ?: continue
                        log("Maps: रास्ता आ गया - Start दबा रहा हूँ (दौर $round)")
                        svc.perform(JSONObject().put("type", "click").put("id", e.id))
                        startTapped = true
                        delay(MapsStart.AFTER_TAP_MS)
                        continue
                    }
                    MapsStart.Step.TAP_DIRECTIONS -> {
                        val e = els.firstOrNull { MapsStart.isDirections(label(it)) } ?: continue
                        log("Maps: जगह खुली, रास्ता नहीं - Directions दबा रहा हूँ")
                        svc.perform(JSONObject().put("type", "click").put("id", e.id))
                        dirTapped = true
                        delay(MapsStart.AFTER_TAP_MS)
                        continue
                    }
                    // लॉक / DK का पर्दा / दूसरा ऐप: अभी Maps सामने नहीं - थोड़ा रुको (Maps खुल रहा हो सकता है)
                    MapsStart.Step.NOT_MAPS, MapsStart.Step.WAIT -> Unit
                }
                delay(MapsStart.POLL_MS)
            }
            // Start दबा पर नेविगेशन नहीं दिखा / Maps नहीं आया = अगला दौर (Start फिर से दब सकता है)
            log("Maps: दौर $round में नेविगेशन शुरू नहीं दिखा${if (round < MapsStart.ROUNDS) " - फिर से" else ""}")
        }
        return false
    }
}
