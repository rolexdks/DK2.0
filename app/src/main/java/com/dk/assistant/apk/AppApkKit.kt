package com.dk.assistant.apk

/**
 * दिसंबर 2026 (मालिक: "GitHub पर भेजकर GitHub Actions से APK बनाओ; error आए तो log पढ़कर ठीक करो, अधिकतम 3 बार").
 *
 * pure हिस्सा (Android पर निर्भर नहीं - JVM test):
 *  - user के अपने निजी repo `dk-apps` में हर ऐप की अपनी branch `app-<slug>`
 *  - वेब / HTML5 खेल = छोटा Android project (सिर्फ़ Java + WebView, कोई library नहीं) जिसमें फ़ाइलें assets में
 *  - Android नेटिव (ऐप स्टूडियो) = वही project जो स्टूडियो ने लिखा
 *  - हर branch में अपना workflow (user के repo में - DK2.0 का नहीं): push पर build, APK artifact `app-apk`
 *  - एक ही signing key (branch `dk-keys`, पहली बार workflow खुद बनाता है) = अगला APK पुराने के ऊपर update हो सके
 */
object AppApkKit {
    const val REPO = "dk-apps"
    const val ARTIFACT = "app-apk"
    const val WORKFLOW = ".github/workflows/dk-apk.yml"
    const val MAX_FIXES = 3
    const val BUILD_FILE = "dk-build.txt"

    fun branch(slug: String): String = "app-" + slug.lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').take(40).ifBlank { "app" }

    /** Android package का नाम: अक्षर से शुरू, सिर्फ़ a-z0-9 */
    fun pkg(slug: String): String {
        val s = slug.lowercase().replace(Regex("[^a-z0-9]"), "").take(30)
        return "com.dk.made." + (if (s.isEmpty() || !s[0].isLetter()) "a$s" else s)
    }

    private fun xml(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "\\'")

    /** user के repo का workflow. [task] = gradle काम, [dir] = project कहाँ (रूट = "") */
    fun workflow(task: String, signed: Boolean): String {
        val key = if (!signed) "" else """
      - name: Signing key (एक ही key - update के लिए)
        run: |
          if git fetch --depth 1 origin dk-keys 2>/dev/null; then
            git show FETCH_HEAD:dk.jks.b64 | base64 -d > dk.jks
          else
            keytool -genkeypair -keystore dk.jks -storepass dkapps-key -keypass dkapps-key -alias dk -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=DK Apps"
            mkdir -p /tmp/k && base64 -w0 dk.jks > /tmp/k/dk.jks.b64 && cd /tmp/k
            git init -q -b dk-keys && git add . && git -c user.name=dk -c user.email=dk@users.noreply.github.com commit -qm "DK signing key [skip ci]"
            git push -q "https://x-access-token:@@{{ github.token }}@github.com/@@{{ github.repository }}.git" dk-keys
          fi"""
        return """
name: DK APK
on:
  push:
    branches: ['app-**']
  workflow_dispatch:
permissions:
  contents: write
jobs:
  apk:
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.9'$key
      - name: Build APK
        run: gradle $task --no-daemon --stacktrace
      - uses: actions/upload-artifact@v4
        with:
          name: $ARTIFACT
          path: '**/build/outputs/apk/**/*.apk'
          retention-days: 7
          if-no-files-found: error
""".trimStart().replace("@@", "$")
    }

    /**
     * वेब / HTML5 खेल -> पूरा Android project (फ़ाइल -> text). [assets] = index.html वगैरह.
     * [internet] = false (खेल): ऐप को नेटवर्क की इजाज़त ही नहीं; फ़ाइलें / निजी जानकारी तक पहुँच कभी नहीं.
     */
    fun webProject(name: String, slug: String, assets: Map<String, String>, internet: Boolean, now: Long): Map<String, String> {
        val p = pkg(slug)
        val out = LinkedHashMap<String, String>()
        out["settings.gradle"] = """
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "dkapp"
include ':app'
""".trimStart()
        out["build.gradle"] = "plugins { id 'com.android.application' version '8.5.2' apply false }\n"
        out["gradle.properties"] = "org.gradle.jvmargs=-Xmx2g\nandroid.useAndroidX=false\n"
        out["app/build.gradle"] = """
plugins { id 'com.android.application' }
android {
    namespace '$p'
    compileSdk 34
    defaultConfig {
        applicationId '$p'
        minSdk 24
        targetSdk 34
        versionCode ${(now / 60_000L % 2_000_000_000L).coerceAtLeast(1L)}
        versionName '1.0'
    }
    signingConfigs {
        dk {
            storeFile rootProject.file('dk.jks')
            storePassword 'dkapps-key'
            keyAlias 'dk'
            keyPassword 'dkapps-key'
        }
    }
    buildTypes {
        release { minifyEnabled false; signingConfig signingConfigs.dk }
    }
    compileOptions { sourceCompatibility JavaVersion.VERSION_17; targetCompatibility JavaVersion.VERSION_17 }
}
""".trimStart()
        val perm = if (internet) "    <uses-permission android:name=\"android.permission.INTERNET\" />\n" else ""
        out["app/src/main/AndroidManifest.xml"] = """
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
$perm    <application android:label="${xml(name.take(40).ifBlank { "DK App" })}" android:allowBackup="false" android:theme="@android:style/Theme.Material.NoActionBar">
        <activity android:name=".MainActivity" android:exported="true" android:configChanges="orientation|screenSize|keyboardHidden|screenLayout|uiMode">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
""".trimStart()
        out["app/src/main/java/" + p.replace('.', '/') + "/MainActivity.java"] = mainJava(p, internet)
        for ((k, v) in assets) out["app/src/main/assets/$k"] = v
        out[WORKFLOW] = workflow(":app:assembleRelease", signed = true)
        out[BUILD_FILE] = "DK build $now\n"
        return out
    }

    private fun mainJava(p: String, internet: Boolean): String = """
package $p;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** DK ने बनाया: फ़ोन की files / निजी जानकारी तक पहुँच नहीं, ${if (internet) "सिर्फ़ इस ऐप के पन्ने" else "बिना इंटरनेट"} */
public class MainActivity extends Activity {
    private WebView web;

    /** खेल DKHost.turn() बुलाते हैं - अकेले ऐप में DK नहीं, तो कुछ नहीं करना */
    public static class Host {
        @JavascriptInterface public void turn() { }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setGeolocationEnabled(false);
        web.addJavascriptInterface(new Host(), "DKHost");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !"file".equals(r.getUrl().getScheme());
            }
        });
        web.loadUrl("file:///android_asset/index.html");
        setContentView(web);
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
""".trimStart()

    /** ऐप स्टूडियो का Android नेटिव project (android/...) -> repo की जड़ + workflow (debug APK) */
    fun nativeProject(files: Map<String, String>, now: Long): Map<String, String>? {
        val src = files.filterKeys { it.startsWith("android/") }.mapKeys { it.key.removePrefix("android/") }
        if (src.keys.none { it == "settings.gradle" || it == "settings.gradle.kts" }) return null
        val out = LinkedHashMap(src)
        out[WORKFLOW] = workflow("assembleDebug", signed = false)
        out[BUILD_FILE] = "DK build $now\n"
        return out
    }

    /** artifact zip में पहला .apk */
    fun pickApk(names: List<String>): String? = names.filter { it.endsWith(".apk", true) }
        .sortedBy { if (it.contains("release", true)) 0 else 1 }.firstOrNull()

    // ------------------------------------------------------------------ गलती ठीक करना (AI)
    const val FIX_SYSTEM = "You fix Android Gradle build errors. Reply ONLY with the corrected files, each as a fenced block whose info string is the file path, " +
        "e.g. ```kotlin app/src/main/java/x/MainActivity.kt\\n...full file...\\n```. Always give the WHOLE file, never a diff. " +
        "Never touch $WORKFLOW, dk.jks or signing. Keep the app's features. End with one line: SUMMARY: <what you fixed, in Hindi>."

    /** AI के लिए: log + project की फ़ाइलें (बड़ी फ़ाइलें छोटी), [budget] अक्षर तक */
    fun fixPrompt(log: String, files: Map<String, String>, round: Int, budget: Int = 60_000): String = buildString {
        append("Build failed (fix round $round of $MAX_FIXES). Error log digest:\n").append(log.take(12_000)).append("\n\nProject files:\n")
        var left = budget
        val mentioned = files.keys.sortedByDescending { k -> log.contains(k.substringAfterLast('/')) }
        for (k in mentioned) {
            if (k == WORKFLOW || k == BUILD_FILE || k.startsWith("app/src/main/assets/")) continue
            val v = files[k].orEmpty()
            if (v.length > left) { append("\n--- $k (छोटा किया)\n").append(v.take(maxOf(0, left))); break }
            append("\n--- $k\n").append(v).append('\n'); left -= v.length
        }
    }

    /** AI का बदला हुआ: सिर्फ़ project की जानी-पहचानी जगहें, workflow / signing कभी नहीं */
    fun allowedFix(path: String, known: Set<String>): Boolean {
        if (path == WORKFLOW || path.startsWith(".github/") || path.contains("..") || path.startsWith("/")) return false
        if (path.endsWith(".jks") || path.endsWith(".keystore")) return false
        return path in known || path.startsWith("app/src/") || path.endsWith(".gradle") || path.endsWith(".gradle.kts") || path == "gradle.properties"
    }

}
