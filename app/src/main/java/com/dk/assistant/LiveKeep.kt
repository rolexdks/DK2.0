package com.dk.assistant

/**
 * 30 नवंबर 2026 (मालिक: "कोई भी काम जिसमें ऐप खोलना पड़े - DK पूरा होने तक स्क्रीन देखता रहे, बीच में न छोड़े").
 * जड़ (मालिक का log): आप DK के काम के बीच बोले -> Gemini Live `toolCallCancellation` भेजता है -> GeminiLiveServer हर tool job
 * cancel कर देता था (`phone_task "Play Store open karo"`: LazyStandaloneCoroutine was cancelled) = ऐप का काम बीच में छूटा.
 * अब: फ़ोन / ऐप पर चलने वाले काम रद्द नहीं होते; पूरा होने पर नतीजा SYSTEM NOTE से. "रुको / सब काम रोक दो" अलग रास्ते से (StopAll) रुकते हैं.
 *
 * Android import नहीं -> JVM test.
 */
object LiveKeep {
    val KEEP = setOf("phone_task", "whatsapp_task", "story_task", "social_media_task", "computer_task", "image_task", "connector_task")

    /** pure: Gemini के रद्द करने पर भी यह tool चलता रहे? */
    fun keep(tool: String): Boolean = tool in KEEP
}
