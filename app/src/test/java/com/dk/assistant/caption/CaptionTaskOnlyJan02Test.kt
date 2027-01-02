package com.dk.assistant.caption

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 2 जनवरी 2027 (मालिक): चंदू के पास वाली सफ़ेद पट्टी सिर्फ़ तब, जब DK को काम दिया जाए (मालिक की बात + DK का काम / जवाब).
 * कॉल आए या मैसेज आए तो उसका एलान पट्टी में नहीं - DK चालू न हो तब भी पट्टी नहीं उछलनी चाहिए.
 */
class CaptionTaskOnlyJan02Test {
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }.readText()

    @Test fun dkTalkOnlyAfterOwnerTask() {
        val now = 1_000_000L
        assertFalse("मालिक ने कुछ कहा ही नहीं = पट्टी नहीं", CaptionCore.talkFromOwner(0L, now, announcing = false))
        assertTrue("मालिक ने अभी काम दिया = जवाब पट्टी में", CaptionCore.talkFromOwner(now - 5_000, now, announcing = false))
        assertFalse("बहुत पुरानी बात = नया जवाब पट्टी में नहीं", CaptionCore.talkFromOwner(now - CaptionCore.OWNER_TURN_MS - 1, now, false))
        assertFalse("कॉल का एलान = पट्टी नहीं, भले मालिक अभी बोला हो", CaptionCore.talkFromOwner(now - 1_000, now, announcing = true))
    }

    @Test fun callAnnounceNotInStrip() {
        CaptionBus.clear()
        CaptionBus.announce()
        CaptionBus.talk("बॉस, अनजान नंबर से कॉल आ रहा है। उठाऊँ या काट दूँ?")
        assertTrue(CaptionBus.items().isEmpty())
        // माइक में लौटी DK की अपनी आवाज़ मालिक की बात नहीं मानी जाती
        CaptionBus.user("उठाऊँ या काट दूँ")
        assertTrue(CaptionBus.items().isEmpty())
        assertTrue(CaptionBus.announcing)
        // मालिक बोला ("उठा लो") = अब काम दिया, जवाब दिखे
        CaptionBus.user("डीके कॉल उठा लो")
        assertFalse(CaptionBus.announcing)
        CaptionBus.talk("कॉल उठा ली।")
        assertTrue(CaptionBus.items().any { it.text == "कॉल उठा ली।" })
        CaptionBus.clear()
    }

    @Test fun wiring() {
        val calls = src("DKAccessibilityCalls.kt")
        assertTrue(calls.indexOf("CaptionBus.announce()") in 1 until calls.indexOf("DKState.reply(msg)"))
        val ns = src("NotifSpeak.kt")
        assertFalse("मैसेज का एलान पट्टी में नहीं", ns.contains("CaptionBus.dk(say)"))
        assertTrue(src("DKState.kt").contains("CaptionBus.owner(sentAt)"))
    }
}
