package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2 दिसंबर 2026: किसी भी रिपो का एक बार का DK सेटअप (code से बनी फ़ाइलें) */
class RepoSetupDec2Test {
    private fun asset(name: String): String? = File("src/main/assets/$name").takeIf { it.exists() }?.readText()

    @Test fun templatesExistAndRunnerMatchesOurs() {
        RepoSetup.ASSETS.values.forEach { assertTrue(it, asset(it) != null) }
        // app में रखा runner = DK2.0 का अपना runner (दोनों अलग न हों)
        val ours = File("../.devcontainer/dk-runner.sh")
        if (ours.exists()) assertEquals(ours.readText(), asset("dk_setup/dk-runner.sh"))
        val yml = asset("dk_setup/dk-check.yml")!!
        assertTrue(yml.contains("workflow_dispatch") && yml.contains("pull_request"))
        assertEquals("dk-check.yml", Seven.dispatchable(listOf("dk-check.yml" to yml)))
        assertTrue(Seven.testScore(yml) >= 10)
    }

    @Test fun addsOnlyMissingFiles() {
        val tpl: (String) -> String? = { "x:$it" }
        val all = RepoSetup.files(ProjectKind.Kind.NODE, setOf("package.json"), public = true, template = tpl)
        assertEquals(setOf(RepoSetup.DEVC, RepoSetup.RUNNER, RepoSetup.START, RepoSetup.CHECK, RepoSetup.DEPENDABOT, RepoSetup.CODEQL), all.keys)
        val priv = RepoSetup.files(ProjectKind.Kind.NODE, setOf("package.json", ".devcontainer/devcontainer.json", RepoSetup.CHECK), public = false, template = tpl)
        assertEquals(setOf(RepoSetup.DEPENDABOT), priv.keys)
        assertTrue(RepoSetup.dependabot(ProjectKind.Kind.ANDROID).contains("package-ecosystem: gradle"))
        assertNull(RepoSetup.codeql(ProjectKind.Kind.ANDROID))
        assertTrue(RepoSetup.codeql(ProjectKind.Kind.PYTHON)!!.contains("languages: python"))
    }

    @Test fun asksAndBranch() {
        assertTrue(RepoSetup.asks("मेरे रिपो का सेटअप करो"))
        assertTrue(RepoSetup.asks("setup repo for DK"))
        assertTrue(RepoSetup.asks("DK setup"))
        assertFalse(RepoSetup.asks("login screen में बटन जोड़ो"))
        assertTrue(RepoSetup.branch().startsWith("feature/dk-setup-"))
        assertTrue(RepoSetup.advice(403, "").contains("Workflows"))
    }
}
