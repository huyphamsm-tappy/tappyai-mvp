package com.tappyai.app.chat

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Web `readStayOffer` / `stayOfferLine`, iOS `LenientStayOffer` / `StayOfferLine`: the hotel card's reference-price line. */
class StayOfferTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun offer(s: String) = readStayOffer(json.parseToJsonElement(s))

    private val night = "Giá tham khảo: {price}/đêm{guests}, chưa gồm thuế và phí; {platform} kiểm tra lúc {time} ngày {date}. Bấm nút đặt phòng để xem giá cuối cùng."
    private val total = "Giá tham khảo: {price}{guests}; {platform} kiểm tra lúc {time} ngày {date}."
    private val guests = " cho {n} người"

    @Test
    fun `a real offer reads, the line states price platform and Vietnam time`() {
        val o = offer("""{"platform":"Agoda","amount":1200000,"currency":"VND","unit":"per_night","guests":2,"checkedAt":"2026-11-20T02:30:00.000Z"}""")!!
        assertEquals(
            "Giá tham khảo: 1.200.000đ/đêm cho 2 người, chưa gồm thuế và phí; Agoda kiểm tra lúc 09:30 ngày 20/11/2026. Bấm nút đặt phòng để xem giá cuối cùng.",
            stayOfferLine(o, true, night, total, guests),
        )
    }

    @Test
    fun `english money, usd, total unit and an offset time`() {
        val o = offer("""{"platform":" Booking ","amount":3600000,"currency":"VND","unit":"total","checkedAt":"2026-11-20T09:30:00+07:00"}""")!!
        assertEquals("Booking", o.platform)
        assertEquals("3,600,000 VND", stayMoney(o, false))
        assertTrue(stayOfferLine(o, true, night, total, guests)!!.contains("lúc 09:30 ngày 20/11/2026"))
        assertEquals("120 USD", stayMoney(o.copy(amount = 120.0, currency = "USD"), false))
    }

    @Test
    fun `anything not a real structured value means no offer, never a crash`() {
        val bad = listOf(
            """{"platform":"A","amount":0,"currency":"VND","unit":"total","checkedAt":"2026-11-20T02:30:00Z"}""",
            """{"platform":"A","amount":"5","currency":"VND","unit":"total","checkedAt":"2026-11-20T02:30:00Z"}""",
            """{"platform":"A","amount":5,"currency":"EUR","unit":"total","checkedAt":"2026-11-20T02:30:00Z"}""",
            """{"platform":"A","amount":5,"currency":"VND","unit":"week","checkedAt":"2026-11-20T02:30:00Z"}""",
            """{"platform":"  ","amount":5,"currency":"VND","unit":"total","checkedAt":"2026-11-20T02:30:00Z"}""",
            """{"platform":"A","amount":5,"currency":"VND","unit":"total","checkedAt":"yesterday"}""",
            """{"platform":"A","amount":1e15,"currency":"VND","unit":"total","checkedAt":"2026-11-20T02:30:00Z"}""",
            """[]""", """null""", """"x"""",
        )
        bad.forEach { assertNull(it, offer(it)) }
        assertNull(readStayOffer(null))
        // guests out of 1..30 is dropped, the offer stays
        assertNull(offer("""{"platform":"A","amount":5,"currency":"VND","unit":"total","guests":99,"checkedAt":"2026-11-20T02:30:00Z"}""")!!.guests)
    }

    @Test
    fun `a malformed stayOffer cannot sink the decode of the whole place`() {
        val view = json.decodeFromString<PlacesLiveView>("""{"kind":"tappy.places.v1","items":[{"id":"h1","name":"Hotel","stayOffer":"garbage"},{"id":"h2","name":"B","stayOffer":{"platform":"Agoda","amount":900000,"currency":"VND","unit":"per_night","checkedAt":"2026-11-20T02:30:00Z"}}]}""")
        assertEquals(2, view.items.size)
        assertNull(view.items[0].toCardView().stayOffer)
        assertNotNull(view.items[1].toCardView().stayOffer)
    }
}
