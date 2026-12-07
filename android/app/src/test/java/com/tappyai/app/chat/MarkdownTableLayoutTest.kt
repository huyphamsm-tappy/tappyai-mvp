package com.tappyai.app.chat

import com.tappyai.core.designsystem.component.MarkdownTableLayout
import com.tappyai.core.designsystem.component.MarkdownTableLayout.Field
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS 28/11: two columns keep the grid, three or more become one card per row. */
class MarkdownTableLayoutTest {

    @Test
    fun `two or three columns fit one card, four or more are a card per row`() {
        // iOS 4a70506 (07/12): 3 columns no longer become a card per row; they share one fitted card.
        assertFalse(MarkdownTableLayout.usesCards(1))
        assertFalse(MarkdownTableLayout.usesCards(2))
        assertFalse(MarkdownTableLayout.usesCards(3))
        assertTrue(MarkdownTableLayout.usesCards(4))
        assertTrue(MarkdownTableLayout.usesCards(6))
        assertFalse(MarkdownTableLayout.fitsCard(1))
        assertTrue(MarkdownTableLayout.fitsCard(2))
        assertTrue(MarkdownTableLayout.fitsCard(3))
        assertFalse(MarkdownTableLayout.fitsCard(4))
    }

    @Test
    fun `first cell is the title and the rest are column value fields`() {
        val cards = MarkdownTableLayout.cards(
            header = listOf("Chỗ ở", "Giá", "Khu vực"),
            rows = listOf(listOf("Hotel A", "500k", "Quận 1"), listOf("Hotel B", "700k", "Quận 3")),
        )
        assertEquals(2, cards.size)
        assertEquals("Hotel A", cards[0].title)
        assertEquals(listOf(Field("Giá", "500k"), Field("Khu vực", "Quận 1")), cards[0].fields)
        assertEquals("Hotel B", cards[1].title)
    }

    @Test
    fun `empty and dash cells are dropped`() {
        val cards = MarkdownTableLayout.cards(
            header = listOf("Tên", "Giá", "Ghi chú", "Sao"),
            rows = listOf(listOf("A", "", "-", "4")),
        )
        assertEquals(listOf(Field("Sao", "4")), cards.single().fields)
        for (dash in listOf("-", "--", "—", "–", "  ", "")) assertTrue(MarkdownTableLayout.isEmptyCell(dash))
        assertFalse(MarkdownTableLayout.isEmptyCell("-5%"))
        assertFalse(MarkdownTableLayout.isEmptyCell("0"))
    }

    @Test
    fun `a short row counts as empty for the missing cells`() {
        val cards = MarkdownTableLayout.cards(
            header = listOf("Tên", "Giá", "Khu vực"),
            rows = listOf(listOf("A", "100k"), emptyList()),
        )
        assertEquals(listOf(Field("Giá", "100k")), cards[0].fields)
        assertEquals("", cards[1].title)
        assertTrue(cards[1].fields.isEmpty())
    }

    @Test
    fun `no body rows gives no cards`() {
        assertTrue(MarkdownTableLayout.cards(listOf("a", "b", "c"), emptyList()).isEmpty())
    }
}
