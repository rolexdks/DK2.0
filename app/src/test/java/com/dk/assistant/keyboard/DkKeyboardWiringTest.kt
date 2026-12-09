package com.dk.assistant.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 9 दिसंबर 2026: कीबोर्ड Android में सही से दर्ज है? (manifest / method XML / Settings - फ़ाइलें पढ़कर) */
class DkKeyboardWiringTest {
    private fun f(p: String) = listOf(File(p), File("app/$p")).first { it.exists() }.readText()

    @Test fun manifestRegistersRealIme() {
        val m = f("src/main/AndroidManifest.xml")
        val svc = m.substringAfter("android:name=\".keyboard.DkKeyboardService\"").substringBefore("</service>")
        assertTrue(svc.contains("android.permission.BIND_INPUT_METHOD"))
        assertTrue(svc.contains("android.view.InputMethod"))
        assertTrue(svc.contains("android:name=\"android.view.im\""))
        assertTrue(svc.contains("@xml/dk_ime"))
        assertTrue(m.contains("android.permission.RECORD_AUDIO"))
    }

    @Test fun methodXmlHasTestedSubtypesOnly() {
        val x = f("src/main/res/xml/dk_ime.xml")
        assertTrue(x.contains("<input-method"))
        assertTrue(x.contains("android:settingsActivity=\"com.dk.assistant.keyboard.KbSettingsLink\""))
        assertTrue(x.contains("en_IN") && x.contains("hi_IN") && x.contains("dk=hinglish"))
        assertTrue(Regex("<subtype").findAll(x).count() == KbLang.values().size)
    }

    @Test fun settingsNeverForceEnables() {
        val s = f("src/main/java/com/dk/assistant/SettingsKeyboard.kt")
        assertTrue(s.contains("ACTION_INPUT_METHOD_SETTINGS"))
        assertTrue(s.contains("showInputMethodPicker"))
        assertTrue(s.contains("Enable DK Voice Keyboard") && s.contains("Select Default Keyboard"))
        // खुद चालू / default नहीं करता
        assertFalse(s.contains("Settings.Secure.putString"))
        assertFalse(s.contains("setInputMethod("))
        val a = f("src/main/java/com/dk/assistant/SettingsActivity.kt")
        assertTrue(a.contains("\"keyboard\" -> {") && a.contains("menuRow(\"keyboard\""))
    }

    @Test fun keyboardNeverLogsTypedText() {
        val dir = listOf(File("src/main/java/com/dk/assistant/keyboard"), File("app/src/main/java/com/dk/assistant/keyboard")).first { it.exists() }
        dir.listFiles()?.filter { it.extension == "kt" }?.forEach { k ->
            val t = k.readText()
            assertFalse("${k.name}: Log", t.contains("Log.d(") || t.contains("Log.i(") || t.contains("DKLog"))
            assertFalse("${k.name}: println", t.contains("println("))
        }
    }

    @Test fun translatorReusesDkTranslator() {
        val t = f("src/main/java/com/dk/assistant/keyboard/KbTranslator.kt")
        assertTrue(t.contains("GeminiLive.key(") && t.contains("TrOfflineMt"))
        val p = f("src/main/java/com/dk/assistant/keyboard/KbTranslate.kt")
        assertTrue(p.contains("TrLang") && p.contains("TrPrompt.CORE"))
    }
}
