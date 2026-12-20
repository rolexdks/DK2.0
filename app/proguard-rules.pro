# DK AI - R8 rules (used only when DK_MINIFY=1, see docs/RELEASE.md)

# Website Forge: JavaScript bridge methods are called by name from forge.js
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Services / receivers / activities are referenced from the manifest (AAPT keeps them),
# but keep their names stable for logs and Settings deep links.
-keep class com.dk.assistant.DKAccessibilityService
-keep class com.dk.assistant.DKNotifListener
-keep class com.dk.assistant.DKAssistActivity
-keep class com.dk.assistant.DKVoiceInteractionService
-keep class com.dk.assistant.DKVoiceInteractionSessionService

# org.json is part of Android; OkHttp and coroutines ship their own consumer rules.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Readable crash stack traces in the debug log
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# v3.66: ONNX Runtime (आवाज़-पहचान) - JNI से बुलाई जाने वाली classes
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# v3.68: आवाज़ इंजन नाम से (Class.forName + INSTANCE) ढूँढे जाते हैं - फ़ाइल हटाओ तो इंजन अपने-आप सूची से हट जाता है
-keep class com.dk.assistant.voice.engine.GeminiTtsEngine { *; }
-keep class com.dk.assistant.voice.engine.LiveNativeEngine { *; }



# 7 दिसंबर 2026: SecureGrant Shizuku.newProcess को reflection से बुलाता है
-keep class rikka.shizuku.** { *; }

# 11 दिसंबर 2026: DK कीबोर्ड 2 (थीम) KB1 सेवा के ये field reflection से null करता है
-keepclassmembers class com.dk.assistant.typewriter.TwKeyboardService { *** root; *** view; *** panel; }

# 20 दिसंबर 2026: डीके कॉलर आईडी - कॉल का सीधा रास्ता. यह class Shizuku से `app_process` में नाम से चलती है (main)
-keep class com.dk.assistant.callscreen.CallTapMain { *; }
-keep class com.dk.assistant.callscreen.CallTapMain$* { *; }
