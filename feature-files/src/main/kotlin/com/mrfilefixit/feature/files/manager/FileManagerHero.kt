package com.mrfilefixit.feature.files.manager

import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import com.mrfilefixit.feature.files.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The File Manager card at the top of Home: the live internal-storage bar on the brand gradient and a shortcut per
 * main category. Storage numbers come from StatFs, which needs no permission; the categories open the File Manager,
 * which asks for access itself.
 */
@Composable
fun FileManagerHero(onOpen: (FileManagerRoute) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val brand = LocalBrandColors.current
    val storage by produceState<Pair<Long, Long>?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val stat = StatFs(Environment.getExternalStorageDirectory().path)
                stat.totalBytes to stat.availableBytes
            }.getOrNull()
        }
    }
    val onBrand = brand.onButton
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Dimens.CardCorner))
            .background(brand.buttonBrush)
            .clickable(role = Role.Button) { onOpen(FileManagerRoute()) }
            .padding(Dimens.SectionPadding)
            .testTag("home_files"),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceM),
        ) {
            Box(
                Modifier
                    .size(HERO_BADGE.dp)
                    .clip(CircleShape)
                    .background(onBrand.copy(alpha = GLASS)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = onBrand)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.files_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = onBrand,
                )
                Text(
                    stringResource(R.string.files_internal),
                    style = MaterialTheme.typography.bodySmall,
                    color = onBrand.copy(alpha = SOFT),
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = onBrand)
        }
        storage?.let { (total, free) ->
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(BAR_DP.dp)
                        .clip(CircleShape)
                        .background(onBrand.copy(alpha = GLASS)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(FileRules.usedFraction(total, free))
                            .height(BAR_DP.dp)
                            .clip(CircleShape)
                            .background(onBrand),
                    )
                }
                Row {
                    Text(
                        stringResource(
                            R.string.files_storage_used,
                            Formatter.formatShortFileSize(context, total - free),
                            Formatter.formatShortFileSize(context, total),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = onBrand,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.files_storage_free, Formatter.formatShortFileSize(context, free)),
                        style = MaterialTheme.typography.labelMedium,
                        color = onBrand.copy(alpha = SOFT),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceS)) {
            HERO_CATEGORIES.forEach { category ->
                HeroCategory(category, onBrand, Modifier.weight(1f)) {
                    onOpen(FileManagerRoute(category = category.name))
                }
            }
        }
    }
}

@Composable
private fun HeroCategory(category: FileCategory, onBrand: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(Dimens.ButtonCorner))
            .background(onBrand.copy(alpha = GLASS))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Dimens.SpaceS, horizontal = Dimens.SpaceXs)
            .testTag("home_files_${category.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceXs),
    ) {
        Icon(category.icon, contentDescription = null, tint = onBrand)
        Text(
            stringResource(category.label),
            style = MaterialTheme.typography.labelSmall,
            color = onBrand,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private val HERO_CATEGORIES =
    listOf(FileCategory.IMAGES, FileCategory.VIDEOS, FileCategory.AUDIO, FileCategory.DOCUMENTS)
private const val HERO_BADGE = 44
private const val BAR_DP = 8
private const val GLASS = 0.2f
private const val SOFT = 0.8f
