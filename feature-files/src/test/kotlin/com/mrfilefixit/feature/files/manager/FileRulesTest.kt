package com.mrfilefixit.feature.files.manager

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FileRulesTest {
    private fun file(name: String, size: Long = 0, date: Long = 0) = FileItem("/s/$name", name, false, size, date)
    private fun folder(name: String) = FileItem("/s/$name", name, true, 0, 0)

    @Test
    fun `kinds and categories follow the extension`() {
        assertEquals(FileKind.AUDIO, FileRules.kindOf("song.AAC"))
        assertEquals(FileKind.VIDEO, FileRules.kindOf("clip.mkv"))
        assertEquals(FileKind.PDF, FileRules.kindOf("a.pdf"))
        assertEquals(FileKind.ARCHIVE, FileRules.kindOf("b.zip"))
        assertEquals(FileKind.APK, FileRules.kindOf("app.apk"))
        assertEquals(FileKind.OTHER, FileRules.kindOf("noext"))
        assertTrue(FileRules.inCategory("photo.jpg", FileCategory.IMAGES))
        assertTrue(FileRules.inCategory("a.docx", FileCategory.DOCUMENTS))
        assertFalse(FileRules.inCategory("a.mp3", FileCategory.VIDEOS))
    }

    @Test
    fun `unsafe names are cleaned or refused`() {
        assertEquals("a_b", FileRules.sanitizeName("a/b"))
        assertEquals("report", FileRules.sanitizeName("  report.. "))
        assertNull(FileRules.sanitizeName(".."))
        assertNull(FileRules.sanitizeName("   "))
        assertNull(FileRules.sanitizeName("/"))
    }

    @Test
    fun `a taken name gets a number before the extension`() {
        val taken = setOf("Report.pdf", "Report (1).pdf", "Photos")
        assertEquals("Report (2).pdf", FileRules.uniqueName("Report.pdf", false) { it in taken })
        assertEquals("Photos (1)", FileRules.uniqueName("Photos", true) { it in taken })
        assertEquals("New.txt", FileRules.uniqueName("New.txt", false) { it in taken })
    }

    @Test
    fun `folders come first and names sort naturally`() {
        val items = listOf(file("file 10"), folder("zeta"), file("file 2"), file("File 1"))
        val sorted = items.sortedWith(FileRules.comparator(SortOrder(SortField.NAME, ascending = true)))
        assertEquals(listOf("zeta", "File 1", "file 2", "file 10"), sorted.map { it.name })
        val bySize = listOf(file("a", 5), file("b", 50), folder("f"))
            .sortedWith(FileRules.comparator(SortOrder(SortField.SIZE, ascending = false)))
        assertEquals(listOf("f", "b", "a"), bySize.map { it.name })
    }

    @Test
    fun `a folder cannot be copied or moved into itself`() {
        assertTrue(FileRules.isSameOrInside("/s/A", "/s/A"))
        assertTrue(FileRules.isSameOrInside("/s/A/B", "/s/A/"))
        assertFalse(FileRules.isSameOrInside("/s/AB", "/s/A"))
    }

    @Test
    fun `breadcrumbs and the storage bar`() {
        assertEquals(listOf("Download", "A"), FileRules.crumbs("/storage/emulated/0/Download/A", "/storage/emulated/0"))
        assertEquals(emptyList<String>(), FileRules.crumbs("/storage/emulated/0", "/storage/emulated/0/"))
        assertEquals(0.75f, FileRules.usedFraction(100, 25))
        assertEquals(0f, FileRules.usedFraction(0, 0))
    }

    @Test
    fun `file names never reach logs`() {
        assertFalse(file("secret-passport.pdf").toString().contains("secret"))
    }

    @Test
    fun `the Safe Folder PIN is salted, checked and limited to 4 to 8 digits`() {
        val stored = PinHasher.hash("1234")
        assertTrue(PinHasher.verify("1234", stored))
        assertFalse(PinHasher.verify("1235", stored))
        assertNotEquals(stored, PinHasher.hash("1234"))
        assertFalse(PinHasher.verify("1234", "garbage"))
        assertTrue(PinHasher.isValid("0000"))
        assertFalse(PinHasher.isValid("123"))
        assertFalse(PinHasher.isValid("12a4"))
        assertFalse(PinHasher.isValid("123456789"))
    }
}
