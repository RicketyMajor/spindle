package dev.ricketymajor.spindle.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlainMonoTest {
    private fun pcm(channels: Int, mask: Int) = AudioSinkConfig.Builder(
        Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_24BIT)
            .setSampleRate(96_000).setChannelCount(channels).setChannelMask(mask).build(),
    ).build()

    @Test
    fun aMonoWavTaggedFrontCenterPlaysAsPlainMono() {
        val out = plainMono(pcm(channels = 1, mask = 0x10)) // WAV 0x4 (front center) << 2
        assertEquals(Format.NO_VALUE, out.format.channelMask)
        assertEquals(96_000, out.format.sampleRate)
        assertEquals(C.ENCODING_PCM_24BIT, out.format.pcmEncoding)
    }

    @Test
    fun stereoKeepsItsMask() {
        val stereo = pcm(channels = 2, mask = 0xC)
        assertSame(stereo, plainMono(stereo))
    }
}
