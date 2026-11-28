package com.mrfilefixit.core.office.pdftext

import com.mrfilefixit.core.domain.document.DocParagraph
import com.mrfilefixit.core.domain.document.DocTable
import com.mrfilefixit.core.domain.document.DocTableCell
import com.mrfilefixit.core.domain.document.DocTableRow

/**
 * Finds tables on a page for PDF to Word: runs of nearby rows whose text sits in short cells on shared columns.
 * Prose never qualifies, because its pieces are long lines, and two-column pages split into long pieces too. When
 * in doubt the text stays as paragraphs, which is how PDF to Word worked before tables were rebuilt.
 */
internal object TableDetection {
    private const val MIN_ROWS = 2
    private const val MAX_COLUMNS = 12
    private const val MAX_CELL_CHARS = 40
    private const val MAX_MEAN_CELL_CHARS = 20

    /** Baseline to baseline, in font sizes; more than this and the rows belong to different tables. */
    private const val ROW_GAP = 2.6f

    /** Slack around a table's text when its glyphs are taken out of the paragraph flow. */
    private const val REGION_SLACK = 0.5f

    class Found(
        val table: DocTable,
        val top: Float,
        private val left: Float,
        private val right: Float,
        private val firstBaseline: Float,
        private val lastBaseline: Float,
    ) {
        /** True for every glyph drawn inside the table, including fake-bold copies the table kept only once. */
        fun covers(g: PdfGlyph): Boolean {
            val slack = REGION_SLACK * g.fontSize
            return g.y >= firstBaseline - slack && g.y <= lastBaseline + slack &&
                g.x >= left - slack && g.right <= right + slack
        }
    }

    fun find(page: PdfPageText): List<Found> {
        val rows = TableExtraction.groupRows(TextLayout.lines(page.glyphs, TextLayout.TABLE_SPLIT))
        val found = mutableListOf<Found>()
        var band = mutableListOf<List<TextLine>>()
        fun close() {
            tableOf(band)?.let { found += it }
            band = mutableListOf()
        }
        for (row in rows) {
            val previous = band.lastOrNull()
            val near = previous == null || row.baseline() - previous.baseline() <= ROW_GAP * row.fontSize()
            when {
                !row.isCellRow() -> close()
                near -> band += row
                else -> {
                    close()
                    band += row
                }
            }
        }
        close()
        return found
    }

    private fun tableOf(band: List<List<TextLine>>): Found? {
        // A one-cell row at either end is a caption or the next paragraph, not part of the table.
        val rows = band.dropWhile { it.size < 2 }.dropLastWhile { it.size < 2 }
        if (rows.count { it.size > 1 } < MIN_ROWS) return null
        val pieces = rows.flatten()
        if (pieces.sumOf { it.text.length } > MAX_MEAN_CELL_CHARS * pieces.size) return null
        val columns = TableExtraction.tableColumns(rows.filter { it.size > 1 })
        if (columns.size < 2 || columns.size > MAX_COLUMNS) return null
        val grid = rows.map { row ->
            val cells = List(columns.size) { mutableListOf<TextLine>() }
            row.forEach { cells[TableExtraction.columnOf(it, columns)] += it }
            // Two pieces in one column means the rows do not share a grid: leave the text as paragraphs.
            if (row.size > 1 && cells.any { it.size > 1 }) return null
            cells
        }
        val docRows = grid.mapIndexed { index, cells ->
            DocTableRow(
                cells = cells.map { lines -> DocTableCell(listOf(DocParagraph(lines.flatMap(TextLayout::lineRuns)))) },
                header = index == 0 && cells.flatten().all { it.allBold },
            )
        }
        val starts = columns.map { it.start }
        val weights = columns.indices.map { i ->
            val next = starts.getOrNull(i + 1) ?: (columns[i].endInclusive + (columns[i].endInclusive - starts[i]) / 2)
            (next - starts[i]).coerceAtLeast(1f)
        }
        return Found(
            table = DocTable(docRows, columnWeights = weights),
            top = pieces.minOf { it.top },
            left = pieces.minOf { it.x },
            right = pieces.maxOf { it.right },
            firstBaseline = rows.first().baseline(),
            lastBaseline = rows.last().baseline(),
        )
    }

    /** Every piece short, as table cells are; a row of one short piece may sit inside a table (a blank row). */
    private fun List<TextLine>.isCellRow(): Boolean = all { it.text.length <= MAX_CELL_CHARS }

    private fun List<TextLine>.baseline(): Float = first().baseline
    private fun List<TextLine>.fontSize(): Float = maxOf { it.fontSize }
}
