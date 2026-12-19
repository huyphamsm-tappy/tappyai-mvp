package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The designed PDF (owner UAT 02/12/2026: the phone's PDF was plain text, the web's is a designed page). `reportDesign` reads the parts of the page
 * from the report's own text by fixed rules (the web's `reportDesign.ts`); the writer draws them. Nothing here is keyed to a topic.
 */
class ReportPdfDesignTest {

    private val report = """
        # Food delivery ở Sài Gòn 2025: GrabFood dẫn đầu

        *Phạm vi: TP. Hồ Chí Minh và toàn Việt Nam, năm 2025; tổng hợp đến ngày 02/12/2026.*

        ## Tóm tắt

        Năm 2025, GrabFood dẫn đầu thị trường food delivery tại TP.HCM với khoảng 50% thị phần. Toàn quốc, GMV ba nền tảng đạt khoảng 2,1 tỷ USD, tăng 19% so với năm trước. Lâm Đồng đón khoảng 20,7 triệu lượt khách năm 2025.

        - GrabFood: khoảng 50% thị phần tại TP.HCM.
        - Gojek và Baemin đã rời thị trường.

        Đánh giá công bằng nhất lúc này: thị trường tập trung hơn và hai nền tảng chi phối.

        ## Thị phần

        | Nền tảng | Thị phần (%) |
        |---|---|
        | GrabFood | 50 |
        | ShopeeFood | 38 |
        | Xanh SM Ngon | 7 |
        | beFood | 5 |

        ## Hạn chế dữ liệu

        - Số liệu riêng cho Sài Gòn còn ít.
        - Các nguồn chưa thống nhất.
        - Mục thứ ba không được lấy.

        ## Nguồn

        1. Báo A — https://a.example.com/x
        2. Báo B — https://b.example.com/y
    """.trimIndent()

    private fun design(): ReportDesign = reportDesign(pdfBlocks(report))!!

    @Test fun `the title, scope, sections and sources are read from the text`() {
        val d = design()
        assertEquals("Food delivery ở Sài Gòn 2025: GrabFood dẫn đầu", d.title)
        assertTrue("the Phạm vi word is dropped: ${d.scope}", d.scope.startsWith("TP. Hồ Chí Minh"))
        assertEquals(listOf("Tóm tắt", "Thị phần", "Hạn chế dữ liệu"), d.sections.map { it.title })
        assertEquals(listOf(1, 2, 3), d.sections.map { it.index })
        assertEquals(0, d.summaryAt)
        assertEquals("the sources list is kept apart, not a numbered section", 1, d.sources.size)
        assertEquals(2, designSourceCount(d))
    }

    @Test fun `key figures are copied verbatim from the summary, two or three of them`() {
        val k = design().kpis
        assertTrue(k.toString(), k.size in 2..3)
        val values = k.map { it.value }
        assertTrue("a quantity with a scale word: $values", "2,1" in values)
        assertTrue("$values", "20,7" in values)
        assertEquals("TỶ USD", k.first { it.value == "2,1" }.unit)
        assertEquals("TRIỆU", k.first { it.value == "20,7" }.unit)
        // every number is a substring of the report: nothing is invented
        for (x in k) assertTrue(x.value, report.contains(x.value.removePrefix("+").removePrefix("−").removeSuffix("%")))
    }

    @Test fun `a percentage fills the band only after the quantities, with its sign and its comparison`() {
        // one figure per sentence: the band is the two quantities and the first percentage, shown in the order they appear in the text
        val k = design().kpis
        assertEquals(listOf("50%", "2,1", "20,7"), k.map { it.value })
        val up = designKeyFigures(pdfBlocks("## Tóm tắt\n\nDoanh thu tăng 19% so với năm trước theo báo cáo mới. Số xe bán ra đạt 1,5 triệu xe trong năm nay."))
        assertEquals(listOf("1,5", "+19%"), up.map { it.value }.sortedBy { if (it.endsWith("%")) 1 else 0 })
        assertEquals("SO VỚI NĂM TRƯỚC", up.first { it.value == "+19%" }.unit)
        val fall = designKeyFigures(pdfBlocks("## Tóm tắt\n\nDoanh thu giảm 8% so với quý trước theo báo cáo mới. Số xe bán ra đạt 1,5 triệu xe trong năm nay."))
        assertEquals(listOf("1,5", "−8%"), fall.map { it.value }.sortedBy { if (it.endsWith("%")) 1 else 0 })
    }

    @Test fun `one end of a range is not a headline number`() {
        val k = designKeyFigures(pdfBlocks("## Tóm tắt\n\nGiá dao động từ 4.250 USD đến 6.300 USD tùy phiên bản xe. Doanh số đạt 3,4 triệu xe trong năm qua."))
        assertTrue(k.toString(), k.none { it.value.startsWith("4.250") || it.value.startsWith("6.300") })
    }

    @Test fun `a bar card needs a share column over three to eight rows`() {
        val bars = design().bars
        assertNotNull(bars)
        assertEquals(listOf("GrabFood", "ShopeeFood", "Xanh SM Ngon", "beFood"), bars!!.rows.map { it.label })
        assertEquals(listOf(50.0, 38.0, 7.0, 5.0), bars.rows.map { it.value })
        assertEquals("%", bars.unit)
        assertEquals("Thị phần", bars.title)
        // a table with no share column is only a table
        val plain = pdfBlocks("# T\n\n## A\n\n| Hãng | Xe |\n|---|---|\n| X | 1 |\n| Y | 2 |\n| Z | 3 |\n")
        assertNull(reportDesign(plain)?.bars)
        // a share over 100 is not a share; two rows are too few
        assertNull(designBars(pdfBlocks("| Hãng | Thị phần (%) |\n|---|---|\n| X | 150 |\n| Y | 20 |\n| Z | 3 |")))
        assertNull(designBars(pdfBlocks("| Hãng | Thị phần (%) |\n|---|---|\n| X | 50 |\n| Y | 20 |")))
    }

    @Test fun `the highlight is the closing sentence and the caveats are the first two items`() {
        val d = design()
        assertTrue(d.highlight, d.highlight.startsWith("Đánh giá công bằng nhất"))
        assertEquals(listOf("Số liệu riêng cho Sài Gòn còn ít.", "Các nguồn chưa thống nhất."), d.caveats)
    }

    @Test fun `with no closing paragraph the highlight is the first sentence of the first paragraph`() {
        val d = reportDesign(pdfBlocks("# T\n\n## Tóm tắt\n\nThị trường xe điện tăng trưởng nhanh trong năm nay. Câu thứ hai nói thêm một chút nữa.\n\n## B\n\nNội dung."))!!
        assertEquals("Thị trường xe điện tăng trưởng nhanh trong năm nay.", d.highlight)
    }

    @Test fun `a report with few figures has no key figure band`() {
        val d = reportDesign(pdfBlocks("# T\n\n## Tóm tắt\n\nChỉ có một con số là 12% trong câu này thôi nhé.\n\n## B\n\nNội dung."))!!
        assertTrue("fewer than two figures: no band", d.kpis.isEmpty())
    }

    @Test fun `a report with no section is left to the plain page`() {
        assertNull(reportDesign(pdfBlocks("# Chỉ có tiêu đề\n\nMột đoạn văn thôi.")))
        assertNull(reportDesign(emptyList()))
    }

    @Test fun `section titles lose their number and an English report is read the same way`() {
        val d = reportDesign(pdfBlocks("# EV market\n\n*Scope: Vietnam, 2025.*\n\n## 1. Summary\n\nSales rose 12% versus last year across the whole market today.\n\n## 2) Limitations\n\n- Few sources.\n- Old data.\n\n## Sources\n\n1. A — https://a.example/x"))!!
        assertEquals(listOf("Summary", "Limitations"), d.sections.map { it.title })
        assertEquals("Vietnam, 2025.", d.scope)
        assertEquals(listOf("Few sources.", "Old data."), d.caveats)
        assertEquals(1, d.sources.size)
    }

    @Test fun `a block before the first section is kept as an untitled part, and the title block is not a section`() {
        val d = reportDesign(pdfBlocks("# T\n\nMột đoạn mở đầu.\n\n## Phần một\n\nNội dung."))!!
        assertEquals(listOf("", "Phần một"), d.sections.map { it.title })
        assertEquals(1, d.sections.first().blocks.size)
    }

    @Test fun `plain text drops citation marks, links and marks`() {
        assertEquals("Doanh số tăng, theo BYD.", designPlainText("**Doanh số** tăng [1][2] , theo [BYD](https://byd.com/a)."))
    }

    @Test fun `a clip stops at a word and says it left something out`() {
        assertEquals("một hai ba", designClip("  một hai ba  ", 40))
        val c = designClip("một hai ba bốn năm sáu bảy tám chín mười", 20)
        assertTrue(c, c.endsWith("…") && c.length <= 21 && !c.contains("sáu bảy tám chín"))
    }
}
