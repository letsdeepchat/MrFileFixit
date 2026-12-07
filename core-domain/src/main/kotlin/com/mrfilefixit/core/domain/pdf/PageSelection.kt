package com.mrfilefixit.core.domain.pdf

import com.mrfilefixit.core.domain.result.AppError
import com.mrfilefixit.core.domain.result.AppResult
import com.mrfilefixit.core.domain.result.Result
import com.mrfilefixit.core.domain.result.failure
import com.mrfilefixit.core.domain.result.success

/**
 * Parses page selections typed by users: "1-3, 5, 8-" (open end = last page), "all".
 * Digits from any script (Devanagari, Arabic-Indic, full-width, ...) are accepted, and so are the commas, semicolons
 * and dashes that Arabic, Chinese and other keyboards type (، ， 、 ؛ ； – — －), as well as auto-corrected en dashes.
 * Order and duplicates are preserved for reordering.
 */
object PageSelection {
    private const val MAX_TOKENS = 1000

    fun parse(input: String, pageCount: Int): AppResult<List<Int>> {
        val normalized = normalize(input).trim()
        if (pageCount <= 0) return failure(AppError.InvalidPageSelection(pageCount))
        if (normalized.isEmpty() || normalized.equals("all", ignoreCase = true)) return success((1..pageCount).toList())
        val tokens = normalized.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > MAX_TOKENS) return failure(AppError.InvalidPageSelection(pageCount))
        val pages = mutableListOf<Int>()
        for (token in tokens) {
            val range = parseToken(token, pageCount) ?: return failure(AppError.InvalidPageSelection(pageCount))
            pages.addAll(range)
        }
        return success(pages)
    }

    /** Parses "1-3, 4-6" into ranges for Split. Ranges must not be descending. */
    fun parseRanges(input: String, pageCount: Int): AppResult<List<IntRange>> {
        val tokens = normalize(input)
            .split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return failure(AppError.InvalidPageSelection(pageCount))
        val ranges = tokens.map { token ->
            parseToken(token, pageCount)?.takeIf { it.first <= it.last }?.let { it.first..it.last }
                ?: return failure(AppError.InvalidPageSelection(pageCount))
        }
        return success(ranges)
    }

    /**
     * Writes [pages] back in the typed form, keeping their order: ascending runs become ranges, so
     * [3, 1, 2, 3, 4, 9] reads "3, 1-4, 9". [parse] of the result gives back [pages].
     */
    fun format(pages: List<Int>): String {
        if (pages.isEmpty()) return ""
        val parts = mutableListOf<String>()
        var start = pages.first()
        var end = start
        for (page in pages.drop(1)) {
            if (page == end + 1) {
                end = page
            } else {
                parts += if (start == end) "$start" else "$start-$end"
                start = page
                end = page
            }
        }
        parts += if (start == end) "$start" else "$start-$end"
        return parts.joinToString(", ")
    }

    /**
     * The page list after tapping [page] on the page board: a picked page is taken out, any other is added at the
     * end. Unparsable [current] text counts as nothing picked.
     */
    fun toggle(current: String, page: Int, pageCount: Int): String {
        val picked = if (current.isBlank()) emptyList() else (parse(current, pageCount) as? Result.Success)?.value
        val list = picked.orEmpty()
        return format(if (page in list) list.filterNot { it == page } else list + page)
    }

    /** Moves the page at [index] of the typed list one place earlier (-1) or later (+1). */
    fun move(current: String, index: Int, delta: Int, pageCount: Int): String {
        val list = (parse(current, pageCount) as? Result.Success)?.value?.toMutableList() ?: return current
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return current
        list.add(to, list.removeAt(index))
        return format(list)
    }

    /** Splits every [n] pages: 1-n, n+1-2n, ... */
    fun everyNPages(n: Int, pageCount: Int): List<IntRange> =
        (1..pageCount step n.coerceAtLeast(1)).map { start -> start..minOf(start + n - 1, pageCount) }

    /**
     * The files a split will produce, one range per file. [ranges] is read for [SplitMode.CUSTOM] and
     * [everyN] for [SplitMode.EVERY_N]. The UI shows this as a live preview before the job runs.
     */
    fun splitPlan(mode: SplitMode, ranges: String, everyN: Int?, pageCount: Int): AppResult<List<IntRange>> =
        when {
            pageCount <= 0 -> failure(AppError.InvalidPageSelection(pageCount))
            mode == SplitMode.CUSTOM -> parseRanges(ranges, pageCount)
            mode == SplitMode.SINGLE_PAGES -> success(everyNPages(1, pageCount))
            everyN == null || everyN !in 1..pageCount -> failure(AppError.InvalidPageSelection(pageCount))
            else -> success(everyNPages(everyN, pageCount))
        }

    private fun parseToken(token: String, pageCount: Int): IntProgression? {
        val parts = token.split('-').map { it.trim() }
        return when (parts.size) {
            1 -> parts[0].toIntOrNull()?.takeIf { it in 1..pageCount }?.let { it..it }
            2 -> {
                val start = if (parts[0].isEmpty()) 1 else parts[0].toIntOrNull()
                val end = if (parts[1].isEmpty()) pageCount else parts[1].toIntOrNull()
                if (start == null || end == null || start !in 1..pageCount || end !in 1..pageCount) {
                    null
                } else if (start <= end) {
                    start..end
                } else {
                    start downTo end
                }
            }
            else -> null
        }
    }

    /** Maps every decimal digit to ASCII and every list separator or dash variant to ',' or '-'. */
    internal fun normalize(input: String): String = buildString(input.length) {
        for (c in input) {
            append(
                when {
                    c in LIST_SEPARATORS -> ','
                    c in DASHES -> '-'
                    c !in '0'..'9' && Character.isDigit(c) -> '0' + Character.digit(c, DECIMAL)
                    else -> c
                },
            )
        }
    }

    private const val DECIMAL = 10

    // Arabic comma and semicolon, full-width comma and semicolon, ideographic comma.
    private const val LIST_SEPARATORS = "\u060C\u061B\uFF0C\uFF1B\u3001"

    // Hyphen, non-breaking hyphen, figure dash, en dash, em dash, minus sign, full-width hyphen-minus.
    private const val DASHES = "\u2010\u2011\u2012\u2013\u2014\u2212\uFF0D"
}
