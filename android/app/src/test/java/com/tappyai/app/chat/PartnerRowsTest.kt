package com.tappyai.app.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The server's two link lines (web systemLinkLines) leave the prose and draw as cells + chips (iOS 28/11). */
class PartnerRowsTest {

    private val body = "Đi Quy Nhơn bằng xe khách rất tiện."

    @Test
    fun `partner line becomes cells ordered Vexere Agoda Lazada, prose keeps the rest`() {
        val md = "$body\n\n🔗 Liên kết đối tác: [Agoda](https://tappyai.app/go/at?a=1) · [Lazada](https://tappyai.app/go/at?a=2) · [Vexere](https://tappyai.app/go/at?a=3)"
        val r = extractPartnerRows(md)
        assertEquals(body, r.text)
        assertEquals(listOf("Vexere", "Agoda", "Lazada"), r.partners.map { it.name })
        assertTrue(r.more.isEmpty())
    }

    @Test
    fun `more line becomes chips, English labels work too`() {
        val md = "$body\n\n🔗 Partner links: [Agoda](https://a.vn/1)\n\n📎 More options: [Traveloka](https://t.vn/1) · [Booking.com](https://b.com/1) · [Traveloka](https://t.vn/1)"
        val r = extractPartnerRows(md)
        assertEquals(body, r.text)
        assertEquals(listOf("Agoda"), r.partners.map { it.name })
        assertEquals(listOf("Traveloka", "Booking.com"), r.more.map { it.name })
    }

    @Test
    fun `an unlisted platform in the partner line goes after the three`() {
        val r = extractPartnerRows("🔗 Liên kết đối tác: [Foo](https://f.vn/1) · [Lazada](https://l.vn/1)")
        assertEquals(listOf("Lazada", "Foo"), r.partners.map { it.name })
        assertEquals("", r.text)
    }

    @Test
    fun `text without the labels is untouched`() {
        val md = "Xem [Agoda](https://agoda.com/x) nhé.\n\n| a | b |"
        val r = extractPartnerRows(md)
        assertEquals(md, r.text)
        assertTrue(r.isEmpty)
    }

    @Test
    fun `a labelled line without a usable https link stays as text`() {
        val md = "$body\n🔗 Liên kết đối tác: [Agoda](http://x.vn/1) · [AI](https://chatgpt.com/c/1)"
        val r = extractPartnerRows(md)
        assertEquals(md, r.text)
        assertTrue(r.isEmpty)
    }

    @Test
    fun `escaped label characters are unescaped`() {
        val r = extractPartnerRows("📎 Tham khảo thêm: [Trip\\.com \\(vn\\)](https://trip.com/1)")
        assertEquals("Trip.com (vn)", r.more.single().name)
    }
}
