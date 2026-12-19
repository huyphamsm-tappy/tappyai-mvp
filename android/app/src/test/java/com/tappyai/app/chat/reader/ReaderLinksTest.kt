package com.tappyai.app.chat.reader

import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Web `readerLinkTarget` + iOS `ReaderLinks` / `LinkPreview.read`: which links open the quick-read sheet, and how the route's answer is read. */
class ReaderLinksTest {
    private val own = "tappyai.vn"

    @Test
    fun `an ordinary https page of another site is read in the sheet`() {
        assertEquals("https://vnexpress.net/a-1", ReaderLinks.target("https://vnexpress.net/a-1", own))
        assertEquals("https://www.tuoitre.vn/b?x=1", ReaderLinks.target("https://www.tuoitre.vn/b?x=1", own))
    }

    @Test
    fun `http, credentials, odd characters and this site keep their usual behaviour`() {
        assertNull(ReaderLinks.target("http://vnexpress.net/a", own))
        assertNull(ReaderLinks.target("https://user:pw@vnexpress.net/a", own))
        assertNull(ReaderLinks.target("https://vnexpress.net/a b", own))
        assertNull(ReaderLinks.target("https://www.tappyai.vn/privacy", own))
        assertNull(ReaderLinks.target("", own))
        assertNull(ReaderLinks.target("mailto:a@b.vn", own))
        assertNull(ReaderLinks.target("https://x.vn/" + "a".repeat(1600), own))
    }

    @Test
    fun `maps, video, social, booking and shopping sites open where they belong`() {
        listOf(
            "https://www.google.com/maps/place/x", "https://maps.app.goo.gl/abc", "https://youtu.be/x", "https://www.facebook.com/p",
            "https://www.agoda.com/hotel", "https://www.vexere.com/x", "https://www.lazada.vn/p", "https://shopee.vn/p", "https://m.booking.com/x",
        ).forEach { assertNull(it, ReaderLinks.target(it, own)) }
        assertNotNull(ReaderLinks.target("https://www.google.com/search?q=x", own))
    }

    @Test
    fun `a partner wrapper and the click path are handoffs`() {
        assertNull(ReaderLinks.target("https://go.isclix.com/deep_link/x?url=https%3A%2F%2Fa.vn", own))
        assertNull(ReaderLinks.target("https://other.vn/go/at?u=https%3A%2F%2Fa.vn", own))
    }

    @Test
    fun `host without www`() {
        assertEquals("vnexpress.net", ReaderLinks.hostOf("https://www.vnexpress.net/a"))
        assertEquals("", ReaderLinks.hostOf("not a url"))
    }

    @Test
    fun `a readable page is read with bounded one line texts and a dd-MM-yyyy date`() {
        val p = LinkPreview.read(
            """{"ok":true,"url":"https://a.vn/x","title":"  Hai  dong\n tieu de ","siteName":"A","description":"Mo ta","publishedAt":"2026-11-15T08:00:00Z","passages":["Doan 1","Doan 2"],"extra":1}""",
        )
        assertTrue(p.ok)
        assertEquals("Hai dong tieu de", p.title)
        assertEquals("15/11/2026", p.publishedOn)
        assertEquals(listOf("Doan 1", "Doan 2"), p.passages)
    }

    @Test
    fun `code or css in a passage is dropped whatever the server sent`() {
        val p = LinkPreview.read(
            """{"ok":true,"description":"@charset \"UTF-8\";.Modal{display:none}","passages":["window.params = {a:1}","Noi dung that cua bai viet."]}""",
        )
        assertNull(p.description)
        assertEquals(listOf("Noi dung that cua bai viet."), p.passages)
        assertFalse(LinkPreview.looksLikeCode("Bai viet noi: \"xin chao\" (rat hay)."))
    }

    @Test
    fun `an unreadable page, bad json or ok false is an empty not-ok preview`() {
        assertFalse(LinkPreview.read("""{"ok":false,"reason":"blocked"}""").ok)
        assertFalse(LinkPreview.read("<html>").ok)
        assertFalse(LinkPreview.read("").ok)
    }

    @Test
    fun `only a missing route means unavailable`() {
        assertEquals(LinkPreviewResult.Unavailable, previewResult(NetworkResult.Error(NetworkError.Http(404, "nf"))))
        assertEquals(LinkPreviewResult.Page(LinkPreview()), previewResult(NetworkResult.Error(NetworkError.Http(500, "x"))))
        assertEquals(LinkPreviewResult.Page(LinkPreview()), previewResult(NetworkResult.Error(NetworkError.Timeout)))
        assertTrue((previewResult(NetworkResult.Success("""{"ok":true,"title":"T"}""")) as LinkPreviewResult.Page).preview.ok)
    }
}
