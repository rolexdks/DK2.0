package com.dk.assistant

/**
 * 4 दिसंबर 2026 (मालिक: "काम कर रहा हो और उस टाइम बोला जाए तो DK को सुनना चाहिए"):
 * Live चालू हो तो चलते फ़ोन-काम का सवाल Live बोलता है और जवाब Live की सुनी बात से आता है. Pure हिस्सा (JVM test).
 */
object OwnerAsk {
    const val WAIT_MS = 20_000L

    fun note(question: String): String =
        "SYSTEM NOTE (not the user): the phone task that is running right now needs ONE answer from the owner before it can go on. " +
            "Ask him exactly this, in one short Hindi line, then stay quiet and listen: \"${question.trim().take(200)}\". " +
            "His next words are the answer - the phone hears them itself; if you call a tool for it, use phone_task with his exact words."

    const val TOOK_NOTE = "ANSWER_TAKEN: the running phone task received these words as the owner's answer and continues now. " +
        "Say only \"ठीक है\" - no other tool call, do not start a new task."

    /** पूछने ([t0]) के बाद की पहली पूरी बात (अधूरी "…" नहीं). pure */
    fun answerAfter(turns: List<Pair<String, Long>>, t0: Long): String? =
        turns.firstOrNull { (t, at) -> at > t0 && t.isNotBlank() && !t.endsWith("…") }?.first?.trim()
}
