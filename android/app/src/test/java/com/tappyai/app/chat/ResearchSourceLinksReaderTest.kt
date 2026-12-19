package com.tappyai.app.chat

import com.tappyai.app.chat.reader.ReaderLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A source link in the research report card opens the quick-read sheet like a link in the answer (web READER_SCOPE, iOS readerLinks), and the
 * rule for what the sheet takes is the same one the answer uses.
 */
class ResearchSourceLinksReaderTest {
    private fun src(rel: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    @Test
    fun `the sources of the research card are inside the reader scope and read the handler inside it`() {
        val card = src("app/src/main/java/com/tappyai/app/chat/ResearchCard.kt")
        val scoped = card.substringAfter("ReaderLinkScope {").substringBefore("ExportButton(")
        assertTrue(scoped.contains("val readerUri = LocalUriHandler.current"))
        assertTrue(scoped.contains("readerUri.openUri(l.url)"))
        assertTrue("the download buttons stay outside the scope", !scoped.contains("saveMd.launch"))
    }

    @Test
    fun `the report page keeps its sources tab inside the scope as before`() {
        val page = src("app/src/main/java/com/tappyai/app/chat/report/ReportPage.kt")
        assertTrue(page.indexOf("ReaderLinkScope {") in 0 until page.indexOf("SourcesTab(report, links)"))
    }

    @Test
    fun `an ordinary article link is taken by the sheet, a map and a page of this site are not`() {
        assertNotNull(ReaderLinks.target("https://vnexpress.net/bai-1.html", "tappyai.vn"))
        assertEquals("https://vnexpress.net/bai-1.html", ReaderLinks.target("https://vnexpress.net/bai-1.html", "tappyai.vn"))
        assertNull(ReaderLinks.target("https://www.google.com/maps/place/x", "tappyai.vn"))
        assertNull(ReaderLinks.target("https://tappyai.vn/plan/abc", "tappyai.vn"))
        assertNull(ReaderLinks.target("http://vnexpress.net/bai-1.html", "tappyai.vn"))
    }
}
