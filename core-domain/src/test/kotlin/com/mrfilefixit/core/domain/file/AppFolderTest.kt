package com.mrfilefixit.core.domain.file

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AppFolderTest {
    @Test
    fun `the folder is named after the app`() {
        assertEquals("Mr File Fixit", APP_SAVE_FOLDER_NAME)
    }

    @Test
    fun `the destination carries the suggested name, also non-latin`() {
        listOf("Scan_2026-12-25.pdf", "फोटो (1).jpg", "a/b?.png").forEach { name ->
            assertEquals(name, AppFolder.nameOf(AppFolder.destination(name)))
        }
        assertNull(AppFolder.nameOf(DestinationUri("content://com.android.providers.downloads/document/1")))
    }

    @Test
    fun `taken names get a number`() {
        val taken = setOf("photo.jpg", "photo (1).jpg")
        assertEquals("photo (2).jpg", AppFolder.uniqueName("photo.jpg", taken::contains))
        assertEquals("free.pdf", AppFolder.uniqueName("free.pdf", taken::contains))
        assertEquals("noext (1)", AppFolder.uniqueName("noext", setOf("noext")::contains))
        assertEquals("x 42.pdf", AppFolder.uniqueName("x.pdf", { true }, now = { 42 }))
    }
}
