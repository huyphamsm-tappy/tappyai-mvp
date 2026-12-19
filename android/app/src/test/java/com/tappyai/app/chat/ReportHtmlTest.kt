package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The report as a standalone HTML page (web reportHtml, "Tải HTML"). */
class ReportHtmlTest {

    private val md = """
# Xe điện 2026

Đoạn **đậm** và *nghiêng* với [VnExpress](https://vnexpress.net/a?x=1&y=2) và [bẩn](javascript:alert(1)).

## Số liệu

| Hãng | Giá |
|---|---|
| A | 1 |
| B | <2> |

- một
- hai

1. đầu
2. sau

> trích dẫn

## Nguồn

1. Bài một — vnexpress.net
2. Bài hai — tuoitre.vn
""".trimIndent()

    @Test
    fun `blocks become html, text is escaped, only https links are anchors`() {
        val body = reportHtmlBody(md)
        assertTrue(body.contains("<h1>Xe điện 2026</h1>"))
        assertTrue(body.contains("<strong>đậm</strong>") && body.contains("<em>nghiêng</em>"))
        assertTrue(body.contains("<a href=\"https://vnexpress.net/a?x=1&amp;y=2\" target=\"_blank\" rel=\"noopener noreferrer\">VnExpress</a>"))
        assertFalse(body.contains("javascript:"))
        assertTrue(body.contains("<table><thead><tr><th>Hãng</th><th>Giá</th></tr></thead>"))
        assertTrue(body.contains("<td>&lt;2&gt;</td>"))
        assertTrue(body.contains("<ul>\n<li>một</li>\n<li>hai</li>\n</ul>"))
        assertTrue(body.contains("<ol>\n<li value=\"1\">đầu</li>"))
        assertTrue(body.contains("<blockquote>trích dẫn</blockquote>"))
    }

    @Test
    fun `page has cover, title, no script, source count from the last section`() {
        val page = reportHtmlPage("A <b>", md, "vi", "28/11/2026", reportSourceCount(md, 0))
        assertTrue(page.startsWith("<!doctype html><html lang=\"vi\">"))
        assertTrue(page.contains("<title>A &lt;b&gt;</title>"))
        assertTrue(page.contains("Báo cáo nghiên cứu · TappyAI"))
        assertTrue(page.contains("<span class=\"pill\">2 nguồn</span>"))
        assertFalse(page.contains("<script"))
    }

    @Test
    fun `source count is the larger of the card links and the listed sources, none says nothing`() {
        assertEquals(2, reportSourceCount(md, 0))
        assertEquals(5, reportSourceCount(md, 5))
        assertEquals(0, reportSourceCount("# T\n\ntext", 0))
        assertFalse(reportHtmlPage("T", "# T", "en", "d", 0).contains("sources</span>"))
    }
}
