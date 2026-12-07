package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Same table as iOS AppDeepLinkTests: only the pages an app can open directly; everything else stays a web address. */
class AppDeepLinkTest {
    @Test fun `a TikTok clip opens the app on that clip`() {
        assertEquals("snssdk1233://aweme/detail/7312345678901234567", appDeepLink("https://www.tiktok.com/@khachsan/video/7312345678901234567"))
        assertEquals("snssdk1233://aweme/detail/123", appDeepLink("https://tiktok.com/@a.b/video/123?lang=vi"))
    }

    @Test fun `a YouTube video opens the app`() {
        // Android's YouTube app takes vnd.youtube://<id> (verified on the Samsung 07/12); iOS uses youtube://www.youtube.com/watch?v=
        assertEquals("vnd.youtube://abc_DEF-123", appDeepLink("https://www.youtube.com/watch?v=abc_DEF-123"))
        assertEquals("vnd.youtube://D6cVeKmYfWY", appDeepLink("https://m.youtube.com/watch?v=D6cVeKmYfWY"))
        assertEquals("vnd.youtube://abc123", appDeepLink("https://youtu.be/abc123"))
    }

    @Test fun `other addresses and malformed ids stay web addresses`() {
        assertNull(appDeepLink("https://www.tiktok.com/search?q=hotel"))
        assertNull(appDeepLink("https://www.tiktok.com/@a/video/12ab"))
        assertNull(appDeepLink("https://www.youtube.com/results?search_query=x"))
        assertNull(appDeepLink("https://www.youtube.com/watch?v=a%20b"))
        assertNull(appDeepLink("https://example.com/@a/video/123"))
        assertNull(appDeepLink("https://nottiktok.com/@a/video/123"))
        assertNull(appDeepLink("not a url"))
    }
}
