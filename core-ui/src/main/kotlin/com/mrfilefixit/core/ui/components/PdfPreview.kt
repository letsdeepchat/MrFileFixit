package com.mrfilefixit.core.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import com.mrfilefixit.core.ui.R
import com.mrfilefixit.core.ui.theme.Dimens
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One open PDF for previews, rendered with the platform [PdfRenderer] one page at a time (the document is
 * never loaded whole). Rendering and closing are serialised, so a page that is still drawing when the screen
 * goes away is finished before the file is closed.
 */
class PdfPageSource private constructor(
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {
    private val lock = Any()
    private var closed = false

    val pageCount: Int = renderer.pageCount

    /** Page [index] as a bitmap [widthPx] wide on white, or null when it cannot be drawn. */
    suspend fun render(index: Int, widthPx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (closed || index !in 0 until pageCount) return@synchronized null
            try {
                renderer.openPage(index).use { page ->
                    val width = widthPx.coerceIn(1, MAX_RENDER_PX)
                    val height = (width.toFloat() * page.height / page.width).toInt().coerceIn(1, MAX_RENDER_PX * 2)
                    val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.White.toArgb())
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap.asImageBitmap()
                }
            } catch (_: IllegalStateException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    /** Width / height of page [index], read without drawing it. */
    fun aspect(index: Int): Float? = synchronized(lock) {
        if (closed || index !in 0 until pageCount) return@synchronized null
        try {
            renderer.openPage(index).use { it.width.toFloat() / it.height.coerceAtLeast(1) }
        } catch (_: IllegalStateException) {
            null
        }
    }

    override fun close() = synchronized(lock) {
        if (!closed) {
            closed = true
            renderer.close()
            descriptor.close()
        }
    }

    companion object {
        private const val MAX_RENDER_PX = 2048

        /** Opens a `file://`, `content://` or plain path. Null for damaged, protected or missing files. */
        suspend fun open(context: Context, uri: String): PdfPageSource? = withContext(Dispatchers.IO) {
            var descriptor: ParcelFileDescriptor? = null
            try {
                descriptor = if (uri.startsWith("content:")) {
                    context.contentResolver.openFileDescriptor(uri.toUri(), "r")
                } else {
                    ParcelFileDescriptor.open(File(uri.removePrefix("file://")), ParcelFileDescriptor.MODE_READ_ONLY)
                }
                descriptor?.let { PdfPageSource(it, PdfRenderer(it)) }
            } catch (_: IOException) {
                descriptor?.close()
                null
            } catch (_: SecurityException) {
                descriptor?.close()
                null
            } catch (_: IllegalArgumentException) {
                descriptor?.close()
                null
            }
        }
    }
}

/** Opens [uri] for previews while in composition and closes it when it leaves. */
@Composable
fun rememberPdfPageSource(uri: String): PdfPageSource? {
    val context = LocalContext.current
    val source by produceState<PdfPageSource?>(null, uri) {
        val opened = PdfPageSource.open(context, uri)
        value = opened
        awaitDispose { opened?.close() }
    }
    return source
}

/**
 * A horizontal strip of page thumbnails, so page order, watermarks and page numbers can be checked before
 * saving. Pages render lazily as they scroll into view; tapping one opens it full screen with zoom.
 */
@Composable
fun PdfPageStrip(
    uri: String,
    modifier: Modifier = Modifier,
    pageWidth: Dp = PAGE_WIDTH,
    mark: ((Int) -> PageMark)? = null,
    onPageClick: ((Int) -> Unit)? = null,
) {
    val source = rememberPdfPageSource(uri)
    var zoomPage by remember(uri) { mutableStateOf<Int?>(null) }
    Column(modifier.testTag("pdf_page_strip"), verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
        if (source == null) return@Column
        if (source.pageCount == 0) {
            Text(stringResource(R.string.preview_unavailable), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(R.plurals.preview_page_count, source.pageCount, source.pageCount),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            // Full screen from page 1, with zoom and previous / next through every page.
            IconButton(onClick = { zoomPage = 0 }, modifier = Modifier.testTag("pdf_open_full")) {
                Icon(Icons.Filled.OpenInFull, stringResource(R.string.preview_open_full))
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS),
            contentPadding = PaddingValues(end = Dimens.SpaceS),
            modifier = Modifier.nestedScroll(KeepHorizontalScroll),
        ) {
            items(source.pageCount) { index ->
                PageThumbnail(
                    source,
                    index,
                    pageWidth,
                    mark = mark?.invoke(index),
                    onTap = onPageClick?.let { click -> { click(index) } } ?: { zoomPage = index },
                    onZoom = { zoomPage = index }.takeIf { onPageClick != null },
                )
            }
        }
    }
    val page = zoomPage
    if (source != null && page != null) PdfPageDialog(source, page, onDismiss = { zoomPage = null })
}

/** The first pages one under the other at full card width, as a document preview (resume, biodata). */
@Composable
fun PdfPagesColumn(uri: String, modifier: Modifier = Modifier, maxPages: Int = DEFAULT_COLUMN_PAGES) {
    val source = rememberPdfPageSource(uri) ?: return
    BoxWithConstraints(modifier) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            repeat(minOf(source.pageCount, maxPages)) { index ->
                val image by produceState<ImageBitmap?>(null, source, index, widthPx) {
                    value = source.render(index, widthPx)
                }
                val aspect = remember(source, index) { source.aspect(index) } ?: A4_ASPECT
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect)
                        .background(Color.White)
                        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)),
                ) {
                    image?.let {
                        Image(
                            it,
                            stringResource(R.string.preview_page, index + 1),
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
            }
        }
    }
}

/**
 * How a page looks on a [PdfPageStrip]: a short [badge] ("File 2", "3rd"), a thick highlight when [picked], and
 * faded when [dimmed] (left out of the result).
 */
@Immutable
data class PageMark(val badge: String? = null, val picked: Boolean = false, val dimmed: Boolean = false)

@Composable
private fun PageThumbnail(
    source: PdfPageSource,
    index: Int,
    width: Dp,
    mark: PageMark?,
    onTap: () -> Unit,
    onZoom: (() -> Unit)?,
) {
    val widthPx = with(LocalDensity.current) { width.roundToPx() } * 2
    val image by produceState<ImageBitmap?>(null, source, index) { value = source.render(index, widthPx) }
    val label = stringResource(R.string.preview_page, index + 1)
    val colors = MaterialTheme.colorScheme
    val picked = mark?.picked == true
    val zoomLabel = stringResource(R.string.preview_open_full)
    val tapModifier = if (onZoom == null) {
        Modifier.clickable(role = Role.Image, onClickLabel = zoomLabel, onClick = onTap)
    } else {
        // Picking pages: tap picks or drops the page, long-press opens it full screen. Both are offered to
        // TalkBack as actions, and the picked state is announced.
        Modifier
            .pointerInput(onTap, onZoom) { detectTapGestures(onTap = { onTap() }, onLongPress = { onZoom() }) }
            .semantics {
                role = Role.Checkbox
                selected = picked
                onClick(label = null) {
                    onTap()
                    true
                }
                onLongClick(label = zoomLabel) {
                    onZoom()
                    true
                }
            }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(
            Modifier
                .width(width)
                .aspectRatio(remember(source, index) { source.aspect(index) } ?: A4_ASPECT)
                .alpha(if (mark?.dimmed == true) DIMMED_ALPHA else 1f)
                .background(Color.White)
                .border(
                    if (picked) {
                        BorderStroke(PICKED_BORDER, colors.primary)
                    } else {
                        BorderStroke(1.dp, colors.outlineVariant)
                    },
                )
                .then(tapModifier)
                .testTag("pdf_page_$index"),
        ) {
            image?.let { Image(it, label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            if (picked) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Dimens.SpaceXs)
                        .background(Color.White, CircleShape),
                )
            }
            mark?.badge?.let { badge ->
                Surface(
                    color = if (picked) colors.primary else colors.secondaryContainer,
                    contentColor = if (picked) colors.onPrimary else colors.onSecondaryContainer,
                    shape = RoundedCornerShape(Dimens.SpaceXs),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(Dimens.SpaceXs),
                ) {
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = Dimens.SpaceXs),
                    )
                }
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = if (picked) colors.primary else Color.Unspecified,
        )
    }
}

/**
 * Full-screen page viewer: pinch to zoom around the fingers, drag to pan, double-tap to reset, and previous / next
 * to page through the whole document. Pages render one at a time at twice the screen width, so zoomed text stays
 * readable without holding the document in memory.
 */
@Composable
fun PdfPageDialog(source: PdfPageSource, index: Int, onDismiss: () -> Unit) {
    val lastPage = (source.pageCount - 1).coerceAtLeast(0)
    var page by rememberSaveable(source) { mutableIntStateOf(index.coerceIn(0, lastPage)) }
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() } * 2
    val image by produceState<ImageBitmap?>(null, source, page) { value = source.render(page, widthPx) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize().testTag("pdf_lightbox")) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.preview_page_of, page + 1, source.pageCount),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f).padding(start = Dimens.SpaceS),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, stringResource(R.string.action_close), tint = Color.White)
                    }
                }
                // Keyed by page, so each page starts unzoomed.
                key(page) {
                    ZoomableContent(Modifier.weight(1f).fillMaxWidth()) {
                        image?.let {
                            Image(
                                it,
                                stringResource(R.string.preview_page, page + 1),
                                Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }
                if (source.pageCount > 1) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceS),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(
                            onClick = { page-- },
                            enabled = page > 0,
                            modifier = Modifier.testTag("pdf_lightbox_previous"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                stringResource(R.string.preview_previous_page),
                                tint = Color.White,
                            )
                        }
                        IconButton(
                            onClick = { page++ },
                            enabled = page < source.pageCount - 1,
                            modifier = Modifier.testTag("pdf_lightbox_next"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                stringResource(R.string.preview_next_page),
                                tint = Color.White,
                            )
                        }
                    }
                }
                Text(
                    stringResource(R.string.preview_zoom_hint),
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(Dimens.SpaceS),
                )
            }
        }
    }
}

private const val A4_ASPECT = 595f / 842f
private const val DIMMED_ALPHA = 0.35f
private val PICKED_BORDER = 3.dp
private const val DEFAULT_COLUMN_PAGES = 3
private val PAGE_WIDTH = 120.dp
