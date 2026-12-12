package com.dk.assistant.stt

/**
 * 12 दिसंबर 2026 (मालिक: "ऑफलाइन सुनने वाला मॉडल डाउनलोड है तो उसी से सुनो, नहीं है तो फ़ोन में लगे STT से;
 * ऑलराउंडर (एक) key पर भी आवाज़ की बातचीत रुके नहीं"). सिर्फ़ फ़ैसले - Android import नहीं -> JVM test.
 */
object ListenPick {
    enum class Ear { OWN_SHERPA, PHONE_STT }

    /**
     * Live नहीं जुड़ा (बैकअप मोड) में आपकी बात कौन लिखे.
     * जड़: पहले बैकअप में हमेशा फ़ोन का SpeechRecognizer (हर बार बीप, कई फ़ोन पर हिंदी नहीं) - IndicConformer मॉडल
     * डाउनलोड होने पर भी. अब: मॉडल फ़ोन में तैयार = DK का अपना माइक + IndicConformer; नहीं = फ़ोन का STT.
     * [googleForced] = Settings में "Google से सुनो" चुना; [googleWindow] = अभी अपना माइक/मॉडल नाकाम रहा (2 मिनट Google).
     */
    fun backupEar(sherpaReady: Boolean, googleForced: Boolean, googleWindow: Boolean): Ear =
        if (sherpaReady && !googleForced && !googleWindow) Ear.OWN_SHERPA else Ear.PHONE_STT

    enum class Caption { SHERPA, OWN_KEY, SHARED_KEY, LIVE_SELF }

    /**
     * Live के साथ "आप:" लिखने वाला कौन.
     * जड़ (एक key / ऑलराउंडर key): IndicConformer न हो तो लिखने वाला उसी key पर दूसरा Live सत्र खोलता था. उसी key पर
     * 5 मिनट पर बदलने वाला तीसरा connection (spare) + फ्री key की एक-साथ-सत्र सीमा = 429, नया सत्र नहीं बनता, बीच में
     * चुप्पी. अब एक ही Gemini key हो तो दूसरा सत्र नहीं - Live खुद आपकी बात लिखता है (inputAudioTranscription).
     */
    fun caption(sherpaReady: Boolean, ownCaptionKey: Boolean, liveKeyCount: Int, capKeyBlank: Boolean): Caption = when {
        sherpaReady -> Caption.SHERPA
        ownCaptionKey -> Caption.OWN_KEY
        capKeyBlank || liveKeyCount <= 1 -> Caption.LIVE_SELF
        else -> Caption.SHARED_KEY
    }
}
