package com.tappyai.app.reviews.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipFitTest {
    @Test
    fun `a phone-shaped clip keeps filling the page`() {
        assertFalse(shouldFitClip(1080f, 1920f)) // 9:16
        assertFalse(shouldFitClip(720f, 1280f))
    }

    @Test
    fun `a square or landscape clip is fitted whole`() {
        assertTrue(shouldFitClip(1080f, 1080f))
        assertTrue(shouldFitClip(1920f, 1080f))
        assertTrue(shouldFitClip(1080f, 1350f)) // 4:5
    }

    @Test
    fun `an unknown size keeps filling`() {
        assertFalse(shouldFitClip(0f, 0f))
        assertFalse(shouldFitClip(Float.NaN, 100f))
        assertFalse(shouldFitClip(100f, -1f))
    }
}
