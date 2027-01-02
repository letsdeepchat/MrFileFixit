package com.mrfilefixit.feature.player

import android.content.Context
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/** Media3's renderers, with a sink that also takes files whose speaker layout Android refuses: see [playableMask]. */
@OptIn(UnstableApi::class)
internal class PlayerRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean,
    ): AudioSink? = super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)
        ?.let(::AnyLayoutSink)
}

@OptIn(UnstableApi::class)
private class AnyLayoutSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    override fun configure(config: AudioSink.AudioSinkConfig) {
        val format = config.format
        val mask = playableMask(format.channelMask)
        if (mask == format.channelMask) return super.configure(config)
        super.configure(
            AudioSink.AudioSinkConfig.Builder(format.buildUpon().setChannelMask(mask).build())
                .setOutputChannelMapping(config.outputChannelMapping)
                .setTimeline(config.timeline)
                .setMediaPeriodId(config.mediaPeriodId)
                .build(),
        )
    }
}

/**
 * The speaker layout to ask Android for. Recorders and editors often label a mono WAV as "front centre" only, and
 * Android opens no output without the two front speakers, so playback stopped with an error. Without a label, Media3
 * picks the usual layout for the number of channels.
 */
@OptIn(UnstableApi::class)
internal fun playableMask(mask: Int): Int = when {
    mask == AudioFormat.CHANNEL_OUT_MONO -> mask
    mask and AudioFormat.CHANNEL_OUT_STEREO == AudioFormat.CHANNEL_OUT_STEREO -> mask
    else -> Format.NO_VALUE
}
