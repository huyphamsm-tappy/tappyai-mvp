package com.tappyai.app.reviews.video

import com.tappyai.app.config.VideoLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The pure decisions of on-device clip compression (no Media3): threshold, which file goes up, 720p size, limits after compression. */
class ClipCompressionTest {
    private val mb = 1024L * 1024L
    private val limits = VideoLimits(maxSizeMb = 150, maxDurationSec = 305)

    @Test fun `a clip at or under 50 MB is never compressed, one byte over is`() {
        assertFalse(ClipCompression.shouldCompress(0))
        assertFalse(ClipCompression.shouldCompress(4 * mb))
        assertFalse(ClipCompression.shouldCompress(50 * mb))
        assertTrue(ClipCompression.shouldCompress(50 * mb + 1))
        assertTrue(ClipCompression.shouldCompress(400 * mb))
    }

    @Test fun `an AV1 or VP9 picture is always converted, whatever the size, and the copy wins even when larger`() {
        // The server's transcoder cannot decode them ("Media frames are missing"): a 2 MB clip saved from Facebook is converted too.
        assertTrue(ClipCompression.mustConvert("video/av01"))
        assertTrue(ClipCompression.mustConvert("video/x-vnd.on2.vp9"))
        assertTrue(ClipCompression.shouldCompress(2 * mb, mustConvert = true))
        assertEquals(ClipCompression.Pick.Compressed, ClipCompression.pickUpload(3 * mb, 7 * mb, mustConvert = true))
        assertEquals("an empty copy is never used", ClipCompression.Pick.Original, ClipCompression.pickUpload(3 * mb, 0, mustConvert = true))
        assertEquals("export failed", ClipCompression.Pick.Original, ClipCompression.pickUpload(3 * mb, null, mustConvert = true))
    }

    @Test fun `H264, HEVC and an unreadable picture follow the ordinary size rule`() {
        assertFalse(ClipCompression.mustConvert("video/avc"))
        assertFalse(ClipCompression.mustConvert("video/hevc"))
        assertFalse(ClipCompression.mustConvert(null))
        assertFalse(ClipCompression.shouldCompress(2 * mb, mustConvert = false))
    }

    @Test fun `the compressed copy is used only when it is strictly smaller and not empty`() {
        assertEquals(ClipCompression.Pick.Compressed, ClipCompression.pickUpload(100 * mb, 30 * mb))
        assertEquals(ClipCompression.Pick.Compressed, ClipCompression.pickUpload(100 * mb, 100 * mb - 1))
        assertEquals(ClipCompression.Pick.Original, ClipCompression.pickUpload(100 * mb, 100 * mb))
        assertEquals(ClipCompression.Pick.Original, ClipCompression.pickUpload(100 * mb, 120 * mb))
        assertEquals(ClipCompression.Pick.Original, ClipCompression.pickUpload(100 * mb, 0))
        assertEquals("export failed", ClipCompression.Pick.Original, ClipCompression.pickUpload(100 * mb, null))
    }

    @Test fun `1080p and 4K scale to 720 on the short side, either orientation`() {
        assertEquals(1280 to 720, ClipCompression.targetSize(1920, 1080, 0))
        assertEquals(1280 to 720, ClipCompression.targetSize(3840, 2160, 0))
        assertEquals(720 to 1280, ClipCompression.targetSize(1080, 1920, 0))
        // A phone clip stored sideways with rotation 90 is upright 1080x1920: portrait result, not landscape.
        assertEquals(720 to 1280, ClipCompression.targetSize(1920, 1080, 90))
        assertEquals(720 to 1280, ClipCompression.targetSize(1920, 1080, 270))
        assertEquals(1280 to 720, ClipCompression.targetSize(1920, 1080, 180))
    }

    @Test fun `a clip already at 720p or smaller is not scaled up, and an unreadable size means no resize`() {
        assertNull(ClipCompression.targetSize(1280, 720, 0))
        assertNull(ClipCompression.targetSize(720, 1280, 0))
        assertNull(ClipCompression.targetSize(640, 360, 0))
        assertNull(ClipCompression.targetSize(0, 0, 0))
    }

    @Test fun `target sides are even`() {
        val (w, h) = ClipCompression.targetSize(2000, 1001, 0)!!
        assertEquals(0, w % 2)
        assertEquals(0, h % 2)
        assertTrue(minOf(w, h) in 718..720)
    }

    @Test fun `the size ceiling is checked on the file that is uploaded`() {
        // 200 MB original, over the 150 MB ceiling on its own, compressed to 90 MB: allowed.
        assertEquals(ClipCompression.Verdict.TooLarge, ClipCompression.sizeVerdict(200 * mb, limits))
        assertEquals(ClipCompression.Verdict.Ok, ClipCompression.sizeVerdict(90 * mb, limits))
        // Still over after compression: refused.
        assertEquals(ClipCompression.Verdict.TooLarge, ClipCompression.sizeVerdict(151 * mb, limits))
        assertEquals(ClipCompression.Verdict.Ok, ClipCompression.sizeVerdict(150 * mb, limits))
        // The ceiling is the server's number, not a constant.
        assertEquals(ClipCompression.Verdict.TooLarge, ClipCompression.sizeVerdict(60 * mb, VideoLimits(maxSizeMb = 50)))
    }

    @Test fun `duration is checked before any compression and does not change with it`() {
        assertEquals(ClipCompression.Verdict.Ok, ClipCompression.durationVerdict(305.0, limits))
        assertEquals(ClipCompression.Verdict.TooLong, ClipCompression.durationVerdict(305.1, limits))
    }

    // ---- strings: Vietnamese and English carry the same keys, with the same format placeholders

    private fun res(p: String) = File("src/main/res/$p").let { if (it.exists()) it else File("app/" + it.path) }.readText()

    @Test fun `compression strings exist in both languages with the same placeholders`() {
        val keys = listOf(
            "reviews_composer_video_compressing",
            "reviews_composer_video_compress_cancel",
            "reviews_composer_video_too_large_compressed",
            "reviews_composer_video_too_large",
        )
        fun value(xml: String, key: String): String =
            Regex("<string name=\"$key\">(.*?)</string>").find(xml)?.groupValues?.get(1) ?: error("missing $key")
        val en = res("values/strings_reviews.xml")
        val vi = res("values-vi/strings_reviews.xml")
        val placeholder = Regex("%\\d\\$[ds]")
        for (k in keys) {
            val e = value(en, k)
            val v = value(vi, k)
            assertEquals(k, placeholder.findAll(e).map { it.value }.toList(), placeholder.findAll(v).map { it.value }.toList())
            assertTrue(k, e.isNotBlank() && v.isNotBlank())
        }
        assertTrue(value(vi, "reviews_composer_video_compressing").startsWith("Đang nén clip"))
    }
}
