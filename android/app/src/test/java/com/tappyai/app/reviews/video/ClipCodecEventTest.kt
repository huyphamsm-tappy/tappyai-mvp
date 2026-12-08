package com.tappyai.app.reviews.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ClipCodecEventTest {
    private val mb = 1024L * 1024L

    @Test fun `a picture MIME maps to a fixed label, never the raw value`() {
        assertEquals("h264", ClipCodecEvent.codecLabel("video/avc"))
        assertEquals("hevc", ClipCodecEvent.codecLabel("video/hevc"))
        assertEquals("av1", ClipCodecEvent.codecLabel("video/av01"))
        assertEquals("vp9", ClipCodecEvent.codecLabel("video/x-vnd.on2.vp9"))
        assertEquals("other", ClipCodecEvent.codecLabel("video/something-else"))
        assertEquals("unknown", ClipCodecEvent.codecLabel(null))
    }

    @Test fun `the size is a bucket, so no exact value leaves the phone`() {
        assertEquals("lt10mb", ClipCodecEvent.sizeBucket(2 * mb))
        assertEquals("10to50mb", ClipCodecEvent.sizeBucket(30 * mb))
        assertEquals("50to150mb", ClipCodecEvent.sizeBucket(150 * mb))
        assertEquals("gt150mb", ClipCodecEvent.sizeBucket(150 * mb + 1))
    }

    @Test fun `the event carries only the closed keys and the web event's names`() {
        val p = ClipCodecEvent.properties("video/av01", ClipCodecEvent.Outcome.Unsupported, 3 * mb)
        assertEquals(setOf("feature", "codec", "outcome", "size", "platform"), p.keys)
        assertEquals("clip_codec", p["feature"])
        assertEquals("av1", p["codec"])
        assertEquals("unsupported", p["outcome"])
        assertEquals("android", p["platform"])
        assertEquals("feature_use", ClipCodecEvent.EVENT)
        assertFalse(p.values.any { it.contains("@") })
    }
}
