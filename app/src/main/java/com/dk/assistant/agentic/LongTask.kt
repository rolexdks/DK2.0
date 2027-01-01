package com.dk.assistant.agentic

import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.QueueSave
import com.dk.assistant.Quiet
import com.dk.assistant.WorkKeep
import kotlinx.coroutines.Job

/**
 * 1 जनवरी 2027 (मालिक, चरण 2: "काम की स्थिति सहेजो; लंबे काम के लिए foreground service"):
 * अब तक सिर्फ़ कई कामों वाली कतार ([com.dk.assistant.TaskRunQueue]) फ़ाइल में सहेजी जाती थी और उसी के समय
 * सेवा + CPU जागते थे ([WorkKeep]). एजेंटिक मोड का अकेला लंबा काम ("वेबसाइट खोलो, लॉगिन करो…") न सहेजा जाता था,
 * न स्क्रीन बंद होने पर बचता था. अब:
 *  - काम शुरू = फ़ाइल में ([QueueSave.saveOne]) + हमेशा-चालू सेवा / wake lock ([WorkKeep.begin]).
 *  - पूरा / "रुको" / नाकाम = फ़ाइल मिटाओ + wake lock छोड़ो.
 *  - ऐप बंद / क्रैश = फ़ाइल बची रहती है -> सेवा लौटते ही 10 मिनट के अंदर वहीं से ([QueueSave.autoResume]);
 *    जो संदेश भेजा जा चुका, वह दोबारा नहीं ([QueueSave.markSent]).
 * कतार चल रही हो तो कुछ नहीं (कतार ख़ुद सहेजती है).
 */
object LongTask {
    @Volatile private var mine: Job? = null

    fun keep(svc: DKAccessibilityService, req: String, job: Job) {
        if (QueueSave.live || job.isCompleted) return
        if (mine === job) return
        mine = job
        QueueSave.tries = 0
        QueueSave.saveOne(svc, req)
        WorkKeep.begin(svc)
        DKLog.d("लंबा काम: सहेजा + सेवा चालू - \"${req.take(40)}\"")
        job.invokeOnCompletion {
            try {
                if (mine === job) mine = null
                // इसी बीच कतार शुरू हुई = फ़ाइल / wake lock अब कतार के
                if (!QueueSave.live) { QueueSave.clear(svc); WorkKeep.end() }
            } catch (e: Exception) { Quiet.note(e) }
        }
    }
}
