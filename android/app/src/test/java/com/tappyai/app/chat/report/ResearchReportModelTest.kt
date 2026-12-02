package com.tappyai.app.chat.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `ResearchReportModel` (owner spec 26/11 step 4): the summary card's excerpt, the source count, the sections of the four-tab page. */
class ResearchReportModelTest {
    private val report = """
        # Bao cao thi truong ca phe

        ## Tom tat dieu hanh
        Gia ca phe tang **12%** theo [Reuters](https://reuters.com/a) [1] trong quy nay.

        Doan hai.

        ## Phan tich
        | Nam | Gia |
        | --- | --- |
        | 2025 | 100 |
        | 2026 | 112 |

        Nhan xet cuoi bang.

        ## Nguồn
        1. [Reuters](https://reuters.com/a)
        2. [VnExpress](https://vnexpress.net/b)
        3. [Tuoi Tre](https://tuoitre.vn/c)
    """.trimIndent()

    @Test
    fun `excerpt is the first section without marks, links or citations`() {
        val e = ResearchReportModel.excerpt(report)
        assertTrue(e.startsWith("Gia ca phe tang 12% theo Reuters trong quy nay."))
        assertTrue(e.contains("Doan hai."))
        assertFalse(e.contains("**"))
        assertFalse(e.contains("[1]"))
        assertFalse(e.contains("Phan tich"))
        assertFalse(e.contains("Bao cao thi truong"))
    }

    @Test
    fun `a report without section headings gives its opening lines up to the sources`() {
        val e = ResearchReportModel.excerpt("# Tieu de\nMo dau dai.\nSources:\n1. x")
        assertEquals("Mo dau dai.", e)
    }

    @Test
    fun `excerpt is cut at a line boundary within the limit`() {
        val body = (1..400).joinToString("\n") { "Dong so $it noi dung bao cao" }
        val e = ResearchReportModel.excerpt("## Tom tat\n$body")
        assertTrue(e.length <= ResearchReportModel.EXCERPT_LIMIT)
        assertTrue(e.endsWith("noi dung bao cao"))
        assertEquals(60, ResearchReportModel.cut("x".repeat(100), 60).length)
    }

    @Test
    fun `source count is the larger of the link list and the numbered lines under the sources heading`() {
        assertEquals(3, ResearchReportModel.sourceCount(report, 0))
        assertEquals(5, ResearchReportModel.sourceCount(report, 5))
        assertEquals(0, ResearchReportModel.sourceCount("## A\ntext", 0))
    }

    @Test
    fun `sections keep their order, the intro has its own key, an empty intro is dropped`() {
        val s = ResearchReportModel.sections("Loi dan\n## Mot\na\n## Hai\nb")
        assertEquals(listOf(ResearchReportModel.INTRO_TITLE, "Mot", "Hai"), s.map { it.title })
        assertEquals("a", s[1].body)
        assertEquals(listOf("Mot"), ResearchReportModel.sections("## Mot\na").map { it.title })
        // the report's own "# " title line stands before the first heading, so it is the intro
        assertEquals(listOf(ResearchReportModel.INTRO_TITLE, "Tom tat dieu hanh", "Phan tich", "Nguồn"), ResearchReportModel.sections(report).map { it.title })
    }

    @Test
    fun `the sources section stands in when no link list was stored`() {
        val s = ResearchReportModel.sourcesSection(report)
        assertNotNull(s)
        assertTrue(s!!.body.contains("vnexpress.net"))
        assertNull(ResearchReportModel.sourcesSection("## Mot\na"))
    }

    @Test
    fun `data tables are the report's markdown tables`() {
        val t = ResearchReportModel.dataTables(report)
        assertEquals(1, t.size)
        assertTrue(t[0].startsWith("| Nam | Gia |"))
        assertEquals(4, t[0].lines().size)
        assertTrue(ResearchReportModel.dataTables("| a | b |\nkhong phai bang").isEmpty())
    }
}
