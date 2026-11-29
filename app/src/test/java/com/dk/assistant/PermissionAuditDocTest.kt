package com.dk.assistant

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 29 नवंबर 2026 (मालिक: "Permissions की audit list बनाओ जो AI prompt injection से risky हैं").
 * docs/PERMISSIONS_AUDIT.md में हर manifest permission का खतरा लिखा है. कोई नई permission जुड़े और ऑडिट में न लिखी जाए
 * = यह test लाल, ताकि नई ताकत बिना जाँच के ऐप में न आए.
 */
class PermissionAuditDocTest {
    private fun file(vararg paths: String): File = paths.map { File(it) }.first { it.exists() }

    private val manifest by lazy { file("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").readText() }
    private val audit by lazy { file("../docs/PERMISSIONS_AUDIT.md", "docs/PERMISSIONS_AUDIT.md").readText() }

    private fun permissions(): List<String> =
        Regex("""<uses-permission\s+android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toList()

    @Test fun everyManifestPermission_isInTheAudit() {
        val perms = permissions()
        assertTrue("manifest में permissions नहीं मिलीं", perms.size >= 30)
        val missing = perms.filter { !audit.contains("`$it`") }
        assertTrue("ये permissions docs/PERMISSIONS_AUDIT.md में नहीं लिखीं: $missing", missing.isEmpty())
    }

    @Test fun everyPermission_hasARiskLevel() {
        // §10 की तालिका: | `permission` | 🔴/🟠/🟡/🟢 | ... |
        val rows = Regex("""^\| `([^`]+)` \| (🔴|🟠|🟡|🟢) \|""", RegexOption.MULTILINE).findAll(audit).map { it.groupValues[1] }.toSet()
        val noLevel = permissions().filter { it !in rows }
        assertTrue("इनका खतरे का स्तर (🔴/🟠/🟡/🟢) नहीं लिखा: $noLevel", noLevel.isEmpty())
    }

    @Test fun specialAccess_isAudited() {
        // Accessibility, Notification access और डिफ़ॉल्ट असिस्टेंट - सबसे ताकतवर, manifest में service के रूप में
        for (bind in listOf("BIND_ACCESSIBILITY_SERVICE", "BIND_NOTIFICATION_LISTENER_SERVICE", "BIND_VOICE_INTERACTION")) {
            assertTrue("$bind manifest में है", manifest.contains(bind))
            assertTrue("$bind का ऑडिट लिखा है", audit.contains("`$bind`"))
        }
    }
}
