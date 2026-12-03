package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.clauder.tasks.ProjectLook.Glyph
import to.wim.clauder.tasks.ProjectLook.Tint

class ProjectLookTest {
    @Test
    fun `icon names pick a shape by their words, in any case or style`() {
        assertEquals(Glyph.Calendar, ProjectLook.glyph("calendar"))
        assertEquals(Glyph.Chart, ProjectLook.glyph("chartLine"))
        assertEquals(Glyph.Bell, ProjectLook.glyph("conciergeBell"))
        assertEquals(Glyph.School, ProjectLook.glyph("graduation-cap"))
        assertEquals(Glyph.Code, ProjectLook.glyph("CODE"))
        assertEquals(Glyph.Terminal, ProjectLook.glyph("terminal_window"))
    }

    @Test
    fun `earlier words win where names overlap`() {
        assertEquals(Glyph.Bookmark, ProjectLook.glyph("bookmark"))
        assertEquals(Glyph.Music, ProjectLook.glyph("musicNote"))
        assertEquals(Glyph.Book, ProjectLook.glyph("bookOpen"))
    }

    @Test
    fun `no icon or an unknown one is a folder`() {
        assertEquals(Glyph.Folder, ProjectLook.glyph(null))
        assertEquals(Glyph.Folder, ProjectLook.glyph(""))
        assertEquals(Glyph.Folder, ProjectLook.glyph("zebraCrossing"))
    }

    @Test
    fun `colour names pick a tint`() {
        assertEquals(Tint.Green, ProjectLook.tint("green"))
        assertEquals(Tint.Blue, ProjectLook.tint("Sky Blue"))
        assertEquals(Tint.Orange, ProjectLook.tint("clay"))
        assertEquals(Tint.Gray, ProjectLook.tint("slate-500"))
        assertEquals(Tint.Default, ProjectLook.tint("tartan"))
        assertEquals(Tint.Default, ProjectLook.tint(null))
    }

    @Test
    fun `hex colours pick the tint nearest their hue, grey when they have hardly any colour`() {
        assertEquals(Tint.Red, ProjectLook.tint("#D93025"))
        assertEquals(Tint.Orange, ProjectLook.tint("#D97757"))
        assertEquals(Tint.Yellow, ProjectLook.tint("#F2C94C"))
        assertEquals(Tint.Green, ProjectLook.tint("2e9e6b"))
        assertEquals(Tint.Teal, ProjectLook.tint("#00ACC1"))
        assertEquals(Tint.Blue, ProjectLook.tint("#1A73E8"))
        assertEquals(Tint.Purple, ProjectLook.tint("#8E24AA"))
        assertEquals(Tint.Pink, ProjectLook.tint("#E91E63"))
        assertEquals(Tint.Gray, ProjectLook.tint("#777777"))
        assertEquals(Tint.Gray, ProjectLook.tint("#000000"))
        assertEquals(Tint.Default, ProjectLook.tint("#12345"))
    }

    @Test
    fun `of combines both`() {
        assertEquals(ProjectLook(Glyph.Rocket, Tint.Purple), ProjectLook.of("rocket", "violet"))
        assertEquals(ProjectLook(Glyph.Folder, Tint.Default), ProjectLook.of(null, null))
    }
}
