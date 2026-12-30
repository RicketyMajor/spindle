package dev.ricketymajor.spindle.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/**
 * Media3 1.11.1 hands a file's channel mask to AudioTrack as is. A mono WAV tagged front-center (WAVE_FORMAT_EXTENSIBLE
 * mask 0x4 → `CHANNEL_OUT_FRONT_CENTER`) makes `AudioTrack.getMinBufferSize` fail, and the track is skipped. One
 * channel plays as plain mono, which is what Media3 did before it read masks. ponytail: drop when Media3 maps it itself.
 */
@OptIn(UnstableApi::class)
@Suppress("DEPRECATION") // preferredBufferSizeOverride is carried over unchanged
internal fun plainMono(config: AudioSink.AudioSinkConfig): AudioSink.AudioSinkConfig {
    val f = config.format
    if (f.channelCount != 1 || f.channelMask == Format.NO_VALUE) return config
    return AudioSink.AudioSinkConfig.Builder(f.buildUpon().setChannelMask(Format.NO_VALUE).build())
        .setPreferredBufferSizeOverride(config.preferredBufferSizeOverride)
        .setOutputChannelMapping(config.outputChannelMapping)
        .setTimeline(config.timeline)
        .setMediaPeriodId(config.mediaPeriodId)
        .build()
}

/** The default renderers with [plainMono] in front of the audio sink. */
@OptIn(UnstableApi::class)
internal class PlainMonoRenderers(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
        super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)?.let { sink ->
            object : ForwardingAudioSink(sink) {
                override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) = super.configure(plainMono(audioSinkConfig))
            }
        }
}
