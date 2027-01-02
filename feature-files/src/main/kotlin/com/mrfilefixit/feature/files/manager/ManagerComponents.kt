package com.mrfilefixit.feature.files.manager

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.os.Build
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.feature.files.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val FileKind.icon: ImageVector
    get() = when (this) {
        FileKind.FOLDER -> Icons.Filled.Folder
        FileKind.IMAGE -> Icons.Filled.Image
        FileKind.VIDEO -> Icons.Filled.VideoFile
        FileKind.AUDIO -> Icons.Filled.AudioFile
        FileKind.PDF -> Icons.Filled.PictureAsPdf
        FileKind.DOCUMENT -> Icons.Filled.Description
        FileKind.TEXT -> Icons.AutoMirrored.Filled.TextSnippet
        FileKind.ARCHIVE -> Icons.Filled.FolderZip
        FileKind.APK -> Icons.Filled.Android
        FileKind.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile
    }

/** A colour per kind so a list can be scanned at a glance; all of them keep 3:1 against the card in both themes. */
internal val FileKind.tint: Color
    get() = when (this) {
        FileKind.FOLDER -> Color(0xFF5B6BD6)
        FileKind.IMAGE -> Color(0xFF2E8B57)
        FileKind.VIDEO -> Color(0xFFD0455F)
        FileKind.AUDIO -> Color(0xFFE07A1F)
        FileKind.PDF -> Color(0xFFD23C3C)
        FileKind.DOCUMENT -> Color(0xFF2F74D0)
        FileKind.TEXT -> Color(0xFF6D7A8A)
        FileKind.ARCHIVE -> Color(0xFF9B59B6)
        FileKind.APK -> Color(0xFF3DA35D)
        FileKind.OTHER -> Color(0xFF7A7F8A)
    }

internal val FileCategory.icon: ImageVector
    get() = when (this) {
        FileCategory.IMAGES -> Icons.Filled.Image
        FileCategory.VIDEOS -> Icons.Filled.VideoLibrary
        FileCategory.AUDIO -> Icons.Filled.MusicNote
        FileCategory.DOCUMENTS -> Icons.Filled.Description
        FileCategory.DOWNLOADS -> Icons.Filled.Download
        FileCategory.APKS -> Icons.Filled.Android
        FileCategory.ARCHIVES -> Icons.Filled.FolderZip
    }

internal val FileCategory.tint: Color
    get() = when (this) {
        FileCategory.IMAGES -> FileKind.IMAGE.tint
        FileCategory.VIDEOS -> FileKind.VIDEO.tint
        FileCategory.AUDIO -> FileKind.AUDIO.tint
        FileCategory.DOCUMENTS -> FileKind.DOCUMENT.tint
        FileCategory.DOWNLOADS -> Color(0xFF1E88A8)
        FileCategory.APKS -> FileKind.APK.tint
        FileCategory.ARCHIVES -> FileKind.ARCHIVE.tint
    }

internal val FileCategory.label: Int
    get() = when (this) {
        FileCategory.IMAGES -> R.string.files_cat_images
        FileCategory.VIDEOS -> R.string.files_cat_videos
        FileCategory.AUDIO -> R.string.files_cat_audio
        FileCategory.DOCUMENTS -> R.string.files_cat_documents
        FileCategory.DOWNLOADS -> R.string.files_cat_downloads
        FileCategory.APKS -> R.string.files_cat_apks
        FileCategory.ARCHIVES -> R.string.files_cat_archives
    }

/** Round tinted badge with a glyph. */
@Composable
internal fun KindBadge(icon: ImageVector, tint: Color, size: androidx.compose.ui.unit.Dp = 40.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = BADGE_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * ICON_SHARE))
    }
}

/** Used versus free space of one storage, as a rounded bar in the brand gradient. */
@Composable
internal fun StorageBar(volume: StorageVolumeInfo, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val brand = LocalBrandColors.current
    val fraction = FileRules.usedFraction(volume.totalBytes, volume.freeBytes)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                volume.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(
                    R.string.files_storage_used,
                    Formatter.formatShortFileSize(context, volume.usedBytes),
                    Formatter.formatShortFileSize(context, volume.totalBytes),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(BAR_HEIGHT)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(BAR_HEIGHT)
                    .clip(CircleShape)
                    .background(brand.buttonBrush),
            )
        }
        Text(
            stringResource(R.string.files_storage_free, Formatter.formatShortFileSize(context, volume.freeBytes)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One row of a file list: thumbnail or icon, name, size or item count, date; a check when selected. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileRow(
    item: FileItem,
    selected: Boolean,
    starred: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    durationMs: Long = 0,
    trim: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val length = if (durationMs > 0) DateUtils.formatElapsedTime(durationMs / MS_PER_SECOND) else ""
    val details = if (item.isDirectory) {
        if (item.childCount >= 0) {
            pluralStringResource(R.plurals.files_items, item.childCount, item.childCount)
        } else {
            ""
        }
    } else {
        Formatter.formatShortFileSize(context, item.sizeBytes)
    }
    val date = DateUtils.getRelativeTimeSpanString(
        item.modifiedMillis,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics {
                this.selected = selected
                role = Role.Button
            }
            .padding(horizontal = Dimens.ScreenPadding, vertical = Dimens.SpaceS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Thumbnail(item)
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .background(MaterialTheme.colorScheme.surface, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                listOf(length, details, date).filter(String::isNotEmpty).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (starred) {
            Icon(
                Icons.Filled.Star,
                contentDescription = stringResource(R.string.files_starred),
                tint = STAR_GOLD,
                modifier = Modifier.size(18.dp),
            )
        }
        if (trim != null) {
            IconButton(onClick = trim) {
                Icon(
                    Icons.Filled.ContentCut,
                    contentDescription = stringResource(R.string.files_trim),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** A small picture for images and videos, decoded at thumbnail size off the main thread and kept in an LRU cache. */
@Composable
internal fun Thumbnail(item: FileItem) {
    val kind = item.kind
    if (kind != FileKind.IMAGE && kind != FileKind.VIDEO) {
        KindBadge(kind.icon, kind.tint)
        return
    }
    val image by produceState<ImageBitmap?>(ThumbnailCache.get(item), item.path, item.modifiedMillis) {
        if (value == null) value = withContext(Dispatchers.IO) { ThumbnailCache.load(item) }
    }
    val bitmap = image
    if (bitmap == null) {
        KindBadge(kind.icon, kind.tint)
    } else {
        Image(
            bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)),
        )
    }
}

/** Thumbnails by path and date, at most about 16 MB. */
internal object ThumbnailCache {
    private const val SIDE = 160
    private val cache = object : LruCache<String, ImageBitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * BYTES_PER_PIXEL
    }

    private fun key(item: FileItem) = "${item.path}@${item.modifiedMillis}"

    fun get(item: FileItem): ImageBitmap? = cache.get(key(item))

    fun load(item: FileItem): ImageBitmap? {
        val bitmap: Bitmap? = runCatching {
            if (item.kind == FileKind.VIDEO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ThumbnailUtils.createVideoThumbnail(File(item.path), Size(SIDE, SIDE), null)
                } else {
                    null
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(item.path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= SIDE && bounds.outHeight / (sample * 2) >= SIDE) sample *= 2
                BitmapFactory.decodeFile(item.path, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull()
        return bitmap?.asImageBitmap()?.also { cache.put(key(item), it) }
    }

    private const val MAX_BYTES = 16 * 1024 * 1024
    private const val BYTES_PER_PIXEL = 4
}

/** A thin determinate progress line for copy, move and delete. */
@Composable
internal fun BusyBar(progress: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress },
        strokeCap = StrokeCap.Round,
        modifier = modifier.fillMaxWidth(),
    )
}

private const val MS_PER_SECOND = 1000L
private val ROW_HEIGHT = 64.dp
private val BAR_HEIGHT = 10.dp
private const val BADGE_ALPHA = 0.14f
private const val ICON_SHARE = 0.55f

private val STAR_GOLD = Color(0xFFF2B01E)
