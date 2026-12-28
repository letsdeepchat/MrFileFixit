package com.mrfilefixit.core.domain.document

/**
 * A [RichDocument] with a designed page: an optional full-width [banner] at the top of the first page and an
 * optional [side] column that runs down every page, as premium resume designs use.
 *
 * [body] carries the main column's blocks and everything else about the document (page size, fonts, app data).
 * The PDF writer places the parts exactly; Word gets [toFlowDocument], the same content as tables, because a
 * Word file has no positioned columns that every editor keeps.
 */
data class DesignedDocument(
    val body: RichDocument,
    val banner: Banner? = null,
    val side: SideColumn? = null,
    /** Fills each page before anything else. */
    val pageBackgroundArgb: Int? = null,
) {
    /** True when this is just [body]: no banner, no side column, no background. */
    val isPlain: Boolean get() = banner == null && side == null && pageBackgroundArgb == null

    /**
     * One flowing document for Word: the banner as a one-row table, then the side column and the main column
     * as the two cells of a borderless table. The main column's own blocks are flattened into that cell.
     */
    fun toFlowDocument(): RichDocument {
        if (isPlain) return body
        val blocks = mutableListOf<DocBlock>()
        banner?.let { blocks += it.asTable() }
        val side = side
        if (side == null) {
            blocks += body.blocks
        } else {
            val sideCell = DocTableCell(side.blocks.ifEmpty { listOf(DocParagraph.of("")) }, side.fillArgb, CELL_PAD)
            val mainCell = DocTableCell(body.blocks.ifEmpty { listOf(DocParagraph.of("")) }, null, CELL_PAD)
            val fraction = side.widthFraction.coerceIn(MIN_SIDE, MAX_SIDE)
            val start = side.position == ColumnSide.START
            blocks += DocTable(
                rows = listOf(DocTableRow(if (start) listOf(sideCell, mainCell) else listOf(mainCell, sideCell))),
                columnWeights = if (start) listOf(fraction, 1 - fraction) else listOf(1 - fraction, fraction),
                borderArgb = null,
            )
        }
        val decoration = when {
            pageBackgroundArgb == null -> body.decoration
            body.decoration != null -> body.decoration.copy(backgroundArgb = pageBackgroundArgb)
            else -> null
        }
        return body.copy(
            blocks = blocks,
            page = body.page.copy(
                marginTopPt = WORD_MARGIN,
                marginBottomPt = WORD_MARGIN,
                marginStartPt = WORD_MARGIN,
                marginEndPt = WORD_MARGIN,
            ),
            decoration = decoration,
        )
    }

    companion object {
        const val MIN_SIDE = 0.2f
        const val MAX_SIDE = 0.45f
        private const val CELL_PAD = 10f
        private const val WORD_MARGIN = 28f
    }
}

enum class ColumnSide { START, END }

/**
 * A band across the top of the first page, edge to edge. [blocks] sit within the page margins; [image]
 * (a photo) sits beside them on [imageSide].
 */
data class Banner(
    val blocks: List<DocBlock>,
    val fillArgb: Int?,
    val image: DocImage? = null,
    val imageSide: ColumnSide = ColumnSide.END,
    val paddingPt: Float = DEFAULT_PADDING,
) {
    /** The banner as a borderless one-row table, for Word. */
    fun asTable(): DocTable {
        val text = DocTableCell(blocks.ifEmpty { listOf(DocParagraph.of("")) }, fillArgb, paddingPt)
        val image = image ?: return DocTable(listOf(DocTableRow(listOf(text))), listOf(1f), borderArgb = null)
        val photo = DocTableCell(listOf(image), fillArgb, paddingPt)
        val start = imageSide == ColumnSide.START
        return DocTable(
            rows = listOf(DocTableRow(if (start) listOf(photo, text) else listOf(text, photo))),
            columnWeights = if (start) listOf(PHOTO_WEIGHT, TEXT_WEIGHT) else listOf(TEXT_WEIGHT, PHOTO_WEIGHT),
            borderArgb = null,
        )
    }

    companion object {
        const val DEFAULT_PADDING = 22f
        private const val PHOTO_WEIGHT = 0.24f
        private const val TEXT_WEIGHT = 0.76f
    }
}

/**
 * A column down one side of every page. [widthFraction] is of the paper width; with [fillArgb] set the fill runs
 * from the top to the bottom edge of the paper. Content continues on the next page when it does not fit.
 */
data class SideColumn(
    val blocks: List<DocBlock>,
    val position: ColumnSide,
    val widthFraction: Float,
    val fillArgb: Int?,
    val paddingPt: Float = DEFAULT_PADDING,
    /** Space between the side column and the main column. */
    val gapPt: Float = DEFAULT_GAP,
) {
    companion object {
        const val DEFAULT_PADDING = 18f
        const val DEFAULT_GAP = 20f
    }
}
