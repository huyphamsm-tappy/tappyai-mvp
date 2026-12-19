package com.tappyai.app.reviews.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Web 03/12: a clip link is accepted only on YouTube's own host — the composer must agree before the server has to refuse. */
class YoutubeLinkHostTest {

    @Test
    fun `real YouTube addresses pass`() {
        listOf(
            "https://www.youtube.com/watch?v=abc123", "https://youtube.com/watch?v=abc123", "https://m.youtube.com/watch?v=abc123",
            "https://youtu.be/abc123", "http://youtu.be/abc123", " https://www.youtube.com/shorts/abc123 ",
            // pasted without https:// (still checked by host), music. and nocookie hosts
            "youtu.be/abc123", "youtube.com/watch?v=abc123", "https://music.youtube.com/watch?v=abc123", "https://www.youtube-nocookie.com/embed/abc123",
        ).forEach { assertTrue(it, ReviewComposerViewModel.isYoutubeUrl(it)) }
    }

    @Test
    fun `look-alikes, other hosts and odd schemes are refused`() {
        listOf(
            "https://evil.com/?youtube.com", "https://youtube.com.evil.com/watch?v=a", "https://evil.com/youtu.be/a", "https://notyoutube.com/a",
            "https://user:pw@youtube.com/a", "ftp://youtube.com/a", "javascript:alert('youtube.com')", "evil.com/watch?v=a", "youtube.com.evil.com/watch?v=a", "",
            "https://www.tiktok.com/@u/video/1",
        ).forEach { assertFalse(it, ReviewComposerViewModel.isYoutubeUrl(it)) }
    }
}
