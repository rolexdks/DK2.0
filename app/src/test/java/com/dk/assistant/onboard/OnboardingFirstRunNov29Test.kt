package com.dk.assistant.onboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 29 नवंबर 2026 (मालिक): पहली बार - Google लॉगिन → जानकारी → इजाज़तें (हर एक + "सब चालू करें" एक के बाद एक) → API key →
 * DK कैसे चलाएँ → ऐप के अंदर. हर कदम पर स्पीकर, आवाज़ DK बैकएंड से (GET /guide/voice). UI = Clay (बाकी DK जैसा).
 */
class OnboardingFirstRunNov29Test {
    private fun file(rel: String) = listOf(File(rel), File("../$rel")).first { it.exists() }
    private fun src(n: String) = file("app/src/main/java/com/dk/assistant/$n").readText()

    @Test fun stepsInOwnerOrder() {
        assertEquals(listOf("welcome", "login", "details", "perms", "key", "guide"), OnboardingRules.STEPS)
        assertEquals("login", OnboardingRules.STEPS[OnboardingRules.LOGIN])
        assertEquals("details", OnboardingRules.STEPS[OnboardingRules.DETAILS])
        assertEquals("perms", OnboardingRules.STEPS[OnboardingRules.PERMS])
        assertEquals("key", OnboardingRules.STEPS[OnboardingRules.KEY])
        assertEquals(OnboardingRules.STEPS, GuideText.ALL.keys.toList())
    }

    @Test fun guideTextSameAsBackend() {
        val js = file("backend/src/guide.js").readText()
        assertTrue(js.contains("export const GUIDE_V = ${GuideText.V};"))
        for ((id, t) in GuideText.ALL) assertTrue("बैकएंड में अलग: $id", js.contains("  $id:\n    \"$t\","))
        val idx = file("backend/src/index.js").readText()
        assertTrue(idx.contains("if (path === \"/guide/voice\" && M === \"GET\") return onGuideVoice(req, env, ctx, opts);"))
        // लॉगिन से पहले भी चले (पहला कदम) = authenticate से पहले
        assertTrue(idx.indexOf("\"/guide/voice\"") < idx.indexOf("const ident = await authenticate("))
    }

    @Test fun resumeIfLeftMidway() {
        assertTrue(OnboardingRules.shouldShow(onboarded = false, freshInstall = false, hasUserName = true, inProgress = true))
        assertFalse(OnboardingRules.shouldShow(onboarded = true, freshInstall = true, hasUserName = false, inProgress = true))
        assertFalse(OnboardingRules.shouldShow(onboarded = false, freshInstall = false, hasUserName = false))
    }

    @Test fun allPermsOneByOne() {
        assertEquals(0, OnboardingRules.nextAsk(listOf(false, false, true), emptySet()))
        assertEquals(1, OnboardingRules.nextAsk(listOf(false, false, true), setOf(0)))   // मना की = दोबारा नहीं
        assertNull(OnboardingRules.nextAsk(listOf(false, false, true), setOf(0, 1)))
        assertNull(OnboardingRules.nextAsk(listOf(true, true), emptySet()))
        val a = src("onboard/OnboardingActivity.kt")
        assertTrue(a.contains("action(\"सब चालू करें\") { startAll() }"))
        assertTrue(a.contains("if (allMode && requestCode >= RC_PERM_BASE) body.postDelayed({ askNext() }, NEXT_GAP_MS)"))
        assertTrue(a.contains("if (waitingSettings) { waitingSettings = false; if (allMode) body.postDelayed({ askNext() }, NEXT_GAP_MS) }"))
        val p = src("onboard/OnboardPerms.kt")
        for (id in listOf("mic", "notify", "a11y", "calls", "dial", "photos", "camera", "location", "notif_read", "battery", "dnd", "write", "media", "install"))
            assertTrue(id, p.contains("OnboardPerm(\"$id\""))
    }

    @Test fun loginDetailsKey() {
        assertTrue(OnboardingRules.loginDone(loggedIn = true, backendReady = true))
        assertFalse(OnboardingRules.loginDone(loggedIn = false, backendReady = true))
        assertTrue(OnboardingRules.loginDone(loggedIn = false, backendReady = false))
        assertTrue(OnboardingRules.geminiKeyLooksOk("AIza" + "x".repeat(35)))
        assertFalse(OnboardingRules.geminiKeyLooksOk("gsk_" + "x".repeat(35)))
        assertFalse(OnboardingRules.geminiKeyLooksOk("AIza123"))
        assertFalse(OnboardingRules.geminiKeyLooksOk("AIza" + "x".repeat(20) + " " + "y".repeat(10)))
        val a = src("onboard/OnboardingActivity.kt")
        assertTrue(a.contains("putString(ApiScopes.ONE_KEY, key); putBoolean(ApiScopes.ONE_KEY_ON, true)"))
        assertTrue(a.contains("putString(OwnerProfile.PHONE, ph)"))
        assertTrue(a.contains("if (page == OnboardingRules.LOGIN) go() else show()"))
        assertTrue(a.contains("moveTaskToBack(true)"))
    }

    @Test fun speakerFromBackendSameUi() {
        val a = src("onboard/OnboardingActivity.kt")
        assertTrue(a.contains("GuideVoice.play(this, OnboardingRules.STEPS[page])"))
        assertTrue(a.contains("Clay.card(") && a.contains("Clay.accent(") && a.contains("AuroraView"))
        assertFalse(a.contains("bg_sky"))
        val v = src("onboard/GuideVoice.kt")
        assertTrue(v.contains("BackendConfig.url + \"/guide/voice?id=\""))
        assertTrue(v.contains("speakLocal("))     // नेट न हो = फ़ोन की आवाज़, बताना रुके नहीं
    }
}
