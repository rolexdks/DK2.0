package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 13 दिसंबर 2026 (issue #663): कस्टम API के Test में key में "•" (छुपी key की कॉपी) = OkHttp
 * "Unexpected char 0x2022 in Authorization value" से ऐप crash. अब request बनने से पहले साफ़ संदेश, crash नहीं.
 */
class CustomApiKeyBulletDec13Test {

    @Test fun cleanKeysPass() {
        assertEquals("", CustomApi.keyProblem(""))
        assertEquals("", CustomApi.keyProblem("  sk-abc_123.XYZ  "))
        assertEquals("", CustomApi.keyProblem("nvapi-AbC*/+=~"))
    }

    @Test fun maskedBulletKeyGivesMessageNotCrash() {
        val why = CustomApi.keyProblem("sk-or-v1-1234••••••••5678")
        assertTrue(why.contains("छुपे अक्षर") && why.contains("असली key"))
        // नेटवर्क तक जाए बिना वही संदेश (पहले यहीं IllegalArgumentException से crash)
        assertEquals(why, CustomApi.test("https://api.example.com/v1", "m", "sk-1234••••5678"))
    }

    @Test fun spaceAndOtherChars() {
        assertTrue(CustomApi.keyProblem("sk-12 34").contains("खाली जगह"))
        assertTrue(CustomApi.keyProblem("sk-कुंजी").contains("गलत अक्षर"))
    }
}
