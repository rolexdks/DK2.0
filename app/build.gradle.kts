import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    // 16 नवंबर 2026 (मालिक: "कोड जाँच टूल लगाओ"): Android Lint - पुरानी गलतियाँ baseline में, नई error = CI लाल
    lint {
        baseline = file("lint-baseline.xml")
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = false
        // 7 दिसंबर 2026: Shizuku जुड़ने के बाद test-code वाला lint (lintAnalyzeDebugUnitTest) CI की 2 GiB memory में OOM - test-code का lint नहीं,
        // ऐप का असली code पहले जैसा पूरा lint होता है
        ignoreTestSources = true
    }
    namespace = "com.dk.assistant"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.dk.assistant"
        minSdk = 26
        targetSdk = 34
        // GitHub har build par VERSION_CODE badhata hai -> app ko pata chalta hai ki update naya hai
        val vc = (System.getenv("VERSION_CODE") ?: "3").toInt()
        versionCode = vc
        // Sirf version (3.1 / 3.1.1) - build number nahi. GitHub workflow update ke prakar se banata hai
        versionName = System.getenv("VERSION_NAME") ?: file("../version.txt").readText().trim()
        // नवंबर 2026 (बीटा जाँच): GitHub build.yml का CHANNEL (beta / stable) APK में छपता है; अपने कंप्यूटर पर = local
        val ch = (System.getenv("CHANNEL") ?: "local").trim().lowercase().ifBlank { "local" }
        buildConfigField("String", "DK_CHANNEL", "\"$ch\"")
        // 17 नवंबर 2026 (DK बैकएंड): GitHub Secrets से build के समय (सिर्फ़ ये 5; कोई Cloudflare ID/token/Worker key नहीं).
        // न हों (अपने कंप्यूटर पर) = खाली = ऐप पहले जैसा, सिर्फ़ अपनी keys से. `"` / `\` हटाकर ताकि Java string न टूटे
        fun pub(n: String) = (System.getenv(n) ?: "").trim().replace("\\", "").replace("\"", "")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${pub("VITE_FIREBASE_PROJECT_ID")}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${pub("VITE_FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_AUTH_DOMAIN", "\"${pub("VITE_FIREBASE_AUTH_DOMAIN")}\"")
        buildConfigField("String", "BACKEND_URL", "\"${pub("VITE_BACKEND_URL")}\"")
        buildConfigField("String", "WHATSAPP_NUMBER", "\"${pub("VITE_WHATSAPP_NUMBER")}\"")
    }
    // 2 जनवरी 2027 (मालिक: "Sherpa-ONNX की जगह tinyasr"): DK आवाज़ की libdkasr.so - नीचे buildTinyasr बनाता है
    // (सिर्फ़ arm64-v8a = 64-bit फ़ोन). बाकी SDK की .so (onnxruntime आदि) पहले जैसी, सब ABI.
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("tinyasr/jniLibs"))

    // Hamesha ek hi key se sign -> purane app ke upar naya update install ho sake
    // 1) GitHub: DK_KEYSTORE / DK_KS_PASS env (पहले जैसा)  2) अपने कंप्यूटर पर: keystore.properties (git-ignored, docs/RELEASE.md)
    val ksProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { input -> this.load(input) }
    }
    val ksPath = System.getenv("DK_KEYSTORE") ?: ksProps.getProperty("storeFile")
    val ksPass = System.getenv("DK_KS_PASS") ?: ksProps.getProperty("storePassword")
    val keyPass = System.getenv("DK_KS_PASS") ?: ksProps.getProperty("keyPassword") ?: ksPass
    signingConfigs {
        create("dk") {
            if (ksPath != null && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = System.getenv("DK_KEY_ALIAS") ?: ksProps.getProperty("keyAlias") ?: "dk"
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            // DK AI Part 15: R8 (छोटा APK) सिर्फ़ DK_MINIFY=1 पर - फ़ोन पर जाँचे बिना default नहीं बदला
            val minify = System.getenv("DK_MINIFY") == "1"
            isMinifyEnabled = minify
            isShrinkResources = minify
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (ksPath != null && file(ksPath).exists())
                signingConfigs.getByName("dk") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        viewBinding = false
        buildConfig = true
    }
    // नवंबर 2026 (मालिक): Kokoro TTS पूरी तरह हटाया (APK ~140 MB -> छोटा). बैकअप: branch backup/dk-kokoro-default
    // व्यवहार वाले tests (Robolectric) को असली layout / theme / strings चाहिए
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    // v3.66: आवाज़-पहचान (ONNX Runtime) सिर्फ़ arm64 फ़ोनों के लिए - APK करीब +13 MB ही बढ़े।
    // 32-bit / x86 पर .so नहीं: वहाँ पहचान अपने-आप बंद रहती है और DK पहले की तरह सब सुनता है (कुछ टूटता नहीं)
    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += setOf(
                "lib/x86/libonnxruntime.so", "lib/x86/libonnxruntime4j_jni.so",
                "lib/x86_64/libonnxruntime.so", "lib/x86_64/libonnxruntime4j_jni.so",
                "lib/armeabi-v7a/libonnxruntime.so", "lib/armeabi-v7a/libonnxruntime4j_jni.so",
                // 26 दिसंबर 2026: DK दोस्त 3D - Filament की .so (~6 MB हर ABI) APK में नहीं; फ़ोन Maven Central की AAR से
                // अपने ABI वाली उतारता है (mascot/MascotNative.kt). APK में सिर्फ़ Java classes
                "**/libfilament-jni.so", "**/libgltfio-jni.so",
            )
        }
    }
}

dependencies {
    // APK साइज़ नियम (AGENTS.md §8): भारी चीज़ (मॉडल, .so वाली SDK, फ़ॉन्ट/वीडियो) APK में नहीं - internet से download.
    // 25 नवंबर 2026: ML Kit translate (+7 MB) इसी नियम से हटाया - UI अनुवाद अब internet से (UiMt.kt)
    implementation("androidx.core:core-ktx:1.13.1")
    // 26 दिसंबर 2026: DK दोस्त 3D (Filament) - .so ऊपर packaging.excludes से बाहर, संस्करण = MascotFiles.FILAMENT_VERSION
    implementation("com.google.android.filament:filament-android:1.75.0")
    implementation("com.google.android.filament:gltfio-android:1.75.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    // v3.66: "सिर्फ़ मेरी आवाज़" - फ़ोन पर ही आवाज़-पहचान (MIT). 1.22 इस मॉडल पर थोड़ा ग़लत नतीजा देता था, 1.31 = Python जैसा
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.31.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    // 15 नवंबर 2026 (मालिक): भारी मॉडल / 3D कैरेक्टर APK में नहीं - ModelManager इंटरनेट से (स्क्रीन बंद हो तब भी) डाउनलोड करे
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // DK AI Website Forge: 3D scene को app के assets से https पर चलाने के लिए (WebViewAssetLoader)
    implementation("androidx.webkit:webkit:1.11.0")
    // 12 दिसंबर 2026: DK Photo कीबोर्ड - बटन छोड़ने पर असली स्प्रिंग-उछाल (SpringAnimation)
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
    // 22 दिसंबर 2026: कीबोर्ड में फ़ोन के पासवर्ड मैनेजर के inline सुझाव (छोटा, ~40KB)
    implementation("androidx.autofill:autofill:1.1.0")
    // v3.40: DK लाइव का कैमरा (preview + हर सेकंड एक तस्वीर Gemini को)
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    // v3.72: कनेक्टर हब - Google login (Drive/Gmail/Calendar...) बिना client secret, token Play services देता है
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    // 14 नवंबर 2026: DKAI Terminal की `apk` कमांड - फ़ोन पर ही बने ऐप को sign करना (Google की अपनी apksig, pure Java)
    implementation("com.android.tools.build:apksig:8.5.2")
    // 7 दिसंबर 2026 (मालिक: WRITE_SECURE_SETTINGS बिना PC): Shizuku API (~60KB, mavenCentral) - DK खुद `pm grant` चलाए
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // 21 नवंबर 2026 (मालिक: "ऐप का MB घटाओ"): k2-fsa का AAR (9.5 MB, अपना अलग onnxruntime) हटा - बोली लिखना अब
    // ऊपर वाले onnxruntime-android से ही (IndicConformer). मॉडल APK में नहीं - ModelManager Wi-Fi पर उतारता है.
    testImplementation("junit:junit:4.13.2")
    // Android ka org.json unit test me khali (stub) hota hai - asli wala
    testImplementation("org.json:json:20240303")
    // व्यवहार वाले tests (नवंबर 2026): असली Context / SharedPreferences फ़ोन के बिना - code की लाइन नहीं, असली नतीजा जाँचो
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
}

// v3.89: test fail हो तो पूरा कारण log में (expected/actual + कौन-सी लाइन) - वरना सिर्फ़ "AssertionError at X.kt:68" आता था
// और कोडिंग एजेंट का डिबगर असली वजह देख ही नहीं पाता था. सिर्फ़ log का रूप बदलता है, कोई test या build नहीं.
tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
        showStackTraces = true
    }
}

// 14 नवंबर 2026 (मालिक): "Terminal से ऐप बनाओ और इंस्टॉल करने लायक बनाओ". `:apkshell` (छोटा WebView साँचा) का
// बिना-sign APK हर build में DK के assets में `dk_apkshell.apk` नाम से जाता है - फ़ोन पर DkaiApk इसी से असली APK बनाता है.
abstract class DkShellApkTask : DefaultTask() {
    @get:InputFile abstract val apk: RegularFileProperty
    @get:OutputDirectory abstract val outDir: DirectoryProperty
    @TaskAction fun copy() {
        val d = outDir.get().asFile
        d.deleteRecursively(); d.mkdirs()
        apk.get().asFile.copyTo(File(d, "dk_apkshell.apk"), overwrite = true)
    }
}
val dkShellApk = tasks.register<DkShellApkTask>("dkShellApk") {
    dependsOn(":apkshell:assembleRelease")
    apk.set(rootProject.layout.projectDirectory.file("apkshell/build/outputs/apk/release/apkshell-release-unsigned.apk"))
    outDir.set(layout.buildDirectory.dir("generated/dkshell"))
}
androidComponents {
    onVariants { v -> v.sources.assets?.addGeneratedSourceDirectory(dkShellApk, DkShellApkTask::outDir) }
}

// ---- 2 जनवरी 2027 (मालिक: "Sherpa-ONNX हटाकर tinyasr लगाओ, बिल्ड GitHub Actions में"): DK आवाज़ (tinyasr) ----
// Rust वाली tinyasr (Apache-2.0) का पक्का commit. बदलना हो तो यहाँ commit + app/src/main/tinyasr/include/tinyasr.h दोनों.
// 1) libtinyasr.a = cargo build --release --features c-api --target aarch64-linux-android
// 2) libdkasr.so  = NDK clang: app/src/main/tinyasr/dkasr.c (JNI पुल) + libtinyasr.a, strip
val tinyasrRepo = "https://github.com/dkaraush/tinyasr"
val tinyasrCommit = "82df8aaa266baacd80f54f80459028dd24e55b31"
val tinyasrApi = 26   // = minSdk

/** runner का NDK ($ANDROID_NDK_LATEST_HOME / ANDROID_NDK_HOME), नहीं तो SDK के ndk/ में सबसे नया */
fun ndkDir(): File? {
    val env = listOf("ANDROID_NDK_LATEST_HOME", "ANDROID_NDK_HOME", "ANDROID_NDK_ROOT")
        .mapNotNull { System.getenv(it)?.takeIf { p -> p.isNotBlank() }?.let(::File) }
    val sdk = listOfNotNull(System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"))
        .flatMap { File(it, "ndk").listFiles()?.sortedByDescending { d -> d.name }.orEmpty() }
    return (env + sdk).firstOrNull { File(it, "source.properties").isFile && File(it, "toolchains/llvm/prebuilt").isDirectory }
}

fun tool(name: String): String {
    val home = File(System.getProperty("user.home"), ".cargo/bin/$name")
    val env = System.getenv("CARGO_HOME")?.let { File(it, "bin/$name") }
    return listOfNotNull(env, home).firstOrNull { it.canExecute() }?.absolutePath ?: name
}

fun runCmd(dir: File, vararg cmd: String, okFail: Boolean = false, env: Map<String, String> = emptyMap()) {
    val pb = ProcessBuilder(*cmd).directory(dir).redirectErrorStream(true)
    pb.environment().putAll(env)
    val p = pb.start()
    val out = p.inputStream.bufferedReader().readText()
    val code = p.waitFor()
    if (code != 0 && !okFail) throw GradleException("tinyasr: `${cmd.joinToString(" ")}` नाकाम ($code)\n${out.takeLast(4000)}")
}

val buildTinyasr by tasks.registering {
    description = "DK आवाज़: libtinyasr.a (Rust) + libdkasr.so (JNI) - arm64-v8a"
    val root = layout.buildDirectory.dir("tinyasr").get().asFile
    val jni = file("src/main/tinyasr")
    val so = File(root, "jniLibs/arm64-v8a/libdkasr.so")
    inputs.property("commit", tinyasrCommit)
    inputs.dir(jni)
    outputs.file(so)
    doLast {
        val ndk = ndkDir() ?: throw GradleException("tinyasr: NDK नहीं मिला (ANDROID_NDK_HOME / ANDROID_HOME/ndk)")
        val bin = File(ndk, "toolchains/llvm/prebuilt").listFiles()!!.first { it.isDirectory }.resolve("bin")
        val clang = File(bin, "aarch64-linux-android$tinyasrApi-clang").absolutePath
        val src = File(root, "src")
        val mark = File(src, ".dk-commit")
        if (!mark.isFile || mark.readText().trim() != tinyasrCommit) {
            src.deleteRecursively(); src.mkdirs()
            runCmd(src, "git", "init", "-q")
            runCmd(src, "git", "fetch", "-q", "--depth", "1", tinyasrRepo, tinyasrCommit)
            runCmd(src, "git", "checkout", "-q", "FETCH_HEAD")
            mark.writeText(tinyasrCommit)
        }
        // हमारा header वही हो जो इस commit का - वरना JNI गलत function बुलाएगा
        if (File(src, "include/tinyasr.h").readText() != File(jni, "include/tinyasr.h").readText())
            throw GradleException("tinyasr: app/src/main/tinyasr/include/tinyasr.h इस commit ($tinyasrCommit) के header से अलग है - दोबारा copy करें")
        runCmd(src, tool("rustup"), "target", "add", "aarch64-linux-android", okFail = true)
        val cc = mapOf(
            "CC_aarch64_linux_android" to clang,
            "AR_aarch64_linux_android" to File(bin, "llvm-ar").absolutePath,
            "CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER" to clang,
        )
        runCmd(src, tool("cargo"), "build", "--release", "--features", "c-api", "--target", "aarch64-linux-android",
            "--target-dir", File(root, "target").absolutePath, env = cc)
        val lib = File(root, "target/aarch64-linux-android/release/libtinyasr.a")
        so.parentFile.mkdirs()
        // Rust staticlib का बिना इस्तेमाल वाला हिस्सा बाहर (APK छोटा); 16 KB पेज वाले फ़ोन भी
        runCmd(root, clang, "-shared", "-fPIC", "-O2", "-I", File(jni, "include").absolutePath,
            File(jni, "dkasr.c").absolutePath, lib.absolutePath, "-llog", "-lm", "-ldl",
            "-Wl,--gc-sections", "-Wl,-z,max-page-size=16384", "-Wl,-soname,libdkasr.so", "-o", so.absolutePath)
        runCmd(root, File(bin, "llvm-strip").absolutePath, "--strip-unneeded", so.absolutePath)
    }
}
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("JniLibFolders")) dependsOn(buildTinyasr)
}
