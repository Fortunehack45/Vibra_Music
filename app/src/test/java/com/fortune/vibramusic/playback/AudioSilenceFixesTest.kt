package com.fortune.vibramusic.playback

import androidx.media3.exoplayer.ExoPlayer
import com.fortune.vibramusic.playback.audio.AudioBlock
import com.fortune.vibramusic.playback.audio.DspChain
import com.fortune.vibramusic.playback.audio.PcmBoundary
import com.fortune.vibramusic.playback.audio.dspNeedsLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class AudioSilenceFixesTest {

    private fun fakePlayer(name: String, events: MutableList<String>): ExoPlayer = Proxy.newProxyInstance(
        ExoPlayer::class.java.classLoader,
        arrayOf(ExoPlayer::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "release" -> events += "$name.release"
            "setPlayWhenReady" -> events += "$name.playWhenReady"
        }
        null
    } as ExoPlayer

    @Test
    fun `retireThenStart releases old focus owners before starting replacement player`() {
        val events = mutableListOf<String>()
        val oldActive = fakePlayer("oldActive", events)
        val oldSpare = fakePlayer("oldSpare", events)
        val newActive = fakePlayer("newActive", events)

        retireThenStart(oldActive, oldSpare, newActive, playWhenReady = true)

        assertEquals(
            listOf("oldActive.release", "oldSpare.release", "newActive.playWhenReady"),
            events,
        )
    }

    @Test
    fun `crossfadeHeadroom caps coherent fader sums at full scale`() {
        assertEquals(1f, crossfadeHeadroom(1f, 0f), 0.0001f)
        assertEquals(1f, crossfadeHeadroom(0f, 1f), 0.0001f)
        assertEquals(0.5f, crossfadeHeadroom(1f, 1f), 0.0001f)
        for (i in 0..10) {
            for (j in 0..10) {
                val gIn = i / 10f
                val gOut = j / 10f
                val peak = (gIn + gOut) * crossfadeHeadroom(gIn, gOut)
                assertTrue("pair $gIn/$gOut peaked at $peak", peak <= 1.0001f)
            }
        }
    }

    @Test
    fun `dsp chain self-heals NaN and Infinity without muting subsequent frames`() {
        val chain = DspChain()
        chain.configure(sampleRate = 48_000, channelCount = 2)
        chain.spatial.enabled = true
        chain.equalizer.setTuning(
            enabled = true,
            curve = toneCurve(x = 4, y = 4, focused = false),
            balance = 0f,
        )
        chain.transition.setCutoffs(lowPassHz = 4_000f, highPassHz = 120f)
        chain.loudness.mediaId = "track-1"
        chain.loudness.gainFor = { 1.25f }

        val corruptBlock = AudioBlock(channelCount = 2, capacityFrames = 16)
        corruptBlock.samples[0] = Float.NaN
        corruptBlock.samples[1] = Float.POSITIVE_INFINITY
        for (i in 2 until 32) {
            corruptBlock.samples[i] = 0.25f
        }
        corruptBlock.reset(16)
        chain.process(corruptBlock)
        for (i in 0 until 32) {
            assertTrue("sample[$i] must remain finite", corruptBlock.samples[i].isFinite())
        }

        val cleanBlock = AudioBlock(channelCount = 2, capacityFrames = 64)
        for (i in 0 until 128) {
            cleanBlock.samples[i] = if (i % 4 < 2) 0.4f else -0.4f
        }
        cleanBlock.reset(64)
        chain.process(cleanBlock)

        var anyNonZero = false
        for (i in 0 until 128) {
            assertTrue("clean sample[$i] must be finite", cleanBlock.samples[i].isFinite())
            if (kotlin.math.abs(cleanBlock.samples[i]) > 0.01f) anyNonZero = true
        }
        assertTrue("subsequent frames must continue producing audible output", anyNonZero)
    }

    @Test
    fun `dspNeedsLimiter activates when any stage shapes audio`() {
        assertFalse(dspNeedsLimiter(false, false, false, false))
        assertTrue(dspNeedsLimiter(true, false, false, false))
        assertTrue(dspNeedsLimiter(false, true, false, false))
        assertTrue(dspNeedsLimiter(false, false, true, false))
        assertTrue(dspNeedsLimiter(false, false, false, true))
    }

    @Test
    fun `clamp16FromFloat keeps digital zero silent under dither and handles non-finite inputs`() {
        assertEquals(0.toShort(), PcmBoundary.clamp16FromFloat(0f, dither = true, noise = { 0.9f }))
        assertEquals(0.toShort(), PcmBoundary.clamp16FromFloat(Float.NaN, dither = true))
        assertEquals(Short.MAX_VALUE, PcmBoundary.clamp16FromFloat(Float.POSITIVE_INFINITY))
        assertEquals(Short.MIN_VALUE, PcmBoundary.clamp16FromFloat(Float.NEGATIVE_INFINITY))
    }
}
