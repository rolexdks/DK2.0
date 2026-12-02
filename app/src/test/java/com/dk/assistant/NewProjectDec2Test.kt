package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: नया रिपो + ढाँचा code से */
class NewProjectDec2Test {
    @Test fun parsesAsk() {
        val w = NewProject.parse("नया रिपो my-shop बनाओ वेबसाइट के लिए")!!
        assertEquals("my-shop", w.name); assertEquals(ProjectKind.Kind.WEB, w.kind); assertTrue(w.public)
        val n = NewProject.parse("create new repo named todo-api with node")!!
        assertEquals("todo-api", n.name); assertEquals(ProjectKind.Kind.NODE, n.kind); assertFalse(n.public)
        assertEquals(ProjectKind.Kind.PYTHON, NewProject.parse("new project called bot1 in python")!!.kind)
        assertNull(NewProject.parse("login screen में नया बटन जोड़ो"))
        assertNull(NewProject.parse("नया रिपो बनाओ"))
    }

    @Test fun scaffoldIsDetectedAndPassesStaticCheck() {
        for (k in listOf(ProjectKind.Kind.WEB, ProjectKind.Kind.NODE, ProjectKind.Kind.PYTHON)) {
            val files = NewProject.scaffold(NewProject.Ask("demo", k, true))
            assertEquals(k, ProjectKind.detect(files.keys))
            assertTrue(ProjectKind.staticCheck(files, files.keys).toString(), ProjectKind.staticCheck(files, files.keys).isEmpty())
        }
        assertTrue(NewProject.scaffold(NewProject.Ask("demo", ProjectKind.Kind.NODE, false)).getValue("index.js").contains("\${name}"))
        assertEquals("my-app", NewProject.safeName("my app"))
    }
}
