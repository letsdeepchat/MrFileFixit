package com.mrfilefixit.core.office

import com.mrfilefixit.core.domain.document.BorderStyle
import com.mrfilefixit.core.domain.document.DocImage
import com.mrfilefixit.core.domain.document.DocParagraph
import com.mrfilefixit.core.domain.document.PageDecoration
import com.mrfilefixit.core.domain.document.RichDocument
import com.mrfilefixit.core.office.docx.DocxReader
import com.mrfilefixit.core.office.docx.DocxWriter
import java.io.File
import java.util.zip.ZipFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** A designed biodata frame travels into Word as a picture behind the text, repeated by the page header. */
class PageArtDocxTest {
    @TempDir
    lateinit var dir: File

    private val document = RichDocument(
        blocks = listOf(DocParagraph.of("Asha Verma")),
        decoration = PageDecoration(BorderStyle.ROYAL, GOLD, GOLD, backgroundArgb = CREAM),
    )

    @Test
    fun `page art goes behind the text in the header`() {
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
        val file = File(dir, "framed.docx")
        file.outputStream().use { DocxWriter().write(document, it, png) }
        ZipFile(file).use { zip ->
            val header = zip.text("word/header1.xml")
            assertTrue("behindDoc=\"1\"" in header)
            assertTrue("relativeFrom=\"page\"" in header)
            assertTrue("media/page-frame.png" in zip.text("word/_rels/header1.xml.rels"))
            assertTrue(zip.getEntry("word/media/page-frame.png").size == png.size.toLong())
            assertTrue("w:headerReference" in zip.text("word/document.xml"))
            assertTrue("header1.xml" in zip.text("word/_rels/document.xml.rels"))
            assertTrue("header+xml" in zip.text("[Content_Types].xml"))
        }
        val read = DocxReader().read(file)
        assertEquals("Asha Verma", read.blocks.filterIsInstance<DocParagraph>().first().plainText)
        assertTrue(read.blocks.none { it is DocImage }, "the frame is not read back as a body picture")
    }

    @Test
    fun `without page art there is no header`() {
        val file = File(dir, "plain.docx")
        file.outputStream().use { DocxWriter().write(document, it) }
        ZipFile(file).use { zip ->
            assertNull(zip.getEntry("word/header1.xml"))
            assertTrue("w:headerReference" !in zip.text("word/document.xml"))
        }
    }

    private fun ZipFile.text(name: String): String = getInputStream(getEntry(name)).bufferedReader().readText()

    private companion object {
        const val GOLD = -0x3a6ec5
        const val CREAM = -0x81f
    }
}
