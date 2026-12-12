package com.dk.assistant.typewriter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 9 दिसंबर 2026 (मालिक: सिर्फ़ नया कीबोर्ड बचे और Android सेटिंग में चुनने लायक हो): manifest / method XML / Settings - फ़ाइलें पढ़कर */
class TwWiringTest {
    private fun file(p: String) = listOf(File(p), File("app/$p")).first { it.exists() }
    private fun f(p: String) = file(p).readText()

    @Test fun manifestHasOnlyTypewriterIme() {
        val m = f("src/main/AndroidManifest.xml")
        // 12 दिसंबर 2026 (मालिक: "Photorealistic Typewriter Keyboard - DKKeyboardService"): अब ठीक 2 कीबोर्ड -
        // DK Typewriter (TwKeyboardService) + DK Photo Typewriter (dkkb.DKKeyboardService). तीसरा कोई नहीं, पुराना .keyboard. कभी नहीं
        assertEquals("सिर्फ़ ये दो कीबोर्ड", 2, Regex("android.permission.BIND_INPUT_METHOD").findAll(m).count())
        assertEquals(2, Regex("<action android:name=\"android.view.InputMethod\" />").findAll(m).count())
        val photo = m.substringAfter("android:name=\".dkkb.DKKeyboardService\"").substringBefore("</service>")
        assertTrue(photo.contains("android.permission.BIND_INPUT_METHOD") && photo.contains("android.view.InputMethod") && photo.contains("@xml/method"))
        val svc = m.substringAfter("android:name=\".typewriter.TwKeyboardService\"").substringBefore("</service>")
        assertTrue(svc.contains("android.permission.BIND_INPUT_METHOD"))
        assertTrue(svc.contains("android.view.InputMethod"))
        assertTrue(svc.contains("@xml/dk_typewriter_ime"))
        assertTrue(m.contains("android.permission.RECORD_AUDIO"))
        assertFalse(m.contains(".keyboard.") || m.contains("DkKeyboardService") || m.contains("@xml/dk_ime\""))
    }

    @Test fun methodXmlHasEveryLanguage() {
        val x = f("src/main/res/xml/dk_typewriter_ime.xml")
        assertTrue(x.contains("<input-method"))
        assertTrue(x.contains("android:settingsActivity=\"com.dk.assistant.typewriter.TwSettingsLink\""))
        assertEquals(TwLang.values().size, Regex("<subtype").findAll(x).count())
        TwLang.values().forEach { assertTrue(it.id, x.contains("dk=${it.id}")) }
    }

    @Test fun settingsNeverForceEnables() {
        val s = f("src/main/java/com/dk/assistant/SettingsKeyboard.kt")
        assertTrue(s.contains("ACTION_INPUT_METHOD_SETTINGS") && s.contains("showInputMethodPicker"))
        assertTrue(s.contains("Enable DK Typewriter Keyboard") && s.contains("Select Default Keyboard"))
        assertFalse(s.contains("Settings.Secure.putString") || s.contains("setInputMethod("))
        // Size सेक्शन + Resize
        assertTrue(s.contains("Resize") && s.contains("RESIZE_PENDING") && s.contains("PER_APP") && s.contains("bottomDp"))
        val a = f("src/main/java/com/dk/assistant/SettingsActivity.kt")
        assertTrue(a.contains("\"keyboard\" -> {") && a.contains("DK Typewriter Keyboard") && a.contains("TwKeyboardService.enabled"))
    }

    @Test fun keyboardNeverLogsTypedText() {
        file("src/main/java/com/dk/assistant/typewriter").listFiles()!!.filter { it.extension == "kt" && it.name != "TwGhostVoice.kt" }.forEach { k ->
            val t = k.readText()
            assertFalse("${k.name}: Log", t.contains("Log.d(") || t.contains("Log.i(") || t.contains("DKLog"))
            assertFalse("${k.name}: println", t.contains("println("))
        }
        // भूत की आवाज़: सिर्फ़ स्थिति लॉग, बोला गया टेक्स्ट नहीं
        val g = f("src/main/java/com/dk/assistant/typewriter/TwGhostVoice.kt")
        Regex("DKLog\\.[a-z]+\\(([^\\n]*)").findAll(g).forEach { assertFalse(it.value, it.value.contains("text") || it.value.contains("partial")) }
    }

    @Test fun noOldKeyboardReferences() {
        val src = file("src/main/java/com/dk/assistant")
        src.walkTopDown().filter { it.extension == "kt" }.forEach { k ->
            val t = k.readText()
            assertFalse(k.name, t.contains("com.dk.assistant.keyboard") || t.contains("DkKeyboardService") || t.contains("R.string.kb_"))
        }
        assertFalse(f("src/main/res/values/strings.xml").contains("name=\"kb_"))
    }
}
