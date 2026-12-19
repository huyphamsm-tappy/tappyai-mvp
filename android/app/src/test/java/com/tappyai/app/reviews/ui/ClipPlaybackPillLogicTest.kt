package com.tappyai.app.reviews.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure parts of the web-style playback pill: time label, volume mapping, and the crop / fit scale. */
class ClipPlaybackPillLogicTest {
    @Test
    fun `time label is m ss slash m ss`() {
        assertEquals("0:00 / 0:00", clipTimeLabel(0, 0))
        assertEquals("0:07 / 1:05", clipTimeLabel(7_400, 65_000))
        assertEquals("0:00 / 0:30", clipTimeLabel(-5, 30_000))
    }

    @Test
    fun `volume snaps to the 0_05 grid inside 0 to 1`() {
        assertEquals(0f, snapClipVolume(-0.3f), 0f)
        assertEquals(1f, snapClipVolume(7f), 0f)
        assertEquals(0.5f, snapClipVolume(0.51f), 0.0001f)
        assertEquals(0.55f, snapClipVolume(0.56f), 0.0001f)
    }

    @Test
    fun `the player plays at the chosen level only while the sound is on`() {
        assertEquals(0.4f, clipPlayerVolume(true, 0.4f), 0f)
        assertEquals(0f, clipPlayerVolume(false, 0.4f), 0f)
        assertEquals(1f, clipPlayerVolume(true, 3f), 0f)
    }

    @Test
    fun `crop fills the view and fit keeps the whole picture`() {
        // 16:9 clip in a 9:16 view
        val crop = videoFitScale(16f / 9f, 9f / 16f, crop = true)
        assertEquals(1f, crop.second, 0f)
        assertTrue(crop.first > 1f)
        val fit = videoFitScale(16f / 9f, 9f / 16f, crop = false)
        assertEquals(1f, fit.first, 0f)
        assertTrue(fit.second < 1f)
        // 9:16 clip in a 16:9 (landscape) view: fitted = narrower than the view, full height
        val land = videoFitScale(9f / 16f, 16f / 9f, crop = false)
        assertEquals(1f, land.second, 0f)
        assertTrue(land.first < 1f)
        // the feed's old formulas: wider clip -> (va/vi, 1); narrower clip -> (1, vi/va)
        val wider = videoFitScale(0.5625f, 0.5f, crop = true)
        assertEquals(0.5625f / 0.5f, wider.first, 0.0001f)
        assertEquals(1f, wider.second, 0f)
        val narrower = videoFitScale(0.5f, 0.5625f, crop = true)
        assertEquals(1f, narrower.first, 0f)
        assertEquals(0.5625f / 0.5f, narrower.second, 0.0001f)
    }
}
