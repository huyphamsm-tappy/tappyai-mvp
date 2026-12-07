package com.tappyai.app.chat.subject

import com.tappyai.app.chat.data.ProfilePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** iOS PresentationRules.profileLayout: each point lands in exactly one place, decided from its own shape. */
class ProfileLayoutTest {
    private fun p(lead: String?, text: String) = ProfilePoint(lead, text)

    @Test
    fun `a point with no lead or an intro lead is the intro`() {
        val l = ProfileLayout.of(listOf(p(null, "Doanh nhân."), p("Giới thiệu", "Sinh năm 1971.")))
        assertEquals(2, l.intro.size)
        assertEquals(0, l.chips.size + l.rows.size)
    }

    @Test
    fun `short labelled facts are chips and long ones are rows`() {
        val long = "Một câu dài hơn hai mươi tám ký tự để thành hàng."
        val l = ProfileLayout.of(listOf(p("Nơi sinh", "Pretoria"), p("Sự nghiệp", long)))
        assertEquals(listOf("Nơi sinh"), l.chips.map { it.lead })
        assertEquals(listOf("Sự nghiệp"), l.rows.map { it.lead })
    }

    @Test
    fun `two or more year leads make the timeline and are not repeated elsewhere`() {
        val l = ProfileLayout.of(listOf(p("1995", "Zip2"), p("1999–2002", "X.com"), p("Nơi sinh", "Pretoria")))
        assertEquals(listOf("1995", "1999–2002"), l.timeline?.map { it.label })
        assertEquals(listOf("Nơi sinh"), l.chips.map { it.lead })
        assertEquals(0, l.intro.size + l.rows.size)
    }

    @Test
    fun `one year lead is not a timeline and stays a chip`() {
        val l = ProfileLayout.of(listOf(p("2022", "Mua Twitter")))
        assertNull(l.timeline)
        assertEquals(1, l.chips.size)
    }
}
