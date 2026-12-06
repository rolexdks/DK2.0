package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 6 दिसंबर 2026: deleteRef का नतीजा (कारण सहित) और फ़ाइल-जाँच की एक सार-लाइन */
class GitHubFastCommitTest {
    @Test fun delete_204_isDeleted() {
        val r = GitHub.delResult(204, "")
        assertEquals(GitHub.Del.DELETED, r.kind); assertTrue(r.ok)
    }

    @Test fun delete_404_422_isAbsent_notRed() {
        for (c in listOf(404, 422)) {
            val r = GitHub.delResult(c, "{\"message\":\"Reference does not exist\",\"status\":\"$c\"}")
            assertEquals(GitHub.Del.ABSENT, r.kind); assertTrue(r.ok)
            assertEquals("branch पहले से नहीं थी", r.text)
        }
    }

    @Test fun delete_401_403_saysPermission() {
        for (c in listOf(401, 403)) {
            val r = GitHub.delResult(c, "{\"message\":\"Resource not accessible by personal access token\"}")
            assertEquals(GitHub.Del.NO_PERMISSION, r.kind); assertFalse(r.ok)
            assertTrue(r.text.startsWith(GitHub.NO_WRITE))
            assertTrue(r.text.contains("HTTP $c")); assertTrue(r.text.contains("Resource not accessible"))
        }
        assertEquals("टोकन में Contents: Read and write की अनुमति नहीं है।", GitHub.NO_WRITE)
    }

    @Test fun delete_other_showsStatusAndBody() {
        val r = GitHub.delResult(500, "{\"message\":\"Server Error\"}")
        assertEquals(GitHub.Del.FAILED, r.kind); assertFalse(r.ok)
        assertEquals("HTTP 500: Server Error", r.text)
    }

    @Test fun summaryLine() {
        assertEquals("22 फ़ाइलें जाँची: 20 नई, 2 बदली।", CoderLive.checkedLine(22, 20, 2))
    }

    @Test fun failedTool_showsReason_realErrorStaysRed() {
        CoderLive.begin()
        val t = CoderLive.toolStart("deleteRef"); CoderLive.toolEnd(t, false, note = "HTTP 500: Server Error")
        val e = CoderLive.view().all.first { it.id == t }
        assertEquals(CoderLive.State.FAILED, e.state); assertFalse(CoderLive.calm(e))
        assertEquals("GitHub • deleteRef — नहीं हुआ: HTTP 500: Server Error", CoderLive.label(e))
        val t2 = CoderLive.toolStart("deleteRef"); CoderLive.toolEnd(t2, true, note = "branch पहले से नहीं थी")
        assertEquals("GitHub • deleteRef — branch पहले से नहीं थी", CoderLive.label(CoderLive.view().all.first { it.id == t2 }))
        val t3 = CoderLive.toolStart("createRef"); CoderLive.toolEnd(t3, true)
        assertEquals("GitHub • createRef — पूरा हुआ", CoderLive.label(CoderLive.view().all.first { it.id == t3 }))
        CoderLive.clear()
    }
}
