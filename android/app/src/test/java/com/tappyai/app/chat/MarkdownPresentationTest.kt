package com.tappyai.app.chat

import com.tappyai.core.designsystem.component.MarkdownPresentation
import com.tappyai.core.designsystem.component.MarkdownPresentation.BulletSegment
import com.tappyai.core.designsystem.component.MarkdownPresentation.TimelineEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS e88c065 (year timeline) and ee41fe7 (foldable sections), same cases as iOS MarkdownPresentationTests. */
class MarkdownPresentationTest {

    @Test
    fun `three bullets that open with a year are a timeline`() {
        val seg = MarkdownPresentation.bulletSegments(
            listOf("**1995:** Đồng sáng lập Zip2.", "**1999–2002:** Lập X.com.", "**2022** — Mua Twitter."),
        )
        assertEquals(
            listOf<BulletSegment>(
                BulletSegment.Timeline(
                    listOf(
                        TimelineEntry("1995", "Đồng sáng lập Zip2."),
                        TimelineEntry("1999–2002", "Lập X.com."),
                        TimelineEntry("2022", "Mua Twitter."),
                    ),
                ),
            ),
            seg,
        )
    }

    @Test
    fun `two year bullets stay a bullet list`() {
        val seg = MarkdownPresentation.bulletSegments(listOf("1995: A", "2002: B"))
        assertEquals(listOf<BulletSegment>(BulletSegment.Bullets(listOf("1995: A", "2002: B"))), seg)
    }

    @Test
    fun `bullets that do not open with a year stay bullets`() {
        val items = listOf("Giá 2024 tăng", "Có 1995 người", "Mở cửa 8h")
        assertEquals(listOf<BulletSegment>(BulletSegment.Bullets(items)), MarkdownPresentation.bulletSegments(items))
    }

    @Test
    fun `a year run stops at the first other bullet and nothing is lost`() {
        val seg = MarkdownPresentation.bulletSegments(listOf("1995: A", "2000: B", "2005: C", "Ghi chú khác"))
        assertEquals(2, seg.size)
        assertEquals(listOf("1995", "2000", "2005"), (seg[0] as BulletSegment.Timeline).entries.map { it.label })
        assertEquals(listOf("Ghi chú khác"), (seg[1] as BulletSegment.Bullets).items)
    }

    @Test
    fun `a year with nothing after it is not a timeline point`() {
        assertNull(MarkdownPresentation.timelineEntry("1995:"))
        assertNotNull(MarkdownPresentation.timelineEntry("2020 – nay: Đang làm"))
    }

    private fun isH(s: String) = s.startsWith("##")

    @Test
    fun `three level-two headings make sections and the text before them is the lead`() {
        val split = MarkdownPresentation.sections(listOf("Mở đầu", "## Một", "A", "## Hai", "B", "## Ba", "C"), ::isH)!!
        assertEquals(listOf("Mở đầu"), split.lead)
        assertEquals(3, split.sections.size)
        assertEquals(listOf("B"), split.sections[1].body)
    }

    @Test
    fun `fewer than three headings are not sections`() {
        assertNull(MarkdownPresentation.sections(listOf("## Một", "A", "## Hai", "B"), ::isH))
        assertNull(MarkdownPresentation.sections(listOf("Chỉ có chữ", "- a"), ::isH))
    }

    @Test
    fun `sections keep everything once and in order`() {
        val items = listOf("## Một", "A", "x", "## Hai", "B", "## Ba", "C")
        val split = MarkdownPresentation.sections(items, ::isH)!!
        val flat = split.lead + split.sections.flatMap { listOf(it.heading) + it.body }
        assertEquals(items, flat)
        assertTrue(split.lead.isEmpty())
    }

    // iOS numberHeadings: decided on the whole answer, a number the model wrote is kept
    @Test
    fun `two or more level-two headings are numbered across the runs of one answer`() {
        assertEquals(2, MarkdownPresentation.level2Count("Mở đầu\n\n## Một\nA\n### nhỏ\n## Hai\nB"))
        assertEquals("1. Một", MarkdownPresentation.numberedHeading("Một", 0, 0, 2))
        // the second run continues where the first stopped
        assertEquals("2. Hai", MarkdownPresentation.numberedHeading("Hai", 0, 1, 2))
    }

    @Test
    fun `one heading is not numbered and a numbered one keeps its number`() {
        assertEquals("Một", MarkdownPresentation.numberedHeading("Một", 0, 0, 1))
        assertEquals("3. Đã có số", MarkdownPresentation.numberedHeading("3. Đã có số", 0, 0, 4))
    }
}
