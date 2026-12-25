package com.mrfilefixit.core.domain.recent

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RecentHistoryTest {
    private fun entry(id: String, source: String = id, size: Long = 10, saved: String? = null, cached: String? = "f") =
        RecentEntry(
            id = id,
            title = "$id.pdf",
            feature = RecentFeature.PDF,
            fileFormat = "PDF",
            mimeType = "application/pdf",
            action = if (saved != null) RecentAction.SAVED else RecentAction.SHARED,
            timestampMillis = 0,
            sizeBytes = size,
            folderLabel = saved?.let { "Download/Mr File Fixit" },
            savedUri = saved,
            cachedName = cached,
            sourceKey = source,
        )

    @Test
    fun `new entries go first`() {
        val update = RecentHistory.add(listOf(entry("a")), entry("b"))
        assertEquals(listOf("b", "a"), update.entries.map { it.id })
        assertTrue(update.evicted.isEmpty())
    }

    @Test
    fun `saving then sharing the same result keeps one entry and where it was saved`() {
        val saved = entry("a", source = "job1", saved = "content://media/1")
        val update = RecentHistory.add(listOf(saved), entry("b", source = "job1"))
        assertEquals(listOf("b"), update.entries.map { it.id })
        assertEquals("content://media/1", update.entries.single().savedUri)
        assertEquals(listOf("a"), update.evicted.map { it.id })
    }

    @Test
    fun `the list is capped and the oldest copies are dropped`() {
        val current = (1..3).map { entry("e$it") }
        val update = RecentHistory.add(current, entry("new"), maxEntries = 3)
        assertEquals(listOf("new", "e1", "e2"), update.entries.map { it.id })
        assertEquals(listOf("e3"), update.evicted.map { it.id })
    }

    @Test
    fun `private copies over the byte budget go, the entries stay`() {
        val current = listOf(entry("old", size = 60))
        val update = RecentHistory.add(current, entry("new", size = 60), maxCachedBytes = 100)
        assertEquals(listOf("new", "old"), update.entries.map { it.id })
        assertNull(update.entries[1].cachedName)
        assertEquals(listOf("old"), update.evicted.map { it.id })
    }

    @Test
    fun `json round trip, and junk reads as empty`() {
        val list = listOf(entry("a", saved = "content://media/1"))
        assertEquals(list, RecentJson.decode(RecentJson.encode(list)))
        assertTrue(RecentJson.decode("not json").isEmpty())
    }

    @Test
    fun `format labels`() {
        assertEquals("PDF", fileFormatOf("Scan.pdf", "application/pdf"))
        assertEquals("JPG", fileFormatOf("photo.jpeg", "image/jpeg"))
        assertEquals("PNG", fileFormatOf("noext", "image/png"))
    }
}
