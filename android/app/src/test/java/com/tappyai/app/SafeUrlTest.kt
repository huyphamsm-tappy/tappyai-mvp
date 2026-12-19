package com.tappyai.app

import com.tappyai.core.common.SafeUrl
import com.tappyai.app.chat.ChatResponseParser
import com.tappyai.app.chat.ReplySegment
import com.tappyai.core.designsystem.component.isOpenableLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Security review 02/12: the one address gate, and where a model's picture / link meets it. */
class SafeUrlTest {

    private val refusedAnywhere = listOf(
        "http://localhost/a.png", "https://localhost/a.png", "https://127.0.0.1/a.png", "https://10.0.0.5/a.png", "https://192.168.1.1/a.png",
        "https://172.16.0.1/a.png", "https://169.254.169.254/latest", "https://[::1]/a.png", "https://[::ffff:127.0.0.1]/a.png",
        "https://2130706433/a.png", "https://0x7f.1/a.png", "https://127.1/a.png", "https://intranet/a.png", "https://printer.local/a.png",
        "https://nas.lan/a.png", "https://router.home.arpa/a.png", "https://user:pass@example.com/a.png",
        "file:///sdcard/a.png", "content://media/1", "intent://x#Intent;end", "javascript:alert(1)", "data:text/html,hi", "ftp://example.com/a.png", "",
    )

    @Test
    fun `no address of an internal kind passes any gate`() {
        refusedAnywhere.forEach {
            assertNull("web: $it", SafeUrl.safeWebUrl(it))
            assertNull("https: $it", SafeUrl.safeHttpsUrl(it))
            assertNull("model: $it", SafeUrl.safeModelImageUrl(it))
            assertFalse("link: $it", isOpenableLink(it))
        }
    }

    @Test
    fun `an ordinary public address passes`() {
        assertNotNull(SafeUrl.safeWebUrl("https://example.com/a?b=1"))
        assertNotNull(SafeUrl.safeWebUrl("http://example.com/a"))
        assertNotNull(SafeUrl.safeHttpsUrl("https://cdn.example.com/p.png?sig=abc"))
        assertNull(SafeUrl.safeHttpsUrl("http://example.com/p.png"))
    }

    @Test
    fun `a model's picture carries nothing out - no query, no fragment, short, https`() {
        assertNotNull(SafeUrl.safeModelImageUrl("https://upload.example.com/p.png"))
        assertNull(SafeUrl.safeModelImageUrl("https://evil.example.com/p.png?d=what-the-person-said"))
        assertNull(SafeUrl.safeModelImageUrl("https://evil.example.com/p.png#d"))
        // Google's own thumbnails carry a query by design; a look-alike host does not get that allowance
        assertNotNull(SafeUrl.safeModelImageUrl("https://encrypted-tbn0.gstatic.com/images?q=tbn:ANd9GcQ&s=10"))
        assertNull(SafeUrl.safeModelImageUrl("https://gstatic.com.evil.com/images?q=secret"))
        assertNull(SafeUrl.safeModelImageUrl("http://example.com/p.png"))
        assertNull(SafeUrl.safeModelImageUrl("https://example.com/" + "a".repeat(400)))
        assertNotNull(SafeUrl.safeModelImageUrl("https://example.com/" + "a".repeat(370)))
    }

    @Test
    fun `an address over the length limit is refused and a control character too`() {
        assertNull(SafeUrl.safeWebUrl("https://example.com/" + "a".repeat(2000)))
        assertNull(SafeUrl.safeWebUrl("https://example.com/a\nb"))
    }

    @Test
    fun `the app's rule about another AI product is plugged into the gate`() {
        val before = SafeUrl.extraBlock
        try {
            SafeUrl.extraBlock = { it.contains("blocked.example") }
            assertNull(SafeUrl.safeWebUrl("https://blocked.example/x"))
            assertNull(SafeUrl.safeModelImageUrl("https://blocked.example/x.png"))
            assertNotNull(SafeUrl.safeWebUrl("https://fine.example/x"))
        } finally {
            SafeUrl.extraBlock = before
        }
    }

    @Test
    fun `a rule that throws refuses rather than passes`() {
        val before = SafeUrl.extraBlock
        try {
            SafeUrl.extraBlock = { error("boom") }
            assertNull(SafeUrl.safeWebUrl("https://example.com/x"))
        } finally {
            SafeUrl.extraBlock = before
        }
    }

    @Test
    fun `a hijacked picture in an answer is dropped, an honest one stays`() {
        val text = "Xem:\n![x](https://evil.example.com/p.png?d=secret)\n![y](https://img.example.com/ok.png)\n"
        val images = ChatResponseParser.segment(text).filterIsInstance<ReplySegment.Images>().flatMap { it.urls }
        assertEquals(listOf("https://img.example.com/ok.png"), images)
    }

    @Test
    fun `a link label tells the real host - a look-alike never reads as Google`() {
        // linkLabelFor is internal to the design system; the openable gate is what a tap goes through.
        assertFalse(isOpenableLink("https://google.com:x@evil.com/"))
        assertTrue(isOpenableLink("https://www.google.com/maps/search/?api=1&query=x"))
    }
}
