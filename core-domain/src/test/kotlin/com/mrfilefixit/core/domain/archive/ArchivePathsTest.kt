package com.mrfilefixit.core.domain.archive

import com.mrfilefixit.core.domain.result.Result
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class ArchivePathsTest {
    @ParameterizedTest
    @ValueSource(strings = ["../evil.sh", "a/../../evil.sh", "..", "/", "", "./././", "a\\..\\..\\x"])
    fun `paths that escape or name nothing are skipped`(path: String) {
        assertNull(ArchivePaths.safeSegments(path))
    }

    @Test
    fun `absolute and drive paths stay inside the destination`() {
        assertEquals(listOf("etc", "passwd"), ArchivePaths.safeSegments("/etc/passwd"))
        assertEquals(listOf("C", "Windows", "x.dll"), ArchivePaths.safeSegments("C:\\Windows\\x.dll"))
    }

    @Test
    fun `folders are kept and control characters removed`() {
        assertEquals(listOf("Photos", "2026", "beach.jpg"), ArchivePaths.safeSegments("Photos/2026/beach\u0000.jpg"))
    }

    @Test
    fun `a taken name gets the next free number`() {
        val taken = setOf("report.pdf", "report (1).pdf")
        assertEquals("report (2).pdf", ArchivePaths.unique("report.pdf") { it in taken })
        assertEquals("notes", ArchivePaths.unique("notes") { false })
        assertEquals("README (1)", ArchivePaths.unique("README") { it == "README" })
    }

    @Test
    fun `duplicate picked files both get into the archive`() {
        assertEquals(
            listOf("photo.jpg", "photo (1).jpg", "Photo (2).JPG"),
            ArchivePaths.entryNames(listOf("photo.jpg", "photo.jpg", "Photo.JPG")),
        )
    }

    @Test
    fun `extract folder drops the zip extension`() {
        assertEquals("Holiday", ArchivePaths.folderFor("Holiday.zip"))
        assertEquals("archive", ArchivePaths.folderFor(".zip"))
    }

    @Test
    fun `limits stop entries that grow past their declared size or expand like a bomb`() {
        val limits = ArchiveLimits(ratioFloorBytes = 1_000, maxCompressionRatio = 100)
        val honest = ArchiveEntry(0, "a.txt", 5_000, 100, isDirectory = false, encrypted = false)
        assertFalse(limits.exceeds(honest, 4_000))
        assertTrue(limits.exceeds(honest, 5_001))
        val unknownSize = honest.copy(sizeBytes = -1, compressedBytes = 10)
        assertTrue(limits.exceeds(unknownSize, 2_000))
    }

    @Test
    fun `listings over the entry or size limit are refused`() {
        val limits = ArchiveLimits(maxEntries = 1, maxExtractedBytes = 10)
        val two = ArchiveListing(
            List(2) { ArchiveEntry(it, "$it", 1, 1, isDirectory = false, encrypted = false) },
        )
        assertTrue(limits.checkListing(two) is Result.Failure)
        val big = ArchiveListing(listOf(ArchiveEntry(0, "a", 11, 1, isDirectory = false, encrypted = false)))
        assertTrue(ArchiveLimits(maxExtractedBytes = 10).checkListing(big) is Result.Failure)
    }
}
