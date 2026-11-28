package com.mrfilefixit.core.office

import com.mrfilefixit.core.domain.document.DocParagraph
import com.mrfilefixit.core.domain.document.DocTable
import com.mrfilefixit.core.domain.document.FrameRect
import com.mrfilefixit.core.domain.document.ListKind
import com.mrfilefixit.core.domain.document.Presentation
import com.mrfilefixit.core.domain.document.SheetCell
import com.mrfilefixit.core.domain.document.Slide
import com.mrfilefixit.core.domain.document.SlideShape
import com.mrfilefixit.core.office.pdftext.PdfGlyph
import com.mrfilefixit.core.office.pdftext.PdfPageText
import com.mrfilefixit.core.office.pdftext.TableExtraction
import com.mrfilefixit.core.office.pdftext.TextLayout
import com.mrfilefixit.core.office.pptx.PptxReader
import com.mrfilefixit.core.office.pptx.PptxWriter
import java.io.File
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class SlidesAndLayoutTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `pptx round trip keeps frames, text and pictures`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 9, 9)
        val presentation = Presentation(
            Presentation.WIDE_WIDTH,
            Presentation.WIDE_HEIGHT,
            listOf(
                Slide(
                    backgroundArgb = 0xFF102030.toInt(),
                    shapes = listOf(
                        SlideShape.TextBox(FrameRect(40f, 30f, 400f, 60f), listOf(DocParagraph.of("Quarterly review"))),
                        SlideShape.Picture(FrameRect(500f, 100f, 200f, 100f), png, "image/png"),
                    ),
                ),
            ),
        )
        val file = File(dir, "deck.pptx")
        file.outputStream().use { PptxWriter().write(presentation, it) }
        val read = PptxReader().read(file)
        assertEquals(960f, read.widthPt)
        val shapes = read.slides.single().shapes
        val text = shapes.filterIsInstance<SlideShape.TextBox>().single()
        assertEquals("Quarterly review", text.paragraphs.single().plainText)
        assertEquals(FrameRect(40f, 30f, 400f, 60f), text.frame)
        assertArrayEquals(png, shapes.filterIsInstance<SlideShape.Picture>().single().bytes)
        assertEquals(0xFF102030.toInt(), read.slides.single().backgroundArgb)
    }

    private fun word(text: String, x: Float, y: Float, size: Float = 11f, bold: Boolean = false): List<PdfGlyph> {
        val advance = size * 0.5f
        return text.mapIndexed { i, c -> PdfGlyph(c.toString(), x + i * advance, y, advance, size, bold = bold) }
    }

    private fun line(text: String, x: Float, y: Float, size: Float = 11f, bold: Boolean = false): List<PdfGlyph> {
        var cursor = x
        return text.split(' ').flatMap { w ->
            word(w, cursor, y, size, bold).also { cursor += (w.length + 1) * size * 0.5f }
        }
    }

    @Test
    fun `pdf text becomes headings, paragraphs and bullets`() {
        val glyphs = line("Project Report", 72f, 80f, size = 24f, bold = true) +
            line("This report covers the first", 72f, 120f) +
            line("quarter of the year.", 72f, 134f) +
            line("• Revenue grew", 72f, 170f) +
            line("• Costs fell", 72f, 184f)
        val doc = TextLayout.toRichDocument(listOf(PdfPageText(595f, 842f, glyphs)))
        val paragraphs = doc.blocks.filterIsInstance<DocParagraph>()
        assertEquals(1, paragraphs[0].style.heading)
        assertEquals("Project Report", paragraphs[0].plainText)
        assertEquals("This report covers the first quarter of the year.", paragraphs[1].plainText)
        assertEquals(listOf("Revenue grew", "Costs fell"), paragraphs.drop(2).map { it.plainText })
        assertTrue(paragraphs.drop(2).all { it.style.list == ListKind.BULLET })
        assertTrue(doc.blocks.none { it is DocTable })
    }

    @Test
    fun `pdf table text becomes a grid with numbers`() {
        val glyphs = word("Item", 72f, 100f) + word("Qty", 250f, 100f) + word("Price", 400f, 100f) +
            word("Pens", 72f, 116f) + word("12", 250f, 116f) + word("1,250.50", 400f, 116f) +
            word("Ink", 72f, 132f) + word("(3)", 400f, 132f)
        val sheet = TableExtraction.sheet(PdfPageText(595f, 842f, glyphs), "Page 1")
        assertEquals(listOf("Item", "Qty", "Price"), sheet.rows[0].map { it.display })
        assertEquals(1_250.5, (sheet.rows[1][2] as SheetCell.Number).value)
        assertEquals(SheetCell.Empty, sheet.rows[2][1])
        assertEquals(-3.0, (sheet.rows[2][2] as SheetCell.Number).value)
    }

    @Test
    fun `a heading and paragraph above a table do not merge its columns`() {
        val glyphs = line("Annual Summary", 72f, 90f, size = 24f, bold = true) +
            line("Revenue rose in every region this year.", 72f, 130f) +
            word("Region", 72f, 200f) + word("Revenue", 250f, 200f) + word("Growth", 400f, 200f) +
            word("North", 72f, 216f) + word("1,250.50", 250f, 216f) + word("12%", 400f, 216f)
        val rows = TableExtraction.sheet(PdfPageText(595f, 842f, glyphs), "Page 1").rows
        val north = rows.first { it.firstOrNull()?.display == "North" }
        assertEquals(1_250.5, (north[1] as SheetCell.Number).value)
        assertEquals("Annual Summary", rows[0][0].display)
    }

    @Test
    fun `right-aligned numbers stay under their left-aligned heading`() {
        // Excel to PDF output: "Score" starts at the column's left edge, the numbers end at its right edge.
        val glyphs = word("Name", 72f, 100f) + word("Exam", 200f, 100f) + word("Score", 300f, 100f) +
            word("Ravi", 72f, 116f) + word("SSC", 200f, 116f) + word("88", 360f, 116f) +
            word("Asha", 72f, 132f) + word("UPSC", 200f, 132f) + word("92", 360f, 132f)
        val rows = TableExtraction.sheet(PdfPageText(595f, 842f, glyphs), "Page 1").rows
        assertEquals(listOf("Name", "Exam", "Score"), rows[0].map { it.display })
        assertEquals(3, rows[1].size)
        assertEquals(88.0, (rows[1][2] as SheetCell.Number).value)
        assertEquals(92.0, (rows[2][2] as SheetCell.Number).value)
    }

    @Test
    fun `columns that share a heading row are never merged`() {
        // Debit and Credit are never both filled in a data row, but the heading row has both.
        val glyphs = word("Date", 72f, 100f) + word("Debit", 200f, 100f) + word("Credit", 300f, 100f) +
            word("1 Jan", 72f, 116f) + word("500", 200f, 116f) +
            word("2 Jan", 72f, 132f) + word("250", 300f, 132f)
        val rows = TableExtraction.sheet(PdfPageText(595f, 842f, glyphs), "Page 1").rows
        assertEquals(listOf("Date", "Debit", "Credit"), rows[0].map { it.display })
        assertEquals(SheetCell.Empty, rows[2][1])
        assertEquals(250.0, (rows[2][2] as SheetCell.Number).value)
    }

    @Test
    fun `pdf to word rebuilds a table between its paragraphs`() {
        val glyphs = line("Results", 72f, 80f, size = 20f, bold = true) +
            word("Name", 72f, 120f, bold = true) + word("Exam", 200f, 120f, bold = true) +
            word("Score", 300f, 120f, bold = true) +
            word("Ravi", 72f, 136f) + word("SSC", 200f, 136f) + word("88", 360f, 136f) +
            word("Asha", 72f, 152f) + word("UPSC", 200f, 152f) + word("92", 360f, 152f) +
            line("Both passed the first round.", 72f, 200f)
        val doc = TextLayout.toRichDocument(listOf(PdfPageText(595f, 842f, glyphs)))
        assertEquals(3, doc.blocks.size)
        assertEquals("Results", (doc.blocks[0] as DocParagraph).plainText)
        val table = doc.blocks[1] as DocTable
        val text = table.rows.map { row -> row.cells.map { (it.blocks.single() as DocParagraph).plainText } }
        val expected = listOf(
            listOf("Name", "Exam", "Score"),
            listOf("Ravi", "SSC", "88"),
            listOf("Asha", "UPSC", "92"),
        )
        assertEquals(expected, text)
        assertTrue(table.rows.first().header)
        assertEquals("Both passed the first round.", (doc.blocks[2] as DocParagraph).plainText)
    }

    @Test
    fun `two-column prose is not mistaken for a table`() {
        val left = listOf(
            "The council met on Monday to",
            "discuss the new budget for",
            "schools across the district.",
        )
        val right = listOf(
            "Parents asked for more buses",
            "and longer library hours on",
            "weekends during exam season.",
        )
        val glyphs = left.flatMapIndexed { i, t -> line(t, 72f, 100f + i * 14f) } +
            right.flatMapIndexed { i, t -> line(t, 320f, 100f + i * 14f) }
        val doc = TextLayout.toRichDocument(listOf(PdfPageText(595f, 842f, glyphs)))
        assertTrue(doc.blocks.none { it is DocTable })
    }
}
