package com.dk.assistant.mascot

import com.dk.assistant.plus.models.ModelCatalog

/**
 * 26 दिसंबर 2026 (मालिक: "DK दोस्त 3D - Filament से पारदर्शी पृष्ठभूमि पर, APK का MB न बढ़े"):
 * होम के 3D दोस्त की तीन फ़ाइलें - कोई भी APK में नहीं (AGENTS.md §8), सब SHA-256 pinned, पहली बार चुनने पर उतरती हैं.
 *
 *  - `dk_mascot_v1.glb` (1.9 MB) - DK2.0 रिपो की `mascot/` से (Blender स्क्रिप्ट वहीं)
 *  - Filament + gltfio की Maven Central AAR - फ़ोन उनमें से सिर्फ़ अपने ABI की `.so` निकालता है
 *    ([MascotNative]). APK में Filament की सिर्फ़ Java classes (~350 KB), `.so` नहीं (build.gradle.kts `excludes`).
 *
 * यह सूची [ModelCatalog.ALL] में नहीं (पुराने "3D कैरेक्टर हटाओ" वाले test की शर्त: उस सूची में .glb नहीं) -
 * पर वही [ModelCatalog.Asset] / [ModelCatalog.problems] / [com.dk.assistant.plus.models.ModelManager.download].
 * Android import नहीं -> JVM test.
 */
object MascotFiles {

    /**
     * Filament का संस्करण - build.gradle.kts वाला ही (Java classes और .so एक ही संस्करण के होने चाहिए).
     * 1.75.0 = आख़िरी जिसे kotlin-stdlib 2.x नहीं चाहिए और classes Java 17 (हमारा Kotlin 1.9 / AGP 8.5)
     */
    const val FILAMENT_VERSION = "1.75.0"

    private const val REPO_MAIN = "https://raw.githubusercontent.com/rolexdks/DK2.0/main/mascot/"
    /** merge से पहले (PR वाला APK) भी चले - वही फ़ाइल commit-pinned (बदल न सके) */
    private const val REPO_PIN = "https://raw.githubusercontent.com/rolexdks/DK2.0/dd92b7917e8f8b074550de51df5f6593b3595e67/mascot/"
    /** चंदू की GLB वाला commit (merge से पहले भी चले) */
    private const val CHANDU_PIN = "https://raw.githubusercontent.com/rolexdks/DK2.0/4e1f14a9f785dc8d583ec9516f99877d20aa8ffe/mascot/"
    private const val MAVEN = "https://repo1.maven.org/maven2/com/google/android/filament/"
    private const val MAVEN2 = "https://repo.maven.apache.org/maven2/com/google/android/filament/"

    val GLB = ModelCatalog.Asset(
        "dk_mascot_v1", ModelCatalog.Kind.MASCOT, "DK दोस्त 3D मॉडल", "शरीर, रिग (हड्डियाँ), आँख / मुँह के shape key, 6 हलचल",
        "dk_mascot_v1.glb", listOf(REPO_MAIN + "dk_mascot.glb", REPO_PIN + "dk_mascot.glb"),
        "694a97537ce6301c9926fce83622d98144579e1f0519d3d4a80ee2c99066ff50", 1_933_000L, "DK2.0 (अपना)",
    )
    val FILAMENT = ModelCatalog.Asset(
        "filament_android_1750", ModelCatalog.Kind.MASCOT, "Filament 3D इंजन", "Google Filament (GPU से 3D) - फ़ोन के ABI की .so",
        "filament_android_1_75_0.aar", aar("filament-android"),
        "cfda4dc400147daf9d7433aee71034b644bf01e928a5bc2fe8f84f53e569d73e", 5_453_372L, "Apache-2.0",
    )
    val GLTFIO = ModelCatalog.Asset(
        "gltfio_android_1750", ModelCatalog.Kind.MASCOT, "Filament glTF लोडर", "GLB पढ़ना, हड्डियाँ, हलचल, shape key",
        "gltfio_android_1_75_0.aar", aar("gltfio-android"),
        "1db729e7e3b372eb00f09cf20a03e6a6ea539a74f640faeb15e3ecaeeba25dc3", 6_081_008L, "Apache-2.0",
    )
    val ASSETS: List<ModelCatalog.Asset> = listOf(GLB, FILAMENT, GLTFIO)

    /**
     * 26 दिसंबर 2026 (मालिक: "तस्वीर वाला गहरा नीला रोएँदार पात्र हूबहू, असली 3D"): DK चंदू - तैरता होम-स्क्रीन पात्र.
     * रोएँ = 12 परत (shell fur) + धागे वाली texture, इसलिए 2 MB से बड़ा (~8 MB) - APK में नहीं, पहली बार चुनने पर
     * एक बार उतरता है (SHA-256 pinned). Blender स्क्रिप्ट: रिपो की `mascot/build_dk_chandu.py`.
     * 27 दिसंबर 2026 (v2): मुँह की परत उल्टी थी (पीछे की ओर) - Filament पीछे वाली सतह नहीं बनाता, इसलिए फ़ोन पर मुँह
     * नहीं दिखता था. v2 में मुँह सामने की ओर + रोएँ का नीला तस्वीर से मिलाया. पुरानी v1 फ़ाइल [ModelCatalog.REMOVED_FILES] से मिटती है.
     */
    val CHANDU = ModelCatalog.Asset(
        "dk_chandu_v2", ModelCatalog.Kind.MASCOT, "DK चंदू 3D मॉडल",
        "रोएँदार शरीर (12 परत), रिग, 19 shape key, 26 हलचल, 10 चिह्न (Zzz ? !! 💢 दिल आँसू तारा V)",
        "dk_chandu_v2.glb", listOf(REPO_MAIN + "dk_chandu.glb", CHANDU_PIN + "dk_chandu.glb"),
        "ba9dce699d0b61ec37a0d7d8b673ec7a0e520f63c5ef0ffb2b69365930e01082", 8_416_904L, "DK2.0 (अपना)",
    )
    /** चंदू के लिए कुल फ़ाइलें (.so पुराने दोस्त वाली ही) */
    val CHANDU_ASSETS: List<ModelCatalog.Asset> = listOf(CHANDU, FILAMENT, GLTFIO)

    private fun aar(name: String) = listOf(MAVEN, MAVEN2).map { "$it$name/$FILAMENT_VERSION/$name-$FILAMENT_VERSION.aar" }

    const val LIB_FILAMENT = "libfilament-jni.so"
    const val LIB_GLTFIO = "libgltfio-jni.so"

    /** AAR में जिन ABI की .so हैं - पसंद का क्रम फ़ोन का ([android.os.Build.SUPPORTED_ABIS]) */
    val ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    /** फ़ोन के ABI में से पहला जो AAR में है; कोई नहीं = null (होम 2D orb पर रहता) */
    fun abi(supported: Array<String>?): String? = supported?.firstOrNull { it in ABIS }

    /** AAR (zip) के अंदर .so का रास्ता */
    fun entry(abi: String, lib: String): String = "jni/$abi/$lib"

    /** load करने का क्रम: पहले filament (gltfio की DT_NEEDED), फिर gltfio */
    val LOAD_ORDER: List<Pair<ModelCatalog.Asset, String>> = listOf(FILAMENT to LIB_FILAMENT, GLTFIO to LIB_GLTFIO)

    /** पहली बार कुल कितना उतरेगा (Settings के संदेश के लिए) */
    val totalBytes: Long get() = ASSETS.sumOf { it.bytes }
    val totalMb: String get() = String.format(java.util.Locale.US, "%.0f MB", totalBytes / 1_048_576.0)
}
