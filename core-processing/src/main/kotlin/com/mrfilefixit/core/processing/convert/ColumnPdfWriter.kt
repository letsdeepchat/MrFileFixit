package com.mrfilefixit.core.processing.convert

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.mrfilefixit.core.domain.document.Banner
import com.mrfilefixit.core.domain.document.ColumnSide
import com.mrfilefixit.core.domain.document.DesignedDocument
import com.mrfilefixit.core.domain.document.DocBlock
import com.mrfilefixit.core.domain.document.DocImage
import com.mrfilefixit.core.domain.document.DocPageBreak
import com.mrfilefixit.core.domain.document.DocParagraph
import com.mrfilefixit.core.domain.document.DocTable
import com.mrfilefixit.core.domain.document.PageSetup
import com.mrfilefixit.core.domain.document.ParagraphStyle
import com.mrfilefixit.core.domain.document.SideColumn
import com.mrfilefixit.core.domain.document.TextAlign
import com.mrfilefixit.core.office.OfficeLimitException
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.ensureActive

/**
 * Lays a [DesignedDocument] out on PDF pages: a full-bleed [Banner] at the top of the first page, a [SideColumn]
 * whose fill runs the full height of every page, and the main column beside it. Both columns flow onto further
 * pages independently, so a long side column never cuts the main column short (and the other way round).
 *
 * It is separate from [DocumentPdfWriter] so the Word-to-PDF conversion is untouched by resume designs.
 * Tables inside a column are flattened to their cell text, as designed resumes do not use them.
 */
internal class ColumnPdfWriter(private val maxPages: Int) {

    suspend fun write(document: DesignedDocument, out: File, progress: (Float) -> Unit = {}): Int {
        val body = document.body
        val setup = body.page
        val painter = ParagraphPainter(body.defaultFont, body.textColor)
        val base = body.baseSizePt
        val layout = Layout.of(document, setup)
        val main = ColumnFlow(items(body.blocks, layout.main.width, painter, base, setup))
        val side = document.side?.let { ColumnFlow(items(it.blocks, layout.side.width, painter, base, setup)) }
        val banner = document.banner?.let { MeasuredBanner.of(it, setup, painter, base) }
        val pdf = PdfDocument()
        try {
            var pageCount = 0
            do {
                coroutineContext.ensureActive()
                if (pageCount >= maxPages) throw OfficeLimitException("Too many pages")
                pageCount++
                val info = PdfDocument.PageInfo.Builder(
                    setup.widthPt.roundToInt(),
                    setup.heightPt.roundToInt(),
                    pageCount,
                ).create()
                val page = pdf.startPage(info)
                val canvas = page.canvas
                paintBackground(canvas, document, layout, setup)
                var top = setup.marginTopPt
                if (pageCount == 1 && banner != null) top = banner.draw(canvas, setup) + BANNER_GAP
                val bottom = setup.heightPt - setup.marginBottomPt
                side?.fill(canvas, layout.side, top, bottom)
                main.fill(canvas, layout.main, top, bottom)
                pdf.finishPage(page)
                progress(main.progress)
            } while (!main.done || side?.done == false)
            out.outputStream().use { pdf.writeTo(it) }
            return pageCount
        } finally {
            pdf.close()
        }
    }

    private fun paintBackground(canvas: Canvas, document: DesignedDocument, layout: Layout, setup: PageSetup) {
        document.pageBackgroundArgb?.let { canvas.drawColor(it) }
        document.body.decoration?.let { PageBorderPainter.draw(canvas, it, setup.widthPt, setup.heightPt) }
        val fill = document.side?.fillArgb ?: return
        canvas.drawRect(layout.sideFill, Paint().apply { color = fill })
    }

    // region geometry

    private class Region(val left: Float, val width: Float)

    private class Layout(val main: Region, val side: Region, val sideFill: RectF) {
        companion object {
            fun of(document: DesignedDocument, setup: PageSetup): Layout {
                val w = setup.widthPt
                val spec = document.side
                    ?: return Layout(Region(setup.marginStartPt, setup.contentWidthPt), Region(0f, 0f), RectF())
                val sideWidth = w * spec.widthFraction.coerceIn(DesignedDocument.MIN_SIDE, DesignedDocument.MAX_SIDE)
                val filled = spec.fillArgb != null
                return if (spec.position == ColumnSide.START) {
                    val sideLeft = if (filled) spec.paddingPt else setup.marginStartPt
                    val sideRight = if (filled) sideWidth - spec.paddingPt else sideWidth
                    val mainLeft = sideWidth + spec.gapPt
                    Layout(
                        main = Region(mainLeft, w - setup.marginEndPt - mainLeft),
                        side = Region(sideLeft, (sideRight - sideLeft).coerceAtLeast(MIN_WIDTH)),
                        sideFill = RectF(0f, 0f, sideWidth, setup.heightPt),
                    )
                } else {
                    val start = w - sideWidth
                    val sideLeft = if (filled) start + spec.paddingPt else start
                    val sideRight = if (filled) w - spec.paddingPt else w - setup.marginEndPt
                    Layout(
                        main = Region(setup.marginStartPt, start - spec.gapPt - setup.marginStartPt),
                        side = Region(sideLeft, (sideRight - sideLeft).coerceAtLeast(MIN_WIDTH)),
                        sideFill = RectF(start, 0f, w, setup.heightPt),
                    )
                }
            }
        }
    }

    // endregion

    // region items

    private sealed interface Item {
        class Text(val paragraph: MeasuredParagraph, val style: ParagraphStyle) : Item
        class Picture(val image: DocImage, val width: Float, val height: Float) : Item
        data object Break : Item
    }

    private fun items(
        blocks: List<DocBlock>,
        width: Float,
        painter: ParagraphPainter,
        base: Float,
        setup: PageSetup,
    ): List<Item> {
        val counter = ListCounter()
        fun walk(list: List<DocBlock>): List<Item> = list.flatMap { block ->
            when (block) {
                is DocParagraph -> listOf(
                    Item.Text(painter.measure(block, width, base, counter.label(block.style)), block.style),
                )
                is DocImage -> {
                    counter.label(NO_LIST)
                    val (w, h) = DocumentPdfWriter.fit(block.widthPt, block.heightPt, width, setup.contentHeightPt)
                    listOf(Item.Picture(block, w, h))
                }
                is DocTable -> walk(block.rows.flatMap { row -> row.cells.flatMap { it.blocks } })
                DocPageBreak -> listOf(Item.Break)
            }
        }
        return walk(blocks)
    }

    /** A column's items and how far they have been drawn, so drawing continues on the next page. */
    private class ColumnFlow(private val items: List<Item>) {
        private var index = 0
        private var line = 0

        val done: Boolean get() = index >= items.size
        val progress: Float get() = if (items.isEmpty()) 1f else index.toFloat() / items.size

        /** Draws as much as fits between [top] and [bottom] of this page. */
        fun fill(canvas: Canvas, region: Region, top: Float, bottom: Float) {
            var y = top
            while (index < items.size) {
                val atTop = y <= top + EPSILON
                when (val item = items[index]) {
                    Item.Break -> {
                        index++
                        if (!atTop) return
                    }
                    is Item.Picture -> {
                        if (item.height > bottom - y && !atTop) return
                        val x = when (item.image.align) {
                            TextAlign.CENTER -> region.left + (region.width - item.width) / 2
                            TextAlign.END -> region.left + region.width - item.width
                            else -> region.left
                        }
                        Pictures.draw(canvas, item.image.bytes, RectF(x, y, x + item.width, y + item.height))
                        y += item.height + IMAGE_GAP
                        index++
                    }
                    is Item.Text -> {
                        val next = text(canvas, item, region, y, top, bottom) ?: return
                        y = next
                    }
                }
            }
        }

        /** Draws [item] from [line]; returns the new y, or null when the page is full. */
        private fun text(
            canvas: Canvas,
            item: Item.Text,
            region: Region,
            start: Float,
            top: Float,
            bottom: Float,
        ): Float? {
            val p = item.paragraph
            var y = start
            if (line == 0) {
                if (y > top + EPSILON) y += item.style.spaceBeforePt
                if (keepsWithNext(item) && y > top + EPSILON && p.height + followHeight() > bottom - y) return null
            }
            val count = p.layout.lineCount
            val from = line
            var end = from
            val firstTop = p.lineTop(from)
            while (end < count && p.lineBottom(end) - firstTop <= bottom - y) end++
            if (end == from) {
                if (y > top + EPSILON) return null
                end = from + 1 // A line taller than the page: draw it anyway.
            }
            p.drawLines(canvas, region.left, y, region.width, from, end)
            y += p.lineBottom(end - 1) - firstTop
            if (end < count) {
                line = end
                return null
            }
            line = 0
            index++
            return y + item.style.spaceAfterPt
        }

        private fun keepsWithNext(item: Item.Text): Boolean =
            item.style.keepWithNext || item.style.heading > 0

        /** Space the item after a kept heading needs on the same page: its first two lines, or the picture. */
        private fun followHeight(): Float = when (val next = items.getOrNull(index + 1)) {
            is Item.Text -> next.paragraph.lineBottom(minOf(1, next.paragraph.layout.lineCount - 1)) +
                next.style.spaceBeforePt
            is Item.Picture -> next.height
            else -> 0f
        }
    }

    // endregion

    // region banner

    private class MeasuredBanner(
        private val banner: Banner,
        private val flow: List<Item>,
        private val textHeight: Float,
        private val textRegion: Region,
        private val image: DocImage?,
        private val imageWidth: Float,
        private val imageHeight: Float,
        private val height: Float,
    ) {
        /** Draws the banner and returns its bottom edge. */
        fun draw(canvas: Canvas, setup: PageSetup): Float {
            banner.fillArgb?.let { canvas.drawRect(0f, 0f, setup.widthPt, height, Paint().apply { color = it }) }
            val pad = banner.paddingPt
            val inner = height - 2 * pad
            ColumnFlow(flow).fill(canvas, textRegion, pad + (inner - textHeight) / 2, height)
            if (image != null) {
                val x = if (banner.imageSide == ColumnSide.START) {
                    setup.marginStartPt
                } else {
                    setup.widthPt - setup.marginEndPt - imageWidth
                }
                val y = pad + (inner - imageHeight) / 2
                Pictures.draw(canvas, image.bytes, RectF(x, y, x + imageWidth, y + imageHeight))
            }
            return height
        }

        companion object {
            fun of(banner: Banner, setup: PageSetup, painter: ParagraphPainter, base: Float): MeasuredBanner {
                val image = banner.image
                val (iw, ih) = image?.let {
                    DocumentPdfWriter.fit(it.widthPt, it.heightPt, MAX_BANNER_IMAGE, MAX_BANNER_IMAGE)
                } ?: (0f to 0f)
                val gap = if (image != null) BANNER_IMAGE_GAP else 0f
                val textWidth = (setup.contentWidthPt - iw - gap).coerceAtLeast(MIN_WIDTH)
                val textLeft = if (image != null && banner.imageSide == ColumnSide.START) {
                    setup.marginStartPt + iw + gap
                } else {
                    setup.marginStartPt
                }
                val counter = ListCounter()
                val items = banner.blocks.filterIsInstance<DocParagraph>().map {
                    Item.Text(painter.measure(it, textWidth, base, counter.label(it.style)), it.style)
                }
                val textHeight = items.withIndex().sumOf { (i, item) ->
                    val before = if (i == 0) 0f else item.style.spaceBeforePt
                    val after = if (i == items.lastIndex) 0f else item.style.spaceAfterPt
                    (before + item.paragraph.height + after).toDouble()
                }.toFloat()
                val height = maxOf(textHeight, ih) + 2 * banner.paddingPt
                return MeasuredBanner(banner, items, textHeight, Region(textLeft, textWidth), image, iw, ih, height)
            }
        }
    }

    // endregion

    private companion object {
        val NO_LIST = ParagraphStyle()
        const val EPSILON = 0.5f
        const val IMAGE_GAP = 10f
        const val BANNER_GAP = 16f
        const val BANNER_IMAGE_GAP = 20f
        const val MAX_BANNER_IMAGE = 120f
        const val MIN_WIDTH = 40f
    }
}
