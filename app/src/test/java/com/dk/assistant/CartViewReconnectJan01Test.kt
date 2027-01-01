package com.dk.assistant

import com.dk.assistant.agent.master.ShopRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027 (issue #797): "कार्ट दिखाओ" पर "क्या खोजूँ?" नहीं; बीच बातचीत Google तक नहीं पहुँचा = एक बार और */
class CartViewReconnectJan01Test {
    private fun src(p: String): String =
        listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun viewCartIsNotSearch() {
        // #797 में मालिक के असली शब्द
        assertTrue(ShopRules.viewCart("ठीक है व कार्ड करके दिखाओ मुझे कहां पे जुड़े हो मतलब कार्ड"))
        assertTrue(ShopRules.viewCart("अरे जो चीजे तुमने कार्ड में अड किया है ना तो कार् दिखाओ ना क्या क्या चीजे अड किया है तुमने"))
        assertTrue(ShopRules.viewCart("cart dikhao"))
        assertTrue(ShopRules.viewCart("Blinkit का cart खोलो"))
        // कार्ट में डालना / सर्च = पुराना रास्ता
        assertFalse(ShopRules.viewCart("डीके ब्लिंकिट ओपन करो रेड बूल सर्च करके उसे कार में ऐड करो"))
        assertFalse(ShopRules.viewCart("Blinkit open karo aur Red Bull cart me add karo"))
        assertFalse(ShopRules.viewCart("डाइट कोक कार्ट में डाल दो"))
        assertFalse(ShopRules.viewCart("मेरा कार्य देखो"))
        assertFalse(ShopRules.viewCart("YouTube खोलो"))
    }

    @Test fun agentSkipsQueryForViewCart() {
        val a = src("AgentRunner.kt")
        assertTrue(a.contains("val needQuery = !viewCart &&"))
        assertTrue(a.contains("ShopRules.VIEW_CART_RULE"))
    }

    @Test fun unreachableMidTalkRetriesOnce() {
        assertTrue(LiveRecover.unreachRetry(wasUp = true, alreadyTried = false))
        assertFalse(LiveRecover.unreachRetry(wasUp = true, alreadyTried = true))
        assertFalse("पहली बार जुड़ते समय = पहले जैसा साफ़ कारण", LiveRecover.unreachRetry(wasUp = false, alreadyTried = false))
        assertTrue(src("GeminiLive.kt").contains("LiveRecover.unreachRetry(lostAt > 0L, unreachTried)"))
    }
}
