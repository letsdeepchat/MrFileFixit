package com.mrfilefixit.feature.player

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrfilefixit.core.ui.theme.Dimens
import com.mrfilefixit.core.ui.theme.LocalBrandColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class MiniPlayerViewModel @Inject constructor(internal val holder: PlayerHolder) : ViewModel()

/**
 * What is playing or paused, at the bottom of the app's screens: picture, title, progress, play / pause, next and
 * close. Shown whenever the player has something loaded, whichever screen or app started it. A tap opens the full
 * player where it is; close ends playback and takes its notification away. Hidden while the keyboard is open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MiniPlayerBar(modifier: Modifier = Modifier, viewModel: MiniPlayerViewModel = hiltViewModel()) {
    val holder = viewModel.holder
    val player by holder.session.collectAsStateWithLifecycle()
    val state = player?.let { rememberPlayerUiState(it) }
    AnimatedVisibility(
        visible = state?.hasItems == true && !WindowInsets.isImeVisible,
        enter = expandVertically(),
        exit = shrinkVertically(),
        modifier = modifier,
    ) {
        if (state != null) MiniPlayer(state, holder)
    }
}

@Composable
private fun MiniPlayer(state: PlayerUiState, holder: PlayerHolder) {
    val context = LocalContext.current
    val brand = LocalBrandColors.current
    val open = stringResource(R.string.player_open)
    Column(
        Modifier
            .fillMaxWidth()
            .background(brand.buttonBrush)
            .clickable(onClickLabel = open) { context.startActivity(Intent(context, PlayerActivity::class.java)) }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .testTag("mini_player"),
    ) {
        LinearProgressIndicator(
            progress = { if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f },
            color = brand.onButton,
            trackColor = brand.onButton.copy(alpha = TRACK_ALPHA),
            gapSize = 0.dp,
            drawStopIndicator = {},
            // Decoration for the eye: read out, it would interrupt a screen reader several times a second.
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
        Row(
            Modifier.padding(start = Dimens.SpaceS, top = Dimens.SpaceXs, bottom = Dimens.SpaceXs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(state, if (holder.isVideo) Icons.Filled.Movie else Icons.Filled.MusicNote, brand.onButton)
            Column(
                Modifier.weight(1f).padding(horizontal = Dimens.SpaceS),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    state.title ?: stringResource(R.string.player_unknown_title),
                    color = brand.onButton,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(),
                )
                state.artist?.let {
                    Text(
                        it,
                        color = brand.onButton,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            BarButton(
                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                Modifier.testTag("mini_play"),
                onClick = holder::togglePlay,
            )
            BarButton(
                Icons.Filled.SkipNext,
                stringResource(R.string.player_next),
                Modifier.testTag("mini_next"),
                enabled = state.hasNext,
            ) { state.player.seekToNext() }
            BarButton(
                Icons.Filled.Close,
                stringResource(R.string.player_stop),
                Modifier.testTag("mini_close"),
                onClick = holder::release,
            )
        }
    }
}

@Composable
private fun BarButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.size(Dimens.MinTouchTarget)) {
        Icon(
            icon,
            contentDescription = description,
            tint = LocalBrandColors.current.onButton,
            modifier = Modifier.alpha(if (enabled) 1f else DISABLED_ALPHA),
        )
    }
}

/** The file's cover or a frame of the video, or an icon until there is one. */
@Composable
private fun Cover(state: PlayerUiState, icon: ImageVector, tint: Color) {
    val context = LocalContext.current.applicationContext
    val metadata = state.metadata
    val image by produceState<ImageBitmap?>(null, metadata.artworkUri, metadata.artworkData != null) {
        value = withContext(Dispatchers.IO) { ArtworkLoader.fromMetadata(context, metadata)?.asImageBitmap() }
    }
    Box(
        Modifier
            .size(COVER)
            .clip(RoundedCornerShape(Dimens.SpaceS))
            .background(tint.copy(alpha = TRACK_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        val art = image
        if (art != null) {
            Image(art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(icon, contentDescription = null, tint = tint)
        }
    }
}

private val COVER = 44.dp
private const val TRACK_ALPHA = 0.25f
private const val DISABLED_ALPHA = 0.4f
