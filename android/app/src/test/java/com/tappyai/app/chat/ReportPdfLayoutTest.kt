package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Date

/**
 * The pure parts of the designed PDF's drawing (iOS `ReportPdfWriter.swift`, web `reportPdfDesign.ts`): the section chips' colours, the footer on
 * every page, the words in each language, the hero's stamps and sizes. The drawing itself needs the phone's PDF engine and is read, not run, here.
 */
class ReportPdfLayoutTest {

    private fun source(name: String): String {
        val dir = listOf("src/main/java/com/tappyai/app/chat", "app/src/main/java/com/tappyai/app/chat").map { File(it) }.first { it.isDirectory }
        return File(dir, name).readText()
    }

    @Test fun `the section chips turn blue, amber, coral, violet, teal and round again`() {
        assertEquals(DPalette.blue, chipColor(1))
        assertEquals(DPalette.amber, chipColor(2))
        assertEquals(DPalette.coral, chipColor(3))
        assertEquals(DPalette.violet, chipColor(4))
        assertEquals(DPalette.teal, chipColor(5))
        assertEquals(DPalette.blue, chipColor(6))
        assertEquals(DPalette.amber, chipColor(12))
        assertNotEquals(chipColor(1), chipColor(2))
    }

    @Test fun `the footer reads the update date and the brand on the left and 01 over 07 on the right`() {
        val vi = PdfDesignLabels.forLanguage("vi")
        assertEquals("CẬP NHẬT 02/12/2026  ·  TAPPYAI RESEARCH", footerLeft(vi, "02/12/2026"))
        assertEquals("UPDATED 02/12/2026  ·  TAPPYAI RESEARCH", footerLeft(PdfDesignLabels.forLanguage("en"), "02/12/2026"))
        assertEquals("01 / 07", pageLabelPadded(1, 7))
        assertEquals("10 / 12", pageLabelPadded(10, 12))
    }

    @Test fun `the labels are in the language of the report`() {
        val vi = PdfDesignLabels.forLanguage("vi")
        assertEquals("PHẠM VI", vi.scope)
        assertEquals("LƯU Ý DỮ LIỆU", vi.caveats)
        assertEquals("ĐIỂM CHÍNH", vi.highlight)
        assertEquals("NGUỒN", vi.sourcesWord)
        assertEquals("BÁO CÁO NGHIÊN CỨU", vi.kind)
        val en = PdfDesignLabels.forLanguage("en")
        assertEquals("SCOPE", en.scope)
        assertEquals("DATA NOTE", en.caveats)
        assertEquals("KEY POINT", en.highlight)
        assertEquals("SOURCES", en.sourcesWord)
        assertEquals("RESEARCH REPORT", en.kind)
        assertEquals(en, PdfDesignLabels.forLanguage("fr"))
    }

    @Test fun `the hero carries the research note month, the source count and a dated second line`() {
        // 2026-12-02 12:00 UTC
        val now = Date(1_796_212_800_000L)
        assertEquals("RESEARCH NOTE   2026.12", researchNoteStamp(now))
        assertEquals("02/12/2026", updatedDate(now, "vi"))
        assertEquals("12/02/2026".length, updatedDate(now, "en").length)
        assertEquals("Cập nhật 02/12/2026", heroStamp(PdfDesignLabels.forLanguage("vi"), "02/12/2026"))
        assertEquals("", heroStamp(PdfDesignLabels.forLanguage("vi"), ""))
    }

    @Test fun `a long title and a long number are set smaller`() {
        assertTrue(heroTitleSize("ngắn") > heroTitleSize("x".repeat(80)))
        assertTrue(heroTitleSize("x".repeat(80)) > heroTitleSize("x".repeat(120)))
        assertTrue(heroTitleSize("x".repeat(120)) > heroTitleSize("x".repeat(200)))
        assertTrue(kpiValueSize("2,1") > kpiValueSize("1.234.567") && kpiValueSize("1.234.567") > kpiValueSize("1.234.567.890"))
    }

    @Test fun `both ways to save the report call the designed writer with the report language and the logo`() {
        assertTrue(source("ResearchCard.kt").contains("writeDesignedReportPdf(title, reportForPdf("))
        assertTrue(source("report/ReportPage.kt").contains("writeDesignedReportPdf(shownTitle, reportForPdf("))
        assertTrue(source("ReportPdfLayout.kt").contains("R.drawable.tappyai_logo"))
    }
}
